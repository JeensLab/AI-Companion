package dev.aicompanion.client;

import java.util.concurrent.CompletableFuture;

/** Turns a recorded phrase into text: one adapter per speech-recognition provider. */
interface SpeechTranscriber {
    CompletableFuture<String> transcribe(byte[] audio, String key);
}
