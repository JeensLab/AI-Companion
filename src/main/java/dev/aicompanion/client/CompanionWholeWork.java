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
 * phrase goes the ordinary way. So there is no list of bans to finish. The caller gives the verbs and the things.
 */
final class CompanionWholeWork {
    /**
     * {@code named}: the ways it is said. {@code planned}: the items of a plan's step it covers. {@code items}: what a command takes
     * whole for it; empty: known, but not done without the model. {@code all} and {@code some}: the orders offered in the question.
     */
    record Thing(String named, String planned, List<String> items, String about, String all, String some) { }

    /** The form, as letters of things, «*» for «всё» and «!» for the order. */
    private static final Pattern FORM = Pattern.compile("!\\*[A-Z](?:\\*?[A-Z])*|\\*[A-Z](?:\\*?[A-Z])*!|[A-Z]+\\*!|[A-Z]+!\\*|\\*![A-Z]+");
    /**
     * An exception as letters, at the start or the end of the phrase: «^A&B» («кроме X и Y»), or «A&B-» («X и Y не трогай») as a part
     * of its own. Such a «не трогай» at the end follows a comma and a part with the order or «всё» in it: «золото, медь не трогай»
     * may mean either of the two, and «не трогай медь», «медь не трогай и золото» have no such place, so none of these is the form.
     */
    private static final Pattern EXCEPTION = Pattern.compile(("^(?:\\^L|L-(?=,|$))|\\^L$|(?<=[!*][A-Z&*!^]{0,40}),&?L-$")
            .replace("L", "[A-Z](?:&?[A-Z])*"));
    /** «Всё» by itself between stops is no «всё» of a thing: «всё, сплавь железо», «сплавь железо, и всё». */
    private static final Pattern INTERJECTION = Pattern.compile("(?U)(?:^|[,.!?;:—])\\s*(?:(?:ну|вот|и|а)\\s+)*вс[её]\\s*(?=[,.!?;:—]|$)");
    private static final Pattern FILLER = word("не мешкая|не спеша|не торопясь|не торопись|будь добра?|будь другом"
            + "|в (?:(?:\\d+(?: х)?|одной|двух|трех|четырех|пяти|шести|восьми|большой|своей) )?(?:печь|печку|печи|печке|печах|печках)"
            + "|из (?:сумки|инвентаря|рюкзака)|(?:что|какое|которое|сколько) (?:у тебя(?: есть)?(?: (?:в сумке|в инвентаре))?|есть(?: (?:в сумке|в инвентаре))?|в сумке|в инвентаре)|у тебя|в сумке|в инвентаре"
            + "|без остатка|целиком|полностью|подчистую|до конца|до последнего|в слитки|на слитки|в стекло"
            + "|пожалуйста|пж|плиз|спасибо|ка|а|ну|так|окей|ок|ладно|хорошо|давай|давайте|слушай|эй|олежа|бро|брат|братан|теперь|сейчас|щас|иди|пойди|сходи"
            + "|мне|нам|свое|наше|мое|это|быстро|быстренько|медленно|потихоньку|спокойно");
    private static final Pattern MODAL = word("(?:ты )?(?:можешь|сможешь|(?:не )?мог бы|(?<!не )(?:надо|нужно)(?: бы)?)(?: ты)?");
    private static final Pattern ALL = word("все|всю|весь");
    /** «Не больше 5» limits, it does not forbid. */
    private static final Pattern LIMIT = word("не (?:больше|более)");
    private static final Pattern AND = word("и"), BUT = word("а|но");
    private static final String LEAVE = "не трогай|не трожь|не надо|оставь";
    /** What is left of a ban that names no object of its own: «не плавь», «его 5 штук не плавь». */
    private static final Pattern NO_OBJECT = Pattern.compile("(?: (?:\\d+|штук\\p{L}*|его|ее|их|этого|и))* ");
    private static final String AMOUNT = "\\d+|пару|парочку|немножко|немного|чуть";
    private static final String ASK = "Не понял, что с ", WAY = "Скажи одной фразой: «", STOPPED = "Новую плавку не начинаю. Если печи ещё заняты мной, скажи «стоп».";

    private final List<Thing> things;
    private final Pattern order, infinitive, ban, ordered, wanted, amounts, emphasis, denial, holds, last;
    private final List<Pattern> said;

