package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/** The search for the site of a house: a free flat one for the plank house, one clearable at a block of height difference for a template building. */
final class CompanionHouseSite {
    private final CompanionHouse house;
    private final CompanionEntity owner;
    private final boolean template;
    private final CompanionSiteClearing clearing;
    /** The corners of this search a finished route search found no way to: the navigation forgets it in two seconds, and a row of them would be tried round and round. */
    private final Set<BlockPos> noWay = new HashSet<>();

    CompanionHouseSite(CompanionHouse house, CompanionEntity owner, boolean template, CompanionSiteClearing clearing) {
        this.house = house; this.owner = owner; this.template = template; this.clearing = clearing;
    }

    /** A new order looks at every place again. */
    void reset() { noWay.clear(); }

    /** The corner of a site for a building of that size, or null (also when this tick's route cells went elsewhere: asked again). */
    BlockPos find(ServerLevel level, int width, int depth, int height) {
        if (!template) return search(level, width, depth, height, false, pos -> false);
        // A site that needs no clearing is preferred; failing that, one with only clearable blocks and at most a block of height difference.
        var players = clearing.playerSites(level);
        for (boolean digging : new boolean[]{false, true}) {
            int busy = owner.work.route.busyAnswers();
            BlockPos found = search(level, width, depth, height, digging, players);
            if (found != null || owner.work.route.busyAnswers() != busy) return found;
        }
        return null;
    }

    /**
     * The first decoration (a frame, a painting, an armor stand, a leash knot) inside the building's box; null when none. A mob, a pet beside the
     * player, the player and a drop do not count: a block waits for them where they stand (CompanionHouseRoom).
     */
    Entity standingIn(ServerLevel level, BlockPos corner, int width, int height, int depth) {
        return level.getEntities(owner, new AABB(Vec3.atLowerCornerOf(corner), Vec3.atLowerCornerOf(corner.offset(width, height, depth))),
                entity -> entity.isAlive() && (entity instanceof HangingEntity || entity instanceof ArmorStand)).stream().findFirst().orElse(null);
    }

    /** Whoever stands in the cells (a block goes into neither the player nor a mob), or null. */
    Entity occupant(ServerLevel level, BlockPos pos, BlockPos second) {
        return level.getEntities(owner, new AABB(pos).minmax(new AABB(second)), entity -> entity.isAlive() && entity.blocksBuilding).stream().findFirst().orElse(null);
    }

    // Gathering starts from the local bench. Outside the site, only take a short trip for an actual recipe.
    // Otherwise the walk to the site turns him back halfway to a remembered bench (e.g. for stripped logs).
    boolean shouldReturnToBench(ServerLevel level, BlockPos bench) {
        if (!template) return true;
        var size = house.loaded;
        AABB box = new AABB(house.base).expandTowards(size.sizeX() - 1, size.sizeY() - 1, size.sizeZ() - 1);
        if (box.distanceToSqr(bench.getCenter()) <= CompanionSiteWalk.START * CompanionSiteWalk.START) return true;
        return bench.distSqr(owner.blockPosition()) <= CompanionWork.BENCH_TRIP * CompanionWork.BENCH_TRIP
                && owner.work.buildPlans.needsBench(level, house);
    }

