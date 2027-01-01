package dev.aicompanion.client;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Route words and version segments of known API paths, shared by address masking and portable-address checks. */
public final class AddressPath {
    private static final Set<String> ROUTE_WORDS = Set.of("api", "openai", "chat", "completions", "responses", "models",
            "embeddings", "deployments", "azure", "beta", "compatible-mode", "openai-compatible", "inference");
    private static final Pattern VERSION = Pattern.compile("v\\d+(?:beta|alpha)?\\d*");

    private AddressPath() { }

    /** An empty segment, a path word such as «chat», or a version such as «v1beta» is not a secret. */
    public static boolean isRouteSegment(String segment) {
        if (segment == null || segment.isEmpty()) return true;
        String lower = segment.toLowerCase(Locale.ROOT);
        return VERSION.matcher(lower).matches() || ROUTE_WORDS.contains(lower);
    }
}
