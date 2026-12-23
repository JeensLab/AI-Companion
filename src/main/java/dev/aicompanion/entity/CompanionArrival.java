package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where a companion may appear by the player: on a summon and on his return after a death. */
final class CompanionArrival {
    private static final int[][] SIDES = {{1, 1}, {1, 0}, {0, 1}, {-1, 0}, {0, -1}, {-1, -1}, {1, -1}, {-1, 1}, {0, 0}};

    private CompanionArrival() { }

    /**
     * Where a summon puts him: beside the player where his body is free, out of any fluid and on something to stand on; the player's own
     * cell last; null if there is no such place. Review 29.10: by a bridge over lava or the void he would fall, and everything he carries
     * with him; in the game 29.10 a player standing in lava (creative) had him put into it, where he died.
     */
    static Vec3 beside(ServerPlayer player) { return beside(player.serverLevel(), player.position()); }

    /**
     * Where he comes back after his death; null while he has to wait, or he would die again at once: the player is dead or a spectator,
     * or has only lava, the void or empty air round him. A swimmer or a boat gets him into the water, where all of his body is free.
     */
    static Vec3 back(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return null;
        ServerLevel level = player.serverLevel();
        // A rider's own place is up in the saddle, over nothing: what he rides is what stands on the ground or floats.
        Vec3 at = player.getRootVehicle().position();
        Vec3 ground = beside(level, at);
        if (ground != null) return ground;
        if (!inWater(level, at)) return null;
        if (roomInWater(level, at)) return at;
        // A swimmer fits under a roof that the companion, who comes upright, does not: open water right by him, or he waits.
        for (int[] side : SIDES) {
            Vec3 by = at.add(side[0], 0, side[1]);
            if (inWater(level, by) && roomInWater(level, by)) return by;
        }
        return null;
    }

    private static boolean inWater(ServerLevel level, Vec3 at) { return level.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER); }

    /** No lava and no block in his body; the boat the player sits in does not count. */
    private static boolean roomInWater(ServerLevel level, Vec3 at) {
        return !level.getBlockCollisions(null, body(at)).iterator().hasNext()
                && BlockPos.betweenClosedStream(body(at)).noneMatch(cell -> level.getFluidState(cell).is(FluidTags.LAVA));
    }

    private static Vec3 beside(ServerLevel level, Vec3 center) {
        for (int[] side : SIDES) {
            Vec3 at = center.add(side[0], 0, side[1]);
            AABB body = body(at);
            if (level.noCollision(body) && !level.containsAnyLiquid(body) && !level.noCollision(new AABB(at.x - .3, at.y - .2, at.z - .3, at.x + .3, at.y, at.z + .3)))
                return at;
        }
        return null;
    }

    private static AABB body(Vec3 at) { return AICompanionMod.COMPANION.get().getDimensions().makeBoundingBox(at); }
}
