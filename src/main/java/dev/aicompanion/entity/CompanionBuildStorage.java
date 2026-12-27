package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Nearby real chests are a fallback for a confirmed building. A trip never owns any inventory. */
final class CompanionBuildStorage {
    private final CompanionEntity owner;
    private final Set<BlockPos> skipped = new HashSet<>();
    private BlockPos target;
    private boolean closing;
    private long nextSearch;
    private int lastProgress;

    CompanionBuildStorage(CompanionEntity owner) { this.owner = owner; }

    boolean fetching() { return target != null || closing; }

    void reset() {
        stop();
        skipped.clear();
        nextSearch = 0;
    }

    private void stop() {
        if (closing) owner.work.closeChest();
        closing = false;
        if (target == null) return;
        if (target.equals(owner.travel().goal())) owner.travel().reset();
        owner.getNavigation().stop();
        owner.movementIntent(null);
        owner.work.resetApproach();
        target = null;
    }

    /** Ignore traps, unopened loot and locked or obstructed chests, including the far half of a double chest. */
    private boolean usable(ServerLevel level, BlockPos pos) {
        var player = owner.getOwnerPlayer();
        return player != null && !player.isSpectator() && level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.CHEST)
                && (!owner.ownPlacesOnly() || owner.placedByMe(pos) && owner.leashAllows(pos))
                && level.getBlockEntity(pos) instanceof ChestBlockEntity chest && chest.getLootTable() == null && chest.canOpen(player);
    }

    private Container chest(ServerLevel level, BlockPos pos) {
        if (!usable(level, pos)) return null;
        var state = level.getBlockState(pos);
        if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE && !usable(level, pos.relative(ChestBlock.getConnectedDirection(state)))) return null;
        return CompanionContainers.chestAt(level, pos);
    }

    CompanionHouse.Result fetch(ServerLevel level, CompanionHouse house, Map<Item, Integer> need, int radius) {
        if (target == null && house.multiLoad() && lastProgress != house.placed.cardinality()) {
            lastProgress = house.placed.cardinality();
            skipped.clear();
            nextSearch = 0;
        }
        var site = house.siteId();
        var building = house.building();
        boolean turn = site.rotation() % 2 != 0;
        var center = site.corner().offset((turn ? building.depth() : building.width()) / 2, 1,
                (turn ? building.width() : building.depth()) / 2);
        return fetch(level, center, need, radius);
    }

    CompanionHouse.Result fetch(ServerLevel level, BlockPos center, Map<Item, Integer> need, int radius) {
        if (closing) stop();
        if (target == null) {
            if (level.getGameTime() < nextSearch || need.isEmpty()) return null;
            var nearby = CompanionContainers.blockEntitiesNear(level, center, radius);
            nearby.sort(Comparator.comparingDouble(pos -> pos.distSqr(owner.blockPosition())));
            for (var pos : nearby) {
                if (skipped.contains(pos) || !CompanionSiteChest.supplies(owner, chest(level, pos), need)) continue;
                target = pos.immutable();
                owner.work.resetApproach();
                break;
            }
            if (target == null) {
                nextSearch = level.getGameTime() + 20;
                return null;
            }
        }
        var work = owner.work;
        var chest = chest(level, target);
        if (!CompanionSiteChest.supplies(owner, chest, need)) {
            stop();
            return CompanionHouse.Result.working();
        }
        double distance = owner.distanceToSqr(target.getCenter());
        if (distance > 3.2 * 3.2 || !work.items.visibleFrom(level, owner.getEyePosition(), target)) {
            owner.workStatus("Иду за материалами в сундук.");
            // The construction radius can exceed a single path search at the player's roaming setting.
            if (distance > CompanionHomeTrip.FAR_WALK * CompanionHomeTrip.FAR_WALK || target.equals(owner.travel().goal())) {
                switch (owner.travel().toward(target, CompanionHomeTrip.FAR_WALK - 8)) {
                    case WALKING -> { return CompanionHouse.Result.working(); }
                    case FAILED -> {
                        skipped.add(target);
                        stop();
                        return CompanionHouse.Result.working();
                    }
                    case NEAR -> {
                        owner.travel().reset();
                        work.resetApproach();
                    }
                }
            }
            owner.movementIntent(target);
            if (!work.approach(level, target, 2.8)) {
                skipped.add(target);
                stop();
            }
            return CompanionHouse.Result.working();
        }
        var pos = target;
        stop();
        var shown = CompanionSiteChest.take(owner, chest, need);
        if (shown.isEmpty()) {
            skipped.add(pos);
            return CompanionHouse.Result.working();
        }
        work.openedChest = pos;
        work.animateChest(level, pos, 1);
        CompanionContainers.playOpen(level, pos);
        owner.animateAction(3, pos, shown.copyWithCount(1));
        owner.workStatus("Взял материалы из сундука рядом со стройкой.");
        work.progressed();
        work.cooldown = 10;
        closing = true;
        return CompanionHouse.Result.working();
    }
}
