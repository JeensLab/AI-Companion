package dev.aicompanion.client;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Route words, versions and token-like segments of API addresses, shared by address masking and portable-address checks. */
public final class AddressPath {
    private static final Set<String> ROUTE_WORDS = Set.of("api", "openai", "chat", "completions", "responses", "models",
            "embeddings", "deployments", "azure", "beta", "compatible-mode", "openai-compatible", "inference");
    private static final Pattern VERSION = Pattern.compile("v\\d+(?:beta|alpha)?\\d*");
    private static final int LONG_SEGMENT = 16, NUMERIC_SEGMENT = 4, MIXED_LENGTH = 8, MIXED_DIGITS = 2, MIXED_LETTERS = 2;
    private static final Pattern NUMERIC = Pattern.compile("\\d{" + NUMERIC_SEGMENT + ",}");
    private static final Pattern SENSITIVE = Pattern.compile(".*(?:token|secret|password|passwd|apikey|api-key|bearer|auth).*");

    private AddressPath() { }

    /** An empty segment, a path word such as «chat», or a version such as «v1beta» is not a secret. */
    public static boolean isRouteSegment(String segment) {
        if (segment == null || segment.isEmpty()) return true;
        String lower = segment.toLowerCase(Locale.ROOT);
        return VERSION.matcher(lower).matches() || ROUTE_WORDS.contains(lower);
    }

    /**
     * A path segment that may carry a secret: an ordinary route word or a short lowercase word stays readable.
     * The configured key is compared both raw and URL-decoded, so even a short key in the path is recognised.
     */
    public static boolean isSecretPathSegment(String rawSegment, String configuredKey) {
        if (rawSegment == null || rawSegment.isEmpty()) return false;
        String segment = decode(rawSegment);
        if (segment.isEmpty()) return false;
        String key = configuredKey == null ? "" : configuredKey.trim();
        if (matchesKey(rawSegment, segment, key)) return true;
        if (isRouteSegment(segment)) return false;
        String lower = segment.toLowerCase(Locale.ROOT);
        if (!segment.equals(lower)) return true;
        if (SENSITIVE.matcher(lower).matches()) return true;
        if (segment.contains("-") || segment.contains("_")) return true;
        if (NUMERIC.matcher(segment).matches()) return true;
        if (segment.length() >= LONG_SEGMENT) return true;
        long digits = segment.chars().filter(Character::isDigit).count();
        long letters = segment.chars().filter(Character::isLetter).count();
        return segment.length() >= MIXED_LENGTH && digits >= MIXED_DIGITS && letters >= MIXED_LETTERS;
    }

    /** Whether any path segment equals the configured key, raw or URL-decoded. */
    public static boolean pathCarriesKey(String rawPath, String configuredKey) {
        if (rawPath == null || rawPath.isEmpty()) return false;
        String key = configuredKey == null ? "" : configuredKey.trim();
        if (key.isEmpty()) return false;
        for (String raw : rawPath.split("/")) {
            if (raw.isEmpty()) continue;
            String segment = decode(raw);
            if (matchesKey(raw, segment, key)) return true;
        }
        return false;
    }

    private static boolean matchesKey(String raw, String decoded, String key) {
        return !key.isEmpty() && (raw.equals(key) || decoded.equals(key) || decoded.equals(decode(key)));
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notEncoded) {
            return value;
        }
    }
}
