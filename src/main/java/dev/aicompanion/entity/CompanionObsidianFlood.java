package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Obsidian under water {@link CompanionObsidian} does not hold for its own: his pour of before a reload, a spring, an aquifer. Mined
 * from the bank, its drops went off with the current (game 31.12: twenty-five mined, two in the bag). One source over it is dealt
 * with as his own water is: the drops wait till it is stopped, by his empty bucket or a block. Under more than one he mines from
 * right beside the block, takes each drop before the next, and leaves the lake once {@link #LOST} of them did not come in.
 */
final class CompanionObsidianFlood {
    /** Drops not in his bag after which he mines no more in this lake. */
    static final int LOST = 3;
    /** Cells of water looked over for the sources of one. */
    private static final int WATER = 256;

    /** How long he is after one drop (ticks), and how far off its hole he follows it (blocks). */
    private static final int TAKE = 200, FOLLOW = 4;

    private final CompanionEntity c;
    /** The one source he goes to stop, and those he went to before: one he could not stop is not gone for again. */
    private BlockPos found;
    private final Set<BlockPos> tried = new HashSet<>();
    /** The block just mined whose drop he is after, and till when. */
    private BlockPos hole, last;
    private long until;

    CompanionObsidianFlood(CompanionEntity c) { this.c = c; }

    void reset() { found = null; tried.clear(); hole = last = null; }

    /** A block of a lake under such water is gone; {@code take}: he goes after its drop at once. */
    void mined(ServerLevel level, BlockPos block, boolean take) { last = block; if (take) { hole = block; until = level.getGameTime() + TAKE; } }

    /** The obsidian about the last block he mined under such water: the lake he leaves. None when his own water stood there. */
    Set<BlockPos> left(ServerLevel level) {
        Set<BlockPos> cells = new HashSet<>();
        if (last != null) for (BlockPos near : BlockPos.betweenClosed(last.offset(-1, -1, -1), last.offset(1, 1, 1)))
            if (!cells.contains(near)) cells.addAll(lake(level, near.immutable(), CompanionObsidian.BODY));
        last = null;
        return cells;
    }

    /** After the drop of the block just mined: down into the hole it lies in, or along with the current. False once it is in his bag or out of his way. */
    boolean taking(ServerLevel level) {
        if (hole == null) return false;
        ItemEntity drop = level.getEntitiesOfClass(ItemEntity.class, new AABB(hole).inflate(FOLLOW), item -> item.isAlive() && item.getItem().is(Items.OBSIDIAN)
                && CompanionLoot.harvestedBy(item, c)).stream().min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
        if (drop == null || level.getGameTime() > until) { hole = null; return false; }
        c.workStatus("Достаю обсидиан из воды.");
        c.getLookControl().setLookAt(drop);
        BlockPos cell = drop.blockPosition();
        // The water sets the lava under the hole a few ticks after the block is gone: no step into it before.
        if (c.loot.touches(c.position(), drop) || !clear(level, cell)) return true;
        Vec3 to = Vec3.atBottomCenterOf(cell);
        if (drop.getY() < c.getY() - .3) c.work.dive.sink(to);
        else c.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1);
        return true;
    }


    private boolean emptyBucket() { return c.work.items.countCarried(Items.BUCKET) > 0; }

    boolean foreign(BlockPos water) { return water != null && water.equals(found); }

    /** The one source the water over this block runs from, when he can stop it and it is not on the player's site; else null. */
    BlockPos source(ServerLevel level, BlockPos block, Predicate<BlockPos> site) {
        if (CompanionSeal.available(c) == 0 && !emptyBucket()) return null;
        BlockPos one = null;
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(block.above()));
        while (!next.isEmpty()) {
            BlockPos cell = next.poll();
            if (!seen.add(cell)) continue;
            if (seen.size() > WATER || !level.hasChunkAt(cell)) return null;
            FluidState water = level.getFluidState(cell);
            if (water.isSourceOfType(Fluids.WATER)) {
                if (one != null) return null;
                one = cell;
            }
            if (level.getFluidState(cell.above()).is(FluidTags.WATER)) next.add(cell.above());
            for (Direction side : Direction.Plane.HORIZONTAL) {
                FluidState beside = level.getFluidState(cell.relative(side));
                if (beside.is(FluidTags.WATER) && (beside.isSource() || beside.getAmount() > water.getAmount())) next.add(cell.relative(side));
            }
        }
        if (one == null || site.test(one) || !tried.add(one)) return null;
        return found = one;
    }

    /** The source stopped from where he stands: into his empty bucket, else with a block. */
    boolean stop(ServerLevel level, BlockPos water) {
        return CompanionWaterBucket.scoopInto(c, level, water) || foreign(water) && CompanionSeal.plug(c, water).placed();
    }

    /** Cells right beside the block, or over it when no lava is under it: its drop comes up at his feet. None that touches lava. */
    Set<BlockPos> stands(ServerLevel level, BlockPos block) {
        Set<BlockPos> stands = new HashSet<>();
        BlockPos top = block.above();
        if (!CompanionLava.at(level, block.below()) && stand(level, top)) stands.add(top);
        for (Direction side : Direction.Plane.HORIZONTAL) if (stand(level, top.relative(side))) stands.add(top.relative(side));
        return stands;
    }

    private boolean stand(ServerLevel level, BlockPos cell) {
        return CompanionMiningNavigation.pickupStand(c, cell) && clear(level, cell)
                && level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), Direction.UP);
    }

    /** No lava in this cell, under it or beside it. */
    private static boolean clear(ServerLevel level, BlockPos cell) {
        if (CompanionLava.at(level, cell) || CompanionLava.at(level, cell.below())) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) if (CompanionLava.at(level, cell.relative(side))) return false;
        return true;
    }

    /** The obsidian touching this block, corners too, up to so many cells. */
    static Set<BlockPos> lake(ServerLevel level, BlockPos block, int most) {
        Set<BlockPos> cells = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(block));
        while (!next.isEmpty() && cells.size() < most) {
            BlockPos cell = next.poll();
            if (cells.contains(cell) || !level.hasChunkAt(cell) || !level.getBlockState(cell).is(Blocks.OBSIDIAN)) continue;
            cells.add(cell.immutable());
            for (BlockPos near : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))) next.add(near.immutable());
        }
        return cells;
    }

    /** He stands in the cell a block of his is to go into. */
    boolean inTheWay(BlockPos water) { return foreign(water) && !emptyBucket() && c.getBoundingBox().intersects(new AABB(water)); }

    /**
     * A step off that cell, to the side away from it; with a wall or lava there, to the open side nearest to that (pushing at a wall,
     * he stood in the water till the stall limit). With no open side, away from it as before.
     */
    void stepOff(BlockPos water) {
        Vec3 off = c.position().subtract(Vec3.atBottomCenterOf(water)).multiply(1, 0, 1);
        Vec3 away = off.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : off.normalize();
        off = Direction.Plane.HORIZONTAL.stream().map(side -> Vec3.atLowerCornerOf(side.getNormal()))
                .filter(side -> CompanionMiningNavigation.pickupStand(c, BlockPos.containing(water.getX() + .5 + side.x, c.getY() + .01, water.getZ() + .5 + side.z)))
                .max(Comparator.comparingDouble(away::dot)).orElse(away);
        c.getMoveControl().setWantedPosition(water.getX() + .5 + off.x * 1.5, c.getY(), water.getZ() + .5 + off.z * 1.5, 1);
    }

    /** The lava his water poured into this cell sets: the pond under it as far as the water runs, and as deep. */
    static Set<BlockPos> lavaUnder(ServerLevel level, BlockPos aim) {
        Set<BlockPos> cells = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(aim.below()));
        while (!next.isEmpty() && cells.size() < CompanionObsidian.BODY) {
            BlockPos cell = next.poll();
            if (cells.contains(cell) || !level.hasChunkAt(cell) || !CompanionLava.at(level, cell)) continue;
            if (Math.abs(cell.getX() - aim.getX()) > CompanionObsidian.SPREAD || Math.abs(cell.getZ() - aim.getZ()) > CompanionObsidian.SPREAD || cell.getY() < aim.getY() - 1 - CompanionObsidian.BELOW) continue;
            cells.add(cell.immutable());
            for (Direction side : Direction.values()) if (side != Direction.UP) next.add(cell.relative(side));
        }
        return cells;
    }
}
