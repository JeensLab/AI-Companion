package dev.aicompanion.client;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** The made audio of the shouts, one request per voice and line. No Minecraft classes here: a GameTest checks it. */
public final class CompanionShoutAudio {
    /** After a failure (a wrong key, a quota, no network) nothing is ordered for this long. */
    public static final long RETRY_MS = 600_000;
    /** A shout whose sound is not ready this long after the event is dropped. */
    public static final long LATE_MS = 2000;

    /** What the client looks like now: a screen open, the game paused, both switches, the player within earshot. */
    public record Moment(boolean screen, boolean paused, boolean shouts, boolean ownTalk, boolean audible) {
        /** Whether a shout asked for {@code waitedMs} ago may be said or sounded now. */
        public boolean allows(long waitedMs) {
            return !screen && !paused && shouts && ownTalk && audible && waitedMs <= LATE_MS;
        }
    }
    private final Map<String, CompletableFuture<byte[]>> audio = new HashMap<>();
    private final Map<String, Long> orderedAt = new HashMap<>();
    private final LongSupplier clock;
    private long failedAt = -RETRY_MS;
    private CompletableFuture<Void> sounding;

    public CompanionShoutAudio(LongSupplier millis) { this.clock = millis; }

    /** For a shout ordered now: asked right before its sound starts, when all that may have changed. */
    public BooleanSupplier mayStart(Supplier<Moment> now) {
        long asked = clock.getAsLong();
        return () -> now.get().allows(clock.getAsLong() - asked);
    }

    /** The playback of the shout just started. */
    public synchronized void sounding(CompletableFuture<Void> playing) { sounding = playing; }

    /** A reply of his is about to sound: the shout ends, and only the shout, a warning is left alone. */
    public synchronized void giveWay() {
        if (sounding != null) sounding.complete(null);
        sounding = null;
    }

    /** The audio under this key, ordered when there is none; null while ordering is off after a failure. */
    public CompletableFuture<byte[]> get(String key, Supplier<CompletableFuture<byte[]>> synthesize) {
        return get(key, synthesize, Long.MAX_VALUE);
    }

    /** {@code joinMs}: an order still unanswered after this long is not joined, the line is asked anew (a warning cannot wait). */
    public synchronized CompletableFuture<byte[]> get(String key, Supplier<CompletableFuture<byte[]>> synthesize, long joinMs) {
        var made = audio.get(key);
        if (made != null && (made.isDone() || clock.getAsLong() - orderedAt.get(key) < joinMs)) return made;
        audio.remove(key);
        if (clock.getAsLong() - failedAt < RETRY_MS) return null;
        CompletableFuture<byte[]> ordered;
        try { ordered = synthesize.get(); }
        catch (RuntimeException error) { failedAt = clock.getAsLong(); return null; }
        audio.put(key, ordered);
        orderedAt.put(key, clock.getAsLong());
        ordered.whenComplete((wav, error) -> {
            if (error != null) synchronized (this) { if (audio.remove(key, ordered)) failedAt = clock.getAsLong(); }
        });
        return ordered;
    }

    /** Lets the made audio go: after a change of voice the lines of the former one are only held for nothing. */
    public synchronized void clear() { audio.clear(); }
}
