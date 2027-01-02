package dev.aicompanion.client;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Local HTTP stubs and error bodies shared by the voice and key tests; no request leaves the loopback. */
final class VoiceTestsHttp {
    private VoiceTestsHttp() { }

    /** An OpenAI-style error body with one message, as a server or a proxy repeats it. */
    static String error(String words) {
        var message = new com.google.gson.JsonObject();
        message.addProperty("message", words);
        var body = new com.google.gson.JsonObject();
        body.add("error", message);
        return body.toString();
    }

    /** A started loopback server answering every request with this status and body; authorization receives the header it read. */
    static com.sun.net.httpserver.HttpServer serve(int status, String body, Consumer<String> authorization) throws java.io.IOException {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            if (authorization != null) authorization.accept(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            byte[] reply = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
        return server;
    }

    static String address(com.sun.net.httpserver.HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** What the player reads when his own server gives this answer. */
    static String told(int status, String body, String key, String query) throws Exception {
        var stub = serve(status, body, null);
        try {
            var own = java.net.URI.create(address(stub) + "/v1/chat/completions" + query);
            return OpenRouterClient.post(own, new com.google.gson.JsonObject(), false, "test", false, key).orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .handle((answer, failure) -> failure == null ? "" : (failure.getCause() == null ? failure : failure.getCause()).getMessage()).join();
        } finally {
            stub.stop(0);
        }
    }
}
