package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.Tags;

import java.util.List;
import java.util.Set;

/**
 * The ground of the stairs down to the stronghold (CompanionStairsDown): it may lie under a desert beside the sea (game 26.12: an island of
 * sand right over the portal's room), where the diamond mine's entrance is not to be had. Sand and sandstone are dug through too.
 */
final class CompanionDescentGround {
    /** No water this near the first step, as for a mine. */
    private static final int DRY = 6;
    /** As far as a place to begin is looked for, one ring a tick. */
    static final int FARTHEST = 64;
    /** Up a cliff or down one there is seldom a way to it. */
    private static final int CLIMB = 24;
    /** How high a stack of sand over the way is cleared. */
    private static final int STACK = 6;

    private CompanionDescentGround() { }

    /** Ground the diamond mine leaves alone and these stairs cut. */
    static boolean soft(BlockState state) {
        return state.is(Tags.Blocks.SANDSTONE_BLOCKS) && !CompanionBuildings.crafted(state) && !worked(state) || state.is(BlockTags.SAND) || state.is(Tags.Blocks.GRAVELS)
                || state.is(BlockTags.TERRACOTTA);
    }

    /** Sandstone a mason shaped: a village's house or a temple, not the ground. */
    private static boolean worked(BlockState state) {
        return state.is(Blocks.SMOOTH_SANDSTONE) || state.is(Blocks.CUT_SANDSTONE) || state.is(Blocks.CHISELED_SANDSTONE)
                || state.is(Blocks.SMOOTH_RED_SANDSTONE) || state.is(Blocks.CUT_RED_SANDSTONE) || state.is(Blocks.CHISELED_RED_SANDSTONE);
    }

    /** Lava beside the sand or gravel over these cells, or lying on it: what is taken out, or falls, lets it in. */
    static boolean lavaBehind(ServerLevel level, List<BlockPos> cells) {
        for (BlockPos cell : cells) for (int up = 0; up <= 32; up++) {
            BlockPos pos = cell.above(up);
            if (level.getBlockState(pos).getBlock() instanceof FallingBlock) {
                for (Direction side : Direction.values()) if (level.getFluidState(pos.relative(side)).is(FluidTags.LAVA)) return true;
            } else if (up > 0) break;
        }
        return false;
    }

    /** Sand or gravel over the way ahead or about it: after a block is taken it may only now begin to fall. */
    static boolean falling(ServerLevel level, BlockPos at) {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 5, 2)))
            if (level.getBlockState(pos).getBlock() instanceof FallingBlock) return true;
        return false;
    }

    /** «на восток»: which way {@code to} lies from {@code from}. */
    static String side(BlockPos from, BlockPos to) {
        String[] names = {"восток", "юго-восток", "юг", "юго-запад", "запад", "северо-запад", "север", "северо-восток"};
        double turn = Math.atan2(to.getZ() - from.getZ(), to.getX() - from.getX()) / (Math.PI / 4);
        return "на " + names[Math.floorMod((int) Math.round(turn), 8)];
    }

    /** Water at the cell, beside it or one block of roof over it: the sea is not dug up to. */
    static boolean wet(ServerLevel level, BlockPos cell) {
        for (BlockPos pos : List.of(cell, cell.north(), cell.south(), cell.west(), cell.east(), cell.above(), cell.above(2)))
            if (level.getFluidState(pos).is(FluidTags.WATER)) return true;
        return false;
    }

    /** A block of sand or gravel on its way to fill one of these cells, one he can see to break from where he stands; null when there is none. */
    static BlockPos loose(CompanionEntity owner, ServerLevel level, List<BlockPos> cells) {
        var eye = owner.getEyePosition();
        for (BlockPos cell : cells) {
            if (!(level.getBlockState(cell.above()).getBlock() instanceof FallingBlock)) continue;
            for (int up = STACK; up >= 0; up--) {
                BlockPos pos = cell.above(up);
                if (level.getBlockState(pos).getBlock() instanceof FallingBlock && !wet(level, pos) && eye.distanceTo(pos.getCenter()) <= CompanionSight.REACH
                        && CompanionMiningNavigation.visible(owner, eye, pos)) return pos;
            }
        }
        return null;
    }

    /** The first place to begin the stairs on the ring {@code r} blocks from {@code from}: dry, open, on the game's own ground; null with none. */
    static CompanionShaftPlan.Entrance onRing(ServerLevel level, BlockPos from, int r, Set<BlockPos> refused) {
        var builds = CompanionPlayerBuilds.get(level.getServer());
        var theirs = builds.anyonesPlaced(level).or(builds.anyonesSites(level));
        int step = r <= 16 ? 2 : 4;
        for (int dx = -r; dx <= r; dx += step) for (int dz = -r; dz <= r; dz += step) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r || !level.hasChunkAt(from.offset(dx, 0, dz))) continue;
            BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.offset(dx, 0, dz));
            if (Math.abs(feet.getY() - from.getY()) <= CLIMB && !refused.contains(feet) && !theirs.test(feet.below()) && fit(level, feet))
                for (Direction way : Direction.Plane.HORIZONTAL) if (free(level, feet, way)) return new CompanionShaftPlan.Entrance(feet, way);
        }
        return null;
    }

    private static boolean fit(ServerLevel level, BlockPos feet) {
        BlockState floor = level.getBlockState(feet.below());
        if (!(CompanionOre.tunnelable(floor) || soft(floor)) || !CompanionShaftPlan.columnOpen(level, feet)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-DRY, -2, -DRY), feet.offset(DRY, 2, DRY)))
            if (!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty()) return false;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -3, -2), feet.offset(2, 3, 2))) if (CompanionShaftPlan.built(level, pos) || worked(level.getBlockState(pos))) return false;
        // Ground goes on down: a flat roof has the house's air under it.
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -3, -1), feet.offset(1, -1, 1))) if (level.getBlockState(pos).isAir()) return false;
        return true;
    }

    /** The first three steps that way have no building in them. */
    private static boolean free(ServerLevel level, BlockPos feet, Direction way) {
        BlockPos stand = feet;
        for (int k = 0; k < 3; k++) {
            stand = CompanionShaftPlan.nextStand(stand, way);
            for (BlockPos cell : CompanionShaftPlan.column(stand)) if (!level.hasChunkAt(cell) || CompanionShaftPlan.built(level, cell) || wet(level, cell)) return false;
        }
        return true;
    }
}
