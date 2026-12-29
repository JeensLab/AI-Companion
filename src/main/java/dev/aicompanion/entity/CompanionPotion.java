package dev.aicompanion.entity;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import java.util.List;

/**
 * The potions he brews (issue 83): water and nether wart make the awkward one, the effect's ingredient the rest. All potions share
 * one item and differ by their contents component, so they are told apart by it, never by the item.
 */
public enum CompanionPotion {
    HEALING("healing", "лечения", "сверкающий ломтик арбуза", Items.GLISTERING_MELON_SLICE, Potions.HEALING, List.of(Potions.HEALING, Potions.STRONG_HEALING)),
    FIRE_RESISTANCE("fire_resistance", "огнестойкости", "сгусток магмы", Items.MAGMA_CREAM, Potions.FIRE_RESISTANCE, List.of(Potions.FIRE_RESISTANCE, Potions.LONG_FIRE_RESISTANCE)),
    STRENGTH("strength", "силы", "огненный порошок", Items.BLAZE_POWDER, Potions.STRENGTH, List.of(Potions.STRENGTH, Potions.LONG_STRENGTH, Potions.STRONG_STRENGTH));

    /** One brew, three bottles: the most of one order. */
    public static final int MAX = 3;
    /** What a hand-over of a potion is ordered by: {@code potion:healing}, shaped as an id so that plans pass it as one. */
    private static final String GIFT = "potion:";
    static final String ONLY = "Пока умею варить только зелья лечения, огнестойкости и силы.";

    final String id, genitive, ingredientName;
    final Item ingredient;
    private final Holder<Potion> brewed;
    private final List<Holder<Potion>> alike;

    CompanionPotion(String id, String genitive, String ingredientName, Item ingredient, Holder<Potion> brewed, List<Holder<Potion>> alike) {
        this.id = id; this.genitive = genitive; this.ingredientName = ingredientName; this.ingredient = ingredient; this.brewed = brewed; this.alike = alike;
    }

    public String id() { return id; }
    public String genitive() { return genitive; }
    public String gift() { return GIFT + id; }
    /** {@link #gift} of the potion by its id, null for one he does not brew. */
    public static String giftOf(String id) { var potion = byId(id); return potion == null ? null : potion.gift(); }

    public static CompanionPotion byId(String id) {
        for (CompanionPotion potion : values()) if (potion.id.equals(id) || ("minecraft:" + potion.id).equals(id) || (GIFT + potion.id).equals(id)) return potion;
        return null;
    }

    public static CompanionPotion byGift(String kind) {
        for (CompanionPotion potion : values()) if (potion.gift().equals(kind)) return potion;
        return null;
    }

    static boolean holds(ItemStack stack, Holder<Potion> potion) {
        return stack.is(Items.POTION) && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(potion);
    }

    /** The potion in a bottle by its id, «» for anything else. */
    static String inside(ItemStack stack) {
        return stack.is(Items.POTION) ? stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion().map(Holder::getRegisteredName).orElse("") : "";
    }

    /** What a stand makes of this potion with this ingredient, as far as he brews; null when nothing of his comes of the two. */
    static String brewedFrom(String potion, Item ingredient) {
        if (potion.equals(Potions.WATER.getRegisteredName())) return ingredient == Items.NETHER_WART ? Potions.AWKWARD.getRegisteredName() : null;
        if (potion.equals(Potions.AWKWARD.getRegisteredName()))
            for (CompanionPotion kind : values()) if (kind.ingredient == ingredient) return kind.brewed.getRegisteredName();
        return null;
    }

    static boolean water(ItemStack stack) { return holds(stack, Potions.WATER); }
    static boolean awkward(ItemStack stack) { return holds(stack, Potions.AWKWARD); }

    /** A drinkable potion of this effect, the stronger and longer ones too. */
    boolean matches(ItemStack stack) { return alike.stream().anyMatch(potion -> holds(stack, potion)); }

    /** What he brews of it: the plain one. */
    ItemStack result() { return PotionContents.createItemStack(Items.POTION, brewed); }

    /** «1 зелье лечения», «3 зелья лечения». */
    String counted(int count) { return count + (count == 1 ? " зелье " : " зелья ") + genitive; }
}
