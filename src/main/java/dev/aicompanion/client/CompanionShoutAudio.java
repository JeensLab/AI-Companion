package dev.aicompanion.client;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** The made audio of the shouts, one request per voice and line. No Minecraft classes here: a GameTest checks it. */
public final class CompanionShoutAudio {
    /** After a failure (a wrong key, a quota, no network) nothing is ordered for this long. */
    public static final long RETRY_MS = 600_000;
    private final Map<String, CompletableFuture<byte[]>> audio = new HashMap<>();
    private final LongSupplier clock;
    private long failedAt = -RETRY_MS;

    public CompanionShoutAudio(LongSupplier millis) { this.clock = millis; }

    /** The audio under this key, ordered when there is none; null while ordering is off after a failure. */
    public synchronized CompletableFuture<byte[]> get(String key, Supplier<CompletableFuture<byte[]>> synthesize) {
        var made = audio.get(key);
        if (made != null) return made;
        if (clock.getAsLong() - failedAt < RETRY_MS) return null;
        CompletableFuture<byte[]> ordered;
        try { ordered = synthesize.get(); }
        catch (RuntimeException error) { failedAt = clock.getAsLong(); return null; }
        audio.put(key, ordered);
        ordered.whenComplete((wav, error) -> {
            if (error != null) synchronized (this) { if (audio.remove(key, ordered)) failedAt = clock.getAsLong(); }
        });
        return ordered;
    }
}
