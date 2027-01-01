package dev.aicompanion.client;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;

/** Shared HTTP JSON conventions for the model and cloud voice clients. */
final class HttpJson {
    static final String CONTENT_TYPE = "application/json";
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);

    private HttpJson() { }

    static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    }

    static HttpRequest.Builder json(HttpRequest.Builder builder) {
        return builder.header("Content-Type", CONTENT_TYPE);
    }
}
