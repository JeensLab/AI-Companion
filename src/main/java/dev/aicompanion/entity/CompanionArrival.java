package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Where a companion may appear by the player: on a summon and on his return after a death. */
final class CompanionArrival {
    private static final int[][] SIDES = {{1, 1}, {1, 0}, {0, 1}, {-1, 0}, {0, -1}, {-1, -1}, {1, -1}, {-1, 1}, {0, 0}};

    /** How far from a diving player a place to breathe is looked for, and how many cells the look may visit. */
    private static final int NEAR = 12, LOOKED = 12000;

    private CompanionArrival() { }

    /**
     * Where a summon puts him: beside the player where his body is free, out of any fluid and on something to stand on that does not
     * hurt him; the player's own cell last; null if there is no such place. Review 29.10: by a bridge over lava or the void he would fall, and everything he carries
     * with him; in the game 29.10 a player standing in lava (creative) had him put into it, where he died.
     */
    static Vec3 beside(ServerPlayer player) { return beside(player.serverLevel(), player.position()); }

    /**
     * Where he comes back after his death; null while he has to wait, or he would die again at once: the player is dead or a spectator,
     * or has only lava, the void or empty air round him. A swimmer or a boat gets him into the water, where all of his body is free.
     * Not deep under it: by a player who dives he comes back where he can breathe (ticket 456: beside one on the bed of the sea he drowned
     * twice more in twenty seconds).
     */
    static Vec3 back(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return null;
        ServerLevel level = player.serverLevel();
        // A rider's own place is up in the saddle, over nothing: what he rides is what stands on the ground or floats.
        Vec3 at = player.getRootVehicle().position();
        Vec3 ground = beside(level, at);
        if (ground != null) return ground;
        if (!inWater(level, at)) return null;
        // His eyes are 1.62 over his feet. Under water there with no air right over them, by the player is no place to come back to;
        // a head a little under the surface bobs up at once.
        if (inWater(level, at.add(0, 1.62, 0)) && !level.getBlockState(BlockPos.containing(at.add(0, 2.62, 0))).isAir())
            return breathing(level, BlockPos.containing(at));
        if (roomInWater(level, at)) return at;
        // A swimmer fits under a roof that the companion, who comes upright, does not: open water right by him, or he waits.
        for (int[] side : SIDES) {
            Vec3 by = at.add(side[0], 0, side[1]);
            if (inWater(level, by) && roomInWater(level, by)) return by;
        }
        return null;
    }

    /**
     * The nearest place to breathe, by the cells a swimmer passes from the diving player: a shore, the top of the water, a dry cell.
     * With none that near, the top of the water straight over the player. Null under a roof with neither: he waits till the player is out.
     */
    private static Vec3 breathing(ServerLevel level, BlockPos from) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(from));
        Set<BlockPos> seen = new HashSet<>(queue);
        while (!queue.isEmpty() && seen.size() < LOOKED) {
            BlockPos p = queue.poll();
            Vec3 at = Vec3.atBottomCenterOf(p);
            if (breathes(level, p, at)) return at;
            for (Direction side : Direction.values()) {
                BlockPos next = p.relative(side);
                if (Math.abs(next.getX() - from.getX()) <= NEAR && Math.abs(next.getY() - from.getY()) <= NEAR && Math.abs(next.getZ() - from.getZ()) <= NEAR
                        && level.hasChunkAt(next) && open(level, next) && seen.add(next)) queue.add(next);
            }
        }
        for (BlockPos p = from; p.getY() < level.getMaxBuildHeight() && open(level, p); p = p.above()) {
            Vec3 at = Vec3.atBottomCenterOf(p);
            if (breathes(level, p, at)) return at;
        }
        return null;
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && !level.getFluidState(p).is(FluidTags.LAVA);
    }

    /** His body is free and unhurt there, his eyes out of the water, and under him water to float in or something to stand on. */
    private static boolean breathes(ServerLevel level, BlockPos p, Vec3 at) {
        if (!level.noCollision(body(at)) || !harmless(level, at) || inWater(level, at.add(0, 1.62, 0))) return false;
        return inWater(level, at) ? !overMagma(level, p) : !level.noCollision(new AABB(at.x - .3, at.y - .2, at.z - .3, at.x + .3, at.y, at.z + .3));
    }

    private static boolean inWater(ServerLevel level, Vec3 at) { return level.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER); }

    /** No block in his body, nothing that hurts and no magma down the water; the boat the player sits in does not count. */
    private static boolean roomInWater(ServerLevel level, Vec3 at) {
        return !level.getBlockCollisions(null, body(at)).iterator().hasNext() && harmless(level, at)
                && BlockPos.betweenClosedStream(body(at)).noneMatch(cell -> overMagma(level, cell));
    }

    /** Magma at the bottom of this water: its bubble column drags him down onto it. */
    private static boolean overMagma(ServerLevel level, BlockPos cell) {
        BlockPos.MutableBlockPos down = cell.mutable();
        while (level.getFluidState(down).is(FluidTags.WATER)) down.move(Direction.DOWN);
        return level.getBlockState(down).is(Blocks.MAGMA_BLOCK);
    }

    /**
     * Nothing in his body or under the whole area of his feet burns or pricks him, or takes him away at once, as a portal does. Review
     * 23.12: at a step he was put on magma and died again. Only the cells he touches, unlike CompanionFootwork.harmless with its ring
     * round them: a summon beside a campfire still works.
     */
    private static boolean harmless(ServerLevel level, Vec3 at) {
        return BlockPos.betweenClosedStream(body(at).expandTowards(0, -.2, 0)).noneMatch(cell -> {
            BlockState state = level.getBlockState(cell);
            return state.getFluidState().is(FluidTags.LAVA) || state.is(Blocks.MAGMA_BLOCK) || state.is(BlockTags.PORTALS) || CompanionFootwork.hurts(state);
        });
    }

    private static Vec3 beside(ServerLevel level, Vec3 center) {
        for (int[] side : SIDES) {
            Vec3 at = center.add(side[0], 0, side[1]);
            AABB body = body(at);
            if (level.noCollision(body) && !level.containsAnyLiquid(body) && harmless(level, at) && !level.noCollision(new AABB(at.x - .3, at.y - .2, at.z - .3, at.x + .3, at.y, at.z + .3)))
                return at;
        }
        return null;
    }

    private static AABB body(Vec3 at) { return AICompanionMod.COMPANION.get().getDimensions().makeBoundingBox(at); }
}
