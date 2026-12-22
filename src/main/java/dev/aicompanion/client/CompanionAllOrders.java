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

    /** Where the words of one order's number may end; finer than {@link #PARTS}: «и добудь 2 угля» counts the coal. */
    private static final Pattern CLAUSES = Pattern.compile("(?U)[.!?;,]|\\b(?:потом|затем|и|а)\\b");
    private static final String WATER_WORDS = "(?:ведр\\p{L}*|ведер|вод[аыуе]|водой)\\b";
    private static final String PIECES = "(?:штук[уи]?|шт|кус(?:ок|ка|ков|очк\\p{L}*)|слит(?:ок|ка|ков)|единиц[уы]?)";
    /** «5 блоков» counts the ore only where nothing else follows: not «5 блоков земли», not «10 блоков вокруг». */
    private static final String BLOCKS = "блок(?:а|ов)?(?=\\s*(?:$|[.,!?;]|(?:хватит|достаточно|максимум|будет|мне|и|а|потом|затем|только)\\b))";
    private static final Pattern DISTANCE = Pattern.compile("(?sU).*\\b(?:в радиусе|в пределах|на расстоянии|на глубине|дальше|за|через|каждые)\\s+");
    /** Between two ores of one list: «железо и уголь», «весь уголь, всё железо». */
    private static final String LISTED = "(?U)\\s*(?:,|\\bи\\b)\\s*(?:" + ALL + "\\s+)?";
    private static final String LIMIT_WORDS = "\\b(?:не больше|не более|максимум|только|хватит)";
    private static final Pattern OTHER_ORDER = Pattern.compile("(?U)\\b(?:" + OTHER_WORK + "|постав|постро|слома)");
    private static final Pattern WORD = Pattern.compile("(?U)\\d+|\\p{L}+");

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
     * A number said wins over «всю» only when it is bound to this order (PR #472 review): «5 железа», «5 штук», «5 блоков», «не больше 5»,
     * «до 5», or a number alone in its clause; all but the first are of the ore named before them, and of every ore of a list they
     * follow («железо и уголь, 5 штук»). {@code kind} is null for the water.
     */
    private static boolean numbered(String value, CompanionOre.Kind kind) {
        var ores = new StringBuilder(GENERIC);
        for (var other : CompanionOre.Kind.values()) ores.append('|').append(noun(other)).append("\\b");
        String named = "(?:" + ores + "|" + WATER_WORDS + ")";
        Pattern own = Pattern.compile("(?U)" + (kind == null ? WATER_WORDS : "(?:" + noun(kind) + "\\b|" + GENERIC + ")"));
        // Every amount, said in digits, words or stacks, is one «#»; after «хватит» also in the genitive.
        String said = WORD.matcher(value).replaceAll(word -> CompanionNumbers.parse(word.group()).count() > 0
                        || word.group().matches("0+|ноль|нуля|нуль") ? "#" : word.group())
                .replaceAll("#(?:\\s+#)+", "#").replaceAll("(?U)(" + LIMIT_WORDS + "|\\bдо)\\s+(?:шести|семи|восьми|девяти|десяти|двадцати)\\b", "$1 #");
        for (int at = said.indexOf('#'); at >= 0; at = said.indexOf('#', at + 1)) {
            String before = said.substring(0, at), after = said.substring(at + 1);
            String[] clause = CLAUSES.split(before, -1);
            String start = clause[clause.length - 1];
            if (OTHER_ORDER.matcher(start).find()) continue;
            var noun = Pattern.compile("(?U)\\s*(?:(?:" + PIECES + "|блок(?:а|ов)?)\\s+)?(?:всего\\s+)?(" + named + ")").matcher(after);
            if (noun.lookingAt()) {
                if (own.matcher(noun.group(1)).matches()) return true;
                continue;
            }
            boolean bound = after.matches("(?sU)\\s*(?:" + PIECES + "|хватит|достаточно)\\b.*")
                    || !DISTANCE.matcher(before).matches() && Pattern.compile("(?U)\\s*" + BLOCKS).matcher(after).lookingAt()
                    // «До 5» after the order itself: «дойди до 100», «до 5 утра» are no amount.
                    || start.matches("(?sU)\\s*(?:" + MINE + "\\s+)?(?:(?:" + ALL + "\\s+)?" + named + "\\s+)?(?:только\\s+)?до\\s+")
                    && after.matches("(?sU)\\s*(?:$|[.,!?;].*|(?:" + PIECES + "|блок(?:а|ов)?)\\b.*)") || before.matches("(?sU).*(?:" + LIMIT_WORDS + "|\\bштук)\\s+")
                    || CLAUSES.split(after + " ", 2)[0].isBlank() && start.matches("(?sU)\\s*(?:" + MINE + "\\s+)?(?:(?:" + ALL + "\\s+)?" + named + "\\s+)?(?:мне\\s+)?(?:(?:нужно|надо)\\s+)?");
            if (!bound) continue;
            var names = Pattern.compile("(?U)\\b" + named);
            var found = names.matcher(before).results().toList();
            if (found.isEmpty()) return true;
            boolean apart = !names.matcher(start).find();
            for (int i = found.size() - 1; i >= 0; i--) {
                if (own.matcher(found.get(i).group()).matches()) return true;
                if (!apart || i == 0 || !before.substring(found.get(i - 1).end(), found.get(i).start()).matches(LISTED)) break;
            }
        }
        return false;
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
