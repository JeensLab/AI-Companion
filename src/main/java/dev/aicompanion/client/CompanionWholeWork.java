package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * «Всё» is taken only from an order understood whole: {@code ORDER ALL THING (and ALL? THING)* [except THINGS]}, the words in any of
 * a few orders, with fillers that change neither what nor how much. An unknown word, a number, a second verb: not this form, and the
 * phrase goes the ordinary way. A part between stops with no order in it adds to the list only when it is nothing but things, «и»
 * and «всё». So there is no list of bans to finish. The caller gives the verbs and the things: one instance for the smelting, one
 * for the ore.
 */
final class CompanionWholeWork {
    /**
     * {@code named}: the ways it is said. {@code planned}: the items of a plan's step it covers. {@code items}: what a command takes
     * whole for it; empty: known, but not done without the model. {@code all} and {@code some}: the orders offered in the question.
     * {@code except}: all the ore but this kind, offered instead when the phrase spoke of the ore as a whole; null otherwise.
     */
    record Thing(String named, String planned, List<String> items, String about, String all, String some, String except) {
        Thing(String named, String planned, List<String> items, String about, String all, String some) {
            this(named, planned, items, about, all, some, null);
        }
    }

    /** The form, as letters of things, «*» for «всё» and «!» for the order. */
    private static final Pattern FORM = Pattern.compile("!\\*[A-Z](?:\\*?[A-Z])*|\\*[A-Z](?:\\*?[A-Z])*!|[A-Z]+\\*!|[A-Z]+!\\*|\\*![A-Z]+");
    /**
     * An exception as letters, at the start or the end of the phrase: «^A&B» («кроме X и Y»), or «A&B-» («X и Y не трогай») as a part
     * of its own. Such a «не трогай» at the end follows a comma and a part with the order or «всё» in it: «золото, медь не трогай»
     * may mean either of the two, and «не трогай медь», «медь не трогай и золото» have no such place, so none of these is the form.
     */
    private static final Pattern EXCEPTION = Pattern.compile(("^(?:\\^L|L-(?=,|$))|\\^L$|(?<=[!*][A-Z&*!^]{0,40}),&?L-$")
            .replace("L", "[A-Z](?:&?[A-Z])*"));
    /** «Всё» by itself between stops is no «всё» of a thing: «всё, сплавь железо», «ладно всё, сплавь железо», «всё давай…». */
    private static final Pattern INTERJECTION = Pattern.compile("(?U)(?:^|[,.!?;:—])\\s*(?:(?:ну|вот|и|а|так|ладно|окей|ок|хорошо|спасибо|слушай|эй|давай)\\s+)*вс[её]"
            + "(?:(?:\\s+(?:ок|хорошо|спокойно|ладно))*\\s*(?=[,.!?;:—]|$)|\\s+(?=давай))");
    /** A part of a question: a thing named in it with no order («…, а золото?») is asked about, not ordered. */
    private static final Pattern QUESTION = Pattern.compile("[^,.!?;:()—–]*\\?");
    private static final Pattern ASKING = word("надо|нужно|\\p{L}*(?:плавим|жарим|копаем|добудем)");
    /** «Моё», «это» are of the thing only right before it. */
    private static final Pattern DETERMINER = Pattern.compile("(?<= )(?:свое|наше|мое|это|свою|нашу|мою|эту) (?=[A-Z])");
    /** «Давай» is of the order only right before its verb, «мне» right after a verb or after the last thing of the ordered part. */
    private static final Pattern URGE = Pattern.compile("(?<= )давай(?:те)? (?=! )"), TO_ME = Pattern.compile("(?<=[!-] )(?:мне|нам) ");
    private static final Pattern MY_LAST = Pattern.compile("(?<=[A-Z] )(?:мне|нам) $");
    /** «Не плавь железо пока…», «…оно мне нужно»: a delay or a reason leaves it a ban of the whole thing. */
    private static final Pattern APART = Pattern.compile("(?:пока|до|потом|позже|сегодня|завтра|оно|он|она|они|а то|потому) .*");
    /** Words before a list that leave «не» after it said of the whole list: «олег, пока железо и золото не плавь». */
    private static final Pattern LEADING = Pattern.compile(" (?:(?:олег|пока|сегодня|тут|здесь) )*");
    private static final String FILLERS = "не мешкая|не спеша|не торопясь|не торопись|будь добра?|будь другом"
            + "|в (?:(?:\\d+(?: х)?|одной|двух|трех|четырех|пяти|шести|восьми|большой|своей) )?(?:печь|печку|печи|печке|печах|печках)"
            + "|из (?:сумки|инвентаря|рюкзака)|(?:что|какое|которое|сколько) (?:у тебя(?: есть)?(?: (?:в сумке|в инвентаре))?|есть(?: (?:в сумке|в инвентаре))?|в сумке|в инвентаре)|у тебя|в сумке|в инвентаре"
            + "|плавиться|жариться|прямо сейчас|прямо|побыстрее|поскорее|дружище|что (?:мы )?(?:сегодня )?накопали"
            + "|без остатка|целиком|полностью|подчистую|до конца|до последнего|в слитки|на слитки|в стекло"
            + "|пожалуйста|пж|плиз|спасибо|ка|ну|так|окей|ок|ладно|хорошо|слушай|эй|олежа|бро|брат|братан|теперь|сейчас|щас|иди|пойди|сходи"
            + "|быстро|быстренько|медленно|потихоньку|спокойно";
    /** For a phrase the model planned: the words whose place matters in the closed form are passed over too. */
    private static final String PLACED = "|мне|нам|свое|наше|мое|это|свою|нашу|мою|эту|давай|давайте";
    private static final Pattern OWNED = word("мне|нам|свое|наше|мое|свою|нашу|мою|давай|давайте|у тебя");
    /** Said after a ban of a thing, they leave it a ban of the whole thing; any other word there says how or how much. */
    private static final Pattern POLITE = word("пожалуйста|пж|плиз|спасибо|ладно|хорошо|ну|а|ка|мне|нам|это|сейчас|щас|пока что|пока(?! не )|больше|вообще|совсем|никогда|ни в коем случае");
    private static final Pattern SOME = word("\\d+|половин\\p{L}*|стак\\p{L}*|штук\\p{L}*");
    private static final Pattern NOT_ALL = Pattern.compile("(?<= )не (?=(?:все|всю|весь) )"), NUMBER = word("\\d+");
    private static final Pattern MODAL = word("(?:ты )?(?:можешь|сможешь|(?:не )?мог бы|(?<!не )(?:надо|нужно)(?: бы)?)(?: ты)?(?: мне| нам)?");
    private static final Pattern ALL = word("все|всю|весь");
    /** «Не больше 5» limits, it does not forbid. */
    private static final Pattern LIMIT = word("не (?:больше|более)");
    private static final Pattern AND = word("и"), BUT = word("а|но");
    private static final String LEAVE = "не трогай|не трожь|не надо|оставь";
    private static final Pattern FURNACE = word("в (?:\\p{L}+ ){0,2}?печ\\p{L}*");
    /** What is left of a ban that names no object of its own: «не плавь», «его 5 штук не плавь». */
    private static final Pattern NO_OBJECT = Pattern.compile("(?: (?:\\d+|штук\\p{L}*|его|ее|их|этого|и))* ");
    private static final String AMOUNT = "(?:штук[аи]? )?(?:\\d+|пару|парочку|немножко|немного|чуть|один|одну|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять)(?: штук[аи]?)?";
    private static final String ASK = "Не понял, что с ", WAY = "Скажи одной фразой: «";
    /** Said when a ban with no order beside it drops every step: by the work it is said of. */
    static final String SMELT_STOPPED = "Новую плавку не начинаю. Если печи ещё заняты мной, скажи «стоп».",
            DIG_STOPPED = "Копать не начинаю. Если я ещё копаю, скажи «стоп».";

