package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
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

    /** Something stays with him or is left out: how much, no rule here can tell. */
    private static final Pattern REMAINDER = Pattern.compile("(?U)\\b(?:кроме|остав(?!а)\\p{L}*|почти|половин\\p{L}*|часть|не (?:все|всю|весь))\\b"
            + "|\\bчтоб\\p{L}*\\b.*\\bостал\\p{L}*|\\bпусть\\b.*\\bостан\\p{L}*");
    /** «А себе возьми немного»: said as an order of its own, still a limit on what he hands over. */
    private static final Pattern FOR_HIMSELF = Pattern.compile("(?U)\\bсебе\\s+(?:возьми|бери|забери)\\b|\\b(?:возьми|бери|забери)\\s+себе\\b");
    /** A limit with no number {@link CompanionNumbers} reads. */
    private static final Pattern VAGUE = Pattern.compile("(?U)\\b(?:стак|стака|стаку|стаком|стопку|стопка|стопкой|несколько|немного|чуть\\p{L}*|кус(?:ок|ка|очек)|штук\\p{L}*"
            + "|шести|семи|восьми|девяти|десяти|двадцати|тридцати|сорока|пятидесяти|двумя|тремя"
            + "|семьдесят|восемьдесят|девяносто|двести|триста|тысяч\\p{L}*)\\b");
    /** «Из 2 сундуков» counts the chests, not the thing. */
    private static final Pattern CONTAINERS = Pattern.compile("(?U)\\b(?:\\d+|двух|трех|обоих)\\s+(?:сундук|печ|бочк)\\p{L}*");
    private static final Pattern FROM = Pattern.compile("(?U)\\bиз\\s+(?:всех\\s+)?(\\d+|\\p{L}+)");
    private static final Pattern EVERY_BEFORE = Pattern.compile("(?U)\\b(?:все|всю|весь)\\s+(?=(\\d+|\\p{L}+))");
    /** Where one order of a compound request may end and another begin. */
    private static final Pattern SEPARATOR = Pattern.compile("(?U)[.!?;,]|\\b(?:потом|затем|и|а)\\b");
    private static final Pattern ANY_ORDER = verbs(CRAFT_WORDS + "|" + GIVE.pattern().substring(4) + "|" + TAKE.pattern().substring(4)
            + "|(?:до|да)буд\\p{L}*|накопай\\p{L}*|выкопай\\p{L}*|копай\\p{L}*|сруби\\p{L}*|наруби\\p{L}*|переплав\\p{L}*|пожарь|сложи\\p{L}*|убери|положи|собери|набери");
    /** «И отдай мне»: a verb with no thing of its own goes with the order before it. */
    private static final Pattern BARE = Pattern.compile("(?U)(?:\\s+(?:мне|нам|их|его|ее|это|тогда|пожалуйста))*\\s*$");
    private static final String ASK = "Сколько именно? Скажи числом, сколько сделать, отдать или забрать, — пока ничего не трогаю.";

    private CompanionWholeStockOrder() { }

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

    /**
     * The limit the player put on a step the model gave a zero: the number he said, {@link CompanionNumbers#UNCLEAR} when he limits
     * it some other way or the number may be of something else, 0 when there is no limit.
     */
    private static int limit(String words, boolean only) {
        String value = CONTAINERS.matcher(words).replaceAll(" ");
        String head = withoutPurpose(value.split("(?U)\\b(?:на|для|под|чтобы?)\\b", 2)[0]);
        int count = CompanionNumbers.parse(head).count();
        if (count <= 0 && count != CompanionNumbers.UNCLEAR)
            return VAGUE.matcher(value).find() || CompanionNumbers.parse(value).count() > 0 ? CompanionNumbers.UNCLEAR : 0;
        // Several steps to one number, the number of the ingredient, or a number beside «всё»: not the amount for certain.
        if (!only || FROM.matcher(head).results().anyMatch(match -> CompanionNumbers.parse(match.group(1)).count() > 0)) return CompanionNumbers.UNCLEAR;
        String rest = EVERY_BEFORE.matcher(head.replaceAll("(?U)\\bиз (?:всех|всего|всей)\\b", " ")).replaceAll(
                match -> CompanionNumbers.parse(match.group(1)).count() > 0 ? "" : match.group());
        return EVERY_WORD.matcher(rest).find() ? CompanionNumbers.UNCLEAR : count;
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
                    if (REMAINDER.matcher(words).find() || "give_items".equals(step.type()) && FOR_HIMSELF.matcher(plain).find()) return new CompanionReply(ASK, List.of());
                    int limit = limit(words, decoded.actions().stream().filter(other -> named(other) && other.type().equals(step.type())).count() == 1);
                    if (limit > 0) changed = withCount(step, limit);
                    else if (limit == CompanionNumbers.UNCLEAR && keep) return new CompanionReply(ASK, List.of());
                }
            } else if (follows || !exact && asked == 1 && meant) {
                // The model's number for a «всё»: only when there is one step it can be about, and its own verb is in that clause.
                changed = withCount(step, PlannedAction.ALL_CARRIED);
            }
            if (craft && changed.count() == PlannedAction.ALL_CARRIED) all.add(step.item());
            result.add(changed);
        }
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    private static PlannedAction withCount(PlannedAction step, int count) {
        return new PlannedAction(step.type(), step.seconds(), count, step.item(), step.slot(), step.location());
    }
}
