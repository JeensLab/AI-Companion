package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionModelChoices;
import dev.aicompanion.client.ModelCatalogueClient;
import dev.aicompanion.client.OpenRouterClient;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** The «Выбрать» list next to «Модель»: what of OpenRouter's catalogue reaches the player, read from a saved reply, no network. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionModelChoicesTests {
    private static String model(String id, long created, String prompt, String completion, String params) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"created\":" + created + ",\"context_length\":131072,"
                + "\"pricing\":{\"prompt\":\"" + prompt + "\",\"completion\":\"" + completion + "\"},"
                + "\"supported_parameters\":[" + params + "]}";
    }

    @GameTest(template = "empty")
    public static void theLiveListKeepsCheapToolModelsNewestFirst(GameTestHelper h) {
        String tools = "\"temperature\",\"tools\",\"tool_choice\"";
        String json = "{\"data\":[" + String.join(",",
                model("old/cheap", 100, "0.0000001", "0.0000002", tools),
                model("new/cheap", 300, "0.0000001", "0.0000002", tools),
                model("mid/cheap", 200, "0.0000002", "0.0000005", tools),
                model("no/tools", 400, "0.0000001", "0.0000001", "\"temperature\""),
                model("dear/output", 500, "0.0000001", "0.00002", tools),
                model("dear/input", 500, "0.000003", "0.0000001", tools),
                model("free/one:free", 600, "0", "0", tools),
                model("batch/one:batch", 600, "0.0000001", "0.0000001", tools),
                model("~alias/latest", 600, "0.0000001", "0.0000001", tools),
                model("openrouter/auto", 600, "-1", "-1", tools),
                model("nan/price", 600, "NaN", "0.0000001", tools),
                model("new/cheap", 300, "0.0000001", "0.0000002", tools),
                model("bad§cid/x", 600, "0.0000001", "0.0000001", tools),
                model(CompanionModelChoices.VERIFIED.get(0).id(), 700, "0.0000001", "0.0000001", tools),
                "{\"id\":\"broken/entry\",\"created\":800,\"supported_parameters\":[\"tools\"]}",
                "\"not an object\"") + "]}";
        List<CompanionModelChoices.Choice> live = CompanionModelChoices.live(json);
        List<String> ids = live.stream().map(CompanionModelChoices.Choice::id).toList();
        h.assertTrue(ids.equals(List.of("new/cheap", "mid/cheap", "old/cheap")),
                "Wanted the cheap tool models newest first, without free, batch, aliases, the router, dear ones or the verified one: " + ids);
        h.assertTrue(live.get(1).note().equals("не проверено, $0.20 / $0.50 за 1M"), "A live model is not marked unverified with its price per million tokens: " + live.get(1).note());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theLiveListIsCappedAndABrokenReplyGivesNoLiveModels(GameTestHelper h) {
        StringBuilder json = new StringBuilder("{\"data\":[");
        for (int i = 0; i < 30; i++) json.append(i == 0 ? "" : ",").append(model("m/" + i, i, "0.0000001", "0.0000001", "\"tools\""));
        List<CompanionModelChoices.Choice> live = CompanionModelChoices.live(json.append("]}").toString());
        h.assertTrue(live.size() == CompanionModelChoices.LIVE_LIMIT && live.get(0).id().equals("m/29"),
                "The live list is not the newest " + CompanionModelChoices.LIVE_LIMIT + ": " + live.size());
        for (String broken : new String[]{"", "not json", "[]", "{\"data\":{}}", "{\"error\":{\"code\":502}}"}) {
            h.assertTrue(CompanionModelChoices.live(broken).isEmpty(), "A broken reply produced models: " + broken);
        }
        h.assertTrue(!CompanionModelChoices.VERIFIED.isEmpty() && CompanionModelChoices.VERIFIED.stream()
                        .allMatch(c -> c.id().contains("/") && c.note().startsWith("проверено")),
                "The verified models must be OpenRouter IDs marked «проверено»");
        h.succeed();
    }

    /** The catalogue endpoint follows the client's OpenRouter base; a good reply is cached for the next opening. */
    @GameTest(template = "empty")
    public static void theCatalogueClientCachesAGoodReplyAndBuildsItsUriFromOpenRouter(GameTestHelper h) throws Exception {
        h.assertTrue(CompanionModelChoices.catalogueUri().equals(URI.create(OpenRouterClient.OPENROUTER_BASE
                        + "/models?supported_parameters=tools")), "The catalogue URI does not use the OpenRouter base URL");
        h.assertTrue(ModelCatalogueClient.REQUEST_TIMEOUT.equals(Duration.ofSeconds(15)), "The catalogue timeout changed");
        String body = "{\"data\":[" + model("cheap/one", 10, "0.0000001", "0.0000001", "\"tools\"") + "]}";
        AtomicInteger requests = new AtomicInteger();
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/models", exchange -> {
            requests.incrementAndGet();
            byte[] reply = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
        try {
            ModelCatalogueClient client = new ModelCatalogueClient(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/models"));
            List<CompanionModelChoices.Choice> first = client.fetch().get(10, TimeUnit.SECONDS);
            List<CompanionModelChoices.Choice> second = client.fetch().get(10, TimeUnit.SECONDS);
            h.assertTrue(first.size() == 1 && first.getFirst().id().equals("cheap/one"), "A good reply gave no model: " + first);
            h.assertTrue(second.equals(first) && requests.get() == 1, "The cached reply was not reused: " + requests.get());
        } finally {
            server.stop(0);
        }
        h.succeed();
    }

    /** An empty, failed or broken reply keeps the verified list and does not stop the next fetch from asking again. */
    @GameTest(template = "empty")
    public static void anEmptyOrFailedCatalogueReplyAllowsAnotherRequestAndKeepsVerified(GameTestHelper h) throws Exception {
        h.assertTrue(CompanionModelChoices.displayedWith(null).equals(CompanionModelChoices.VERIFIED)
                        && CompanionModelChoices.displayedWith(List.of()).equals(CompanionModelChoices.VERIFIED),
                "An empty live list must still show the verified models");
        String good = "{\"data\":[" + model("cheap/two", 20, "0.0000001", "0.0000001", "\"tools\"") + "]}";
        var statuses = new java.util.concurrent.ConcurrentLinkedQueue<String[]>();
        statuses.add(new String[]{"200", "{\"data\":[]}"});
        statuses.add(new String[]{"200", good});
        statuses.add(new String[]{"500", "{\"error\":{\"code\":500}}"});
        statuses.add(new String[]{"200", good});
        statuses.add(new String[]{"200", "{\"data\":{}}"});
        statuses.add(new String[]{"200", good});
        AtomicInteger requests = new AtomicInteger();
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/models", exchange -> {
            requests.incrementAndGet();
            String[] reply = statuses.poll();
            if (reply == null) reply = new String[]{"500", "{\"error\":{}}"};
            byte[] bytes = reply[1].getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(Integer.parseInt(reply[0]), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/models");
            for (int round = 0; round < 3; round++) {
                ModelCatalogueClient client = new ModelCatalogueClient(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(), uri);
                List<CompanionModelChoices.Choice> empty = client.fetch().get(10, TimeUnit.SECONDS);
                h.assertTrue(empty.isEmpty() && requests.get() == round * 2 + 1, "A bad reply gave models or no request: " + empty + " / " + requests.get());
                List<CompanionModelChoices.Choice> models = client.fetch().get(10, TimeUnit.SECONDS);
                h.assertTrue(models.size() == 1 && models.getFirst().id().equals("cheap/two") && requests.get() == round * 2 + 2,
                        "A retry after a bad reply did not ask again or gave no models: " + models + " / " + requests.get());
                List<CompanionModelChoices.Choice> shown = CompanionModelChoices.displayedWith(models);
                h.assertTrue(shown.containsAll(CompanionModelChoices.VERIFIED) && shown.contains(models.getFirst()),
                        "The verified models are lost next to live ones");
            }
        } finally {
            server.stop(0);
        }
        int port;
        try (var probe = new java.net.ServerSocket(0)) { port = probe.getLocalPort(); }
        URI retryUri = URI.create("http://127.0.0.1:" + port + "/models");
        ModelCatalogueClient afterFailure = new ModelCatalogueClient(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build(), retryUri);
        h.assertTrue(afterFailure.fetch().get(10, TimeUnit.SECONDS).isEmpty(), "A transport failure gave models");
        AtomicInteger recoveredRequests = new AtomicInteger();
        var recovered = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", port), 0);
        recovered.createContext("/models", exchange -> {
            recoveredRequests.incrementAndGet();
            byte[] bytes = good.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        recovered.start();
        try {
            List<CompanionModelChoices.Choice> retried = afterFailure.fetch().get(10, TimeUnit.SECONDS);
            h.assertTrue(retried.size() == 1 && recoveredRequests.get() == 1, "A transport failure did not allow another request");
        } finally {
            recovered.stop(0);
        }
        h.succeed();
    }
}
