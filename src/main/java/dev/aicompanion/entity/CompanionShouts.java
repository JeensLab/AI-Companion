package dev.aicompanion.entity;

import dev.aicompanion.CompanionConversation;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.CompanionShoutLines;
import dev.aicompanion.CompanionShoutLines.Kind;
import dev.aicompanion.OpenRouterConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Witch;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * When he shouts (CompanionShoutLines has the words): after a hostile mob he killed himself, after a long fight once more about the
 * whole of it, when he gets into real peril (health, fire, lava) and when he is out of it. {@link Pace} decides from times and
 * flags alone; the rest reads the world. Nothing is saved: a reload forgets a pending shout.
 */
public final class CompanionShouts {
    /** The limits, without a world. Times are game ticks. */
    public static final class Pace {
        /** Kills this close together are one shout; a fight is over after ten seconds without a kill or a foe of his. */
        static final int SETTLE = 10, FIGHT_END = 200, LONG_FIGHT = 400, LONG_FIGHT_KILLS = 5, PLAIN_PER_FIGHT = 2;
        /** A word on the same turn of mood once per mood pause (a minute by default): fire that goes out and catches again is no news. */
        static final int PERIL_LASTED = 40;
        /** An ordinary kill waits this many times the shout pause. */
        private static final int PLAIN_FACTOR = 3;

        private int gap, plainGap, moodGap;
        private boolean on;
        private long lastShout = Long.MIN_VALUE / 2, lastAlarm = Long.MIN_VALUE / 2, lastRelief = Long.MIN_VALUE / 2;
        private Kind pending;
        private int pendingKills, fightKills, plainSaid;
        private long pendingSince, firstKill, lastKill, lastFight, perilSince = -1;
        private boolean mooded;

        /** The pauses the player's settings open with: the defaults of the config. */
        public Pace() {
            configure(true, OpenRouterConfig.DEFAULT_BATTLE_SHOUT_SECONDS, OpenRouterConfig.DEFAULT_BATTLE_MOOD_SECONDS);
        }

        public void setOn(boolean on) { this.on = on; }

        /** The player's setting: the shortest pause between shouts and the pause for the same turn of mood. */
        void configure(boolean on, int shoutSeconds, int moodSeconds) {
            this.on = on;
            gap = 20 * shoutSeconds;
            plainGap = PLAIN_FACTOR * gap;
            moodGap = 20 * moodSeconds;
        }

        int gap() { return gap; }
        int plainGap() { return plainGap; }
        int moodGap() { return moodGap; }

        /** A kill of his own. */
        public void kill(long now, Kind kind) {
            if (fightKills == 0 || now - lastFight > FIGHT_END) { fightKills = 0; plainSaid = 0; firstKill = now; }
            fightKills++;
            lastKill = lastFight = now;
            if (pending == null) pendingSince = now;
            pendingKills++;
            if (pending == null || rank(kind) > rank(pending)) pending = kind;
        }

        /** Saved the player over a near death over several at once over a particular mob over any. */
        static int rank(Kind kind) {
            return switch (kind) {
                case SAVED -> 4;
                case LOW_HEALTH -> 3;
                case MANY -> 2;
                case CREEPER, SKELETON, SPIDER, ENDERMAN, BLAZE, WITCH, BABY -> 1;
                case KILL, FIGHT_OVER, ALARM, RELIEF -> 0;
            };
        }

        /**
         * The shout due now, or null. {@code peril}: low health, fire or lava right now; {@code fighting}: he has a foe.
         * {@code quiet}: nothing speaks against a shout. What is due while it cannot be said is lost, never kept for later.
         */
        public Kind step(long now, boolean peril, boolean fighting, boolean quiet) {
            Kind mood = mood(now, peril);
            if (fighting && fightKills > 0) lastFight = now;
            Kind due = null;
            if (pending != null && now - pendingSince >= SETTLE) {
                Kind kill = pendingKills > 1 && rank(pending) < rank(Kind.MANY) ? Kind.MANY : pending;
                pending = null;
                pendingKills = 0;
                if (rank(kill) > 1 || plainSaid < PLAIN_PER_FIGHT) due = kill;
            } else if (pending == null && fightKills > 0 && now - lastFight >= FIGHT_END) {
                if (fightKills >= LONG_FIGHT_KILLS && lastKill - firstKill >= LONG_FIGHT) due = Kind.FIGHT_OVER;
                fightKills = 0;
                plainSaid = 0;
            }
            // The turn of mood goes ahead of a kill: it tells more.
            if (mood != null) due = mood;
            if (due == null || !on || !quiet || now - lastShout < (plain(due) ? plainGap : gap)) return null;
            lastShout = now;
            if (due == Kind.ALARM) lastAlarm = now;
            else if (due == Kind.RELIEF) lastRelief = now;
            else if (due != Kind.FIGHT_OVER && rank(due) <= 1) plainSaid++;
            return due;
        }

