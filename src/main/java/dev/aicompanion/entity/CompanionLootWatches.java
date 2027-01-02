package dev.aicompanion.entity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

/** Player pickups and drops watched for the order: what a player took, what still lies, what fell below a column. */
public final class CompanionLootWatches {
    private static final Map<UUID, Long> PLAYER_TOOK = new ConcurrentHashMap<>();
    private CompanionLootWatches() { }

    /** A player took a stack of a drop: the order waiting for it is answered in this very tick, not after the merge grace. */
    public static void onPlayerPickup(ItemEntityPickupEvent.Post event) {
        ItemEntity item = event.getItemEntity();
        if (!event.getCurrentStack().isEmpty() || !(item.level() instanceof ServerLevel level)) return;
        PLAYER_TOOK.put(item.getUUID(), level.getGameTime());
        long now = level.getGameTime();
        PLAYER_TOOK.entrySet().removeIf(entry -> now - entry.getValue() > 200);
    }

    static boolean took(UUID id) { return PLAYER_TOOK.remove(id) != null; }

    /** Whether a drop of his still to be taken lies below his feet, at rest. */
    static boolean dropsBelow(CompanionLoot loot) {
        if (!(loot.owner.level() instanceof ServerLevel level)) return false;
        boolean any = false;
        for (UUID id : loot.pending) {
            if (loot.unreachable.contains(id) || !(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive() || !item.onGround()) continue;
            if (item.blockPosition().getY() >= loot.owner.blockPosition().getY()) return false;
            any = true;
        }
        return any;
    }

    /** Whether a drop of his that these items made still lies there for the pickup. */
    static boolean stillLies(CompanionLoot loot, Collection<Item> items) {
        if (!(loot.owner.level() instanceof ServerLevel level)) return false;
        for (UUID id : loot.pending) {
            if (loot.unreachable.contains(id) || loot.shunned.getOrDefault(id, 0L) > level.getGameTime() || took(id)) continue;
            if (!(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive() || item.isRemoved() || !items.contains(item.getItem().getItem())) continue;
            if (loot.owner.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) return true;
        }
        return false;
    }

    static boolean letLie(CompanionLoot loot, ServerLevel level, UUID id) {
        return Math.max(loot.shunned.getOrDefault(id, 0L), loot.leftToFoes.getOrDefault(id, 0L)) > level.getGameTime();
    }

    /** Whether the drop still to be taken fell below his feet while his own column stands. */
    static boolean waitsBelowHisColumn(CompanionLoot loot) { return loot.owner.temporaryPillar.isActive() && dropsBelow(loot); }
}
