package dev.aicompanion.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Fetches OpenRouter's model catalogue with an injected transport, URI and an instance cache. */
public final class ModelCatalogueClient {
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final int HTTP_OK = 200;
    private final HttpClient transport;
    private final URI catalogueUri;
    /** One request per client; a failed or empty one is forgotten, so reopening the list asks again. */
    private CompletableFuture<List<CompanionModelChoices.Choice>> cached;

    public ModelCatalogueClient(HttpClient transport, URI catalogueUri) {
        this.transport = transport;
        this.catalogueUri = catalogueUri;
    }

    /** The live part, off the game thread; empty without network or on a broken reply — the verified ones still show. */
    public synchronized CompletableFuture<List<CompanionModelChoices.Choice>> fetch() {
        if (cached == null || (cached.isDone() && cached.join().isEmpty())) {
            HttpRequest request = HttpRequest.newBuilder(catalogueUri).timeout(REQUEST_TIMEOUT).GET().build();
            cached = transport.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> response.statusCode() == HTTP_OK
                            ? CompanionModelChoices.live(response.body()) : List.<CompanionModelChoices.Choice>of())
                    .exceptionally(failure -> List.of());
        }
        return cached;
    }
}
