package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionGame;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Whose is «всё» and whose is each number in an order to smelt. A model's step without a count takes the whole stock, so for
 * a plan the words contradict Oleg answers with a question instead of running it. Not every word has to be understood: a thing not on the list
 * passes, and a bare «всё» or «5» said in answer runs.
 * ponytail: a fixed list of what is smelted and of how amounts are said.
 */
final class CompanionSmeltWords {
    private CompanionSmeltWords() { }

    /** What a word names, which items of a step it covers, and how it is said back: all of it and after a number. */
    private record Kind(String words, Pattern ids, String all, String counted) {
        Kind(String words, String ids, String all, String counted) { this(words, Pattern.compile(ids), all, counted); }
        boolean covers(PlannedAction step) { return ids.matcher(step.item().replace("minecraft:", "")).matches(); }
    }

    private static String metal(String noun, String adjective) {
        return noun + "|(?:" + adjective + "\\p{L}*\\s+)(?:руд|самор)\\p{L}*";
    }

    private static final List<Kind> KINDS = List.of(
            new Kind(metal("желез(?:о|а|у|ом|е|ца)", "железн"), ".*iron.*", "всё железо", "железа"),
            new Kind(metal("золот(?:о|а|у|ом|ишко|ишка)", "золот"), ".*gold.*", "всё золото", "золота"),
            new Kind(metal("мед(?:ь|и|ью)", "медн"), ".*copper.*", "всю медь", "меди"),
            new Kind("руд\\p{L}*", "raw_.*|.*_ore", "всю руду", "руды"),
            new Kind("пес(?:ок|ка|ку|ком)", "(red_)?sand", "весь песок", "песка"),
            new Kind("булыжн\\p{L}*|камень|камня|камни|камней", "cobblestone|stone|cobbled_deepslate", "весь булыжник", "булыжника"),
            new Kind("бревн\\p{L}*|бревен|дерев(?:о|а|у)|древесин\\p{L}*", ".*(log|wood|stem|hyphae)", "все брёвна", "брёвен"),
            new Kind("глин\\p{L}*", "clay.*", "всю глину", "глины"),
            new Kind("водоросл\\p{L}*", "kelp", "все водоросли", "водорослей"),
            new Kind("кактус\\p{L}*", "cactus", "все кактусы", "кактусов"),
            new Kind("мяс\\p{L}*", "beef|porkchop|chicken|mutton|rabbit|cod|salmon|" + CompanionGame.ANY_MEAT.replace("minecraft:", ""), "всё мясо", "мяса"),
            new Kind("говядин\\p{L}*|стейк\\p{L}*", "beef", "всю говядину", "говядины"),
            new Kind("свинин\\p{L}*", "porkchop", "всю свинину", "свинины"),
            new Kind("куриц\\p{L}*|курятин\\p{L}*|курочк\\p{L}*", "chicken", "всю курятину", "курятины"),
            new Kind("баранин\\p{L}*", "mutton", "всю баранину", "баранины"),
            new Kind("крольчатин\\p{L}*|кролик\\p{L}*", "rabbit", "всю крольчатину", "крольчатины"),
            new Kind("рыб\\p{L}*", "cod|salmon", "всю рыбу", "рыбы"),
            new Kind("треск\\p{L}*", "cod", "всю треску", "трески"),
            new Kind("лосос\\p{L}*", "salmon", "весь лосось", "лосося"),
            new Kind("картош\\p{L}*|картофел\\p{L}*", "potato", "всю картошку", "картошки"));

