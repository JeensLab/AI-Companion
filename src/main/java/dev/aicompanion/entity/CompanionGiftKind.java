package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.Set;

/**
 * «Кирку», «дерево», «любой предмет»: the kinds a hand-over is ordered by besides an item id and «all». The client reads the word
 * (CompanionGiveOrder), the thing itself is chosen here, out of what he carries when he throws.
 */
public final class CompanionGiftKind {
    private static final String[][] WORDS = {{"кирка", "pickaxe"}, {"топор", "axe"}, {"меч", "sword"}, {"лопата", "shovel"}, {"мотыга", "hoe"}, {"тяпка", "hoe"},
            {"шлем", "helmet"}, {"нагрудник", "chestplate"}, {"поножи", "leggings"}, {"штаны", "leggings"}, {"ботинки", "boots"}, {"сапоги", "boots"},
            {"дерево", "logs"}, {"бревно", "logs"}, {"дрова", "logs"}, {"древесина", "logs"}, {"камень", "stone"}, {"доски", "planks"}, {"глина", "clay"},
            {"уголь", "coal"}};
    private static final Set<String> FOOD = Set.of("еда", "еды", "еду", "поесть", "покушать", "пожрать", "кушать");
    private static final Set<String> SPARE = Set.of("предмет", "вещь", "что-нибудь", "что нибудь", "что угодно");
    /** The kinds that are no tool or armour: the forms of those are CompanionGrinding's. */
    private static final Map<String, CompanionItemWords.Forms> FORMS = Map.of(
            "logs", new CompanionItemWords.Forms("дерево", "дерево", "дерева"), "stone", new CompanionItemWords.Forms("камень", "камень", "камня"),
            "planks", new CompanionItemWords.Forms("доски", "доски", "досок"), "clay", new CompanionItemWords.Forms("глина", "глину", "глины"),
            "coal", new CompanionItemWords.Forms("уголь", "уголь", "угля"), CompanionPotion.HEALING.gift(), potion("лечения"),
            CompanionPotion.FIRE_RESISTANCE.gift(), potion("огнестойкости"), CompanionPotion.STRENGTH.gift(), potion("силы"), "food", new CompanionItemWords.Forms("еда", "еду", "нормальной еды"),
            "spare", new CompanionItemWords.Forms("что-нибудь ненужное", "что-нибудь ненужное", "лишнего"));

    private CompanionGiftKind() { }

    private static CompanionItemWords.Forms potion(String of) { return new CompanionItemWords.Forms("зелье " + of, "зелье " + of, "зелья " + of); }

    /** The kind the words name («кирку», «что-нибудь поесть»), or null. */
    public static String named(String words) {
        if (FOOD.contains(words.replaceFirst("^что[- ]нибудь ", ""))) return "food";
        if (SPARE.contains(words)) return "spare";
        // Potions are one item: the kind is named by its effect («зелье лечения»).
        for (CompanionPotion potion : CompanionPotion.values())
            if (words.matches("(?:зелье|зелья|зелий) " + potion.genitive())) return potion.gift();
        for (String[] word : WORDS) if (CompanionItemLookup.sameWord(words, word[0])) return word[1];
        return null;
    }

    /** What a hand-over may be asked for. */
    static boolean accepts(String item) {
        if ("all".equals(item) || FORMS.containsKey(item) || CompanionGrinding.KINDS.contains(item)) return true;
        ResourceLocation id = ResourceLocation.tryParse(item);
        return id != null && BuiltInRegistries.ITEM.containsKey(id);
    }

    static boolean matches(CompanionEntity c, ItemStack stack, String kind) {
        return switch (kind) {
            case "logs" -> stack.is(ItemTags.LOGS);
            case "food" -> CompanionEating.safeFood(stack);
            case "stone" -> stack.is(ItemTags.STONE_TOOL_MATERIALS) || stack.is(Items.STONE);
            case "planks" -> stack.is(ItemTags.PLANKS);
            case "clay" -> stack.is(Items.CLAY) || stack.is(Items.CLAY_BALL);
            case "coal" -> stack.is(ItemTags.COALS);
            case "spare" -> junk(stack);
            default -> CompanionPotion.byGift(kind) != null ? CompanionPotion.byGift(kind).matches(stack) : CompanionGrinding.matches(c, stack, kind);
        };
    }

    /** What is worth nothing to him: not a tool (his wooden and stone ones are cheap too), not what he eats, lights or shoots with. */
    private static boolean junk(ItemStack stack) {
        return CompanionBelongings.worth(stack) == 0 && !stack.isDamageableItem() && !CompanionEating.safeFood(stack)
                && !stack.is(ItemTags.COALS) && !stack.is(ItemTags.ARROWS) && !stack.is(Items.TORCH);
    }

    /** «кирку», «дерево» for the plan in words; null for what has an item's own name. */
    public static String accusative(String item) {
        CompanionItemWords.Forms forms = FORMS.get(item);
        if (forms != null) return forms.accusative();
        return CompanionGrinding.KINDS.contains(item) ? CompanionGrinding.words(item).accusative() : null;
    }

    /** The answer when the thing is on him: worn, it is taken off only by the player's «сними …», which lays it in the bag. */
    static String worn(EquipmentSlot at) {
        String piece = switch (at) { case HEAD -> "шлем"; case CHEST -> "нагрудник"; case LEGS -> "поножи"; default -> "ботинки"; };
        return "Это надето на мне, с себя не отдаю. Скажи «сними " + piece + "» и повтори.";
    }

    /** The answer of a hand-over that has nothing to give. */
    static String none(String item) {
        if ("spare".equals(item)) return "Лишнего у меня нет.";
        String of = (FORMS.containsKey(item) ? FORMS.get(item) : CompanionGrinding.words(item)).genitive();
        // A thing with no forms of its own keeps its name as it is.
        return "У меня нет " + (of.startsWith("«") ? "предмета " : "") + of + ".";
    }
}
