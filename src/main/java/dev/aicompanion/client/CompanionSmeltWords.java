package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionGame;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
            new Kind(metal("желез(?:о|а|у|ом|е|ца|ки|ку|ок|як|яки|яку)", "железн"), ".*iron.*", "всё железо", "железа"),
            new Kind(metal("золот(?:о|а|у|ом|ишко|ишка)", "золот"), ".*gold.*", "всё золото", "золота"),
            new Kind(metal("мед(?:ь|и|ью)", "медн"), ".*copper.*", "всю медь", "меди"),
            new Kind("обломк\\p{L}*|обломок", "ancient_debris", "все древние обломки", "обломков"),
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
    /** How a question of his starts, and his answer to words that are only a ban: no plan, and no refusal of the model either. */
    private static final String ASK_START = "Уточни про плавку: ", STOPPED = "Новую плавку не начинаю. Если печи ещё заняты мной, скажи «стоп».";
    /** «В 2 печах», «за 5 минут», «угля 10»: numbers of something that is not smelted. */
    private static final String NUMBER = "(?:\\d+|ноль|одной|одну|двух|две|трех|три|четырех|пять|пяти|шест[ьи]|сем[ьи]|восемь|восьми|девят[ьи]|десять|десяти)";
    private static final String TIME = "(?:минут\\p{L}*|секунд\\p{L}*)", COAL = "уг(?:оль|ля|лей|лю)\\b";
    private static final Pattern NOT_AN_AMOUNT = Pattern.compile("(?U)\\b(?:" + NUMBER + "\\s+(?:печ\\p{L}*|сундук\\p{L}*|раза?\\b|"
            + TIME + "|" + COAL + ")|(?:" + TIME + "|" + COAL + ")\\s+(?:(?:трать|не|больше|более|максимум|только)\\s+)*" + NUMBER + "\\b"
            // «Печка в 10 блоках», «печек двух», «я тут один», «осталось 5 слитков» is told, «чтобы осталось 5» is asked for.
            + "|в\\s+" + NUMBER + "\\s+блок\\p{L}*|печек\\s+" + NUMBER + "\\b|я\\s+(?:(?:тут|здесь)\\s+)?(?:один|одна)\\b"
            + "|(?<!чтоб )(?<!чтобы )(?:осталось|остался|остались)\\s+" + NUMBER + "(?:\\s+(?:слит|штук)\\p{L}*)?"
            // «Стаками», «все стаки» count nothing.
            + "|в двух\\b|на \\d+ этаж\\p{L}*|(?:его там|в сумке|у нас(?: его)?)\\s+\\d+(?:\\s+(?:штук\\p{L}*|железа))?"
            + "|(?<=,)\\s*все \\d+ штук\\p{L}*"
            + "|стаками|стопками|(?<=\\bвсе )(?:стаки|стопки))");
    /** «Сплавь хотя бы 20» is no upper limit, while beside «оставь» the same words are the floor of what he keeps. */
    private static final Pattern AT_LEAST = Pattern.compile("(?U)\\b(?:хотя бы|минимум|не меньше|не менее)\\s+" + NUMBER + "(?:\\s+(?:слит|штук)\\p{L}*)?");
    /** «Оставь», «придержи», «чтобы у меня осталось», «должно остаться»: said as one mark, the words between are kept. */
    private static final Pattern REMAINDER = Pattern.compile("(?U)(?<!\\bне )\\b(?:остав(?:ь|ьте|ить|ляй\\p{L}*)|придержи|прибереги|сохрани"
            + "|(?:чтоб|чтобы|пусть|должн\\p{L}*)((?:\\s+\\S+){0,3}?)\\s+(?:останется|осталось|остались|останутся|оставалось|остаться))\\b");
    /** «Почему не плавишь железо?» asks, it forbids nothing and counts nothing. */
    private static final Pattern QUESTION = Pattern.compile("(?U)\\b(?:почему|зачем)\\b[^?.!]*\\?");
    /** «Железо не надо», «больше не плавь», «перестань переплавлять». «Не трогай» is also how a part is left: hence its mark. */
    private static final Pattern LEAVE = Pattern.compile("(?U)\\bне\\s+трогай\\b");
    private static final Pattern BAN = Pattern.compile("(?U)\\b(?:\\p{L}*плав(?:ить|лять)\\s+не\\s+(?:надо|нужно)|(?:больше\\s+)?не\\s+(?:(?:надо|нужно|больше)\\s+)*(?:(?!\\p{L}*(?:плавишь|плавил|плавлен))\\p{L}*плав\\p{L}+|жарь|жарить)"
            + "|не\\s+(?:надо|нужно)|(?:перестань|прекрати|хватит)\\s+(?:\\p{L}*плав\\p{L}+|жарить)(?:\\s+больше)?)\\b");
    /** «Больше 5» before a number: the comparison is marked before {@link #BAN} takes «не плавь больше» as one. «Не больше» is {@link #CAP}'s. */
    private static final Pattern MORE = Pattern.compile("(?U)(?<!\\bне )\\b(?:больше|более|свыше)(?:\\s+чем)?"
            + "(?=\\s+(?:\\d|(?!ни\\b)(?:од|дв|тр|четыр|пят|шест|сем|восем|восьм|девят|десят|сорок|сто|пол|стак)))");
    /** What makes a number beside a ban its limit: «не плавь больше 5», «не плавь всё, только 5». Else the ban is of the amount. */
    private static final Pattern COMPARED = Pattern.compile("(?U)\\bxmore\\b|\\bне (?:больше|более|выше)\\b|\\bxneg\\s+все\\b.*\\b(?:только|хватит|достаточно|максимум)\\b");
    private static final Pattern EXCEPT = Pattern.compile("(?U)\\b(?:кроме|без)\\b");
    /** A part is left to him: the number beside these is not to be smelted. */
    private static final Pattern KEEPING = Pattern.compile("(?U)\\bxleave\\b|\\bxexcept\\s+(\\p{L}+|\\d+)");
    private static final Pattern NOT_ALL = Pattern.compile("(?U)\\bне\\s+(?:все|всю|весь)\\b");
    private static final Pattern EVERY = Pattern.compile("(?U)\\b(?:все|всю|весь)\\b");
    private static final Pattern REST = Pattern.compile("(?U)\\b(?:остальн|друг|проч)\\p{L}*");
    /** «Не больше 5 железа», «железа 5 максимум»: an upper limit, not the number to smelt. */
    private static final Pattern CAP = Pattern.compile("(?U)\\b(?:не (?:больше|более|выше)|максимум|самое большее|до(?=\\s+\\d))\\b");
    /** «Железо и золото не больше 5» is of both, as with a comma; «железо и золота не больше 5» is of the gold alone. */
    private static final Pattern SHARED_CAP = Pattern.compile("(?U)\\b(?!\\p{L}*[^аыи\\s]\\s+и\\s+\\p{L}*[аыи]\\s)(?:" + String.join("|", KINDS.stream().map(Kind::words).toList())
            + ")\\s+и\\s+(?:" + String.join("|", KINDS.stream().map(Kind::words).toList()) + ")(?=\\s+" + CAP.pattern().substring(4) + ")");
    /** «Всего 5 штук», «5 в сумме»: of all the steps together. «Всего 5 железа» is only that much iron. */
    private static final Pattern TOTAL = Pattern.compile("(?U)\\b(?:в сумме|суммарно|итого|вместе|в общей сложности|всего(?!(?:\\s+\\S+)?\\s+(?:"
            + String.join("|", KINDS.stream().map(Kind::words).toList()) + ")\\b))\\b");
    private static final String COUNT = "(\\d+|один|одну|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять|пятнадцать|двадцать|тридцать|пятьдесят)";
    private static final String THING = "((?:\\s+(?:штук|слит|сыр)\\p{L}*)*)(\\s+(?:" + String.join("|", KINDS.stream().map(Kind::words).toList()) + ")\\b)?";
    /** «5 железа и еще 3», «5 плюс 3 золота»: one number, unless two different things are named. */
    private static final Pattern AND_MORE = Pattern.compile("(?U)\\b" + COUNT + "\\b" + THING
            + "(?:\\s*,|\\s+(?:и|а|потом))*\\s*(?:\\b(?:еще|плюс)\\b|\\+)\\s*" + COUNT + "\\b" + THING);
    private static final Pattern CLAUSE = Pattern.compile("(?U)[;!?]|(?<!\\d)[,.]|[,.](?!\\d)|,(?!5(?!\\d))|\\b(?:и|а|потом|затем)\\b");
    private static final Pattern TOKEN = Pattern.compile("(?U)(?<item>\\b(?:" + String.join("|", KINDS.stream().map(Kind::words).toList()) + ")\\b)"
            + "|\\d+[.,]5(?!\\d)|\\d+|\\p{L}+");
    /** Words that may stand between an amount and what it counts. */
    private static final Pattern FILLER = Pattern.compile("(?U)штук\\p{L}*|шт|слит\\p{L}*|кус\\p{L}*|блок\\p{L}*|сыр\\p{L}*|(?:железн|золот|медн|древн)\\p{L}*|него|них|нее|еще|всего|только|ровно|из|сво\\p{L}*|мо[йеё]\\p{L}*|наш\\p{L}*|эт\\p{L}*|xleave|пол(?:у?тора)?");
    /** What may follow a number and leave it an amount of the smelting: any other word names whose it is, «2 кирки», «10 в сундук». */
    private static final Pattern WITH_AMOUNT = Pattern.compile("(?U)стак\\p{L}*|стопк\\p{L}*|хватит|достаточно|надо|нужно|мне|нам|тебе|себе|максимум|минимум|остановись|стоп"
            + "|не|будет|будут|пока|вполне|уже|уж|точно|только|же|за|пожалуйста|давай|оставь\\p{L}*|xleave|xneg|xexcept|кажд\\p{L}*");
    /** A step that takes a number of its own: «5 слитков мне», «10 в сундук», said in a clause without a word of smelting. */
    private static final Set<String> HANDING = Set.of("give_items", "store_items", "craft_item");
    private static final Pattern HANDED = Pattern.compile("(?U)\\b(?:мне|нам|сундук|(?:от|пере)?дай|положи|сложи|убери)\\b");
    private static final Pattern HAND_OVER = Pattern.compile("(?U)\\s+(?=(?:от|пере)?дай\\b)");
    /** «Не больше 20», «20 хватит»: a limit of the smelting, though a step of the plan hands over as many. */
    private static final Pattern LIMIT = Pattern.compile("(?U)\\b(?:не (?:больше|более)|максимум|только|хватит|достаточно|предел)\\b");

    private static final String NAMES = "(?:" + String.join("|", KINDS.stream().map(Kind::words).toList()) + ")";
    /** «Только железо»: nothing but it. */
    private static final Pattern ONLY = Pattern.compile("(?U)(?<!\\bне )\\bтолько\\s+" + NAMES + "(?:(?:\\s+и\\s+|\\s*,\\s*)" + NAMES + ")*\\b(?!\\s+(?:не|оставь|потом))");
    /** A word that may leave the thing beside it alone; «оставь себе» after a smelting word is said of the ingots. */
    private static final Pattern LEFT = Pattern.compile("(?U)\\b(?:не(?!\\s+(?:забудь|мог|хочешь|только|торопись|\\p{L}+л[аои]?\\b))|ни|без|кроме|помимо|исключ\\p{L}*|считая|отлож\\p{L}*|подожд\\p{L}*"
            + "|пропус\\p{L}*|на потом|потом(?=\\s*$)|позже|следующий раз|пусть|остав\\p{L}*)\\b");
    private static final Pattern PART_OF_IT = Pattern.compile("(?U)\\b(?:чуть|чуток|половин\\p{L}*|часть)\\b");
    private static final Pattern DIGGING = Pattern.compile("(?U)\\b(?:добуд|добы|накопа|выкопа|копа)\\p{L}*");
    /** Amounts beside a plain number. */
    private static final int ALL = -1, SOME = -2, UNWANTED = -3, KEEP = -4;

    private static final class Mention {
        final Kind kind;
        final List<Integer> amounts = new ArrayList<>();
        /** A number said of this thing with other words between, «золота не больше 5»: its limit and nobody else's. */
        final List<Integer> limits = new ArrayList<>();
        /** «Не плавь всё железо»: any part of it, never the whole stock. */
        boolean notAll;
        /** Named after a numbered thing of the same order: without its own «всё» it is not clear how much of it. */
        boolean afterNumber;
        Mention(Kind kind) { this.kind = kind; }
        boolean refused() { return amounts.contains(0) || amounts.contains(UNWANTED); }
        List<Integer> numbers() { return amounts.stream().filter(amount -> amount > 0).toList(); }
    }

    private static final class Words {
        final List<Mention> mentions = new ArrayList<>();
        /** Numbers and zeros that stand by nothing on the list: a number there is a limit, however it is said. */
        final List<Integer> loose = new ArrayList<>();
        /** Things listed with another work, «сделай печку, железо и медь переплавь»: smelting them contradicts nothing. */
        final List<Kind> aside = new ArrayList<>();
        final Set<Integer> each = new HashSet<>();
        /** Things of another work's own clause, «возьми золото»: they count when the smelting names only what it bans. */
        final List<Kind> fetched = new ArrayList<>();
        /** «Всё» by itself: «сплавь всё». */
        boolean everything, zero, keep, notAll, total;
        /** A number was banned and by no thing: «не плавь 5». */
        boolean banned;
        int limit() { return loose.stream().mapToInt(Integer::intValue).max().orElse(0); }
    }

    /** Whether these are words of this class: the reply carries no plan on purpose. */
    static boolean answers(String text) { return text.startsWith(ASK_START) || text.equals(STOPPED); }

    /** Null when the words bear the plan out, or do not contradict it; otherwise what he says instead of running it. */
    static String check(String text, List<PlannedAction> plan) {
        var smelting = plan.stream().filter(step -> step.type().equals("smelt_items")).toList();
        if (smelting.isEmpty()) return null;
        text = QUESTION.matcher(text).replaceAll(" ");
        if (onlyABan(text)) return STOPPED;
        String clear = text.replaceAll(",?\\s*пожалуйста\\s*,?", " ");
        if (leftByName(clear, smelting)) return ask(read(text, Set.of()), smelting.getFirst());
        boolean verb = SMELT_WORD.matcher(BAN.matcher(clear).replaceAll(" ")).find();
        // «5 железа, не плавь»: the ban stands alone and no other word orders the smelting.
        if (!verb && Stream.of(clear.split("[,.!?;]")).anyMatch(part -> (BAN.matcher(part).find() || LEAVE.matcher(part).find())
                && LEAVE.matcher(BAN.matcher(part).replaceAll("")).replaceAll("").matches("(?U)\\s*(?:(?:но|а|только|пока|его|ее|их)\\b\\s*)*"))) return STOPPED;
        // A number that another step of this plan carries is that step's where the words speak of handing over.
        Words said = read(text, plan.stream().filter(step -> HANDING.contains(step.type())).map(PlannedAction::count)
                .filter(count -> count > 0).collect(Collectors.toSet()));
        // Words with a verb or a thing order the smelting; a bare «5» answers his question and counts each step.
        boolean order = SMELT_WORD.matcher(text).find() || !said.mentions.isEmpty();
        if (said.total && said.limit() > 0 && (smelting.stream().anyMatch(step -> step.count() == PlannedAction.ALL_CARRIED)
                || sum(smelting, step -> true) > said.loose.stream().filter(amount -> amount > 0).mapToInt(Integer::intValue).min().orElse(0)))
            return ask(said, smelting.getFirst());
        if (!verb && (said.keep || said.mentions.stream().anyMatch(mention -> mention.amounts.contains(KEEP)))) return ask(said, smelting.getFirst());
        if (said.banned) return ask(said, smelting.getFirst());
        for (PlannedAction step : smelting) {
            var named = said.mentions.stream().filter(mention -> mention.kind.covers(step)).toList();
            // The steps of one item are one amount: a model may split «128» into two stacks.
            var same = smelting.stream().filter(other -> other.item().equals(step.item())).toList();
            boolean whole = same.stream().anyMatch(other -> other.count() == PlannedAction.ALL_CARRIED);
            int count = same.stream().mapToInt(PlannedAction::count).sum();
            if (named.stream().anyMatch(Mention::refused)) return ask(said, step);
            if (whole && (named.stream().anyMatch(mention -> mention.notAll) || said.notAll && named.isEmpty())) return ask(said, step);
            List<Integer> numbers = named.stream().flatMap(mention -> mention.numbers().stream()).toList();
            if (!said.each.isEmpty() && (!numbers.isEmpty() || named.isEmpty())) {
                // «По 5»: each step by itself.
                if (whole || !said.each.contains(count) && !numbers.contains(count)) return ask(said, step);
                continue;
            }
            if (!numbers.isEmpty()) {
                if (whole) return ask(said, step);
                // The number of a thing is all of it: «5 руды» is five of every ore together.
                for (Mention mention : named) {
                    int wanted = said.mentions.stream().filter(other -> other.kind == mention.kind)
                            .flatMap(other -> other.numbers().stream()).mapToInt(Integer::intValue).sum();
                    if (wanted > 0 && sum(smelting, mention.kind::covers) != wanted) return ask(said, step);
                }
                continue;
            }
            // Another thing is named and this one, which he would have recognised, is not.
            if (named.isEmpty() && !said.everything && !said.mentions.isEmpty() && said.aside.stream().noneMatch(kind -> kind.covers(step))
                    && !(said.mentions.stream().allMatch(Mention::refused) && said.fetched.stream().anyMatch(kind -> kind.covers(step)))
                    && KINDS.stream().anyMatch(kind -> kind.covers(step))) return ask(said, step);
            if (said.keep || named.stream().anyMatch(mention -> mention.amounts.contains(KEEP))) {
                if (whole) return ask(said, step);
                continue;
            }
            int limit = said.limit();
            // A limit is of all it is said of: the steps of a thing, or all that have no amount of their own.
            int taken = !order ? count : sum(smelting, other -> said.mentions.stream()
                    .noneMatch(mention -> mention.kind.covers(other) && !(mention.numbers().isEmpty() && mention.limits.isEmpty())));
            for (Mention mention : named) for (int own : mention.limits) {
                limit = own;
                taken = sum(smelting, mention.kind::covers);
                if (whole || taken > limit) return ask(said, step);
            }
            if (limit > 0) {
                if (whole || taken > limit) return ask(said, step);
                continue;
            }
            boolean all = named.stream().anyMatch(mention -> mention.amounts.contains(ALL));
            if (named.isEmpty()) {
                // A zero was said of something unknown: not the whole stock.
                if (whole && !said.everything && !said.loose.isEmpty()) return ask(said, step);
            } else if (whole) {
                if (named.stream().anyMatch(mention -> mention.amounts.contains(SOME))
                        || !all && named.stream().allMatch(mention -> mention.afterNumber)) return ask(said, step);
            } else if (all) return ask(said, step);
        }
        // A thing the player counted and the model left out: the plan and the words do not match.
        for (Mention mention : said.mentions)
            if (!mention.numbers().isEmpty() && !mention.refused() && smelting.stream().noneMatch(mention.kind::covers)) return ask(said, smelting.getFirst());
        return null;
    }

    /** Whether the words leave alone, part by part, a thing the plan takes the whole stock of or does not name it among «только». */
    private static boolean leftByName(String text, List<PlannedAction> smelting) {
        var only = ONLY.matcher(text);
        if (only.find() && smelting.stream().anyMatch(step -> !named(only.group(), step))) return true;
        var whole = smelting.stream().filter(step -> step.count() == PlannedAction.ALL_CARRIED).toList();
        boolean dug = DIGGING.matcher(text).find();
        String before = "";
        for (String part : text.split("[,.!?;:()]|\\s-\\s")) {
            boolean smelt = SMELT_WORD.matcher(part).find(), counted = CompanionNumbers.parse(part).count() > 0;
            String about = part.matches("(?sU).*\\b(?:его|ее|их)\\b.*") ? before + part : part;
            before = part;
            if (counted || whole.isEmpty()) continue;
            if (PART_OF_IT.matcher(part).find()) return true;
            var left = LEFT.matcher(part);
            while (left.find()) if ((!smelt || !part.substring(left.start()).startsWith("остав") || !part.substring(left.end()).matches("(?sU)\\s+(?:себе|мне|нам|в|у)\\b.*"))
                    && whole.stream().anyMatch(step -> named(about, step))) return true;
            // «Добудь железо и золото, сплавь железо»: the list of the smelting is its own.
            if (dug && part.matches("(?sU)\\s*(?:(?:а|и)\\s+)?(?:с|пере|рас)?плавь\\b.*") && !DIGGING.matcher(part).find() && whole.stream().anyMatch(step -> named(part, step))
                    && !whole.stream().allMatch(step -> named(part, step))) return true;
        }
        return false;
    }

    private static boolean named(String words, PlannedAction step) {
        String adjective = step.item().contains("iron") ? "|железн\\p{L}*" : step.item().contains("gold") ? "|золот\\p{L}*"
                : step.item().contains("copper") ? "|медн\\p{L}*" : "";
        return KINDS.stream().anyMatch(kind -> kind.covers(step) && Pattern.compile("(?U)\\b(?:" + kind.words + adjective + ")\\b").matcher(words).find());
    }

    private static int sum(List<PlannedAction> steps, Predicate<PlannedAction> of) {
        return steps.stream().filter(of).mapToInt(PlannedAction::count).sum();
    }

    /** The words hold a ban of smelting and nothing else: no thing, no number, no other work. */
    private static boolean onlyABan(String text) {
        var ban = BAN.matcher(text);
        if (!ban.find()) return false;
        String rest = ban.replaceAll(" ");
        return !NOT_SMELTING.matcher(rest).find() && TOKEN.matcher(rest).results().allMatch(token -> {
            Integer amount = token.group("item") == null ? amount(token.group()) : null;
            return token.group("item") == null && (amount == null || amount == ALL);
        });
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
                .flatMap(mention -> Stream.concat(mention.numbers().stream(), mention.limits.stream())).findFirst().orElse(said.limit() > 0 ? said.limit() : 5)
                + " " + kind.counted()).toList());
        return ASK_START + (said.zero ? "ноль не плавлю" : "не пойму, сколько чего") + ". Скажи, например: «сплавь " + all + "» или «сплавь " + some + "».";
    }

    private static Words read(String text, Set<Integer> claimed) {
        String clean = COORDINATES.matcher(text.replaceAll("(?U)(\\d)-?(?:ти|ми|х|и)\\b", "$1").replaceAll(",?\\s*пожалуйста\\s*,?", " ")).replaceAll(" ");
        // «Сплавь 5 железа, остальное не трогай»: the number says it all.
        if (clean.matches("(?s).*\\d.*")) clean = clean.replaceAll("(?U)\\bостальн\\p{L}*(?:\\s+(?:желез|золот|мед)\\p{L}*)?\\s+(?:не\\s+трогай|оставь)\\s*$", " ");
        clean = REMAINDER.matcher(LEAVE.matcher(clean).replaceAll(" xneg xleave ")).replaceAll("$1 xleave ");
        clean = NOT_AN_AMOUNT.matcher(clean).replaceAll(" ");
        if (!clean.contains("xleave")) clean = AT_LEAST.matcher(clean).replaceAll(" ");
        clean = SHARED_CAP.matcher(addUp(clean)).replaceAll("$0,");
        clean = BAN.matcher(MORE.matcher(NOT_ALL.matcher(clean).replaceAll(" xneg все ")).replaceAll(" xmore ")).replaceAll(" xneg ");
        clean = EXCEPT.matcher(clean).replaceAll(" xexcept ");
        Words said = new Words();
        boolean listing = true, verb = false, excluding = false, numbered = false, foreign = false;
        // «Сплавь железо отдай мне 5»: no comma, yet two orders.
        for (String clause : CLAUSE.splitAsStream(clean).flatMap(part -> SMELT_WORD.matcher(part).find() ? HAND_OVER.splitAsStream(part) : Stream.of(part)).toList()) {
            boolean smelt = SMELT_WORD.matcher(clause).find(), other = !smelt && NOT_SMELTING.matcher(clause).find();
            if (smelt) {
                if (verb) numbered = false;
                listing = verb = true;
            } else if (other && verb) listing = false;
            foreign = !smelt && !verb && (foreign || other);
            // Another work before the verb, and what is listed with it, is its own: «добудь железо и золото и переплавь».
            if (other) {
                Words own = new Words();
                readClause(clause, own, false);
                said.fetched.addAll(own.mentions.stream().map(mention -> mention.kind).toList());
            }
            if (!listing || other) continue;
            if (foreign) {
                // There only «0 железа» still says what not to smelt, and a thing named may be smelted.
                Words aside = new Words();
                readClause(clause, aside, false);
                said.mentions.addAll(aside.mentions.stream().filter(Mention::refused).toList());
                said.aside.addAll(aside.mentions.stream().map(mention -> mention.kind).toList());
                said.zero |= aside.zero;
                continue;
            }
            int before = said.mentions.size(), looseBefore = said.loose.size();
            excluding = readClause(clause, said, excluding && !smelt);
            if (!smelt && HANDED.matcher(clause).find() && !LIMIT.matcher(clause).find()) {
                said.loose.subList(looseBefore, said.loose.size()).removeIf(claimed::contains);
                for (Mention mention : said.mentions.subList(before, said.mentions.size())) {
                    mention.amounts.removeIf(claimed::contains);
                    mention.limits.removeIf(claimed::contains);
                }
            }
            for (Mention mention : said.mentions.subList(before, said.mentions.size())) {
                mention.afterNumber = numbered;
                numbered |= !mention.numbers().isEmpty() || !mention.limits.isEmpty();
            }
        }
        for (Mention mention : said.mentions) mention.amounts.addAll(said.each);
        // «Оставь немного»: the part is not counted, yet it is to be left.
        said.keep |= clean.matches("(?sU).*\\bxleave\\s+(?:\\p{L}+\\s+){0,2}(?:немного|чуть|несколько|часть)\\b.*")
                || clean.matches("(?sU).*\\b(?:немного|чуть|несколько|часть)\\s+(?:\\p{L}+\\s+)?xleave\\b.*");
        return said;
    }

    private static String addUp(String text) {
        for (var more = AND_MORE.matcher(text); more.find(); more = AND_MORE.matcher(text)) {
            String first = more.group(3), second = more.group(6);
            Integer one = amount(more.group(1)), other = amount(more.group(4));
            if (one == null || other == null || first != null && second != null && !kind(first.strip()).equals(kind(second.strip()))) break;
            String thing = first != null ? first : second != null ? second : "";
            text = text.substring(0, more.start()) + (one + other) + thing + text.substring(more.end());
        }
        return text;
    }

    private static Kind kind(String word) {
        return KINDS.stream().filter(kind -> word.matches("(?U)" + kind.words)).findFirst().orElseThrow();
    }

    /** One clause, amounts bound to the things beside them. Returns whether an «кроме» is still open for the next clause. */
    private static boolean readClause(String clause, Words said, boolean excluding) {
        List<Integer> waiting = new ArrayList<>();
        Mention open = null, last = null;
        boolean except = false, distribute = false, onlyThings = true;
        boolean counted = TOKEN.matcher(clause).results().anyMatch(found -> found.group("item") == null && positive(found.group()));
        boolean keeps = counted && KEEPING.matcher(clause).results().anyMatch(found -> found.group(1) == null || positive(found.group(1)));
        if (keeps) clause = clause.replace("xexcept", " ");
        boolean banned = counted && !keeps && clause.contains("xneg"), compared = banned && COMPARED.matcher(clause).find();
        boolean cap = compared || !banned && CAP.matcher(clause).find(), total = TOTAL.matcher(clause).find(), notAll = false;
        if (compared || keeps) clause = clause.replace("xneg", " ");
        else if (!counted && clause.contains("xneg") && EVERY.matcher(clause).find()) {
            notAll = !REST.matcher(clause).find();
            clause = EVERY.matcher(clause.replace("xneg", " ")).replaceAll(" ");
        }
        // Read already: «5 в сумме» is no number of another owner.
        if (total) clause = TOTAL.matcher(clause).replaceAll(" ");
        int before = said.mentions.size(), looseBefore = said.loose.size();
        var token = TOKEN.matcher(clause);
        String previous = "";
        while (token.find()) {
            String word = token.group();
            if (token.group("item") != null) {
                open = new Mention(kind(word));
                said.mentions.add(open);
                last = open;
                if (excluding) open.amounts.add(UNWANTED);
                if (!waiting.isEmpty()) {
                    open.amounts.addAll(waiting);
                    waiting.clear();
                    open = null;
                }
            } else if (word.equals("xexcept")) {
                except = true;
                // «Всё кроме железа»: the «всё» is not said of the iron.
                drop(waiting, said, last);
                waiting.add(UNWANTED);
                open = last = null;
            } else if (word.equals("по")) distribute = true;
            else {
                Integer amount = amount(word);
                if (amount != null) {
                    onlyThings = false;
                    // «Двадцать пять», «2 стака»: two words, one number.
                    boolean stack = word.matches("(?U)стак\\p{L}*|стопк\\p{L}*");
                    Integer earlier = amount(previous);
                    if (stack && previous.startsWith("пол") && !previous.startsWith("полс")) amount = previous.equals("пол") ? 32 : 96;
                    else if (earlier != null && (stack || earlier >= 20 && earlier % 10 == 0 && amount > 0 && amount < 10)) {
                        int joined = CompanionNumbers.parse(previous + " " + word).count();
                        if (open == null && !waiting.isEmpty()) waiting.removeLast();
                        else if (!said.mentions.isEmpty() && said.mentions.getLast().amounts.remove(earlier)) open = said.mentions.getLast();
                        amount = joined > 0 ? joined : SOME;
                    }
                    if (keeps && amount > 0) amount = KEEP;
                    if (amount > 0 && ofAnother(clause.substring(token.end()))) {
                        previous = word;
                        continue;
                    }
                    if (amount == 0) said.zero = true;
                    if (distribute) {
                        said.each.add(amount);
                        distribute = false;
                    } else if (open != null) {
                        open.amounts.add(amount);
                        if (!stack) open = null;
                    } else waiting.add(amount);
                } else if (!FILLER.matcher(word).matches()) {
                    onlyThings = false;
                    drop(waiting, said, last);
                    open = null;
                }
            }
            previous = word;
        }
        drop(waiting, said, last);
        List<Mention> here = said.mentions.subList(before, said.mentions.size());
        // «Не плавь 5 железа»: a ban of it, never a limit of five.
        if (banned && !compared) {
            here.forEach(mention -> mention.amounts.add(UNWANTED));
            said.banned |= here.isEmpty();
        }
        // «Не всё» names its thing, or means those named before it.
        if (notAll && said.mentions.isEmpty()) said.notAll = true;
        else if (notAll) (here.isEmpty() ? said.mentions : here).forEach(mention -> mention.notAll = true);
        if (total) {
            // «Железа и золота в сумме»: the number said before is of them all.
            for (Mention mention : counted ? here : said.mentions) {
                said.loose.addAll(mention.numbers());
                said.loose.addAll(mention.limits);
                mention.amounts.removeIf(amount -> amount > 0);
                mention.limits.clear();
            }
            said.total |= said.loose.size() > looseBefore || !counted;
        } else if (cap) for (Mention mention : here) {
            mention.limits.addAll(mention.numbers());
            mention.amounts.removeIf(amount -> amount > 0);
        }
        return except || excluding && onlyThings;
    }

    /** Whether the first word of weight after a number names something else: then the number is not the smelting's. */
    private static boolean ofAnother(String rest) {
        var token = TOKEN.matcher(rest);
        while (token.find()) {
            String word = token.group();
            if (FILLER.matcher(word).matches()) continue;
            return token.group("item") == null && amount(word) == null && !WITH_AMOUNT.matcher(word).matches()
                    && !SMELT_WORD.matcher(word).find() && !NOT_SMELTING.matcher(word).find();
        }
        return false;
    }

    private static void drop(List<Integer> waiting, Words said, Mention last) {
        if (waiting.contains(ALL)) said.everything = true;
        for (int amount : waiting) if (amount > 0 && last != null) last.limits.add(amount);
        else if (amount >= 0) said.loose.add(amount);
        else if (amount == KEEP) said.keep = true;
        waiting.clear();
    }

    private static boolean positive(String word) {
        Integer amount = amount(word);
        return amount != null && amount > 0;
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