    /** Also «поплавь», «плавим», «пожарить», «приготовь», «запечь», «кинь в печь». */
    private static final Pattern SMELT_WORD = Pattern.compile("(?U)(?:плав|пережг|жар|запе[кч]|приготов|(?:положи|кинь|сунь)\\p{L}* в печ)");
    /** Where the listing of what to smelt ends: another work, or a word of what someone has. */
    private static final Pattern NOT_SMELTING = Pattern.compile("(?U)\\b(?:(?:от|пере)?дай|забер|забир|возьми|сделай|скрафт|добуд|накопай|выкопай|копай|постав|построй"
            + "|сложи|убери|положи|принеси|иди\\b|пойди|сходи|убей|собери|набери|выброс|выкин|сруби|наруби|посади|полей|удобри|следуй|приходи|жди|скажи"
            + "|топи\\b|топлив\\p{L}*|на растопку|у (?:меня|нас|тебя)\\b)");
    private static final Pattern COORDINATES = Pattern.compile("(?U)\\b(?:на|координат\\p{L}*)\\s+-?\\d+(?:(?:\\s*,\\s*|\\s+)-?\\d+)+");
    /** How a question of his starts, and his answer to «больше не плавь»: words with no plan that are the answer, not a refusal of the model. */
    private static final String ASK_START = "Уточни про плавку: ", STOPPED = "Хорошо, плавить не буду.";
    private static final Pattern STOP = Pattern.compile("(?U)\\b(?:(?:больше\\s+)?не\\s+(?:надо\\s+|нужно\\s+)?(?:больше\\s+)?плавь(?:\\s+больше)?"
            + "|не\\s+(?:надо|нужно)\\s+(?:больше\\s+)?плавить|(?:перестань|прекрати|хватит)\\s+плавить)\\b");
    private static final String AMOUNT = "(\\d+|\\p{L}+)((?:\\s+(?:стак|стопк)\\p{L}*)?)(?:\\s+(?:штук\\p{L}*|шт|слитк\\p{L}*))?";
    /** «Не больше 20», «20 хватит»: a limit, not an amount to the piece. */
    private static final List<Pattern> LIMITS = List.of(Pattern.compile("(?U)\\b(?:не\\s+больше|не\\s+более|максимум|хватит)\\s+" + AMOUNT),
            Pattern.compile("(?U)\\b" + AMOUNT + "\\s+(?:хватит|достаточно)\\b"));
    /** «Кроме 5», «5 железа оставь»: all but some, so never the whole stock. */
    private static final List<Pattern> KEEPS = List.of(Pattern.compile("(?U)\\b(?:оставь|оставить|кроме)\\s+(?:(?:себе|мне)\\s+)?" + AMOUNT),
            Pattern.compile("(?U)\\b" + AMOUNT + "(\\s+\\p{L}+)??\\s+(?:оставь|оставить|не\\s+трогай)\\b"));
    /** «В 2 печах», «за 5 минут»: numbers that count nothing to smelt. */
    private static final Pattern NOT_AN_AMOUNT = Pattern.compile("(?U)\\b(?:\\d+|одной|одну|двух|две|трех|три|четырех)\\s+(?:(?:печ|минут|секунд|сундук)\\p{L}*|раза?\\b)");
    /** «Железо не надо», «не плавь железо»: a zero said in other words. */
    private static final Pattern NOT_WANTED = Pattern.compile("(?U)\\bне\\s+(?:надо|нужно|трогай|плавь|переплавляй|сплавляй|жарь)(?:\\s+(?:\\p{L}*плав\\p{L}+|жарить))?\\b");
    private static final Pattern EXCEPT = Pattern.compile("(?U)\\b(?:кроме|без)\\b");
    private static final Pattern CLAUSE = Pattern.compile("(?U)[;!?]|(?<!\\d)[,.]|[,.](?!\\d)|,(?!5(?!\\d))|\\b(?:и|а|потом|затем)\\b");
    private static final Pattern TOKEN = Pattern.compile("(?U)(?<item>\\b(?:" + String.join("|", KINDS.stream().map(Kind::words).toList()) + ")\\b)"
            + "|\\d+[.,]5(?!\\d)|\\d+|\\p{L}+");
    /** Words that may stand between an amount and what it counts. */
    private static final Pattern FILLER = Pattern.compile("(?U)штук\\p{L}*|шт|слит\\p{L}*|кус\\p{L}*|блок\\p{L}*|сыр\\p{L}*|еще|всего|только|ровно|из|сво\\p{L}*|мо[йеё]\\p{L}*|наш\\p{L}*|эт\\p{L}*");

