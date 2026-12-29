package dev.aicompanion.client;

import com.sun.net.httpserver.HttpServer;
import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** A voice service that goes silent in the middle of an answer. Only a stub on this computer is called. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionVoiceStallTests {
    @GameTest(template = "empty")
    public static void aVoiceAnswerThatStallsAfterTheHeadersEnds(GameTestHelper h) throws Exception {
        var release = new CountDownLatch(1);
        var hungUp = new CompletableFuture<Boolean>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var threads = Executors.newCachedThreadPool();
        server.setExecutor(threads);
        server.createContext("/stall", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            var body = exchange.getResponseBody();
            body.write(new byte[50]);
            body.flush();
            try {
                release.await(20, TimeUnit.SECONDS);
                // The late rest of the answer: it fails once the client has dropped the call.
                for (int i = 0; i < 100; i++) { body.write(new byte[8192]); body.flush(); Thread.sleep(10); }
                hungUp.complete(false);
            } catch (IOException closed) {
                hungUp.complete(true);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.createContext("/ok", exchange -> {
            exchange.sendResponseHeaders(200, 2);
            exchange.getResponseBody().write("ok".getBytes());
            exchange.close();
        });
        server.start();
        try {
            var http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            var plain = call(http, base + "/stall");
            var limited = CompanionSpeech.limited(call(http, base + "/stall"), Duration.ofSeconds(1));
            Throwable failure = null;
            try { limited.get(3, TimeUnit.SECONDS); }
            catch (ExecutionException ended) { failure = ended.getCause(); }
            catch (TimeoutException stillWaiting) { h.fail("The stalled answer is still awaited: the voice queue would hold for ever"); }
            h.assertTrue(failure instanceof TimeoutException, "Wrong failure: " + failure);
            h.assertTrue(!plain.isDone(), "The request timeout now covers the body: the limit is not needed");
            h.assertTrue(new CloudVoiceHint().take(failure, "s") != null, "He is silent without a word in the chat");
            release.countDown();
            h.assertTrue(hungUp.get(10, TimeUnit.SECONDS), "The timed out call was not dropped");
            h.assertTrue(limited.isCompletedExceptionally(), "A late answer replaced the failure");
            h.assertTrue("ok".equals(CompanionSpeech.limited(call(http, base + "/ok"), Duration.ofSeconds(5)).get(6, TimeUnit.SECONDS)),
                    "The next answer was broken");
            plain.cancel(true);
        } finally {
            release.countDown();
            server.stop(0);
            threads.shutdownNow();
        }
        h.succeed();
    }

    /** The same shape as the voice clients: the request timeout, then a stage on the client's future. */
    private static CompletableFuture<String> call(HttpClient http, String address) {
        var request = HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofMillis(800)).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(HttpResponse::body);
    }
}
