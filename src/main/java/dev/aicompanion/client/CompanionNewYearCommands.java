package dev.aicompanion.client;

/**
 * The festive orders that never wait for the model: «давай в снежки». The whole phrase or nothing, so a story, a question or a
 * refusal about them stays the model's. No client classes: the chat and the GameTests route a phrase the same way.
 */
public final class CompanionNewYearCommands {
    public static final String PREFIX = "companion newyear ";
    public static final String SNOWBALLS = PREFIX + "snowballs";

    private static final java.util.regex.Pattern SNOWBALL_GAME = java.util.regex.Pattern.compile("(?U)(?:(?:а|ну|го|давай|давайте|хочу|может)[\\s,]+){0,3}"
            + "(?:(?:(?:сыграем|поиграем|сыграй|поиграй|поиграть|сыграть|играем)(?:\\s+со\\s+мной)?\\s+)?в\\s+снежки"
            + "|(?:(?:по)?кидаемся|(?:по)?кидаться|(?:по)?бросаемся)\\s+снежками)(?:\\s+со\\s+мной)?\\s*\\??");

    static String route(String text, String companionName) {
        String said = CompanionWorkCommands.plain(text, companionName);
        return SNOWBALL_GAME.matcher(said).matches() ? SNOWBALLS : null;
    }

    private CompanionNewYearCommands() { }
}