    /** Amounts beside a plain number; a limit of n is kept as LIMIT - n. */
    private static final int ALL = -1, SOME = -2, UNWANTED = -3, KEEP = -4, LIMIT = -100;

    private static final class Mention {
        final Kind kind;
        final List<Integer> amounts = new ArrayList<>();
        /** Named after a numbered thing of the same order: without its own «всё» it is not clear how much of it. */
        boolean afterNumber;
        Mention(Kind kind) { this.kind = kind; }
        boolean refused() { return amounts.contains(0) || amounts.contains(UNWANTED); }
        List<Integer> numbers() { return amounts.stream().filter(amount -> amount > 0).toList(); }
    }

    private static final class Words {
        final List<Mention> mentions = new ArrayList<>();
        /** Numbers and zeros that stand by nothing on the list. */
        final List<Integer> loose = new ArrayList<>();
        final Set<Integer> each = new HashSet<>();
        /** «Всё» by itself: «сплавь всё». */
        boolean everything, zero, keep;
        /** The limit said by itself; none while MAX_VALUE. */
        int limit = Integer.MAX_VALUE;
    }

    /** Whether these are words of this class: the reply carries no plan on purpose. */
    static boolean answers(String text) { return text.startsWith(ASK_START) || text.equals(STOPPED); }

    /** Null when the words bear the plan out, or do not contradict it; otherwise what he says instead of running it. */
    static String check(String text, List<PlannedAction> plan) {
        var smelting = plan.stream().filter(step -> step.type().equals("smelt_items")).toList();
        if (smelting.isEmpty()) return null;
        var stop = STOP.matcher(text);
        if (stop.find() && !SMELT_WORD.matcher(stop.replaceAll(" ")).find()) return STOPPED;
        Words said = read(text);
        for (PlannedAction step : smelting) {
            var named = said.mentions.stream().filter(mention -> mention.kind.covers(step)).toList();
            // The steps of one item are one amount: a model may split «128» into two stacks.
            var same = smelting.stream().filter(other -> other.item().equals(step.item())).toList();
            boolean whole = same.stream().anyMatch(other -> other.count() == PlannedAction.ALL_CARRIED);
            int count = same.stream().mapToInt(PlannedAction::count).sum();
            if (named.stream().anyMatch(Mention::refused)) return ask(said, step);
            int limit = Math.min(said.limit, named.stream().flatMap(mention -> mention.amounts.stream())
                    .filter(amount -> amount < LIMIT).mapToInt(amount -> LIMIT - amount).min().orElse(Integer.MAX_VALUE));
            boolean keep = said.keep || named.stream().anyMatch(mention -> mention.amounts.contains(KEEP));
            if (limit < Integer.MAX_VALUE || keep) {
                if (whole || count > limit) return ask(said, step);
                continue;
            }
            if (named.isEmpty()) {
                if (said.everything) continue;
                // Another thing is named and this one, which he would have recognised, is not.
                if (!said.mentions.isEmpty() && KINDS.stream().anyMatch(kind -> kind.covers(step))) return ask(said, step);
                // A number was said: not the whole stock, and some step carries it.
                if (!said.loose.isEmpty() && (whole || smelting.stream().noneMatch(other -> said.loose.contains(other.count())))) return ask(said, step);
                continue;
            }
            List<Integer> numbers = named.stream().flatMap(mention -> mention.numbers().stream()).toList();
            boolean all = named.stream().anyMatch(mention -> mention.amounts.contains(ALL));
            if (whole) {
                if (!numbers.isEmpty() || named.stream().anyMatch(mention -> mention.amounts.contains(SOME))
                        || !all && named.stream().allMatch(mention -> mention.afterNumber)) return ask(said, step);
            } else if (numbers.isEmpty() ? all : !numbers.contains(count) && numbers.stream().mapToInt(Integer::intValue).sum() != count
                    // «10 руды», «5 мяса»: the number of a common noun is shared by the steps it covers.
                    && named.stream().noneMatch(mention -> mention.numbers().contains(
                            smelting.stream().filter(mention.kind::covers).mapToInt(PlannedAction::count).sum()))) return ask(said, step);
        }
        // A thing the player counted and the model left out: the plan and the words do not match.
        for (Mention mention : said.mentions)
            if (!mention.numbers().isEmpty() && !mention.refused() && smelting.stream().noneMatch(mention.kind::covers)) return ask(said, smelting.getFirst());
        return null;
    }

