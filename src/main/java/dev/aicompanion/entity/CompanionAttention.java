package dev.aicompanion.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * Where his head goes and how he stands while nothing else claims him. His eyes on the player when he speaks, is touched or is
 * looked at (CompanionGaze, owner 29.10), and the lively habits («Живые повадки»): a turn to the sound of a monster or a blast,
 * a look where the player has been gazing, a crouch beside a crouching player. One order for the head: the talk and the touch,
 * then a sound, then the player's gaze. The habits want him at ease and not offended; none says a word or asks the model.
 */
public final class CompanionAttention {
    /** How long the eyes stay on the player after he says something (CompanionGaze): three seconds. */
    static final int GAZE_TALK_TICKS = 60;
    /** The cosine of the cone of the player's gaze that counts as looking at him. */
    private static final double GAZE_SEEN_COS = 0.94D;
    /** How close the player's body must be for the touch to count: the two bodies touch at about a block. */
    private static final double GAZE_TOUCH_RANGE_SQR = 1.5D * 1.5D;
    /** How far away the player's own gaze still reaches him: ten blocks, no eye contact across the meadow (owner 29.10). */
    private static final double GAZE_SEEN_RANGE_SQR = 10.0D * 10.0D;
    /** How fast the head turns to the player when he speaks to him, and to whatever else takes his eye. */
    private static final float GAZE_TURN_YAW = 30.0F;
    private static final float GAZE_TURN_PITCH = 30.0F;

    /** A second and a half on the sound, then none for eight seconds: a pack of zombies does not spin his head. A blast waits only for a blast. */
    private static final int SOUND_LOOK_TICKS = 30, SOUND_PAUSE_TICKS = 160;
    /** A monster's step is played at .15 of full, its voice at 1, the smallest slime's at .4: steps are not heard. */
    private static final float VOICE_VOLUME = 0.3F;
    /** The player's eyes are read every half second; held within five degrees for two seconds, they are on something. */
    private static final int STARE_CHECK_TICKS = 10, STARE_HELD_TICKS = 40, STARE_LOOK_TICKS = 50, STARE_PAUSE_TICKS = 200;
    private static final double STARE_HELD_COS = 0.996D, STARE_RANGE_SQR = 8.0D * 8.0D, STARE_REACH = 32.0D;
    private static final int CROUCH_DELAY_TICKS = 5;
    private static final double CROUCH_RANGE_SQR = 6.0D * 6.0D;

    private final CompanionEntity c;
    /** Saved and kept over a death (CompanionEntityNbt): a new body keeps the player's switch before the client's next sync. */
    static final String KEY = "LivelyHabits";
    /** The player's switch for the habits, pushed by every sync (CompanionPreferences); the eye contact is not under it. */
    private boolean on = true;
    private Vec3 soundAt, held, stareAt;
    private long soundUntil, nextSound, nextBlast, heldSince, stareUntil, nextStare;
    private int crouchTicks;

    CompanionAttention(CompanionEntity companion) { this.c = companion; }

    public static void setOn(CompanionEntity companion, boolean on) { companion.attention.on = on; }

    boolean lively() { return on; }

    void save(CompoundTag tag) { tag.putBoolean(KEY, on); }

    /** An old save has no record: on. */
    void load(CompoundTag tag) { on = !tag.contains(KEY) || tag.getBoolean(KEY); }

    /** Every server tick, after his goals have had their say on the look. */
    void tick() {
        var player = c.getOwnerPlayer();
        boolean answering = answer(player);
        long now = c.level().getGameTime();
        if (c.tickCount % STARE_CHECK_TICKS == 0) watch(player, now);
        crouch(player);
        Vec3 at = now < soundUntil ? soundAt : now < stareUntil ? stareAt : null;
        if (!answering && at != null && !c.social.foeSight.glancing() && atEase()) c.getLookControl().setLookAt(at.x, at.y, at.z, GAZE_TURN_YAW, GAZE_TURN_PITCH);
    }

    /** The eye contact of a word, a touch or a look; true while it holds his head. */
    private boolean answer(ServerPlayer player) {
        // He speaks: the eyes are on the player while he does, and an offended bond rests them on the ground ahead instead
        // (CompanionGaze, owner 29.10). Work and hunting keep the eyes entirely: he does not turn even to talk (owner 31.10).
        // Sitting by the fire his eyes are on the fire only, even when the player speaks to him or looks at him (owner 09.11).
        boolean seated = c.campfirePose() != CompanionCampfire.STANDING, answering = false;
        if (seated) c.gazeTalkTicks = 0;
        if (c.gazeTalkTicks > 0) {
            c.gazeTalkTicks--;
            // A body that touches him is answered even while he works; a fight keeps its target (owner 31.10).
            boolean touched = player != null && c.getTarget() == null && c.distanceToSqr(player) < GAZE_TOUCH_RANGE_SQR;
            if (player != null && (touched || !c.gazeBusy()) && c.distanceToSqr(player) <= GAZE_SEEN_RANGE_SQR) {
                answering = true;
                if (c.gazeMeetsEyes()) c.getLookControl().setLookAt(player, GAZE_TURN_YAW, GAZE_TURN_PITCH);
                else {
                    var ground = CompanionGaze.groundAhead(c);
                    c.getLookControl().setLookAt(ground.x, ground.y, ground.z);
                }
            }
        }
        // The player looks at him or touches him: he looks back while those eyes are on him, but never while he works
        // (CompanionGaze, owner 29.10).
        if (player != null && !seated && c.gazeMeetsEyes()) {
            // A body that touches his own counts as being addressed even in the middle of work (the owner asked for this, 31.10).
            if (c.distanceToSqr(player) < GAZE_TOUCH_RANGE_SQR) c.gazeTalk();
            // The gaze of the player only counts while his own work does not hold his eyes.
            else if (!c.gazeBusy() && c.distanceToSqr(player) < GAZE_SEEN_RANGE_SQR && player.hasLineOfSight(c) && looksAtHim(player)) c.gazeTalk();
        }
        return answering;
    }

