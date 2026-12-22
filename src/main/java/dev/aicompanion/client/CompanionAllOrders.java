package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOre;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * «Выкопай всю руду», «добудь всё железо, что видишь», «набери всю воду» (ticket 52): the ore step takes no number and the water every
 * empty bucket (PlannedAction.ALL_CARRIED). Only «всю», «всё», «весь» said of the ore itself count: «сколько сможешь» and «много» stay
 * one order's worth, a number said wins, and «всё» of something else («переплавь всё железо», «ну всё») takes nothing.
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
    /** A sentence, or the part of one where another work or another order to mine begins: «всё» and «не» there are not this one's. */
    private static final Pattern PARTS = Pattern.compile("(?U)[.!?;]|\\bпотом\\b|\\bзатем\\b|,(?=\\s*(?:а\\s+)?" + MINE + ")"
            + "|(?=\\b(?:переплав|расплав|пережг|сплав|пожар|отдай|дай|сложи|положи|убери|сделай|скрафти|принеси|выброс|выкин))");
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

    /** Where the words of one order's number may end; finer than {@link #PARTS}: «и добудь 2 угля» counts the coal. */
    private static final Pattern CLAUSES = Pattern.compile("(?U)[.!?;,]|\\b(?:потом|затем|и|а)\\b");
    /** What a number counts instead of the order for all: another thing, or a work that digs nothing. */
    private static final String OTHER = "\\b(?:(?:камн|булыжник|дерев|бревен|бревн|дров|песк|гравий|гравия|земл|глин)\\p{L}*"
            + "|(?:сделай|скрафти|построй|поставь|переплавь|пожарь|отдай|принеси|сложи|убери|положи|сруби|наруби)(?:те)?\\b)";
    private static final String WATER_WORDS = "\\b(?:ведр\\p{L}*|ведер|вод[аыуе]|водой)\\b";

    /** «Не больше стака»: a limit with no number before the word. */
    private static final Pattern STACK = Pattern.compile("(?U)\\b(?:стак|стака|стопку|стопка|стопки)\\b");

    private CompanionAllOrders() { }

    /** The model's plan by the player's words ({@code text} in lower case, ё as е): its ore steps and its water made orders for all. */
    static CompanionReply apply(String text, CompanionReply decoded) {
        boolean water = !numbered(text, null) && PARTS.splitAsStream(text).anyMatch(part -> !NEGATED.matcher(part).matches() && WATER.matcher(part).matches());
        var taken = EnumSet.noneOf(CompanionOre.Kind.class);
        boolean filling = false;
        List<PlannedAction> result = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            var kind = step.type().equals("mine_ore") ? CompanionOre.Kind.of(step.item()) : null;
            if (kind != null && allOf(text, kind)) {
                // The pieces of a long order of one kind are one order for all of it.
                if (taken.add(kind)) result.add(new PlannedAction(step.type(), step.seconds(), PlannedAction.ALL_CARRIED, step.item(), step.slot(), step.location()));
            } else if (water && step.type().equals("obtain_item") && step.item().equals("minecraft:water_bucket")) {
                // So are those of the water: the codec splits a long one, and the second would find no bucket left.
                if (!filling) result.add(new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, step.item()));
                filling = true;
            } else result.add(step);
        }
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    /**
     * A number said wins over «всю» — of its own order only (PR #472 review): a clause that names another thing keeps its number to
     * itself, any other one («добудь всё железо, 5 штук») limits this order. {@code kind} is null for the water.
     */
    private static boolean numbered(String value, CompanionOre.Kind kind) {
        String own = kind == null ? WATER_WORDS : "\\b(?:" + noun(kind) + "|" + GENERIC + ")\\b";
        var others = new StringBuilder(OTHER);
        if (kind != null) others.append('|').append(WATER_WORDS);
        for (var other : CompanionOre.Kind.values()) if (other != kind) others.append("|\\b").append(noun(other)).append("\\b");
        Pattern mine = Pattern.compile("(?U)" + own), elsewhere = Pattern.compile("(?U)" + others);
        return CLAUSES.splitAsStream(value).anyMatch(clause -> {
            int count = CompanionNumbers.parse(clause).count();
            return (count > 0 || count == CompanionNumbers.UNCLEAR || STACK.matcher(clause).find()) && (mine.matcher(clause).find() || !elsewhere.matcher(clause).find());
        });
    }

    /** Whether {@code text} (lower case, ё as е) asks to dig all of this ore. */
    static boolean allOf(String text, CompanionOre.Kind kind) {
        String value = text.replaceAll("(?U),?\\s*\\bпожалуйста\\b", "");
        if (numbered(value, kind)) return false;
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