    /** {@code orders} and {@code infinitives}: the verbs of this work; {@code banned}: what «не» before forbids it. */
    CompanionWholeWork(String orders, String infinitives, String banned, List<Thing> things) {
        this.things = things;
        order = word(orders);
        infinitive = word(infinitives);
        String forbids = "не (?:(?:надо|нужно) )?(?:" + banned + ")";
        ban = word(forbids);
        holds = Pattern.compile("^ (?:и (?:" + things.stream().map(Thing::named).collect(Collectors.joining("|")) + ") )*(?:" + LEAVE + "|" + forbids + ") ");
        ordered = word("(?<!не )(?<!не надо )(?<!не нужно )(?:" + orders + "|" + infinitives + ")");
        said = things.stream().map(thing -> word(thing.named())).toList();
        String any = "(?:" + things.stream().map(Thing::named).collect(Collectors.joining("|")) + ")";
        // What he is to get, smelt or take first is what he wants, not a thing left out.
        wanted = word("(?:(?:все|всю|весь|потом|сначала|только|добудь|накопай|выкопай|наколи|достань|принеси|возьми|займись|" + orders + "|" + infinitives + ") )+"
                + "(?:(?:\\d+|стак\\p{L}*) )?" + any + "(?: (?:и )?(?:(?:все|всю|весь) )?" + any + ")*");
        String counted = "(?:(?:" + AMOUNT + ") )?" + any + "(?: (?:" + AMOUNT + "))?";
        amounts = Pattern.compile(" (?:и )?(?:еще )?" + counted + "(?: (?:и )?" + counted + ")* ");
        // «Не» beside a thing: before it, with at most its verb between («не вздумай плавить»), or right after it, with nothing else it could speak of.
        String verbs = orders + "|" + infinitives;
        String listed = "(?:(?:все|всю|весь) )?(?:(?:" + AMOUNT + ") )?" + any;
        String list = listed + "(?: (?:" + AMOUNT + "))?(?: и " + listed + ")*";
        denial = word("(?:не|кроме|без|оставь) (?:(?:надо|нужно) )?(?:(?:(?:\\p{L}+ )?(?:" + infinitives + ")|трогай|трожь|бери|" + verbs + "|" + banned + ") )?" + list
                + "|" + list + "(?: (?:" + verbs + "))?(?= (?:не(?: (?:надо|нужно|трогай|трожь|" + verbs + "|" + banned + "))?|оставь)(?! " + listed + ") )");
        last = Pattern.compile("(?<= )(?:все|всю|весь) " + any + " $");
        // Said for weight, they change neither what nor how much.
        emphasis = word("без " + any + " никак|" + any + " не жалко");
    }

    /** Both doubts of this class are our own words: they reach the player and no retry runs them. */
    static boolean answers(String text) { return text.startsWith(ASK) && text.contains(WAY) || text.equals(STOPPED); }

