package dev.aicompanion;

/** Shared identity rules used by settings, the server entity and dialogue. */
public final class CompanionIdentity {
    public static final String DEFAULT_NAME = "Олег";
    private CompanionIdentity() { }

    public static String cleanName(String value) {
        if (value == null) return DEFAULT_NAME;
        StringBuilder result = new StringBuilder();
        value.codePoints().filter(c -> Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '_')
                .limit(24).forEach(result::appendCodePoint);
        String cleaned = result.toString().trim().replaceAll("\\s+", " ");
        return cleaned.isEmpty() ? DEFAULT_NAME : cleaned;
    }

    /** The whole phrase is the question, after a greeting or a filler word: «тебе нравится твоё имя?» is the model's. */
    private static final java.util.regex.Pattern NAME_QUESTION = java.util.regex.Pattern.compile("(?U)\\s*(?:(?:привет|здравствуй|слушай|эй|скажи|а|ну)[\\s,!]+)*"
            + "(?:как\\s+тебя\\s+(?:зовут|звать)|как\\s+к\\s+тебе\\s+обращаться|какое\\s+(?:у\\s+тебя|твое)\\s+имя|твое\\s+имя)[\\s?!.]*");

    public static boolean isNameQuestion(String text) {
        return NAME_QUESTION.matcher(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е')).matches();
    }
}
