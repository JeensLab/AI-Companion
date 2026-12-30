package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** Vanilla horse movement, with clearance for the rider and a checked jump onto a ledge. */
final class CompanionHorseRoute {
    private static final int SEARCH_RANGE = 32;
    private static final int NODE_LIMIT = 1536;
    private static final float JUMP_FORWARD = 0.38F;

    private final CompanionEntity rider;
    private Vec3 landing;
    private long jumpedAt;
    private boolean pushedForward;

    CompanionHorseRoute(CompanionEntity rider) { this.rider = rider; }

    Path plan(ServerLevel level, AbstractHorse horse, Vec3 goal) {
        BlockPos from = horse.blockPosition();
        Vec3 delta = goal.subtract(horse.position());
        BlockPos near = BlockPos.containing(delta.lengthSqr() > 26 * 26
                ? horse.position().add(delta.normalize().scale(24)) : goal);
        Set<BlockPos> stops = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(near.offset(-4, -2, -4), near.offset(4, 2, 4))) {
            if (Math.abs(pos.getY() - near.getY()) > 1 || pos.distSqr(near) > 16) continue;
            if (canStand(level, horse, pos)) stops.add(pos.immutable());
        }
        if (stops.isEmpty()) stops.add(near);

        var evaluator = new WalkNodeEvaluator() {
            @Override public int getNeighbors(Node[] neighbors, Node fromNode) {
                int count = super.getNeighbors(neighbors, fromNode);
                int allowed = 0;
                for (int i = 0; i < count; i++) {
                    BlockPos pos = neighbors[i].asBlockPos();
                    if (!level.hasChunkAt(pos) || !dry(level, pos)) continue;
                    if (roomForRider(level, riderPosition(horse, atNode(level, horse, pos)))) {
                        neighbors[allowed++] = neighbors[i];
                    }
                }
                return allowed;
            }
        };
        evaluator.setCanPassDoors(true);
        var region = new PathNavigationRegion(level, from.offset(-40, -40, -40), from.offset(40, 40, 40));
        Path path = new PathFinder(evaluator, NODE_LIMIT).findPath(region, horse, stops, SEARCH_RANGE, 0, 1);
        if (path == null || path.getNodeCount() < 2) return null;
        Vec3 end = path.getEntityPosAtNode(horse, path.getNodeCount() - 1);
        return path.canReach() || end.distanceToSqr(goal) + 1 < horse.distanceToSqr(goal) ? path : null;
    }

    private static Vec3 atNode(ServerLevel level, AbstractHorse horse, BlockPos pos) {
        double offset = (int)(horse.getBbWidth() + 1) * 0.5;
        return new Vec3(pos.getX() + offset, WalkNodeEvaluator.getFloorLevel(level, pos), pos.getZ() + offset);
    }

    boolean jump(ServerLevel level, AbstractHorse horse, Vec3 goal) {
        // A camel does not jump; it steps up a block and a half by itself.
        if (horse instanceof net.minecraft.world.entity.animal.camel.Camel || !horse.onGround() || (jumpedAt != 0 && level.getGameTime() - jumpedAt < 30)) return false;
        double jumpHeight = jumpHeight(horse);
        Vec3 start = horse.position();
        Vec3 toward = goal.subtract(start).multiply(1, 0, 1);
        Vec3 best = null;
        double bestDistance = goal.distanceToSqr(start);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (direction.getStepX() * toward.x + direction.getStepZ() * toward.z <= 0) continue;
            for (int distance = 1; distance <= 2; distance++) {
                var ahead = horse.blockPosition().relative(direction, distance);
                for (int rise = 1; rise <= 2; rise++) {
                    var pos = ahead.above(rise);
                    if (!canStand(level, horse, pos)) continue;
                    Vec3 destination = Vec3.atBottomCenterOf(pos);
                    double gain = destination.y - start.y;
                    double distanceToGoal = destination.distanceToSqr(goal);
                    if (gain <= horse.maxUpStep() + 0.05 || gain + 0.22 > jumpHeight || distanceToGoal >= bestDistance
                            || !clearJump(level, horse, start, destination, jumpHeight)) continue;
                    bestDistance = distanceToGoal;
                    best = destination;
                }
            }
        }
        if (best == null) return false;
        horse.getNavigation().stop();
        horse.getMoveControl().setWantedPosition(horse.getX(), horse.getY(), horse.getZ(), 0);
        horse.jumpFromGround();
        horse.playSound(SoundEvents.HORSE_JUMP, 0.6F, 1.0F);
        landing = best;
        jumpedAt = level.getGameTime();
        pushedForward = false;
        return true;
    }

    boolean tickJump(ServerLevel level, AbstractHorse horse) {
        if (landing == null) return false;
        long elapsed = level.getGameTime() - jumpedAt;
        if (elapsed > 30 || (elapsed > 2 && horse.onGround())) {
            landing = null;
            return false;
        }
        if (horse.getY() < landing.y + 0.025) return true;
        var forward = landing.subtract(horse.position()).multiply(1, 0, 1);
        if (!pushedForward) {
            horse.addDeltaMovement(forward.normalize().scale(JUMP_FORWARD));
            pushedForward = true;
        }
        if (forward.lengthSqr() > 0.16) {
            horse.getMoveControl().setWantedPosition(landing.x, landing.y, landing.z, 1.05);
        }
        return true;
    }

    void reset() {
        landing = null;
        jumpedAt = 0;
    }

    private static double jumpHeight(AbstractHorse horse) {
        double velocity = horse.getAttributeValue(Attributes.JUMP_STRENGTH)
                * horse.level().getBlockState(horse.getOnPos()).getBlock().getJumpFactor() + horse.getJumpBoostPower();
        double height = 0;
        for (int tick = 0; tick < 20 && velocity > 0; tick++) {
            height += velocity;
            velocity = (velocity - horse.getGravity()) * 0.98;
        }
        return height;
    }

    private boolean clearJump(ServerLevel level, AbstractHorse horse, Vec3 start, Vec3 end, double height) {
        if (!roomForBoth(level, horse, start, height)) return false;
        for (int i = 1; i <= 6; i++) {
            Vec3 between = start.lerp(end, i / 6.0);
            if (!roomForBoth(level, horse, new Vec3(between.x, end.y, between.z), start.y + height - end.y)) {
                return false;
            }
        }
        return true;
    }

    private boolean canStand(ServerLevel level, AbstractHorse horse, BlockPos pos) {
        return level.hasChunkAt(pos) && dry(level, pos)
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && roomForBoth(level, horse, Vec3.atBottomCenterOf(pos), 0);
    }

    private static boolean dry(ServerLevel level, BlockPos pos) {
        return level.getFluidState(pos).isEmpty() && level.getFluidState(pos.below()).isEmpty();
    }

    private boolean roomForBoth(ServerLevel level, AbstractHorse horse, Vec3 feet, double rise) {
        Vec3 riderFeet = riderPosition(horse, feet);
        return level.hasChunkAt(BlockPos.containing(feet))
                && level.noBlockCollision(horse, horse.getBoundingBox().move(feet.subtract(horse.position())).expandTowards(0, rise, 0))
                && level.noBlockCollision(rider, rider.getBoundingBox().move(riderFeet.subtract(rider.position())).expandTowards(0, rise, 0));
    }

    private Vec3 riderPosition(AbstractHorse horse, Vec3 feet) {
        return feet.add(horse.getPassengerRidingPosition(rider).subtract(horse.position()));
    }

    boolean roomForRider(ServerLevel level, Vec3 at) {
        return level.noBlockCollision(rider, rider.getBoundingBox().move(at.subtract(rider.position())));
    }
}
