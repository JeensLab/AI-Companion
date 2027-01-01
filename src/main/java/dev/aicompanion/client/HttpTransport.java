package dev.aicompanion.client;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;

/** One asynchronous HTTP call; tests can replace the network with a stub transport. */
interface HttpTransport {
    <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler);

    static HttpTransport of(HttpClient client) {
        return new HttpTransport() {
            @Override
            public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
                return client.sendAsync(request, handler);
            }
        };
    }
}