    /**
     * A cell near him for a bench, off the building's own ground and its margin of a block: a block up or down first, only then two, those
     * within his reach and in his sight as for any block of his (CompanionPlacement.inReach, lineClear). Afloat the bank is two up from his feet, and
     * CompanionWorkCrafting.ashore keeps him in the water for one in reach so.
     */
    BlockPos tableSite(ServerLevel level, BlockPos base, int width, int depth) {
        for (int[] levels : new int[][]{{0, -1, 1}, {2, -2}}) for (int radius = 1; radius <= 4; radius++) for (int dy : levels)
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                BlockPos pos = owner.blockPosition().offset(dx, dy, dz);
                boolean reserved = pos.getX() >= base.getX() - 1 && pos.getX() <= base.getX() + width && pos.getZ() >= base.getZ() - 1 && pos.getZ() <= base.getZ() + depth;
                if (reserved || Math.abs(dy) == 2 && !CompanionPlacement.inReach(owner, pos, dy) || !replaceable(level, pos) || !level.hasChunkAt(pos.below())) continue;
                if (level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP) && level.noCollision(new AABB(pos)) && occupant(level, pos, pos) == null
                        && (Math.abs(dy) != 2 || CompanionPlacement.lineClear(level, owner, pos))) return pos;
            }
        return null;
    }

    /** A block is in sight from the eye: the visible faces and edges are looked at, as a player would. */
    boolean visible(ServerLevel level, Vec3 eye, BlockPos pos) { return CompanionSight.visible(level, owner, eye, pos); }

    int lowestStand(BlockPos target) {
        if (!house.multiLoad()) return 0;
        int floor = house.scaffold.roof() ? house.building.eaves() : 0;
        return Math.max(floor, target.getY() - house.base.getY() - 5);
    }

    int highestStand(BlockPos target) {
        if (!house.multiLoad()) return 1;
        return house.scaffold.roof() ? target.getY() - house.base.getY() + 3 : house.building.upperFloor();
    }

    /** The tick's route cells went elsewhere: the last route asked for is not known yet. */
    boolean routeBusy;
    Path route(ServerLevel level, CompanionHouse.Step step) {
        Set<BlockPos> feet = new java.util.HashSet<>();
        int low = lowestStand(step.pos()), high = highestStand(step.pos());
        for (int y = low; y <= high; y++) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            BlockPos pos = new BlockPos(step.pos().getX() + dx, house.base.getY() + y, step.pos().getZ() + dz);
            if (house.multiLoad() && y > 1 && !house.scaffold.roof() && !CompanionScaffoldColumns.insideBalcony(house, pos)) continue;
            if (!template && step.door() && pos.getZ() >= house.base.getZ()) continue;
            // A bench is used from its reach (CompanionPlacement.reaches), not from a spot only in sight: that one ends the walk short of it for good.
            if (step.state().is(Blocks.CRAFTING_TABLE) && Vec3.atBottomCenterOf(pos).distanceToSqr(step.pos().getCenter()) > 3.2 * 3.2) continue;
            if (!level.hasChunkAt(pos) || !level.hasChunkAt(pos.below()) || !level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) continue;
            var support = level.getBlockState(pos.below());
            if (!support.isFaceSturdy(level, pos.below(), Direction.UP) && !(house.scaffold.roof()
                    && (support.is(net.minecraft.tags.BlockTags.STAIRS) || support.is(net.minecraft.tags.BlockTags.SLABS)))) continue;
            AABB body = new AABB(pos.getX() + .2, pos.getY(), pos.getZ() + .2, pos.getX() + .8, pos.getY() + owner.getBbHeight(), pos.getZ() + .8);
            if (body.intersects(new AABB(step.pos())) || step.second() != null && body.intersects(new AABB(step.second()))) continue;
            if (!level.noCollision(owner, body) || !visible(level, Vec3.atBottomCenterOf(pos).add(0, owner.getEyeHeight(), 0), step.pos())) continue;
            feet.add(pos);
        }
        var reach = feet.isEmpty() ? null : owner.work.route.cells(feet, 0);
        routeBusy = reach != null && reach.busy();
        if (reach != null && reach.found() && house.scaffold.roof() && !house.scaffold.canReturn(reach.path())) return null;
        return reach == null ? null : reach.path();
    }

    // ---- the cells of the building and what stands in them

    boolean replaceable(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos) && !level.isOutsideBuildHeight(pos)
                && level.getBlockEntity(pos) == null && level.getFluidState(pos).isEmpty() && level.getBlockState(pos).canBeReplaced();
    }
    /** A cell for a block of the building: for a template building empty air (what stands there, grass too, is dug out first), for the plank house anything replaceable. */
    boolean vacant(ServerLevel level, BlockPos pos) { return replaceable(level, pos) && (!template || level.getBlockState(pos).isAir()); }
    boolean free(ServerLevel level, CompanionHouse.Step step) { return vacant(level, step.pos()) && (step.second() == null || vacant(level, step.second())); }
    boolean supported(ServerLevel level, CompanionHouse.Step step) {
        if (!step.state().canSurvive(level, step.pos())) return false;
        for (Direction direction : Direction.values()) {
            BlockPos pos = step.pos().relative(direction);
            if (level.hasChunkAt(pos) && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }
    /** The step stands in the world as planned (by the kind of block: neighbours reshape stairs and panes after the block is down). */
    boolean matches(ServerLevel level, CompanionHouse.Step step) {
        BlockState actual = level.getBlockState(step.pos());
        Block planned = step.state().getBlock();
        if (planned instanceof BedBlock) return actual.is(planned) && actual.getValue(BedBlock.PART) == BedPart.FOOT && level.getBlockState(step.second()).is(planned);
        if (!step.door()) return template ? actual.is(planned) || grown(step.state(), actual) : actual.equals(step.state());
        BlockState top = level.getBlockState(step.pos().above());
        return actual.is(planned) && actual.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && top.is(planned) && top.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER;
    }
    /** Grass spreads over dirt (and mycelium, podzol or a path are what it turns into): a cell planned as dirt that stands as one of them is built. */
    private static boolean grown(BlockState planned, BlockState actual) {
        return planned.is(Blocks.DIRT) && (actual.is(Blocks.GRASS_BLOCK) || actual.is(Blocks.MYCELIUM) || actual.is(Blocks.PODZOL) || actual.is(Blocks.DIRT_PATH));
    }

    private BlockPos search(ServerLevel level, int width, int depth, int height, boolean digging, Predicate<BlockPos> players) {
        BlockPos center = owner.blockPosition();
        int busy = owner.work.route.busyAnswers();
        for (int radius = 6; radius <= Math.min(24, owner.getSearchRadius()); radius += 2) {
            for (int dx = -radius; dx <= radius; dx += 2) for (int dz = -radius; dz <= radius; dz += 2) {
                if (Math.abs(dx) != radius && Math.abs(dz) != radius) continue;
                for (int dy : new int[]{0, -1, 1, -2, 2, -3}) {
                    BlockPos corner = center.offset(dx - width / 2, dy, dz - depth / 2);
                    if (noWay.contains(corner)) continue;
                    if (clear(level, corner, width, depth, height, digging, players)) return corner;
                    // The way to this one is still being searched, and the cells of the tick are spent: the others wait for the answer.
                    if (owner.work.route.busyAnswers() != busy) return null;
                }
            }
        }
        return null;
    }

    private boolean clear(ServerLevel level, BlockPos corner, int width, int depth, int height, boolean digging, Predicate<BlockPos> players) {
        // Nobody placed it (no ghost): only plants, trees and the ground are broken for it, nothing that might be a player's.
        if (template) { if (clearing.assess(level, corner, digging, players, true, java.util.Set.of()) < 0) return false; }
        else for (int x = -1; x <= width; x++) for (int z = -1; z <= depth; z++) {
            BlockPos floor = corner.offset(x, -1, z);
            if (!level.hasChunkAt(floor) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) || !level.getFluidState(floor).isEmpty()) return false;
            for (int y = 0; y < height; y++) if (!replaceable(level, corner.offset(x, y, z))) return false;
        }
        // Not on the plot of a building the player set down, nor right beside it (its floor is sunk a block into the ground).
        if (owner.work.buildPlans.occupied(corner.offset(-1, -1, -1), width + 2, height + 1, depth + 2)) return false;
        if (!level.getEntities(owner, new AABB(Vec3.atLowerCornerOf(corner.offset(-1, 0, -1)), Vec3.atLowerCornerOf(corner.offset(width + 1, height, depth + 1))), entity -> entity.isAlive()).isEmpty()) return false;
        // The floor of a template building is sunk, so the ground to walk on beside it is one block above its corner.
        int stand = template ? 1 : 0;
        int busy = owner.work.route.busyAnswers();
        if (owner.work.route.toCells(Set.of(corner.offset(width / 2, stand, -1), corner.offset(-1, stand, depth / 2), corner.offset(width, stand, depth / 2))) != null) return true;
        if (owner.work.route.busyAnswers() == busy) noWay.add(corner);
        return false;
    }
}
