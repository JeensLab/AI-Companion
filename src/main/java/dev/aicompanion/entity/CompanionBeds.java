package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * «Сделай кровать» names no colour (BEDCR, #105): the order carries {@link #ANY}, and the bed is the colour of the wool he carries —
 * white when the white wool is enough for it, else the colour he holds enough of, else white as before. A bed of any colour in the bag
 * already answers the order: the chain is planned again after each of its steps, and the red bed he has just made is the one asked
 * for, not a reason to make a white one. A bed the model names by its colour is kept as it is named.
 */
public final class CompanionBeds {
    /** The order's word for a bed of no named colour: resolved where the bag is known (CompanionServerPlanPort). */
    public static final String ANY = "minecraft:bed";
    private static final String WHITE = "minecraft:white_bed";
    private static final int WOOL_PER_BED = 3;

    private CompanionBeds() { }

    /** The bed his bag makes: what the obtain chain counts as his, every slot and both hands (CompanionBag.carriedForPlan). */
    public static String forBag(CompanionEntity c, String requested, int count) {
        return forBag(new CompanionBag(c).carriedForPlan(), requested, count);
    }

    /** The bed of the order: any other id as it is; for {@link #ANY} the bed he carries enough of, else the one the bag's wool makes. */
    public static String forBag(List<ItemStack> carried, String requested, int count) {
        if (!ANY.equals(requested)) return requested;
        Map<String, Integer> beds = new HashMap<>();
        Map<DyeColor, Integer> wool = new EnumMap<>(DyeColor.class);
        for (ItemStack stack : carried) {
            if (stack.isEmpty()) continue;
            if (stack.is(ItemTags.BEDS)) beds.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
            DyeColor colour = CompanionChores.fleece(stack.getItem());
            if (colour != null) wool.merge(colour, stack.getCount(), Integer::sum);
        }
        var made = beds.entrySet().stream().filter(entry -> entry.getValue() >= count).max(Map.Entry.comparingByValue());
        if (made.isPresent()) return made.get().getKey();
        int needed = count * WOOL_PER_BED;
        if (wool.getOrDefault(DyeColor.WHITE, 0) >= needed) return WHITE;
        return wool.entrySet().stream().filter(entry -> entry.getValue() >= needed).max(Map.Entry.comparingByValue())
                .map(entry -> ResourceLocation.withDefaultNamespace(entry.getKey().getName() + "_bed").toString()).orElse(WHITE);
    }
}
