package dev.aicompanion.entity;

import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.Set;

/**
 * «Возьми железо»: with no ingot in any chest he can get at, the raw metal of the same kind is taken, and said (ticket 276).
 * Ingots are looked for everywhere first; the chest with the raw metal is only remembered on the way. Ingots he sees and
 * cannot get at (a shut lid, no way to them) are not «none»: the reason is told instead.
 */
final class CompanionRawStandIn {
    private record Metal(Item raw, String of, String taken) { }

    private static final Map<String, Metal> METALS = Map.of(
            "minecraft:iron_ingot", new Metal(Items.RAW_IRON, "железа", "сырое железо"),
            "minecraft:gold_ingot", new Metal(Items.RAW_GOLD, "золота", "сырое золото"),
            "minecraft:copper_ingot", new Metal(Items.RAW_COPPER, "меди", "сырую медь"));

    private final CompanionWork w;
    private boolean allowed;
    private BlockPos seen;
    private String note = "";

    CompanionRawStandIn(CompanionWork work) { w = work; }

    /** The cell of a new order; true when it is the mark of a metal said bare, which is no cell of any block. */
    boolean begin(String cell) {
        allowed = PlannedAction.RAW_TOO.equals(cell);
        seen = null;
        note = "";
        return allowed;
    }

    boolean looking() { return allowed && seen == null; }

    void look(Map<BlockPos, Container> chests) {
        Metal metal = METALS.get(w.requestedItem);
        if (metal == null) return;
        chests.entrySet().stream().filter(chest -> chest.getValue().hasAnyOf(Set.of(metal.raw))).findFirst()
                .ifPresent(chest -> seen = chest.getKey());
    }

    /** Not one ingot anywhere: the order goes on for the raw metal, back at the chest it was seen in; true when it does. */
    boolean takeOver() {
        Metal metal = METALS.get(w.requestedItem);
        if (!allowed || metal == null || seen == null || w.transferred > 0 || w.chests.unreachable != null || w.chests.lidShut != null) return false;
        allowed = false;
        note = " Слитков " + metal.of + " не нашёл, взял " + metal.taken + ".";
        w.requestedItem = BuiltInRegistries.ITEM.getKey(metal.raw).toString();
        w.triedChests.clear();
        w.trip.backTo(seen);
        return true;
    }

    /** For the report of the order; nothing while nothing raw is in the bag. */
    String note() { return w.transferred > 0 ? note : ""; }
}
