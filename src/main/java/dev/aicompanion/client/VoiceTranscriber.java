package dev.aicompanion.client;

import java.util.concurrent.CompletableFuture;

/** Turns recorded player speech into text. */
interface VoiceTranscriber {
    CompletableFuture<String> transcribe(byte[] audio, String key);
}
