package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionBuildPlacement.Block;
import dev.aicompanion.entity.CompanionBuildPlacement.Preview;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which blocks of a standing ghost the world does not cover yet. Every change of them bakes the whole ghost anew on the render thread, so
 * a big building is looked at once a second: a bake for each block he sets would be a hitch of the picture each time. No client classes
 * here, so that a GameTest can count the bakes.
 */
public final class CompanionGhostWatch {
    private static final int BIG = 500, BIG_TICKS = 20;
    private final Preview preview;
    private final BlockPos corner;
    private final Set<BlockPos> hidden = new HashSet<>();
    private long next = Long.MIN_VALUE;

    public CompanionGhostWatch(Preview preview, BlockPos corner) { this.preview = preview; this.corner = corner; }

    /** What to bake now, or null: the ghost is as it was baked, or it is not time to look again. {@code bare}: nothing is baked yet. */
    public List<Block> toBake(Level level, Set<BlockPos> replacements, boolean bare) {
        long now = level.getGameTime();
        if (now < next && !bare) return null;
        next = now + (preview.blocks().size() < BIG ? 1 : BIG_TICKS);
        if (!preview.refreshHidden(level, corner, replacements, hidden) && !bare) return null;
        return preview.blocks().stream().filter(block -> !hidden.contains(block.rel())).toList();
    }
}
