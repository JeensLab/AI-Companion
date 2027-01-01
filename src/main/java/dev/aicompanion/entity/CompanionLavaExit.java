package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.function.ToDoubleFunction;

/**
 * The way out of lava, ahead of every other goal: nothing else takes him out of it. The float lifts him but does not walk him, a work step
 * may stop caring for the ground once it has ended in a rest, and a fight holds the turn; in a minute of that he is dead. This goal runs at
 * priority -1 with the move flag only (the float goes on lifting him), walks him to the nearest cell he can stand on and then a few ticks
 * on, so that he is not stopped at the edge with the lava at his heel. Where every bank is over his head he sets a block into the lava by it,
 * as a player does, and climbs out onto that.
 */
final class CompanionLavaExit extends Goal {
    private static final int STEP_DOWN = 2, REPLAN_EVERY = 5, OUT_TICKS = 30, EDGE_PENALTY = 9;
    /** What a cell of lava on the straight way to a bank costs, against the squared distance: half a second in it is a burn and more fire. */
    private static final int CROSS_PENALTY = 25;
    private static final double CROSS_STEP = .25;
    private static final double[] BODY = {.1, .9, 1.7};
    static final int RADIUS = 6, STEP_UP = 1, JUMP_EVERY = 10;
    private static final double SPEED = 1.3, REACHED = .36;
    /** One block of the step in this many ticks, and the lowest block over the lava it can hang from: a bridge of his own lies one or two up. */
    private static final int BLOCK_EVERY = 4, HANG = 3;
    /** What a cell his own body is in costs as the step, against the squared distance: he draws off it first. */
    private static final int BODY_PENALTY = 4;

    private final CompanionEntity c;
    private BlockPos target, step;
    private long nextPlan, nextBlock;
    private int outTicks;

