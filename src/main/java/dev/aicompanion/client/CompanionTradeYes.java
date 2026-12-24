package dev.aicompanion.client;

import java.util.regex.Pattern;

/**
 * The player's yes to «Меняем?» of a villager nobody has traded with. A yes that was missed costs one more question; a deal closed against
 * his word costs the emeralds and fixes the villager's goods for good. So the line opens with a yes, whatever else is in it («меняем, ага»,
 * «бери стрелы»), but a refusal, a question, a put-off or another order in the rest leaves the question open.
 * ponytail: word lists, the line alone; when they fail again, look whether «Меняем?» was the last thing he said.
 */
final class CompanionTradeYes {
    /** An answer even with the deal named after it: «да, купи стрел», «меняй на хлеб». */
    private static final String PLAIN = "да|ок|окей|хорошо|согласен|согласна|конечно|ага|угу|меняем|меняемся|меняй|меняйся|договорились";
    /** These open an order just as well: «давай купим стрел», «ок, давай купим стрел», «можно купить хлеба». */
    private static final String SOFT = "давай|давайте|можно|бери|берем|покупай|продавай";
    /** To make a deal, once. «Покупай» and «меняй» are no such words: they only tell him to go on. */
    private static final String DEAL = "(?:за|при|до)?куп(?:и|им|ить|лю)|покупать|(?:рас)?прода(?:й|дим|ть|м)|продавать|(?:об|по|вы|раз)меня(?:й|йся|ем|емся|ть|ться)|менять|меняться"
            + "|приобре(?:сти|тем)|возьм(?:и|ем|у)|взять";
    /** Words that name no goods: «давай купим их быстрее» answers, «давай купим стрел» orders. */
    private static final String FILLER = "и|уже|тогда|его|ее|их|это|эти|все|у|него|нее|них|с|ним|ней|ними|быстрее|быстро|скорее|сейчас|щас|пожалуйста|спасибо|бро|брат|друг|смело";

    private static final Pattern ANSWER = Pattern.compile("(?sU)\\W*(?:(?:ну|ладно)\\b\\W*)*(?:" + PLAIN + ")\\b.*");
    private static final Pattern GO_ON = Pattern.compile("(?sU)\\W*(?:(?:ну|ладно|" + PLAIN + ")\\b\\W*)*(?:" + SOFT + ")\\b.*");
    private static final Pattern NAMES_A_DEAL = Pattern.compile("(?U)\\b(?:" + DEAL + ")\\b");
    private static final Pattern NOTHING_ELSE = Pattern.compile("(?sU)\\W*(?:ну\\b\\W*)?(?:ладно|купи|продай|" + PLAIN + "|" + SOFT + ")\\b\\W*(?:(?:ладно|" + PLAIN + "|" + SOFT + "|" + DEAL + "|" + FILLER + ")\\b\\W*)*");

    private static final Pattern AGAINST = Pattern.compile("(?U)\\?"
            // No.
            + "|\\b(?:нет|нету|не|неа|нельзя|незачем|нафига?|забей|забудь|брось|отмена|отмени|отменим|отбой|стоп|стой|постой|передумала?|обойдусь|обойдемся|жалко|я сама?|ни за что|ни в коем)\\b"
            + "|\\bда\\W+(?:ладно|ну|хватит|дорого|дороговато)\\b(?!\\W+(?:ну\\W+)?(?:" + PLAIN + "|" + SOFT + ")\\b)|\\bага\\W+(?:щас|щаз|сейчас)\\W*$"
            // A question: the voice brings no «?».
            + "|\\b(?:зачем|почему|почем|сколько\\W+(?:\\w+\\W+)?(?:стоит|стоят|просит|хочет)|а\\W+(?:сколько|что|чем|какой|какая|какие|за\\W+сколько))\\b"
            // Later. «Меняй, а потом домой» is a yes.
            + "|\\b(?<!\\b[аи] )потом\\b|\\b(?:позже|попозже|позднее|завтра|утром|вечером|рано|через|подожди|подождем|погоди|погодим|обожди|сначала|сперва|подума(?:ю|ем|й|ть)|отлож(?:и|им))\\b"
            // Something else.
            + "|\\bхорошо\\W+(?:было\\W+)?бы\\b|\\bпоищ(?:и|ем)\\b|\\bдруг(?:ой|ая|ое|ого|ому|им|ую|ие|их)\\b|\\b(?:" + SOFT + ")\\W+(?:лучше|домой)\\b");

    private CompanionTradeYes() { }

    /** {@code said}: in lower case, «е» for «ё», without his name. */
    static boolean said(String said) {
        if (AGAINST.matcher(said).find()) return false;
        if (NOTHING_ELSE.matcher(said).matches()) return true;
        return GO_ON.matcher(said).matches() ? !NAMES_A_DEAL.matcher(said).find() : ANSWER.matcher(said).matches();
    }
}
