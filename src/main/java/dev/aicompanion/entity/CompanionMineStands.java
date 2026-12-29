package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Set;

/** How the stairs of a mine are judged against the world, for {@link CompanionMineSite#verify}. */
final class CompanionMineStands {
    private CompanionMineStands() { }

    /** The place on the route (the entrance is 0, the stands follow) he stands at or beside, as the expedition finds it; 0 also when none is near, as then the whole stairs are judged. */
    static int routeNear(BlockPos entrance, List<BlockPos> stands, BlockPos here) {
        int best = 0;
        double bestDistance = CompanionMineSite.NEAR_STAND;
        for (int i = 0; i <= stands.size(); i++) {
            double distance = (i == 0 ? entrance : stands.get(i - 1)).distSqr(here);
            if (distance <= bestDistance) { best = i; bestDistance = distance; }
        }
        return best;
    }

    static boolean columnOpen(ServerLevel level, BlockPos stand, Set<BlockPos> temporary) {
        for (BlockPos cell : CompanionShaftPlan.column(stand)) if (!level.hasChunkAt(cell) || !CompanionShaftPlan.open(level, cell) && !temporary.contains(cell)) return false;
        return true;
    }

    /** The stand's column is open, or closed only by his own plug (a retreat leaves it; the next step takes it out) or a temporary block, and a floor holds under it. */
    static boolean closed(ServerLevel level, BlockPos stand, BlockPos previous, BlockPos plug, Set<BlockPos> temporary) {
        if (!level.hasChunkAt(stand)) return false;
        BlockPos floor = stand.below();
        if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return true;
        // A stand level with the one before it is the base of a tunnel, which is two cells high.
        List<BlockPos> column = stand.getY() == previous.getY() ? List.of(stand, stand.above()) : CompanionShaftPlan.column(stand);
        for (BlockPos cell : column) {
            if (!CompanionShaftPlan.open(level, cell) && !cell.equals(plug) && !temporary.contains(cell)) return true;
        }
        return false;
    }
}