        private static boolean plain(Kind due) { return due != Kind.FIGHT_OVER && due != Kind.ALARM && due != Kind.RELIEF && rank(due) <= 2; }

        private Kind mood(long now, boolean peril) {
            // The first look only remembers: a world entered with him hurt is no sharp change.
            if (!mooded) { mooded = true; perilSince = peril ? now : -1; return null; }
            if (peril && perilSince < 0) {
                perilSince = now;
                return now - lastAlarm >= moodGap ? Kind.ALARM : null;
            }
            if (!peril && perilSince >= 0) {
                boolean lasted = now - perilSince >= PERIL_LASTED;
                perilSince = -1;
                return lasted && now - lastRelief >= moodGap ? Kind.RELIEF : null;
            }
            return null;
        }
    }

    private final Pace pace = new Pace();

    /** The player's setting (CompanionPreferences). */
    public static void configure(CompanionEntity companion, boolean on, int shoutSeconds, int moodSeconds) {
        companion.social.shouts.pace.configure(on, shoutSeconds, moodSeconds);
    }

    /** A mob died (CompanionHappeningEvents): only a hostile one that he himself killed, so never a pet's, a player's or a farm animal. */
    static void fell(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof CompanionEntity killer)) return;
        LivingEntity victim = event.getEntity();
        // The dragon has a word of its own (CompanionEndCrystals.WON): «Следующий!» was not it.
        if (!(victim instanceof Enemy) || victim instanceof Slime slime && slime.isTiny() || victim instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) return;
        killer.social.shouts.pace.kill(killer.level().getGameTime(), kind(killer, victim));
    }

    private static Kind kind(CompanionEntity killer, LivingEntity victim) {
        ServerPlayer owner = killer.getServer() == null ? null : killer.getServer().getPlayerList().getPlayer(killer.getOwnerId());
        if (owner != null && CompanionHappeningEvents.defended(owner, victim)) return Kind.SAVED;
        if (killer.getHealth() <= killer.getMaxHealth() * .35F) return Kind.LOW_HEALTH;
        if (victim.isBaby()) return Kind.BABY;
        if (victim instanceof Creeper) return Kind.CREEPER;
        if (victim instanceof net.minecraft.world.entity.monster.AbstractSkeleton) return Kind.SKELETON;
        if (victim instanceof Spider) return Kind.SPIDER;
        if (victim instanceof EnderMan) return Kind.ENDERMAN;
        if (victim instanceof Blaze) return Kind.BLAZE;
        if (victim instanceof Witch) return Kind.WITCH;
        return Kind.KILL;
    }

    /** Every few ticks on the server thread (CompanionSocial.tick). */
    void tick(CompanionEntity companion, CompanionSocial social) {
        long now = companion.level().getGameTime();
        // Under fire resistance neither fire nor lava is any danger to him.
        boolean peril = companion.getHealth() <= companion.getMaxHealth() * .35F
                || (companion.isOnFire() || companion.isInLava()) && !companion.hasEffect(MobEffects.FIRE_RESISTANCE);
        var player = companion.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        // A warning still heard, a retreat among them, and any other word just put on the channel go first. An important fact
        // may wait there for a screen to close (CompanionAmbientClient): it is not written over while it can still be said.
        String said = social.socialObservation();
        boolean factWaits = CompanionConversation.isUrgent(said) && !CompanionConversation.isWarning(said) && now - social.socialTime() < CompanionConversation.URGENT_TTL;
        boolean quiet = !factWaits && companion.isAlive() && companion.talksOnOwn() && !companion.isCrouching() && !companion.isSleeping()
                && companion.campfirePose() != CompanionCampfire.PLAYING && !social.warningHeard() && (social.socialSequence() == 0 || now - social.socialTime() >= 60)
                && player != null && player.isAlive() && player.level() == companion.level() && companion.distanceToSqr(player) <= voice * voice;
        Kind due = pace.step(now, peril && companion.isAlive(), companion.fighting(), quiet);
        if (due == null) return;
        // Straight on the channel, past the pacing of his remarks: a shout neither waits for it nor moves it.
        social.socialEvent(CompanionShoutLines.MARK + due.name());
        CompanionDiagnostics.event("", "shout", "kind", due.name());
    }
}