    private final List<Thing> things;
    private final String stopped;
    private final Pattern filler, loose;
    private final Pattern order, infinitive, puts, ban, ordered, wanted, thenVerb, thenPut, amounts, emphasis, denial, holds, last, qualified, notAll, only;
    private final Pattern beforeAnd, beforeBan, afterBan;
    private final List<Pattern> said;

    /**
     * {@code orders} and {@code infinitives}: the verbs of this work; {@code puts}: more orders of the closed form only («закинь … в
     * печку»); {@code banned}: what «не» before forbids it; {@code fillers}: more words that change neither what nor how much here;
     * {@code later}: the verbs of another work, whose things are not in doubt for this one; {@code stopped}: the line for a bare ban.
     */
    CompanionWholeWork(String orders, String infinitives, String puts, String banned, String fillers, String later, String stopped, List<Thing> things) {
        this.things = things;
        this.stopped = stopped;
        filler = word(fillers + "|" + FILLERS);
        loose = word(fillers + "|" + FILLERS + PLACED);
        this.puts = word(puts);
        order = word(orders);
        infinitive = word(infinitives);
        String forbids = "не (?:(?:надо|нужно) )?(?:" + banned + ")";
        ban = word(forbids);
        holds = Pattern.compile("^ (?:и (?:" + things.stream().map(Thing::named).collect(Collectors.joining("|")) + ") )*(?:" + LEAVE + "|" + forbids + ") ");
        ordered = word("(?<!не )(?<!не надо )(?<!не нужно )(?:" + orders + "|" + infinitives + ")");
        said = things.stream().map(thing -> word(thing.named())).toList();
        String any = "(?:" + things.stream().map(Thing::named).collect(Collectors.joining("|")) + ")";
        String listOfThings = "(?:(?:" + AMOUNT + "|стак\\p{L}*) )?" + any + "(?: (?:(?:и|с) )?(?:(?:все|всю|весь) )?" + any + ")*";
        String putting = "закинь|кинь|брось|положи|поставь|загрузи";
        // What he is to get, smelt, give, put or make first is what he wants, not a thing left out; so is what a thing is made of.
        wanted = word("(?:(?:все|всю|весь|(?<!на )потом|сначала|только|добудь|накопай|выкопай|наколи|достань|принеси|возьми|займись|начни с|начиная с|включая|особенно|дай|отдай|передай|из|"
                + "(?:сделай|скрафти)(?: \\p{L}+)? из|" + putting + "|" + orders + "|" + infinitives + "|" + later + ") )+" + listOfThings);
        // The same said the other way round: «железо сплавь», «железо и медь в печку закинь».
        thenVerb = word(listOfThings + "(?: (?:все|всю|весь))? (?:" + orders + "|" + infinitives + "|" + later + ")");
        thenPut = word(listOfThings + "(?: (?:все|всю|весь))? (?:" + putting + ")");
        String counted = "(?:(?:все|всю|весь) )?(?:(?:" + AMOUNT + ") )?" + any + "(?: (?:все|всю|весь))?(?: (?:" + AMOUNT + "))?";
        amounts = Pattern.compile(" (?:и )?(?:еще )?" + counted + "(?: (?:и )?" + counted + ")* ");
        // «Не» beside a thing: before it, with at most its verb between («не вздумай плавить»), or right after it, with nothing else it could speak of.
        String verbs = orders + "|" + infinitives;
        String listed = "(?:(?:все|всю|весь) )?(?:(?:" + AMOUNT + ") )?" + any;
        String list = listed + "(?: (?:" + AMOUNT + "))?(?: и " + listed + ")*";
        denial = word("(?:не|кроме|без|оставь) (?:(?:надо|нужно) )?(?:(?:только|больше|пока|сегодня) )?(?:(?:(?:\\p{L}+ )?(?:" + infinitives + ")|трогай|трожь|бери|" + verbs + "|" + banned + ") )?" + list
                + "|" + list + "(?: (?:" + verbs + "))?(?= (?:не(?: (?:надо|нужно|трогай|трожь|" + verbs + "|" + banned + "))?|оставь)(?! " + listed + ") )");
        qualified = Pattern.compile("(?<= )(?:" + forbids + " " + list + "|" + list + " " + forbids + ")(?= (?!и )\\S)");
        notAll = word(forbids + " (?:все|всю|весь) " + any);
        only = word("(?:кроме|только) " + list);
        // Each of these starts a clause of its own: «…и не жги доски», «железо и медь не плавь золото», «золото не плавь сплавь железо».
        beforeAnd = Pattern.compile(" и (?=(?:не|" + verbs + ") )");
        beforeBan = Pattern.compile("(?= " + forbids + " " + listed + " )");
        afterBan = Pattern.compile("(?<= )(" + forbids + ") (?=(?:" + verbs + ") )");
        last = Pattern.compile("(?<= )(?:все|всю|весь) " + any + " $");
        // Said for weight, they change neither what nor how much.
        emphasis = word("без " + any + " (?:никак|замерзнем)|" + any + " не жалко");
    }

