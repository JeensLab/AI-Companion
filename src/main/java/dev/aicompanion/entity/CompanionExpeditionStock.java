package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sealing blocks for the plugs, got from the rock beside the stairs when the bag is nearly out of them: from a mine begun under the
 * ground there is no way up to fetch any. Niches are cut sideways from the stand he is on, one cell wide and two high, never into the
 * cell behind it (the floor of the step above) and only where every neighbour of the cell is solid rock, so a niche never opens onto
 * a cave or a liquid. With the bag empty the stone just cut for the step comes first, and where the walls are full of holes a cell with
 * air beside it goes too, if nothing new comes to him through it ({@link #opensNothing}). The effort is bounded per step and per stand;
 * what is not got here is got on the stands further down.
 */
final class CompanionExpeditionStock {
    static final int LOW = 16, WANTED = 32;
    private static final int PATIENCE = 20 * 90, NICHE_DEPTH = 3, PICKUP_WAIT = 20 * 3, AROUND = NICHE_DEPTH + 3;

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    private final List<BlockPos> dug = new ArrayList<>();
    private BlockPos spentAt;
    private boolean gathering;
    /** The bag was empty and has not {@link #LOW} blocks yet; and whether the stand given up was looked at so. */
    private boolean bare, spentBare;
    /** {@link CompanionExpeditionDig#broken} when he last waited for the stone he had cut. */
    private int awaited;
    private int ticks;
    private long pickupUntil;

    CompanionExpeditionStock(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
    }

    void reset() {
        dug.clear();
        dig.ownAir.clear();
        spentAt = null;
        gathering = bare = spentBare = false;
        ticks = 0;
        pickupUntil = 0;
    }

    /** Ticks spent, for the stall watchdog: cutting a niche is work, not standing still. */
    int progress() { return ticks; }

    /**
     * True while this tick goes to getting stone from the walls of {@code stand}; false when the bag has enough or there is nothing to take here.
     * {@code advance}: the cells of the step under way, none between steps.
     */
    boolean tick(ServerLevel level, BlockPos stand, Direction dir, List<BlockPos> advance) { return tick(level, stand, List.of(dir.getClockWise(), dir.getCounterClockWise()), advance); }

    boolean tickAround(ServerLevel level, BlockPos stand) { return tick(level, stand, List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST), List.of()); }

    private boolean tick(ServerLevel level, BlockPos stand, List<Direction> sides, List<BlockPos> advance) {
        int have = CompanionSeal.available(owner);
        bare = have == 0 || bare && have < LOW;
        // What he has just cut comes first: the stone of a step falls only at its end (CompanionExpeditionDig), and a cave met by then found his bag
        // empty beside blocks of his own (every third such stop of the saved series). Waited for once a block cut, not for ever.
        if (have == 0 && awaited != dig.broken) {
            awaited = dig.broken;
            dig.flush();
            pickupUntil = level.getGameTime() + PICKUP_WAIT;
            return true;
        }
        if (level.getGameTime() < pickupUntil) {
            if (owner.hasPendingLoot()) return true;
            pickupUntil = 0;
        }
        // A stand given up with a block still in the bag is looked at once more with none.
        if (stand.equals(spentAt) && (spentBare || !bare) || ticks >= PATIENCE) return false;
        if (have >= (gathering ? WANTED : LOW)) { gathering = false; return false; }
        gathering = true;
        BlockPos cell = nextCell(level, stand, sides);
        if (cell == null && bare) cell = cellBesideAir(level, stand, sides, advance);
        if (cell == null) return spend(stand);
        ticks++;
        if (!owner.blockPosition().equals(stand)) {
            if (dig.reach(stand)) return true;
            return dig.walkStuck() ? spend(stand) : true;
        }
        CompanionExpeditionDig.Status digging = dig.dig(level, cell);
        switch (digging) {
            case WORKING -> { }
            case DONE -> {
                dig.flush();
                dug.add(cell.immutable());
                dig.ownAir.add(cell.immutable());
                // A pocket it opened is his air as well: taken for a cave, it would cost the very block the cell gave.
                for (Direction d : Direction.Plane.HORIZONTAL) if (pocket(level, cell.relative(d), cell)) dig.ownAir.add(cell.relative(d));
                pickupUntil = level.getGameTime() + PICKUP_WAIT;
            }
            case NO_TOOL, NO_HAND, FULL, STUCK -> { dig.forget(); return spend(stand); }
        }
        return true;
    }

    private boolean spend(BlockPos stand) {
        spentAt = stand.immutable();
        spentBare = bare;
        dug.clear();
        return false;
    }

    /**
     * The next cell of a niche beside the stand: feet then head, the nearer side first, deeper along the same side. A cell that may not be
     * cut ends that side's niche, not the search: at a breach the air of the cave is often beside one side only, and a search that stopped
     * there left the other side untried and the cave with nothing to seal it (runs fin3-s7/void and fin3-s7/water stopped on such caves).
     */
    private BlockPos nextCell(ServerLevel level, BlockPos stand, List<Direction> sides) {
        sides:
        for (Direction side : sides) {
            for (int depth = 1; depth <= NICHE_DEPTH; depth++) {
                BlockPos feet = stand.relative(side, depth);
                for (BlockPos cell : List.of(feet, feet.above())) {
                    if (dug.contains(cell)) continue;
                    if (CompanionShaftPlan.open(level, cell)) break;
                    if (diggable(level, stand, cell)) return cell;
                    continue sides;
                }
            }
        }
        return null;
    }

    /** Plain rock all round, bar the stand's own column and the niche already cut. */
    private boolean diggable(ServerLevel level, BlockPos stand, BlockPos cell) {
        if (!level.hasChunkAt(cell) || CompanionShaftPlan.assess(level, stand, List.of(cell), List.of(), w.mine.seals()).kind() != CompanionShaftPlan.Kind.OK) return false;
        for (Direction d : Direction.values()) {
            BlockPos next = cell.relative(d);
            boolean mine = dug.contains(next) || next.getX() == stand.getX() && next.getZ() == stand.getZ() && next.getY() >= stand.getY() && next.getY() <= stand.getY() + 2;
            if (!mine && (!level.hasChunkAt(next) || CompanionShaftPlan.open(level, next))) return false;
        }
        return true;
    }

    /**
     * The next cell with air beside it that may go all the same: feet and head each on its own, deeper only where both are open (through a hole
     * one block high he does not see the cell behind).
     * ponytail: the cells of the mine are gathered anew every tick of such a cut, some 50 microseconds; keep them for the stand if a big mine ever shows in a profile.
     */
    private BlockPos cellBesideAir(ServerLevel level, BlockPos stand, List<Direction> sides, List<BlockPos> advance) {
        if (!level.hasChunksAt(stand.offset(-AROUND, 0, -AROUND), stand.offset(AROUND, 0, AROUND))) return null;
        Set<BlockPos> air = airAround(level, stand, advance);
        for (Direction side : sides) {
            boolean through = true;
            for (int depth = 1; through && depth <= NICHE_DEPTH; depth++) {
                BlockPos feet = stand.relative(side, depth);
                for (BlockPos cell : List.of(feet, feet.above())) {
                    if (CompanionShaftPlan.open(level, cell)) continue;
                    if (opensNothing(level, stand, cell, air)) return cell;
                    through = false;
                }
            }
        }
        return null;
    }

    /** His own air near the stand that is open to him: old stairs behind a plug are not, whatever has come into them since. */
    private Set<BlockPos> airAround(ServerLevel level, BlockPos stand, List<BlockPos> advance) {
        Set<BlockPos> mine = dig.mineAir(advance), air = new HashSet<>();
        for (BlockPos cell : CompanionShaftPlan.column(stand)) if (CompanionShaftPlan.open(level, cell)) air.add(cell);
        Deque<BlockPos> queue = new ArrayDeque<>(air);
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            for (Direction d : Direction.values()) {
                BlockPos next = at.relative(d);
                if (next.distManhattan(stand) <= AROUND && (mine.contains(next) || w.mine.dug().contains(next)) && CompanionShaftPlan.open(level, next) && air.add(next)) queue.add(next);
            }
        }
        return air;
    }

    /**
     * Nothing can come to him through the hole of this cell that could not before. Over it is rock (else it is a floor, of a step or a cave), under it
     * rock or his own air. Beside it, besides rock and his own {@code air}, only a pocket of one block, or a cell of a cave his air touches already:
     * the plug laid there shuts both, and until then the hole is one block high. His plugs and what a player set stay.
     */
    private boolean opensNothing(ServerLevel level, BlockPos stand, BlockPos cell, Set<BlockPos> air) {
        boolean hollow = CompanionShaftPlan.open(level, cell.below());
        if (CompanionShaftPlan.open(level, cell.above()) || hollow && !air.contains(cell.below()) || w.mine.seals().contains(cell)) return false;
        if (CompanionShaftPlan.assess(level, stand, List.of(cell), List.of(), w.mine.seals()).kind() != CompanionShaftPlan.Kind.OK) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos next = cell.relative(d);
            if (!CompanionShaftPlan.open(level, next) || air.contains(next) || pocket(level, next, cell)) continue;
            if (hollow || Direction.stream().noneMatch(side -> air.contains(next.relative(side)))) return false;
        }
        return !CompanionPlayerBuilds.get(level.getServer()).anyonesPlaced(level).test(cell);
    }

    /** One block of air shut in all round but for {@code cell}, no liquid beside it. */
    private static boolean pocket(ServerLevel level, BlockPos pos, BlockPos cell) {
        if (!CompanionShaftPlan.open(level, pos)) return false;
        for (Direction d : Direction.values()) {
            BlockPos next = pos.relative(d);
            if (!next.equals(cell) && (CompanionShaftPlan.open(level, next) || !level.getFluidState(next).isEmpty())) return false;
        }
        return true;
    }
}
