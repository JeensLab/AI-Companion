package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionItemLookup;
import dev.aicompanion.entity.CompanionPickUp;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * «Подбери <X>»: take what of X already lies on the ground here — «подбери вон ту курицу плавающую» is that chicken
 * on the water, not a hunt. «Принеси» is another order: there the thing may be far away and is got and handed over.
 *
 * The word is resolved against the game's own registry ({@link CompanionItemLookup}), never against a list here: any
 * item of any mod answers to the name its lang file gives it in the player's language. A word the registry cannot
 * answer — «кура», «тухлое мясо» — is left to the model, which picks among the drops actually lying here: one small
 * request, only in that case ({@link #ask}, {@link #prompt}, {@link #chosen}).
 */
public final class CompanionPickUpCommands {
    private CompanionPickUpCommands() { }

    // The number parser also reports zero when no amount was given. Only the latter can default to a stack.
    private static final Pattern ZERO = Pattern.compile("(?U)(?<!\\d)0+(?!\\d)|\\b(?:ноль|нуль)\\b");
    private static final Pattern VERB = Pattern.compile("(?U)^(?:подбери|подберите|подобрать|подними|поднимите|поднять|подхвати)(?:-?ка)?\\b\\s*(.*)$");
    /** The same verb at the end: «жареная свининка в воде кусок подбери» is the same order as «подбери свининку». */
    private static final Pattern VERB_TAIL = Pattern.compile("(?U)^(.*?)\\s+(?:подбери|подберите|подобрать|подними|поднимите|поднять|подхвати)(?:-?ка)?\\s*$");
    /** «Собери» is a gathering order for everything but arrows: those already lie here. */
    private static final Pattern GATHER = Pattern.compile("(?U)^(?:собери|соберите|собрать)(?:-?ка)?\\b\\s*(.*)$");
    private static final Pattern GATHER_TAIL = Pattern.compile("(?U)^(.*?)\\s+(?:собери|соберите|собрать)(?:-?ка)?\\s*$");
    private static final Pattern ARROWS = Pattern.compile("(?U)стрел(?:а|ы|у)?");
    private static final Pattern OWN = Pattern.compile("(?U)\\b(?:свои|свою|мои|мою|наши)\\b");
    /** «Подними меня наверх» asks to be taken up, not for a thing on the ground: the phrase is the model's. */
    private static final Pattern MOVE = Pattern.compile("(?U)\\b(?:наверх|вверх|кверху|вниз)\\b");
    /** «Подбери из сундука камень» is a take order, not this one. */
    private static final Pattern CONTAINER = Pattern.compile("(?U).*\\b(из|в)\\b\\s+(сундук|бочк|печ|шкаф|воронк|раздатчик|контейнер)\\p{L}*.*");
    /** Words around the thing: «вон ту курицу плавающую», «мне», «рядом», «с земли». */
    private static final Pattern FILLER = Pattern.compile("(?U)\\b(вон|ту|тот|та|то|эту|этот|эти|лежащ\\p{L}*|лежат|лежит|лежал|лежали|плавающ\\p{L}*|мёртв\\p{L}*|дохл\\p{L}*"
            + "|мне|нам|себе|пожалуйста|с|со|в|на|земли|земле|полу|пол|вал\\p{L}*|рядом|поблизости|тут|здесь|котор\\p{L}*|что|и|а)\\b");

    /** Words that name everything lying around rather than one thing: «подбери всё», «подбери предметы». */
    private static final Set<String> ALL_WORDS = Set.of("все", "весь", "вся", "вещи", "вещь", "всякое", "предмет", "предметы", "предмета", "предметов");

    /** «Забери свои вещи», «сходи за своими вещами», «подбери своё»: what he dropped himself, wherever that is. The whole phrase, or it is not this order. */
    private static final Pattern OWN_THINGS = Pattern.compile("(?U)(?:(?:ну|давай|теперь|иди|сходи|пойди|сбегай|беги) )*(?:"
            + "(?:забери|подбери|подними|собери|верни)(?: себе| обратно| назад)?(?: все)? (?:свое(?: (?:добро|барахло|снаряжение))?|свой (?:шмот|лут)|свои (?:вещи|вещички|шмотки))"
            + "|(?:сходи|иди|пойди|сбегай|беги|вернись)(?: обратно| назад)? за (?:всеми )?свои(?:ми|м) (?:вещами|вещичками|шмотками|шмотом|лутом|добром|барахлом|снаряжением)"
            + ")(?: обратно| назад| пожалуйста)*");

    /** «…всё кроме лазурита», «…всё, но не лазурит и алмазы», «…всё, только не лазурит»: where the things to leave lying start. */
    private static final Pattern EXCEPT = Pattern.compile("(?U)(?:^|[\\s,]+)(?:кроме|но\\s+не|только\\s+не|за\\s+исключением)\\s+(.+)$");

    /** Words a «ещё» may carry around it: «ещё, пожалуйста», «ещё чуть-чуть», «ещё подбери всё». */
    private static final Pattern MORE_FILLER = Pattern.compile("(?U)\\b(пожалуйста|чуть-чуть|чуть|немного|давай|ну|раз|подбери|подберите|"
            + "все|весь|вся|всё|вещи|вещь|предмет|предметы|предмета|предметов)\\b");

    /** The pickup order for the phrase, or null when the registry cannot tell what it names. */
    public static PlannedAction parse(String text, String name) {
        return parse(text, name, CompanionClientNames.names());
    }

    /** The same, by the names the game shows (or a stand-in for the language in a test). */
    public static PlannedAction parse(String text, String name, Function<Item, String> names) {
        if (OWN_THINGS.matcher(plain(text, name)).matches()) return new PlannedAction("pick_up", 0, 64, CompanionPickUp.OWN_THINGS);
        String[] but = allBut(text, name);
        if (but != null) return allBut(but, name, names);
        Said said = said(text, name);
        if (said == null) return null;
        if (said.noun().isEmpty()) return all(said.count());
        String id = ARROWS.matcher(said.noun()).matches() ? "minecraft:arrow" : CompanionItemLookup.itemFor(said.noun(), names);
        // «Подбери все вещи в воде»: the all-word still names the whole ground when the rest names nothing.
        if (id == null) return said.all() ? all(said.count()) : null;
        return new PlannedAction("pick_up", 0, count(said.count()), id);
    }

    /**
     * «Подбери всё кроме лазурита и алмазов» as its two halves, «подбери всё» and the things to leave; null for any
     * other phrase. «Подбери камень, но не спеши» names a thing before the mark and stays the pickup it was.
     */
    private static String[] allBut(String text, String name) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        var except = EXCEPT.matcher(lower);
        if (!except.find()) return null;
        String head = lower.substring(0, except.start()), tail = except.group(1);
        // The verb last: «кроме лазурита всё подбери» is the same order.
        var last = VERB_TAIL.matcher(tail);
        if (head.isBlank() && last.matches()) { head = "подбери"; tail = withoutAllWords(last.group(1)); }
        Said said = said(head, name);
        return said != null && said.noun().isEmpty() ? new String[] {head, tail} : null;
    }

    /**
     * Every drop but the named ones. A word that names several things alike («кроме кирок») leaves them all. Null when a
     * word of the list is no item of the registry («…и отнеси в сундук» is a plan, «кроме фигнюшки» nothing known):
     * neither everything nor that thing is taken on a guess, the phrase is the model's.
     */
    private static PlannedAction allBut(String[] but, String name, Function<Item, String> names) {
        // Share names across exclusions only within this order. A missing name is also a lookup.
        var cache = new IdentityHashMap<Item, String>(BuiltInRegistries.ITEM.size());
        Function<Item, String> read = item -> {
            if (!cache.containsKey(item)) cache.put(item, names.apply(item));
            return cache.get(item);
        };
        Set<String> left = new java.util.LinkedHashSet<>();
        for (String part : but[1].replaceAll("[.!]+$", "").split("\\s*,\\s*|\\s+и\\s+|\\s+или\\s+")) {
            String noun = FILLER.matcher(part).replaceAll(" ").replaceAll("\\s+", " ").trim();
            if (noun.isEmpty()) continue;
            // For a single word resolve already checks whether the registry knows it.
            for (String word : noun.split(" ")) {
                if (isAll(word) || (!word.equals(noun) && CompanionItemLookup.itemFor(word, read) == null)) return null;
            }
            List<Item> named = CompanionItemLookup.resolve(noun, read);
            if (named.isEmpty() || named.size() > MAX_ALIKE) return null;
            for (Item item : named) left.add(BuiltInRegistries.ITEM.getKey(item).toString());
        }
        if (left.isEmpty()) return null;
        return new PlannedAction("pick_up", 0, count(said(but[0], name).count()), CompanionPickUp.ANY_ITEM + CompanionPickUp.EXCEPT + String.join(",", left));
    }

    /** More things alike under one word than this is no list to leave lying: the word is too wide for the registry to tell. */
    private static final int MAX_ALIKE = 16;

    /** What a «подбери» phrase names and how much, or null for a phrase that is no pickup at all. */
    public record Ask(String noun, int count) { }

    /**
     * The pickup phrase whose word the registry cannot name, or null when the phrase is no pickup or its word is
     * already resolved: then the model is asked which of the drops lying here the player meant.
     */
    public static Ask ask(String text, String name) {
        return ask(text, name, CompanionClientNames.names());
    }

    public static Ask ask(String text, String name, Function<Item, String> names) {
        Said said = said(text, name);
        if (said == null || said.noun().isEmpty() || said.all() || allBut(text, name) != null || ARROWS.matcher(said.noun()).matches()) return null;
        return CompanionItemLookup.itemFor(said.noun(), names) == null ? new Ask(said.noun(), count(said.count())) : null;
    }

    /** The one question put to the model: only the drops lying here, and nothing invented outside them. */
    public static String prompt(Ask ask, List<CompanionPickUp.Drop> drops) {
        StringBuilder list = new StringBuilder();
        for (CompanionPickUp.Drop drop : drops) {
            if (list.length() > 0) list.append("; ");
            list.append(drop.id()).append(" — ").append(drop.name()).append(" (").append(drop.count()).append(')');
        }
        return "Игрок сказал: «подбери " + ask.noun() + "». Рядом лежат: " + list + ". "
                + "Что из этого он имел в виду? Ответь только одним id из списка, без пояснений и без другого текста.";
    }

    /** «Курица (2), Гнилая плоть (1)»: what lies here, in the names the game shows the player. */
    static String lying(List<CompanionPickUp.Drop> drops) {
        return String.join(", ", drops.stream().map(drop -> drop.name() + " (" + drop.count() + ")").toList());
    }

    /** The action for the model's answer: only a drop of the list, or null when it named none of them or the step fails the plan codec. */
    public static PlannedAction chosen(Ask ask, List<CompanionPickUp.Drop> drops, String answer) {
        if (answer == null || answer.isBlank()) return null;
        String said = answer.toLowerCase(Locale.ROOT);
        // The answer is the id itself: an exact one wins, so «minecraft:coal_block» is not the coal it begins with.
        for (CompanionPickUp.Drop drop : drops) {
            if (said.trim().equals(drop.id().toLowerCase(Locale.ROOT))) return chosenStep(ask, drop);
        }
        // A sentence around the id: the longest id named wins, so «coal_block» beats the «coal» inside it.
        CompanionPickUp.Drop longest = null;
        for (CompanionPickUp.Drop drop : drops) {
            String id = drop.id().toLowerCase(Locale.ROOT);
            if (said.contains(id) && (longest == null || id.length() > longest.id().length())) longest = drop;
        }
        if (longest != null) return chosenStep(ask, longest);
        // A reply that names the thing instead of its id is still the thing lying on the ground: the longest name wins
        // for the same reason, «угольный блок» over «уголь».
        CompanionPickUp.Drop named = null;
        for (CompanionPickUp.Drop drop : drops) {
            String name = drop.name().toLowerCase(Locale.ROOT);
            if (!name.isBlank() && said.contains(name) && (named == null || name.length() > named.name().length())) named = drop;
        }
        return named == null ? null : chosenStep(ask, named);
    }

    /** The chosen drop as a one-step plan the codec reads like a model plan: no executable step is built from the reply text itself. */
    private static PlannedAction chosenStep(Ask ask, CompanionPickUp.Drop drop) {
        try {
            return CompanionPlanCodec.validateStep(new PlannedAction("pick_up", 0, ask.count(), drop.id()));
        } catch (IllegalStateException refused) {
            return null;
        }
    }

    /** The noun and the number of a pickup phrase, before the registry is asked what the noun is. */
    private record Said(String noun, int count, boolean all) { }

    private static Said said(String text, String name) {
        String value = plain(text, name);
        // Several things in one breath («подбери курицу и брёвна») are a plan, and plans are the model's.
        if (value.contains(" и ") || value.contains("потом") || value.contains("затем")) return null;
        if (ZERO.matcher(value).find() || MOVE.matcher(value).find()) return null;
        var said = CompanionNumbers.parse(value);
        if (said.count() == CompanionNumbers.UNCLEAR) return null;
        String bare = said.rest().replaceAll("\\s+", " ").trim();
        // The verb last is the same order: «жареная свининка в воде кусок подбери».
        String rest = after(bare, VERB, VERB_TAIL);
        boolean gather = rest == null;
        if (gather) rest = after(bare, GATHER, GATHER_TAIL);
        if (rest == null || gather && rest.isEmpty()) return null;
        // A bare «подбери» takes whatever lies around; «подбери из сундука камень» is a take order, not this one.
        if (rest.isEmpty()) return new Said("", said.count(), true);
        if (CONTAINER.matcher(rest).matches()) return null;
        String noun = FILLER.matcher(rest).replaceAll(" ").replaceAll("\\s+", " ").trim();
        // «Свои стрелы», «мои стрелы» are the arrows; no other word takes these in.
        String arrows = withoutAllWords(OWN.matcher(noun).replaceAll(" ").trim());
        if (ARROWS.matcher(arrows).matches()) return new Said(arrows, said.count(), false);
        if (gather) return null;
        // «Всё» names the whole ground; a noun after it («все алмазы») still names one thing.
        return new Said(withoutAllWords(noun), said.count(), hasAllWord(noun));
    }

    /** What stands beside the verb, first or last; null when the verb is not there. */
    private static String after(String phrase, Pattern first, Pattern last) {
        var verb = first.matcher(phrase);
        if (verb.matches()) return verb.group(1).trim();
        var tail = last.matcher(phrase);
        return tail.matches() ? tail.group(1).trim() : null;
    }

    private static boolean hasAllWord(String noun) {
        for (String word : noun.split(" ")) if (isAll(word)) return true;
        return false;
    }

    private static String withoutAllWords(String noun) {
        StringBuilder named = new StringBuilder();
        for (String word : noun.split(" ")) {
            if (word.isBlank() || isAll(word)) continue;
            if (named.length() > 0) named.append(' ');
            named.append(word);
        }
        return named.toString();
    }

    private static PlannedAction all(int count) {
        return new PlannedAction("pick_up", 0, count(count), CompanionPickUp.ANY_ITEM);
    }

    /** The number the player said, or 64 for «no number»: the route's own «all». */
    private static int count(int said) {
        return said > 0 ? Math.min(64, said) : 64;
    }

    private static boolean isAll(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        return ALL_WORDS.contains(w) || w.startsWith("предмет") || w.startsWith("вещ");
    }

    /** The pickup the player last had done: «ещё» right after it takes the rest of the same thing. */
    private static volatile String lastPickUp;

    /** «Ещё», «ещё, пожалуйста», «ещё чуть-чуть», «ещё подбери всё»: the last pickup again, taking the rest. */
    public static PlannedAction more(String text, String name) {
        String item = lastPickUp;
        if (item == null) return null;
        String value = MORE_FILLER.matcher(plain(text, name)).replaceAll(" ").replaceAll("\\s+", " ").trim();
        if (!value.matches("^(?:еще|ещё)$")) return null;
        return new PlannedAction("pick_up", 0, 64, item);
    }

    /** Keeps the meaning of a pickup just routed, so «ещё» repeats it rather than guessing another thing. */
    public static void remember(PlannedAction action) {
        if (action != null && action.item() != null && !action.item().isBlank()) lastPickUp = action.item();
    }

    /** A routed phrase that is no pickup ends the «ещё» window: the next «ещё» belongs to the model. */
    public static void forget() {
        lastPickUp = null;
    }

    /** A look at a part of a phrase, which no one has ordered yet: the «ещё» window stays as it was. */
    static <T> T keeping(java.util.function.Supplier<T> look) {
        String item = lastPickUp;
        try { return look.get(); } finally { lastPickUp = item; }
    }

    /**
     * The order to run when the model's plan for a «подбери» phrase was rejected: the pickup the phrase names, or every
     * drop lying around when it names nothing this order knows. Null for a phrase that is no pickup at all.
     */
    public static PlannedAction fallback(String text, String name) {
        PlannedAction parsed = parse(text, name);
        if (parsed != null || allBut(text, name) != null) return parsed;
        String value = plain(text, name);
        if (!VERB.matcher(value).matches() && !VERB_TAIL.matcher(value).matches()) return null;
        if (ZERO.matcher(value).find() || MOVE.matcher(value).find() || CONTAINER.matcher(value).matches()) return null;
        return all(64);
    }

    /** Lower case, ё as е, without his name in front, the commas out and the full stop or «!» at the end. */
    private static String plain(String text, String name) {
        String value = text.toLowerCase(Locale.ROOT).replace('ё', 'е').trim();
        if (name != null && !name.isBlank()) value = value.replaceFirst("^" + Pattern.quote(name.toLowerCase(Locale.ROOT).replace('ё', 'е')) + "[,! ]+", "");
        return value.replaceAll("[.!]+$", "").replace(',', ' ').replaceAll("\\s+", " ").trim();
    }
}
