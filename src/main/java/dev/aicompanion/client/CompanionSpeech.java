package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Routes cloud speech and plays replies through the shared positional audio queue. */
public final class CompanionSpeech {
    /** Announcement ChatScreen adds to a joke and speech synthesis strips before voicing the story. */
    public static final String JOKE_INTRO = "Внимание, анекдот. ";
    private static final WindowsVoiceHint WINDOWS_VOICE_HINT = new WindowsVoiceHint();
    private static final MacOsVoiceHint MACOS_VOICE_HINT = new MacOsVoiceHint();
    private static final CloudVoiceHint CLOUD_VOICE_HINT = new CloudVoiceHint();
    private static CompletableFuture<Void> playbackQueue = CompletableFuture.completedFuture(null);
    /** Of two warnings close together, the one asked for last is heard. */
    private static final CompanionWarningTurns WARNINGS = new CompanionWarningTurns();
    /** Ticket 40: the «хм» lines he fills a slow answer with, each synthesized once per engine and voice, so it starts at once. */
    private static final CompanionFillerLines FILLERS = new CompanionFillerLines(System::currentTimeMillis,
            (reason, error) -> CompanionDiagnostics.event("", "filler_unavailable", "reason", reason, "error", error));

    /** A request's own timeout ends at the response headers: a body that stalls would hold the voice queue and the recognition for ever. */
    private static final Duration RECOGNITION_LIMIT = Duration.ofSeconds(60);
    /** Longer: a slow line that is still arriving is worth hearing. */
    private static final Duration VOICE_LIMIT = Duration.ofSeconds(120);
    /** The cloud adapters; tests may replace them with stubs. */
    private static volatile VoiceClients clients = VoiceClients.DEFAULT;

    static void useVoiceClients(VoiceClients value) { clients = value == null ? VoiceClients.DEFAULT : value; }

    private CompanionSpeech() {
    }
    static synchronized boolean isSpeaking() { return !playbackQueue.isDone(); }
    public static synchronized void resetPlaybackQueue() { playbackQueue = CompletableFuture.completedFuture(null); }

    /** A cloud voice call with a limit on the whole answer; past it the call is dropped and a late answer is ignored. */
    static <T> CompletableFuture<T> limited(CompletableFuture<T> call, Duration limit) {
        return OpenRouterRetry.bounded(call, limit, "Голосовой сервис не ответил вовремя.");
    }

