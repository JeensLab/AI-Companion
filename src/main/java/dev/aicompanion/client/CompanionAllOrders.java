package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOre;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * «Выкопай всю руду», «добудь всё железо, что видишь», «набери всю воду» (ticket 52): the ore step takes no number and the water every
 * empty bucket (PlannedAction.ALL_CARRIED). Only «всю», «всё», «весь» said of the ore itself count: «сколько сможешь» and «много» stay
 * one order's worth, the model's own number stays when the player said it, and «всё» of something else («переплавь всё железо», «ну всё») takes nothing.
 */
final class CompanionAllOrders {
    private static final String ALL = "(?:всю|все|весь)";
    private static final String ANY_ORE = "(?:уг|желез|мед|лазурит|золот|редстоун|алмаз|изумруд|кварц)";
    /** «Руду» of no kind: every ore step of the plan; «руду железа» is the iron's. */
    private static final String GENERIC = "руд(?:а|у|ы|е|ой)?(?!\\s+" + ANY_ORE + ")";
    private static final String FILLER = "(?:эту|эти|это|этот|ту|те|доступн\\p{L}*|видим\\p{L}*|ближайш\\p{L}*|остальн\\p{L}*|оставш\\p{L}*|наш\\p{L}*|тут|здесь|там|руду|руды)";
    /** Orders to mine: the imperative, the infinitive, «давай выкопаем», «накопаешь?». A past one («выкопал всё?») is a remark, not an order. */
    private static final String MINE = "(?:(?:до|да)будь(?:те)?|добудем|добудешь|добыть|добывай(?:те)?|добывать|добываем|(?:на|вы|по|с)?копа(?:й(?:те)?|ть|ем|ешь)"
            + "|(?:вы|на)капыва(?:й(?:те)?|ть|ем)|копни(?:те)?|наковыря(?:й(?:те)?|ть)|наколи(?:те)?|наколоть|выруби(?:те)?|вырубить|вырубай(?:те)?"
            + "|(?:по)?долби(?:те|ть|м)?|собери(?:те)?|собирай(?:те)?|собрать|соберем|набери(?:те)?|набирай(?:те)?|набрать|наберем)\\b";
    private static final String AROUND = "(?:тут|здесь|рядом|поблизости)";
    /** Where another work begins. */
    private static final String OTHER_WORK = "переплав|расплав|пережг|сплав|пожар|отдай|дай|сложи|положи|убери|сделай|скрафти|принеси|выброс|выкин";
    /** A sentence, or the part of one where another work or another order to mine begins: «всё» and «не» there are not this one's. */
    private static final Pattern PARTS = Pattern.compile("(?U)[.!?;]|\\bпотом\\b|\\bзатем\\b|,(?=\\s*(?:а\\s+)?" + MINE + ")"
            + "|(?=\\b(?:" + OTHER_WORK + "))");
    private static final Pattern MINING = Pattern.compile("(?sU).*\\b" + MINE + ".*");
    /** A question, or «не» said of the digging or of the filling itself: «не уходи далеко», «не трогай алмазы» forbid something else. */
    private static final Pattern NEGATED = Pattern.compile("(?sU).*\\b(?:почему|зачем|сколько\\s+у\\s+тебя"
            + "|не\\s+(?:(?:надо|нужно|стоит|смей|вздумай|следует|хочу|буду|будем)\\b(?:\\s+\\p{L}+){0,3}?\\s+)?"
            + "(?:добу|дабу|добы|накоп|выкоп|выкап|копа|копн|покоп|наковыр|накол|выруб|долб|собер|соби|собр|набер|набир|набр|наполн|заполн|начерп|зачерпн|налей))\\p{L}*\\b.*");
    /** «Всю» of what the ore is for, or «не всю»: «на всю железную броню», «чтобы сделать всю». */
    private static final Pattern PURPOSE = Pattern.compile("(?U)(?:\\b(?:на|для|чтобы|чтоб)\\b(?:\\s+\\p{L}+){0,2}|\\bне)\\s*$");
    /** «Накопай всё, что видишь»; «там руда, выкопай всё». */
    private static final Pattern EVERYTHING = Pattern.compile("(?U)\\bвсе,?\\s+что\\s+(?:" + AROUND + "\\s+)?(?:ты\\s+)?(?:" + AROUND + "\\s+)?(?:видишь|увидишь|найдешь|видно)\\b"
            + "|\\b" + MINE + "(?:-?ка)?\\s+(?:все|всю)(?:\\s+" + AROUND + ")?(?:\\s+и)?\\s*,?\\s*$");
    private static final Pattern WATER = Pattern.compile("(?sU).*\\b(?:набер|набир|начерпа|зачерпн|налей)\\p{L}*\\b.*\\b(?:всю\\s+воду|воду\\s+всю)\\b.*"
            // «Наполни все вёдра»: nothing but the water between the verb and «все».
            + "|.*\\b(?:набери|набирай|наполни|заполни)(?:те)?(?:-?ка)?(?:\\s+(?:воды|воду))?(?:\\s+во?)?\\s+все(?:\\s+пустые)?\\s+(?:ведра|ведер)\\b.*");
    /** A verb that tells of something else: the past («потратил», «кончилось»), a reflexive present, «ушел», «нет». */
    private static final Pattern OTHER_VERB = Pattern.compile("(?U)\\b(?:\\p{L}{2,}[аяиыуе]л[аои]?(?:сь|ся)?|\\p{L}+[шс]л[аои](?:сь)?|\\p{L}+(?:ется|ится|ются|ятся)|ушел|нет)\\b");

