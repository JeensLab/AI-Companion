package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** A walkable emergency exit. Prove a dry staircase to daylight before removing the first block. */
final class CompanionCaveStairs {
    enum Result { RUNNING, ARRIVED, BLOCKED }

    private static final int MAX_LENGTH = 96;
    private final CompanionEntity owner;
    private List<BlockPos> steps = List.of();
    private int index, stepTicks, crowdedTicks;

    CompanionCaveStairs(CompanionEntity owner) {
        this.owner = owner;
    }

    boolean begin(ServerLevel level, BlockPos knownExit) {
        pause();
        steps = List.of();
        index = 1;
        stepTicks = crowdedTicks = 0;
        BlockPos start = owner.blockPosition();
        if (!level.dimensionType().hasSkyLight() || !floor(level, start.below()) || !open(level, start) || !open(level, start.above())) return false;
        int bestCost = Integer.MAX_VALUE;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            List<BlockPos> candidate = new ArrayList<>();
            candidate.add(start);
            int cost = 0;
            for (int distance = 0; distance < MAX_LENGTH; distance++) {
                BlockPos from = candidate.getLast();
                BlockPos ahead = from.relative(direction);
                BlockPos next = floor(level, ahead) ? ahead.above() : ahead;
                if (!floor(level, next.below())) next = next.below();
                if (!floor(level, next.below())) break;
                int cuts = cutsForStep(level, from, next);
                if (cuts < 0) break;
                cost += 1 + 4 * cuts;
                if (cost > bestCost) break;
                candidate.add(next);
                // Reach the existing ground outside. A hole over the last two buried steps lets in light
                // before a player can climb over the lip.
                if (CompanionCaveExit.surface(level, next)) {
                    if (cost < bestCost || knownExit != null && next.distSqr(knownExit) < exit().distSqr(knownExit)) {
                        steps = List.copyOf(candidate);
                        bestCost = cost;
                    }
                    break;
                }
            }
        }
        return !steps.isEmpty();
    }

    BlockPos exit() { return steps.isEmpty() ? null : steps.getLast(); }

    private static List<BlockPos> passage(BlockPos from, BlockPos next) {
        // A jumping player's head reaches one cell above the two needed for standing on the lower step.
        if (next.getY() > from.getY()) return List.of(from.above(2), next, next.above());
        if (next.getY() < from.getY()) return List.of(next.above(2), next.above(), next);
        return List.of(next, next.above());
    }

    private int cutsForStep(ServerLevel level, BlockPos from, BlockPos next) {
        int cuts = 0;
        List<BlockPos> passage = passage(from, next);
        for (BlockPos cell : passage) {
            if (open(level, cell)) continue;
            if (!mayCut(level, cell, passage)) return -1;
            cuts++;
        }
        return cuts;
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
    }

    static boolean skyAbove(ServerLevel level, BlockPos pos) {
        return loaded(level, pos) && level.canSeeSky(pos)
                && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) <= pos.getY();
    }

    static boolean floor(ServerLevel level, BlockPos pos) {
        if (!loaded(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        return state.isFaceSturdy(level, pos, Direction.UP) && state.getFluidState().isEmpty()
                && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.CAMPFIRE) && !state.is(Blocks.SOUL_CAMPFIRE)
                && (!(state.getBlock() instanceof FallingBlock) || !FallingBlock.isFree(level.getBlockState(pos.below())));
    }

    static boolean open(ServerLevel level, BlockPos pos) {
        if (!loaded(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty()
                && !state.is(BlockTags.FIRE) && !state.is(Blocks.POWDER_SNOW) && !state.is(Blocks.COBWEB)
                && !state.is(Blocks.SWEET_BERRY_BUSH) && !state.is(Blocks.WITHER_ROSE);
    }

    private boolean mayCut(ServerLevel level, BlockPos pos, List<BlockPos> passage) {
        if (!loaded(level, pos) || !owner.leashAllows(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.DIRT) || state.is(Blocks.GRAVEL)
                || state.is(BlockTags.SAND) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE)
                || state.is(Blocks.CLAY)) || !state.getFluidState().isEmpty() || state.hasBlockEntity()) return false;
        // Stone the player set down is his building, not the cave: no step is cut through it.
        if (owner.getOwnerId() != null && CompanionPlayerBuilds.get(level.getServer()).placedStone(owner.getOwnerId(), level).test(pos)) return false;
        for (Direction side : Direction.values()) {
            BlockPos near = pos.relative(side);
            if (!loaded(level, near)) return false;
            BlockState adjacent = level.getBlockState(near);
            if (!adjacent.getFluidState().isEmpty() || adjacent.hasBlockEntity() || adjacent.is(Blocks.CRAFTING_TABLE)) return false;
            if (adjacent.getBlock() instanceof FallingBlock && (FallingBlock.isFree(level.getBlockState(near.below()))
                    || side == Direction.UP && !passage.contains(near))) return false;
        }
        return !CompanionLighting.supportsLight(level, pos);
    }

    Result tick(ServerLevel level) {
        if (steps.isEmpty()) return Result.BLOCKED;
        if (index >= steps.size())
            return owner.blockPosition().equals(exit()) && CompanionCaveExit.surface(level, exit()) ? Result.ARRIVED : blocked();
        BlockPos from = steps.get(index - 1), next = steps.get(index);
        if (++stepTicks > 20 * 60 || !floor(level, from.below()) || !floor(level, next.below())
                || owner.blockPosition().distManhattan(from) > 3) return blocked();
        List<BlockPos> passage = passage(from, next);
        for (BlockPos cell : passage) {
            if (open(level, cell)) continue;
            if (!mayCut(level, cell, passage)) return blocked();
            // Take the top gravel of a collapse first; never mine the block that is holding it up.
            if (level.getBlockState(cell.above()).getBlock() instanceof FallingBlock) continue;
            if (CompanionMiningNavigation.supportsLivingEntity(owner, cell)
                    || owner.getEyePosition().distanceToSqr(cell.getCenter()) > 16
                    || !CompanionMiningNavigation.visible(owner, owner.getEyePosition(), cell)) {
                // A follower brushing past on a one-wide step can push him off his mark. Get the
                // sightline back and wait for occupied footing to clear, within this step's timeout.
                pause();
                if (!waitingForRoom(from, next)) moveTo(from);
                return Result.RUNNING;
            }
            crowdedTicks = 0;
            owner.getNavigation().stop();
            BlockState state = level.getBlockState(cell);
            owner.selectToolForBlock(state);
            if (owner.work.breaking.tick(level, cell)) {
                var tool = owner.getMainHandItem();
                var drops = CompanionTools.drops(state, level, cell, null, owner, tool);
                if (!level.destroyBlock(cell, false, owner, 512)) return blocked();
                tool.getItem().mineBlock(tool, level, state, cell, owner);
                owner.dropHarvest(cell, drops);
                owner.work.breaking.reset();
            }
            return Result.RUNNING;
        }
        double x = next.getX() + .5, z = next.getZ() + .5;
        if (owner.onGround() && owner.distanceToSqr(x, next.getY(), z) < .16) {
            index++;
            stepTicks = crowdedTicks = 0;
        } else if (!waitingForRoom(from, next)) moveTo(next);
        return Result.RUNNING;
    }

    private boolean waitingForRoom(BlockPos from, BlockPos next) {
        var player = owner.getOwnerPlayer();
        if (player == null || !(player.blockPosition().equals(from) || player.blockPosition().equals(next))) {
            crowdedTicks = 0;
            return false;
        }
        if (++crowdedTicks == 20) {
            pause();
            owner.autonomySay("Дай мне место, отойди на ступень ниже.");
        }
        return crowdedTicks >= 20;
    }

    private void moveTo(BlockPos step) {
        owner.getMoveControl().setWantedPosition(step.getX() + .5, step.getY(), step.getZ() + .5, .8);
        double dx = owner.getX() - step.getX() - .5, dz = owner.getZ() - step.getZ() - .5;
        if (owner.onGround() && owner.getY() < step.getY() - .1 && dx * dx + dz * dz < 1.6) owner.getJumpControl().jump();
    }

    private Result blocked() { pause(); return Result.BLOCKED; }

    void pause() {
        owner.getNavigation().stop();
        owner.work.breaking.reset();
    }
}
