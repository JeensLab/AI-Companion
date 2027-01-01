package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

/**
 * His ready words on the weather and on a blast (CompanionInstantLines), no model request. The weather is looked at once in forty
 * ticks: what has begun or ended where he sees it, under the open sky in a biome where something falls. A spell of rain or snow
 * gets one word, its thunder one more; a word his pacing refuses waits for a later look. A blast is heard by its event and
 * answered on his next tick, when it is known whom it hurt. Nothing is saved: after a load, or a long while with talking off,
 * what is already on or over is no news.
 * The player may switch all of it off; what was on or waiting then is no news later.
 */
final class CompanionWorldTalk {
    /** How long after the rain stops the word on it may still wait. */
    private static final int ENDED_FRESH = 20 * 60 * 2;
    /** A look comes every forty ticks; after a longer break than this what he saw before it says nothing. */
    private static final int LOOK_BROKEN = 200;
    private boolean raining, rainSpoken, thunderSpoken;
    private long lookedAt = -1, endedUntil, blastAt = -1, blastSaidAt = -1;
    private boolean on = true;

    /** Saved with him and kept over a death (CompanionEntityNbt), so a new body keeps to it before the client's next sync. */
    static final String KEY = "WorldComments";

    void configure(boolean on) {
        this.on = on;
        if (!on) { lookedAt = -1; blastAt = -1; }
    }

    /** Whether he speaks of the weather and of blasts at all: the word on a lightning and the model's topic of the rain ask it too. */
    boolean on() { return on; }

    void save(net.minecraft.nbt.CompoundTag tag) { tag.putBoolean(KEY, on); }

    /** An old save has no record: on. */
    void load(net.minecraft.nbt.CompoundTag tag) { configure(!tag.contains(KEY) || tag.getBoolean(KEY)); }

    void look(CompanionEntity owner, CompanionSocial social) {
        if (!on) return;
        var level = owner.level();
        long now = level.getGameTime();
        var falls = falls(owner);
        boolean seen = falls != Biome.Precipitation.NONE, rain = level.isRaining(), thunder = level.isThundering();
        if (lookedAt < 0 || now - lookedAt > LOOK_BROKEN) { raining = rain; rainSpoken = rain; thunderSpoken = thunder; endedUntil = 0; }
        lookedAt = now;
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
    private static Biome.Precipitation falls(CompanionEntity owner) {
        if (!(owner.level() instanceof ServerLevel level) || !CompanionInstantLines.underSky(level, owner)) return Biome.Precipitation.NONE;
        var at = owner.blockPosition();
        return level.getBiome(at).value().getPrecipitationAt(at);
    }

    /** A blast within his hearing (CompanionInstantLines.blown), before its damage is dealt. */
    void heardBlast(long now) { if (on) blastAt = now; }

    void answerBlast(CompanionEntity owner, CompanionSocial social) {
        if (blastAt < 0) return;
        long now = owner.level().getGameTime();
        boolean fresh = now - blastAt <= 5;
        blastAt = -1;
        var player = owner.getOwnerPlayer();
        // A blast that hurt him or the player is no matter for a remark.
        // The player's pause between remarks, in percent, stretches or shortens this one too, at once.
        boolean early = blastSaidAt >= 0 && now < blastSaidAt + (long) social.commentGap(CompanionInstantLines.Event.BLAST) * owner.murmurIntervalPercent() / 100;
        if (!fresh || early || player == null || owner.hurtTime > 0 || player.hurtTime > 0) return;
        if (social.say(CompanionInstantLines.Event.BLAST)) blastSaidAt = now;
    }
}
