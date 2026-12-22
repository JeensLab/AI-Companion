package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
    private static final String CLAUSE = "(?U)[,.;:!?]|\\s+(?:и|а|потом|затем)\\s+"
            // «Под все вещи», «чтобы все убрать»: what the «всё» there is of is the purpose, not the order.
            + "|\\s+(?=(?:чтобы?|для|под|на|в)\\s+(?:все|всю|весь)\\b)";
    private static final String CRAFT_WORDS = "\\p{L}*дела\\p{L}*|\\p{L}*крафт\\p{L}*|созда\\p{L}*|перераб\\p{L}*|распил\\p{L}*|смастер\\p{L}*"
            + "|изготов\\p{L}*|преврати\\p{L}*|пусти\\p{L}*";
    private static final Pattern CRAFT = verbs(CRAFT_WORDS);
    private static final Pattern GIVE = verbs("отда\\p{L}*|дай\\p{L}*|давай|передай\\p{L}*|выдай|подай|скин\\p{L}*|кинь|принес\\p{L}*|гони|верни");
    private static final Pattern TAKE = verbs("забер\\p{L}*|забирай|возьми\\p{L}*|взять|достань|достать|достава\\p{L}*|вытащ\\p{L}*|выгреб\\p{L}*|бери|захват\\p{L}*");
    /** A craft eats materials, so its «всё» is «из всех …» or stands right after the verb: not «сделай кирку добыть всё железо». */
    private static final Pattern FROM_ALL = Pattern.compile("(?U)\\bиз (?:всех|всего|всей)\\b|\\b(?:" + CRAFT_WORDS + ")"
            + "(?:\\s+(?:мне|нам|себе|тогда|пожалуйста|быстро|сразу))*\\s+(?:все|всю|весь)\\b");
    /** An infinitive, but not the nouns and numbers that end like one. */
    private static final Pattern INFINITIVE = Pattern.compile("(?U)\\b(?!(?:шерсть|шерсти|кость|кости|горсть|горсти|часть|части|нить|сеть|кисть|медь|путь|пути"
            + "|печь|ночь|дочь|мелочь|почти|опять|есть|пять|шесть|девять|десять|двадцать|тридцать|одиннадцать|двенадцать|тринадцать"
            + "|четырнадцать|пятнадцать|шестнадцать|семнадцать|восемнадцать|девятнадцать)\\b)\\p{L}+(?:ть|ти|чь)\\b");
    /** A part of it was said: the model's number stands. */
    private static final Pattern PARTIAL = Pattern.compile("(?U)\\b(?:стак\\p{L}*|стопк\\p{L}*|кроме|остав\\p{L}*|почти)\\b");
    private static final Pattern EVERY_WORD = Pattern.compile("(?U)\\b(?:все|всю|весь)\\b");
    private static final Pattern NOT = Pattern.compile("(?U)\\bне\\b");

    private static final String AMOUNT = "(?:\\d+|половин\\p{L}*|немного|чуть\\p{L}*|несколько|часть)";
    private static final String KEEPS = "(?:(?:остав(?!а|ш)|придерж|сохран)\\p{L}*|не (?:отда|трога|бер|забир|трат|расход)\\p{L}*)";
    /** He clearly keeps a part: how much is left for the step, no rule here can tell. Read after {@link #digits}. */
    private static final Pattern KEPT = Pattern.compile("(?U)\\b(?:кроме|половин\\p{L}*|часть|почти (?:все|всю|весь)|не (?:все|всю|весь)|без \\d+|за исключением|за вычетом|минус)\\b"
            + "|\\bсебе (?:остальн\\p{L}*|" + AMOUNT + ")\\b|\\b(?:остальное|" + AMOUNT + ") себе\\b"
            // «Стак оставь», «оставь себе пару»: not «оставайся», «оставшееся», «что я оставил».
            + "|\\b(?<!\\bя )" + KEEPS + "(?:\\s+\\p{L}+){0,2}\\s+" + AMOUNT + "\\b|\\b" + AMOUNT + "(?:\\s+\\p{L}+){0,2}\\s+(?:" + KEEPS + "|пусть)\\b"
            + "|\\b(?:чтоб\\p{L}*|пусть)\\b[^,]*(?:\\b" + AMOUNT + "\\b[^,]*\\bоста[лн]|\\bоста[лн]\\p{L}*[^,]*\\b" + AMOUNT + "\\b)");
    /** «А себе возьми немного»: said as an order of its own, still a limit on what he hands over. */
    private static final Pattern FOR_HIMSELF = Pattern.compile("(?U)\\b(?:себе (?:возьми|бери|забери)|(?:возьми|бери|забери) себе) " + AMOUNT + "\\b");
    /** A number bound to the order; a craft's also stands between its verb and «из всех». */
    private static final Pattern BOUND = Pattern.compile("(?U)\\b(?<!до )(\\d+)\\s*(?:штук[уи]?|шт|куск\\p{L}*|(?:(?:нам|мне) )?хватит|максимум)\\b"
            + "|\\b(?:штук|не больше|не более|максимум|только|хватит|достаточно|все|всю|весь) (?:чем )?(\\d+)\\b|(?:^|,)\\s*(?:(?:мне )?(?:нужно|надо) )?(\\d+)\\s*(?:достаточно\\s*)?(?=,|$)");
    private static final Pattern BETWEEN = Pattern.compile("(?U)\\b(?:" + CRAFT_WORDS + ")\\b[^,]*?\\b(\\d+)\\b[^,]*?\\bиз (?:всех|всего|всей)\\b"
            + "|\\bиз (?:всех|всего|всей) \\p{L}+ (?:(?:" + CRAFT_WORDS + ") )?(\\d+)\\b");
    /** A limit with no number {@link CompanionNumbers} reads. */
    private static final Pattern VAGUE = Pattern.compile("(?U)\\b(?:несколько|немного|чуть\\p{L}*|горсть|малость|треть|четверть|кус(?:ок|ка|очек)|штук\\p{L}*"
            + "|шести|семи|восьми|девяти|десяти|двадцати|тридцати|сорока|пятидесяти|двумя|тремя"
            + "|семьдесят|восемьдесят|девяносто|двести|триста|тысяч\\p{L}*)\\b");
    private static final Pattern BOUND_VAGUE = Pattern.compile("(?U)\\b(?:не больше|не более|максимум|только|хватит) (?:чем )?" + VAGUE.pattern().substring(4));
    /** A zero, a fraction or a share: never the whole stock without «всё». Coordinates hold a zero among numbers. */
    private static final Pattern NOT_A_COUNT = Pattern.compile("(?U)(?<![\\d.,])(?<!\\d )0(?!\\d|[.,]\\d| \\d)|\\b(?:ноль|нуль)\\b|\\d[.,]\\d|\\d\\s*%");
    /** «Из 2 сундуков» counts the chests, not the thing. */
    private static final Pattern CONTAINERS = Pattern.compile("(?U)\\b(?:\\d+|обоих)\\s+(?:\\p{L}+\\s+)?(?:сундук|печ|бочк)\\p{L}*");
    private static final Pattern WORD = Pattern.compile("(?U)\\d+|\\p{L}+");
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    /** Where one order of a compound request may end and another begin. */
    private static final Pattern SEPARATOR = Pattern.compile("(?U)[.!?;,]|\\b(?:потом|затем|и|а)\\b");
    private static final Pattern ANY_ORDER = verbs(CRAFT_WORDS + "|" + GIVE.pattern().substring(4) + "|" + TAKE.pattern().substring(4)
            + "|(?:до|да)буд\\p{L}*|накопай\\p{L}*|выкопай\\p{L}*|копай\\p{L}*|сруби\\p{L}*|наруби\\p{L}*|переплав\\p{L}*|пожарь|сложи\\p{L}*|убери|положи|собери|набери");
    /** «И отдай мне»: a verb with no thing of its own goes with the order before it. */
    private static final Pattern BARE = Pattern.compile("(?U)(?:\\s+(?:мне|нам|их|его|ее|это|тогда|пожалуйста))*\\s*$");
    static final String ASK = "Сколько именно? Скажи числом, сколько сделать, отдать или забрать, — пока ничего не трогаю.";

    /**
     * The words that name a thing, by the end of its id: enough to tell whose a number is, not a dictionary. A tool is read before
     * its material («железную кирку» is no iron).
     */
    private static final String[][] NAMES = {
            {"_pickaxe", "кирк[ауи]|кирок"}, {"_axe", "топор(?:а|ы|ов)?"}, {"_sword", "меч(?:а|и|ей)?"}, {"_shovel", "лопат[ауы]?"},
            {"_planks", "доск[ауи]|досок"}, {"_log", "бревн[оа]|бревен"}, {":stick", "палк[ауи]|палок|палоч\\p{L}+"}, {":torch", "факел\\p{L}*"},
            {":(?:iron_ingot|raw_iron|iron_ore)", "желез(?:о|а|у|ом)"}, {":(?:gold_ingot|raw_gold|gold_ore)", "золот(?:о|а|у|ом)"},
            {":(?:copper_ingot|raw_copper|copper_ore)", "мед(?:ь|и|ью)"}, {"coal", "уг(?:оль|ля|лей|лю)"},
            {":diamond", "алмаз(?:а|ы|ов)?"}, {":emerald", "изумруд(?:а|ы|ов)?"}, {":lapis_lazuli", "лазурит(?:а|ы|ов)?"},
            {":redstone", "редстоун(?:а|у)?"}, {":quartz", "кварц(?:а|у)?"}, {":cobblestone", "булыжник(?:а|ов)?"}, {":bread", "хлеб(?:а|ов)?"},
            {"food", "ед[ауы]"}};
    private static final String UNITS = "(?:штук[уи]?|шт|куск\\p{L}*|слит(?:ок|ка|ков|ки)|блок(?:а|ов)?)";
    private static final String LIMITS = "(?:только|не больше|не более|максимум|до)";
    private static final String ADJECTIVE = "\\p{L}+(?:ых|их|ые|ие|ую|юю|ый|ий|ое|ее|ого|его|ой|ей)";
    /** A piece that is nothing but a limit, of the thing named before it: «…, 5 штук», «…, но не больше 5». */
    private static final Pattern ONLY_LIMIT = Pattern.compile("(?U)\\s*(?:(?:но|мне|нужно|надо|" + LIMITS + ")\\s+)*(\\d+)(?:\\s+" + UNITS
            + ")?(?:\\s+(?:хватит|достаточно))?\\s*");
    /** What the words say of one thing when it is not a number. */
    private static final int ALL_OF_IT = 0, NOT_SAID = -1;

    private CompanionWholeStockOrder() { }

    private static String nameOf(String item) {
        for (String[] name : NAMES) if (Pattern.compile(name[0] + "$").matcher(item).find()) return name[1];
        return null;
    }

    /**
     * The amount said at this very thing (PR #471 review): a number bound to its name or {@link #ALL_OF_IT}; {@link #NOT_SAID} when
     * the words do not name it, say no amount or say two. Only this speaks against the model: an amount said elsewhere is not its.
     */
    private static int said(String words, String item) {
        String name = nameOf(item);
        if (name == null) return NOT_SAID;
        Pattern own = Pattern.compile("(?U)\\b(?:" + name + ")\\b");
        Pattern bound = Pattern.compile("(?U)(?<!\\bиз )\\b(\\d+)\\s+(?:" + UNITS + "\\s+)?(?:" + ADJECTIVE + "\\s+)?(?:" + name + ")\\b"
                + "|\\b(?:" + name + ")\\s+(?:" + LIMITS + "\\s+)*(\\d+)(?=\\s*(?:$|" + UNITS + "\\b|хватит|достаточно))");
        Pattern whole = Pattern.compile("(?U)\\b(?:все|всю|весь)\\s+(?:" + UNITS + "\\s+)?(?:" + ADJECTIVE + "\\s+)?(?:" + name + ")\\b"
                + "|\\b(?:" + name + ")\\s+(?:все|всю|весь)\\b");
        Set<Long> numbers = new HashSet<>();
        boolean mine = false, all = false, others = false;
        for (String piece : SEPARATOR.split(words)) {
            if (own.matcher(piece).find()) {
                mine = true;
                all |= whole.matcher(piece).find();
                bound.matcher(piece).results().forEach(match -> numbers.add(Long.parseLong(match.group(1) != null ? match.group(1) : match.group(2))));
            } else if (Arrays.stream(NAMES).anyMatch(other -> Pattern.compile("(?U)\\b(?:" + other[1] + ")\\b").matcher(piece).find())) {
                others = true;
                mine = false;
            } else {
                var limit = ONLY_LIMIT.matcher(piece);
                if (mine && !others && limit.matches()) numbers.add(Long.parseLong(limit.group(1)));
            }
        }
        if (numbers.size() == 1) return (int) Math.min(numbers.iterator().next(), CompanionPlanCodec.MAX_CRAFT);
        return numbers.isEmpty() && all ? ALL_OF_IT : NOT_SAID;
    }

    /** The request's words with the amounts as digits and the chests not counted. «Все стаки» is all of them, not «все 64». */
    private static String amounts(String words) {
        return CONTAINERS.matcher(digits(words.replaceAll("(?U)\\b(все|всю) (?:стаки|стопки)\\b", "$1").replaceAll("(?U)\\bшт\\.", "шт"))).replaceAll(" ");
    }

    /** The request cut into orders; words with no order of their own stay with their neighbour. */
    private static List<String> orders(String text) {
        List<String> orders = new ArrayList<>();
        String lead = "";
        for (String piece : SEPARATOR.split(text)) {
            var verb = ANY_ORDER.matcher(piece);
            if (verb.find() && !BARE.matcher(piece.substring(verb.end())).matches()) {
                orders.add(lead + piece);
                lead = "";
            } else if (orders.isEmpty()) lead += piece + ", ";
            else orders.set(orders.size() - 1, orders.getLast() + ", " + piece);
        }
        if (orders.isEmpty()) orders.add(lead);
        return orders;
    }

    /** The amounts said in words written as digits: «двадцать пять» is 25, «два стака» 128, «пять шесть» stays two numbers. */
    private static String digits(String words) {
        var found = WORD.matcher(words).results().filter(word -> word.group().startsWith("пол") && word.group().endsWith("тора")
                || CompanionNumbers.parse(word.group()).count() > 0).toList();
        StringBuilder result = new StringBuilder();
        int copied = 0;
        for (int first = 0, next = 1; first < found.size(); first = next++) {
            while (next < found.size() && found.get(next).start() == found.get(next - 1).end() + 1) next++;
            int start = found.get(first).start(), end = found.get(next - 1).end();
            int count = CompanionNumbers.parse(words.substring(start, end)).count();
            result.append(words, copied, start).append(count > 0 ? String.valueOf(count) : found.subList(first, next).stream()
                    .map(word -> String.valueOf(CompanionNumbers.parse(word.group()).count())).collect(Collectors.joining(" ")));
            copied = end;
        }
        return result.append(words.substring(copied)).toString();
    }

    /**
     * The limit the player put on a step the model gave a zero: the number bound to the order, {@link CompanionNumbers#UNCLEAR} when
     * it is not clear how much, 0 when there is no limit. {@code claimed}: the numbers of the plan's
     * other steps with the same {@code verb}.
     */
    private static int limit(String words, List<Integer> claimed, Pattern verb, boolean several) {
        String value = amounts(words);
        boolean every = EVERY.matcher(value).find();
        for (int count : claimed) {
            // One is also what the model gives a thing with no number: «дай кирку и одно железо» does not say whose the one is.
            if (count == 1 && !every && DIGITS.matcher(value).results().filter(match -> match.group().equals("1")).count() == 1) return CompanionNumbers.UNCLEAR;
            value = value.replaceFirst("(?U)\\b" + count + "\\b", " ");
        }
        if (KEPT.matcher(value).find() || BOUND_VAGUE.matcher(value).find() || NOT_A_COUNT.matcher(EVERY.split(value, 2)[0]).find()) return CompanionNumbers.UNCLEAR;
        List<String> bound = new ArrayList<>(BOUND.matcher(value).results()
                .map(match -> match.group(1) != null ? match.group(1) : match.group(2) != null ? match.group(2) : match.group(3)).toList());
        // «Забери всё железо, 5 дай мне»: the number is of the verb beside it.
        Arrays.stream(value.split(",")).map(part -> verb.matcher(part.strip())).filter(Matcher::find)
                .map(found -> found.replaceFirst("").strip().split("\\s+(?=(?:мне|нам)$)")[0]).filter(rest -> rest.matches("\\d+")).forEach(bound::add);
        // The hand-over of what is crafted has the number of its craft, unless one of its own was said.
        if (verb == CRAFT || bound.isEmpty()) BETWEEN.matcher(value).results().forEach(match -> bound.add(match.group(1) != null ? match.group(1) : match.group(2)));
        // Several zeros: whose a number is cannot be told, unless it stands in a part with its own «всё».
        if (several) return !bound.isEmpty() || Arrays.stream(value.split(",")).anyMatch(part -> !EVERY.matcher(part).find()
                && (DIGITS.matcher(part).find() || VAGUE.matcher(part).find())) ? CompanionNumbers.UNCLEAR : 0;
        // Beside «всё» any other number is of something else: distances, minutes, chests, a name.
        List<String> said = !bound.isEmpty() || every ? bound : DIGITS.matcher(value).results().map(MatchResult::group).toList();
        if (said.isEmpty()) return !every && VAGUE.matcher(value).find() ? CompanionNumbers.UNCLEAR : 0;
        String number = said.getFirst();
        String head = withoutPurpose(value.split("(?U)\\b(?:на|для|под|чтобы?)\\b", 2)[0]);
        // Two numbers, the number of the ingredient, or one said of what the thing is for.
        if (said.stream().distinct().count() > 1 || value.matches("(?sU).*\\bиз (?:всех )?" + number + "\\b.*")
                || bound.isEmpty() && !head.matches("(?sU).*\\b" + number + "\\b.*")) return CompanionNumbers.UNCLEAR;
        return (int) Math.min(Long.parseLong(number), CompanionPlanCodec.MAX_CRAFT);
    }

    private static Pattern verbs(String words) { return Pattern.compile("(?U)\\b(?:" + words + ")\\b"); }

    static boolean takes(String type) { return "craft_item".equals(type) || "give_items".equals(type) || "take_items".equals(type); }

    private static boolean named(PlannedAction step) { return takes(step.type()) && !step.item().isEmpty() && !"all".equals(step.item()); }

    private static boolean order(String word) { return CRAFT.matcher(word).matches() || GIVE.matcher(word).matches() || TAKE.matcher(word).matches(); }

    /** «Дай кирку выкопать весь камень»: what follows an infinitive after the order's verb is what the thing is for. */
    private static String withoutPurpose(String clause) {
        int verb = Integer.MAX_VALUE;
        for (Pattern pattern : List.of(CRAFT, GIVE, TAKE)) {
            var found = pattern.matcher(clause);
            if (found.find()) verb = Math.min(verb, found.end());
        }
        if (verb == Integer.MAX_VALUE) return clause;
        var infinitive = INFINITIVE.matcher(clause);
        for (int from = verb; infinitive.find(from); from = infinitive.end())
            if (!order(infinitive.group())) return clause.substring(0, infinitive.start());
        return clause;
    }

    /** {@code text}: the request in lower case with «ё» as «е». */
    static CompanionReply apply(String text, CompanionReply decoded) {
        // «Сделай доски и отдай»: the hand-over of what is crafted is one thing with its craft.
        Set<String> made = decoded.actions().stream().filter(step -> "craft_item".equals(step.type())).map(PlannedAction::item).collect(Collectors.toSet());
        Predicate<PlannedAction> ofCraft = step -> "give_items".equals(step.type()) && made.contains(step.item());
        long asked = decoded.actions().stream().filter(step -> named(step) && !ofCraft.test(step)).count();
        if (asked == 0) return decoded;
        String said = WHAT_THERE_IS.matcher(LEAD.matcher(text).replaceFirst("")).replaceAll(" все что $1");
        String plain = IDIOM.matcher(said).replaceAll(" ");
        List<String> orders = orders(plain);
        List<String> every = Arrays.stream(plain.split(CLAUSE)).map(CompanionWholeStockOrder::withoutPurpose)
                .filter(clause -> EVERY.matcher(clause).find()).toList();
        boolean exact = text.matches(CompanionPlanRequirements.NUMBER) || PARTIAL.matcher(text).find();
        for (String type : List.of("craft_item", "give_items", "take_items")) {
            if (reordered(plain, decoded, decoded.actions().stream().filter(step -> named(step) && !ofCraft.test(step) && step.type().equals(type)).toList()))
                return new CompanionReply(ASK, List.of());
        }
        // «Сколько сможешь», «максимум»: the model's zero is right without «всё».
        boolean asMany = CompanionNumbers.parse(EVERY_WORD.matcher(text).replaceAll(" ")).count() == CompanionNumbers.AS_MANY;
        Set<String> all = new HashSet<>();
        List<PlannedAction> result = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            if (!named(step)) { result.add(step); continue; }
            boolean craft = "craft_item".equals(step.type());
            Pattern verb = craft ? CRAFT : "give_items".equals(step.type()) ? GIVE : TAKE;
            boolean negated = every.stream().anyMatch(clause -> verb.matcher(clause).find() && NOT.matcher(clause).find());
            boolean meant = every.stream().anyMatch(clause -> verb.matcher(clause).find() && !NOT.matcher(clause).find()
                    && (!craft || FROM_ALL.matcher(clause).find()));
            // The craft's «всё» is its hand-over's too, unless a number or a part was said.
            boolean follows = ofCraft.test(step) && all.contains(step.item()) && !exact && !negated;
            PlannedAction changed = step;
            if (step.count() == PlannedAction.ALL_CARRIED) {
                // The model's zero stands where nothing speaks against it; a craft and food need the words.
                boolean food = !craft && "food".equals(step.item());
                // Of several steps which one «всё» is of is left to the model.
                boolean keep = follows || (craft ? meant || asMany || asked > 1 && !every.isEmpty()
                        : !negated && (!food || asMany || meant));
                if (!keep) changed = withCount(step, food ? 64 : 1);
                // The zero never outweighs the player's own limit (PR #471 review).
                if (!negated && !follows) {
                    var mine = orders.stream().filter(order -> verb.matcher(order).find()).toList();
                    String words = String.join(", ", mine.isEmpty() ? orders : mine);
                    var claimed = decoded.actions().stream().filter(other -> named(other) && other.type().equals(step.type())
                                    && other.count() > 0 && !other.item().equals(step.item()))
                            .map(PlannedAction::count).toList();
                    boolean several = decoded.actions().stream().filter(other -> named(other) && other.type().equals(step.type())
                            && other.count() == PlannedAction.ALL_CARRIED).count() > 1;
                    int limit = limit(words, claimed, verb, several);
                    // A number or «всё» said of this very thing is not left to the numbers of the plan's other steps.
                    int own = sharedName(decoded, step) ? NOT_SAID : said(amounts(words), step.item());
                    if (limit != CompanionNumbers.UNCLEAR && own > 0) limit = own;
                    if (limit == CompanionNumbers.UNCLEAR || "give_items".equals(step.type()) && FOR_HIMSELF.matcher(digits(plain)).find())
                        return new CompanionReply(ASK, List.of());
                    if (limit > 0) changed = withCount(step, limit);
                }
            } else if (!follows && twoThings(decoded, step.type()) && swapped(plain, decoded, step)) {
                return new CompanionReply(ASK, List.of());
            } else if (follows || !exact && asked == 1 && meant) {
                // The model's number for a «всё»: only when there is one step it can be about, and its own verb is in that clause.
                changed = withCount(step, PlannedAction.ALL_CARRIED);
            }
            if (craft && changed.count() == PlannedAction.ALL_CARRIED) all.add(step.item());
            // A hand-over goes in one order; a craft and a take in a stack each, as the codec splits the model's own number.
            if ("give_items".equals(changed.type())) result.add(changed);
            else CompanionPlanCodec.addStacks(result, changed);
        }
        if (result.size() > CompanionPlanCodec.MAX_STEPS) return new CompanionReply(ASK, List.of());
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    private static boolean twoThings(CompanionReply decoded, String type) {
        return decoded.actions().stream().filter(step -> named(step) && step.type().equals(type)).map(PlannedAction::item).distinct().count() > 1;
    }

    /** Two things of one noun («берёзовые доски», «дубовые»): the noun does not say whose an amount is. */
    private static boolean sharedName(CompanionReply decoded, PlannedAction step) {
        String name = nameOf(step.item());
        return name != null && decoded.actions().stream().anyMatch(other -> named(other) && other.type().equals(step.type())
                && !other.item().equals(step.item()) && name.equals(nameOf(other.item())));
    }

    /** The words of the orders with this verb, amounts as digits. */
    private static String wordsOf(String plain, String type) {
        Pattern verb = "craft_item".equals(type) ? CRAFT : "give_items".equals(type) ? GIVE : TAKE;
        List<String> orders = orders(plain);
        var mine = orders.stream().filter(order -> verb.matcher(order).find()).toList();
        return amounts(String.join(", ", mine.isEmpty() ? orders : mine));
    }

    /** The model's number on a thing that has another amount at its very name: beside «всё» it was taken from the neighbour. */
    private static boolean swapped(String plain, CompanionReply decoded, PlannedAction step) {
        String words = wordsOf(plain, step.type());
        if (sharedName(decoded, step) || !EVERY.matcher(words).find() || !DIGITS.matcher(words).find()) return false;
        int own = said(words, step.item());
        // The codec splits a long number into stacks: the steps of one thing count together.
        int count = decoded.actions().stream().filter(other -> other.type().equals(step.type()) && other.item().equals(step.item()))
                .mapToInt(PlannedAction::count).sum();
        return own == ALL_OF_IT || own > 0 && own != count;
    }

    /**
     * Things the words cannot be matched to (no name here, or another form of it) are held by their order alone: the same «всё» and
     * numbers as the plan's counts, but said in another order («5 стрел и весь порох» answered with 0 and 5).
     */
    private static boolean reordered(String plain, CompanionReply decoded, List<PlannedAction> steps) {
        if (steps.size() < 2) return false;
        String words = wordsOf(plain, steps.getFirst().type());
        if (!EVERY.matcher(words).find() || steps.stream().allMatch(step -> nameOf(step.item()) != null && !sharedName(decoded, step)
                && Pattern.compile("(?U)\\b(?:" + nameOf(step.item()) + ")\\b").matcher(words).find())) return false;
        var said = Pattern.compile("(?U)\\b(?:\\d+|все|всю|весь)\\b").matcher(words).results()
                .map(match -> match.group().startsWith("в") ? ALL_OF_IT : Integer.parseInt(match.group())).toList();
        var counts = steps.stream().map(PlannedAction::count).toList();
        return !said.equals(counts) && said.stream().sorted().toList().equals(counts.stream().sorted().toList());
    }

    /**
     * The report's lines of crafts of «всё» as one phrase with every number; empty without them. How an earlier step ran out
     * is overtaken by the next one (the logs it left may be planks by then); another reason it stopped is kept.
     */
    static String told(String report) {
        var lines = report.lines().filter(line -> line.startsWith("Скрафтил всего ")).toList();
        var told = new StringBuilder();
        boolean listing = false;
        for (int i = 0; i < lines.size(); i++) {
            // Each line has its own bag list, and everything after the first one is not spoken.
            String line = lines.get(i).split(" В сумке:", 2)[0];
            if (listing) line = ", " + line.substring("Скрафтил всего ".length());
            else if (i > 0) line = " " + line;
            int ranOut = line.indexOf("» — ");
            listing = i < lines.size() - 1 && ranOut >= 0;
            told.append(listing ? line.substring(0, ranOut + 1) : line);
        }
        return told.toString();
    }

    private static PlannedAction withCount(PlannedAction step, int count) {
        return new PlannedAction(step.type(), step.seconds(), count, step.item(), step.slot(), step.location());
    }
}