    private boolean looksAtHim(ServerPlayer player) {
        var toHim = new Vec3(c.getX() - player.getX(), c.getEyeY() - player.getEyeY(), c.getZ() - player.getZ()).normalize();
        return player.getViewVector(1.0F).dot(toHim) > GAZE_SEEN_COS;
    }

    /**
     * Nothing claims him: the habits are only for a companion at ease, and never for an offended one. A creeper close by is no
     * ease even with no target of his: his guard from it keeps its own eyes.
     */
    private boolean atEase() {
        return on && !c.gazeBusy() && !c.nearbyExplosiveThreat && c.campfirePose() == CompanionCampfire.STANDING && !c.gestures.holding() && !c.isPassenger()
                && !c.isInWater() && !c.isSleeping() && c.gazeMeetsEyes();
    }

    /** The player's eyes held still on something that is not him: one ray to it, and he looks there too. */
    private void watch(ServerPlayer player, long now) {
        if (player == null) { held = null; return; }
        Vec3 view = player.getViewVector(1.0F);
        if (held == null || view.dot(held) < STARE_HELD_COS) { held = view; heldSince = now; return; }
        if (now - heldSince < STARE_HELD_TICKS || now < nextStare || now < soundUntil || c.gazeTalkTicks > 0
                || c.distanceToSqr(player) > STARE_RANGE_SQR || looksAtHim(player) || !atEase()
                // Last, the dearest: eyes he cannot see, behind a wall or a floor up, tell him nothing.
                || !c.hasLineOfSight(player)) return;
        stareAt = player.pick(STARE_REACH, 1.0F, false).getLocation();
        stareUntil = now + STARE_LOOK_TICKS;
        nextStare = stareUntil + STARE_PAUSE_TICKS;
    }

    /** Down a moment after the player beside him, where he sees him; up with him, or as soon as anything claims him. */
    private void crouch(ServerPlayer player) {
        boolean along = player != null && player.isCrouching() && c.distanceToSqr(player) <= CROUCH_RANGE_SQR
                && c.getNavigation().isDone() && !c.getMoveControl().hasWanted() && atEase();
        if (!along) {
            crouchTicks = 0;
            // Only his own crouch is undone: the swimming and the sleeping poses are not this component's.
            if (c.getPose() == Pose.CROUCHING && !(c.getNavigation() instanceof CompanionNavigation nav && nav.bridging())) c.setPose(Pose.STANDING);
        } else if (++crouchTicks % CROUCH_DELAY_TICKS == 0) {
            boolean seen = c.hasLineOfSight(player);
            if (c.getPose() == (seen ? Pose.STANDING : Pose.CROUCHING)) c.setPose(seen ? Pose.CROUCHING : Pose.STANDING);
        }
    }

    /** A monster's voice. Every sound of the world comes here: its source and loudness are checked first, then who is near. */
    public static void heard(PlayLevelSoundEvent.AtPosition event) {
        if (event.getSource() == SoundSource.HOSTILE && event.getOriginalVolume() >= VOICE_VOLUME && event.getLevel() instanceof ServerLevel level)
            noise(level, event.getPosition(), false);
    }

    /** A blast's sound is played by the client alone: the server hears it by the explosion itself. */
    public static void exploded(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) noise(level, event.getExplosion().center(), true);
    }

    /** Within the same sixteen blocks he hears a fuse from. */
    private static void noise(ServerLevel level, Vec3 at, boolean blast) {
        double range = CompanionInstantLines.HEARING;
        for (var companion : level.getEntitiesOfClass(CompanionEntity.class, new AABB(at, at).inflate(range),
                companion -> companion.position().distanceToSqr(at) <= range * range))
            companion.attention.turnTo(at, blast);
    }

    private void turnTo(Vec3 at, boolean blast) {
        long now = c.level().getGameTime();
        if (now < (blast ? nextBlast : nextSound) || !atEase()) return;
        soundAt = at;
        soundUntil = now + SOUND_LOOK_TICKS;
        nextSound = now + SOUND_PAUSE_TICKS;
        if (blast) nextBlast = nextSound;
    }
}