    /** The question, with two ready phrases that are sure to run: all of the things named, or each by a number. */
    private static String ask(Words said, PlannedAction step) {
        var refused = said.mentions.stream().filter(Mention::refused).map(mention -> mention.kind).toList();
        List<Mention> named = said.mentions.stream().filter(mention -> !refused.contains(mention.kind)).toList();
        List<Kind> kinds = new ArrayList<>(named.stream().map(mention -> mention.kind).distinct().toList());
        if (kinds.isEmpty()) KINDS.stream().filter(kind -> kind.covers(step) && !refused.contains(kind)).findFirst().ifPresent(kinds::add);
        if (kinds.isEmpty()) kinds.add(KINDS.get(refused.contains(KINDS.get(0)) ? 1 : 0));
        String all = String.join(" и ", kinds.stream().map(Kind::all).toList());
        String some = String.join(" и ", kinds.stream().map(kind -> named.stream().filter(mention -> mention.kind == kind)
                .flatMap(mention -> mention.numbers().stream()).findFirst().orElse(said.limit < Integer.MAX_VALUE ? said.limit : 5)
                + " " + kind.counted()).toList());
        return ASK_START + (said.zero ? "ноль не плавлю" : "не пойму, сколько чего") + ". Скажи, например: «сплавь " + all + "» или «сплавь " + some + "».";
    }

    /** Puts a marker and the number where a limit or a «keep some» stood, so it binds to the thing beside it. */
    private static String mark(String text, Pattern pattern, String marker) {
        return pattern.matcher(text).replaceAll(found -> {
            int number = CompanionNumbers.parse(found.group(1) + found.group(2)).count();
            if (number <= 0) return java.util.regex.Matcher.quoteReplacement(found.group());
            String thing = found.groupCount() > 2 && found.group(3) != null ? found.group(3) : "";
            return thing + " " + marker + " " + number + " ";
        });
    }

    private static Words read(String text) {
        String clean = COORDINATES.matcher(text.replaceAll(",?\\s*пожалуйста\\s*,?", " ")).replaceAll(" ");
        clean = NOT_AN_AMOUNT.matcher(clean).replaceAll(" ");
        for (Pattern keep : KEEPS) clean = mark(clean, keep, "xkeep");
        for (Pattern limit : LIMITS) clean = mark(clean, limit, "xlimit");
        clean = EXCEPT.matcher(NOT_WANTED.matcher(clean).replaceAll(" xneg ")).replaceAll(" xexcept ");
        Words said = new Words();
        boolean listing = true, verb = false, excluding = false, numbered = false, foreign = false;
        for (String clause : CLAUSE.split(clean)) {
            boolean smelt = SMELT_WORD.matcher(clause).find(), other = !smelt && NOT_SMELTING.matcher(clause).find();
            if (smelt) {
                if (verb) numbered = false;
                listing = verb = true;
            } else if (other && verb) listing = false;
            foreign = !smelt && !verb && (foreign || other);
            // Another work before the verb, and what is listed with it, is its own: «добудь железо и золото и переплавь».
            if (!listing || other) continue;
            if (foreign) {
                // Only «0 железа» there still says what not to smelt.
                Words aside = new Words();
                readClause(clause, aside, false);
                said.mentions.addAll(aside.mentions.stream().filter(Mention::refused).toList());
                said.zero |= aside.zero;
                continue;
            }
            int before = said.mentions.size();
            excluding = readClause(clause, said, excluding && !smelt);
            for (Mention mention : said.mentions.subList(before, said.mentions.size())) {
                mention.afterNumber = numbered;
                numbered |= !mention.numbers().isEmpty();
            }
        }
        for (Mention mention : said.mentions) mention.amounts.addAll(said.each);
        return said;
    }