    static CompletableFuture<String> transcribe(byte[] audio, SpeechListener listener, String key) {
        if (listener == SpeechListener.NONE || key.isBlank()) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "Впиши в настройках мода ключ API OpenRouter или ключ голосового сервиса."));
        }
        // ElevenLabs requires 100 ms of audio, or 3200 bytes of our mono 16 kHz input.
        int minimumBytes = listener == SpeechListener.ELEVENLABS ? 3200 : 1600;
        if (audio.length < minimumBytes) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "Запись слишком короткая. Удерживай клавишу микрофона, пока говоришь."));
        }
        return limited(switch (listener) {
            case INWORLD -> clients.inworldStt().transcribe(audio, key);
            case ELEVENLABS -> clients.elevenLabsStt().transcribe(audio, key);
            case OPENROUTER -> clients.openRouterStt().transcribe(audio, key);
            case NONE -> throw new IllegalStateException("No listener");
        }, RECOGNITION_LIMIT);
    }

    /** How loud the recording was, in the journal: a silent microphone and a misheard phrase look alike in chat. */
    static void logLevel(byte[] pcm, SpeechListener listener) {
        int peak = 0; double sum = 0; int samples = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int sample = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            peak = Math.max(peak, Math.abs(sample)); sum += (double) sample * sample;
        }
        CompanionDiagnostics.event("", "speech_recorded", "listener", listener.name().toLowerCase(Locale.ROOT),
                "milliseconds", samples / 16, "peak", peak, "rms", samples == 0 ? 0 : (int) Math.sqrt(sum / samples));
    }

    public static synchronized CompletableFuture<Void> speak(String text, String trace) {
        return speak(text, trace, "");
    }

    /** {@code source}: of the chat line, so that the audio of a ready one is kept ({@link CompanionVoiceStore#keeps}). */
    static synchronized CompletableFuture<Void> speak(String text, String trace, String source) {
        return speak(text, trace, source, false, false);
    }

    static synchronized CompletableFuture<Void> speakJoke(String text, String trace) {
        return speak(text, trace, "joke", true, false);
    }

    /** A warning does not wait its turn: it cuts what he is saying, and audio that comes too late for the fuse is dropped. */
    static synchronized CompletableFuture<Void> speakWarning(String text, String trace) {
        // Asked before the synthesis, so no voice is paid for a remark that will not be heard.
        if (CompanionWarningTurns.yields(text, isSpeaking())) {
            CompanionDiagnostics.event(trace, "speech_skipped", "reason", "remark_while_speaking");
            return CompletableFuture.completedFuture(null);
        }
        return speak(text, trace, "warning", false, true);
    }

    /**
     * A request went to the model: the filler lines of the current voice are synthesized ahead, one after another, once per engine and
     * voice, so they are ready by {@link #sayFiller}; a cloud voice is asked for the four short lines once per game, and after an
     * error not again till the voice, provider or key changes (or ten minutes pass). Returns that voice, null when there is none or
     * the switch is off. A synthesis that cannot even start never fails the request: it is a line not ready.
     */
    static synchronized String prepareFiller() {
        String voice = fillerVoiceNow();
        if (voice == null || !OpenRouterConfig.THINKING_SOUND.get()) return null;
        SpeechProvider provider = OpenRouterConfig.SPEECH_PROVIDER.get();
        String key = OpenRouterConfig.speechKey(provider).get().trim();
        SpeechEngine engine = engine(provider, key);
        String voiceId = OpenRouterConfig.speechVoiceId(provider).get().trim();
        FILLERS.prepare(voice, fillerSettingsNow(), CompanionSpeech::fillerSettingsNow, line -> ready("filler", engine, line, key, voiceId, ""));
        return voice;
    }

    /** A failure is not retried before this changes: the voice, the provider or the key. Only its hash, never the key itself; null when the filler is off. */
    private static String fillerSettingsNow() {
        String voice = fillerVoiceNow();
        if (voice == null || !OpenRouterConfig.THINKING_SOUND.get()) return null;
        SpeechProvider provider = OpenRouterConfig.SPEECH_PROVIDER.get();
        return Integer.toHexString((provider + "|" + voice + OpenRouterConfig.speechKey(provider).get().trim()).hashCode());
    }

    /** The voice he would speak with now, as the filler keys it; null when speech is off or has no voice. */
    private static String fillerVoiceNow() {
        SpeechProvider provider = OpenRouterConfig.SPEECH_PROVIDER.get();
        SpeechEngine engine = engine(provider, OpenRouterConfig.speechKey(provider).get().trim());
        return engine == SpeechEngine.NONE ? null : engine + "|" + OpenRouterConfig.speechVoiceId(provider).get().trim() + "|";
    }

    /**
     * The model is still thinking: a ready line of {@code voice} (the one the request was asked with) other than the last one heard,
     * unless {@code waitedFor} says its request is gone, he is speaking, the switch is off or the voice is not the chosen one now.
     * All that is asked again right before the sound starts. Client thread.
     */
    static synchronized void sayFiller(String voice, BooleanSupplier waitedFor) {
        if (voice == null || !playbackQueue.isDone()) return;
        var speaker = CompanionVoiceAudio.speaker();
        if (!CompanionVoiceAudio.audible(speaker)) return;
        var wanted = new CompanionFillerLines.Wanted(() -> OpenRouterConfig.THINKING_SOUND.get() && waitedFor.getAsBoolean(),
                CompanionSpeech::fillerVoiceNow, CompanionVoiceAudio::speaking);
        // Through the reply queue: an answer that comes now waits for the short line instead of talking over it.
        var playing = FILLERS.say(voice, wanted, java.util.concurrent.ThreadLocalRandom.current(), (line, wav, mayStart) -> {
            CompanionDiagnostics.event("", "filler_sound", "line", voice + line);
            return CompanionVoiceAudio.play(() -> VoicePcm.decode(wav), speaker.getUUID(), speaker.level(), mayStart);
        });
        if (playing != null) playbackQueue = playing.handle((unused, error) -> null);
    }

    static SpeechEngine engine(SpeechProvider provider, String key) {
        boolean macos = MacOsVoice.macos();
        boolean localVoiceOn = macos ? OpenRouterConfig.MACOS_VOICE.get() : OpenRouterConfig.WINDOWS_VOICE.get();
        return SpeechEngine.choose(provider, key, localVoiceOn, WindowsVoice.windows(), macos);
    }

    private static CompletableFuture<Void> speak(String text, String trace, String source, boolean joke, boolean warning) {
        if (text == null || text.isBlank()) return CompletableFuture.completedFuture(null);
        SpeechProvider provider = OpenRouterConfig.SPEECH_PROVIDER.get();
        String key = OpenRouterConfig.speechKey(provider).get().trim();
        SpeechEngine engine = engine(provider, key);
        if (engine == SpeechEngine.NONE) {
            CompanionDiagnostics.event(trace, "speech_skipped", "reason", "no_speech_provider_key", "provider", provider.displayName());
            return CompletableFuture.completedFuture(null);
        }
        var speaker = CompanionVoiceAudio.speaker();
        if (!CompanionVoiceAudio.audible(speaker)) {
            CompanionDiagnostics.event(trace, "speech_skipped", "reason", "speaker_missing_or_outside_hearing_range");
            return CompletableFuture.completedFuture(null);
        }
        var speakerId = speaker.getUUID(); Object world = speaker.level();
        String line = text.length() > 1800 ? text.substring(0, 1800) : text;
        CompanionDiagnostics.event(trace, "speech_requested", "characters", text.length(), "speaker", speakerId,
                "engine", engine.name().toLowerCase(Locale.ROOT));
        String voiceId = OpenRouterConfig.speechVoiceId(provider).get().trim();
        CompletableFuture<byte[]> synthesis;
        if (joke) {
            var announcement = stored(engine, JOKE_INTRO.strip(), key, voiceId, trace, Long.MAX_VALUE);
            var story = synthesize(engine, line.substring(JOKE_INTRO.length()), key, voiceId, trace);
            synthesis = announcement.thenCombine(story, (first, second) -> {
                try { return VoicePcm.joinWithPause(first, second); }
                catch (Exception error) { throw new CompletionException(error); }
            });
        } else synthesis = warning ? warningAudio(engine, line, key, voiceId, trace) : ready(source, engine, line, key, voiceId, trace);
        if (engine == SpeechEngine.INWORLD || engine == SpeechEngine.ELEVENLABS) {
            synthesis.whenComplete((wav, error) -> tell(CLOUD_VOICE_HINT.take(error, provider + "|" + key + "|" + voiceId)));
        }
        if (warning) {
            long asked = System.currentTimeMillis();
            int mine = WARNINGS.ask();
            return synthesis.thenCompose(wav -> {
                if (System.currentTimeMillis() - asked > WARNING_LATE_MS) {
                    CompanionDiagnostics.event(trace, "speech_skipped", "reason", "warning_late");
                    return CompletableFuture.<Void>completedFuture(null);
                }
                // A creeper hissing right after «behind you»: the call behind, decoded later, must not cut the fuse warning.
                // Asked again where the sound starts: two warnings ready before the next frame would both start in it, and an older
                // one in the sound queue is not yet there to be cut (Oleg-Soroko, #391).
                return CompanionVoiceAudio.playWarning(() -> {
                    VoicePcm.Pcm pcm = WARNINGS.ready(mine, wav);
                    if (pcm == null) CompanionDiagnostics.event(trace, "speech_skipped", "reason", "warning_superseded");
                    return pcm;
                }, speakerId, world, () -> {
                    // A reply that came while a remark was being synthesized is not cut either.
                    if (CompanionWarningTurns.yields(text, isSpeaking())) {
                        CompanionDiagnostics.event(trace, "speech_skipped", "reason", "remark_while_speaking");
                        return false;
                    }
                    if (!WARNINGS.startsNow(mine)) {
                        CompanionDiagnostics.event(trace, "speech_skipped", "reason", "warning_superseded_at_start");
                        return false;
                    }
                    CompanionVoiceAudio.cut("voice_cut_for_warning");
                    CompanionSpeechBubble.sounding(trace, text);
                    return true;
                });
            });
        }
        // Reserve the playback position now, so a faster later synthesis cannot overtake this reply.
        playbackQueue = playbackQueue.handle((ignored, error) -> null)
                .thenCompose(ignored -> synthesis.thenCompose(wav -> {
                    CompanionDiagnostics.event(trace, "speech_playback_queued", "audioBytes", wav.length);
                    return CompanionVoiceAudio.playReply(() -> VoicePcm.decode(wav), speakerId, world, () -> {
                        CompanionSpeechBubble.sounding(trace, text);
                        CompanionShoutClient.giveWay();
                        return true;
                    });
                })).handle((unused, error) -> {
                    String silent = null;
                    if (error != null) {
                        silent = engine == SpeechEngine.MACOS
                                ? MacOsVoice.unavailableReason(error) : WindowsVoice.silentReason(error);
                    }
                    if (error == null) CompanionDiagnostics.event(trace, "speech_playback_finished");
                    else if (silent == null) {
                        CompanionDiagnostics.failure(trace, "speech_synthesis_or_playback", error);
                        throw error instanceof CompletionException completion ? completion : new CompletionException(error);
                    } else {
                        // A missing local voice must explain itself once rather than fail silently.
                        CompanionDiagnostics.event(trace, "speech_skipped", "reason", silent);
                        tell(engine == SpeechEngine.MACOS ? MACOS_VOICE_HINT.take() : WINDOWS_VOICE_HINT.take());
                    }
                    return null;
                });
        return playbackQueue;
    }

    /** A warning whose audio comes later than this is dropped, and an order older than this is not joined. */
    private static final long WARNING_LATE_MS = 3000;
    /** The warning lines heard in this voice (with the monsters' names there are over a hundred), in memory: the next time at once. */
    private static final CompanionShoutAudio WARNING_AUDIO = new CompanionShoutAudio(System::currentTimeMillis);
    private static String warningVoice;

    private static CompletableFuture<byte[]> warningAudio(SpeechEngine engine, String line, String key, String voiceId, String trace) {
        if (engine != SpeechEngine.INWORLD && engine != SpeechEngine.ELEVENLABS) return synthesize(engine, line, key, voiceId, trace);
        String voice = engine + "|" + voiceId + "|";
        if (!voice.equals(warningVoice)) WARNING_AUDIO.clear();
        warningVoice = voice;
        var kept = WARNING_AUDIO.get(voice + line, () -> ready("warning", engine, line, key, voiceId, trace), WARNING_LATE_MS);
        // Null for ten minutes after a failure: a shout is dropped then, a warning is still asked for.
        return kept != null ? kept : ready("warning", engine, line, key, voiceId, trace);
    }

    private static final CompanionVoiceStore STORE = new CompanionVoiceStore(
            FMLPaths.GAMEDIR.get().resolve("aicompanion").resolve("voice"), System::currentTimeMillis,
            CompanionVoiceStore.MAX_BYTES, CompanionVoiceStore.MAX_AGE_MS);

    /** {@link #synthesize}, but a ready line of a paid voice is taken from the disk, or kept there once made. */
    static CompletableFuture<byte[]> ready(String source, SpeechEngine engine, String line, String key, String voiceId, String trace) {
        if (!CompanionVoiceStore.keeps(source, line)) return synthesize(engine, line, key, voiceId, trace);
        return stored(engine, line, key, voiceId, trace, "warning".equals(source) ? WARNING_LATE_MS : Long.MAX_VALUE);
    }

    private static CompletableFuture<byte[]> stored(SpeechEngine engine, String line, String key, String voiceId, String trace, long joinMs) {
        // The voices of Windows and macOS are free.
        String sound = switch (engine) {
            case INWORLD -> InworldTtsClient.sound(voiceId);
            case ELEVENLABS -> ElevenLabsVoiceClient.sound(voiceId);
            case WINDOWS, MACOS, NONE -> null;
        };
        if (sound == null) return synthesize(engine, line, key, voiceId, trace);
        return STORE.get(engine + "|" + sound + "|" + line, () -> synthesize(engine, line, key, voiceId, trace), joinMs);
    }

    /** Why he is not heard, in the game chat; nothing for null. */
    private static void tell(String hint) {
        if (hint != null) Minecraft.getInstance().execute(() ->
                Minecraft.getInstance().gui.getChat().addMessage(Component.literal(hint).withStyle(ChatFormatting.GRAY)));
    }

    static CompletableFuture<byte[]> synthesize(SpeechEngine engine, String line, String key, String voiceId, String trace) {
        // A local voice that hangs must not hold the queue: use the cloud request timeout.
        return switch (engine) {
            case WINDOWS -> WindowsVoice.synthesize(line).orTimeout(60, TimeUnit.SECONDS);
            case MACOS -> MacOsVoice.synthesize(line).orTimeout(60, TimeUnit.SECONDS);
            case INWORLD -> limited(clients.inworldTts().synthesize(line, key, voiceId, trace), VOICE_LIMIT);
            case ELEVENLABS -> limited(clients.elevenLabsTts().synthesize(line, key, voiceId, trace), VOICE_LIMIT);
            case NONE -> throw new IllegalStateException("Speech is disabled");
        };
    }
}
