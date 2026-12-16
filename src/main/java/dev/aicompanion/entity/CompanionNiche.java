package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Room for a bench or a furnace on the one-wide stairs of his mine (ticket 170): no free cell by him, so a niche is cut in the side wall,
 * as a player does with a pickaxe, two blocks high with real swings and a real drop, and the block goes into it. What may be cut is
 * {@link CompanionDigging}'s to say (natural rock, nothing beside a liquid, no floor of his stairs, nothing of a building, a tool of his
 * for stone); a cell in line with the passage (the stairs go on there) is never a niche. Rock is not taken by hand.
 */
final class CompanionNiche {
    private static final int PATIENCE = 20 * 20, PICKUP_WAIT = 20 * 3, REMEMBERED = 16;

    private final CompanionEntity c;
    /** Its own swing: the one of the walk's digging is reset by the walk every tick it has no tunnel. */
    private final CompanionBlockBreaking breaking;
    /** The niche being cut (its feet cell) and the cell he cuts it from; null while none. */
    private BlockPos cell, stand;
    private int ticks;
    private long pickupUntil;
    /** The niches cut or refused so far: one cell is not tried twice. */
    private final List<BlockPos> tried = new ArrayList<>();

    CompanionNiche(CompanionEntity c) { this.c = c; breaking = new CompanionBlockBreaking(c); }

    /**
     * One tick toward room for the block: true while he is cutting (the caller waits), false when a cell is there to set it in, or when there is
     * no niche to cut (the caller's refusal stands).
     */
    boolean step(Block block) {
        if (!(c.level() instanceof ServerLevel level) || !c.mineSite().exists() || c.getTarget() != null || level.canSeeSky(c.blockPosition())) return drop();
        if (cell != null && !c.blockPosition().equals(stand)) drop();
        if (cell == null) {
            if (level.getGameTime() < pickupUntil && c.hasPendingLoot()) return true;
            if (c.placement.findPlacementPosition(level, block, c.blockPosition(), pos -> true) != null) return false;
            cell = pick(level);
            if (cell == null) return false;
            stand = c.blockPosition();
            ticks = 0;
        }
        return cut(level);
    }

    /** The side cell of the stand that may be cut, none when the walls will not do. */
    private BlockPos pick(ServerLevel level) {
        BlockPos here = c.blockPosition();
        CompanionDigging rules = new CompanionDigging(c, level, true);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos feet = here.relative(side), behind = here.relative(side.getOpposite());
            if (tried.contains(feet) || CompanionShaftPlan.open(level, feet) || feet.equals(c.work.exitCell) || c.work.quarrySupports.contains(feet.below())) continue;
            // Rock on both sides: the passage runs across this wall, not through it.
            if (CompanionShaftPlan.open(level, behind) || CompanionShaftPlan.open(level, behind.above())) continue;
            if (rules.column(feet.getX(), feet.getY(), feet.getZ()) == null) continue;
            if (tried.size() >= REMEMBERED) tried.remove(0);
            tried.add(feet.immutable());
            return feet.immutable();
        }
        return null;
    }

    /** One tick of the cut: the upper block, then the lower, each asked of the rules again at its break. */
    private boolean cut(ServerLevel level) {
        BlockPos next = !CompanionShaftPlan.open(level, cell.above()) ? cell.above() : !CompanionShaftPlan.open(level, cell) ? cell : null;
        if (next == null) {
            finish();
            pickupUntil = level.getGameTime() + PICKUP_WAIT;
            return c.hasPendingLoot();
        }
        if (++ticks > PATIENCE) return drop();
        BlockState state = level.getBlockState(next);
        c.takeToolForBlock(state);
        ItemStack tool = c.getMainHandItem();
        if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) return drop();
        if (!breaking.tick(level, next)) return true;
        if (new CompanionDigging(c, level, true).column(cell.getX(), cell.getY(), cell.getZ()) == null) return drop();
        var drops = CompanionTools.drops(state, level, next, null, c, tool);
        if (!level.destroyBlock(next, false, c, 512)) return drop();
        CompanionTools.wearOnBreak(tool, level, state, next, c);
        c.dropHarvest(next, drops);
        breaking.reset();
        return true;
    }

    private void finish() {
        cell = stand = null;
        ticks = 0;
        c.putToolAway();
    }

    /** The cut is given up (or was never begun): the cracks go, the tool goes back, the cell is not tried again. */
    private boolean drop() {
        if (cell != null) {
            if (breaking.busy()) breaking.reset();
            finish();
        }
        return false;
    }
}
