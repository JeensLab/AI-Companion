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
    private static final java.util.regex.Pattern NAME_QUESTION = java.util.regex.Pattern.compile("(?U)[\\s,!.—–-]*"
            + "(?:(?:привет|здравствуй|здравствуйте|добрый\\s+(?:день|вечер)|доброе\\s+утро|слушай|эй|скажи|а|ну)[\\s,!.—–-]+)*"
            + "(?:как\\s+тебя\\s+(?:зовут|звать)|как\\s+к\\s+тебе\\s+обращаться|какое\\s+(?:у\\s+тебя|твое)\\s+имя|твое\\s+имя)"
            + "(?:[\\s,—–-]+(?:друг|дружище|приятель))?[\\s,?!.…—–-]*");

    /** His own name may stand anywhere as an address («Олег, как тебя зовут?», «как тебя зовут, Олег?»): it is taken out first. */
    public static boolean isNameQuestion(String text, String companionName) {
        String normalized = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        String name = companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').strip();
        if (!name.isEmpty()) normalized = normalized.replaceAll("(?U)(?<!\\p{L})" + java.util.regex.Pattern.quote(name) + "(?!\\p{L})", " ");
        return NAME_QUESTION.matcher(normalized).matches();
    }
}
