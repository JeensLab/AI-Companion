package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

/**
 * His ready words on the weather and on a blast (CompanionInstantLines), no model request. The weather is looked at once in forty
 * ticks: what has begun or ended where he sees it, under the open sky in a biome where something falls. A spell of rain or snow
 * gets one word, its thunder one more; a word his pacing refuses waits for a later look. A blast is heard by its event and
 * answered on his next tick, when it is known whom it hurt. Nothing is saved: after a load what is already on is no news.
 */
final class CompanionWorldTalk {
    /** How long after the rain stops the word on it may still wait. */
    private static final int ENDED_FRESH = 20 * 60 * 2;
    private final CompanionEntity owner;
    private boolean looked, raining, rainSpoken, thunderSpoken;
    private long endedUntil, blastAt = -1, nextBlast;

    CompanionWorldTalk(CompanionEntity owner) { this.owner = owner; }

    void look(CompanionSocial social) {
        var level = owner.level();
        long now = level.getGameTime();
        var falls = falls();
        boolean seen = falls != Biome.Precipitation.NONE, rain = level.isRaining(), thunder = level.isThundering();
        if (!looked) { looked = true; raining = rain; rainSpoken = rain && seen; thunderSpoken = thunder && seen; }
        if (rain) endedUntil = 0;
        else if (raining) endedUntil = now + ENDED_FRESH;
        raining = rain;
        if (!rain) rainSpoken = false;
        if (!thunder) thunderSpoken = false;
        // Under a roof he sees none of it, and an end of the rain he did not watch is not spoken of later.
        if (!seen) { endedUntil = 0; return; }
        if (!rain) {
            if (now < endedUntil && social.line(CompanionInstantLines.Event.RAIN_OVER)) endedUntil = 0;
        } else if (falls == Biome.Precipitation.SNOW) {
            if (!rainSpoken) rainSpoken = social.line(CompanionInstantLines.Event.SNOW);
        } else if (thunder && !thunderSpoken) {
            if (social.line(CompanionInstantLines.Event.THUNDER)) rainSpoken = thunderSpoken = true;
        } else if (!rainSpoken) rainSpoken = social.line(CompanionInstantLines.Event.RAIN);
    }

    /** What the biome lets fall on him: NONE under a roof or underground, in a desert, the Nether and the End. */
    private Biome.Precipitation falls() {
        if (!(owner.level() instanceof ServerLevel level) || !CompanionInstantLines.underSky(level, owner)) return Biome.Precipitation.NONE;
        var at = owner.blockPosition();
        return level.getBiome(at).value().getPrecipitationAt(at);
    }

    /** A blast within his hearing (CompanionInstantLines.blown), before its damage is dealt. */
    void heardBlast() { blastAt = owner.level().getGameTime(); }

    void answerBlast(CompanionSocial social) {
        if (blastAt < 0) return;
        long now = owner.level().getGameTime();
        boolean fresh = now - blastAt <= 5;
        blastAt = -1;
        var player = owner.getOwnerPlayer();
        // A blast that hurt him or the player is no matter for a remark.
        if (!fresh || now < nextBlast || player == null || owner.hurtTime > 0 || player.hurtTime > 0) return;
        if (social.say(CompanionInstantLines.Event.BLAST)) nextBlast = now + CompanionInstantLines.Event.BLAST.gap;
    }
}
