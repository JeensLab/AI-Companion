package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/**
 * The floor of the mine expedition (moved out of {@link CompanionExpedition}): a 2x2 corridor off the stairs' foot up to
 * {@link CompanionShaftPlan#MAX_TUNNEL_CELLS}, and at every {@link CompanionShaftPlan#BRANCH_EVERY}th corridor cell a 1x2 branch of
 * {@link CompanionShaftPlan#BRANCH_CELLS} to the left, then one to the right, each walked back out of before the corridor goes on. A branch
 * that meets a plugged cave, rock it cannot pass, or {@link #DRY_BLOCKS} opened blocks in a row with no ore taken is closed short.
 * Every advance and branch is in the mine record, so a reload goes on where it stopped.
 */
final class CompanionExpeditionBranch {
    /** Blocks opened in a row with no ore taken, after which the branch under way is closed and the next one begun. */
    static final int DRY_BLOCKS = 100;

    private final CompanionWork w;
    private final CompanionExpeditionDig dig;
    private final CompanionExpeditionWalk lead;
    private final CompanionExpeditionCave cave;
    /** The corridor under way, null with none: the expedition begins the next one, or moves the base. */
    Direction corridor;
    /** Why the last corridor ended short, for the report. */
    String why = "";
    /** He stands at the stairs' foot after a refused corridor, so the next one needs no walk back. */
    boolean atFoot;
    /** In a branch of the corridor, not in the corridor itself; {@code side} is its direction. */
    private boolean branching;
    private Direction side;
    private BlockPos head;
    private int dry;

    CompanionExpeditionBranch(CompanionWork w, CompanionExpeditionDig dig, CompanionExpeditionWalk lead, CompanionExpeditionCave cave) {
        this.w = w;
        this.dig = dig;
        this.lead = lead;
        this.cave = cave;
    }

    void reset() {
        corridor = side = null;
        head = null;
        why = "";
        atFoot = branching = false;
        dry = 0;
    }

    /** The way he digs now: along the branch or the corridor; null with neither. */
    Direction along() { return branching ? side : corridor; }

    /** Ore was taken: the dry stretch starts again. */
    void oreTaken() { dry = 0; }

    /** Back into the last corridor of a mine from before, or none yet. A refused last corridor leaves him at the foot only when he stands there. */
    void enter(BlockPos here) {
        reset();
        List<CompanionMineSite.Tunnel> tunnels = w.mine.tunnels();
        if (tunnels.isEmpty()) return;
        CompanionMineSite.Tunnel last = tunnels.get(tunnels.size() - 1);
        BlockPos foot = w.mine.foot();
        if (w.mine.refused(foot, last.direction())) { atFoot = foot.distSqr(here) <= CompanionMineSite.NEAR_STAND; return; }
        corridor = last.direction();
        int slot = last.branches().size() - 1;
        branching = slot >= 0 && !CompanionMineBranches.finished(last.branches().get(slot)) && CompanionShaftPlan.branchAt(slot) == last.length();
        if (branching) side = CompanionShaftPlan.branchSide(corridor, slot);
        List<BlockPos> line = out(foot, last);
        walk(line, branching ? 0 : line.indexOf(foot.relative(corridor, last.length())), here);
    }

    /** A new corridor to {@code d} off the foot. */
    void begin(Direction d) {
        w.mine.openTunnel(d);
        corridor = d;
        branching = false;
        atFoot = false;
        head = w.mine.foot();
    }

    /** The walk out of the last corridor, wherever in it he is, to the foot: the next corridor starts there. */
    void walkToFoot(BlockPos here) {
        List<CompanionMineSite.Tunnel> tunnels = w.mine.tunnels();
        if (tunnels.isEmpty()) return;
        List<BlockPos> line = out(w.mine.foot(), tunnels.get(tunnels.size() - 1));
        walk(line, line.size() - 1, here);
    }

