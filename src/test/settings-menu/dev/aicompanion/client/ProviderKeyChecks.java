package dev.aicompanion.client;

import java.net.URI;

/** The address and key masking must cover every part of a proxy address, not only long query values. */
public final class ProviderKeyChecks {
    private ProviderKeyChecks() { }

    public static void run() {
        String key = "lan-secret-0a9f";
        String path = ProviderKey.hidden("Invalid URL (POST /v1/TOKEN/chat/completions)", "", OpenRouterClient.endpoint("https://proxy.example/v1/TOKEN"));
        check(!path.contains("TOKEN") && path.contains("[скрыто]"), "The token in the path stayed in the message: " + path);
        String route = ProviderKey.hidden("Invalid URL (POST /v1/chat/completions)", "", OpenRouterClient.endpoint("https://proxy.example/v1"));
        check(route.contains("/v1/chat/completions"), "The route words of an ordinary address were hidden: " + route);
        String ordinary = ProviderKey.hidden("not in go plan", "", OpenRouterClient.endpoint("https://opencode.ai/zen/go/v1"));
        check(ordinary.equals("not in go plan"), "An ordinary path word was hidden: " + ordinary);
        String userInfo = ProviderKey.hidden("Cannot reach https://lanuser:lanpass@proxy.example/v1", "", URI.create("https://lanuser:lanpass@proxy.example/v1"));
        check(!userInfo.contains("lanuser"), "Userinfo stayed in the message: " + userInfo);
        check(!ProviderKey.hidden("Failed for lanpass", "", URI.create("https://lanuser:lanpass@proxy.example/v1")).contains("lanpass"),
                "The password of the userinfo stayed in the message");
        URI plusAddress = OpenRouterClient.endpoint("https://proxy.example/v1?token=AbCd1234+EfGh5678");
        String plusAsSpace = ProviderKey.hidden("Invalid token: AbCd1234 EfGh5678", "", plusAddress);
        check(plusAsSpace.contains("[скрыто]") && !plusAsSpace.contains("AbCd1234") && !plusAsSpace.contains("EfGh5678"),
                "A plus-as-space query token stayed in the message: " + plusAsSpace);
        String plusLiteral = ProviderKey.hidden("Invalid token: AbCd1234+EfGh5678", "", plusAddress);
        check(plusLiteral.contains("[скрыто]") && !plusLiteral.contains("AbCd1234") && !plusLiteral.contains("EfGh5678"),
                "A plus query token stayed in the message: " + plusLiteral);
        String tokenQuery = ProviderKey.hidden("Unknown token lan-secret-word", "", OpenRouterClient.endpoint("https://proxy.example/v1?token=lan-secret-word"));
        check(tokenQuery.contains("[скрыто]") && !tokenQuery.contains("lan-secret-word"),
                "The last query parameter stayed in the message: " + tokenQuery);
        String shortQuery = ProviderKey.hidden("Invalid URL (POST /v1/chat/completions?key=abc123)", "",
                OpenRouterClient.endpoint("https://proxy.example/v1?key=abc123"));
        check(!shortQuery.contains("abc123"), "A short query token stayed in the message: " + shortQuery);
        String fragment = ProviderKey.hidden("Invalid URL (POST /v1/chat/completions#lan-secret-fragment)", "",
                OpenRouterClient.endpoint("https://proxy.example/v1#lan-secret-fragment"));
        check(!fragment.contains("lan-secret-fragment"), "The fragment stayed in the message: " + fragment);
        String plain = ProviderKey.hidden("Invalid call for " + key, key, OpenRouterClient.endpoint("https://proxy.example/v1"));
        check(!plain.contains(key), "The key stayed in the message: " + plain);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
