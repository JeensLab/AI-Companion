package dev.aicompanion.client;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;

/** One asynchronous HTTP call; tests can replace the network with a stub transport. */
interface HttpTransport {
    <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler);

    /** The shared client is looked up only when a call is really sent. */
    static HttpTransport shared() {
        return new HttpTransport() {
            @Override
            public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
                return HttpJson.client().sendAsync(request, handler);
            }
        };
    }
}
