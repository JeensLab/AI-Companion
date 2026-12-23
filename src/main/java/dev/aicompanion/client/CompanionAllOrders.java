package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOre;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * «Выкопай всю руду», «добудь всё железо, что видишь», «набери всю воду» (ticket 52): the ore step takes no number and the water every
 * empty bucket (PlannedAction.ALL_CARRIED). Only an order with «всё» in it is read here, and the model's number becomes «всё» only when
 * every word of the order is known: an ore left alone, a limit of his, a part about another work. A word not known leaves the model's
 * number; beside a word of restriction it is asked about.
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
    /** A sentence, or the part of one where another work or another order to mine begins: «всё» there is not this one's. */
    private static final Pattern PARTS = Pattern.compile("(?U)[.!?;]|\\bпотом\\b|\\bзатем\\b|,(?=\\s*(?:а\\s+)?" + MINE + ")"
            + "|(?=\\b(?:" + OTHER_WORK + "))");
    private static final Pattern MINING = Pattern.compile("(?sU).*\\b" + MINE + ".*");
    /** «Накопай всё, что видишь»; «там руда, выкопай всё». */
    private static final Pattern EVERYTHING = Pattern.compile("(?U)\\bвсе,?\\s+что\\s+(?:" + AROUND + "\\s+)?(?:ты\\s+)?(?:" + AROUND + "\\s+)?(?:видишь|увидишь|найдешь|видно)\\b"
            + "|\\b" + MINE + "(?:-?ка)?\\s+(?:все|всю)(?:\\s+" + AROUND + ")?(?:\\s+и)?\\s*,?\\s*$");
    private static final Pattern WATER = Pattern.compile("(?sU).*\\b(?:набер|набир|начерпа|зачерпн|налей)\\p{L}*\\b.*\\b(?:всю\\s+воду|воду\\s+всю)\\b.*"
            // «Наполни все вёдра»: nothing but the water between the verb and «все».
            + "|.*\\b(?:набери|набирай|наполни|заполни)(?:те)?(?:-?ка)?(?:\\s+(?:воды|воду))?(?:\\s+во?)?\\s+все(?:\\s+пустые)?\\s+(?:ведра|ведер)\\b.*");
    private static final Pattern ALL_SAID = Pattern.compile("(?U)\\b" + ALL + "\\b");

    private static final String BUCKETS = "(?:ведр\\p{L}*|ведер)";
    private static final String WATER_NAME = "(?:вод[ыуой]+|" + BUCKETS + ")";
    private static final String ANY_NAME = "(?:руд\\p{L}*\\s+)?(?:" + Arrays.stream(CompanionOre.Kind.values()).map(CompanionAllOrders::noun)
            .collect(Collectors.joining("|")) + ")\\b";
    /** «Уголь и медь», «угля, меди и золота». */
    private static final String LIST = ANY_NAME + "(?:(?:\\s+(?:и|или|ни|с|а также|и еще)\\s+|\\s*,\\s*(?:(?:а также|и еще)\\s+)?)" + ANY_NAME
            + "(?!\\s+(?:" + MINE + "|бери)))*";
    private static final String LATER = "(?:пока(?:\\s+что)?|сейчас|потом|на потом)";
    private static final String NOT = "не\\s+(?:трогай|трожь|бери|копай|добывай|выкапывай|собирай|(?:надо|нужно|нужен|нужна|нужны)(?:\\s+(?:копать|добывать|брать|трогать))?)";
    /** An ore he leaves: «кроме угля», «не трогай уголь»; «уголь не надо», «уголь оставь на потом» where the clause ends with it. */
    private static final Pattern EXCLUDED = Pattern.compile("(?U)\\b(?:(?:(?:только|пока) )?(?:кроме|без|за исключением|исключая|только не|а не|но не|оставь(?:те)?|отложи(?:те)?|" + NOT + ")"
            + "(?:\\s+(?:" + LATER + "|только))*\\s+(?<before>" + LIST + ")(?:\\s+" + LATER + ")*"
            + "|(?<after>" + LIST + ")(?:\\s+(?:тоже|вообще|мне|нам|пожалуйста|лучше|" + LATER + "))*?\\s+(?:" + NOT + "|не в счет|оставь(?:те)?|отложи(?:те)?"
            + "|подождет|на потом|(?:на|в) следующий раз)(?:\\s+" + LATER + ")*(?=\\s*(?:$|[,.!?;:)]|(?:пожалуйста|вообще|совсем|тоже|а|но|и)\\b)))");
    /** «Только железо»: every other ore is left. */
    private static final Pattern ONLY = Pattern.compile("(?U)(?<!\\bне )\\b(?:только|лишь|исключительно|но 1)\\s+(?<only>(?:" + ALL + "\\s+)?" + LIST + "(?:\\s+и\\s+" + ALL + "\\s+" + ANY_NAME + ")?)"
            + "(?=\\s*(?:$|[,.!?;:)]|(?:пожалуйста|нужн\\p{L}*|надо|бери|копай|добудь)\\b))");
    private static final Pattern MINE_BEFORE = Pattern.compile("(?U)\\b" + MINE + "(?:\\s+(?:мне|нам|все|всю|весь))?\\s+$");

    /* A part that says nothing of the digging: another work, a caution, a reason, what someone has, a distance or a time. */
    private static final String ELSEWHERE = "(?:переплав|расплав|пережг|сплав|плавить|пожар|отдай|дай|сложи|положи|убери|сделай|скрафт|принеси|отнеси|выброс|выкин"
            + "|убей|остав\\p{L}*\\s+(?:себе|в сундук|в печи|дома|у печк)|иди|идти|дойди|сходи|сломай|поставь|построй|уходи|уйди|отходи|отойди|пройди|спустись|поднимись|вернись|возвращайся|приходи|лезь|утони|торопись|трать|остерегай)";
    private static final Pattern SEGMENTS = Pattern.compile("(?U)[,.!?;:()]|\\b(?:и|а|но)\\b(?=\\s+" + MINE + ")|(?<!\\d |\\d \\p{L}{2,15} |не |надо |нужно |потом |затем )\\b(?=(?:(?:потом|затем) )?" + ELSEWHERE + ")");
    private static final Pattern ASIDE = Pattern.compile("(?sU)(?!.*\\b" + MINE + ").*(?:\\b" + ELSEWHERE
            + "|\\bсебе остав|\\bне хватает\\b|\\bнет$).*"
            + "|\\s*(?:а\\s+)?(?:у (?:меня|нас|тебя)|там|в сундуке|я вижу|(?:я )?нашел)\\b(?!.*\\b(?:не|остав\\p{L}*|хватает|хватит)\\b).*"
            + "|\\s*(?:только\\s+)?(?:осторожно|аккуратно|быстро)\\s*");
    private static final Pattern DISTANCE = Pattern.compile("(?U)(?:\\bне )?\\b(?:дальше|глубже)(?: чем)?(?: на)? \\d+(?: блок\\p{L}*)?"
            + "|\\b(?:в )?(?:радиус\\p{L}*|на расстоянии|на высоте|на глубине|глубина)(?: до)? \\d+(?: блок\\p{L}*)?|\\b(?:в|за) \\d+ блок(?:ах|ов)(?: отсюда)?|(?<=далеко, )максимум \\d+ блок\\p{L}*"
            + "|\\b(?:на )?\\d+ блок\\p{L}* (?:вниз|вверх|вокруг|отсюда)|\\bкопай до \\d+$|\\b(?:(?:я )?жду|за|через) \\d+ минут\\p{L}*"
            + "|\\bдо (?:заката|рассвета|темноты|\\d+ (?:утра|вечера|ночи))");
    private static final Pattern CLAUSES = Pattern.compile("(?U)[,.!?;:()]|(?<!хватит )\\b(?:и|а|но|потом|затем)\\b(?=(?:\\s+\\p{L}+)?\\s+\\d|\\s+(?:" + ALL + "\\b|" + MINE + "))");
    /** The words around a number that make it his limit. */
    private static final Pattern CUES = Pattern.compile("(?U)\\b(?:не (?:больше|более)(?: чем)?|больше \\d+(?: \\p{L}+)? не (?:надо|нужно|копай|бери|добывай)"
            + "|пока не (?:будет|наберешь)|когда накопаешь|как добудешь|остановись(?: на| после)?|стоп(?: на)?|самое большее|от силы|за глаза|за раз"
            + "|не (?:надо|нужно) больше|того и другого|на " + ALL + "(?: про все)?|в (?:сумме|общем|общей сложности)|максимум|только|хватит|достаточно|надо|нужно|мне|нам|лимит|предел|ограничься|чтоб|чтобы"
            + "|где-то|около|примерно|до|штук\\p{L}*|шт|блоч?\\p{L}*|слит\\p{L}*|руд|всего|вместе|суммарно|будет|вполне|уже|пока|по|каждого)\\b");
    private static final Pattern EACH = Pattern.compile("(?U)\\b(?:по \\d|каждого\\b|того и другого\\b)");
    /** «Хотя бы 5» is no limit; beside «оставь» the other word stays and is asked about. */
    private static final Pattern AT_LEAST = Pattern.compile("(?U)\\b(?:или )?(?:хотя бы|минимум|не меньше|не менее) \\d+(?: (?:блоч?|штук)\\p{L}*)?");
    private static final Pattern KNOWN = Pattern.compile("(?U)\\b(?:" + MINE + "|(?:наполни|заполни|начерпай|зачерпни|налей)(?:те)?|" + ANY_NAME + "|руд\\p{L}*|" + WATER_NAME
            + "|" + ALL + "|" + FILLER + "|что(?: ты)? (?:видишь|увидишь|найдешь|видно)|" + AROUND + "|пустые|во?|и|а|но|ну|же|еще|тоже|даже|особенно|в первую очередь"
            + "|пожалуйста|давай|олег|будь добр|нужно|надо|можешь|мне|нам|сначала|не забудь|не только|ка|немного угля|ничего не оставляй|ни(?: блока)? не (?:оставляй|пропусти|пропускай))(?![\\p{L}])");
    private static final Pattern DOUBT = Pattern.compile("(?U)\\b(?:не|ни|нет|нельзя|без|кроме|помимо|исключ\\p{L}*|только|лишь|остав\\p{L}*|остал\\p{L}*|остан[еуь]\\p{L}*"
            + "|остальн\\p{L}*|потом|позже|попозже|пропус\\p{L}*|хватит|хватает|сам|сама|пусть|половин\\p{L}*|чуть|чуток|подожд\\p{L}*|отлож\\p{L}*|раз"
            + "|игнор\\p{L}*|обход\\p{L}*|обойд\\p{L}*|лишн\\p{L}*|необязат\\p{L}*|забей|плевать|мои|много|немного)\\b");
    private static final Pattern LETTERS = Pattern.compile("\\p{L}");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern WORD = Pattern.compile("(?U)\\d+|\\p{L}+");
    /** The answer it asks for is a whole order: a direct one, run without the model and without a second question. */
    static final String ASK = "Не понял, сколько брать, — пока ничего не трогаю. Повтори одной фразой: «добудь 5 железа» или «добудь всё железо».";

    private CompanionAllOrders() { }

    /** What his words say: ores he leaves, limits by ore (null the water), and whether every word is known. */
    private record Read(Set<CompanionOre.Kind> excluded, Map<CompanionOre.Kind, Integer> limits, boolean known) { }

    /**
     * The model's plan by the player's words ({@code text} in lower case, ё as е): its ore steps and its water made orders for all,
     * or held to the limit he put on them. No actions and {@link #ASK} when the words cannot be told.
     */
    static CompanionReply apply(String text, CompanionReply decoded) {
        if (!ALL_SAID.matcher(text).find() || decoded.actions().stream().noneMatch(step -> step.type().equals("mine_ore") || bucket(step))) return decoded;
        Read read = read(text, decoded.actions());
        if (read == null) return new CompanionReply(ASK, List.of());
        String kept = leftAlone(text, new HashSet<>());
        boolean water = PARTS.splitAsStream(text).anyMatch(part -> WATER.matcher(part).matches());
        Set<String> taken = new HashSet<>();
        List<PlannedAction> result = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            var kind = step.type().equals("mine_ore") ? CompanionOre.Kind.of(step.item()) : null;
            if (read.excluded.contains(kind)) continue;
            boolean ore = kind != null && allOf(kept, kind);
            Integer limit = ore || water && bucket(step) ? read.limits.get(kind) : null;
            if (limit == null && !(read.known && (ore || water && bucket(step)))) {
                result.add(step);
                continue;
            }
            // The pieces of a long order of one thing are one order (the codec splits a long one).
            if (!taken.add(step.item())) continue;
            if (limit == null) result.add(ore ? new PlannedAction(step.type(), step.seconds(), PlannedAction.ALL_CARRIED, step.item(), step.slot(), step.location())
                    : new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, step.item()));
            else {
                int chunk = ore ? dev.aicompanion.entity.CompanionWork.MAX_ORE : limit;
                for (int left = limit; left > 0; left -= chunk)
                    result.add(new PlannedAction(step.type(), step.seconds(), Math.min(chunk, left), step.item(), step.slot(), step.location()));
            }
        }
        if (result.isEmpty() || result.size() > CompanionPlanCodec.MAX_STEPS) return new CompanionReply(ASK, List.of());
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    private static boolean bucket(PlannedAction step) {
        return step.type().equals("obtain_item") && step.item().equals("minecraft:water_bucket");
    }

    /** Null when the words are to be asked about. */
    private static Read read(String text, List<PlannedAction> plan) {
        String digits = DISTANCE.matcher(digits(text).replaceAll("\\s[-—]\\s", " ")).replaceAll(" ");
        String said = SEGMENTS.splitAsStream(digits).map(part -> ASIDE.matcher(part).matches() ? "" : part).collect(Collectors.joining(","));
        Set<CompanionOre.Kind> excluded = new HashSet<>();
        said = leftAlone(said, excluded);
        // The ores still to be dug, and the water as null.
        var wanted = plan.stream().filter(step -> step.type().equals("mine_ore") || bucket(step))
                .map(step -> CompanionOre.Kind.of(step.item())).filter(kind -> !excluded.contains(kind)).distinct().toList();
        Map<CompanionOre.Kind, Integer> limits = new HashMap<>();
        boolean known = true;
        List<CompanionOre.Kind> before = List.of();
        boolean beforeAll = false;
        for (String clause : CLAUSES.split(said)) {
            String rest = AT_LEAST.matcher(clause).replaceAll(" ");
            var numbers = NUMBER.matcher(rest).results().map(found -> found.group()).toList();
            if (!numbers.isEmpty()) rest = NUMBER.matcher(CUES.matcher(rest).replaceAll(" ")).replaceAll(" ");
            rest = KNOWN.matcher(rest).replaceAll(" ");
            if (DOUBT.matcher(rest).find()) return null;
            boolean strange = LETTERS.matcher(rest).find();
            // «И 5 свечей» where the plan makes five candles: the number and its thing are that step's.
            if (strange && !numbers.isEmpty() && plan.stream().anyMatch(step -> !step.type().equals("mine_ore") && !bucket(step)
                    && numbers.contains(String.valueOf(step.count())))) continue;
            known &= !strange;
            List<CompanionOre.Kind> named = new ArrayList<>(Arrays.stream(CompanionOre.Kind.values())
                    .filter(kind -> Pattern.compile("(?U)\\b" + noun(kind) + "\\b").matcher(clause).find()).toList());
            if (!numbers.isEmpty()) {
                if (strange || numbers.size() > 1 || named.size() > 1) return null;
                List<CompanionOre.Kind> whose = !named.isEmpty() ? named : wanted.size() == 1 || EACH.matcher(clause).find() ? wanted
                        : before.size() == 1 && !beforeAll ? before : null;
                if (whose == null) return null;
                // «Стак»: no more than the model may give for ore.
                int count = (int) Math.min(Long.parseLong(numbers.getFirst().substring(0, Math.min(6, numbers.getFirst().length()))),
                        3 * dev.aicompanion.entity.CompanionWork.MAX_ORE);
                for (var kind : whose) if (count > 0 && !Integer.valueOf(count).equals(limits.merge(kind, count, (old, now) -> old))) return null;
            }
            before = named;
            beforeAll = ALL_SAID.matcher(clause).find();
        }
        return new Read(excluded, limits, known);
    }

    /** {@code text} without the words that leave an ore alone; those kinds go into {@code excluded}. */
    private static String leftAlone(String text, Set<CompanionOre.Kind> excluded) {
        var only = ONLY.matcher(text);
        if (only.find()) {
            for (var kind : CompanionOre.Kind.values())
                if (!Pattern.compile("(?U)\\b" + noun(kind) + "\\b").matcher(only.group("only")).find()) excluded.add(kind);
            text = text.substring(0, only.start()) + text.substring(only.start("only"));
        }
        var found = EXCLUDED.matcher(text);
        StringBuilder rest = new StringBuilder();
        int copied = 0;
        while (found.find()) {
            String names = found.group("before");
            int from = found.start();
            if (names == null) {
                names = found.group("after");
                // «Добудь железо и уголь не трогай»: the first is the verb's, only the last is left.
                String head = text.substring(0, from);
                if (MINE_BEFORE.matcher(head).find() || names.contains(",") && !head.matches("(?s)(.*[,.!?;])?\\s*")) {
                    var last = Pattern.compile("(?U)\\b" + ANY_NAME).matcher(names);
                    int at = 0;
                    while (last.find()) at = last.start();
                    names = names.substring(at);
                    from += at;
                }
            }
            for (var kind : CompanionOre.Kind.values())
                if (Pattern.compile("(?U)\\b" + noun(kind) + "\\b").matcher(names).find()) excluded.add(kind);
            rest.append(text, copied, from).append(' ');
            copied = found.end();
        }
        return rest.append(text.substring(copied)).toString();
    }

    /** The amounts said in words written as digits: «двадцати пяти» is 25, «два стака» 128, «5-ти штук» 5. */
    private static String digits(String text) {
        // «Ни одного не оставляй» counts nothing, and coordinates are no amount.
        String words = text.replaceAll("(?U)\\bни одн\\p{L}+", "ни").replaceAll("(?U)(?:\\bна )?-?\\d+\\s*,\\s*-?\\d+\\s*,\\s*-?\\d+", "")
                .replaceAll("(?U)(\\d)-?(?:ти|ми|х|и)\\b", "$1").replaceAll("(?U)(\\d)(?=\\p{L})", "$1 ").replaceAll("(?U),\\s*чем\\b", " чем");
        var found = WORD.matcher(words).results().filter(word -> word.group().startsWith("пол") && word.group().endsWith("тора")
                || CompanionNumbers.parse(word.group()).count() > 0).toList();
        StringBuilder result = new StringBuilder();
        int copied = 0;
        for (int first = 0, next = 1; first < found.size(); first = next++) {
            while (next < found.size() && found.get(next).start() == found.get(next - 1).end() + 1 && words.charAt(found.get(next - 1).end()) == ' ') next++;
            int start = found.get(first).start(), end = found.get(next - 1).end();
            int count = CompanionNumbers.parse(words.substring(start, end)).count();
            result.append(words, copied, start).append(count > 0 ? String.valueOf(count) : found.subList(first, next).stream()
                    .map(word -> String.valueOf(CompanionNumbers.parse(word.group()).count())).collect(Collectors.joining(" ")));
            copied = end;
        }
        return result.append(words.substring(copied)).toString();
    }

    /** Whether {@code text} (lower case, ё as е) asks to dig all of this ore and names no amount: an order that needs no model. */
    static boolean wholeOf(String text, CompanionOre.Kind kind) {
        return !NUMBER.matcher(digits(text)).find() && allOf(leftAlone(text, new HashSet<>()), kind);
    }

    private static boolean allOf(String text, CompanionOre.Kind kind) {
        String value = text.replaceAll("(?U),?\\s*\\bпожалуйста\\b", "");
        String ore = "(?:" + noun(kind) + "|" + GENERIC + ")";
        Pattern said = Pattern.compile("(?U)\\b" + ALL + "\\s+(?:" + FILLER + "\\s+){0,2}" + ore + "\\b"
                // «Железо всё»: at the end of its part only, not «железа все равно».
                + "|\\b" + ore + "(?:\\s+руд\\p{L}*)?\\s+" + ALL + "(?=\\s*(?:$|,|(?:что|тут|здесь|рядом|поблизости)\\b))");
        return PARTS.splitAsStream(value).anyMatch(part -> MINING.matcher(part).matches()
                && (said.matcher(part).find() || EVERYTHING.matcher(part).find()));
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
