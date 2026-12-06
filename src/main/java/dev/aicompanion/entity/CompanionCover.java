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
    /** How long a shooter found out of reach is believed to stay so (ticks). */
    private static final int BEYOND = 40;

    private final CompanionEntity c;
    private long lookedAt = Long.MIN_VALUE / 2, begun;
    /** The tick of the last shot of the shooter that hit him: he holds the cover by these, not by any hurt. */
    private int shotAt, hurtSeen;
    private Path path;
    private LivingEntity shooter;
    /** The shooter last found out of his reach, and till when that is believed. */
    private LivingEntity beyond;
    private long beyondUntil;
    private BlockPos end;
    private long until;

    CompanionCover(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

    @Override public boolean canUse() {
        if (!(c.level() instanceof ServerLevel level) || c.isPassenger() || c.isInWater() || !canSearch()) return false;
        long now = level.getGameTime();
        if (c.tickCount - c.lastHurtTick > HIT_FRESH || now - lookedAt < AGAIN) return false;
        LivingEntity from = shooter(c.getLastDamageSource());
        if (from == null) return false;
        // Set before the way to it is asked: a reachable shooter is not searched for again every tick.
        lookedAt = now;
        if (answers(from)) return false;
        Set<BlockPos> cells = hidden(level, from);
        if (cells.isEmpty()) return false;
        int busy = c.work.route.busyAnswers();
        path = c.work.route.toCells(cells);
        // A search not finished in its tick goes on in the next one: asked again then, not after the pause.
        if (path == null && c.work.route.busyAnswers() != busy) lookedAt = now - AGAIN;
        if (path == null) return false;
        shooter = from;
        return true;
    }

    @Override public boolean canContinueToUse() {
        if (shooter == null || !shooter.isAlive() || c.level().getGameTime() >= until) return false;
        // A blow of something at his side (a zombie that came after him) is the melee goal's: the cover gives way at once.
        // Goals are asked every second tick: a blow is told by its tick changing, not by being a tick or two old (it was missed half the time).
        if (c.lastHurtTick != hurtSeen) {
            hurtSeen = c.lastHurtTick;
            if (shooter(c.getLastDamageSource()) == null) return false;
            shotAt = hurtSeen;
        }
        // Come within his reach, the shooter is fought; asked once a second, not every tick.
        if (c.tickCount % 20 == 0 && reaches(shooter)) return false;
        // On the way he goes on while he is shot at; in the cover he waits a while after the last shot.
        return c.tickCount - shotAt < HOLD;
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void start() {
        end = path.getTarget();
        shotAt = hurtSeen = c.lastHurtTick;
        begun = c.level().getGameTime();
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
        // The time in the cover is not the order's: its deadline moves by it, as for the creeper guard.
        c.work.credit(c.level().getGameTime() - begun);
    }

    /** The game gives no way to a mob in the air (PathNavigation.canUpdatePath): a blow that knocks him up shuts the search for a few ticks. */
    private boolean canSearch() { return c.onGround() || c.onClimbable() || c.isInWaterOrBubble() || c.isInLava(); }

    /** The mob that shot him: a projectile's owner, not the player's (a stray arrow of the player is forgiven, CompanionFairFightTests). */
    private LivingEntity shooter(DamageSource source) {
        if (source == null || !(source.getDirectEntity() instanceof Projectile) || !(source.getEntity() instanceof LivingEntity from)) return null;
        if (from == c || from instanceof net.minecraft.world.entity.player.Player || !from.isAlive() || from.distanceToSqr(c) < 4 * 4) return null;
        return from;
    }

    /** He can answer it himself, or cannot tell yet: a way search not finished in its tick is no answer that he cannot. */
    private boolean answers(LivingEntity from) {
        int busy = c.work.route.busyAnswers();
        if (reaches(from)) return true;
        if (c.work.route.busyAnswers() == busy) return false;
        lookedAt = c.level().getGameTime() - AGAIN;
        return true;
    }

    /** His bow takes it, his blade reaches it, or his way leads to it. */
    private boolean reaches(LivingEntity from) {
        if (c.archery.wouldShoot(from) || c.isWithinMeleeAttackRange(from)) return true;
        long now = c.level().getGameTime();
        if (from == beyond && now < beyondUntil) return false;
        // Knocked up by the very arrow, he is in the air and no way can be searched: that is no "cannot reach", and is not remembered as one.
        if (!canSearch()) return false;
        int busy = c.work.route.busyAnswers();
        if (c.work.route.toCells(Set.of(from.blockPosition()), 1) != null) return true;
        // Found out of reach: a search to a foe in the air is a long one, and it is not run again for a while.
        if (c.work.route.busyAnswers() == busy) { beyond = from; beyondUntil = now + BEYOND; }
        return false;
    }

    /** Standable cells about him that the shooter's eyes do not see even with his body's width, the nearest first. */
    private Set<BlockPos> hidden(ServerLevel level, LivingEntity from) {
        List<BlockPos> standable = new ArrayList<>();
        BlockPos at = c.blockPosition();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-ACROSS, -UPDOWN, -ACROSS), at.offset(ACROSS, UPDOWN, ACROSS)))
            if (CompanionExtinguish.standable(level, cell)) standable.add(cell.immutable());
        standable.sort(Comparator.comparingDouble(cell -> cell.distSqr(at)));
        Vec3 eyes = from.getEyePosition();
        double eyeHeight = c.getEyeHeight(), half = c.getBbWidth() / 2;
        Set<BlockPos> cells = new HashSet<>();
        // The nearest first and no farther than CELLS: the sight lines of the far ones are not cast.
        for (BlockPos cell : standable) {
            if (cells.size() >= CELLS) break;
            if (hiddenIn(level, eyes, from, cell, eyeHeight, half)) cells.add(cell);
        }
        return cells;
    }

    /**
     * Not the cell's centre alone: by the corner of a wall the centre is hidden and the shoulder is not, and he stands wherever in the
     * cell the walk ends (a blaze's fireball found him on a cell like that, CompanionCoverTests).
     */
    private boolean hiddenIn(ServerLevel level, Vec3 eyes, LivingEntity from, BlockPos cell, double eyeHeight, double half) {
        for (int i = 0; i < 5; i++) {
            Vec3 his = new Vec3(cell.getX() + .5 + (i == 4 ? 0 : (i & 1) == 0 ? -half : half), cell.getY() + eyeHeight,
                    cell.getZ() + .5 + (i == 4 ? 0 : (i & 2) == 0 ? -half : half));
            if (level.clip(new ClipContext(eyes, his, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }
}