    CompanionLavaExit(CompanionEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** Lava in the cube of a cell and the cells around it: a cell he must not end a walk in, since a step to the side is a step into it. */
    static boolean beside(ServerLevel level, BlockPos cell) {
        for (BlockPos near : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))) {
            if (level.hasChunkAt(near) && level.getFluidState(near).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    @Override public boolean canUse() { return c.isAlive() && c.isInLava() && plan(); }

    @Override public boolean canContinueToUse() { return c.isAlive() && (target != null || step != null) && (c.isInLava() || outTicks < OUT_TICKS && !arrived()); }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void start() {
        nextPlan = c.level().getGameTime() + REPLAN_EVERY;
        outTicks = 0;
        c.getNavigation().stop();
    }

    @Override public void stop() { target = null; step = null; }

    /** The bank he wades to or, with none he can climb, the cell for a block of his own. */
    private boolean plan() {
        target = nearestOut();
        step = target == null ? stepCell() : null;
        return target != null || step != null;
    }

    @Override public void tick() {
        if (c.isInLava()) {
            outTicks = 0;
            if (c.level().getGameTime() >= nextPlan) {
                nextPlan = c.level().getGameTime() + REPLAN_EVERY;
                // No bank any more (it turned to lava): drop the old target rather than wade to it.
                plan();
            }
        } else outTicks++;
        if (target == null && step != null) { layStep(); return; }
        if (target == null) return;
        // The code outside the goals (the climb out of water, the death trip) steers him with the navigation: not during the exit.
        c.getNavigation().stop();
        // In lava a player holds «forward» full down; a mob's walking speed waded at less than half of that, and he burned a block from the bank.
        double speed = c.isInLava() ? 1 / c.getAttributeValue(Attributes.MOVEMENT_SPEED) : SPEED;
        c.getMoveControl().setWantedPosition(target.getX() + .5, target.getY(), target.getZ() + .5, speed);
        jumpToBank(c, target, JUMP_EVERY);
    }

    private boolean arrived() {
        return target != null && Math.hypot(c.getX() - (target.getX() + .5), c.getZ() - (target.getZ() + .5)) < REACHED && Math.abs(c.getY() - target.getY()) < 1;
    }

    /**
     * The nearest cell with a floor and no fluid, or of water with no lava in it or over it, that a straight line reaches; one beside lava counts as
     * farther than one clear of it, and one past more lava farther still (run s7-d1/retreat: the nearest bank lay across a spreading sheet, and he
     * burned to death on the way). Out of lava into water is out: runs void and restart of seed 7 (series h, 21.11), afloat in a lake under a lava
     * sheet, the only floor in reach lay across the sheet, the bank he came from two blocks up, and he waded into the lava to it.
     */
    BlockPos nearestOut() {
        ServerLevel level = (ServerLevel) c.level();
        BlockPos from = c.blockPosition();
        return nearest(c, STEP_DOWN, true, pos -> (beside(level, pos) ? EDGE_PENALTY : 0) + CROSS_PENALTY * crossed(level, from, pos));
    }

    /**
     * Game 30.12: a ghast knocked him off his own bridge, laid a block over the lava as a bridge is, and he burned two cells from it for
     * twenty seconds with a bag of cobblestone: the bridge was two blocks up. The nearest cell on top of the lava that a block holds in (it has
     * a solid side or floor, or hangs from the block over a cell beside it) and that he can stand on then. One his body is in is taken too, a little
     * dearer: off the very end of his bridge it is the only one, and he draws back half a step to set it (game 30.12: a minute in the lava, and dead).
     */
    BlockPos stepCell() {
        if (CompanionSeal.available(c) == 0) return null;
        ServerLevel level = (ServerLevel) c.level();
        BlockPos from = c.blockPosition(), best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos at : BlockPos.betweenClosed(from.offset(-RADIUS, 0, -RADIUS), from.offset(RADIUS, 1, RADIUS))) {
            double score = at.distSqr(from) + (inside(at) ? BODY_PENALTY : 0);
            if (score >= bestScore || !level.hasChunkAt(at) || !level.getFluidState(at).is(FluidTags.LAVA)
                    || !clear(level, at.above()) || !clear(level, at.above(2))) continue;
            BlockPos cell = at.immutable(), first = firstBlock(level, cell);
            if (first != null && open(c, from, cell.above())) { best = cell; bestScore = score; }
        }
        return best;
    }

    private boolean inside(BlockPos cell) { return c.getBoundingBox().intersects(new AABB(cell)); }

    /** Off the cell the step goes into, to the side he is on or, that one shut, to any open one: a block is not set where he floats. */
    private void drawOff(ServerLevel level) {
        Vec3 off = c.position().subtract(Vec3.atBottomCenterOf(step));
        BlockPos to = null;
        double best = -Double.MAX_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            double along = off.x * side.getStepX() + off.z * side.getStepZ();
            BlockPos cell = step.relative(side);
            if (along > best && !solid(level, cell) && !solid(level, cell.above())) { best = along; to = cell; }
        }
        if (to != null) c.getMoveControl().setWantedPosition(to.getX() + .5, c.getY(), to.getZ() + .5, 1 / c.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    private static boolean clear(ServerLevel level, BlockPos cell) {
        return level.getFluidState(cell).isEmpty() && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    /** What to set first for a block in this cell: the cell itself when something solid holds it, else the top free cell under a block over a side of it; null when nothing does. */
    private static BlockPos firstBlock(ServerLevel level, BlockPos cell) {
        for (Direction side : Direction.values()) if (side != Direction.UP && solid(level, cell.relative(side))) return cell;
        for (Direction side : Direction.Plane.HORIZONTAL) for (int up = 1; up <= HANG; up++) {
            BlockPos over = cell.relative(side).above(up);
            if (solid(level, over)) return over.below();
        }
        return null;
    }

    private static boolean solid(ServerLevel level, BlockPos cell) {
        return level.hasChunkAt(cell) && !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    /** Wades into reach of the step and sets its blocks one by one, standing still for it: a stride on and he floats in its cell himself. */
    private void layStep() {
        ServerLevel level = (ServerLevel) c.level();
        c.getNavigation().stop();
        BlockPos next = firstBlock(level, step);
        if (next == null) { step = null; return; }
        if (inside(step)) { drawOff(level); return; }
        if (c.getEyePosition().distanceTo(next.getCenter()) > CompanionSight.REACH) {
            c.getMoveControl().setWantedPosition(step.getX() + .5, step.getY() + 1, step.getZ() + .5, 1 / c.getAttributeValue(Attributes.MOVEMENT_SPEED));
            return;
        }
        if (level.getGameTime() < nextBlock) return;
        nextBlock = level.getGameTime() + BLOCK_EVERY;
        boolean set = (next.equals(step) ? CompanionSeal.place(c, next) : CompanionSeal.hang(c, next)).placed();
        if (set && next.equals(step)) plan();
    }

    /** The cells of lava a straight wade from {@code from} to {@code to} goes through at his feet, his own cell apart. */
    static int crossed(ServerLevel level, BlockPos from, BlockPos to) {
        Vec3 start = Vec3.atBottomCenterOf(from), end = Vec3.atBottomCenterOf(to);
        int steps = (int) Math.ceil(start.distanceTo(end) / CROSS_STEP), count = 0;
        BlockPos last = from;
        for (int i = 1; i <= steps; i++) {
            BlockPos cell = BlockPos.containing(start.lerp(end, (double) i / steps).add(0, .1, 0));
            if (cell.equals(last)) continue;
            last = cell;
            if (level.getFluidState(cell).is(FluidTags.LAVA)) count++;
        }
        return count;
    }

    /** The nearest standable cell in a straight line from him, by squared distance plus the penalty of the cell; {@code swim}: a swimmer's cell of water ({@link CompanionMiningNavigation#pickupStand}) is one too. */
    static BlockPos nearest(CompanionEntity c, int stepDown, boolean swim, ToDoubleFunction<BlockPos> penalty) {
        BlockPos from = c.blockPosition();
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) for (int dz = -RADIUS; dz <= RADIUS; dz++) for (int dy = -stepDown; dy <= STEP_UP; dy++) {
            BlockPos pos = from.offset(dx, dy, dz);
            double score = pos.distSqr(from);
            if (score >= bestScore || !(swim ? CompanionMiningNavigation.pickupStand(c, pos) : CompanionMiningNavigation.standable(c, pos))) continue;
            score += penalty.applyAsDouble(pos);
            if (score >= bestScore || !open(c, from, pos)) continue;
            best = pos;
            bestScore = score;
        }
        return best;
    }

    /** A bank a block over the fluid: the float's lift stops short of it, so the last push is a jump, as a player's. */
    static void jumpToBank(CompanionEntity c, BlockPos target, int every) {
        if (target.getY() > c.getY() && c.horizontalCollision && c.getDeltaMovement().y < .2 && c.tickCount >= c.nextWaterJump) {
            c.nextWaterJump = c.tickCount + every;
            c.setDeltaMovement(c.getDeltaMovement().x, c.jumpPower(), c.getDeltaMovement().z);
        }
    }

    /** No block between his middle and the cell's, and the line is one he can walk or wade: a wade is a straight line, not a route. */
    static boolean open(CompanionEntity c, BlockPos from, BlockPos to) {
        // From the height of a bank above him: a line up to one right beside runs through the very edge of its block, and he burned against it.
        Vec3 end = Vec3.atCenterOf(to), start = new Vec3(from.getX() + .5, Math.max(from.getY(), to.getY()) + .5, from.getZ() + .5);
        return c.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() == HitResult.Type.MISS
                && walkable(c.level(), from, to);
    }

    /**
     * Along the line, a floor or a fluid under his feet (a drop of one block is a step, not more), and room for his body, 0.6 wide and 1.8
     * tall, with nothing at the head: a hole or a lip across the way makes the bank farther than it looks. The last block and a half is at
     * the height of the bank, as the jump at the edge is.
     */
    private static boolean walkable(Level level, BlockPos from, BlockPos to) {
        Vec3 start = Vec3.atBottomCenterOf(from), end = Vec3.atBottomCenterOf(to);
        double flat = Math.hypot(end.x - start.x, end.z - start.z);
        if (flat < 1e-6) return true;
        double sideX = (start.z - end.z) / flat * .3, sideZ = (end.x - start.x) / flat * .3;
        int steps = (int) Math.ceil(flat / CROSS_STEP);
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps, x = start.x + (end.x - start.x) * t, z = start.z + (end.z - start.z) * t;
            double y = flat * (1 - t) < 1.5 ? end.y : start.y;
            for (int side = -1; side <= 1; side++) for (double up : BODY) {
                BlockPos cell = BlockPos.containing(x + sideX * side, y + up, z + sideZ * side);
                if (level.hasChunkAt(cell) && !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) return false;
            }
            BlockPos feet = BlockPos.containing(x, y + .1, z);
            if (!supports(level, feet.below()) && !supports(level, feet.below(2))) return false;
        }
        return true;
    }

    /** Something under the feet at this cell: a block with a collision shape, or water or lava he wades. */
    private static boolean supports(Level level, BlockPos cell) {
        return !level.getFluidState(cell).isEmpty() || !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }
}