    /** Both doubts of this class are our own words: they reach the player and no retry runs them. */
    static boolean answers(String text) {
        return text.startsWith(ASK) && text.contains(WAY) || text.equals(SMELT_STOPPED) || text.equals(DIG_STOPPED);
    }

    /** The items to take whole, in the order said; empty when the phrase is not the closed form. */
    List<String> whole(String text, String name) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (INTERJECTION.matcher(lower).find()) return List.of();
        String own = plain(name).strip(), words = plain(text);
        if (!own.isEmpty()) words = words.replaceFirst("^ " + Pattern.quote(own) + " ", " ").replaceFirst(" " + Pattern.quote(own) + " $", " ");
        // A question is an order only as a polite one or with its imperative: «надо сплавить всё железо?» asks whether to.
        if (lower.contains("?")) {
            if (ASKING.matcher(words).find()) return List.of();
            for (var part = QUESTION.matcher(lower); part.find(); ) {
                String asked = plain(part.group());
                if (!ordered.matcher(asked).find() && said.stream().anyMatch(thing -> thing.matcher(asked).find())) return List.of();
            }
        }
        Read read = read(words);
        if (read == null || every(read).anyMatch(thing -> thing.items().isEmpty())) return List.of();
        List<String> items = new ArrayList<>(read.taken.stream().flatMap(thing -> thing.items().stream()).distinct().toList());
        read.left.forEach(thing -> items.removeAll(thing.items()));
        return List.copyOf(items);
    }

    private record Read(List<Thing> taken, Set<Thing> left) { }

    private static java.util.stream.Stream<Thing> every(Read read) { return java.util.stream.Stream.concat(read.taken.stream(), read.left.stream()); }

    /** The words as the form, or null. */
    private Read read(String words) {
        for (int i = 0; i < things.size(); i++) words = said.get(i).matcher(words).replaceAll(String.valueOf((char) ('A' + i)));
        words = word("кроме|только не|но не").matcher(words).replaceAll("^");
        words = word(LEAVE).matcher(words).replaceAll("-");
        // «~» marks the part that «а», «но» begin.
        words = BUT.matcher(words).replaceAll(", ~");
        boolean modal = MODAL.matcher(words).find();
        words = (modal ? infinitive : order).matcher(MODAL.matcher(words).replaceAll("")).replaceAll("!");
        if (!modal) words = puts.matcher(words).replaceAll("!");
        StringBuilder joined = new StringBuilder();
        boolean listed = false, parted = false;
        for (String piece : words.split(",")) {
            if (piece.isBlank()) continue;
            String part = spaced(" " + piece + " "), kept = spaced(filler.matcher(part).replaceAll(""));
            boolean ordering = kept.contains("!"), exception = kept.contains("^") || kept.contains("-");
            boolean named = kept.chars().anyMatch(Character::isUpperCase);
            if (named && !exception) {
                // With no order, a part is a part of the list only as it stands: «а золото», «золото ладно» are something else.
                if (!ordering && (!kept.equals(part) || part.startsWith(" ~"))) return null;
                // «Железо, ну ладно, золото всё сплавь» corrects, it does not list.
                if (listed && parted) return null;
                listed = true;
            }
            if (kept.replace("~", "").isBlank()) parted = true;
            if (ordering || exception) kept = DETERMINER.matcher(kept).replaceAll("");
            kept = TO_ME.matcher(URGE.matcher(kept).replaceAll("")).replaceAll("");
            if (ordering) kept = MY_LAST.matcher(kept).replaceAll("");
            joined.append(kept.replace("~", "")).append(',');
        }
        words = AND.matcher(ALL.matcher(spaced(joined.toString())).replaceAll("*")).replaceAll("&").replace(" ", "")
                .replaceAll(",+", ",").replaceAll("^,|,$", "");
        // «…и», «…и всё»: the order is not finished, or «всё» is of something unnamed.
        if (words.endsWith("&") || words.endsWith("&*")) return null;
        Set<Thing> left = new LinkedHashSet<>();
        for (var found = EXCEPTION.matcher(words); found.find(); found = EXCEPTION.matcher(words)) {
            found.group().chars().filter(Character::isUpperCase).forEach(letter -> left.add(things.get(letter - 'A')));
            words = words.substring(0, found.start()) + words.substring(found.end());
        }
        // «Всё железо медь мне»: two things with neither «и» nor a comma between them are no list.
        if (words.matches(".*[A-Z]\\*?[A-Z].*")) return null;
        words = words.replaceAll("[,&]", "");
        if (!FORM.matcher(words).matches()) return null;
        return new Read(words.chars().filter(Character::isUpperCase).mapToObj(letter -> things.get(letter - 'A')).toList(), left);
    }

    /**
     * For a phrase the model planned: with «всё» or «не плавь» in it, a thing the plan works on that is named outside what was
     * understood is asked about, and nothing runs; a ban with no order beside it only drops the steps of what it names. The only
     * thing of the plan with no «не», «кроме» beside it is not asked about: there is nothing else it could be. Otherwise the plan stands.
     */
    CompanionReply doubt(String text, CompanionReply decoded, String type) {
        var steps = decoded.actions().stream().filter(step -> step.type().equals(type)).toList();
        // A ban is looked for over the stops too: «железо не надо, сплавь 5 золота» has no order of iron.
        String heard = plain(text), all = heard.replace(" ,", "");
        boolean banned = ban.matcher(all).find();
        if (steps.isEmpty() || !banned && !ALL.matcher(all).find()) return decoded;
        // Unread: named outside what was understood. Denied: with «не» beside it. Forbidden: what the bans speak of.
        // Allowed: «ничего не плавь, кроме железа». Corrected: «не плавь 5 железа, плавь 10», the plan keeps the new number.
        Set<Thing> unread = new LinkedHashSet<>(), denied = new LinkedHashSet<>(), forbidden = new LinkedHashSet<>();
        Set<Thing> allowed = new LinkedHashSet<>(), corrected = new LinkedHashSet<>();
        // Unclear: named in a ban, not beside it («не жги доски под железо»).
        Set<Thing> reordered = new LinkedHashSet<>(), unclear = new LinkedHashSet<>();
        boolean otherPart = false, noObject = false, manner = false;
        String parted = afterBan.matcher(beforeBan.matcher(beforeAnd.matcher(heard).replaceAll(" , ")).replaceAll(" ,")).replaceAll("$1 , ");
        for (String clause : parted.split("(?<= )(?:,|а|но)(?= )")) {
            String words = spaced(clause), rest = words;
            if (words.isBlank()) continue;
            boolean bans = ban.matcher(words).find();
            // A ban of the manner or the amount («не плавь железо по одному», «не плавь всё железо, штук 10 хватит») cancels nothing.
            boolean how = bans && (manner(spaced(POLITE.matcher(words).replaceAll(""))) || notAll.matcher(words).find() && SOME.matcher(all).find());
            manner |= how;
            // The longest start of the clause that is the form is understood; what it leaves out stays named.
            for (int end = words.length() - 1; end > 0; end = words.lastIndexOf(' ', end - 1)) {
                String head = words.substring(0, end + 1), tail = words.substring(end);
                if (holdsBack(head, tail)) continue;
                Read read = read(head);
                if (read == null) continue;
                unread.addAll(read.left);
                denied.addAll(read.left);
                rest = tail;
                break;
            }
            rest = spaced(loose.matcher(emphasis.matcher(LIMIT.matcher(rest).replaceAll("")).replaceAll("")).replaceAll(""));
            // «Не всё железо плавь» limits the amount.
            rest = NOT_ALL.matcher(rest).replaceAll("").replaceAll(" +", " ");
            Set<Thing> beside = new LinkedHashSet<>(), near = new LinkedHashSet<>();
            for (var found = denial.matcher(rest); found.find(); ) {
                var named = named(rest, found.start(), found.end());
                near.addAll(named);
                // «Закинь железо и дерево не жги»: with other words before the list, «не» after it is said of its last thing.
                if (!found.group().matches("(?:не|кроме|без|оставь) .*") && !named.isEmpty()
                        && !LEADING.matcher(rest.substring(0, found.start())).matches())
                    named = List.of(named.getLast());
                beside.addAll(named);
            }
            denied.addAll(beside);
            forbidden.addAll(beside);
            for (var found = only.matcher(rest); found.find(); )
                if (!bans || found.group().startsWith("кроме")) allowed.addAll(named(rest, found.start(), found.end()));
            if (bans) {
                if (beside.isEmpty()) unclear.addAll(named(words, 0, words.length()));
                noObject |= NO_OBJECT.matcher(spaced(loose.matcher(ban.matcher(words).replaceAll("")).replaceAll(""))).matches();
            } else {
                // «Не плавь железо в печке, плавь железо в плавильне».
                if (ordered.matcher(words).find()) reordered.addAll(named(words, 0, words.length()));
                otherPart |= spaced(loose.matcher(words).replaceAll("")).strip().contains(" ")
                        || steps.stream().anyMatch(step -> named(words, 0, words.length()).stream().anyMatch(thing -> covers(thing, step)));
                var number = NUMBER.matcher(rest);
                if (ordered.matcher(words).find() && number.find()) {
                    var named = named(words, 0, words.length());
                    for (Thing thing : named.isEmpty() ? things : named)
                        if (steps.stream().filter(step -> covers(thing, step)).allMatch(step -> kept(number.group(), step.count()))) corrected.add(thing);
                }
            }
            if (!rest.matches(".* (?:не|кроме|без|оставь) .*")) {
                if (FURNACE.matcher(words).find()) rest = spaced(thenPut.matcher(rest).replaceAll(""));
                rest = spaced(thenVerb.matcher(spaced(wanted.matcher(rest).replaceAll(""))).replaceAll(""));
                if (!OWNED.matcher(words).find() && asPlanned(rest, steps)) rest = "";
            }
            var doubtful = new ArrayList<>(named(rest, 0, rest.length()));
            // «Сплавь всё железо и золото медь не трогай»: what an order verb takes, with no «не» near it, is not in doubt.
            for (var found = wanted.matcher(rest); found.find(); )
                for (Thing thing : named(rest, found.start(), found.end())) if (!near.contains(thing)) doubtful.remove(thing);
            unread.addAll(doubtful);
        }
        if (manner) corrected.addAll(reordered);
        if (banned && !ordered.matcher(all).find()) {
            if (manner) return decoded;
            // A ban that names nothing known drops everything when it has no object at all («добудь железо, но не плавь») or nothing
            // else is said; «не жги уголь, закинь железо» is a side remark.
            forbidden.removeAll(allowed);
            boolean whole = forbidden.isEmpty() && (noObject || !otherPart);
            var kept = decoded.actions().stream().filter(step -> !step.type().equals(type)
                    || allowed.stream().anyMatch(thing -> covers(thing, step))
                    || (whole ? !unclear.isEmpty() && unclear.stream().noneMatch(thing -> covers(thing, step))
                            : forbidden.stream().noneMatch(thing -> covers(thing, step)))).toList();
            if (kept.equals(decoded.actions())) return decoded;
            return new CompanionReply(kept.isEmpty() ? stopped : CompanionDialogue.acknowledge(kept, decoded.repeat()), kept, decoded.repeat());
        }
        Thing doubted = unread.stream().filter(thing -> !corrected.contains(thing) && steps.stream().anyMatch(step -> covers(thing, step))
                && (denied.contains(thing) || !steps.stream().allMatch(step -> covers(thing, step)))).findFirst().orElse(null);
        if (doubted == null) return decoded;
        // The way out goes round the thing in doubt when the plan has another one.
        Thing way = things.stream().filter(thing -> !unread.contains(thing) && !thing.items().isEmpty()
                && steps.stream().anyMatch(step -> covers(thing, step))).findFirst().orElse(doubted);
        // Of an order for all the ore with one kind in doubt, the likeliest meaning is all but that kind.
        boolean butIt = doubted.except() != null && all.contains(" руд");
        return new CompanionReply(ASK + doubted.about() + ". " + WAY + (butIt ? doubted.except() : way.all()) + "» или «"
                + (butIt ? way.some() : doubted.some()) + "».", List.of());
    }

    /** Words after a ban of a thing that say how or how much it is banned. */
    private boolean manner(String words) {
        var found = qualified.matcher(words);
        return found.find() && !APART.matcher(words.substring(found.end() + 1)).lookingAt();
    }

    /** The things named between two places of the words, in the order said. */
    private List<Thing> named(String words, int start, int end) {
        var found = new java.util.TreeMap<Integer, Thing>();
        for (int i = 0; i < things.size(); i++)
            for (var matcher = said.get(i).matcher(words).region(start, end).useTransparentBounds(true); matcher.find(); )
                found.putIfAbsent(matcher.start(), things.get(i));
        return List.copyOf(found.values());
    }

    /**
     * «…золото железо не трогай»: a «не трогай», «оставь» with no thing after it holds the things before it, unless «всё» stands
     * before the last of them, so the start that ends with it is not the order.
     */
    private boolean holdsBack(String head, String tail) {
        String after = spaced(loose.matcher(tail).replaceAll(""));
        var held = holds.matcher(after);
        return held.find() && said.stream().noneMatch(thing -> thing.matcher(after).find(held.end() - 1))
                && !last.matcher(spaced(loose.matcher(head).replaceAll(""))).find();
    }

    /** «И 5 золота», «железо», «медь и золото всё»: a plain list whose amounts the plan has kept to is understood too. */
    private boolean asPlanned(String rest, List<PlannedAction> steps) {
        if (!amounts.matcher(rest).matches()) return false;
        for (Thing thing : things) {
            var found = Pattern.compile("(?<= )(?:(" + AMOUNT + ") )?(?:" + thing.named() + ")(?: (" + AMOUNT + "))?(?= )").matcher(rest);
            while (found.find()) {
                String amount = found.group(1) != null ? found.group(1) : found.group(2);
                if (amount != null && !steps.stream().filter(step -> covers(thing, step)).allMatch(step -> kept(amount, step.count()))) return false;
            }
        }
        return true;
    }

    private static boolean kept(String amount, int count) {
        String digits = amount.replaceAll("\\D", "");
        if (!digits.isEmpty()) return String.valueOf(count).equals(digits);
        return amount.startsWith("пар") ? count == 2 : count > 0;
    }

    private static boolean covers(Thing thing, PlannedAction step) {
        return step.item().replace("minecraft:", "").matches(thing.planned());
    }

    private static Pattern word(String alternatives) { return Pattern.compile("(?<= )(?:" + alternatives + ")(?= )"); }

    private static String plain(String text) {
        // «В камень» names what comes out of the furnace, not a thing to put in it.
        // A comma is left where the phrase had a stop: an exception takes only the things of its own part.
        // «Не забудь», «не поленись», «почему бы не» ask for the work, they forbid nothing.
        return " " + text.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[,.!?;:()—–]+|\\s-\\s", " , ").replaceAll("[^\\p{L}\\p{N},]+", " ")
                .strip().replaceAll("(?<![^ ])не (?:забудь|поленись)(?![^ ])", "надо").replaceAll("(?<![^ ])почему бы не(?![^ ])", "почему бы")
                .replaceAll(" в (?:гладкий )?камень(?![^ ])", "") + " ";
    }

    private static String spaced(String words) { return words.replaceAll(" +", " "); }
}
