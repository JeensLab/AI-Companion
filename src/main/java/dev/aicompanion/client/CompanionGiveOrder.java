package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionGiftKind;
import dev.aicompanion.entity.CompanionItemLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * «Дай мне кирку», «брось дерево», «кинь 4 бревна»: a thing he carries is thrown to the player without the model (stream 20.12:
 * a small local model answered «вот тебе кирка» and threw nothing). The whole phrase is the order: with one word too many
 * («дай кирку, если найдёшь», «дай Васе кирку») it is the model's.
 */
final class CompanionGiveOrder {
    private static final String GIVE = "(?:дай|отдай|передай|подай|верни|брось|кинь|скинь|подкинь|подбрось)(?:те)?(?:[- ]?ка)?";
    /** Group 1: the thing after the verb; 2: before it («кирку дай»); 3: after «выбрось», which is for him only with «мне». */
    private static final Pattern ORDER = Pattern.compile("(?U)^(?:а[, ]+)?(?:"
            + "(?:ты )?(?:(?:мне )?" + GIVE + "|(?:можешь|сможешь)(?: ты)?(?: мне)?(?: под ноги)? (?:дать|отдать|передать|подать|бросить|кинуть|скинуть)"
            + "|дашь|отдашь|кинешь|бросишь|скинешь|можно мне) (.+)"
            + "|(.+?) " + GIVE + "(?: мне)?"
            + "|(?:мне )?(?:выкинь|выбрось) (.+))$");
    private static final Pattern POLITE = Pattern.compile("(?U)[,\\s]*\\b(?:пожалуйста|плиз|пж|спасибо)\\b[,\\s]*");
    private static final Pattern TO_PLAYER = Pattern.compile("(?U)\\b(?:мне|под ноги)\\b");
    /** Words that change nothing in the order. «Мой» is not one: it asks for the player's own thing. */
    private static final Pattern FILLER = Pattern.compile("(?U)\\b(?:мне|нам|под ноги|сюда|еще|уже|немного|чуть[- ]?чуть|штук[иу]?|(?:тво|сво)(?:й|ю|я|е|и)"
            + "|люб(?:ой|ую|ое|ые)|как(?:ой|ую|ое|ие)[- ]?нибудь|лишн\\p{L}*|запасн\\p{L}*)\\b");
    private static final Pattern EVERY = Pattern.compile("(?U)\\b(?:все|всю|весь)\\b");
    private static final Pattern NOUN = Pattern.compile("(?U)\\p{L}+(?:[ -]\\p{L}+)*");
    /** «Кинь снежком», «дай мечом»: what to throw or hit with, not what is asked for. A «шлем» only looks like it. */
    private static final Pattern WITH = Pattern.compile("(?U)\\b(?!шлем\\b)\\p{L}+(?:ом|ем|ами|ями)\\b|\\p{L}+(?:ой|ою|ью)$");
    /** A rod thrown to nobody in particular is cast, and an eye of ender shows the way to the stronghold. */
    private static final Pattern CAST = Pattern.compile("(?U)\\b(?:кинь|брось|кинуть|бросить|кинешь|бросишь)(?:те)?\\b");
    /** «Факел», «палку», «жареную курицу»: one of them was asked for. */
    private static final Pattern ONE = Pattern.compile("(?U)[ую]\\b");
    /** An adjective of a thing's name, and a main word that is a name of many («доски», «прутья», «семена»). */
    private static final Pattern LIKE = Pattern.compile("(?U)(?:[ыи]й|ой|[ая]я|[оеы]е|ие|[иы]йся|[ая]яся|ееся|иеся)$"), OF_MANY = Pattern.compile("(?U)(?:[ыи]|ья|семена)$");
    /** Poured or counted by the handful: «дай землю», «дай стекло» is no one block. */
    private static final Set<Item> BY_THE_HANDFUL = Set.of(Items.DIRT, Items.SAND, Items.RED_SAND, Items.GRAVEL, Items.STONE, Items.GLASS,
            Items.GUNPOWDER, Items.SUGAR, Items.LEATHER, Items.PAPER, Items.REDSTONE, Items.WHEAT);
    private static final Set<String> HANDFUL_KINDS = Set.of("logs", "stone", "planks", "clay", "coal");
    private static final int MOST = 64;
    /** He heals himself with food: what is not counted out stays with him. */
    private static final int MOST_FOOD = 8;

    private CompanionGiveOrder() { }

