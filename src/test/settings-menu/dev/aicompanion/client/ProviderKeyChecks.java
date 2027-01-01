package dev.aicompanion.client;

import java.net.URI;

/** The address and key masking must cover every part of a proxy address, not only long query values. */
public final class ProviderKeyChecks {
    private ProviderKeyChecks() { }

    public static void run() {
        String key = "lan-secret-0a9f";
        String path = ProviderKey.hidden("Invalid URL (POST /v1/TOKEN/chat/completions)", "", URI.create("https://proxy.example/v1/TOKEN/chat/completions"));
        check(!path.contains("TOKEN") && path.contains("[скрыто]"), "The token in the path stayed in the message: " + path);
        String route = ProviderKey.hidden("Invalid URL (POST /v1/chat/completions)", "", URI.create("https://proxy.example/v1/chat/completions"));
        check(route.contains("/v1/chat/completions"), "The route words of an ordinary address were hidden: " + route);
        String userInfo = ProviderKey.hidden("Cannot reach https://lanuser:lanpass@proxy.example/v1", "", URI.create("https://lanuser:lanpass@proxy.example/v1"));
        check(!userInfo.contains("lanuser") && !userInfo.contains("lanpass"), "Userinfo stayed in the message: " + userInfo);
        check(!ProviderKey.hidden("Failed for lanpass", "", URI.create("https://lanuser:lanpass@proxy.example/v1")).contains("lanpass"),
                "The password of the userinfo stayed in the message");
        String shortQuery = ProviderKey.hidden("Invalid URL (POST /v1/chat/completions?key=abc123)", "", URI.create("https://proxy.example/v1/chat/completions?key=abc123"));
        check(!shortQuery.contains("abc123"), "A short query token stayed in the message: " + shortQuery);
        String fragment = ProviderKey.hidden("Invalid URL (POST /v1/chat/completions#lan-secret-fragment)", "", URI.create("https://proxy.example/v1/chat/completions#lan-secret-fragment"));
        check(!fragment.contains("lan-secret-fragment"), "The fragment stayed in the message: " + fragment);
        String plain = ProviderKey.hidden("Invalid call for " + key, key, URI.create("https://proxy.example/v1/chat/completions"));
        check(!plain.contains(key), "The key stayed in the message: " + plain);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
