package dev.aicompanion.client;

import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** The quiet promise retry keeps the remaining 90 s answer window instead of starting a fresh one. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionModelRetryTests {
    @GameTest(template = "empty")
    public static void delayedPromiseRetriesWithOnlyTheRemainingAnswerWindow(GameTestHelper h) {
        long started = 1_000_000_000L;
        long delayed = started + Duration.ofSeconds(12).toNanos();
        AtomicReference<Duration> passed = new AtomicReference<>();
        AtomicBoolean forced = new AtomicBoolean();
        var retry = new PromiseRetry(
                force -> { forced.set(force); return CompletableFuture.completedFuture(new JsonObject()); },
                response -> new CompanionReply("План принят.", List.of()),
                reply -> reply,
                new CompanionReply("Не понял, что сделать — скажи ещё раз.", List.of()),
                "test", () -> delayed,
                new PromiseRetry.Limiter() {
                    @Override
                    public <T> CompletableFuture<T> bound(CompletableFuture<T> call, Duration limit, String message) {
                        passed.set(limit);
                        return call;
                    }
                });
        CompanionReply reply = retry.after(started).join();
        h.assertTrue(Duration.ofSeconds(78).equals(passed.get()), "The retry got another window: " + passed.get());
        h.assertTrue(forced.get(), "The retry did not force the plan");
        h.assertTrue(reply.text().equals("План принят."), "The retried answer was lost");
        h.assertTrue(PromiseRetry.window(started, started + Duration.ofSeconds(90).toNanos()).isZero(),
                "The window went negative past the answer cap");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aQuickPromiseStillGetsItsRetry(GameTestHelper h) {
        long started = 5_000_000_000L;
        AtomicBoolean retried = new AtomicBoolean();
        var retry = new PromiseRetry(
                force -> { retried.set(force); return CompletableFuture.completedFuture(new JsonObject()); },
                response -> new CompanionReply("", List.of()),
                reply -> new CompanionReply("Готово.", List.of()),
                new CompanionReply("Не понял.", List.of()),
                "test", () -> started + Duration.ofMillis(400).toNanos(),
                new PromiseRetry.Limiter() {
                    @Override
                    public <T> CompletableFuture<T> bound(CompletableFuture<T> call, Duration limit, String message) {
                        h.assertTrue(limit.equals(Duration.ofMillis(89600)), "Quick answer lost part of the remaining window: " + limit);
                        return call;
                    }
                });
        h.assertTrue(retry.after(started).join().text().equals("Готово."), "A quick promise was not retried");
        h.assertTrue(retried.get(), "The quick retry did not ask for a plan");
        h.succeed();
    }

    /** A 95 s late first answer has passed the 90 s window: the retry gets zero time and no stale plan is accepted. */
    @GameTest(template = "empty")
    public static void aPromisePastTheAnswerWindowRetriesWithNoTimeLeft(GameTestHelper h) {
        long started = 9_000_000_000L;
        long delayed = started + Duration.ofSeconds(95).toNanos();
        AtomicReference<Duration> passed = new AtomicReference<>();
        CompletableFuture<JsonObject> retryCall = new CompletableFuture<>();
        var retry = new PromiseRetry(
                force -> retryCall,
                response -> new CompanionReply("План принят.", List.of()),
                reply -> reply,
                new CompanionReply("Не понял, что сделать — скажи ещё раз.", List.of()),
                "test", () -> delayed,
                new PromiseRetry.Limiter() {
                    @Override
                    public <T> CompletableFuture<T> bound(CompletableFuture<T> call, Duration limit, String message) {
                        passed.set(limit);
                        return limit.isZero() ? CompletableFuture.failedFuture(new TimeoutException(message)) : call;
                    }
                });
        CompanionReply reply = retry.after(started).join();
        h.assertTrue(Duration.ZERO.equals(passed.get()), "Past the answer cap the retry got a fresh window: " + passed.get());
        h.assertTrue(reply.text().equals("Не понял, что сделать — скажи ещё раз."), "A stale retry answer was accepted");
        h.assertTrue(PromiseRetry.window(started, delayed).isZero(), "The window went negative past the answer cap");
        h.succeed();
    }

    /** A failed quiet retry never reaches the player as an error: he says plainly that he did not understand. */
    @GameTest(template = "empty")
    public static void aFailedQuietRetryFallsBackToTheHonestReply(GameTestHelper h) {
        long started = 1_000_000_000L;
        var retry = new PromiseRetry(
                force -> CompletableFuture.failedFuture(new IllegalStateException("model offline")),
                response -> new CompanionReply("План принят.", List.of()),
                reply -> reply,
                new CompanionReply("Не понял, что сделать — скажи ещё раз.", List.of()),
                "test", () -> started,
                new PromiseRetry.Limiter() {
                    @Override
                    public <T> CompletableFuture<T> bound(CompletableFuture<T> call, Duration limit, String message) {
                        return call;
                    }
                });
        CompanionReply reply = retry.after(started).join();
        h.assertTrue(reply.text().equals("Не понял, что сделать — скажи ещё раз."), "A failed retry did not fall back honestly: " + reply.text());
        h.succeed();
    }

    /** Cancelling the request during the quiet retry stays a cancellation; it is never turned into a polite reply. */
    @GameTest(template = "empty")
    public static void aCancelledQuietRetryStaysCancelled(GameTestHelper h) {
        long started = 1_000_000_000L;
        var retry = new PromiseRetry(
                force -> CompletableFuture.failedFuture(new CancellationException("player cancelled")),
                response -> new CompanionReply("План принят.", List.of()),
                reply -> reply,
                new CompanionReply("Не понял, что сделать — скажи ещё раз.", List.of()),
                "test", () -> started,
                new PromiseRetry.Limiter() {
                    @Override
                    public <T> CompletableFuture<T> bound(CompletableFuture<T> call, Duration limit, String message) {
                        return call;
                    }
                });
        Throwable failure;
        try { retry.after(started).join(); failure = null; }
        catch (Throwable thrown) { failure = thrown; }
        boolean cancelled = failure instanceof CancellationException
                || failure instanceof CompletionException && failure.getCause() instanceof CancellationException;
        h.assertTrue(cancelled, "Cancellation was swallowed or replaced: " + failure);
        h.succeed();
    }
}
