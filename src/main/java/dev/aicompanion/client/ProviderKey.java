package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMemory;

import java.util.regex.Pattern;

/**
 * The check of a provider key before it becomes an HTTP header. The JDK refuses a header value with a character such as a
 * zero-width space or a Cyrillic letter by throwing an exception that quotes the whole value: the key would go to the chat,
 * latest.log and the crash report.
 */
final class ProviderKey {
    private ProviderKey() { }

    /** For a service: none of them gives a key with a space, so a mistyped one sends neither the recording nor the text. */
    static boolean valid(String key) {
        return !key.isEmpty() && key.chars().allMatch(character -> character >= 33 && character <= 126);
    }

    /** For the player's own model server, which may be started with a key such as «not needed». */
    static boolean validForOwnServer(String key) { return valid(key.replace(' ', '_')); }

    /**
     * A server's own words for the chat and the log: a server or a proxy that repeats the request in its error repeats the key in it.
     * A key shorter than eight characters, such as «x» for a server that needs none, is hidden only as a whole word. The rest looks
     * like a key by itself: one the server has cut, or the proxy's own. «Missing bearer or basic authentication» stays as it is,
     * which CompanionDiagnostics.sanitize would hide: there nobody needs the words. A key pasted with «Bearer » in front is hidden without it too.
     */
    static String hidden(String words, String key) { return hidden(words, key, (java.net.URI) null); }

    /**
     * The same for a server whose address carries a key of its own, «…/v1?token=…»: an error that repeats the address repeats it.
     * The key and the values of the address go longest first: one that begins another left the rest of it in sight.
     */
    static String hidden(String words, String key, java.net.URI address) {
        var parts = new java.util.ArrayList<>(java.util.List.of(key, key.replaceFirst("(?i)^(?:bearer|basic) +", "")));
        if (address != null && address.getRawQuery() != null) {
            for (String part : address.getRawQuery().replace(OpenRouterClient.CHAT_COMPLETIONS, "").split("&")) {
                String value = part.substring(part.indexOf('=') + 1);
                if (value.length() < 8) continue;
                parts.add(value);
                try {
                    parts.add(java.net.URLDecoder.decode(value, java.nio.charset.StandardCharsets.UTF_8)); // a server may repeat it decoded
                    parts.add(java.net.URLDecoder.decode(value.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8));
                } catch (IllegalArgumentException notEncoded) { }
            }
        }
        parts.sort(java.util.Comparator.comparingInt(String::length).reversed());
        for (String part : parts) {
            String exact = Pattern.quote(part);
            if (!part.isEmpty()) words = words.replaceAll(part.length() < 8 ? "(?<![\\p{L}\\d])" + exact + "(?![\\p{L}\\d])" : exact, CompanionMemory.MASK);
        }
        return words.replaceAll("(?i)(?<![a-z])sk[-_][a-z0-9_-]{16,}|(?<=\\b(?:bearer|basic)\\s)[a-z0-9+/=_:.-]{16,}", CompanionMemory.MASK);
    }

    /** Names the service only, never the key. */
    static IllegalStateException refused(String service) {
        return new IllegalStateException("Проверь ключ " + service
                + " в настройках мода: он пустой или в нём лишний символ, например пробел, русская буква или невидимый знак.");
    }
}
