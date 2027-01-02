package dev.aicompanion;

import java.util.regex.Pattern;

/**
 * Credential patterns shared by the remembered-facts filter and the diagnostics redactor, so a new provider token
 * prefix or secret keyword is recognized in both places.
 */
public final class SecretPatterns {
    /** Whole provider-issued tokens: OpenAI, GitHub, Slack, AWS and Google key shapes. */
    public static final Pattern TOKEN = Pattern.compile("\\b(?:sk-|ghp_|gho_|ghs_|github_pat_|xox[abp]-|AKIA|ASIA|AIza)[A-Za-z0-9_-]{8,}");
    /** Words naming a secret; a phrase or an assignment with one of them must not be stored or logged. */
    public static final String SECRET_WORDS = "(?:парол\\p{L}{0,3}|токен\\p{L}{0,3}|passwords?|passwd|pwd|tokens?|secrets?"
            + "|passphrases?|passcodes?|pin|api[ _-]?(?:keys?|ключ)|ключ\\s+api)";
    /** Words naming a key, which are a secret only when followed by a separator and a value. */
    public static final String KEY_WORDS = "(?:ключ\\p{L}*|keys?)";

    private SecretPatterns() { }
}