    /** One clause, amounts bound to the things beside them. Returns whether an «кроме» is still open for the next clause. */
    private static boolean readClause(String clause, Words said, boolean excluding) {
        List<Integer> waiting = new ArrayList<>();
        Mention open = null;
        boolean except = false, distribute = false, onlyThings = true;
        String marker = "";
        var token = TOKEN.matcher(clause);
        String previous = "";
        while (token.find()) {
            String word = token.group();
            if (token.group("item") != null) {
                open = new Mention(KINDS.stream().filter(kind -> word.matches("(?U)" + kind.words)).findFirst().orElseThrow());
                said.mentions.add(open);
                if (excluding) open.amounts.add(UNWANTED);
                if (!waiting.isEmpty()) {
                    open.amounts.addAll(waiting);
                    waiting.clear();
                    open = null;
                }
            } else if (word.equals("xexcept")) {
                except = true;
                // «Всё кроме железа»: the «всё» is not said of the iron.
                drop(waiting, said);
                waiting.add(UNWANTED);
                open = null;
            } else if (word.equals("по")) distribute = true;
            else if (word.equals("xkeep") || word.equals("xlimit")) marker = word;
            else if (!marker.isEmpty()) {
                int amount = marker.equals("xkeep") ? KEEP : LIMIT - CompanionNumbers.parse(word).count();
                marker = "";
                onlyThings = false;
                if (open != null) open.amounts.add(amount);
                else waiting.add(amount);
            } else {
                Integer amount = amount(word);
                if (amount != null) {
                    onlyThings = false;
                    // «Двадцать пять», «2 стака»: two words, one number.
                    boolean stack = word.matches("(?U)стак\\p{L}*|стопк\\p{L}*");
                    Integer earlier = amount(previous);
                    if (stack && previous.matches("(?U)пол(?:у?тора)")) amount = 96;
                    else if (earlier != null && (stack || earlier >= 20 && earlier % 10 == 0 && amount > 0 && amount < 10)) {
                        int joined = CompanionNumbers.parse(previous + " " + word).count();
                        if (open == null && !waiting.isEmpty()) waiting.removeLast();
                        else if (!said.mentions.isEmpty() && said.mentions.getLast().amounts.remove(earlier)) open = said.mentions.getLast();
                        amount = joined > 0 ? joined : SOME;
                    }
                    if (amount == 0) said.zero = true;
                    if (distribute) {
                        said.each.add(amount);
                        distribute = false;
                    } else if (open != null) {
                        open.amounts.add(amount);
                        if (!stack) open = null;
                    } else waiting.add(amount);
                } else if (!FILLER.matcher(word).matches() && !word.matches("(?U)пол(?:у?тора)")) {
                    onlyThings = false;
                    drop(waiting, said);
                    open = null;
                }
            }
            previous = word;
        }
        drop(waiting, said);
        return except || excluding && onlyThings;
    }

    private static void drop(List<Integer> waiting, Words said) {
        if (waiting.contains(ALL)) said.everything = true;
        for (int amount : waiting) if (amount >= 0) said.loose.add(amount);
        else if (amount == KEEP) said.keep = true;
        else if (amount < LIMIT) said.limit = Math.min(said.limit, LIMIT - amount);
        waiting.clear();
    }

    private static Integer amount(String word) {
        if (word.equals("xneg")) return UNWANTED;
        if (word.matches("(?U)все|всю|весь|всех|целиком|полностью")) return ALL;
        if (word.matches("(?U)0+|ноль|нуль|нуля|ноля")) return 0;
        if (word.matches("(?U)\\d+[.,]5|несколько|немного|часть|половин\\p{L}*|чуть")) return SOME;
        int count = CompanionNumbers.parse(word).count();
        return count > 0 ? count : null;
    }
}
