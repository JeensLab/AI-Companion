package dev.aicompanion;

import com.google.gson.Gson;
import dev.aicompanion.entity.CompanionMemory;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Masks credentials in text that reaches a journal or a log. Exact registered secrets, URL query credentials and the
 * broad token patterns shared with the memory filter all go; coordinates and registry ids stay readable for diagnostics.
 */
public final class SecretRedactor {
    public static final String REDACTED = "[REDACTED]";
    private static final int MAX_FIELD = 24000;
    private static final Gson JSON = new Gson();
    private static final Pattern UUID_VALUE = Pattern.compile("\\b[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}\\b");
    private static final Pattern URL_SECRET = Pattern.compile("(?i)([?&](?:api[_-]?key|access[_-]?token|token|secret|password|passwd|key|auth|signature|sig)=)[^&#\\s]+");
    private static final Pattern AUTH_HEADER = Pattern.compile("(?i)\\b(Bearer|Basic)\\s+[a-z0-9+/=_:.-]+");
    private final Set<String> secrets = new CopyOnWriteArraySet<>();

    /** Registers exact secret values, including the credential part of a pasted Authorization prefix. */
    public void remember(String... values) {
        if (values == null) return;
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            String trimmed = value.trim();
            secrets.add(trimmed);
            int space = trimmed.lastIndexOf(' ');
            if (space >= 0) secrets.add(trimmed.substring(space + 1));
        }
    }

    /** Masks one journal or log field and cuts it to the journal's field limit. */
    public String mask(String text) {
        if (text == null) return "";
        String masked = text;
        for (String secret : secrets) if (!secret.isEmpty()) masked = masked.replace(secret, REDACTED);
        masked = URL_SECRET.matcher(masked).replaceAll("$1" + REDACTED);
        masked = maskSecretsKeepingIds(masked);
        masked = AUTH_HEADER.matcher(masked).replaceAll("$1 " + REDACTED);
        return masked.length() <= MAX_FIELD ? masked : masked.substring(0, MAX_FIELD) + " [truncated]";
    }

    private static String maskSecretsKeepingIds(String text) {
        Matcher ids = UUID_VALUE.matcher(text);
        StringBuilder masked = new StringBuilder(text.length());
        int from = 0;
        while (ids.find()) {
            masked.append(CompanionMemory.maskSecrets(text.substring(from, ids.start()))).append(ids.group());
            from = ids.end();
        }
        return masked.append(CompanionMemory.maskSecrets(text.substring(from))).toString();
    }

    /** Masks a serialized JSON line again, so secrets registered after the row was built never reach the file. */
    public String maskJsonLine(String line) {
        String masked = line;
        for (String secret : secrets) {
            if (secret.isEmpty()) continue;
            String quoted = JSON.toJson(secret);
            masked = masked.replace(quoted.substring(1, quoted.length() - 1), REDACTED);
        }
        return masked;
    }
}
