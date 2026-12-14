package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Where a dirt column goes for a block out of reach from the ground. */
final class CompanionScaffoldColumns {
    record Column(BlockPos ground, int levels, double score) { }
    /** The route cells of this tick went elsewhere: not «no column», ask again next tick. */
    static final Column BUSY = new Column(BlockPos.ZERO, 0, 0);
    private static final int ROOF_HEIGHT_VARIANTS = 2;
    private static final int[] ROOF_GROUND_LEVELS = {0, -1, 1, -2};

    private CompanionScaffoldColumns() { }

    /** Flower boxes outside the railing have no way back down. */
    static boolean insideBalcony(CompanionHouse house, BlockPos pos) {
        int x = pos.getX() - house.base.getX(), z = pos.getZ() - house.base.getZ();
        return x >= 2 && z >= 2 && x < house.loaded.sizeX() - 2 && z < house.loaded.sizeZ() - 2;
    }

    /** A single way up and back down the outside of the eaves. The ridge is hidden from below. */
    static boolean toRoof(CompanionHouse house, CompanionEntity owner, ServerLevel level) {
        int eaves = house.building.eaves();
        Set<BlockPos> bases = new java.util.HashSet<>();
        for (int i = house.placed.nextSetBit(0); i >= 0; i = house.placed.nextSetBit(i + 1)) {
            var edge = house.steps.get(i).pos();
            if (edge.getY() != house.base.getY() + eaves) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                var outside = edge.relative(side);
                int x = outside.getX() - house.base.getX(), z = outside.getZ() - house.base.getZ();
                if (x >= 0 && x < house.loaded.sizeX() && z >= 0 && z < house.loaded.sizeZ()) continue;
                for (int offset : ROOF_GROUND_LEVELS) {
                    var feet = outside.below(eaves - offset);
                    if (!level.hasChunkAt(feet) || !level.getFluidState(feet).isEmpty()
                            || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) continue;
                    if (level.noCollision(owner, new AABB(feet).expandTowards(0, eaves + 2 - offset, 0))) {
                        bases.add(feet);
                        break;
                    }
                }
            }
        }
        if (bases.isEmpty()) return false;
        int busy = owner.work.route.busyAnswers();
        var path = owner.work.route.toCells(bases);
        if (path == null) return owner.work.route.busyAnswers() != busy;
        var ground = path.getTarget();
        int levels = house.base.getY() + eaves + 1 - ground.getY();
        if (CompanionScaffold.supply(owner, house::stillNeeded) < levels) return false;
        house.scaffolds++;
        house.scaffold.climbToRoof(ground, levels, house::stillNeeded);
        return true;
    }

    /**
     * The lowest column of dirt, on ground he can walk to, from whose top the block (and its other half, if any) is placed: within reach,
     * in sight, off its cell. {@code floorY} is the level of the building's floor; {@code cells} the building's own cells; {@code tried} the
     * feet of the columns put up since the last block was set down: one that did not help is not put up again.
     */
    static Column find(CompanionHouse house, CompanionEntity owner, ServerLevel level, int floorY, BlockPos pos, BlockPos second, Set<BlockPos> cells, Set<BlockPos> tried, List<Integer> layer) {
        List<Column> options = new ArrayList<>();
        boolean roof = house.multiLoad() && pos.getY() > floorY + house.building.eaves() && !layer.isEmpty();
        int available = roof ? CompanionScaffold.supply(owner, house::stillNeeded) : 0;
        // A finished upper floor is also a possible base. The path to it still has to exist.
        int top = house.multiLoad() ? house.building.upperFloor() : 1;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -2; dy <= top; dy++) {
            BlockPos ground = new BlockPos(pos.getX() + dx, floorY + dy, pos.getZ() + dz);
            if (dy > 1 && !insideBalcony(house, ground)) continue;
            if (!level.hasChunkAt(ground) || cells.contains(ground) || tried.contains(ground) || !level.getBlockState(ground.below()).isFaceSturdy(level, ground.below(), Direction.UP)) continue;
            int highest = CompanionScaffold.MAX_HEIGHT;
            for (int levels = 1; levels <= highest; levels++) {
                BlockPos block = ground.above(levels - 1);
                // The column itself: free cells, not the building's.
                if (cells.contains(block) || !level.getFluidState(block).isEmpty() || !level.getBlockState(block).canBeReplaced() || !level.getBlockState(block).getCollisionShape(level, block).isEmpty()) break;
                BlockPos feet = ground.above(levels);
                if (cells.contains(feet) || cells.contains(feet.above()) || !level.hasChunkAt(feet.above()) || !level.noCollision(new AABB(feet.getX(), feet.getY(), feet.getZ(), feet.getX() + 1, feet.getY() + 2, feet.getZ() + 1))) continue;
                AABB body = new AABB(ground.getX() + .2, feet.getY(), ground.getZ() + .2, ground.getX() + .8, feet.getY() + owner.getBbHeight(), ground.getZ() + .8);
                if (body.intersects(new AABB(pos)) || second != null && body.intersects(new AABB(second))) continue;
                if (!house.visible(level, Vec3.atBottomCenterOf(feet).add(0, owner.getEyeHeight(), 0), pos)) continue;
                options.add(new Column(ground.immutable(), levels, levels * 1000D + owner.distanceToSqr(ground.getCenter())));
                if (!roof) break;
                int extra = Math.min(ROOF_HEIGHT_VARIANTS, Math.max(0, available - levels));
                highest = Math.min(highest, levels + extra);
            }
        }
        options.sort(Comparator.comparingDouble(Column::score));
        if (roof && !options.isEmpty()) {
            var best = roofColumn(house, owner, level, options, layer);
            if (best != null) return best;
        }
        // The way to the foot of the column is asked of the first few only: each is a search.
        for (Column option : options.subList(0, Math.min(5, options.size()))) {
            int busy = owner.work.route.busyAnswers();
            if (owner.work.route.toCells(Set.of(option.ground())) != null) return option;
            if (owner.work.route.busyAnswers() != busy) return BUSY;
        }
        return null;
    }

    /** An extra block or two of dirt is worth it when that gives access to several neighbouring roof tiles. */
    private static Column roofColumn(CompanionHouse house, CompanionEntity owner, ServerLevel level, List<Column> options, List<Integer> layer) {
        int maxHeight = options.getFirst().levels() + ROOF_HEIGHT_VARIANTS;
        List<Column> scored = new ArrayList<>();
        for (var option : options.subList(0, Math.min(36, options.size()))) {
            if (option.levels() > maxHeight) break;
            Vec3 feet = Vec3.atBottomCenterOf(option.ground().above(option.levels()));
            Vec3 eye = feet.add(0, owner.getEyeHeight(), 0);
            AABB body = owner.getBoundingBox().move(feet.subtract(owner.position()));
            int covered = 0;
            for (int index : layer) {
                var pos = house.steps.get(index).pos();
                if (!body.intersects(new AABB(pos)) && house.visible(level, eye, pos)) covered++;
            }
            scored.add(new Column(option.ground(), option.levels(), option.score() - 3000D * covered));
        }
        scored.sort(Comparator.comparingDouble(Column::score));
        Set<BlockPos> searched = new java.util.HashSet<>();
        for (var option : scored) {
            if (!searched.add(option.ground())) continue;
            if (searched.size() > 5) break;
            int busy = owner.work.route.busyAnswers();
            if (owner.work.route.toCells(Set.of(option.ground())) != null) return option;
            if (owner.work.route.busyAnswers() != busy) return BUSY;
        }
        return null;
    }
}
