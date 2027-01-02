package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Standing about under the eyes of one that shoots, he does not stand where its shot would throw him into lava or down a deep drop: he goes a few
 * steps in from the edge, as a player on a fortress bridge does. In game 31.12 two of three deaths there were a fireball's throw off the edge he
 * waited at beside the player. In a melee the footwork sees to it (CompanionFootwork.offTheBrink), in a cover the choice of the cell (CompanionCover).
 */
final class CompanionOffEdge extends Goal {
    /** How far a shooter is minded, how far about him a better cell is looked for (told to wait he stays this near his place, the slide past the middle of the last cell counted in), how many of them the way is searched to, and how often he looks (ticks). */
    private static final int SIGHT = 32, ACROSS = 5, WAITING = 2, CELLS = 8, AGAIN = 10;
    /** A better cell is better by this many blocks of floor behind him. Following or guarding the player he stays this near him, short of the distance he walks after him at. */
    private static final double BETTER = .7, NEAR_PLAYER = 7.8, GUARDING = 3.8;

    private final CompanionEntity c;
    /** The higher priority can interrupt bow shots and a walk under a blaze's fire. The other goal is for standing idle. */
    private final boolean urgent;
    private long lookedAt = Long.MIN_VALUE / 2, until;
    private Path path;
    private BlockPos end;
    /** The order and the task the steps were begun under: a new one ends them. */
    private Object order;
    private long task;

    CompanionOffEdge(CompanionEntity c, boolean urgent) { this.c = c; this.urgent = urgent; setFlags(EnumSet.of(Flag.MOVE)); }

    @Override public boolean canUse() {
        if (!(c.level() instanceof ServerLevel level) || c.inventoryViewers != 0 || c.isPassenger() || !c.onGround()) return false;
        boolean walking = !c.getNavigation().isDone();
        if (walking) {
            if (!urgent || !c.work.fightsByOrder() && (!c.following || c.hasActiveWorkOrder())) return false;
        } else if (urgent && !c.archery.wants(c.getTarget())) return false;
        if (urgent && (c.isUsingItem() || c.work.hunting.retreats())) return false;
        long now = level.getGameTime();
        if (now - lookedAt < AGAIN) return false;
        lookedAt = now;
        // The floor about him is a few block reads, the mobs about him are asked for only by an edge.
        if (!CompanionFootwork.byTheBrink(level, c.position())) return false;
        List<LivingEntity> shooters = shooters(level);
        if (walking && (shooters.stream().noneMatch(Blaze.class::isInstance) || c.combat.danger.retreats(false))) return false;
        path = shooters.isEmpty() ? null : inland(level, shooters, walking ? c.getNavigation().getPath().getTarget() : null);
        return path != null;
    }

    /** Those that shoot and are after him or the player, in sight, and those that hit him lately. */
    private List<LivingEntity> shooters(ServerLevel level) {
        List<LivingEntity> found = new ArrayList<>(c.waterBucket.shooters.within(200));
        var player = c.getOwnerPlayer();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(SIGHT), mob -> aimingAt(c, player, mob))) if (!found.contains(mob)) found.add(mob);
        return found;
    }

    /** A shooter that aims at him or the player he follows, in sight: he does not idle-stroll away from a safe spot while one does. */
    static boolean aimed(CompanionEntity c) {
        if (!(c.level() instanceof ServerLevel level)) return false;
        var player = c.getOwnerPlayer();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(SIGHT), mob -> aimingAt(c, player, mob))) return true;
        return false;
    }

    private static boolean aimingAt(CompanionEntity c, LivingEntity player, Mob mob) {
        return mob.isAlive() && CompanionShieldDefense.shoots(mob)
                && mob.getTarget() != null && (mob.getTarget() == c || mob.getTarget() == player) && c.hasLineOfSight(mob);
    }

    /** The way to the nearest cells with floor enough behind them, or with the most of it where the bridge is too narrow for that. */
    private Path inland(ServerLevel level, List<LivingEntity> shooters, BlockPos destination) {
        double least = CompanionFootwork.shortage(level, c.position(), shooters) - BETTER;
        if (least < 0) return null;
        BlockPos at = c.blockPosition();
        var player = c.following || c.protecting ? c.getOwnerPlayer() : null;
        double near = c.protecting ? GUARDING : NEAR_PLAYER;
        int across = player == null ? WAITING : ACROSS;
        var stood = player == null ? c.combat.post.stood(WAITING + 1) : null;
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-across, -1, -across), at.offset(across, 1, across))) {
            // Keep gaining ground on the walk. Stepping back towards the player can trap a hunt in a loop.
            if (destination != null ? cell.distSqr(destination) >= at.distSqr(destination)
                    : player != null && player.distanceToSqr(cell.getBottomCenter()) >= near * near) continue;
            if (CompanionExtinguish.standable(level, cell) && c.leashAllows(cell) && (stood == null || stood.subtract(cell.getBottomCenter()).horizontalDistance() <= WAITING - .5))
                cells.add(cell.immutable());
        }
        cells.sort(Comparator.comparingDouble(cell -> cell.distSqr(at)));
        Set<BlockPos> best = new HashSet<>();
        for (BlockPos cell : cells) {
            double shortage = CompanionFootwork.shortage(level, cell.getBottomCenter(), shooters);
            if (shortage > least) continue;
            if (shortage < least) { best.clear(); least = shortage; }
            best.add(cell);
            if (least == 0 && best.size() >= CELLS) break;
        }
        return best.isEmpty() ? null : c.work.route.toCells(best);
    }

    /** Not past a new order: «жди» on the way means the place where it was said. */
    @Override public boolean canContinueToUse() {
        return c.level().getGameTime() < until && !c.blockPosition().equals(end) && order == c.combat.post.order() && task == c.work.activeTaskId();
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    /** The last step is the move control's, which wants telling each tick (CompanionExtinguish.tick). */
    @Override public void tick() { if (c.work.route.legOver()) c.getMoveControl().setWantedPosition(end.getX() + .5, end.getY(), end.getZ() + .5, 1); }

    @Override public void start() {
        until = c.level().getGameTime() + 60;
        end = path.getTarget();
        order = c.combat.post.order();
        task = c.work.activeTaskId();
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "off_edge", "at", c.blockPosition().toShortString(), "to", end.toShortString());
        c.work.route.walk(path);
        c.movementIntent(null);
    }

    @Override public void stop() { c.getNavigation().stop(); path = null; }
}