    /** The next advance of the floor; null while he walks his own cells, or when the corridor is done ({@link #corridor} is null then). */
    CompanionExpeditionStep next() {
        if (!lead.done()) {
            if (lead.tick() == CompanionExpeditionWalk.Result.STUCK) { lead.clear(); corridor = null; why = "не смог пройти по своему ходу"; }
            return null;
        }
        List<CompanionMineSite.Tunnel> tunnels = w.mine.tunnels();
        if (tunnels.isEmpty()) { corridor = null; return null; }
        CompanionMineSite.Tunnel t = tunnels.get(tunnels.size() - 1);
        BlockPos foot = w.mine.foot();
        if (branching) {
            int slot = t.branches().size() - 1;
            int entry = t.branches().get(slot);
            if (!CompanionMineBranches.finished(entry) && dry >= DRY_BLOCKS) {
                w.mine.closeBranch();
                dry = 0;
                w.owner.workStatus("Долго нет руды в этой ветке, начинаю следующую.");
            } else if (!CompanionMineBranches.finished(entry)) {
                head = CompanionMineBranches.branchCell(foot, t, slot, CompanionMineBranches.length(entry));
                if (!cave.crossesSeal(CompanionShaftPlan.branchCells(head, side))) return CompanionExpeditionStep.branch(w, dig, head, side);
                w.mine.closeBranch();
            }
            // The branch is done: back out of it to its corridor cell, where the next one starts.
            branching = false;
            List<BlockPos> line = new ArrayList<>();
            for (int k = 0; k <= CompanionMineBranches.length(w.mine.tunnels().get(tunnels.size() - 1).branches().get(slot)); k++) line.add(CompanionMineBranches.branchCell(foot, t, slot, k));
            walk(line, 0, w.owner.blockPosition());
            return null;
        }
        int slot = t.branches().size(), at = CompanionShaftPlan.branchAt(slot);
        // ponytail: a corridor already longer than its next branch (one of an old save, or carved before the branches) gets no branches
        // behind him: each is closed at length 0, so he digs on from its end instead of walking back. Upgrade: dig them on the way out.
        if (at < t.length() && w.mine.openBranch()) { w.mine.closeBranch(); return null; }
        if (at <= t.length() && w.mine.openBranch()) {
            branching = true;
            side = CompanionShaftPlan.branchSide(corridor, slot);
            List<BlockPos> line = new ArrayList<>();
            for (int k = 0; k <= t.length(); k++) line.add(foot.relative(corridor, k));
            walk(line, at, w.owner.blockPosition());
            return null;
        }
        if (t.length() >= CompanionShaftPlan.MAX_TUNNEL_CELLS) { corridor = null; return null; }
        head = foot.relative(corridor, t.length());
        if (cave.crossesSeal(CompanionShaftPlan.tunnelCells(head, corridor))) { corridor = null; why = "дальше пещера"; return null; }
        return CompanionExpeditionStep.tunnel(w, dig, head, corridor);
    }

    void arrived(CompanionExpeditionStep done) {
        head = done.to;
        dry += done.cells().size();
        if (branching) {
            w.mine.extendBranch();
            List<Integer> branches = w.mine.tunnels().get(w.mine.tunnels().size() - 1).branches();
            w.owner.workStatus("Копаю ветку на " + CompanionExpeditionReport.name(side) + ", прошёл " + CompanionMineBranches.length(branches.get(branches.size() - 1)) + ".");
        } else {
            w.mine.extendTunnel();
            w.owner.workStatus("Копаю коридор на " + CompanionExpeditionReport.name(corridor) + ", прошёл " + w.mine.tunnels().get(w.mine.tunnels().size() - 1).length() + ".");
        }
    }

    /** A branch that cannot go on is closed and the next one begun; a corridor that cannot ends, and the next direction is taken. */
    void blocked(CompanionExpeditionStep failed) {
        if (branching) { w.mine.closeBranch(); return; }
        corridor = null;
        why = failed.why;
    }

    /** The corridor with its last branch, from that branch's end (if he is still by it) back to the foot. */
    private static List<BlockPos> out(BlockPos foot, CompanionMineSite.Tunnel t) {
        List<BlockPos> line = new ArrayList<>(CompanionMineBranches.wayOut(foot, t));
        line.add(foot);
        return line;
    }

    /** Along {@code line} from the cell of it nearest to {@code here} to the cell at {@code target}, either way. */
    private void walk(List<BlockPos> line, int target, BlockPos here) {
        int start = Math.max(0, CompanionExpeditionRecord.nearest(line, here, Double.POSITIVE_INFINITY));
        List<BlockPos> path = new ArrayList<>();
        if (start <= target) path.addAll(line.subList(start, target + 1));
        else for (int i = start; i >= target; i--) path.add(line.get(i));
        lead.set(path, 0);
    }
}