    private CompanionAllOrders() { }

    /**
     * The model's plan by the player's words ({@code text} in lower case, ё as е): its ore steps and its water made orders for all.
     * {@code model}: the plan before the player's amount was written into it. A number of the model's that he said himself («5 блоков
     * нам хватит», «лимит 5») stays as the model gave it, wherever he put the words (PR #472 reviews).
     */
    static CompanionReply apply(String text, CompanionReply model, CompanionReply decoded) {
        boolean water = PARTS.splitAsStream(text).anyMatch(part -> !NEGATED.matcher(part).matches() && WATER.matcher(part).matches())
                && !saidOfIt(text, model, "obtain_item", "minecraft:water_bucket");
        Set<String> taken = new HashSet<>();
        boolean filling = false;
        List<PlannedAction> result = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            var kind = step.type().equals("mine_ore") ? CompanionOre.Kind.of(step.item()) : null;
            if (kind != null && allOf(text, kind)) {
                // The pieces of a long order of one kind are one order: for all of it, or the model's own.
                if (!taken.add(step.item())) continue;
                if (saidOfIt(text, model, step.type(), step.item())) result.addAll(of(model, step.type(), step.item()));
                else result.add(new PlannedAction(step.type(), step.seconds(), PlannedAction.ALL_CARRIED, step.item(), step.slot(), step.location()));
            } else if (water && step.type().equals("obtain_item") && step.item().equals("minecraft:water_bucket")) {
                // So are those of the water: the codec splits a long one, and the second would find no bucket left.
                if (!filling) result.add(new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, step.item()));
                filling = true;
            } else result.add(step);
        }
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    /**
     * Whether the model's number for this is one the player said. Where another step has the very same number (the model's default
     * beside «…и 4 алмаза»), a number standing right before the name of another thing is that thing's.
     */
    private static boolean saidOfIt(String text, CompanionReply model, String type, String item) {
        int own = total(model, type, item);
        if (model.actions().stream().noneMatch(step -> !step.item().equals(item) && total(model, step.type(), step.item()) == own))
            return numbers(text).contains(own);
        String name = item.endsWith("water_bucket") ? "ведр\\p{L}*|ведер|вод[ыу]" : noun(CompanionOre.Kind.of(item)) + "|руд\\p{L}*";
        Pattern before = Pattern.compile("(?U)\\b(?:\\d+|\\p{L}+)\\b(?=\\s+(?!(?:штук\\p{L}*|шт|блок\\p{L}*|кус\\p{L}*|слит\\p{L}*"
                + "|хватит|достаточно|максимум|нам|мне|и|а|" + name + ")\\b)\\p{L})");
        return numbers(before.matcher(text).replaceAll(word -> CompanionNumbers.parse(word.group()).count() == own ? "" : word.group())).contains(own);
    }

    private static int total(CompanionReply reply, String type, String item) {
        return of(reply, type, item).stream().mapToInt(PlannedAction::count).sum();
    }

    private static List<PlannedAction> of(CompanionReply reply, String type, String item) {
        return reply.actions().stream().filter(step -> step.type().equals(type) && step.item().equals(item)).toList();
    }

    /** Every amount said, by one word or two («два стака», «двадцать пять»), also in the genitive («не больше десяти»). */
    private static Set<Integer> numbers(String text) {
        String[] words = text.replaceAll("(?U)\\bвосьми\\b", "восемь").replaceAll("(?U)(надцат|дцат|шест|сем|девят|десят)и\\b", "$1ь").split("(?U)[^\\p{L}\\d]+");
        Set<Integer> numbers = new HashSet<>();
        for (int at = 0; at < words.length; at++)
            for (String said : new String[]{words[at], at + 1 < words.length ? words[at] + " " + words[at + 1] : words[at]}) {
                int count = CompanionNumbers.parse(said).count();
                // «Стак»: the model may give no more than one order for ore holds.
                if (count > 0) numbers.addAll(List.of(count, Math.min(count, 3 * dev.aicompanion.entity.CompanionWork.MAX_ORE)));
            }
        return numbers;
    }

    /** Whether {@code text} (lower case, ё as е) asks to dig all of this ore and names no amount: an order that needs no model. */
    static boolean wholeOf(String text, CompanionOre.Kind kind) {
        return numbers(text).isEmpty() && allOf(text, kind);
    }

    private static boolean allOf(String text, CompanionOre.Kind kind) {
        String value = text.replaceAll("(?U),?\\s*\\bпожалуйста\\b", "");
        String ore = "(?:" + noun(kind) + "|" + GENERIC + ")";
        Pattern said = Pattern.compile("(?U)\\b" + ALL + "\\s+(?:" + FILLER + "\\s+){0,2}" + ore + "\\b"
                // «Железо всё»: at the end of its part only, not «железа все равно».
                + "|\\b" + ore + "(?:\\s+руд\\p{L}*)?\\s+" + ALL + "(?=\\s*(?:$|,|(?:что|тут|здесь|рядом|поблизости)\\b))");
        for (String part : PARTS.split(value)) {
            if (!MINING.matcher(part).matches() || NEGATED.matcher(part).matches()) continue;
            for (Pattern pattern : List.of(said, EVERYTHING))
                if (pattern.matcher(part).results().anyMatch(match -> !PURPOSE.matcher(part.substring(0, match.start())).find()
                        && ordered(part, match.start(), match.end()))) return true;
        }
        return false;
    }

    /** The clause of the match, between commas, orders the mining or at least tells of nothing else («…, всё железо кончилось»). */
    private static boolean ordered(String part, int start, int end) {
        int from = part.lastIndexOf(',', start) + 1, to = part.indexOf(',', end);
        String clause = part.substring(from, to < 0 ? part.length() : to);
        return MINING.matcher(clause).matches() || !OTHER_VERB.matcher(clause).find();
    }

    /** The names of the ore itself; an adjective of it names the ore only with «руда» («всю железную броню» is no ore). */
    private static String noun(CompanionOre.Kind kind) {
        return switch (kind) {
            case COAL -> "(?:уголь|угля|уголек|уголька|угольк[иу]|угольков|угольн\\p{L}+\\s+руд\\p{L}*)";
            case IRON -> "(?:железо|железа|железн\\p{L}+\\s+руд\\p{L}*)";
            case COPPER -> "(?:медь|меди|медью|медн\\p{L}+\\s+руд\\p{L}*)";
            case LAPIS -> "(?:лазурит(?:а|у|ы|ов)?|лазуритов\\p{L}+\\s+руд\\p{L}*)";
            case GOLD -> "(?:золото|золота|золот\\p{L}+\\s+руд\\p{L}*)";
            case REDSTONE -> "(?:редстоун(?:а|у|ы|ов)?|редстоунов\\p{L}+\\s+руд\\p{L}*)";
            case DIAMOND -> "(?:алмаз(?:а|ы|ов)?|алмазн\\p{L}+\\s+руд\\p{L}*)";
            case EMERALD -> "(?:изумруд(?:а|ы|ов)?|изумрудн\\p{L}+\\s+руд\\p{L}*)";
            case QUARTZ -> "(?:кварц(?:а|у)?|кварцев\\p{L}+\\s+руд\\p{L}*)";
        };
    }
}
