package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/**
 * Geometry of the floor of the mine: a 2x2 corridor (its lane 0 here, lane 1 in {@link CompanionShaftPlan#tunnelCells}) off the stairs' foot, and off it 1x2 branches of {@link CompanionShaftPlan#BRANCH_CELLS}
 * on both sides at every {@link CompanionShaftPlan#BRANCH_EVERY}th corridor cell. A branch entry of {@link CompanionMineSite.Tunnel} is its
 * length, plus {@link #CLOSED} when it was ended short (lava, a cave, a long dry stretch) and is not dug on. Pure: no world is read.
 */
public final class CompanionMineBranches {
    public static final int CLOSED = 1000;

    private CompanionMineBranches() { }

    public static int length(int entry) { return entry % CLOSED; }

    public static boolean closed(int entry) { return entry >= CLOSED; }

    /** Dug to its full length or closed short: the next slot comes next. */
    static boolean finished(int entry) { return closed(entry) || length(entry) >= CompanionShaftPlan.BRANCH_CELLS; }

    /** A branch entry read from a save, kept within its bounds. */
    static int sane(int entry) {
        int length = Math.max(0, Math.min(CompanionShaftPlan.BRANCH_CELLS, length(Math.max(0, entry))));
        return entry >= CLOSED ? length + CLOSED : length;
    }

    /** The feet cell {@code k} of the branch in {@code slot} of the corridor {@code t}; cell 0 is the corridor cell it starts from. */
    static BlockPos branchCell(BlockPos foot, CompanionMineSite.Tunnel t, int slot, int k) {
        return foot.relative(t.direction(), CompanionShaftPlan.branchAt(slot)).relative(CompanionShaftPlan.branchSide(t.direction(), slot), k);
    }

    /** {@code pos} is a cell (feet or head) of the corridor {@code t} off {@code foot}, either lane, or of a branch dug off it; worked out from the record. */
    static boolean holds(BlockPos foot, CompanionMineSite.Tunnel t, BlockPos pos) {
        int up = pos.getY() - foot.getY();
        if (up < 0 || up > 1) return false;
        Direction d = t.direction(), right = CompanionShaftPlan.right(d);
        int dx = pos.getX() - foot.getX(), dz = pos.getZ() - foot.getZ();
        int along = dx * d.getStepX() + dz * d.getStepZ(), across = dx * right.getStepX() + dz * right.getStepZ();
        if (along >= 1 && along <= t.length() && (across == 0 || across == 1)) return true;
        for (int slot = 0; slot < t.branches().size(); slot++) {
            if (along != CompanionShaftPlan.branchAt(slot)) continue;
            int k = CompanionShaftPlan.branchSide(d, slot) == right ? across : -across;
            if (k >= 1 && k <= length(t.branches().get(slot))) return true;
        }
        return false;
    }

    /** The feet cells of the corridor (1 to its length) and of every branch dug off it. */
    public static List<BlockPos> feet(BlockPos foot, CompanionMineSite.Tunnel t) {
        List<BlockPos> cells = new ArrayList<>(t.length());
        for (int k = 1; k <= t.length(); k++) cells.add(foot.relative(t.direction(), k));
        for (int slot = 0; slot < t.branches().size(); slot++) {
            for (int k = 1; k <= length(t.branches().get(slot)); k++) cells.add(branchCell(foot, t, slot, k));
        }
        return cells;
    }

    /**
     * The way out of the corridor {@code t} towards the foot, the far end first: the last branch from its end while the corridor ends at it (he is
     * in that branch, or back from it), then the corridor from its end back. Each cell is next to the one before it.
     */
    static List<BlockPos> wayOut(BlockPos foot, CompanionMineSite.Tunnel t) {
        List<BlockPos> cells = new ArrayList<>();
        int slot = t.branches().size() - 1;
        if (slot >= 0 && CompanionShaftPlan.branchAt(slot) == t.length()) {
            for (int k = length(t.branches().get(slot)); k >= 1; k--) cells.add(branchCell(foot, t, slot, k));
        }
        for (int k = t.length(); k >= 1; k--) cells.add(foot.relative(t.direction(), k));
        return cells;
    }
}
