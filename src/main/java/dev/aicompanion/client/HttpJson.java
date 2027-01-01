package dev.aicompanion.client;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;

/** Shared HTTP JSON conventions for the model and cloud voice clients. */
final class HttpJson {
    /** The Chat Completions path shared by endpoint normalization and provider-key hiding. */
    static final String CHAT_COMPLETIONS = "/chat/completions";
    static final String CONTENT_TYPE = "application/json";
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);

    private HttpJson() { }

    /** One shared client for the model and cloud voice calls; its threads start at the first request. */
    static HttpClient client() {
        return Holder.CLIENT;
    }

    private static final class Holder {
        static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    }

    static HttpRequest.Builder json(HttpRequest.Builder builder) {
        return builder.header("Content-Type", CONTENT_TYPE);
    }
}
