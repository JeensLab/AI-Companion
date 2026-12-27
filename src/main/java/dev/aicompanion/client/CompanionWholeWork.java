package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * «Всё» and a ban are taken only from a phrase of a closed form with every word of it understood: no other word is read, so any
 * other phrase goes as it did. The phrase is its parts between stops, «а», «но», «только», «кроме», each written in signs: a capital
 * for a thing, «*» for «всё», «!» for the order, «&» for «и». ORDER: {@code ORDER ALL THING (and ALL? THING)*} in one of five word
 * orders, then exceptions, each a part of its own. A list goes on over commas only, and a part with no order or exception in it
 * stands as said, with no filler. BAN: «не VERB [N] X», «X не VERB», nothing else, with no comma or sentence end but before the
 * number. The caller gives the verbs, the things, the fillers and the line.
 */
final class CompanionWholeWork {
    /** {@code named}: the ways it is said. {@code planned}: the items of a plan's step a ban of it covers. {@code items}: what «всё» of it takes. */
    record Thing(String named, String planned, List<String> items) { }

    private static final String LIST = "\\*?[A-Z](?:[&,]\\*?[A-Z])*";
    private static final Pattern ORDER = Pattern.compile("!,{0,2}\\*L|!L\\*|\\*L!|L\\*!|L!\\*".replace("L", "[A-Z](?:[&,]\\*?[A-Z])*"));
    /** «Кроме X», «X не трогай», «X оставь», «X не надо», «не трогай X», «не VERB [N] X». */
    private static final Pattern EXCEPTION = Pattern.compile("%*(?:\\^L|L[-=]|-L|~#?L)".replace("L", LIST));
    /** Its list goes on over «и» only: «уголь не копай» after «всё железо,» or another sentence may forbid the coal alone. */
    private static final Pattern BAN = Pattern.compile("~(?:(?:,?#)?L)?|L~".replace("L", "\\*?[A-Z](?:&\\*?[A-Z])*"));
    /** Brackets, quotes, a colon, a dash on its own: they change how a phrase reads, so it is not this form. */
    private static final Pattern SIGNS = Pattern.compile("[^\\p{L}\\p{N}\\s,.!?;-]|(?<!\\p{L})-|-(?!\\p{L})");
    private static final Pattern BREAKS = Pattern.compile("(?<![\\p{L}\\p{N}])(?<!(?:а|но) )(?=(?:а|но|только|кроме)(?![\\p{L}\\p{N}]))");
    private static final Pattern DONT_TOUCH = word("не (?:трогай|трожь)"), LEAVE = word("оставь(?: на потом| пока)?|не надо");
    private static final Pattern BUT = word("а|но|только"), EXCEPT = word("кроме"), ALL = word("все|всю|весь"), AND = word("и");
    private static final Pattern NUMBER = word("\\d+|пару|стак\\p{L}*|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять");
    private static final Pattern NEED = word("надо|нужно");
    /** After these the order is an infinitive: «можешь сплавить», «надо бы переплавить». */
    private static final Pattern MODAL = word("(?:мне |ты )?(?:можешь|сможешь|(?:не )?мог бы|(?<!не )(?:надо|нужно)(?: бы)?)(?: ты)?(?: мне| нам)?");
    /** A filler between them does not bring «всё» to its thing; «всё моё железо» does. */
    private static final Pattern APART = Pattern.compile(" \\* (?!(?:свое|наше|мое|свою|нашу|мою) [A-Z] )\\p{Ll}[^A-Z!*]* [A-Z] | [A-Z] \\p{Ll}[^A-Z!*]* \\* ");
    /** «Моё» only right before its thing, «давай» right before the order, «мне» right after it: anywhere else they give or keep. */
    private static final Pattern MY = Pattern.compile("(?<= )(?:свое|наше|мое|свою|нашу|мою) (?=[A-Z] )");
    private static final Pattern URGE = Pattern.compile("(?<= )давай(?:те)? (?=(?:\\$ )?! )"), TO_ME = Pattern.compile("(?<=! )(?:мне|нам) ");

    private final Pattern orders, infinitives, ban, fillers, polite;
    private final String stopped;
    private final List<Thing> things;
    private final List<Pattern> said;

    /**
     * {@code orders} and {@code infinitives}: the verbs of this work; {@code banned}: what «не» before forbids it. {@code fillers}
     * change neither what nor how much of an order, {@code polite}: the ones that leave a ban as it is. {@code stopped}: the line
     * when a ban leaves nothing of the plan.
     */
    CompanionWholeWork(String orders, String infinitives, String banned, String fillers, String polite, String stopped, List<Thing> things) {
        this.orders = word(orders);
        this.infinitives = word(infinitives);
        ban = word("не (?:" + banned + "|(?:надо|нужно) (?:" + infinitives + "))");
        this.fillers = word(fillers);
        this.polite = word(polite);
        this.stopped = stopped;
        this.things = things;
        said = things.stream().map(thing -> word(thing.named())).toList();
    }

    /** The line of a ban is our own: it reaches the player and no retry runs the plan. */
    boolean answers(String text) { return stopped.equals(text); }