    /** The items to take whole, in the order said; empty when the phrase is not the closed form. */
    List<String> whole(String text, String name) {
        if (INTERJECTION.matcher(text.toLowerCase(Locale.ROOT)).find()) return List.of();
        String own = plain(name).strip(), words = plain(text).replaceAll("(?: ,)+ $", " ");
        if (!own.isEmpty()) words = words.replaceFirst("^ " + Pattern.quote(own) + " ", " ").replaceFirst(" " + Pattern.quote(own) + " $", " ");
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
        words = spaced(FILLER.matcher(BUT.matcher(words).replaceAll(",")).replaceAll(""));
        boolean modal = MODAL.matcher(words).find();
        words = (modal ? infinitive : order).matcher(MODAL.matcher(words).replaceAll("")).replaceAll("!");
        words = AND.matcher(ALL.matcher(words).replaceAll("*")).replaceAll("&").replace(" ", "").replaceAll(",+", ",").replaceAll("^,|,$", "");
        // «…и», «…и всё»: the order is not finished, or «всё» is of something unnamed.
        if (words.endsWith("&") || words.endsWith("&*")) return null;
        Set<Thing> left = new LinkedHashSet<>();
        for (var found = EXCEPTION.matcher(words); found.find(); found = EXCEPTION.matcher(words)) {
            found.group().chars().filter(Character::isUpperCase).forEach(letter -> left.add(things.get(letter - 'A')));
            words = words.substring(0, found.start()) + words.substring(found.end());
        }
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
        String all = plain(text).replace(" ,", "");
        boolean banned = ban.matcher(all).find();
        if (steps.isEmpty() || !banned && !ALL.matcher(all).find()) return decoded;
        // Unread: named outside what was understood. Denied: with «не» beside it. Forbidden: what the bans speak of.
        Set<Thing> unread = new LinkedHashSet<>(), denied = new LinkedHashSet<>(), forbidden = new LinkedHashSet<>();
        boolean otherPart = false, noObject = false;
        for (String clause : text.split("[,.!?;:()—]|\\s-\\s|(?U)\\b(?:а|но)\\b")) {
            String words = plain(clause), rest = words;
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
            rest = spaced(FILLER.matcher(emphasis.matcher(LIMIT.matcher(rest).replaceAll("")).replaceAll("")).replaceAll(""));
            Set<Thing> beside = new LinkedHashSet<>();
            for (var found = denial.matcher(rest); found.find(); )
                for (int i = 0; i < things.size(); i++)
                    if (said.get(i).matcher(rest).region(found.start(), found.end()).useTransparentBounds(true).find()) beside.add(things.get(i));
            denied.addAll(beside);
            forbidden.addAll(beside);
            if (ban.matcher(words).find()) {
                noObject |= NO_OBJECT.matcher(spaced(FILLER.matcher(ban.matcher(words).replaceAll("")).replaceAll(""))).matches();
                for (int i = 0; i < things.size(); i++)
                    if (beside.isEmpty() && said.get(i).matcher(words).find()) forbidden.add(things.get(i));
            } else {
                otherPart |= spaced(FILLER.matcher(words).replaceAll("")).strip().contains(" ");
            }
            boolean negated = rest.matches(".* (?:не|кроме|без|оставь) .*");
            if (!negated) rest = spaced(wanted.matcher(rest).replaceAll(""));
            if (!negated && asPlanned(rest, steps)) rest = "";
            for (int i = 0; i < things.size(); i++) if (said.get(i).matcher(rest).find()) unread.add(things.get(i));
        }
        if (banned && !ordered.matcher(all).find()) {
            // A ban that names nothing known drops everything when it has no object at all («добудь железо, но не плавь») or nothing
            // else is said; «не жги уголь, закинь железо» is a side remark.
            boolean whole = forbidden.isEmpty() && (noObject || !otherPart);
            var kept = decoded.actions().stream()
                    .filter(step -> !step.type().equals(type) || !whole && forbidden.stream().noneMatch(thing -> covers(thing, step))).toList();
            if (kept.equals(decoded.actions())) return decoded;
            return new CompanionReply(kept.isEmpty() ? STOPPED : CompanionDialogue.acknowledge(kept, decoded.repeat()), kept, decoded.repeat());
        }
        Thing doubted = unread.stream().filter(thing -> steps.stream().anyMatch(step -> covers(thing, step))
                && (denied.contains(thing) || !steps.stream().allMatch(step -> covers(thing, step)))).findFirst().orElse(null);
        if (doubted == null) return decoded;
        // The way out goes round the thing in doubt when the plan has another one.
        Thing way = things.stream().filter(thing -> !unread.contains(thing) && !thing.items().isEmpty()
                && steps.stream().anyMatch(step -> covers(thing, step))).findFirst().orElse(doubted);
        return new CompanionReply(ASK + doubted.about() + ". " + WAY + way.all() + "» или «" + doubted.some() + "».", List.of());
    }

    /**
     * «…золото железо не трогай»: a «не трогай», «оставь» with no thing after it holds the things before it, unless «всё» stands
     * before the last of them, so the start that ends with it is not the order.
     */
    private boolean holdsBack(String head, String tail) {
        String after = spaced(FILLER.matcher(tail).replaceAll(""));
        var held = holds.matcher(after);
        return held.find() && said.stream().noneMatch(thing -> thing.matcher(after).find(held.end() - 1))
                && !last.matcher(spaced(FILLER.matcher(head).replaceAll(""))).find();
    }

    /** «И 5 золота», «золота 5», «и железо»: a plain list whose amounts the plan has kept to is understood too. */
    private boolean asPlanned(String rest, List<PlannedAction> steps) {
        if (!amounts.matcher(rest).matches() || !rest.startsWith(" и ") && !rest.matches(".* (?:" + AMOUNT + ") .*")) return false;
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
        if (amount.startsWith("пар")) return count == 2;
        return Character.isDigit(amount.charAt(0)) ? String.valueOf(count).equals(amount) : count > 0;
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
