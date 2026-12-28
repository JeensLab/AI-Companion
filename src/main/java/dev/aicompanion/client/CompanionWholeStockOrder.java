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
    /** Words for an amount no rule here counts: a zero beside one is never the whole stock. */
    private static final Pattern HAZY = Pattern.compile("(?U)\\b(?:жмен\\p{L}*|десяточ\\p{L}*|пол[ -](?:стак|стопк)\\p{L}*|чуток|чуточк\\p{L}*|кучк\\p{L}*"
            + "|охапк\\p{L}*|пригоршн\\p{L}*|щепотк\\p{L}*|капельк\\p{L}*|немножк\\p{L}*)\\b");

    private CompanionWholeStockOrder() { }

    /** The request's words with the amounts as digits and the chests not counted. «Все стаки» is all of them, not «все 64». */
    static String amounts(String words) {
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

    static boolean order(String word) { return CRAFT.matcher(word).matches() || GIVE.matcher(word).matches() || TAKE.matcher(word).matches(); }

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
        var answered = CompanionWholeStockQuestion.answer(amounts(text));
        if (answered != null) return answered;
        CompanionWholeStockQuestion.talked();
        if (asked == 0) return decoded;
        String said = WHAT_THERE_IS.matcher(LEAD.matcher(text).replaceFirst("")).replaceAll(" все что $1");
        String plain = IDIOM.matcher(said).replaceAll(" ");
        // A thing he forbade is taken out, and its step with it, before any «всё» is spread.
        var ban = CompanionThingAmounts.ban(plain);
        if (!ban.nothing()) {
            var allowed = CompanionThingAmounts.mentions(amounts(ban.allowed()), false);
            Predicate<String> wanted = item -> allowed.stream().anyMatch(mention -> mention.fits(item) > 0);
            var kept = decoded.actions().stream().filter(step -> !named(step) || !ban.forbids(step.item()) || wanted.test(step.item())).toList();
            // «Не отдавай всё железо» forbids all of it, not a part: the «не» of the clause below holds it.
            if (kept.stream().anyMatch(CompanionWholeStockOrder::named)) {
                decoded = new CompanionReply(decoded.text(), kept, decoded.repeat());
                plain = ban.allowed();
                // Not told apart from what he wants: forbidden and wanted, an unknown word, or a whole group.
                var unsure = kept.stream().filter(step -> named(step) && (ban.forbids(step.item()) || ban.doubts(step.item())
                        || ban.unknown() && !wanted.test(step.item()) || List.of("food", "logs", "stone").contains(step.item()))).toList();
                if (!unsure.isEmpty()) return question(decoded, unsure.getFirst().type(),
                        unsure.stream().map(PlannedAction::item).toList(), plain);
            } else if (!EVERY.matcher(plain).find()) {
                // «Не отдавай порох», and the plan has nothing but the powder. A craft spends nothing of what he keeps.
                var moved = decoded.actions().stream().filter(step -> named(step) && !"craft_item".equals(step.type())).findFirst();
                if (moved.isPresent()) return askAbout(decoded, moved.get().type(), plain);
            }
        }
        List<String> orders = orders(plain);
        List<String> every = Arrays.stream(plain.split(CLAUSE)).map(CompanionWholeStockOrder::withoutPurpose)
                .filter(clause -> EVERY.matcher(clause).find()).toList();
        boolean exact = text.matches(CompanionPlanRequirements.NUMBER) || PARTIAL.matcher(text).find();
        // «Сколько сможешь», «максимум»: the model's zero is right without «всё».
        boolean asMany = CompanionNumbers.parse(EVERY_WORD.matcher(text).replaceAll(" ")).count() == CompanionNumbers.AS_MANY;
        // «Всё сырое железо в блоки», «сделай из всех слитков железа блоки»: the only «всё» beside the one thing to craft is its material.
        boolean material = decoded.actions().stream().filter(step -> named(step) && "craft_item".equals(step.type()))
                .map(PlannedAction::item).distinct().count() == 1 && EVERY.matcher(plain).results().count() == 1
                && (CompanionThingAmounts.MATERIAL.matcher(plain).find() || FROM_ALL.matcher(plain).find());
        boolean hazy = HAZY.matcher(text).find();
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
                boolean keep = follows || (craft ? material || meant || asMany || asked > 1 && !every.isEmpty()
                        : !negated && (!food || asMany || meant));
                if (hazy && ownAmount(plain, step) != PlannedAction.ALL_CARRIED) return askAbout(decoded, step.type(), plain);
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
                    // A number said of this very thing is not left to the numbers of the plan's other steps.
                    var mentions = CompanionThingAmounts.mentions(amounts(words), craft);
                    var own = CompanionThingAmounts.said(mentions, step.item());
                    if (limit != CompanionNumbers.UNCLEAR && own.size() == 1 && own.getFirst() > 0) limit = own.getFirst();
                    // «Отдай золото и сплавь 5 железа»: the five is not the gold's.
                    if (limit > 0 && CompanionThingAmounts.ofAnother(mentions, step.item(), limit)) limit = CompanionNumbers.UNCLEAR;
                    if (limit == CompanionNumbers.UNCLEAR || "give_items".equals(step.type()) && FOR_HIMSELF.matcher(digits(plain)).find())
                        return askAbout(decoded, step.type(), plain);
                    if (limit > 0) changed = withCount(step, limit);
                }
            } else if (!follows && twoThings(decoded, step.type()) && swapped(plain, decoded, step)) {
                return askAbout(decoded, step.type(), plain);
            } else if (follows || !exact && asked == 1 && meant) {
                // The model's number for a «всё»: only when there is one step it can be about, and its own verb is in that clause.
                changed = withCount(step, PlannedAction.ALL_CARRIED);
            }
            if (craft && changed.count() == PlannedAction.ALL_CARRIED) all.add(step.item());
            // A hand-over goes in one order; a craft and a take in a stack each, as the codec splits the model's own number.
            if ("give_items".equals(changed.type())) result.add(changed);
            else CompanionPlanCodec.addStacks(result, changed);
        }
        // The closed default (PR #471): a whole stock runs only where the words say «всё» of that very thing.
        for (String type : List.of("craft_item", "give_items", "take_items")) {
            var steps = result.stream().filter(step -> named(step) && !ofCraft.test(step) && step.type().equals(type)).toList();
            var wrong = steps.isEmpty() ? List.<String>of() : CompanionThingAmounts.disputed(wordsOf(plain, type), steps);
            if (!wrong.isEmpty()) return question(decoded, type, wrong, plain);
        }
        if (result.size() > CompanionPlanCodec.MAX_STEPS) return askAbout(decoded, decoded.actions().getFirst().type(), plain);
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    /** A question about every named thing of this verb; the answer says how much of each. */
    private static CompanionReply askAbout(CompanionReply decoded, String type, String plain) {
        var items = decoded.actions().stream().filter(step -> named(step) && step.type().equals(type)).map(PlannedAction::item).distinct().toList();
        return question(decoded, type, items, plain);
    }

    /**
     * Asks about {@code items} of the operation {@code type}. The answer is said of its steps, and of a hand-over, craft or
     * take of the same thing that has no amount of its own; any other step is settled here by its own words.
     */
    private static CompanionReply question(CompanionReply decoded, String type, List<String> items, String plain) {
        var steps = new ArrayList<>(decoded.actions());
        Set<Integer> open = new HashSet<>();
        for (int at = 0; at < steps.size(); at++) {
            PlannedAction step = steps.get(at);
            if (!named(step)) continue;
            boolean asked = items.contains(step.item());
            if (asked && step.type().equals(type)) { open.add(at); continue; }
            int own = ownAmount(plain, step);
            if (asked && own == CompanionThingAmounts.NONE && "give_items".equals(step.type()) != "give_items".equals(type)) open.add(at);
            else if (step.count() == PlannedAction.ALL_CARRIED && own != PlannedAction.ALL_CARRIED) {
                // The model's zero is not left to run against his number, nor a craft without any word.
                if (own > 0) steps.set(at, withCount(step, own));
                else if (own == CompanionNumbers.UNCLEAR || "craft_item".equals(step.type()) || "food".equals(step.item()))
                    steps.set(at, withCount(step, "food".equals(step.item()) ? 64 : 1));
            }
        }
        return CompanionWholeStockQuestion.ask(steps, open, type);
    }

    /**
     * The amount said with the verb of this step: a number, {@link PlannedAction#ALL_CARRIED} for «всё», UNCLEAR for a word no rule
     * counts, {@link CompanionThingAmounts#NONE} when none is said.
     */
    private static int ownAmount(String plain, PlannedAction step) {
        Pattern verb = "craft_item".equals(step.type()) ? CRAFT : "give_items".equals(step.type()) ? GIVE : TAKE;
        StringBuilder mine = new StringBuilder(), lead = new StringBuilder();
        boolean ours = false, any = false;
        for (String piece : SEPARATOR.split(plain.replaceAll("(?U)\\bшт\\.", "шт"))) {
            if (verb.matcher(piece).find()) {
                mine.append(lead).append(piece).append(", ");
                lead.setLength(0);
                ours = any = true;
            } else if (ANY_ORDER.matcher(piece).find()) {
                lead.setLength(0);
                ours = false;
                any = true;
            } else if (ours) mine.append(piece).append(", ");
            else if (!any) lead.append(piece).append(", ");
        }
        // «Жменя» and the like read as a number elsewhere; it is not one he counted.
        if (HAZY.matcher(mine).find()) return CompanionNumbers.UNCLEAR;
        String value = amounts(mine.toString());
        var numbers = DIGITS.matcher(value).results().map(MatchResult::group).distinct().toList();
        if (numbers.size() == 1) return (int) Math.max(1, Math.min(Long.parseLong(numbers.getFirst()), CompanionPlanCodec.MAX_CRAFT));
        if (numbers.size() > 1) {
            var said = CompanionThingAmounts.said(CompanionThingAmounts.mentions(value, "craft_item".equals(step.type())), step.item());
            return said.size() == 1 && said.getFirst() > 0 ? said.getFirst() : CompanionNumbers.UNCLEAR;
        }
        if (EVERY.matcher(value).find()) return PlannedAction.ALL_CARRIED;
        return VAGUE.matcher(value).find() ? CompanionNumbers.UNCLEAR : CompanionThingAmounts.NONE;
    }

    private static boolean twoThings(CompanionReply decoded, String type) {
        return decoded.actions().stream().filter(step -> named(step) && step.type().equals(type)).map(PlannedAction::item).distinct().count() > 1;
    }

    /** The words of the orders with this verb, amounts as digits. */
    private static String wordsOf(String plain, String type) {
        Pattern verb = "craft_item".equals(type) ? CRAFT : "give_items".equals(type) ? GIVE : TAKE;
        List<String> orders = orders(plain.replaceAll("(?U)\\bшт\\.", "шт")); // its full stop ends no order
        var mine = orders.stream().filter(order -> verb.matcher(order).find()).toList();
        return amounts(String.join(", ", mine.isEmpty() ? orders : mine));
    }

    /** The model's number on a thing that has another amount at its very name: beside «всё» it was taken from the neighbour. */
    private static boolean swapped(String plain, CompanionReply decoded, PlannedAction step) {
        String words = wordsOf(plain, step.type());
        if (!EVERY.matcher(words).find() || !DIGITS.matcher(words).find()) return false;
        var own = CompanionThingAmounts.said(CompanionThingAmounts.mentions(words, "craft_item".equals(step.type())), step.item());
        // The codec splits a long number into stacks: the steps of one thing count together.
        int count = decoded.actions().stream().filter(other -> other.type().equals(step.type()) && other.item().equals(step.item()))
                .mapToInt(PlannedAction::count).sum();
        return own.size() == 1 && own.getFirst() != CompanionThingAmounts.NONE && own.getFirst() != count;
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

    private static final Pattern GIVEN = Pattern.compile("Бросил тебе (\\d+ «[^»]*»(?:, \\d+ «[^»]*»)*)( — подбери у ног\\.)(.*)");
    private static final Pattern TAKEN = Pattern.compile("Забрал (\\d+) предметов\\.(.*?)(?: В сумке:.*)?");

    /**
     * Several hand-overs or takes of «всё» as one phrase that names each; empty when there are not several. A take's line has no
     * name, so it is the step's, in the same order.
     */
    static String told(List<PlannedAction> actions, String report, java.util.function.UnaryOperator<String> name) {
        String type = actions.stream().filter(step -> takes(step.type()) && step.count() == PlannedAction.ALL_CARRIED)
                .map(PlannedAction::type).findFirst().orElse("");
        if (type.isEmpty() || "craft_item".equals(type)) return "";
        boolean give = "give_items".equals(type);
        var lines = report.lines().map((give ? GIVEN : TAKEN)::matcher).filter(Matcher::matches).toList();
        var steps = actions.stream().filter(step -> step.type().equals(type)).toList();
        if (lines.size() < 2 || !give && lines.size() != steps.size()) return "";
        List<String> things = new ArrayList<>();
        var notes = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            things.add(give ? line.group(1) : line.group(1) + " «" + name.apply(CompanionStepReport.took(line.group(2), steps.get(i).item())) + "»");
            String note = line.group(give ? 3 : 2);
            if (give || note.contains("не влезло") || note.contains("Ещё есть")) notes.append(note);
        }
        return (give ? "Бросил тебе " : "Забрал ") + String.join(", ", things) + (give ? " — подбери у ног." : ".") + notes;
    }

    private static PlannedAction withCount(PlannedAction step, int count) {
        return new PlannedAction(step.type(), step.seconds(), count, step.item(), step.slot(), step.location());
    }
}
