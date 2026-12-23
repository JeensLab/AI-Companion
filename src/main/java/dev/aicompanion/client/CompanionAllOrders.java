package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOre;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * «Выкопай всю руду», «добудь всё железо, что видишь», «набери всю воду» (ticket 52): the ore step takes no number and the water every
 * empty bucket (PlannedAction.ALL_CARRIED). Only «всю», «всё», «весь» said of the ore itself count: «сколько сможешь» and «много» stay
 * one order's worth, a number he put on the ore limits it, and «всё» of something else («переплавь всё железо», «ну всё») takes nothing.
 * An ore he said not to touch loses its step; a total over several ores and a remainder to be left are asked about.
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

    /*
     * The numbers in the player's words (PR #472 reviews). A limit is only what he plainly said as a limit of this thing: a number
     * that is a piece of the phrase by itself, or one with «хватит», «не больше», «штук» beside it. Any other is no reason to ask.
     */
    private static final String UNIT = "(?:штук\\p{L}*|шт|блок\\p{L}*|блочк\\p{L}*|кус\\p{L}*|слит\\p{L}*|руд)";
    private static final String BUCKETS = "(?:ведр\\p{L}*|ведер)";
    private static final Pattern SIGN = Pattern.compile("(?U)\\b(?:хватит|достаточно|не больше|не более|максимум|только|лимит|нужно|надо|остановись|когда будет|пока не будет|до \\d+)\\b");
    /** «Всего 5», «не больше 5 в сумме»: one number for all he named. */
    private static final String TOTAL = "(?:всего|в сумме|суммарно|итого|вместе|в общем|в целом|в общей сложности|на двоих|на обоих|на оба|на обе|(?:на|за) все(?=\\s*$))";
    private static final Pattern TOTAL_SAID = Pattern.compile("(?U)\\b" + TOTAL + "\\b");
    private static final Pattern EACH = Pattern.compile("(?U)\\bпо \\d");
    /** «Оставь хотя бы 5», «чтобы осталось не меньше 5»: what is to be left cannot be promised. */
    private static final Pattern REMAINDER = Pattern.compile("(?U)\\b(?:остав(?:ь|ьте|ить|ляй|ляйте|лять)|останется|останутся|остаться|оставалось|запас\\p{L}*"
            + "|чтоб\\p{L}*(?:\\s+\\p{L}+){0,3}\\s+остал\\p{L}*)\\b");
    /** What may follow an amount and leave it this thing's: «5 мне хватит», «2 кирки» is of the picks. */
    private static final String WITH_AMOUNT = "(?:хватит|достаточно|надо|нужно|мне|нам|максимум|не|будет|пока|вполне|уже|уж|точно|только|же|и|пожалуйста|" + TOTAL + ")\\b";
    /** «Больше 5 не бери»: with «не» it is a limit, and nothing is kept back by it. */
    private static final Pattern MORE_THAN = Pattern.compile("(?U)\\bбольше\\s+(?:чем\\s+)?$");
    private static final Pattern NOT = Pattern.compile("(?U)\\bне\\b");
    /** «Не уходи далеко, максимум 20 блоков»: the number goes on about the way. */
    private static final Pattern FAR = Pattern.compile("(?U)\\bдалеко\\b[^.,;!?]*,\\s*$");
    private static final Pattern LOWER_BOUND = Pattern.compile("(?U)\\b(?:минимум|хотя бы|не меньше|не менее)\\b");
    /** «Там 5 блоков», «у меня 5 железа»: told, not ordered. */
    private static final Pattern TOLD = Pattern.compile("(?U)\\b(?:там|у (?:меня|нас|тебя)|есть|лежит|лежат|осталось|остался|остались)\\b");
    /** Where one amount stops: a comma, «и», «а», «но». */
    private static final Pattern PIECES = Pattern.compile("(?U)[.!?;:,()—]|\\s-\\s|\\b(?:и|а|но|потом|затем)\\b");
    private static final Pattern DISTANCE_BEFORE = Pattern.compile("(?U)\\b(?:радиус\\p{L}*|дальше(?:\\s+чем)?|расстоян\\p{L}*|глубин\\p{L}*|высот\\p{L}*"
            + "|уровн\\p{L}*|сло[йея]\\p{L}*|y|выше|ниже|глубже|пределах|отход\\p{L}*|отойд\\p{L}*|отойти|уход\\p{L}*|уйд\\p{L}*|пройд\\p{L}*|пройти"
            + "|спуст\\p{L}*|спуска\\p{L}*|подним\\p{L}*)(?:\\s+\\p{L}+){0,3}\\s+-?$");
    /** «Копай до 20»: a height. «До 20 блоков» is an amount. */
    private static final Pattern DOWN_TO = Pattern.compile("(?U)\\bкопай(?:те)?\\s+до\\s+$");
    private static final Pattern DISTANCE_AFTER = Pattern.compile("(?U)^\\s*(?:(?:мин|сек|час|утра|вечера|ночи|дня|дней|метр|раз|этаж|сло[йея]|уровн|высот)\\p{L}*"
            + "|(?:(?:блок|блочк)\\p{L}*\\s+)?(?:вниз|вверх|вокруг|отсюда|от|выше|ниже|дальше|глубже)\\b"
            + "|(?:(?:блок|блочк)\\p{L}*\\s+)?не\\s+(?:отход|отойд|уход|уйд))");
    /** «В 20 блоках», «за 10 блоков». */
    private static final Pattern IN_BEFORE = Pattern.compile("(?U)\\b(?:в|за)\\s+$");
    private static final Pattern BLOCKS_AFTER = Pattern.compile("(?U)^\\s*блок\\p{L}*");
    private static final Pattern OTHER_BEFORE = Pattern.compile("(?U)\\b(?:" + OTHER_WORK
            + "|убей|убить|иди|идти|дойди|сходи|сломай|поставь|поставить|построй|найди)(?:(?!\\b" + MINE + ").)*$");
    /** «Кроме последних 5», «оставь мне 5», «5 не трогай»: a part is kept, how much to dig is not told. */
    private static final Pattern KEPT_BEFORE = Pattern.compile("(?U)\\b(?:кроме|без|минус|остав(?:ь|ьте|ить))(?:\\s+\\p{L}+){0,2}\\s+$");
    private static final Pattern KEPT_AFTER = Pattern.compile("(?U)^(?:\\s+" + UNIT + ")?\\s+(?:не (?:трога|бер|копа|добыва)\\p{L}*|остав(?:ь|ьте|ить))\\b");
    /** An amount: a number, two said side by side («пять шесть штук»), or a word that is one of no size. */
    private static final Pattern AMOUNT = Pattern.compile("(?U)\\d+(?:[ -]\\d+)*|\\b(?:несколько|немного|чуть[- ]чуть|горсть|малость|половин\\p{L}*"
            + "|треть|четверть|пол стак\\p{L}*|десятка|сотни|дюжины|сорока|пятидесяти|шестидесяти)\\b");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern WORD = Pattern.compile("(?U)\\d+|\\p{L}+");
    /* An ore he said not to touch: «не трогай уголь», «кроме угля», «без угля», «уголь не надо». */
    private static final String ANY_NAME = "(?:руд\\p{L}*\\s+)?(?:" + Arrays.stream(CompanionOre.Kind.values()).map(CompanionAllOrders::noun)
            .collect(Collectors.joining("|")) + ")\\b";
    /** «Уголь и медь», «угля, меди и золота». */
    private static final String LIST = ANY_NAME + "(?:(?:\\s+(?:и|или|ни)\\s+|\\s*,\\s*(?=" + ANY_NAME + "\\s+(?:и|или)\\s))" + ANY_NAME
            + "(?!\\s+(?:" + MINE + "|бери)))*";
    /** «Не надо плавить уголь» forbids no digging. */
    private static final String FORBID = "не\\s+(?:(?:трогай|трожь|бери|копай|добывай|выкапывай|собирай)(?:те)?"
            + "|(?:надо|нужно|нужен|нужны|нужна|стоит|трогать|брать|копать|добывать)(?:\\s+(?:копать|добывать|выкапывать|брать|трогать|собирать))?"
            + "(?!\\s+\\p{L}+(?:ть|ти|чь)\\b))";
    /** «Пока», «на потом»: said beside a ban, it changes nothing. */
    private static final String LATER = "(?:пока(?:\\s+что)?|сейчас|потом|на потом|на после|на (?:другой|следующий) раз|в (?:другой|следующий) раз)";
    private static final Pattern EXCLUDED = Pattern.compile("(?U)\\b(?:(?:кроме|без|за исключением|исключая|только не|а не|но не|(?:оставь|отложи)(?:те)?(?:\\s+" + LATER + ")?"
            + "|не трогай(?:те)? (?:весь|всю|все)|не(?=\\s+" + ANY_NAME + "\\s*,?\\s*а\\b)|" + FORBID + "(?:\\s+(?:только|этот|эту|тот|ту|тоже|пока|пожалуйста))*)\\s+(?<before>" + LIST + ")"
            // «Угля не надо много», «без угля не переплавить», «оставь уголь себе»: not an ore left alone.
            + "(?!\\s+(?:не|больше|много|столько|хотя|минимум|себе|мне|нам|\\d))(?:\\s+" + LATER + ")*"
            // «Уголь не надо», «а уголь оставь», «уголь на потом»: said after the ore only where the clause ends with it.
            + "|(?<after>" + LIST + ")(?:\\s*[—-])?(?:\\s+(?:тоже|вообще|мне|нам|пожалуйста|только|лучше|" + LATER + "))*?\\s+(?:" + FORBID + "|не в счет"
            + "|(?:оставь|отложи)(?:те)?|подождет|подождут|на потом|на после|на (?:другой|следующий) раз|в (?:другой|следующий) раз)(?:\\s+" + LATER + ")*"
            + "(?=\\s*(?:$|[,.!?;:)—-]|(?:пожалуйста|вообще|совсем|тоже|а|но|и)\\b)))");
    /** «Только железо», said to the end of its clause: every other ore is left alone. */
    private static final Pattern ONLY = Pattern.compile("(?U)(?<!\\bне )\\bтолько\\s+(?<only>" + LIST + ")(?=\\s*(?:$|[,.!?;:)]))");
    /** An ore put off in words {@link #EXCLUDED} does not know, or «уголь потом»: whether to dig it now is his to say. */
    private static final Pattern PUT_OFF = Pattern.compile("(?U)\\b(?:на потом|на после|позже|попозже|(?:на|в) (?:другой|следующий) раз|не сейчас|отлож\\p{L}*|подожд\\p{L}*"
            + "|не трога\\p{L}*|не трожь|(?<!\\bне )остав(?:ь|ьте|ить|им|ляй|ляем)(?!\\s+(?:себе|мне|нам))|потом(?=\\s*$))\\b");
    private static final Pattern MINE_BEFORE = Pattern.compile("(?U)\\b" + MINE + "(?:\\s+(?:мне|нам|все|всю|весь))?\\s+$");
    /** No limit on it, and a limit that cannot be told. */
    private static final int NONE = 0, UNCLEAR = -1;
    /** The answer it asks for is a whole order: a direct one, run without the model and without a second question. */
    static final String ASK = "Не понял, сколько брать, — пока ничего не трогаю. Повтори одной фразой: «добудь 5 железа» или «добудь всё железо».";

    private CompanionAllOrders() { }

    /**
     * The model's plan by the player's words ({@code text} in lower case, ё as е): its ore steps and its water made orders for all,
     * or held to the limit he put on them, whatever number the model gave. No actions and {@link #ASK} when the limit cannot be told.
     */
    static CompanionReply apply(String text, CompanionReply decoded) {
        Set<CompanionOre.Kind> excluded = new HashSet<>();
        text = leftAlone(text, excluded);
        if (putOff(text, decoded.actions(), excluded)) return new CompanionReply(ASK, List.of());
        String value = digits(text);
        boolean several = decoded.actions().stream().filter(step -> step.type().equals("mine_ore")
                && !excluded.contains(CompanionOre.Kind.of(step.item()))).map(PlannedAction::item).distinct().count() > 1;
        boolean water = PARTS.splitAsStream(text).anyMatch(part -> !NEGATED.matcher(part).matches() && WATER.matcher(part).matches());
        Set<String> taken = new HashSet<>();
        List<PlannedAction> result = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            var kind = step.type().equals("mine_ore") ? CompanionOre.Kind.of(step.item()) : null;
            if (excluded.contains(kind)) continue;
            boolean ore = kind != null && allOf(text, kind);
            if (!ore && !(water && step.type().equals("obtain_item") && step.item().equals("minecraft:water_bucket"))) {
                result.add(step);
                continue;
            }
            // The pieces of a long order of one thing are one order (the codec splits a long one).
            if (!taken.add(step.item())) continue;
            int limit = limit(value, kind, several && ore);
            if (limit == UNCLEAR) return new CompanionReply(ASK, List.of());
            if (limit == NONE) result.add(ore ? new PlannedAction(step.type(), step.seconds(), PlannedAction.ALL_CARRIED, step.item(), step.slot(), step.location())
                    : new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, step.item()));
            else {
                int chunk = ore ? dev.aicompanion.entity.CompanionWork.MAX_ORE : limit;
                for (int left = limit; left > 0; left -= chunk)
                    result.add(new PlannedAction(step.type(), step.seconds(), Math.min(chunk, left), step.item(), step.slot(), step.location()));
            }
        }
        if (result.isEmpty() && !decoded.actions().isEmpty() || result.size() > CompanionPlanCodec.MAX_STEPS) return new CompanionReply(ASK, List.of());
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    /** {@code text} without the words that leave an ore alone; those kinds go into {@code excluded}. */
    private static String leftAlone(String text, Set<CompanionOre.Kind> excluded) {
        var only = ONLY.matcher(text);
        if (only.find()) for (var kind : CompanionOre.Kind.values())
            if (!Pattern.compile("(?U)\\b" + noun(kind) + "\\b").matcher(only.group("only")).find()) excluded.add(kind);
        var found = EXCLUDED.matcher(text);
        StringBuilder rest = new StringBuilder();
        int copied = 0;
        while (found.find()) {
            String names = found.group("before");
            int from = found.start();
            if (names == null) {
                names = found.group("after");
                // «Добудь железо и уголь не трогай»: the first is the verb's, only the last is left.
                if (MINE_BEFORE.matcher(text.substring(0, from)).find()) {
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

    /** A clause that names an ore still to be dug and puts it off. */
    private static boolean putOff(String text, List<PlannedAction> plan, Set<CompanionOre.Kind> excluded) {
        var kinds = plan.stream().filter(step -> step.type().equals("mine_ore")).map(step -> CompanionOre.Kind.of(step.item()))
                .filter(kind -> !excluded.contains(kind)).distinct().toList();
        return Pattern.compile("[.!?;,]").splitAsStream(text).anyMatch(clause -> PUT_OFF.matcher(clause).find()
                && kinds.stream().anyMatch(kind -> Pattern.compile("(?U)\\b(?:" + noun(kind) + (kind == CompanionOre.Kind.COAL ? "|угл(?:ем|ю)" : "") + ")\\b")
                        .matcher(clause).find()));
    }

    /**
     * The limit on this ore ({@code kind} null: on the water) by the words with numbers as digits. With {@code several} ores in the plan
     * a number said as a total of them is unclear: how to share it is his to say.
     */
    private static int limit(String value, CompanionOre.Kind kind, boolean several) {
        String unit = kind == null ? BUCKETS : UNIT, own = kind == null ? "(?:вод[ыу]|" + BUCKETS + ")" : "(?:" + noun(kind) + "|руд\\p{L}*)";
        // The thing named right after the number is whose it is: «5 угля», «4 блока золотой руды».
        Pattern named = Pattern.compile("(?U)^\\s*(?:" + UNIT + "\\s+)?(?:" + names(kind) + ")\\b");
        Pattern any = Pattern.compile("(?U)\\b(?:" + names(kind) + ")\\b");
        Set<Integer> limits = new HashSet<>();
        int start = 0;
        var cut = PIECES.matcher(value);
        for (boolean more = true; more; ) {
            more = cut.find();
            String piece = value.substring(start, more ? cut.start() : value.length()), head = value.substring(0, start);
            start = more ? cut.end() : start;
            var amount = AMOUNT.matcher(piece);
            while (amount.find()) {
                String before = piece.substring(0, amount.start()), after = piece.substring(amount.end());
                // Else the one named before it, in this piece or an earlier one: «золота не больше 5», «железо, 5 штук».
                var next = named.matcher(after);
                if (!mineOf(next.find() ? next.group() : any.matcher(before).find() ? before : head, kind)) continue;
                if (DISTANCE_BEFORE.matcher(before).find() || DISTANCE_AFTER.matcher(after).find()
                        || IN_BEFORE.matcher(before).find() && BLOCKS_AFTER.matcher(after).find()
                        || DOWN_TO.matcher(before).find() && !BLOCKS_AFTER.matcher(after).find()
                        || OTHER_BEFORE.matcher(before).find()) continue;
                // A remainder is looked for before a lower bound is dropped: «оставь, пожалуйста, хотя бы 5».
                boolean lower = LOWER_BOUND.matcher(piece).find();
                String sentence = head.substring(Math.max(head.lastIndexOf('.'), Math.max(head.lastIndexOf('!'), head.lastIndexOf(';'))) + 1);
                if (REMAINDER.matcher(piece).find() || lower && REMAINDER.matcher(sentence).find()) return UNCLEAR;
                boolean most = MORE_THAN.matcher(before).find() && NOT.matcher(piece).find();
                if (KEPT_BEFORE.matcher(before).find() || !most && KEPT_AFTER.matcher(after).find()) return UNCLEAR;
                if (lower) continue;
                boolean owned = after.matches("(?U)(?:\\s+" + unit + ")?\\s+" + own + "\\b.*");
                // A word of something else after the number: it is not this thing's («на 2 кирки», «2 факела»).
                if (!owned && !after.matches("(?U)(?:\\s+" + unit + "(?:\\s+(?:на|для)\\b.*)?)?(?:\\s*|\\s+" + WITH_AMOUNT + ".*)")) continue;
                if (!named.matcher(after).find() && FAR.matcher(head).find()) continue;
                boolean alone = before.matches("(?U)\\s*(?:(?:" + MINE + "|мне|нам|где-то|примерно|приблизительно|около|ну|" + TOTAL + "|" + own + ")\\s+)*")
                        && after.matches("(?U)(?:\\s+" + TOTAL + ")?(?:\\s+" + unit + ")?(?:\\s+" + own + ")?(?:\\s+" + TOTAL + ")?\\s*");
                boolean sign = most || SIGN.matcher(piece).find() || before.matches("(?sU).*\\b(?:штук|шт|блоков)\\s+");
                if (!alone && !sign && (TOLD.matcher(piece).find() || !owned && !after.matches("(?U)\\s*" + unit + "\\b.*"))) continue;
                if (!NUMBER.matcher(amount.group()).matches()) return UNCLEAR;
                // «Всего 5 железа» is the iron's own; «всего 5» after two ores is not anyone's.
                if (several && TOTAL_SAID.matcher(value).find() && !EACH.matcher(value).find()
                        && !after.matches("(?U)(?:\\s+" + UNIT + ")?\\s+" + noun(kind) + "\\b.*")) return UNCLEAR;
                long count = Long.parseLong(amount.group().length() > 6 ? "999999" : amount.group());
                // «Стак»: no more than the model may give for ore.
                if (count > 0) limits.add((int) Math.min(count, 3 * dev.aicompanion.entity.CompanionWork.MAX_ORE));
            }
        }
        return limits.isEmpty() ? NONE : limits.size() > 1 ? UNCLEAR : limits.iterator().next();
    }

    /** The names of every ore, and of the water when it is the thing asked about. */
    private static String names(CompanionOre.Kind kind) {
        return Arrays.stream(CompanionOre.Kind.values()).map(CompanionAllOrders::noun).collect(Collectors.joining("|"))
                + "|руд\\p{L}*|вод[ыу]|" + BUCKETS;
    }

    /** Whether the last part of {@code words} that names any ore (or water) names this one; true when none does. */
    private static boolean mineOf(String words, CompanionOre.Kind kind) {
        String[] parts = PARTS.split(words);
        Pattern own = Pattern.compile("(?U)\\b(?:" + (kind == null ? "вод[ыу]|" + BUCKETS : noun(kind) + "|" + GENERIC) + ")\\b");
        Pattern any = Pattern.compile("(?U)\\b(?:" + names(kind) + ")\\b");
        for (int at = parts.length - 1; at >= 0; at--) {
            if (own.matcher(parts[at]).find()) return true;
            if (any.matcher(parts[at]).find()) return false;
        }
        return true;
    }

    /** The amounts said in words written as digits, also in the genitive: «двадцати пяти» is 25, «два стака» 128. */
    private static String digits(String text) {
        // «Ни одного не оставляй» counts nothing, and coordinates are no amount.
        String words = text.replaceAll("(?U)\\bни одн\\p{L}+", "ни").replaceAll("-?\\d+\\s*,\\s*-?\\d+\\s*,\\s*-?\\d+", "")
                .replaceAll("(?U),\\s*чем\\b", " чем").replaceAll("(?U)\\bпары\\b", "2").replaceAll("(?U)\\bвосьми\\b", "восемь").replaceAll("(?U)(надцат|дцат|шест|сем|девят|десят)и\\b", "$1ь");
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
        return !NUMBER.matcher(digits(text)).find() && allOf(text, kind);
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
