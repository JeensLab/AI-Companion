package dev.aicompanion.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * His eyes while a song of the evening sounds, and in the rest after it: down at the guitar, away for a few seconds to the player,
 * the fire or a creature close by, and back to the guitar. Only the head moves, a few degrees a tick, within what the body allows;
 * it is under «Живые повадки» (CompanionCampfire.hold), and an offended companion never looks at the player.
 */
final class CompanionSongGaze {
    enum Look { GUITAR, PLAYER, FIRE, CREATURE }

    /** Degrees a tick. */
    private static final float YAW_STEP = 6, PITCH_STEP = 3;
    /** Down at the guitar in his lap; a little to the side of the body, toward the neck. */
    private static final float GUITAR_YAW = 8, GUITAR_PITCH = 40;
    /** The body keeps the head within 75 degrees (CompanionEntity's body control): nothing farther round is looked at. */
    private static final float CONE = 70;
    /** He is drawn this much lower than he stands while he sits (CompanionRenderer): the eyes aim as much higher. */
    private static final double SEAT_DROP = .55;
    private static final double PLAYER_RANGE = 10, CREATURE_RANGE = 8;
    private static final int LOOK_TICKS = 40, LOOK_SPREAD = 40;
    private static final Look[] ROUND = {Look.PLAYER, Look.FIRE, Look.CREATURE};

    private final CompanionEntity c;
    private Look look = Look.GUITAR;
    private LivingEntity creature;
    private long until;
    private int turn;

    CompanionSongGaze(CompanionEntity c) { this.c = c; }

    /** A new evening starts on the guitar. */
    void reset() { look = Look.GUITAR; creature = null; until = 0; turn = 0; }

    /** The song is over: the eyes go to the player for the rest that follows. */
    void toPlayer(int ticks) {
        if (player() == null) return;
        look = Look.PLAYER;
        until = c.level().getGameTime() + ticks;
    }

    /** Every tick of a song or a rest. The fire is null on an evening without one. */
    void tick(Vec3 fire) {
        long now = c.level().getGameTime();
        float[] angles = angles(look, fire);
        if (until == 0) until = now + span();
        else if (now >= until || angles == null) {
            look = look == Look.GUITAR ? next(fire) : Look.GUITAR;
            until = now + span();
            angles = angles(look, fire);
        }
        if (angles == null) angles = angles(look = Look.GUITAR, fire);
        float pitch = Mth.approach(c.getXRot(), angles[1], PITCH_STEP) * Mth.DEG_TO_RAD, yaw = angles[0] * Mth.DEG_TO_RAD;
        Vec3 eye = c.getEyePosition();
        c.getLookControl().setLookAt(eye.x - Mth.sin(yaw), eye.y - Math.tan(pitch), eye.z + Mth.cos(yaw), YAW_STEP, 90);
    }

    private int span() { return LOOK_TICKS + c.getRandom().nextInt(LOOK_SPREAD); }

    /** The next of the player, the fire and a creature that is there to be looked at, in turn; else the guitar again. */
    private Look next(Vec3 fire) {
        for (int i = 0; i < ROUND.length; i++) {
            Look candidate = ROUND[turn++ % ROUND.length];
            if (candidate == Look.CREATURE) creature = nearby();
            if (candidate == Look.PLAYER && (player() == null || !c.hasLineOfSight(player()))) continue;
            if (angles(candidate, fire) != null) return candidate;
        }
        return Look.GUITAR;
    }

    private ServerPlayer player() {
        ServerPlayer player = c.getOwnerPlayer();
        return player != null && player.level() == c.level() && player.isAlive() && !player.isSpectator() && !player.isInvisible()
                && c.gazeMeetsEyes() && c.distanceToSqr(player) <= PLAYER_RANGE * PLAYER_RANGE ? player : null;
    }

    private LivingEntity nearby() {
        LivingEntity best = null;
        for (Mob mob : c.level().getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(CREATURE_RANGE),
                mob -> mob != c && !(mob instanceof CompanionEntity) && mob.isAlive() && !mob.isInvisible()
                        && inCone(yawTo(mob.position())) && c.hasLineOfSight(mob)))
            if (best == null || c.distanceToSqr(mob) < c.distanceToSqr(best)) best = mob;
        return best;
    }

    /** Head yaw and pitch for this look, or null when there is nothing of the kind to look at. */
    private float[] angles(Look look, Vec3 fire) {
        if (look == Look.GUITAR) return new float[]{c.getYRot() + GUITAR_YAW, GUITAR_PITCH};
        Vec3 at = switch (look) {
            case PLAYER -> { var player = player(); yield player == null ? null : player.getEyePosition(); }
            case FIRE -> fire;
            case CREATURE -> creature != null && creature.isAlive() && c.distanceToSqr(creature) <= CREATURE_RANGE * CREATURE_RANGE
                    ? creature.getEyePosition() : null;
            case GUITAR -> null;
        };
        if (at == null || !inCone(yawTo(at))) return null;
        double dx = at.x - c.getX(), dz = at.z - c.getZ();
        float pitch = (float) -(Mth.atan2(at.y + SEAT_DROP - c.getEyeY(), Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
        return new float[]{yawTo(at), Mth.clamp(pitch, -GUITAR_PITCH, GUITAR_PITCH)};
    }

    private float yawTo(Vec3 at) { return CompanionGaze.yawTo(c.getX(), c.getZ(), at.x, at.z); }

    private boolean inCone(float yaw) { return Math.abs(Mth.wrapDegrees(yaw - c.getYRot())) <= CONE; }
}
