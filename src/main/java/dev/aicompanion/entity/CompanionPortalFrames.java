package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The frame of a Nether portal. The one he builds is the smallest, without its corners and set into the ground; the one a player leaves
 * standing unlit may be of any size the game lights and stand on the ground (road to the End, 25.12: he saw no frame in it and began a second).
 */
final class CompanionPortalFrames {
    /** The bottom of a standing frame is looked for this far below and above the player's feet; a player's reach for the block he strikes. */
    private static final int LEVELS = 4;
    private static final double REACH = 4.5;

    private CompanionPortalFrames() { }

    /** Its column 0 stands on {@code base}, it runs {@code along}, the way in is on the {@code front} side; the opening is {@code wide} by {@code high}. */
    record Frame(BlockPos base, Direction along, Direction front, int wide, int high) {
        Frame(BlockPos base, Direction along, Direction front) { this(base, along, front, 2, 3); }

        BlockPos cell(int i, int j) { return base.relative(along, i).above(j); }
        /** In the order he sets them: the bottom in the ground, the columns from below, the top. */
        List<BlockPos> obsidian() {
            List<BlockPos> cells = new ArrayList<>();
            for (int i = 1; i <= wide; i++) cells.add(cell(i, 0));
            for (int j = 1; j <= high; j++) cells.add(cell(0, j));
            for (int j = 1; j <= high; j++) cells.add(cell(wide + 1, j));
            for (int i = 1; i <= wide; i++) cells.add(cell(i, high + 1));
            return cells;
        }
        List<BlockPos> inside() {
            List<BlockPos> cells = new ArrayList<>();
            for (int j = 1; j <= high; j++) for (int i = 1; i <= wide; i++) cells.add(cell(i, j));
            return cells;
        }
        AABB opening() { return new AABB(cell(1, 1)).minmax(new AABB(cell(wide, high))); }
        BlockPos fire() { return cell(1, 1); }
        AABB box() { return new AABB(cell(0, 0)).minmax(new AABB(cell(wide + 1, high + 1))); }
    }

    /** The nearest whole and empty frame by the player, as the game itself would light it, that he can come up to; null when none stands there. */
    static Frame standing(CompanionEntity c, ServerLevel level, BlockPos center, int radius) {
        Frame best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos cell : BlockPos.betweenClosed(center.offset(-radius, -LEVELS, -radius), center.offset(radius, LEVELS, radius))) {
            double far = cell.distSqr(center);
            if (far >= nearest || !level.hasChunkAt(cell) || !level.getBlockState(cell).isAir() || !level.getBlockState(cell.below()).is(Blocks.OBSIDIAN)) continue;
            for (Direction along : new Direction[]{Direction.EAST, Direction.SOUTH}) {
                if (!new PortalShape(level, cell, along.getAxis()).isValid()) continue;
                BlockPos column = cell.relative(along, -free(level, cell, along.getOpposite()));
                int wide = free(level, column.relative(along), along), high = free(level, column.relative(along), Direction.UP);
                Direction front = along.getClockWise();
                if (c.position().subtract(Vec3.atCenterOf(column)).dot(Vec3.atLowerCornerOf(front.getNormal())) < 0) front = front.getOpposite();
                Frame frame = new Frame(column.below(), along, front, wide, high);
                // A mod's frame of other blocks is not his to light: he knows obsidian only.
                if (!frame.obsidian().stream().allMatch(at -> level.getBlockState(at).is(Blocks.OBSIDIAN)) || stands(c, frame).isEmpty()) continue;
                best = frame;
                nearest = far;
            }
        }
        return best;
    }

    /** Steps from this cell of the opening to the block that ends it. */
    private static int free(ServerLevel level, BlockPos from, Direction side) {
        int steps = 1;
        while (steps < PortalShape.MAX_WIDTH + 1 && level.getBlockState(from.relative(side, steps)).isAir()) steps++;
        return steps;
    }

    /** Cells on either side of a whole frame from which his hand reaches the bottom he strikes. */
    static Set<BlockPos> stands(CompanionEntity c, Frame f) {
        Set<BlockPos> cells = new HashSet<>();
        for (int i = 0; i <= 3; i++) for (int d = 1; d <= 3; d++) for (int dy = -2; dy <= 1; dy++) for (Direction side : new Direction[]{f.front(), f.front().getOpposite()}) {
            BlockPos stand = f.cell(i, 1).relative(side, d).above(dy);
            if (CompanionMiningNavigation.standable(c, stand)
                    && new AABB(f.fire()).distanceToSqr(Vec3.atBottomCenterOf(stand).add(0, c.getEyeHeight(), 0)) <= REACH * REACH) cells.add(stand);
        }
        return cells;
    }

    /** The player began it on the ground, not in it: his bottom row stands there, and the way in is a step up. */
    static boolean raised(ServerLevel level, Frame f) {
        for (int i = 1; i <= 2; i++) if (!level.hasChunkAt(f.cell(i, 0)) || !level.getBlockState(f.cell(i, 0)).is(Blocks.OBSIDIAN)) return false;
        return CompanionPortalBuild.free(level, f.cell(1, 0).relative(f.front())) && CompanionPortalBuild.free(level, f.cell(2, 0).relative(f.front()));
    }

    /** «На север», «на юго-запад»: where the cell lies from the other, as he says it (north is −z). */
    static String where(BlockPos from, BlockPos to) {
        String[] names = {"на юг", "на юго-запад", "на запад", "на северо-запад", "на север", "на северо-восток", "на восток", "на юго-восток"};
        double angle = Math.toDegrees(Math.atan2(-(to.getX() - from.getX()), to.getZ() - from.getZ()));
        return names[Math.floorMod(Math.round(angle / 45), 8)];
    }

    /**
     * What a new frame keeps two blocks off: the chests about the cell and about him, and his own stairs — a frame set over their head shut him in the mine
     * (GameTest 31.12: two obsidian in the ground over the third step, and no way up to set the rest).
     */
    static List<BlockPos> keptClear(CompanionEntity c, ServerLevel level, BlockPos center, int reach) {
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos about : new HashSet<>(List.of(center, c.blockPosition()))) {
            for (BlockPos pos : c.work.chests.blockEntitiesNear(level, about, reach)) if (level.getBlockEntity(pos) instanceof net.minecraft.world.Container) cells.add(pos);
            if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) for (BlockPos stand : c.mineSite().stands()) if (stand.closerThan(about, reach + 4)) cells.add(stand);
        }
        return cells;
    }
}
