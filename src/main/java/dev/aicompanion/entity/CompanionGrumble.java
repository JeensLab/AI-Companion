package dev.aicompanion.entity;

import dev.aicompanion.OpenRouterConfig;

/**
 * His ready words at the owner's blows, no model request (the bond itself is CompanionBond.hitByPlayer). The first blow gets a
 * first word, the second and third within the quiet pause (a minute by default) an «enough already», then silence until that pause
 * passes without a blow; in a fight (the owner may be swinging at a monster) only a soft «I am yours», once in half the quiet
 * pause, and the ladder stands still. The head turn to the owner is the touch's own (CompanionEntity.hurt, CompanionGaze). While
 * offended he mentions it once in a while. The decision takes the game time as a parameter; the world side below only asks
 * CompanionSocial to say it.
 */
public final class CompanionGrumble {
    public enum Step { NONE, FIRST, AGAIN, FOE }

    private static final int BLOWS_SAID = 3;

    private int quiet, foeGap, grudgeGap;
    private boolean on;
    private long lastBlow = Long.MIN_VALUE / 2, lastFoe = Long.MIN_VALUE / 2;
    private int blows;

    /** The pauses the player's settings open with: the defaults of the config. */
    public CompanionGrumble() {
        configure(true, OpenRouterConfig.DEFAULT_HIT_GRUMBLE_SECONDS, OpenRouterConfig.DEFAULT_GRUDGE_MINUTES);
    }

    public void setOn(boolean on) { this.on = on; }

    /** The player's setting: the quiet that restarts the ladder, the grudge pause in minutes. */
    void configure(boolean on, int quietSeconds, int grudgeMinutes) {
        this.on = on;
        quiet = 20 * quietSeconds;
        foeGap = Math.max(20, quiet / 2);
        grudgeGap = 20 * 60 * grudgeMinutes;
    }

    int quietGap() { return quiet; }
    int foeGap() { return foeGap; }
    int grudgeGap() { return grudgeGap; }

    /** The step for a blow at this game time. Not saved: a reload or a new body starts the ladder over, which only gives one more word. */
    public Step hit(long now, boolean fighting) {
        if (!on) return Step.NONE;
        if (fighting) {
            if (now - lastFoe < foeGap) return Step.NONE;
            lastFoe = now;
            return Step.FOE;
        }
        if (now - lastBlow >= quiet) blows = 0;
        lastBlow = now;
        blows++;
        return blows == 1 ? Step.FIRST : blows <= BLOWS_SAID ? Step.AGAIN : Step.NONE;
    }

    /** The player's setting (CompanionPreferences). */
    public static void configure(CompanionEntity companion, boolean on, int quietSeconds, int grudgeMinutes) {
        companion.social.grumble.configure(on, quietSeconds, grudgeMinutes);
    }

    /** The owner's blow (CompanionHappeningEvents.playerHit), on the server thread. */
    static void hit(CompanionEntity companion, long now, boolean fighting) {
        var event = switch (companion.social.grumble.hit(now, fighting)) {
            case NONE -> null;
            case FIRST -> CompanionInstantLines.Event.HIT;
            case AGAIN -> CompanionInstantLines.Event.HIT_AGAIN;
            case FOE -> CompanionInstantLines.Event.HIT_FOE;
        };
        if (event != null) companion.social.say(event);
    }

    /**
     * Offended, he brings it up now and then: near the owner, safe and free to talk, by the ordinary pacing of his remarks and the
     * grudge pause (five minutes by default). Asked once in ten seconds (CompanionSocial.tick), so the cost is one bond read in ten seconds.
     */
    static void remember(CompanionEntity companion, CompanionSocial social) {
        if (!companion.social.grumble.on || CompanionBond.Tier.of(companion.gazeBondScore()) != CompanionBond.Tier.OFFENDED) return;
        var player = companion.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (player == null || player.level() != companion.level() || companion.distanceToSqr(player) > voice * voice) return;
        social.line(CompanionInstantLines.Event.GRUDGE, companion.social.grumble.grudgeGap());
    }
}
