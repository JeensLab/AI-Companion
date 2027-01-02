package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.CompanionShoutLines;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;

import java.util.concurrent.CompletableFuture;

/**
 * A battle shout in chat and by voice. Never over his phrase, an open screen or out of earshot. The audio of a line is kept in memory
 * and on disk ({@link CompanionVoiceStore}), so the player's provider is asked once per voice for each line of the bank; after a
 * failure nothing is asked for ten minutes.
 */
public final class CompanionShoutClient {
    private static final CompanionShoutLines LINES = new CompanionShoutLines();
    private static final CompanionShoutAudio AUDIO = new CompanionShoutAudio(System::currentTimeMillis);

    private CompanionShoutClient() { }

    /** A shout may be said only in the world, unpaused, with both switches, in earshot and over no other speech. */
    public static boolean allowed(CompanionShoutAudio.Moment moment, boolean speaking) {
        return moment.allows(0) && !speaking;
    }

    static void say(CompanionEntity speaker, CompanionShoutLines.Kind kind) {
        if (!allowed(moment(speaker), CompanionSpeech.isSpeaking() || CompanionVoiceAudio.speaking())) return;
        String line = LINES.pick(kind, OpenRouterConfig.SWEARING.get(), java.util.concurrent.ThreadLocalRandom.current());
        if (line == null) return;
        String trace = CompanionDiagnostics.newTrace();
        announce(line, trace, new ShoutOutput() {
            @Override public void chat(String said, String at) { CompanionChatScreen.shout(said, at); }
            @Override public CompletableFuture<Void> voice(String said, String at) { return CompanionShoutClient.voice(speaker, said, at); }
            @Override public void bubble(String said, String at, CompletableFuture<Void> heard) {
                CompanionSpeechBubble.said(said, said, at, heard);
            }
        });
    }

    /** Where a said shout goes: the chat line, its voice and the bubble, always in that order. */
    public interface ShoutOutput {
        void chat(String line, String trace);
        CompletableFuture<Void> voice(String line, String trace);
        void bubble(String line, String trace, CompletableFuture<Void> voice);
    }

    public static void announce(String line, String trace, ShoutOutput output) {
        output.chat(line, trace);
        var voice = output.voice(line, trace);
        output.bubble(line, trace, voice);
    }

    /** The engine and the memory key of one line: the same voice and line are ordered once. */
    public record VoiceOrder(SpeechEngine engine, String voiceId, String cacheKey) {
        public boolean silent() { return engine == SpeechEngine.NONE; }
    }

    public static VoiceOrder order(SpeechEngine engine, String voiceId, String line) {
        String voice = voiceId == null ? "" : voiceId.trim();
        return new VoiceOrder(engine, voice, engine + "|" + voice + "|" + line);
    }

    private static CompanionShoutAudio.Moment moment(CompanionEntity speaker) {
        var client = Minecraft.getInstance();
        return new CompanionShoutAudio.Moment(client.screen != null, client.isPaused(), OpenRouterConfig.BATTLE_SHOUTS.get(),
                OpenRouterConfig.AUTONOMOUS_SPEECH.get(), CompanionVoiceAudio.audible(speaker));
    }

    private static CompletableFuture<Void> voice(CompanionEntity speaker, String line, String trace) {
        var none = CompletableFuture.<Void>completedFuture(null);
        SpeechProvider provider = OpenRouterConfig.SPEECH_PROVIDER.get();
        String key = OpenRouterConfig.speechKey(provider).get().trim();
        SpeechEngine engine = CompanionSpeech.engine(provider, key);
        if (engine == SpeechEngine.NONE) return none;
        var order = order(engine, OpenRouterConfig.speechVoiceId(provider).get(), line);
        var audio = AUDIO.get(order.cacheKey(), () -> CompanionSpeech.ready("shout", order.engine(), line, key, order.voiceId(), trace));
        if (audio == null) return none;
        var inTime = AUDIO.mayStart(() -> moment(speaker));
        var id = speaker.getUUID();
        Object world = speaker.level();
        // Not in the reply queue: an answer never waits for a shout, and a shout that comes late or into his phrase is dropped.
        return audio.thenCompose(wav -> {
            var playing = CompanionVoiceAudio.play(() -> VoicePcm.decode(wav), id, world, () -> {
                if (!inTime.getAsBoolean() || CompanionSpeech.isSpeaking() || CompanionVoiceAudio.speaking()) return false;
                CompanionSpeechBubble.sounding(trace, line);
                return true;
            });
            AUDIO.sounding(playing);
            return playing;
        }).exceptionally(error -> {
            CompanionDiagnostics.failure(trace, "shout_voice", error);
            return null;
        });
    }

    /** Asked where an ordinary reply starts to sound (CompanionSpeech). */
    public static void giveWay() { AUDIO.giveWay(); }
}