    /** "companion work give_items N what": an item id or a kind of {@link CompanionGiftKind}; N = 0 is all of it. Null for the model. */
    static String route(String text, String companionName, Function<Item, String> names) {
        String value = CompanionWorkCommands.plain(text.replaceAll("[?!.\\s]+$", ""), companionName);
        value = squeezed(POLITE.matcher(value).replaceAll(" ")).replaceFirst("[,\\s]+а$", "");
        var order = ORDER.matcher(value);
        if (!order.matches() || order.group(3) != null && !TO_PLAYER.matcher(value).find()) return null;
        String thing = order.group(1) != null ? order.group(1) : order.group(2) != null ? order.group(2) : order.group(3);
        String wanted = squeezed(FILLER.matcher(thing).replaceAll(" "));
        boolean every = EVERY.matcher(wanted).find();
        String rest = squeezed(EVERY.matcher(wanted).replaceAll(" "));
        var said = CompanionNumbers.parse(rest);
        boolean counted = !said.rest().equals(rest);
        boolean many = said.count() == CompanionNumbers.AS_MANY || said.count() == CompanionNumbers.MORE;
        // A «0», a number over a stack, two numbers, «все пять»: the model's.
        if (said.count() == CompanionNumbers.UNCLEAR || counted && (every || !many && (said.count() < 1 || said.count() > MOST))) return null;
        String noun = CompanionCraftOrder.furnace(said.rest());
        if (!NOUN.matcher(noun).matches() || CompanionCraftOrder.OTHER_SENSE.contains(noun)) return null;
        String kind = CompanionGiftKind.named(noun);
        Item item = kind == null ? only(noun, names) : null;
        if (kind == null && item == null || thrownWith(noun, item, names)) return null;
        // «Верни кирку» is the one the player lent him, not any of his: only the talk knows which. «Верни алмазную кирку» names it.
        if (kind != null && value.contains("верни")) return null;
        if ((item == Items.FISHING_ROD || item == Items.ENDER_EYE) && CAST.matcher(value).find() && !TO_PLAYER.matcher(value).find()) return null;
        boolean food = item == null ? kind.equals("food") : new ItemStack(item).has(DataComponents.FOOD);
        int count = every ? 0 : many ? (food ? MOST_FOOD : MOST)
                : !counted ? unsaid(noun, kind, item, food, names)
                : CompanionCraftOrder.PAIR.matcher(rest).find() && wornInPairs(kind, item) ? 1 : said.count();
        return "companion work give_items " + count + " " + (item == null ? kind : BuiltInRegistries.ITEM.getKey(item));
    }

    /** An instrumental form that the thing's own name does not hold as it is («тотем», «незеритовый лом» only look like it). */
    private static boolean thrownWith(String noun, Item item, Function<Item, String> names) {
        List<String> own = item == null ? List.of() : words(names.apply(item));
        return WITH.matcher(noun).results().anyMatch(word -> !own.contains(word.group()));
    }

    private static List<String> words(String name) {
        return java.util.Arrays.stream(name.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').split("[ -]")).toList();
    }

    private static String squeezed(String text) { return text.replaceAll("\\s+", " ").trim(); }

    /** The one thing of the game the words name, or null. The game says «поножи» and «ботинки», its leather ones «штаны». */
    private static Item only(String noun, Function<Item, String> names) {
        List<Item> found = CompanionItemLookup.exactly(noun, names);
        if (found.isEmpty()) found = CompanionItemLookup.exactly(noun.replaceAll("(?U)\\bштан\\p{L}*", "поножи").replaceAll("(?U)\\bсапог\\p{L}*", "ботинки"), names);
        return found.size() == 1 ? found.getFirst() : null;
    }

    /** How many with no number said. */
    private static int unsaid(String noun, String kind, Item item, boolean food, Function<Item, String> names) {
        int most = food ? MOST_FOOD : MOST;
        if (item == null) return food || HANDFUL_KINDS.contains(kind) && !noun.matches("бревно|доску") ? most : 1;
        ItemStack one = new ItemStack(item);
        // «Часы» have no singular.
        if (one.getMaxStackSize() == 1 || item == Items.CLOCK) return 1;
        if (BY_THE_HANDFUL.contains(item) || one.is(ItemTags.COALS) || one.is(ItemTags.STONE_TOOL_MATERIALS)) return most;
        // The main word of its name said as the name has it, whatever form and place the others take: «слиток золота», «жемчуг эндера». «Кирпичи» is a name too, but of many.
        String main = mainWord(names.apply(item));
        return ONE.matcher(noun).find() || words(noun).contains(main) && !OF_MANY.matcher(main).find() ? 1 : most;
    }

    /** What the thing is, without what it is like: «слиток» of «Золотой слиток», «факел» of «Факел души», «жемчуг» of «Эндер-жемчуг». */
    private static String mainWord(String name) {
        String[] all = name.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').split(" ");
        String main = java.util.Arrays.stream(all).filter(word -> !LIKE.matcher(word).find()).findFirst().orElse(all[all.length - 1]);
        return main.substring(main.lastIndexOf('-') + 1);
    }

    /** «Пару ботинок» is one item of the game, «пару факелов» two. */
    private static boolean wornInPairs(String kind, Item item) {
        if (item == null) return kind.equals("boots") || kind.equals("leggings");
        ItemStack one = new ItemStack(item);
        return one.is(ItemTags.FOOT_ARMOR) || one.is(ItemTags.LEG_ARMOR) || one.is(Items.SHEARS);
    }
}
