package dev.aicompanion.client;

import java.util.regex.Pattern;

/**
 * «Подними меня наверх» (CompanionLift): the whole phrase or nothing, so a question, a refusal, a story, a second order, or stairs of a
 * house or a mine stay as they were. No client classes: the chat and the GameTests route a phrase the same way.
 */
public final class CompanionLiftCommands {
    public static final String COMMAND = "companion lift_player";

    private static final String UP = "(?:\\s+(?:наверх|вверх|отсюда|из\\s+ямы))";
    private static final String ME = "(?:\\s+мне)?";
    private static final String PIT = "я\\s+(?:тут\\s+)?(?:в\\s+яме|провалил(?:ся|ась)(?:\\s+в\\s+яму)?)", STUCK = "(?:" + PIT + "|я\\s+(?:тут\\s+)?застрял[аи]?)";
    /** Politeness, haste, an address and swearing change nothing: «вытащи меня из ямы, братан» went to the model, which promised and built nothing (game 30.12). */
    private static final String SAID = "(?:" + CompanionWorkCommands.MANNER + "|" + CompanionWorkCommands.INTERJECTION + "|давай|уже|скорее|быстрее|чувак|друг)";
    private static final Pattern ASKED = Pattern.compile("(?U)(?:" + STUCK + "[\\s,]+)?(?:(?:а|" + SAID + ")[\\s,]+){0,3}(?:"
            + "(?:подними|подыми|подсади|вытащи|вытяни)\\s+меня" + UP + "{0,2}"
            + "|достань\\s+меня" + UP + "{1,2}"
            + "|помоги" + ME + "\\s+(?:подняться|выбраться|вылезти|залезть)" + UP + "{0,2}"
            + "|(?:по)?строй" + ME + "\\s+(?:ступеньки|ступени)" + UP + "{0,2}"
            + "|(?:по)?строй" + ME + "\\s+лестницу" + UP + "{1,2}"
            + "|сделай\\s+(?:мне\\s+(?:ступеньки|ступени)" + UP + "{0,2}|(?:(?:мне)\\s+)?(?:лестницу|ступеньки|ступени)" + UP + "{1,2})"
            + ")(?:[\\s,]+" + SAID + "){0,3}(?:[\\s,]+" + STUCK + ")?");
    /** «Я в яме, помоги»: only with the pit named, a plain «помоги» may be about anything. */
    private static final String HELP = "(?:помоги|спаси|спасай|выручай)(?:\\s+(?:мне|меня))?";
    private static final Pattern FROM_PIT = Pattern.compile("(?U)(?:" + SAID + "[\\s,]+){0,3}(?:" + PIT + "[\\s,]+(?:" + SAID + "[\\s,]+){0,2}" + HELP
            + "|" + HELP + "[\\s,]+(?:" + SAID + "[\\s,]+){0,2}" + PIT + ")(?:[\\s,]+" + SAID + "){0,3}");

    public static String route(String text, String companionName) {
        String said = CompanionWorkCommands.plain(text, companionName);
        return ASKED.matcher(said).matches() || FROM_PIT.matcher(said).matches() ? COMMAND : null;
    }

    private CompanionLiftCommands() { }
}
