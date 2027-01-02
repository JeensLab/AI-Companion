package dev.aicompanion.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.pathfinder.Path;

/** What {@link CompanionLoot} may leave lying: in the mine what has fallen far below, behind the player what is far from him. Never the things of a death. */
final class CompanionLootRubble {
    private static final int DEPTH = 3;
    /** Blocks from the player beyond which a drop is left behind, and from himself within which he takes it all the same. */
    private static final int BEHIND = 32, NEARBY = 8;

    private CompanionLootRubble() { }

    static boolean rubble(ItemStack stack) { return CompanionTools.soilItem(stack) || stack.is(ItemTags.STONE_TOOL_MATERIALS) || CompanionExpeditionDig.spare(stack) && !stack.is(Items.RAW_COPPER) || stack.is(Items.CARROT) || stack.is(Items.POTATO); }

    /** Too far below feet at this height to be gone for. */
    static boolean farBelow(ItemEntity item, double feet) { return item.getY() < feet - DEPTH; }

    /** A way that climbs so high on its way to the thing that the thing is too far below from there. */
    static boolean climbsOutOfReach(Path way, ItemEntity item) {
        for (int i = 0; i < way.getNodeCount(); i++) if (farBelow(item, way.getNodePos(i).getY())) return true;
        return false;
    }

    /**
     * At the player's heels he does not go back for a drop the player has left far behind (game 30.12: 133 blocks away for one thing). It stays on
     * his list and is taken when the two of them come by it again. What a death left he fetches all the same.
     */
    static boolean leftBehind(CompanionEntity c, ItemEntity item) {
        if (!c.isFollowing() || c.hasActiveWorkOrder() || c.distanceToSqr(item) < NEARBY * NEARBY || ofDeath(item)) return false;
        var player = c.getOwnerPlayer();
        return player != null && player.level() == c.level() && item.distanceToSqr(player) > BEHIND * BEHIND;
    }

    private static final int LEFT_LYING = 20 * 300;
    /** On a drop left so: the game time it is left till, kept over a reload of the world. */
    static final String LEFT_UNTIL = "aicompanion:left_leading_until";

    /** A tick of leading the player: what he means to pick up is marked as seen on the walk, so that a reload at any moment after it keeps that. */
    static void leads(CompanionEntity c, ServerLevel level) {
        long now = c.loot.patience.ledAt = level.getGameTime();
        for (var id : c.loot.pending) {
            // Once a second is enough, and the same mark is not written over every tick.
            if (level.getEntity(id) instanceof ItemEntity item && !ofDeath(item) && item.getPersistentData().getLong(LEFT_UNTIL) < now + LEFT_LYING - 20)
                item.getPersistentData().putLong(LEFT_UNTIL, now + LEFT_LYING);
        }
    }

    /**
     * Leading the player he lays no stair down to a drop (game 1.01: thirty steps, over a minute away from the player), nor turns back for it
     * from where he has led them, the walk over or not, till he is asked for it. What a death left he fetches all the same.
     */
    static boolean leftWhileLeading(CompanionEntity c, ItemEntity item, long seenAt) {
        long now = c.level().getGameTime(), ledAt = c.loot.patience.ledAt;
        // Seen on the walk, asked about after it: the drop has to come to rest first.
        if (ofDeath(item) || !farBelow(item, c.getY())) return false;
        long until = item.getPersistentData().getLong(LEFT_UNTIL);
        if (until <= now) {
            if (ledAt == 0 || seenAt > ledAt || now - ledAt >= LEFT_LYING) return false;
            item.getPersistentData().putLong(LEFT_UNTIL, until = now + LEFT_LYING);
        }
        c.loot.shun(item.getUUID(), until);
        return true;
    }

    /** What he lost at death, or the player's things he dropped: never given up as rubble or for good the sooner. */
    static boolean ofDeath(ItemEntity item) {
        CompoundTag data = item.getPersistentData();
        return data.hasUUID(CompanionBag.BELONGINGS) || data.hasUUID(CompanionBag.BELONGINGS_SPOT) || data.getBoolean(CompanionPlayersThings.MARK);
    }
}
