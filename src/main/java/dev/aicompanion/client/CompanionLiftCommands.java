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
    private static final String STUCK = "я\\s+(?:тут\\s+)?(?:в\\s+яме|застрял[аи]?)";
    private static final Pattern ASKED = Pattern.compile("(?U)(?:" + STUCK + "[\\s,]+)?(?:(?:а|ну|давай|" + CompanionWorkCommands.INTERJECTION + ")[\\s,]+){0,2}(?:"
            + "подними\\s+меня" + UP + "{0,2}"
            + "|вытащи\\s+меня" + UP + "{0,2}"
            + "|помоги" + ME + "\\s+(?:подняться|выбраться|вылезти|залезть)" + UP + "{0,2}"
            + "|(?:по)?строй" + ME + "\\s+(?:ступеньки|ступени)" + UP + "{0,2}"
            + "|(?:по)?строй" + ME + "\\s+лестницу" + UP + "{1,2}"
            + "|сделай\\s+(?:мне\\s+(?:ступеньки|ступени)" + UP + "{0,2}|(?:(?:мне)\\s+)?(?:лестницу|ступеньки|ступени)" + UP + "{1,2})"
            + ")(?:[\\s,]+(?:пожалуйста|" + CompanionWorkCommands.INTERJECTION + ")){0,2}(?:[\\s,]+" + STUCK + ")?");

    public static String route(String text, String companionName) {
        return ASKED.matcher(CompanionWorkCommands.plain(text, companionName)).matches() ? COMMAND : null;
    }

    private CompanionLiftCommands() { }
}
