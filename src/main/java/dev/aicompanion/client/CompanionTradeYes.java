package dev.aicompanion.client;

import com.google.gson.JsonObject;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionTradeOrder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The player's yes to «Меняем?» of a villager nobody has traded with. A yes that was missed costs one more question; a deal closed against
 * his word costs the emeralds and fixes the villager's goods for good. So it takes both: he asked about a deal since the player's previous
 * line ({@link #heard}), and the line opens with a yes and holds no refusal, question or put-off ({@link #said}). Words alone cannot tell
 * «бери стрелы» the answer from «бери стрелы» the order.
 * ponytail: a line the game took without writing it into the talk (an answer about fishing) does not close the question.
 */
public final class CompanionTradeYes {
    private static final String YES = "да|ок|окей|хорошо|согласен|согласна|конечно|ага|угу|го|давай|давайте|можно|бери|берем|покупай|продавай|меняем|меняемся|меняй|меняйся|договорились|не против|не вопрос";
    private static final Pattern ANSWER = Pattern.compile("(?sU)\\W*(?:(?:ну|ладно|а|тогда|я)\\b\\W*)*(?:" + YES + ")\\b.*|\\W*(?:ну\\W+)?ладно\\W*");

    private static final Pattern AGAINST = Pattern.compile("(?U)\\?"
            // No.
            + "|\\b(?:нет|нету|не(?!\\W+(?:против|вопрос))|неа|нельзя|незачем|нафига?|забей|забудь|забыли|проехали|оставь|брось|отмена|отмени|отменяй|отменим|отбой|стоп|стой|постой|передумала?|раздумала?|расхотела?"
            + "|обойдусь|обойдемся|жалко|дорого|дороговато|(?:по)?дешевле|пошел|сами|я сама?|ни за что|ни в коем|без\\W+(?:этого|обмена))\\b"
            + "|\\bда\\W+(?:ладно|ну|хватит)\\b(?!\\W+(?:ну\\W+)?(?:" + YES + ")\\b)|\\bага\\W+(?:щас|щаз|сейчас)\\W*$"
            // A question: the voice brings no «?».
            + "|\\b(?:зачем|почему|почем|на что|сколько\\W+(?:\\w+\\W+)?(?:стоит|стоят|просит|хочет)|а\\W+(?:сколько|что|чем|какой|какая|какие|за\\W+сколько))\\b"
            // Later. «Меняй, а потом домой» is a yes.
            + "|\\b(?<!\\b[аи] )потом\\b|\\b(?:позже|попозже|позднее|завтра|утром|вечером|рано|через|подожди|подождем|погоди|погодим|обожди|сначала|сперва|подума(?:ю|ем|й|ть)|отлож(?:и|им))\\b"
            // Something else.
            + "|\\bхорошо\\W+(?:было\\W+)?бы\\b|\\bпоищ(?:и|ем)\\b|\\bдруг(?:ой|ая|ое|ого|ому|им|ую|ие|их)\\b|\\b(?:ладно|" + YES + ")\\W+(?:(?:пошли|пойдем|идем)\\W+)?(?:лучше|домой)\\b");

    /** «Что ещё купить?» takes no yes; «ну что, меняем?» does. */
    private static final Pattern OPEN = Pattern.compile("(?U)\\b(?:что|чего|как|како\\w+|какую|какая|какие|сколько|почем\\w?|где|куда|кому|кого|кто|когда|зачем)\\b(?!,)");
    private static final Pattern DEAL = Pattern.compile("(?U)\\b(?:(?:об|по|вы|раз)?меня(?:ю|юсь|ем|емся|ть|ться)|обменива\\w+|(?:на|делаем)\\W+(?:\\w+\\W+)?(?:обмен|сделку)|(?:за|при)?куп(?:лю|им|ить)|покупа(?:ю|ем|ть)"
            + "|прода(?:м|ю|ем|дим|ть|вать)|(?:по)?торгу(?:ю|ем|емся)|(?:по)?торговать(?:ся)?)\\b");
    /** The warning the prompt asks of him: any question beside it is about the deal, «Согласен?» too. */
    private static final Pattern WARNING = Pattern.compile("закреп(?:ит|ят|им)");

    /** The player's last line after a question of his about a deal: {@code trace} is its message to the model. One question takes one answer. */
    private record Answer(JsonObject question, String trace, boolean yes) { }
    private static volatile Answer last;

    private CompanionTradeYes() { }

    /**
     * Every line of the player's to the model, when it is sent and under the lock of the history, which ends before it: one that waits for its turn
     * must not answer what he asked meanwhile. {@code busy}: an earlier line is still on its way and may not be in the history yet, so the
     * question is its own. A line whose request failed is in it no more: a yes may be said again then, a no stays said.
     */
    public static void heard(List<JsonObject> history, String line, String trace, boolean busy) {
        JsonObject question = question(history);
        if (question == null || last != null && last.question == question && (busy || !last.yes)) return;
        last = new Answer(question, trace, said(line));
    }

    /** The plan that came for the message {@code trace}: a consent in it stands only when that line was a yes to his question. */
    public static CompanionReply agreed(String trace, CompanionReply reply) {
        Answer answer = last;
        return answer != null && answer.yes && answer.trace.equals(trace) ? reply : withoutConsent(reply);
    }

    static CompanionReply withoutConsent(CompanionReply reply) {
        List<PlannedAction> result = new ArrayList<>();
        boolean dropped = false;
        for (PlannedAction step : reply.actions()) {
            var order = step.type().equals("trade_items") ? CompanionTradeOrder.parse(step.item()) : null;
            if (order != null && order.consent()) {
                order = new CompanionTradeOrder(order.get(), order.enchantment(), order.level(), order.pay(), order.profession(), false, order.count());
                step = new PlannedAction(step.type(), step.seconds(), step.count(), order.pack(), step.slot(), step.location());
                dropped = true;
            }
            result.add(step);
        }
        return dropped ? new CompanionReply(reply.text(), List.copyOf(result), reply.repeat()) : reply;
    }

    /** His question about a deal since the player's previous line, or null. */
    private static JsonObject question(List<JsonObject> history) {
        for (JsonObject entry : history.reversed()) {
            String role = entry.get("role").getAsString(), text = entry.get("content").getAsString();
            // The outcome of his deeds and his own topics are kept in brackets as the user's: they are his, not the player's.
            if ("system".equals(role) || "user".equals(role) && !text.startsWith("[")) return null;
            if (asks(text)) return entry;
        }
        return null;
    }

    private static boolean asks(String text) {
        String his = plain(text);
        boolean warned = WARNING.matcher(his).find();
        return Arrays.stream(his.split("(?<=[.!?:;\\n])")).anyMatch(one -> one.endsWith("?") && !OPEN.matcher(one).find() && (warned || DEAL.matcher(one).find()));
    }

    /** His name does not count: the ordinary chat reaches him only with it («Олег, да»). */
    static boolean said(String line) {
        String name = CompanionIdentity.cleanName(OpenRouterConfig.SPEC.isLoaded() ? OpenRouterConfig.COMPANION_NAME.get() : OpenRouterConfig.COMPANION_NAME.getDefault());
        String said = plain(line).replaceAll("(?U)\\b" + Pattern.quote(plain(name)) + "\\b", " ");
        return !AGAINST.matcher(said).find() && ANSWER.matcher(said).matches();
    }

    private static String plain(String text) { return text.toLowerCase(Locale.ROOT).replace('ё', 'е'); }
}
