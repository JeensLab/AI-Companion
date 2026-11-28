package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * «Сделай кровать» names no colour, and the bed it becomes is white: a bed takes three wool of one colour. With no white wool
 * for it in the bag and the wool of another colour enough, the bed is made of that wool rather than a sheep sought for white
 * (BEDCR, #105). A colour the order named other than white is kept: the player chose it.
 */
public final class CompanionBeds {
    private static final String WHITE = "minecraft:white_bed";
    private static final int WOOL_PER_BED = 3;

    private CompanionBeds() { }

    /** The bed his bag makes: what the obtain chain counts as his, every slot and both hands (CompanionBag.carriedForPlan). */
    public static String forBag(CompanionEntity c, String requested, int count) {
        return forBag(new CompanionBag(c).carriedForPlan(), requested, count);
    }

    /** The bed the bag makes: the requested id, or for a white bed the bed of the colour he carries the most wool of, when that wool is enough. */
    public static String forBag(List<ItemStack> carried, String requested, int count) {
        if (!WHITE.equals(requested) || count < 1) return requested;
        Map<DyeColor, Integer> wool = new EnumMap<>(DyeColor.class);
        for (ItemStack stack : carried) {
            DyeColor colour = stack.isEmpty() ? null : CompanionChores.fleece(stack.getItem());
            if (colour != null) wool.merge(colour, stack.getCount(), Integer::sum);
        }
        int needed = count * WOOL_PER_BED;
        if (wool.getOrDefault(DyeColor.WHITE, 0) >= needed) return requested;
        return wool.entrySet().stream().filter(entry -> entry.getValue() >= needed).max(Map.Entry.comparingByValue())
                .map(entry -> BuiltInRegistries.ITEM.getKey(bed(entry.getKey())).toString()).orElse(requested);
    }

    private static net.minecraft.world.item.Item bed(DyeColor colour) {
        return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(colour.getName() + "_bed"));
    }
}
