package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Where the entrance of a new mine is looked for: near him, and with no spot there (a desert, the badlands, the shore of a lake) on the surface farther
 * off. The goal stopped there for good, with grass in sight twenty blocks away (ticket 191, point 21). One ring a tick: no tick pays for the whole look.
 */
final class CompanionExpeditionSurvey {
    static final int NEAR_RADIUS = 12;
    /** As far as he goes for an entrance: from the corner of the farthest ring it is still about the distance he walks to a known one. */
    private static final int FAR_RADIUS = 48, FAR_STEP = 4;
    /** Afloat in a pool under a cliff, the surface lies above the reach of the entrance search from his height: it is looked for this much higher, up to the limit. */
    private static final int POOL_RISE = 8, MAX_POOL_RISE = 32;
    /** Short: with the report before it the goal says two hundred characters of it, and what to do is at its end. */
    static final String NO_GROUND = "Для шахты нужна земля или камень, не песок и не терракота, без воды и построек рядом. Отведи меня туда.";

    private final CompanionEntity owner;
    /** The last ring farther off that was looked at; 0: none yet. */
    private int ring;
    /** He climbed out where no stair begins: the look is for a new place, the old mine is no way on (its stairs led him here), and with no place found it is forgotten: led to good ground, he does not go back to it. */
    private boolean away;

    CompanionExpeditionSurvey(CompanionEntity owner) { this.owner = owner; }

    void reset() { ring = 0; away = false; }

    /** Starts the look anew from the spot he climbed out to; false under a roof: that may be a cave yet. */
    boolean lookFrom(ServerLevel level, BlockPos here) {
        if (!CompanionExpeditionRecord.underSky(level, here.above())) return false;
        ring = 0;
        return away = true;
    }

    boolean away() { return away; }

    CompanionShaftPlan.Entrance near(ServerLevel level, BlockPos here) {
        if (ring > 0) return null;
        CompanionShaftPlan.Entrance entrance = CompanionShaftPlan.chooseEntrance(level, here, NEAR_RADIUS);
        // Afloat in a pool at the foot of a cliff (a water-filled pit), the surface is out of the search's reach from his height: higher up, the walk or the way he cuts out of the water gets him there.
        for (int up = POOL_RISE; entrance == null && owner.isInWater() && up <= MAX_POOL_RISE; up += POOL_RISE) entrance = CompanionShaftPlan.chooseEntrance(level, here.above(up), NEAR_RADIUS);
        return entrance;
    }

    /** The next ring farther off, one a call: null with none on it, and the look goes on next tick unless it is {@link #over}. */
    CompanionShaftPlan.Entrance far(ServerLevel level, BlockPos here) {
        ring = Math.max(ring, NEAR_RADIUS) + FAR_STEP;
        CompanionShaftPlan.Entrance entrance = CompanionShaftPlan.entranceOnRing(level, here, ring, FAR_STEP);
        if (entrance == null) return null;
        ring = 0;
        owner.workStatus("Здесь лестницу в шахту не выкопать, иду туда, где земля или камень.");
        return entrance;
    }

    boolean over() { return ring >= FAR_RADIUS; }

    /**
     * No stair is dug yet and the spot for it is far from him: it is given up and looked for anew from where he stands, near him first. Led off to good
     * ground, he left it and went back to the foot of a cliff he had no way down to. Under a roof he may be in a cave: from there the spot is the way out.
     */
    static boolean forgets(ServerLevel level, CompanionMineSite mine, BlockPos here) {
        if (dug(mine) || here.distSqr(mine.entrance()) <= NEAR_RADIUS * NEAR_RADIUS * 2 || !CompanionExpeditionRecord.underSky(level, here.above())) return false;
        mine.clear();
        return true;
    }

    private static boolean dug(CompanionMineSite mine) { return !mine.stands().isEmpty() || mine.openedTotal() > 0; }

    /** ponytail: other ground still farther off is not tried after a walk that failed, the player is asked. Upgrade: the look goes on past the spot. */
    static String noWay(CompanionMineSite mine) {
        return "Не смог дойти до входа в шахту." + (dug(mine) ? "" : " Отведи меня туда, где земля или камень.");
    }
}
