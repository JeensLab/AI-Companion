package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shot at by what he can reach neither with the blade nor with a bow (a blaze over the spawner, a skeleton on a cliff), he goes where
 * it does not see him, as a player steps behind a corner, and waits there a while (#265, stream 29.11: he stood in the fire and ate).
 * Once the shooter comes within reach, the fight is the melee goal's again. Eating goes on meanwhile, as in any fight.
 */
final class CompanionCover extends Goal {
    /** How far about him cover is looked for (blocks across, blocks up and down). */
    private static final int ACROSS = 8, UPDOWN = 2;
    /** The nearest hidden cells the way is searched to. */
    private static final int CELLS = 24;
    /** A hit this many ticks old still sends him to cover; a way is looked for again this often. */
    private static final int HIT_FRESH = 30, AGAIN = 10;
    /** How long he stays hidden after the last hit, and the longest run to the cover (ticks). */
    private static final int HOLD = 100, RUN = 100;

    private final CompanionEntity c;
    private long lookedAt = Long.MIN_VALUE / 2;
    private Path path;
    private LivingEntity shooter;
    private BlockPos end;
    private long until;

    CompanionCover(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

    @Override public boolean canUse() {
        if (!(c.level() instanceof ServerLevel level) || c.isPassenger() || c.isInWater()) return false;
        long now = level.getGameTime();
        if (c.tickCount - c.lastHurtTick > HIT_FRESH || now - lookedAt < AGAIN) return false;
        LivingEntity from = shooter(c.getLastDamageSource());
        if (from == null || answers(from)) return false;
        lookedAt = now;
        Set<BlockPos> cells = hidden(level, from);
        if (cells.isEmpty()) return false;
        path = c.work.route.toCells(cells);
        if (path == null) return false;
        shooter = from;
        return true;
    }

    @Override public boolean canContinueToUse() {
        if (shooter == null || !shooter.isAlive() || answers(shooter) || c.level().getGameTime() >= until) return false;
        // On the way he goes on while he is shot at; in the cover he waits a while after the last hit.
        return c.tickCount - c.lastHurtTick < HOLD;
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void start() {
        end = path.getTarget();
        until = c.level().getGameTime() + RUN + HOLD;
        c.work.route.walk(path);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "cover_run", "at", c.blockPosition().toShortString(),
                "to", end.toShortString(), "shooter", shooter.getType().toShortString(), "health", c.getHealth());
    }

    @Override public void tick() {
        if (c.work.route.legOver() && !c.blockPosition().equals(end)) c.getMoveControl().setWantedPosition(end.getX() + .5, end.getY(), end.getZ() + .5, 1);
        if (shooter != null) c.getLookControl().setLookAt(shooter);
    }

    @Override public void stop() {
        c.getNavigation().stop();
        path = null;
        shooter = null;
    }

    /** The mob that shot him: a projectile's owner, not the player's (a stray arrow of the player is forgiven, CompanionFairFightTests). */
    private LivingEntity shooter(DamageSource source) {
        if (source == null || !(source.getDirectEntity() instanceof Projectile) || !(source.getEntity() instanceof LivingEntity from)) return null;
        if (from == c || from instanceof net.minecraft.world.entity.player.Player || !from.isAlive() || from.distanceToSqr(c) < 4 * 4) return null;
        return from;
    }

    /** He can answer it himself: his bow takes it, his blade reaches it, or his way leads to it. */
    private boolean answers(LivingEntity from) {
        if (c.archery.wants(from) || c.isWithinMeleeAttackRange(from)) return true;
        return c.work.route.toCells(Set.of(from.blockPosition()), 1) != null;
    }

    /** Standable cells about him that the shooter's eyes do not see, the nearest first. */
    private Set<BlockPos> hidden(ServerLevel level, LivingEntity from) {
        List<BlockPos> cells = new ArrayList<>();
        BlockPos at = c.blockPosition();
        Vec3 eyes = from.getEyePosition();
        double eyeHeight = c.getEyeHeight();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-ACROSS, -UPDOWN, -ACROSS), at.offset(ACROSS, UPDOWN, ACROSS))) {
            if (!CompanionExtinguish.standable(level, cell)) continue;
            Vec3 his = new Vec3(cell.getX() + .5, cell.getY() + eyeHeight, cell.getZ() + .5);
            if (level.clip(new ClipContext(eyes, his, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == HitResult.Type.MISS) continue;
            cells.add(cell.immutable());
        }
        cells.sort(Comparator.comparingDouble(cell -> cell.distSqr(at)));
        return new HashSet<>(cells.subList(0, Math.min(CELLS, cells.size())));
    }
}
