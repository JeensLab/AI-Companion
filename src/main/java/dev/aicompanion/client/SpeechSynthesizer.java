package dev.aicompanion.client;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Voices a line: one adapter per speech engine, with its own timeout and cached-sound key. */
interface SpeechSynthesizer {
    CompletableFuture<byte[]> synthesize(String line, String key, String voiceId, String trace);

    /** The key the synthesized audio is cached under; null for the free local voices. */
    String sound(String voiceId);
}
