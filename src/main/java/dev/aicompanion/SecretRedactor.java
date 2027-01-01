package dev.aicompanion;

import com.google.gson.Gson;
import dev.aicompanion.entity.CompanionMemory;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.regex.Pattern;

/**
 * Masks credentials in text that reaches a journal or a log. Exact registered secrets, authorization headers, URL query
 * credentials, provider keys and explicit «password: value» assignments go; coordinates, UUIDs, model names, class names
 * and registry ids stay readable for diagnostics.
 */
public final class SecretRedactor {
    public static final String REDACTED = "[REDACTED]";
    private static final int MAX_FIELD = 24000;
    private static final Gson JSON = new Gson();
    private static final String MASK = CompanionMemory.MASK;
    private static final Pattern URL_SECRET = Pattern.compile("(?i)([?&](?:api[_-]?key|access[_-]?token|token|secret|password|passwd|key|auth|signature|sig)=)[^&#\\s]+");
    private static final Pattern AUTH_HEADER = Pattern.compile("(?i)\\b(Bearer|Basic)\\s+[a-z0-9+/=_:.-]+");
    private static final Pattern PROVIDER_TOKEN = Pattern.compile("\\b(?:sk-|ghp_|gho_|ghs_|github_pat_|xox[abp]-|AKIA|ASIA|AIza)[A-Za-z0-9_-]{8,}");
    private static final String SECRET_WORDS = "(?:парол\\p{L}{0,3}|токен\\p{L}{0,3}|passwords?|passwd|pwd|tokens?|secrets?"
            + "|passphrases?|passcodes?|pin|api[ _-]?(?:keys?|ключ)|ключ\\s+api)";
    private static final String KEY_WORDS = "(?:ключ\\p{L}*|keys?)";
    private static final Pattern CREDENTIAL_ASSIGNMENT = Pattern.compile(
            "(?iu)((?<![\\p{L}\\d])(?:" + SECRET_WORDS + "|" + KEY_WORDS + ")(?![\\p{L}\\d])\\s*(?:[:=]|[–—-]|-{1,2})\\s*)"
                    + "(?!\\[REDACTED\\]|\\[скрыто\\])[^\\s&]+");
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
        masked = AUTH_HEADER.matcher(masked).replaceAll("$1 " + REDACTED);
        masked = URL_SECRET.matcher(masked).replaceAll("$1" + REDACTED);
        masked = PROVIDER_TOKEN.matcher(masked).replaceAll(MASK);
        masked = CREDENTIAL_ASSIGNMENT.matcher(masked).replaceAll("$1" + MASK);
        return masked.length() <= MAX_FIELD ? masked : masked.substring(0, MAX_FIELD) + " [truncated]";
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
