package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

import java.util.HashSet;
import java.util.Set;

/** The water the bottles of a brew are filled at: found where the order was given, gone back to, others tried when it is out of reach. */
final class CompanionBrewWater {
    private static final int NEAR = 16, TRIES = 4, SAME_POND = 3;
    private static final double REACH = 4;
    /** How far the remembered water may be to be gone back to when none is found about. */
    private static final int BACK = 48;

    private final CompanionWork w;
    /** The place found; saved with the order. */
    BlockPos at;
    private BlockPos origin, old;
    private final Set<BlockPos> dry = new HashSet<>();

    CompanionBrewWater(CompanionWork w) { this.w = w; }

    /** A new order, or one taken up far from the water remembered, looks for it anew. */
    void begin(boolean goesOn) {
        dry.clear();
        old = null;
        if (goesOn && at != null && at.closerThan(w.owner.blockPosition(), NEAR)) return;
        if (goesOn) old = at;
        at = null;
        origin = w.owner.blockPosition();
    }

    /**
     * A source with no solid block over it: a bottle takes nothing from it. Looked for around where the order was given, then around
     * him; once, not each tick.
     */
    // ponytail: open water only, not a filled cauldron; add it when a player with a cauldron and no water asks.
    BlockPos find(ServerLevel level) {
        if (at != null && (!level.hasChunkAt(at) || isWater(level, at))) return at;
        at = origin == null || !level.hasChunkAt(origin) ? null : search(level, origin);
        if (at == null) at = search(level, w.owner.blockPosition());
        if (at == null && old != null && !dry.contains(old) && old.closerThan(w.owner.blockPosition(), BACK)) at = old;
        return at;
    }

    private BlockPos search(ServerLevel level, BlockPos from) {
        return BlockPos.findClosestMatch(from, NEAR, 6, pos -> isWater(level, pos) && dry.stream().noneMatch(bad -> bad.closerThan(pos, SAME_POND)))
                .map(BlockPos::immutable).orElse(null);
    }

    private static boolean isWater(ServerLevel level, BlockPos pos) {
        var fluid = level.getFluidState(pos);
        return fluid.isSource() && fluid.is(FluidTags.WATER) && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    /** Whether he has the found water within reach and sight; else a step towards it, or it is given up for another. */
    boolean reached(ServerLevel level) {
        BlockPos water = at;
        if (CompanionWaterFill.seen(w.owner, level, w.owner.getEyePosition(), water, REACH)) return true;
        if (!water.equals(w.heading)) { w.heading = water; w.resetApproach(); }
        w.owner.movementIntent(water);
        if (w.approach(level, water, REACH, cell -> true, eye -> CompanionWaterFill.seen(w.owner, level, eye, water, REACH)))
            w.owner.workStatus("Иду к воде набрать склянки.");
        else {
            dry.add(water);
            at = null;
            w.heading = null;
        }
        return false;
    }

    /** Null while there is another source to try, else why the bottles stay empty. */
    String givenUp(ServerLevel level) {
        if (dry.size() < TRIES && find(level) != null) return null;
        return dry.isEmpty() ? "Воды рядом не нашёл." : "Не смог подойти к воде.";
    }
}
