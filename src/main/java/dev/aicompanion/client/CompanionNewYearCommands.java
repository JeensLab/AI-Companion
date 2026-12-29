package dev.aicompanion.client;

/**
 * The festive orders that never wait for the model: «давай в снежки», «запусти фейерверк». The whole phrase or nothing, so a story, a question or a
 * refusal about them stays the model's. No client classes: the chat and the GameTests route a phrase the same way.
 */
public final class CompanionNewYearCommands {
    public static final String PREFIX = "companion newyear ";
    public static final String SNOWBALLS = PREFIX + "snowballs";

    private static final java.util.regex.Pattern SNOWBALL_GAME = java.util.regex.Pattern.compile("(?U)(?:(?:а|ну|го|давай|давайте|хочу|может)[\\s,]+){0,3}"
            + "(?:(?:(?:сыграем|поиграем|сыграй|поиграй|поиграть|сыграть|играем)(?:\\s+со\\s+мной)?\\s+)?в\\s+снежки"
            + "|(?:(?:по)?кидаемся|(?:по)?кидаться|(?:по)?бросаемся)\\s+снежками)(?:\\s+со\\s+мной)?\\s*\\??");

    public static final String FIREWORKS = PREFIX + "fireworks ";
    private static final int UNSAID = 3;
    private static final java.util.List<String> NUMBERS = java.util.List.of("один|одну", "два|две|пару", "три", "четыре", "пять");
    private static final String COUNT = "(?:\\s+(?<count>0{0,2}[1-9]\\d{0,2}|один|одну|два|две|пару|три|четыре|пять))?";
    /** «Салют» alone is a greeting: a verb, or «давай» with no comma between («давай, салют» is goodbye), must stand with it. A rocket is «launched», never «made» or «given» here. */
    private static final java.util.regex.Pattern SALUTE = java.util.regex.Pattern.compile("(?U)(?:(?:а|ну|теперь)[\\s,]+){0,2}"
            + "(?:(?:давай|давайте)[\\s,]+)?(?:(?:(?:запусти|запустим|запускай|пусти|устрой|устроим|бахни|жахни)(?:\\s+(?:нам|мне))?" + COUNT
            + "(?:\\s+(?:праздничн\\p{L}+))?\\s+(?:фейерверк(?:и|ов|а)?|салют(?:ы|ов|а)?|(?:(?<one>ракету)|ракет(?:ы)?)))"
            + "|(?:сделай\\s+салют)|(?<=(?:давай|давайте)\\s{1,3})(?:салют|фейерверк(?:и)?))");

    static String route(String text, String companionName) {
        String said = CompanionWorkCommands.plain(text, companionName);
        if (SNOWBALL_GAME.matcher(said).matches()) return SNOWBALLS;
        var salute = SALUTE.matcher(said);
        if (!salute.matches()) return null;
        // «Запусти ракету» is one rocket.
        return FIREWORKS + (salute.group("count") == null && salute.group("one") != null ? 1 : count(salute.group("count")));
    }

    private static int count(String said) {
        if (said == null) return UNSAID;
        if (Character.isDigit(said.charAt(0))) return Math.min(Integer.parseInt(said), dev.aicompanion.entity.CompanionNewYear.MOST_ROCKETS);
        for (int i = 0; i < NUMBERS.size(); i++) if (said.matches(NUMBERS.get(i))) return i + 1;
        return dev.aicompanion.entity.CompanionNewYear.MOST_ROCKETS;
    }

    private CompanionNewYearCommands() { }
}
