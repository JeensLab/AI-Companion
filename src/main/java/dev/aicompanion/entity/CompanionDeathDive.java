package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A stack of his lying under water (CompanionDeathTrip), fetched like a player does it: from the air nearest to it he dives, takes
 * it and swims back the same way, and only as far as one breath takes him there and back with a third to spare, so that
 * CompanionBreath never has to save him. No walking route goes down into water, and one that swims under a roof counts no air
 * (ticket 458: items floating under the stone roof of a flooded cave, three steps from the hole he breathed through).
 */
final class CompanionDeathDive {
    /** Why a stack is left: the ledger's reason. */
    static final String UNDER_WATER = "под водой";
    /** The look for the way from a stack to air, as CompanionBreath's own. */
    private static final int RADIUS = 12, DOWN = 10, UP = 10, VISITED = 3000;
    /** Ticks at the stack before the pickup takes it. */
    private static final int GRAB_TICKS = 20;
    /** No cell farther along the way for this long: turn back, or leave it to CompanionBreath. */
    private static final int STALL = 40;
    /** Dives at one stack that came back without it before it is left. */
    private static final int TRIES = 3;

    /** What to do about a stack: swimming (or waiting for full lungs), walk to these cells first, or leave it. */
    record Plan(boolean busy, Set<BlockPos> walkTo, boolean tooFar) {
        private static final Plan BUSY = new Plan(true, null, false), TOO_FAR = new Plan(false, null, true);
    }

    private final CompanionEntity c;
    private final Map<UUID, Integer> tries = new HashMap<>();
    /** From the air to the stack, and back by the same cells; empty while he is not diving. */
    private List<BlockPos> way = List.of();
    private UUID stack;
    private boolean back;
    private int reached, progressAt, grabbing;
    private float health;
    private int lastTick;
    /** The way found to air from a stack, kept a second while it lies in the same cell: asked every tick while he waits or walks there. */
    private List<BlockPos> found = List.of();
    private BlockPos lies;
    private UUID looked;
    private int lookAt;

    CompanionDeathDive(CompanionEntity c) { this.c = c; }

    /** Between the air and the stack; not while another goal has him (CompanionBreath above all). */
    boolean diving() { return !way.isEmpty() && c.tickCount - lastTick <= 1; }

    /** The float must let him sink, as on the way to air. */
    boolean sinks() {
        int at = way.indexOf(c.blockPosition());
        if (at < 0) return false;
        int next = at + (back ? -1 : 1);
        if (next < 0 || next >= way.size()) return false;
        int y = way.get(next).getY();
        return y < c.getBlockY() || y == c.getBlockY() && c.getY() > y + .1;
    }

    void reset() { way = List.of(); stack = null; }

    void forget() { reset(); tries.clear(); looked = null; }

    /** The stack lies in water, and no cell that reaches it has his head out: a walk there is a dive. */
    private static boolean submerged(ServerLevel level, CompanionAirSearch look, ItemEntity item, Set<BlockPos> cells) {
        return level.getFluidState(item.blockPosition()).is(FluidTags.WATER) && cells.stream().noneMatch(look::breathing);
    }

    /**
     * Null when the stack is no dive and the ordinary walk takes it. Else: at the air beside it with full lungs he goes down, from
     * elsewhere he is sent to that air first, and a stack no breath reaches is left.
     */
    Plan plan(ServerLevel level, ItemEntity item, Set<BlockPos> cells) {
        var look = new CompanionAirSearch(level);
        if (!submerged(level, look, item, cells)) return null;
        if (tries.getOrDefault(item.getUUID(), 0) >= TRIES) return Plan.TOO_FAR;
        if (!item.getUUID().equals(looked) || !item.blockPosition().equals(lies) || c.tickCount >= lookAt) {
            looked = item.getUUID();
            lies = item.blockPosition();
            lookAt = c.tickCount + 20;
            List<BlockPos> starts = cells.stream().filter(look::fits).toList();
            // The air he is at is taken if it reaches, else the nearest one: he goes there first.
            found = look.way(starts, RADIUS, DOWN, UP, VISITED, this::at);
            if (found.isEmpty() || found.size() - 1 > reach()) found = look.way(starts, RADIUS, DOWN, UP, VISITED, p -> true);
        }
        if (found.isEmpty() || found.size() - 1 > reach()) return Plan.TOO_FAR;
        BlockPos air = found.getLast();
        if (!at(air)) return new Plan(false, Set.of(air), false);
        // Lungs first: he stays in the hole till they are full.
        if (c.getAirSupply() < c.getMaxAirSupply() || c.getHealth() <= c.getMaxHealth() / 2) {
            c.getNavigation().stop();
            c.getMoveControl().setWantedPosition(air.getX() + .5, air.getY(), air.getZ() + .5, 1.0);
            return Plan.BUSY;
        }
        way = new ArrayList<>(found);
        Collections.reverse(way);
        stack = item.getUUID();
        back = false;
        reached = 0;
        grabbing = 0;
        health = c.getHealth();
        progressAt = lastTick = c.tickCount;
        c.getNavigation().stop();
        return Plan.BUSY;
    }

