package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Stone for a bridge, dug by the shore as a player does it: all he reaches from where he stands, one block after another, then on to the next
 * wall or bit of floor, ring by ring round him. Not the gather of an order (CompanionPicking): that one looks over everything within the
 * search radius, and all of the Nether is netherrack. Here a tick looks at no more than a few hundred cells, cheap questions first.
 */
final class CompanionBridgeStone {
    /** What the arm reaches from where the eyes are. */
    private static final double REACH = 4.2;
    /** Rings round him looked over for the next wall, no farther than this; so many cells a tick. */
    private static final int RINGS = 32, PER_TICK = 300;
    /** No step nearer to the wall he goes to for so long: that one is left. */
    private static final int WALK = 20 * 10;
    /** A pickaxe is not dug to pieces for a bridge: with so few blows left in it he stops. */
    private static final int SPARE = 12;

    /** Offsets from his feet the arm may reach, walls first (nearest first), the floor after. */
    private static final List<BlockPos> ARM = arm();

    private final CompanionEntity c;
    private CompanionDigging rules;
    private BlockPos cell, stand, centre;
    private int ring, index, height, bottom, batch;
    private static final int BATCH = 12;
    private long walking;
    private final Set<BlockPos> left = new HashSet<>();

    CompanionBridgeStone(CompanionEntity c) { this.c = c; }

    /** A new dig from where he is. */
    void start(ServerLevel level) {
        rules = new CompanionDigging(c, level, true);
        cell = stand = centre = null;
        // One layer of the shore and no deeper: under it he dug himself pits he did not get out of, by a sea below its surface.
        bottom = c.blockPosition().getY() - 1;
        left.clear();
    }

    /** Nothing under this height is dug (after {@link #start}). */
    void noLowerThan(int y) { bottom = y; }

    void stop() {
        cell = stand = centre = null;
        c.dirtBreaking.reset();
        c.putToolAway();
    }

    /** One tick of it; false when there is nothing more he can dig here. */
    boolean tick(ServerLevel level) {
        // Going for what he has dug already (CompanionLoot): the arm waits.
        if (c.loot.chaseTarget() != null) return true;
        // So many dug, and they are picked up first: he went on till they were in the bag, and wore his pickaxe on twice what he needed.
        if (batch >= BATCH) { if (c.loot.hasPending()) return true; batch = 0; }
        if (cell != null && (!stone(level, level.getBlockState(cell)) || !within(cell))) { cell = null; c.dirtBreaking.reset(); }
        if (cell == null && c.onGround()) cell = atHand(level);
        if (cell != null) { centre = stand = null; return dig(level); }
        return walk(level);
    }

