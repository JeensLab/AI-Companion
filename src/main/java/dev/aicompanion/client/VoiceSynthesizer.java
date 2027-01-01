package dev.aicompanion.client;

import java.util.concurrent.CompletableFuture;

/** Turns a companion line into audio. */
interface VoiceSynthesizer {
    CompletableFuture<byte[]> synthesize(String text, String key, String voiceId, String trace);
}
