package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.CompanionShoutLines;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;

/**
 * A battle shout in chat and by voice. Never over his phrase, an open screen or out of earshot. The audio of a line is kept in memory
 * and on disk ({@link CompanionVoiceStore}), so the player's provider is asked once per voice for each line of the bank; after a
 * failure nothing is asked for ten minutes.
 */
final class CompanionShoutClient {
    private static final CompanionShoutLines LINES = new CompanionShoutLines();
    private static final CompanionShoutAudio AUDIO = new CompanionShoutAudio(System::currentTimeMillis);

    private CompanionShoutClient() { }

    static void say(CompanionEntity speaker, CompanionShoutLines.Kind kind) {
        if (!moment(speaker).allows(0) || CompanionSpeech.isSpeaking() || CompanionVoiceAudio.speaking()) return;
        String line = LINES.pick(kind, OpenRouterConfig.SWEARING.get(), java.util.concurrent.ThreadLocalRandom.current());
        if (line == null) return;
        String trace = CompanionDiagnostics.newTrace();
        CompanionChatScreen.shout(line, trace);
        var voice = voice(speaker, line, trace);
        CompanionSpeechBubble.said(line, line, trace, voice);
    }

    private static CompanionShoutAudio.Moment moment(CompanionEntity speaker) {
        var client = Minecraft.getInstance();
        return new CompanionShoutAudio.Moment(client.screen != null, client.isPaused(), OpenRouterConfig.BATTLE_SHOUTS.get(),
                OpenRouterConfig.AUTONOMOUS_SPEECH.get(), CompanionVoiceAudio.audible(speaker));
    }

    private static java.util.concurrent.CompletableFuture<Void> voice(CompanionEntity speaker, String line, String trace) {
        var none = java.util.concurrent.CompletableFuture.<Void>completedFuture(null);
        SpeechProvider provider = OpenRouterConfig.SPEECH_PROVIDER.get();
        String key = OpenRouterConfig.speechKey(provider).get().trim();
        SpeechEngine engine = CompanionSpeech.engine(provider, key);
        if (engine == SpeechEngine.NONE) return none;
        String voiceId = OpenRouterConfig.speechVoiceId(provider).get().trim();
        var audio = AUDIO.get(engine + "|" + voiceId + "|" + line, () -> CompanionSpeech.ready("shout", engine, line, key, voiceId, trace));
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
    static void giveWay() { AUDIO.giveWay(); }
}