    private boolean dig(ServerLevel level) {
        c.getNavigation().stop();
        c.getLookControl().setLookAt(cell.getX() + .5, cell.getY() + .5, cell.getZ() + .5, 30, 40);
        BlockState state = level.getBlockState(cell);
        c.takeToolForBlock(state);
        ItemStack tool = c.getMainHandItem();
        // Netherrack by hand gives nothing, and his last blows are not spent on it.
        if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state) || tool.isDamageableItem() && (!CompanionDigging.his(c, tool) || tool.getMaxDamage() - tool.getDamageValue() <= SPARE)) return false;
        if (!c.dirtBreaking.tick(level, cell)) return true;
        var drops = CompanionTools.drops(state, level, cell, null, c, tool);
        BlockPos at = cell;
        cell = null;
        c.dirtBreaking.reset();
        if (!((CompanionNavigation) c.getNavigation()).breakOwn(at, () -> level.destroyBlock(at, false, c, 512))) { left.add(at); return true; }
        c.loot.broke(at);
        batch++;
        CompanionTools.wearOnBreak(tool, level, state, at, c);
        c.dropHarvest(at, drops);
        return true;
    }

    /** The first block of the arm's reach that may be dug. */
    private BlockPos atHand(ServerLevel level) {
        BlockPos feet = c.blockPosition();
        var at = new BlockPos.MutableBlockPos();
        for (BlockPos off : ARM) {
            at.setWithOffset(feet, off);
            if (stone(level, level.getBlockState(at)) && within(at) && exposed(level, at) && may(level, at) && seen(level, at)) return at.immutable();
        }
        return null;
    }

    private boolean within(BlockPos pos) { return c.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= REACH * REACH; }

    private static boolean stone(ServerLevel level, BlockState state) {
        return level.dimension() == Level.NETHER ? state.is(Blocks.NETHERRACK) || state.is(Blocks.BASALT) || state.is(Blocks.BLACKSTONE)
                : state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK);
    }

    private static boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) if (level.getBlockState(pos.relative(side)).isAir()) return true;
        return false;
    }

    /** No floor of his own, nothing that holds lava or a drop back (a bridge is such), and the rules of every tunnel of his. */
    private boolean may(ServerLevel level, BlockPos pos) {
        if (left.contains(pos) || pos.getY() < bottom) return false;
        int feet = c.blockPosition().getY();
        if (pos.getY() < feet && Math.abs(pos.getX() + .5 - c.getX()) < .8 && Math.abs(pos.getZ() + .5 - c.getZ()) < .8) return false;
        if (level.getBlockState(pos.above()).getBlock() instanceof FallingBlock) return false;
        // What he digs must fall on a floor near under it: over lava or the void it is a bridge or a ledge, and its drop is lost.
        boolean floor = false;
        for (int down = 1; down <= 3 && !floor; down++) {
            BlockPos under = pos.below(down);
            if (!level.getFluidState(under).isEmpty()) return false;
            floor = !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
        }
        return floor && rules.mayBreak(pos, level.getBlockState(pos), false);
    }

    /** A bare face of it in sight: the middle of a floor block two steps away is behind the floor before it. */
    private boolean seen(ServerLevel level, BlockPos pos) {
        Vec3 eye = c.getEyePosition(), middle = Vec3.atCenterOf(pos);
        for (Direction side : Direction.values()) {
            Vec3 face = middle.relative(side, .48);
            if (!level.getBlockState(pos.relative(side)).isAir() || eye.subtract(face).dot(Vec3.atLowerCornerOf(side.getNormal())) <= 0) continue;
            if (level.clip(new ClipContext(eye, face, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getBlockPos().equals(pos)) return true;
        }
        return false;
    }

    /** To the next block out of reach: a cell beside it he can stand in and a whole way to that. */
    private boolean walk(ServerLevel level) {
        var nav = (CompanionNavigation) c.getNavigation();
        if (stand != null) {
            if (walking == 0) {
                Path way = nav.unhurried(Set.of(stand), 2 * RINGS);
                if (way == CompanionNavigation.BUSY) return true;
                if (way == null || !way.canReach()) { left.add(stand); stand = null; return true; }
                nav.moveTo(way, 1);
                walking = level.getGameTime();
                return true;
            }
            if (nav.isDone() || level.getGameTime() - walking > WALK) { left.add(stand); stand = null; }
            return true;
        }
        if (centre == null) { centre = c.blockPosition(); ring = 1; index = 0; height = 0; }
        for (int looked = 0; looked < PER_TICK; looked++) {
            if (ring > RINGS) return false;
            // The perimeter of the ring, four sides of 2 * ring columns, five heights in each.
            int side = index / (2 * ring), along = index % (2 * ring) - ring;
            int dx = side == 0 ? along : side == 1 ? ring : side == 2 ? -along : -ring;
            int dz = side == 0 ? -ring : side == 1 ? along : side == 2 ? ring : -along;
            BlockPos at = centre.offset(dx, height - 1, dz);
            if (++height == 5) { height = 0; if (++index == 8 * ring) { index = 0; ring++; } }
            if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ())) == null) continue;
            if (!stone(level, level.getBlockState(at)) || !exposed(level, at)) continue;
            BlockPos beside = beside(level, at);
            if (beside == null || !may(level, at)) continue;
            stand = beside;
            walking = 0;
            return true;
        }
        return true;
    }

    /** Where to stand to dig it: next to it, on it (a bit of floor), at its level or one or two under it. */
    private BlockPos beside(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) for (int down = -1; down <= 2; down++) {
            BlockPos feet = pos.relative(side).below(down);
            if (!left.contains(feet) && CompanionCourse.stands(level, feet) && !CompanionCourse.lavaNear(level, feet)) return feet;
        }
        return null;
    }

    private static List<BlockPos> arm() {
        List<BlockPos> all = new ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int y = -1; y <= 4; y++) for (int z = -4; z <= 4; z++) all.add(new BlockPos(x, y, z));
        all.sort(Comparator.<BlockPos>comparingInt(pos -> pos.getY() < 0 ? 1 : 0).thenComparingDouble(pos -> pos.getX() * pos.getX() + pos.getZ() * pos.getZ() + (pos.getY() - 1) * (pos.getY() - 1)));
        return all;
    }
}
