package dev.aicompanion.client;

/** The cloud voice adapters CompanionSpeech uses; tests can supply their own with a stub transport. */
record VoiceClients(VoiceTranscriber inworldStt, VoiceTranscriber elevenLabsStt, VoiceTranscriber openRouterStt,
                    VoiceSynthesizer inworldTts, VoiceSynthesizer elevenLabsTts) {
    static final VoiceClients DEFAULT = new VoiceClients(InworldSttClient.DEFAULT, ElevenLabsVoiceClient.DEFAULT,
            OpenRouterSttClient.DEFAULT, InworldTtsClient.DEFAULT, ElevenLabsVoiceClient.DEFAULT);
}
