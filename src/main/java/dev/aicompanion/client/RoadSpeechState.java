package dev.aicompanion.client;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** The queue and clock the road questions depend on, kept by the caller instead of static fields. */
public final class RoadSpeechState {
    private static final long NEVER = Long.MIN_VALUE / 2;

    private final LongSupplier clock;
    private volatile BooleanSupplier idle;
    private long spokeAt = NEVER;

    public RoadSpeechState(BooleanSupplier idle, LongSupplier clock) {
        this.idle = idle;
        this.clock = clock;
    }

    void useIdle(BooleanSupplier idle) {
        this.idle = idle;
    }

    boolean idle() {
        return idle.getAsBoolean();
    }

    long sinceModel() {
        return spokeAt == NEVER ? Long.MAX_VALUE : (clock.getAsLong() - spokeAt) / 1_000_000_000L;
    }

    void modelSpoke() {
        spokeAt = clock.getAsLong();
    }

    void forgotTalk(long quietNanos) {
        spokeAt = clock.getAsLong() - quietNanos;
    }
}
