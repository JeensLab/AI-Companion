package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMemory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
     * Userinfo, path, query and fragment values are all candidates; the key and the values go longest first: one that begins
     * another left the rest of it in sight.
     */
    static String hidden(String words, String key, java.net.URI address) {
        var parts = new ArrayList<>(List.of(key, key.replaceFirst("(?i)^(?:bearer|basic) +", "")));
        if (address != null) addAddressParts(parts, address);
        parts.sort(java.util.Comparator.comparingInt(String::length).reversed());
        for (String part : parts) {
            String exact = Pattern.quote(part);
            if (!part.isEmpty()) words = words.replaceAll(part.length() < 8 ? "(?<![\\p{L}\\d])" + exact + "(?![\\p{L}\\d])" : exact, CompanionMemory.MASK);
        }
        return words.replaceAll("(?i)(?<![a-z])sk[-_][a-z0-9_-]{16,}|(?<=\\b(?:bearer|basic)\\s)[a-z0-9+/=_:.-]{16,}", CompanionMemory.MASK);
    }

    /** Every non-route part of the address a server may echo, raw and decoded. */
    private static void addAddressParts(List<String> parts, java.net.URI address) {
        String userInfo = address.getRawUserInfo();
        if (userInfo != null && !userInfo.isEmpty()) {
            addVariants(parts, userInfo);
            for (String part : userInfo.split(":", -1)) {
                if (!part.isEmpty() && !part.equals(userInfo)) addVariants(parts, part);
            }
        }
        String path = address.getRawPath();
        if (path != null) {
            for (String raw : path.split("/")) {
                if (raw.isEmpty()) continue;
                String decoded = decode(raw);
                if (isRouteWord(decoded)) continue;
                addVariants(parts, raw);
                if (!decoded.equals(raw)) addOnce(parts, decoded);
            }
        }
        String query = address.getRawQuery();
        if (query != null) {
            for (String part : query.split("&")) {
                if (part.isEmpty()) continue;
                int equals = part.indexOf('=');
                String name = equals < 0 ? "" : decode(part.substring(0, equals));
                String value = equals < 0 ? part : part.substring(equals + 1);
                if (value.isEmpty()) continue;
                if (value.length() >= 8 || sensitiveName(name) || tokenLike(value)) addVariants(parts, value);
            }
        }
        String fragment = address.getRawFragment();
        if (fragment != null && !fragment.isEmpty()) {
            addVariants(parts, fragment);
            for (String part : fragment.split("[&=]")) {
                if (part.length() >= 8 || tokenLike(part) || sensitiveName(part)) addVariants(parts, part);
            }
        }
    }

    private static void addVariants(List<String> parts, String value) {
        addOnce(parts, value);
        String decoded = decode(value);
        if (!decoded.equals(value)) addOnce(parts, decoded);
        String plusDecoded = decode(value.replace("+", "%2B"));
        if (!plusDecoded.equals(value) && !plusDecoded.equals(decoded)) addOnce(parts, plusDecoded);
    }

    private static void addOnce(List<String> parts, String value) {
        if (!value.isEmpty() && !parts.contains(value)) parts.add(value);
    }

    private static String decode(String value) {
        try {
            return java.net.URLDecoder.decode(value.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notEncoded) {
            return value;
        }
    }

    private static boolean isRouteWord(String segment) {
        if (segment.isEmpty()) return true;
        String lower = segment.toLowerCase(Locale.ROOT);
        return lower.matches("v\\d+(?:beta|alpha)?\\d*")
                || Set.of("api", "openai", "chat", "completions", "responses", "models", "embeddings",
                        "deployments", "azure", "beta", "compatible-mode", "openai-compatible", "inference").contains(lower);
    }

    private static boolean sensitiveName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("key") || lower.contains("token") || lower.contains("secret") || lower.contains("password")
                || lower.contains("passwd") || lower.contains("auth") || lower.contains("signature") || lower.equals("sig");
    }

    private static boolean tokenLike(String value) {
        return value.length() >= 4 && value.chars().anyMatch(Character::isLetter) && value.chars().anyMatch(Character::isDigit);
    }

    /** Names the service only, never the key. */
    static IllegalStateException refused(String service) {
        return new IllegalStateException("Проверь ключ " + service
                + " в настройках мода: он пустой или в нём лишний символ, например пробел, русская буква или невидимый знак.");
    }
}
