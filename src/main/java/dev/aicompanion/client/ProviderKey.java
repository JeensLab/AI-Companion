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
    private static final int SHORT_VALUE = 8;
    private static final int TOKEN_LIKE_LENGTH = 4;
    private static final Set<String> SENSITIVE_NAMES = Set.of("key", "token", "secret", "password", "passwd", "auth", "signature", "sig");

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
        if (address != null) addAddressParts(parts, address, key);
        parts.sort(java.util.Comparator.comparingInt(String::length).reversed());
        for (String part : parts) {
            String exact = Pattern.quote(part);
            if (!part.isEmpty()) words = words.replaceAll(part.length() < SHORT_VALUE ? "(?<![\\p{L}\\d])" + exact + "(?![\\p{L}\\d])" : exact, CompanionMemory.MASK);
        }
        return words.replaceAll("(?i)(?<![a-z])sk[-_][a-z0-9_-]{16,}|(?<=\\b(?:bearer|basic)\\s)[a-z0-9+/=_:.-]{16,}", CompanionMemory.MASK);
    }

    /** Every secret-bearing part of the address a server may echo, raw and decoded; ordinary route words stay readable. */
    private static void addAddressParts(List<String> parts, java.net.URI address, String key) {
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
                if (!AddressPath.isSecretPathSegment(raw, key)) continue;
                addVariants(parts, raw);
            }
        }
        String query = withoutChatTail(address.getRawQuery());
        if (query != null) {
            for (String part : query.split("&")) {
                if (part.isEmpty()) continue;
                int equals = part.indexOf('=');
                String name = equals < 0 ? "" : decode(part.substring(0, equals));
                String value = equals < 0 ? part : part.substring(equals + 1);
                if (value.isEmpty()) continue;
                if (value.length() >= SHORT_VALUE || sensitiveName(name) || tokenLike(value)) addVariants(parts, value);
            }
        }
        String fragment = withoutChatTail(address.getRawFragment());
        if (fragment != null && !fragment.isEmpty()) {
            addVariants(parts, fragment);
            for (String part : fragment.split("[&=]")) {
                if (part.length() >= SHORT_VALUE || tokenLike(part) || sensitiveName(part)) addVariants(parts, part);
            }
        }
    }

    private static String withoutChatTail(String value) {
        String tail = "/chat/completions";
        return value != null && value.endsWith(tail) ? value.substring(0, value.length() - tail.length()) : value;
    }

    private static void addVariants(List<String> parts, String value) {
        addOnce(parts, value);
        addOnce(parts, decode(value));
        addOnce(parts, decodeForm(value));
    }

    private static String decodeForm(String value) {
        try {
            return java.net.URLDecoder.decode(value, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notEncoded) {
            return value;
        }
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

    private static boolean sensitiveName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return SENSITIVE_NAMES.stream().anyMatch(lower::contains);
    }

    private static boolean tokenLike(String value) {
        return value.length() >= TOKEN_LIKE_LENGTH && value.chars().anyMatch(Character::isLetter) && value.chars().anyMatch(Character::isDigit);
    }

    /** Names the service only, never the key. */
    static IllegalStateException refused(String service) {
        return new IllegalStateException("Проверь ключ " + service
                + " в настройках мода: он пустой или в нём лишний символ, например пробел, русская буква или невидимый знак.");
    }
}
