package dev.aicompanion.client;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Picks the transcriber and synthesizer for a chosen provider or engine; the only provider switch in speech. */
final class SpeechProviders {
    /** A local voice that hangs must not hold the queue: it uses the cloud request timeout. */
    private static final Duration LOCAL_VOICE_LIMIT = Duration.ofSeconds(60);
    /** Longer: a slow line that is still arriving is worth hearing. */
    private static final Duration VOICE_LIMIT = Duration.ofSeconds(120);

    private static final SpeechTranscriber INWORLD_TRANSCRIBER = InworldSttClient::transcribe;
    private static final SpeechTranscriber ELEVENLABS_TRANSCRIBER = ElevenLabsVoiceClient::transcribe;
    private static final SpeechTranscriber OPENROUTER_TRANSCRIBER = OpenRouterSttClient::transcribe;

    private static final SpeechSynthesizer WINDOWS = new LocalSynthesizer(WindowsVoice::synthesize);
    private static final SpeechSynthesizer MACOS = new LocalSynthesizer(MacOsVoice::synthesize);
    private static final SpeechSynthesizer INWORLD = new CloudSynthesizer(InworldTtsClient::synthesize, InworldTtsClient::sound);
    private static final SpeechSynthesizer ELEVENLABS = new CloudSynthesizer(ElevenLabsVoiceClient::synthesize, ElevenLabsVoiceClient::sound);

    private SpeechProviders() { }

    static SpeechTranscriber transcriber(SpeechListener listener) {
        return switch (listener) {
            case INWORLD -> INWORLD_TRANSCRIBER;
            case ELEVENLABS -> ELEVENLABS_TRANSCRIBER;
            case OPENROUTER -> OPENROUTER_TRANSCRIBER;
            case NONE -> throw new IllegalStateException("No listener");
        };
    }

    static SpeechSynthesizer synthesizer(SpeechEngine engine) {
        return switch (engine) {
            case WINDOWS -> WINDOWS;
            case MACOS -> MACOS;
            case INWORLD -> INWORLD;
            case ELEVENLABS -> ELEVENLABS;
            case NONE -> throw new IllegalStateException("Speech is disabled");
        };
    }

    @FunctionalInterface
    private interface LocalVoice {
        CompletableFuture<byte[]> synthesize(String line);
    }

    /** A free system voice: only its own timeout, and no cached sound key. */
    private record LocalSynthesizer(LocalVoice voice) implements SpeechSynthesizer {
        @Override public CompletableFuture<byte[]> synthesize(String line, String key, String voiceId, String trace) {
            return voice.synthesize(line).orTimeout(LOCAL_VOICE_LIMIT.toSeconds(), TimeUnit.SECONDS);
        }
        @Override public String sound(String voiceId) { return null; }
    }

    @FunctionalInterface
    private interface CloudTts {
        CompletableFuture<byte[]> synthesize(String line, String key, String voiceId, String trace);
    }

    @FunctionalInterface
    private interface SoundKey {
        String sound(String voiceId);
    }

    /** A paid cloud voice: the whole call is bounded, and its audio is cached under the provider's sound key. */
    private record CloudSynthesizer(CloudTts tts, SoundKey sounds) implements SpeechSynthesizer {
        @Override public CompletableFuture<byte[]> synthesize(String line, String key, String voiceId, String trace) {
            return CompanionSpeech.limited(tts.synthesize(line, key, voiceId, trace), VOICE_LIMIT);
        }
        @Override public String sound(String voiceId) { return sounds.sound(voiceId); }
    }
}
