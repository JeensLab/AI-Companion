package dev.aicompanion.client;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * «Всё» of one named thing — crafted from the bag, handed over, taken from a chest: count 0 in the plan (issue 52). A craft of
 * everything eats materials, so the player's words decide it: a «всё» said of that step, not of anything.
 */
final class CompanionWholeStockOrder {
    private static final Pattern EVERY = Pattern.compile("(?U)\\b(все|всю|весь|из всех|из всего|из всей)\\b");
    /** «Всё, теперь…», «Олег, всё.»: the word that opens a request, not an amount. */
    private static final Pattern LEAD = Pattern.compile("(?U)^\\s*(?:\\p{L}+\\s*,\\s*)?все\\s*[,.!]");
    /** «Всё, что есть» belongs to the clause before it. */
    private static final Pattern WHAT_THERE_IS = Pattern.compile("(?U),\\s*все\\s*,?\\s*что\\s+(есть|у тебя|у меня|там|лежит)");
    /** A «всё» that is no amount of a thing. */
    private static final Pattern IDIOM = Pattern.compile("(?U)\\bвсе[- ]таки\\b"
            + "|\\bвсе (равно|же|еще|время|как|в порядке|вместе|нормально|хорошо|понял\\p{L}*|ясно|пока|для|чтобы|сам|сама|такое)\\b"
            + "|\\bвсе,? что (нужно|надо|потребуется|необходимо)\\b"
            + "|\\bмы все\\b|\\b(весь|всю) (день|ночь|вечер|жизнь)\\b"
            + "|\\b(и|вот и|это|на этом) все(?=\\s*(?:[,.;:!?]|$))");
    private static final String CLAUSE = "[,.;:!?]|\\s+(?:и|а|потом|затем)\\s+";
    private static final Pattern CRAFT = verbs("\\p{L}*дела\\p{L}*|\\p{L}*крафт\\p{L}*|созда\\p{L}*|перераб\\p{L}*|распил\\p{L}*|смастер\\p{L}*"
            + "|изготов\\p{L}*|преврати\\p{L}*|пусти\\p{L}*");
    private static final Pattern GIVE = verbs("отда\\p{L}*|дай\\p{L}*|давай|передай\\p{L}*|выдай|подай|скин\\p{L}*|кинь|принес\\p{L}*|гони|верни");
    private static final Pattern TAKE = verbs("забер\\p{L}*|забирай|возьми\\p{L}*|взять|достань|достать|достава\\p{L}*|вытащ\\p{L}*|выгреб\\p{L}*|бери|захват\\p{L}*");
    private static final Pattern NOT = Pattern.compile("(?U)\\bне\\b");

    private CompanionWholeStockOrder() { }

    private static Pattern verbs(String words) { return Pattern.compile("(?U)\\b(?:" + words + ")\\b"); }

    static boolean takes(String type) { return "craft_item".equals(type) || "give_items".equals(type) || "take_items".equals(type); }

    private static boolean named(PlannedAction step) { return takes(step.type()) && !step.item().isEmpty() && !"all".equals(step.item()); }

    /** {@code text}: the request in lower case with «ё» as «е». */
    static CompanionReply apply(String text, CompanionReply decoded) {
        long asked = decoded.actions().stream().filter(CompanionWholeStockOrder::named).count();
        if (asked == 0) return decoded;
        String said = WHAT_THERE_IS.matcher(LEAD.matcher(text).replaceFirst("")).replaceAll(" все что $1");
        List<String> clauses = Arrays.stream(IDIOM.matcher(said).replaceAll(" ").split(CLAUSE)).filter(clause -> EVERY.matcher(clause).find()).toList();
        boolean number = text.matches(CompanionPlanRequirements.NUMBER);
        List<PlannedAction> result = decoded.actions().stream().map(step -> {
            if (!named(step)) return step;
            // The model's zero with no such word said is a missing number.
            if (step.count() == PlannedAction.ALL_CARRIED)
                return clauses.isEmpty() ? withCount(step, "food".equals(step.item()) && !"craft_item".equals(step.type()) ? 64 : 1) : step;
            // The model's number for a «всё»: only when there is one step it can be about, and its own verb is in that clause.
            Pattern verb = "craft_item".equals(step.type()) ? CRAFT : "give_items".equals(step.type()) ? GIVE : TAKE;
            return !number && asked == 1 && clauses.stream().anyMatch(clause -> verb.matcher(clause).find() && !NOT.matcher(clause).find())
                    ? withCount(step, PlannedAction.ALL_CARRIED) : step;
        }).toList();
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), result, decoded.repeat());
    }

    private static PlannedAction withCount(PlannedAction step, int count) {
        return new PlannedAction(step.type(), step.seconds(), count, step.item(), step.slot(), step.location());
    }
}