    /** The items to take whole, in the order said; empty when the phrase is not the closed form of an order. */
    List<String> whole(String text, String name) {
        String lower = lower(text), words = " " + lower.replaceAll("[^\\p{L}]+", " ") + " ";
        // «Надо сплавить всё железо?» asks whether to.
        if (lower.contains("?") && NEED.matcher(words).find()) return List.of();
        List<String> parts = read(lower, MODAL.matcher(words).find(), fillers, name);
        if (parts == null) return List.of();
        int first = 0;
        while (first < parts.size() && !EXCEPTION.matcher(parts.get(first)).matches()) first++;
        // An empty part breaks a list; at its ends it is only a filler or his name.
        String order = String.join(",", parts.subList(0, first)).replaceAll("^,+|,+$", "");
        List<String> left = parts.subList(first, parts.size()).stream().filter(part -> !part.isEmpty()).toList();
        if (!ORDER.matcher(order).matches() || !left.stream().allMatch(part -> EXCEPTION.matcher(part).matches())) return List.of();
        // «Всё железо, золото, медь не трогай»: the gold may be of either.
        if (!left.isEmpty() && !order.substring(order.lastIndexOf(',') + 1).matches(".*[!*].*")) return List.of();
        List<Thing> ordered = things(order).distinct().toList();
        // «Всю руду, железо»: all of them and one of them in a list is not clear.
        if (ordered.size() > 1 && ordered.stream().anyMatch(thing -> thing.items().size() > 1)) return List.of();
        List<String> items = new ArrayList<>(ordered.stream().flatMap(thing -> thing.items().stream()).distinct().toList());
        things(String.join(",", left)).forEach(thing -> items.removeAll(thing.items()));
        return List.copyOf(items);
    }

    /** The plan without the steps of this work a ban covers, all of them when it names nothing; any other phrase keeps the plan. */
    CompanionReply ban(String text, CompanionReply decoded, String type) {
        List<String> parts = read(lower(text), false, polite, "");
        String said = parts == null ? "" : String.join(",", parts).replaceAll("^,+|,+$", "");
        if (text.contains("?") || !BAN.matcher(said).matches()) return decoded;
        List<Thing> named = things(said).toList();
        var kept = decoded.actions().stream().filter(step -> !step.type().equals(type) || !named.isEmpty()
                && named.stream().noneMatch(thing -> step.item().replace("minecraft:", "").matches(thing.planned()))).toList();
        if (kept.size() == decoded.actions().size()) return decoded;
        return new CompanionReply(kept.isEmpty() ? stopped : CompanionDialogue.acknowledge(kept, decoded.repeat()), kept, decoded.repeat());
    }

    /** The parts of the phrase in signs, an empty one for a sentence's end or fillers alone; null when a word or a sign is not known. */
    private List<String> read(String lower, boolean modal, Pattern filler, String name) {
        if (SIGNS.matcher(lower).find()) return null;
        List<String> parts = new ArrayList<>();
        String own = " " + lower(name).strip() + " ";
        String[] pieces = BREAKS.matcher(lower.replace('-', ' ')).replaceAll(", ").split("(?<=[,.!?;])");
        for (int at = 0; at < pieces.length; at++) {
            String words = " " + pieces[at].replaceAll("[,.!?;\\s]+", " ").strip() + " ";
            // His name at either end of the phrase calls him.
            if (!own.isBlank() && at == 0) words = words.replaceFirst("^" + Pattern.quote(own), " ");
            if (!own.isBlank() && at == pieces.length - 1) words = words.replaceFirst(Pattern.quote(own) + "$", " ");
            // «А теперь …»: nothing is excepted at the very start. «Только» stays, it narrows.
            if (parts.stream().allMatch(String::isEmpty)) words = words.replaceFirst("^ (?:а|но) ", " ");
            words = LEAVE.matcher(DONT_TOUCH.matcher(ban.matcher(words).replaceAll("~")).replaceAll("-")).replaceAll("=");
            words = modal ? infinitives.matcher(MODAL.matcher(words).replaceAll("\\$")).replaceAll("!") : orders.matcher(words).replaceAll("!");
            words = EXCEPT.matcher(BUT.matcher(words).replaceAll("%")).replaceAll("^");
            for (int i = 0; i < things.size(); i++) words = said.get(i).matcher(words).replaceAll(String.valueOf((char) ('A' + i)));
            words = NUMBER.matcher(AND.matcher(ALL.matcher(words).replaceAll("*")).replaceAll("&")).replaceAll("#").replaceAll(" +", " ");
            if (APART.matcher(words).find()) return null;
            String kept = filler.matcher(words).replaceAll("").replaceAll(" +", " ");
            kept = TO_ME.matcher(URGE.matcher(MY.matcher(kept).replaceAll("")).replaceAll("")).replaceAll("");
            String signs = kept.replace(" ", "");
            // «Нужно», «можешь» («$») are dropped only at the start of an order or an exception and beside its verb or «не»:
            // said of a thing («золото нужно мне», «нужно мне золото») they keep it.
            if (signs.matches(".*[!^~=-].*") || !signs.matches(".*[A-Z].*")) signs = signs.replaceAll("^(%*)\\$|(?<=[!~])\\$|\\$(?=[!~])", "$1");
            if (!signs.matches("[A-Z!*&#^%~=-]*")) return null;
            // «…, медь ладно», «…, моё золото»: a thing with a word beside it and no order or exception is not one of the list.
            if (!kept.equals(words) && signs.matches(".*[A-Z].*") && !signs.matches(".*[!^~=-].*")) return null;
            // «Всё железо, а золото?» asks about a thing with no order for it.
            if (pieces[at].endsWith("?") && signs.matches(".*[A-Z].*") && !signs.contains("!")) return null;
            parts.add(signs);
            if (at + 1 < pieces.length && !pieces[at].endsWith(",")) parts.add("");
        }
        return parts;
    }

    private Stream<Thing> things(String signs) {
        return signs.chars().filter(Character::isUpperCase).mapToObj(letter -> things.get(letter - 'A'));
    }

    private static Pattern word(String alternatives) { return Pattern.compile("(?<= )(?:" + alternatives + ")(?= )"); }

    private static String lower(String text) { return text.toLowerCase(Locale.ROOT).replace('ё', 'е').replace('\u00a0', ' '); }
}
