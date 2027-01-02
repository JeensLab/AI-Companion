package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.BinaryHeap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The companion's own route search: A* over the cells he can stand or swim in, the cost of a move in ticks (CompanionMoves),
 * the straight distance to the targets over his walking speed as the estimate (weighted a little: the first route that arrives is
 * a few percent from the quickest, and far fewer cells are expanded). Limits as the game's search had: a cell farther than
 * {@code range} from the start is not expanded, no route is longer than {@code range} (a goal beyond it is far: walked in legs),
 * and one search expands at most {@link #BUDGET} cells. The search is resumable: {@link #advance} expands a share of the cells and
 * keeps the open set, so it goes on over the ticks (CompanionNavigation gives each tick its share) and the best part found so far
 * can be walked meanwhile ({@link #partialFrom}). It owns its evaluator (and so its cells). It ends FOUND (the route, a game
 * {@link Path}) or EXHAUSTED (the way to the cell that came nearest, as the game's was).
 */
final class CompanionSearch {
    /** Cells one search may expand: the game's 2048 for a range of 128, three times over (CompanionEntity). */
    static final int BUDGET = 2048 * 3;
    /** The estimate is this much dearer than the straight way: a hilly route (climbs cost more than the estimate knows) is found in fewer cells. */
    static final float WEIGHT = 1.5F;
    /** A way over a sea lays a block at every step, five times as dear as the walk the estimate counts: with the plain weight it looked over all the land about first. */
    private static final float SEA_WEIGHT = 3;
    /** A goal farther than the range is not seen by the search: it stops once a cell this share of the range nearer to it is found (the next leg searches on from there). */
    static final float FAR_LEG = .5F;
    /** This search's own cell budget: BUDGET, lowered by a GameTest only. */
    int budget = BUDGET;

    enum State { RUNNING, FOUND, EXHAUSTED }

    /** The box of the cells searches expanded: a block changed farther from it than a move looks was read by none of them, and opens and shuts no way of theirs. */
    static final class Seen {
        /** A jump over two cells, the landing and the ring round it; a fall of twenty into water that catches him; the ten of water he swims up through. */
        private static final int SIDE = 6, DOWN = 24, UP = 13;
        private int minX = Integer.MAX_VALUE, minY = minX, minZ = minX, maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;

        private void add(int x0, int y0, int z0, int x1, int y1, int z1) {
            minX = Math.min(minX, x0); minY = Math.min(minY, y0); minZ = Math.min(minZ, z0);
            maxX = Math.max(maxX, x1); maxY = Math.max(maxY, y1); maxZ = Math.max(maxZ, z1);
        }

        void add(Seen other) { add(other.minX, other.minY, other.minZ, other.maxX, other.maxY, other.maxZ); }

        boolean near(BlockPos pos) {
            return pos.getX() >= minX - (long)SIDE && pos.getX() <= maxX + (long)SIDE && pos.getZ() >= minZ - (long)SIDE && pos.getZ() <= maxZ + (long)SIDE
                    && pos.getY() >= minY - (long)DOWN && pos.getY() <= maxY + (long)UP;
        }
    }
    final Seen seen;

    /** A path of this search, told from the game's own (CompanionNavigation leaves it to be walked as it is). */
    static final class Found extends Path {
        /** How near its target the search had to come and how far it saw: a search of the same path again asks the same. */
        final int accuracy; final float range;
        /** It is a route's way (it may lay a bridge over lava, CompanionMoves.lay, or dig, CompanionMoves.dig): its search again may too. */
        final boolean bridges;
        /** It goes over a sea (CompanionCrossing), which alone searches it again. */
        final boolean sea;
        Found(List<Node> nodes, BlockPos target, boolean reached, int accuracy, float range, boolean bridges, boolean sea) {
            super(nodes, target, reached); this.accuracy = accuracy; this.range = range; this.bridges = bridges; this.sea = sea;
        }
    }

    private final CompanionNodeEvaluator eval;
    private final Set<BlockPos> targets;
    private final int accuracy;
    private final float range;
    private final int minX, maxX, minZ, maxZ;
    private final CompanionMoves moves;
    private final BinaryHeap open = new BinaryHeap();
    private final List<Node> closed = new ArrayList<>();
    private final Node start;
    private final CompanionMoves.Sink sink = this::offer;
    private Node current;
    // For a goal beyond the range: the estimate to stop at, and the cell nearest to it so far.
    private final float stopAt;
    private Node nearestNode;
    private float nearestEstimate = Float.MAX_VALUE;
    /** The ticks of the straight walk from the start to the nearest target, the accuracy deducted: no route to the targets costs less. */
    private final float least;
    /** Ended at a cell a leg nearer to a goal beyond the range ({@link #stopAt}). */
    private boolean leg;
    /**
     * The cells this search reached only through a tunnel it would dig (CompanionMoves.dig): no way that does not arrive ends in one
     * (a leg of a far goal, the part walked while the search goes on, the cell nearest a target). Such a way is the walking one, the
     * world left as it is: the cut of a tunnel's way before its rock left a leg of nothing at the face (review of ticket 13).
     */
    private final java.util.Set<Node> tunnelled = new it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet<>();
    private final boolean digs;
    private long expanded;
    private State state = State.RUNNING;
    private Found result;
    private Found partial;
    private int partialOf;
    private Node closest;
    private BlockPos closestTarget;
    private double closestDistance = Double.MAX_VALUE;
    /** Where it began and when (game ticks), and when it ended. */
    final Vec3 origin;
    final BlockPos originBlock;
    /** The whole reachable region was expanded, no target in it: the same start asked for other targets is answered from it ({@link #answer}). */
    private boolean complete;
    /** Some cell was left unexpanded for the range: a wider search may find more. */
    private boolean limited;
    final long born;
    long ended;
    /** The block changes near him counted when it was begun (CompanionNavigation): with more by now its answer may be of the world before. */
    long changes;

    private CompanionSearch(CompanionNodeEvaluator eval, Mob mob, Node start, Set<BlockPos> targets, int accuracy, float range, long now, int plugs, CompanionDigging digging) {
        this.eval = eval; this.start = start; this.targets = targets; this.accuracy = accuracy; this.range = range; this.born = now;
        this.moves = new CompanionMoves(eval, mob, plugs, digging); this.digs = digging != null;
        this.origin = mob.position(); this.originBlock = mob.blockPosition(); this.seen = new Seen();
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos t : targets) { x0 = Math.min(x0, t.getX()); x1 = Math.max(x1, t.getX()); z0 = Math.min(z0, t.getZ()); z1 = Math.max(z1, t.getZ()); }
        minX = x0; maxX = x1; minZ = z0; maxZ = z1;
        start.f = estimate(start);
        float nearest = Float.MAX_VALUE;
        for (BlockPos t : targets) nearest = Math.min(nearest, (float)Math.max(0, Math.hypot(t.getX() - start.x, t.getZ() - start.z) - accuracy));
        least = nearest * CompanionMoves.TICKS_PER_BLOCK;
        stopAt = start.f > range * CompanionMoves.TICKS_PER_BLOCK ? start.f - FAR_LEG * range * CompanionMoves.TICKS_PER_BLOCK : -1;
        open.insert(start);
    }

    /** A finished search over the region {@code from} expanded, for these targets. */
    private CompanionSearch(CompanionSearch from, Set<BlockPos> targets, int accuracy, long now) {
        this.eval = from.eval; this.moves = from.moves; this.start = from.start; this.origin = from.origin; this.originBlock = from.originBlock;
        this.range = from.range; this.targets = targets; this.accuracy = accuracy; this.born = now; this.stopAt = -1; this.complete = true; this.limited = from.limited;
        this.digs = from.digs; this.least = Float.MAX_VALUE; this.seen = from.seen;
        closed.addAll(from.closed);
        tunnelled.addAll(from.tunnelled);
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos t : targets) { x0 = Math.min(x0, t.getX()); x1 = Math.max(x1, t.getX()); z0 = Math.min(z0, t.getZ()); z1 = Math.max(z1, t.getZ()); }
        minX = x0; maxX = x1; minZ = z0; maxZ = z1;
    }

    /**
     * The answer for these targets from the region this search expanded whole (it found none of its own): none of them is in it either,
     * so the way to the cell nearest to one is the answer, with no cell expanded; null if one is, or the region was not whole.
     */
    CompanionSearch answer(Set<BlockPos> targets, int accuracy, long now) {
        if (!complete) return null;
        CompanionSearch quick = new CompanionSearch(this, targets, accuracy, now);
        for (Node node : closed) if (quick.reached(node) != null) return null;
        quick.state = State.EXHAUSTED; quick.result = quick.nearest(); quick.ended = now;
        return quick;
    }

    boolean complete() { return complete; }
    boolean limited() { return limited; }
    /** The flames it was turned away from (CompanionNodeEvaluator.malusAt). */
    it.unimi.dsi.fastutil.longs.LongSet flames() { return eval.flames; }

    /** A search from where the (prepared) evaluator has him ({@code from}: from that cell as off a block of his bridge, a column not raised yet), or null if he has no cell to stand in; {@code plugs}: blocks he may lay into lava; {@code digging}: what he may dig (null: nothing). */
    static CompanionSearch create(CompanionNodeEvaluator eval, Mob mob, BlockPos from, Set<BlockPos> targets, int accuracy, float range, long now, int plugs, CompanionDigging digging) {
        Node start = from == null ? eval.getStart() : eval.laid(from.getX(), from.getY(), from.getZ());
        return start == null ? null : new CompanionSearch(eval, mob, start, targets, accuracy, range, now, plugs, digging);
    }

    /** Cells expanded by the search. */
    long expanded() { return expanded; }
    State state() { return state; }

    /** Expands up to {@code cells} more cells (and no more than the budget of the whole search). */
    State advance(int cells, long now) {
        if (state != State.RUNNING) return state;
        long limit = Math.min(budget, expanded + cells);
        while (!open.isEmpty() && expanded < limit) {
            Node node = open.pop();
            if (node.closed) continue;
            node.closed = true; expanded++;
            closed.add(node);
            seen.add(node.x, node.y, node.z, node.x, node.y, node.z);
            BlockPos hit = reached(node);
            if (hit != null) return finish(State.FOUND, build(node, hit, true), now);
            if (stopAt >= 0 && walkedTo(node)) {
                float est = estimate(node);
                if (est < nearestEstimate) { nearestEstimate = est; nearestNode = node; }
                if (est <= stopAt) { leg = true; return finish(State.EXHAUSTED, build(node, targets.iterator().next(), false), now); }
            }
            if (node.distanceTo(start) < range) { current = node; moves.expand(node, sink); } else limited = true;
        }
        if (open.isEmpty() || expanded >= budget) { complete = open.isEmpty() && stopAt < 0; finish(State.EXHAUSTED, nearest(), now); }
        return state;
    }

    private State finish(State end, Found found, long now) { state = end; result = found; ended = now; eval.done(); open.clear(); return end; }

    private void offer(Node to, float ticks) {
        Node node = current;
        float g = node.g + ticks, walked = node.walkedDistance + node.distanceTo(to);
        if (walked >= range) limited = true;
        if (to.closed || walked >= range || (to.f > 0 && g >= to.g)) return;
        to.cameFrom = node; to.g = g; to.walkedDistance = walked;
        if (to instanceof CompanionNodeEvaluator.Laid laid) laid.run = node instanceof CompanionNodeEvaluator.Laid before ? before.run + 1 : 1;
        if (digs) { if (node instanceof CompanionNodeEvaluator.Dug || tunnelled.contains(node)) tunnelled.add(to); else tunnelled.remove(to); }
        float f = g + (moves.sea() ? SEA_WEIGHT : WEIGHT) * estimate(to);
        if (to.inOpenSet()) open.changeCost(to, f); else { to.f = f; open.insert(to); }
    }

    /** None arrives: the way to the cell nearest to a target, as the game gave it. */
    private Found nearest() {
        if (nearestNode != null) return build(nearestNode, targets.iterator().next(), false);
        // Closed nodes keep their path. On each poll only the new slice can improve the previous best.
        for (int i = partialOf; i < closed.size(); i++) {
            Node node = closed.get(i);
            if (!walkedTo(node)) continue;
            for (BlockPos t : targets) {
                double distance = node.distanceToSqr(t);
                if (distance < closestDistance) { closestDistance = distance; closest = node; closestTarget = t; }
            }
        }
        return closest == null ? build(start, targets.iterator().next(), false) : build(closest, closestTarget, false);
    }

    /** The finished search's path as it leads from {@code at}: the whole route or the way to the nearest cell, from the cell of it he is at. */
    Path from(Vec3 at) { return result == null ? null : trimmed(result, at, result.canReach()); }

    /** The way to the cell nearest to a target among those expanded so far, from where he is; null if he is not on it. Walkable while the search goes on. */
    Path partialFrom(Vec3 at) {
        if (state != State.RUNNING) return from(at);
        if (partial == null || partialOf != closed.size()) { partial = nearest(); partialOf = closed.size(); }
        return trimmed(partial, at, false);
    }

    /** What is left of a way he was called off, from where he is now; null if he is not by it. */
    static Path rest(Path way, Vec3 at) {
        Path rest = way instanceof Found found ? trimmed(found, at, false) : null;
        if (rest != null) rest.setNextNodeIndex(0);
        return rest;
    }

    /** The path from the cell of it nearest to {@code at} (within three blocks; of a cell the path has twice, the later one); the whole path if there is none and {@code keep}, else null. */
    private static Path trimmed(Found path, Vec3 at, boolean keep) {
        int best = -1; double least = 9;
        for (int i = 0; i < path.getNodeCount(); i++) {
            Node node = path.getNode(i);
            double dx = node.x + .5 - at.x, dy = node.y - at.y, dz = node.z + .5 - at.z, d = dx * dx + dy * dy + dz * dz;
            if (d <= least) { least = d; best = i; }
        }
        if (best <= 0) return best == 0 || keep ? path : null;
        List<Node> nodes = new ArrayList<>(path.getNodeCount() - best);
        for (int i = best; i < path.getNodeCount(); i++) nodes.add(path.getNode(i));
        return new Found(nodes, path.getTarget(), path.canReach(), path.accuracy, path.range, path.bridges, path.sea);
    }

    /**
     * A cell hanging on a ladder or vine (nothing under his feet): no route ends there, whole or the part nearest a target. There he
     * slides down it (game 28.10: up and down by the player at the top), or off the end of one that stops in mid-air. Nor in a cell
     * of a tunnel he has yet to dig, nor on a bridge he has yet to lay, but for a leg over a sea or through a rock wider than one leg: a route ends where he can stand.
     */
    private boolean hangs(Node node) {
        return node.type == net.minecraft.world.level.pathfinder.PathType.OPEN || (node instanceof CompanionNodeEvaluator.Dug || node instanceof CompanionNodeEvaluator.Laid) && !moves.sea();
    }

    /** A cell a way that does not arrive may end in: he can stand there, and he got there without digging (a leg of a crossing may dig: the next one goes on from there). */
    private boolean walkedTo(Node node) { return !hangs(node) && (moves.sea() || !tunnelled.contains(node)); }

    /** Whether it arrived. */
    boolean reached() { return state == State.FOUND; }
    /** The ticks of the route it found ({@link CompanionMoves}' costs), or the most there is if it found none. */
    float cost() { return reached() && result.getEndNode() != null ? result.getEndNode().g : Float.MAX_VALUE; }
    /** The ticks of the straight walk to the nearest target: no route is cheaper. */
    float least() { return least; }
    /** The goal is beyond its range: it searched for a leg nearer to it. */
    boolean far() { return stopAt >= 0; }
    /** It ended at such a leg, walked to. */
    boolean leg() { return leg; }

    /** The target this cell is at (within the accuracy, as the game counted it: blocks along the axes), or null. */
    private BlockPos reached(Node node) {
        if (hangs(node)) return null;
        if (accuracy == 0) { BlockPos at = node.asBlockPos(); return targets.contains(at) ? at : null; }
        if (node.x < minX - accuracy || node.x > maxX + accuracy || node.z < minZ - accuracy || node.z > maxZ + accuracy) return null;
        BlockPos hit = null; float least = Float.MAX_VALUE;
        for (BlockPos t : targets) {
            float distance = node.distanceManhattan(t);
            if (distance <= accuracy && distance < least) { least = distance; hit = t; }
        }
        return hit;
    }

    /** Ticks to walk the straight way along the ground to the targets' bounding box, the accuracy deducted. */
    private float estimate(Node node) {
        double dx = Math.max(0, Math.max(minX - node.x, node.x - maxX)), dz = Math.max(0, Math.max(minZ - node.z, node.z - maxZ));
        return (float)Math.max(0, Math.sqrt(dx * dx + dz * dz) - accuracy) * CompanionMoves.TICKS_PER_BLOCK;
    }

    private Found build(Node end, BlockPos target, boolean reached) {
        List<Node> nodes = new ArrayList<>();
        for (Node node = end; node != null; node = node.cameFrom) nodes.add(0, node);
        return new Found(nodes, target, reached, accuracy, range, moves.plugs > 0 || digs, moves.sea());
    }
}
