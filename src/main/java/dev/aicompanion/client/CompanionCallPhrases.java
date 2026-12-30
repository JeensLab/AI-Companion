package dev.aicompanion.client;

import java.util.regex.Pattern;

/**
 * «Олег, тп!»: the player's own call for /companion summon, so he need not look the command up on stream. The whole line only; a
 * question, a «не», a second order or another goal of the teleport is no call and goes on as before. Never a plan of the model's.
 */
public final class CompanionCallPhrases {
    /** Run by the chat itself as /companion summon (CompanionLocalAnswers): the command's own checks, no other teleport. */
    static final String COMMAND = "companion call";

    private static final String WHERE = "(?:ко мне|сюда|сюда ко мне|ко мне сюда)";
    private static final Pattern CALL = Pattern.compile("(?:(?:а |ну |эй |давай )*)(?:"
            + "(?:тп|тпшнись|тепешнись|телепортнись|телепортируйся)(?: " + WHERE + ")?"
            + "|призываю тебя(?: " + WHERE + ")?"
            + "|(?:(?:тп|тпшнись|тепешнись|телепортнись|телепортируйся|иди|приди|вернись) )" + WHERE + " где бы ты ни был"
            + ")(?: (?:пожалуйста|плиз|быстро|быстрее|срочно))*");

    private CompanionCallPhrases() { }

    static boolean is(String text, String companionName) {
        if (text.indexOf('?') >= 0) return false;
        String words = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("[\\s,.!:;—-]+", " ").strip();
        String name = companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        if (!name.isEmpty()) words = (" " + words + " ").replace(" " + name + " ", " ").strip();
        return CALL.matcher(words).matches();
    }
}
