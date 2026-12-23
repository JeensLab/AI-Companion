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
    private static final String AMOUNT = "\\d+|пару|парочку|немножко|немного|чуть";
    private static final String ASK = "Не понял, что с ", WAY = "Скажи одной фразой: «", STOPPED = "Новую плавку не начинаю. Если печи ещё заняты мной, скажи «стоп».";

    private final List<Thing> things;
    private final Pattern order, infinitive, ban, ordered, wanted, amounts, emphasis;
    private final List<Pattern> said;

    /** {@code orders} and {@code infinitives}: the verbs of this work; {@code banned}: what «не» before forbids it. */
    CompanionWholeWork(String orders, String infinitives, String banned, List<Thing> things) {
        this.things = things;
        order = word(orders);
        infinitive = word(infinitives);
        ban = word("не (?:(?:надо|нужно) )?(?:" + banned + ")");
        ordered = word("(?<!не )(?<!не надо )(?<!не нужно )(?:" + orders + "|" + infinitives + ")");
        said = things.stream().map(thing -> word(thing.named())).toList();
        String any = "(?:" + things.stream().map(Thing::named).collect(Collectors.joining("|")) + ")";
        // What he is to get, smelt or take first is what he wants, not a thing left out.
        wanted = word("(?:(?:все|всю|весь|потом|сначала|только|добудь|накопай|выкопай|наколи|достань|принеси|возьми|займись|" + orders + "|" + infinitives + ") )+"
                + "(?:(?:\\d+|стак\\p{L}*) )?" + any + "(?: (?:и )?(?:(?:все|всю|весь) )?" + any + ")*");
        String counted = "(?:(?:" + AMOUNT + ") )?" + any + "(?: (?:" + AMOUNT + "))?";
        amounts = Pattern.compile(" (?:и )?(?:еще )?" + counted + "(?: (?:и )?" + counted + ")* ");
        // Said for weight, they change neither what nor how much.
        emphasis = word("без " + any + " никак|" + any + " не жалко");
    }

    /** Both doubts of this class are our own words: they reach the player and no retry runs them. */
    static boolean answers(String text) { return text.startsWith(ASK) && text.contains(WAY) || text.equals(STOPPED); }

    /** The items to take whole, in the order said; empty when the phrase is not the closed form. */
    List<String> whole(String text, String name) {
        if (INTERJECTION.matcher(text.toLowerCase(Locale.ROOT)).find()) return List.of();
        String own = plain(name).strip(), words = plain(text);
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
        words = word("не трогай|не трожь|не надо|оставь").matcher(words).replaceAll("-");
        words = FILLER.matcher(words).replaceAll("").replaceAll(" +", " ");
        boolean modal = MODAL.matcher(words).find();
        words = (modal ? infinitive : order).matcher(MODAL.matcher(words).replaceAll("")).replaceAll("!");
        words = ALL.matcher(words).replaceAll("*").replaceAll(" +", " ");
        // «…и», «…и всё»: the order is not finished, or «всё» is of something unnamed.
        if (words.endsWith(" и ") || words.endsWith(" и * ")) return null;
        words = word("и").matcher(words).replaceAll("").replace(" ", "");
        Set<Thing> left = new LinkedHashSet<>();
        // «Кроме X»; «X не трогай» takes the things that no «всё» stands before.
        for (var except : List.of(Pattern.compile("\\^([A-Z]+)"), Pattern.compile("(?<!\\*)([A-Z]+)-"))) {
            var found = except.matcher(words);
            while (found.find()) found.group(1).chars().forEach(letter -> left.add(things.get(letter - 'A')));
            words = found.reset().replaceAll("");
        }
        if (!FORM.matcher(words).matches()) return null;
        return new Read(words.chars().filter(Character::isUpperCase).mapToObj(letter -> things.get(letter - 'A')).toList(), left);
    }

    /**
     * For a phrase the model planned: with «всё» or «не плавь» in it, a thing the plan works on that is named outside what was
     * understood is asked about, and nothing runs; a ban with no order beside it only drops those steps. Otherwise the plan stands.
     */
    CompanionReply doubt(String text, CompanionReply decoded, String type) {
        var steps = decoded.actions().stream().filter(step -> step.type().equals(type)).toList();
        String all = plain(text);
        boolean banned = ban.matcher(all).find();
        if (steps.isEmpty() || !banned && !ALL.matcher(all).find()) return decoded;
        Set<Thing> unread = new LinkedHashSet<>(), forbidden = new LinkedHashSet<>();
        for (String clause : text.split("[,.!?;:()—]|\\s-\\s|(?U)\\b(?:а|но)\\b")) {
            String words = plain(clause), rest = words;
            // The longest start of the clause that is the form is understood; what it leaves out stays named.
            for (int end = words.length() - 1; end > 0; end = words.lastIndexOf(' ', end - 1)) {
                Read read = read(words.substring(0, end + 1));
                if (read == null) continue;
                unread.addAll(read.left);
                rest = words.substring(end);
                break;
            }
            rest = emphasis.matcher(LIMIT.matcher(rest).replaceAll("")).replaceAll("").replaceAll(" +", " ");
            boolean negated = rest.matches(".* (?:не|кроме|без) .*");
            if (!negated) rest = wanted.matcher(rest).replaceAll("").replaceAll(" +", " ");
            if (!negated && asPlanned(rest, steps)) rest = "";
            for (int i = 0; i < things.size(); i++) {
                if (!said.get(i).matcher(rest).find()) continue;
                unread.add(things.get(i));
                if (negated) forbidden.add(things.get(i));
            }
        }
        if (banned && !ordered.matcher(all).find()) {
            var kept = decoded.actions().stream()
                    .filter(step -> !step.type().equals(type) || !forbidden.isEmpty() && forbidden.stream().noneMatch(thing -> covers(thing, step))).toList();
            if (kept.equals(decoded.actions())) return decoded;
            return new CompanionReply(kept.isEmpty() ? STOPPED : CompanionDialogue.acknowledge(kept, decoded.repeat()), kept, decoded.repeat());
        }
        Thing doubted = unread.stream().filter(thing -> steps.stream().anyMatch(step -> covers(thing, step))).findFirst().orElse(null);
        if (doubted == null) return decoded;
        // The way out goes round the thing in doubt when the plan has another one.
        Thing way = things.stream().filter(thing -> !unread.contains(thing) && !thing.items().isEmpty()
                && steps.stream().anyMatch(step -> covers(thing, step))).findFirst().orElse(doubted);
        return new CompanionReply(ASK + doubted.about() + ". " + WAY + way.all() + "» или «" + doubted.some() + "».", List.of());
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
        return " " + text.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}]+", " ").strip().replaceAll(" в (?:гладкий )?камень(?![^ ])", "") + " ";
    }
}