    private boolean at(BlockPos air) {
        double dx = air.getX() + .5 - c.getX(), dz = air.getZ() + .5 - c.getZ();
        return dx * dx + dz * dz < .64 && Math.abs(c.getY() - air.getY()) < 1.2;
    }

    /** The blocks from air he may go and come back: both ways and the grab within two thirds of a breath. */
    private int reach() {
        if (MobEffectUtil.hasWaterBreathing(c)) return RADIUS;
        return (c.getMaxAirSupply() - c.getMaxAirSupply() / 3 - GRAB_TICKS) / (2 * CompanionSwimming.TICKS_UP_A_BLOCK);
    }

    /** One tick of a dive; false once he is back at the air (or was taken off it). */
    boolean tick(ServerLevel level) {
        if (way.isEmpty()) return false;
        // Another goal had him meanwhile: the dive is over, planned anew from where he is now.
        if (c.tickCount - lastTick > 1) { reset(); return false; }
        lastTick = c.tickCount;
        c.getNavigation().stop();
        int at = way.indexOf(c.blockPosition());
        if (at >= 0 && (back ? at < reached : at > reached)) { reached = at; progressAt = c.tickCount; }
        var item = level.getEntity(stack) instanceof ItemEntity found && found.isAlive() && !found.getItem().isEmpty() ? found : null;
        if (!back) {
            boolean short_ = !MobEffectUtil.hasWaterBreathing(c)
                    && c.getAirSupply() < reached * CompanionSwimming.TICKS_UP_A_BLOCK + c.getMaxAirSupply() / 3;
            boolean there = reached == way.size() - 1;
            if (there) grabbing++;
            if (item == null || short_ || c.getHealth() < health || grabbing > GRAB_TICKS || !there && c.tickCount - progressAt > STALL) {
                if (item != null) tries.merge(stack, 1, Integer::sum);
                back = true;
                progressAt = c.tickCount;
            }
        }
        if (back && (reached == 0 && !c.isEyeInFluid(FluidTags.WATER) || c.tickCount - progressAt > STALL)) { reset(); return false; }
        int next = back ? Math.max(0, reached - 1) : Math.min(way.size() - 1, reached + 1);
        Vec3 to = Vec3.atBottomCenterOf(way.get(next));
        // At the end of the way towards the stack itself: it bobs, and may have drifted a little.
        if (!back && reached == way.size() - 1 && item != null) to = new Vec3(item.getX(), to.y, item.getZ());
        c.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.0);
        int y = way.get(next).getY();
        if (y > c.getBlockY()) c.getJumpControl().jump();
        else if (y < c.getBlockY() && c.isInWater()) c.setDeltaMovement(c.getDeltaMovement().add(0, -.04, 0));
        return true;
    }

    /** The cells he can be in and take the stack from: the pickup's own reach decides, the game's own standability the rest. */
    Set<BlockPos> standCells(ServerLevel level, ItemEntity item) {
        Set<BlockPos> cells = new HashSet<>();
        BlockPos center = item.blockPosition();
        for (int dy = -2; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos cell = center.offset(dx, dy, dz);
            if (!canBeAt(level, cell)) continue;
            if (!c.loot.touches(Vec3.atBottomCenterOf(cell), item)) continue;
            cells.add(cell.immutable());
        }
        return cells;
    }

    /**
     * A cell he can be in: standing on a floor, holding a ladder or vine (nothing under his feet there), or swimming where
     * the water is deep enough to float him.
     */
    private boolean canBeAt(ServerLevel level, BlockPos cell) {
        if (CompanionMiningNavigation.standable(c, cell)) return true;
        if (CompanionLava.at(level, cell)) return false;
        if (level.getBlockState(cell).is(net.minecraft.tags.BlockTags.CLIMBABLE)) return level.noCollision(c, bodyAt(cell));
        if (!level.getFluidState(cell).is(FluidTags.WATER)) return false;
        return level.noCollision(c, bodyAt(cell));
    }

    private AABB bodyAt(BlockPos cell) {
        return new AABB(cell.getX() + .2, cell.getY(), cell.getZ() + .2,
                cell.getX() + .8, cell.getY() + c.getBbHeight(), cell.getZ() + .8);
    }

    /** Why no cell takes the stack: fire, a cactus in the way, or simply nowhere to stand. */
    static String standReason(ServerLevel level, ItemEntity item) {
        BlockPos at = item.blockPosition();
        var state = level.getBlockState(at);
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) return "в огне";
        if (at.getY() < level.getMinBuildHeight()) return "в пустоте";
        return "негде встать";
    }

    /** Why a stack in reach was not taken: the game's own reasons, not a guess. */
    String inReachReason(ItemEntity item) {
        if (item.hasPickUpDelay()) return "нельзя взять сразу";
        // The game lets only the stack's target take it, and that is never the companion.
        if (item.getTarget() != null) return "метит в другого";
        if (!c.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) return "сумка полна";
        return "не берётся";
    }
}
