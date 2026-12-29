package dev.aicompanion.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.pathfinder.Path;

/** What {@link CompanionLoot} may leave lying in the mine when it has fallen far below, and what it may not: the things of a death. */
final class CompanionLootRubble {
    private static final int DEPTH = 3;

    private CompanionLootRubble() { }

    static boolean rubble(ItemStack stack) { return CompanionTools.soilItem(stack) || stack.is(ItemTags.STONE_TOOL_MATERIALS) || CompanionExpeditionDig.spare(stack) && !stack.is(Items.RAW_COPPER) || stack.is(Items.CARROT) || stack.is(Items.POTATO); }

    /** Too far below feet at this height to be gone for. */
    static boolean farBelow(ItemEntity item, double feet) { return item.getY() < feet - DEPTH; }

    /** A way that climbs so high on its way to the thing that the thing is too far below from there. */
    static boolean climbsOutOfReach(Path way, ItemEntity item) {
        for (int i = 0; i < way.getNodeCount(); i++) if (farBelow(item, way.getNodePos(i).getY())) return true;
        return false;
    }

    /** What he lost at death, or the player's things he dropped: never given up as rubble or for good the sooner. */
    static boolean ofDeath(ItemEntity item) {
        CompoundTag data = item.getPersistentData();
        return data.hasUUID(CompanionBag.BELONGINGS) || data.hasUUID(CompanionBag.BELONGINGS_SPOT) || data.getBoolean(CompanionPlayersThings.MARK);
    }
}
