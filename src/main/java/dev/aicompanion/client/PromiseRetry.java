package dev.aicompanion.client;

import com.google.gson.JsonObject;
import dev.aicompanion.CompanionDiagnostics;

import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import java.util.function.LongSupplier;

/** The one quiet retry after a promise without a plan, bounded by what is left of the answer window. */
final class PromiseRetry {
    interface Limiter {
        <T> CompletableFuture<T> bound(CompletableFuture<T> call, Duration limit, String message);
    }

    private final Function<Boolean, CompletableFuture<JsonObject>> ask;
    private final Function<JsonObject, CompanionReply> decode;
    private final Function<CompanionReply, CompanionReply> accept;
    private final CompanionReply honest;
    private final String trace;
    private final LongSupplier clock;
    private final Limiter limiter;

    PromiseRetry(Function<Boolean, CompletableFuture<JsonObject>> ask, Function<JsonObject, CompanionReply> decode,
                 Function<CompanionReply, CompanionReply> accept, CompanionReply honest, String trace,
                 LongSupplier clock, Limiter limiter) {
        this.ask = ask;
        this.decode = decode;
        this.accept = accept;
        this.honest = honest;
        this.trace = trace;
        this.clock = clock;
        this.limiter = limiter;
    }

    /** The retry gets only what is left of the answer cap since the first request, never a negative window. */
    static Duration window(long startedNanos, long nowNanos) {
        Duration remaining = OpenRouterClient.ANSWER_LIMIT.minusNanos(Math.max(0, nowNanos - startedNanos));
        return remaining.isNegative() ? Duration.ZERO : remaining;
    }

    CompletableFuture<CompanionReply> after(long startedNanos) {
        Duration remaining = window(startedNanos, clock.getAsLong());
        return limiter.bound(ask.apply(true), remaining, OpenRouterClient.timeoutNote()).thenApply(again -> {
            CompanionReply retried = decode.apply(again);
            return accept.apply(retried);
        }).exceptionally(error -> {
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            if (cause instanceof CancellationException cancelled) throw cancelled;
            CompanionDiagnostics.failure(trace, "model_promise_retry", cause);
            return honest;
        });
    }
}
