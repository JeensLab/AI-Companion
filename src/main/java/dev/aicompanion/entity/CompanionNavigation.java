package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;

import java.util.Set;

/**
 * The game's ground navigation (its path follower) with every path built by the companion's own route search ({@link #search}), and
 * a meter on it: cells the searches expanded and the time they took (the polygon of GameTests and the route-outcome event read it).
 */
public final class CompanionNavigation extends net.minecraft.world.entity.ai.navigation.GroundPathNavigation {
    private CompanionNodeEvaluator evaluator;
    private long digNanos, partialNanos;
    private long nanos, tickNanos, tickCells, tickOf = -1, maxTickNanos, maxTickCells, tickShared, searched;
    // The cell budget of one search (CompanionSearch.BUDGET unless a GameTest lowers it) and whether the last one ended at it.
    private int budget = CompanionSearch.BUDGET;
    private boolean ranOut;
    private final CompanionJumps jumps = new CompanionJumps(mob);
    private final CompanionStepWatch watch = new CompanionStepWatch(mob);
    private final CompanionDigging.Walker digger = new CompanionDigging.Walker();

    CompanionNavigation(Mob mob, Level level) { super(mob, level); }

    /** A route search is running: standing while it runs is work, not idleness (the marathon watch reads it). */
    public boolean searching() {
        for (CompanionSearch search : searches.values()) if (search.state() == CompanionSearch.State.RUNNING) return true;
        return false;
    }

    /**
     * A jump of the route is walked on the tick the game follows the path (CompanionJumps). A node the game passed while he was in
     * the air over its column may lie below the step he came down on: the next one is then deeper than the fall he may take, and
     * the walk off that step hurt (the stair of the owner's crown, 19.11). He steps down into the node he skipped first.
     */
    @Override public void tick() {
        if (path != null && !path.isDone() && mob.onGround() && path.getNextNodeIndex() > 0
                && mob.getY() - path.getNextNodePos().getY() > CompanionMoves.LAND_DROP)
            path.setNextNodeIndex(path.getNextNodeIndex() - 1);
        if (mob instanceof CompanionEntity c && level instanceof net.minecraft.server.level.ServerLevel server) {
            if (mob.tickCount % 20 == 0) prune(server.getGameTime());
            if (digger.tick(this, c, server, path) || c.gateGoal.iron.tick(this, server, path) || bridge.tick(this, c, server, path)) return;
        }
        super.tick();
        // The step does not go through: the way is searched anew from where he stands (CompanionStepWatch).
        if (watch.tick(path, speedModifier, level.getGameTime())) { stop(); stuck = true; forget(); }
        jumps.tick(path);
        jumps.climb(path);
        if (bridge.crouches()) bridge.slow(mob);
    }

    /**
     * How far short of a lower node's centre it counts as passed on the step's edge. The game advances that node on the next tick
     * anyway, once he is in the air over its column; this does it a tick earlier, while the node is all but under him.
     */
    private static final double SHORT_OF_CENTRE = .1;

    /**
     * Down a step the next node is a block lower, and the game counts a node reached only with less than a block of height between
     * them. On the tick he walks off the edge he is still at the upper height, already past the node's centre: the node stays the
     * one to walk to though it lies behind him, and the move control turned him back to it, up to 90° in a tick (#105, «лестница
     * зигзагом»). Over the node's cell and past its centre the way he came, a node at most a block below is reached: he drops into it
     * or walks on to the next one. So is one he stands just short of: a hair short, the node is under him, the way to it points
     * anywhere, and the drift of his walk turned him 72-78° in a tick (one walk in fifty). The last node keeps the game's rule, so
     * the walk does not end while he is still above it.
     */
    @Override protected void followThePath() {
        if (watch.holds(path)) {
            if (watch.centred(path)) path.advance();
            doStuckDetection(getTempMobPos());
            return;
        }
        int next = path.getNextNodeIndex();
        if (next > 0 && next + 1 < path.getNodeCount()) {
            var node = path.getNodePos(next);
            var from = path.getNodePos(next - 1);
            double drop = mob.getY() - node.getY(), dx = mob.getX() - (node.getX() + .5), dz = mob.getZ() - (node.getZ() + .5);
            // Only while the node after it is within the fall he may take: a step skipped at the stair's edge while he still stood a
            // block over it left the next node four blocks below his feet, and the walk off that step took a heart (the stair of the
            // owner's crown, 19.11). He steps down into the node first, and the next one is then a fall he may take.
            boolean withinTheFall = mob.getY() - path.getNodePos(next + 1).getY() <= CompanionMoves.LAND_DROP;
            if (drop > 0 && drop <= 1 && withinTheFall && Math.abs(dx) <= .5 && Math.abs(dz) <= .5
                    && dx * (node.getX() - from.getX()) + dz * (node.getZ() - from.getZ()) >= -SHORT_OF_CENTRE) path.advance();
        }
        super.followThePath();
    }

    private final CompanionBridge bridge = new CompanionBridge();

    /** He walks a bridge as he lays it, crouching (CompanionBridge). */
    boolean bridging() { return bridge.crouches(); }

    /**
     * A block of his own bridge, laid by {@code lay}: the way he walks was searched for it and is not searched again. The searches going on
     * are dropped, also the running ones: one begun before it was laid would lead over the lava beside it (soul sand GameTest: the row
     * next to the bridge, and a step into the lava).
     */
    boolean layOwn(BlockPos pos, java.util.function.BooleanSupplier lay) {
        if (!breakOwn(pos, lay)) return false;
        changes++;
        forget();
        return true;
    }

    /** No answer of a search is kept: the next one is asked anew. */
    void forget() { searches.clear(); explored.clear(); awaiting.clear(); }

    /** Run up to a jump ahead: read by the stroke, which sets sprinting. */
    boolean sprintsToJump() { return jumps.sprints(); }
    boolean slowsForJump() { return jumps.slows(); }

    /**
     * The game follows a path only on the ground, in a liquid or as a passenger; off the ground it only lets a fall run past the nodes
     * below, all of them in a few ticks, so on a ladder he would be sent off it at once. Climbing is followed node by node.
     */
    @Override protected boolean canUpdatePath() { return super.canUpdatePath() || mob.onClimbable(); }

    /** Whether a path search can begin this tick: in the air, below the world, or with path updates off it cannot. */
    boolean canSearch() { return canUpdatePath(); }

    /** On a ladder or vine, or coming to one: walk, do not run. */
    boolean climbs() { return jumps.climbs(); }

    @Override protected PathFinder createPathFinder(int maxVisitedNodes) {
        this.evaluator = new CompanionNodeEvaluator();
        this.nodeEvaluator = evaluator;
        this.nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    /**
     * Every createPath variant ends here, so the game's goals (stroll, doors, the melee chase) walk our routes too; the game's own
     * search never runs. A search not done within this tick's share answers null: the goal asks again next tick.
     * These callers (combat, stroll) change nothing in the world on their way: no bridge over lava (CompanionMoves.lay).
     */
    @Override protected Path createPath(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy, float followRange) {
        Path found = search(targets, accuracy, followRange, false, false);
        if (found == BUSY) return null;
        if (found != null) stuck = false;
        return found;
    }

    // The game's own stuck flag and recompute target are private and set only by its createPath, which never runs: kept here instead.
    private boolean stuck;
    private BlockPos walkedTarget;
    // What the walked path was searched with: its recompute asks for the same (a far route's, a search as wide as it was).
    private int walkedReach;
    private float walkedRange;
    private boolean walkedBridges;
    /** The path a recompute replaced and the one that took its place: a goal that keeps walking its old object walks the new one. */
    private Path replaced, replacement;

    /** A new path is a new chance: whatever stopped the last one does not make this one stuck (what the game's createPath did). */
    @Override public boolean moveTo(Path next, double speed) {
        if (next != null && replaced == next) next = replacement;
        if (next != null && !next.sameAs(path)) {
            stuck = false;
            walkedTarget = next.getTarget();
            walkedReach = next instanceof CompanionSearch.Found found ? found.accuracy : 1;
            walkedRange = next instanceof CompanionSearch.Found found ? found.range : followRange(1);
            walkedBridges = next instanceof CompanionSearch.Found found && found.bridges;
            timeoutCachedNode = net.minecraft.core.Vec3i.ZERO; timeoutTimer = 0; timeoutLimit = 0;
        }
        return super.moveTo(next, speed);
    }

    @Override public boolean isStuck() { return stuck; }

    /** A stopped walk is not searched again: a recompute put off before the stop would lead him back to its target. */
    @Override public void stop() {
        super.stop();
        bridge.halt(mob);
        walkedTarget = null;
        hasDelayedRecomputation = false;
    }

    /** The game's check (a hundred ticks without moving a quarter of the way he would have walked) with the result kept here. */
    @Override protected void doStuckDetection(net.minecraft.world.phys.Vec3 at) {
        int checked = lastStuckCheck;
        net.minecraft.world.phys.Vec3 from = lastStuckCheckPos;
        // The game times a path out when the time of all its nodes adds up to three times what the next one should take: its paths
        // were short. A route round a long wall was cut off every fifteen seconds (show 28.10). Here the time is that of one node.
        if (path != null && !path.isDone() && !path.getNextNodePos().equals(timeoutCachedNode)) timeoutTimer = 0;
        super.doStuckDetection(at);
        if (lastStuckCheck == checked) return;
        float speed = mob.getSpeed() >= 1.0F ? mob.getSpeed() : mob.getSpeed() * mob.getSpeed();
        double limit = speed * 100.0F * 0.25F;
        stuck = at.distanceToSqr(from) < limit * limit;
    }

    /**
     * A block changed near the walked path (a door closed, a block placed): the way to the same target is searched again, by this
     * tick's share; no answer yet keeps the old path and asks again next tick.
     */
    @Override public void recomputePath() {
        if (walkedTarget == null) return;
        if (level.getGameTime() - timeLastRecompute <= 20L) { hasDelayedRecomputation = true; return; }
        Path old = path;
        path = null;
        Path found = search(Set.of(walkedTarget), walkedReach, walkedRange, false, walkedBridges);
        if (found == BUSY) { path = old; hasDelayedRecomputation = true; return; }
        path = found;
        if (found != null && old != null) { replaced = replaced != null && replacement == old ? replaced : old; replacement = found; }
        timeLastRecompute = level.getGameTime();
        hasDelayedRecomputation = false;
    }

    private long changes;
    /** How many block changes near him there have been (the route's own caches compare it to know their answers are old). */
    long changes() { return changes; }

    /** What the searches of the last while read of the world, in two halves: neither is let go before the longest kept answer (CompanionRoute's, {@link #SEEN} ticks) is. */
    private CompanionSearch.Seen seen = new CompanionSearch.Seen(), seenBefore = new CompanionSearch.Seen();
    private static final int SEEN = 100;
    private long seenSince, elsewhere;
    /** The block changes no search could have seen: old to them is nothing by these, to answers got otherwise (CompanionWaySearch) they count too. */
    long elsewhere() { return elsewhere; }

    private void saw(CompanionSearch search, long now) {
        if (now - seenSince > SEEN) { seenBefore = seen; seen = new CompanionSearch.Seen(); seenSince = now; }
        seen.add(search.seen);
    }

    /**
     * Every block change of the level is asked here: one near him (his own digging and placing too) makes what the finished searches
     * saw of the world old, so they are dropped; a search still running goes on (dropping it at every change would never let it end).
     */
    @Override public boolean shouldRecomputePath(BlockPos pos) {
        // A block of his own tunnel is what the way he walks was searched for: nothing searched is old by it, and the way is not searched again.
        if (pos.equals(ownBreak)) return false;
        // A way over a sea is searched by the crossing or the bridge that walks it, not by this one, which would find none.
        boolean theirs = path instanceof CompanionSearch.Found found && found.sea;
        // Where none of them looked (leaves falling behind the hill, a farm's pistons, a door across the village): their answers stand.
        if (!seen.near(pos) && !seenBefore.near(pos)) {
            if (pos.closerThan(mob.blockPosition(), followRange(3))) elsewhere++;
            return !theirs && super.shouldRecomputePath(pos);
        }
        double range = followRange(3);
        if (Math.abs(pos.getX() - mob.getX()) <= range && Math.abs(pos.getY() - mob.getY()) <= range && Math.abs(pos.getZ() - mob.getZ()) <= range) {
            changed();
        }
        return !theirs && super.shouldRecomputePath(pos);
    }

    private void changed() {
        changes++;
        searches.values().removeIf(old -> old.state() != CompanionSearch.State.RUNNING);
        explored.clear();
    }

    /** The flames that shut the last way not found; empty: no fire was in it. */
    private it.unimi.dsi.fastutil.longs.LongSet flames = it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET;
    it.unimi.dsi.fastutil.longs.LongSet flames() { return flames; }
    /** One of these flames is out, the way may be open. A fire has no shape, so the level tells no navigation of it: what was searched is dropped here. */
    boolean flameOut(it.unimi.dsi.fastutil.longs.LongSet shut) {
        for (var cells = shut.iterator(); cells.hasNext(); ) {
            BlockPos pos = BlockPos.of(cells.nextLong());
            if (!level.isLoaded(pos) || CompanionNodeEvaluator.burns(level.getBlockState(pos))) continue;
            changed();
            return true;
        }
        return false;
    }

    private BlockPos ownBreak;
    /** A block of the tunnel the walked way digs, broken by {@code destroy} (CompanionDigging.Walker): no change of the world to the searches. */
    boolean breakOwn(BlockPos pos, java.util.function.BooleanSupplier destroy) {
        ownBreak = pos;
        try { return destroy.getAsBoolean(); } finally { ownBreak = null; }
    }

    /** He is breaking his way through rock now (CompanionDigging.Walker). */
    boolean digging() { return digger.digging(); }

    /** The cells the walk refused to break, until when: the searches leave them out (CompanionDigging.mayBreak). */
    private final java.util.Map<Long, Long> noDig = new java.util.LinkedHashMap<>();
    private static final int REFUSED = 200;

    void refuseDig(BlockPos cell) {
        long key = cell.asLong();
        // A cell refused again goes to the end of the line: it does not make room by pushing out another.
        noDig.remove(key);
        if (noDig.size() >= 32) noDig.remove(noDig.keySet().iterator().next());
        noDig.put(key, level.getGameTime() + REFUSED);
        // The way into the last tenth of the tools may be the one that just failed (the pickaxe broke in it): not offered again as it was.
        downgraded.removeIf(old -> old.reserve);
    }

    boolean refusedDig(BlockPos cell) {
        if (noDig.isEmpty()) return false;
        Long until = noDig.get(cell.asLong());
        return until != null && until > level.getGameTime();
    }

    /** What the digging remembers lives only so long (a second's rhythm: the searches asking are not the only ones to clean up after). */
    private void prune(long now) {
        downgraded.removeIf(old -> now - old.at > STALE || old.changes != changes);
        awaiting.values().removeIf(old -> now - old.ended > STALE);
        noDig.values().removeIf(until -> until <= now);
    }

    /** The answer to a search that has not finished within this tick's cells: ask again next tick (the search goes on where it was). */
    public static final Path BUSY = new Path(java.util.List.of(), BlockPos.ZERO, false);
    /** The last search that finished found none and stopped at its cell budget: it saw only part of what it could reach, so it proves nothing about the cells it did not get to. */
    boolean lastSearchExhausted() { return ranOut; }
    /** A finished search that did not arrive is kept (and not repeated) this many ticks; one in progress is dropped after this many. */
    private static final int KEEP = 40, STALE = 80;
    /** What a way may dig (CompanionMoves.dig): nothing; natural ground, stone and ore with a tool of his; or only what needs none. */
    private enum Dig { OFF, ALL, SOFT }
    /** {@code plugs}: the blocks the way may lay in a row into lava (CompanionMoves.lay); 0 for every way but the route's. */
    private record Key(Set<BlockPos> targets, int accuracy, float range, int plugs, Dig dig) {
        Key with(Dig other) { return new Key(targets, accuracy, range, plugs, other); }
    }
    private record Region(float range, int plugs, Dig dig) { }
    /**
     * A way through stone his tools cannot pay for (CompanionDigging.verdict), asked for {@code key}'s targets: the search that digs is made
     * without stone, for these and for targets within a few blocks of them (a player walking on), while nothing has changed near him.
     * {@code reserve}: it may be dug into the last tenth of the tools by a way with no other, and {@code dug} is that way.
     */
    private record Downgrade(Key key, CompanionSearch dug, boolean reserve, long at, long changes) { }
    private final java.util.List<Downgrade> downgraded = new java.util.ArrayList<>();
    /**
     * A finished walking search kept while the search that digs, begun after it, goes on: the two are compared when that one ends. Kept
     * through block changes as a running search is (shouldRecomputePath): dropped at each, a block changing every other tick left the
     * search that digs too few cells to end (the GameTest of the long wall and the block beside him).
     */
    private final java.util.Map<Key, CompanionSearch> awaiting = new java.util.HashMap<>();

    /** Digging on the way: only by a route (to the player, to work, following), not in a fight or a stroll, and with the switch on. */
    private Dig dig(boolean bridges) { return bridges && mob instanceof CompanionEntity c && CompanionDigging.allowed(c) ? Dig.ALL : Dig.OFF; }

    /** The blocks a way may lay into lava: only a route's (to the player, to work), not in a fight. */
    private int plugs(boolean bridges) {
        // No more than one bridge takes: every block picked up on the way (cobblestone from a dig) would else begin the search anew.
        return bridges && mob instanceof CompanionEntity c && c.lavaBridgeOn && c.getTarget() == null ? Math.min(CompanionLava.plugsCarried(c), CompanionMoves.JUMP_WIDTH) : 0;
    }
    private final java.util.Map<Key, CompanionSearch> searches = new java.util.LinkedHashMap<>();
    /** Per range: the last search that expanded the whole region it could reach and found none of its targets. */
    private final java.util.Map<Region, CompanionSearch> explored = new java.util.HashMap<>();

    /**
     * The companion's own search (CompanionSearch) to one of these cells, within {@code accuracy} blocks of it, as far as
     * {@code range} from here: what the game's createPath was, with the same limits. A path he is walking to one of them is kept.
     * A search that needs more cells than this tick has left answers {@link #BUSY} and goes on at the next ask.
     */
    public Path search(Set<BlockPos> targets, int accuracy, float range) { return search(targets, accuracy, range, false); }

    /**
     * Cells a tick for {@link #probe}, about a millisecond: at this pace a search that uses its whole budget ends in 48 ticks, inside
     * {@link #STALE}.
     */
    private static final int PROBE_CELLS = 128;
    private long probeTick = -1;
    private int probeCap;

    /**
     * {@link #search} to a cell for a look nothing waits on (the way off to search farther, CompanionFarRange): a small share of its own
     * each tick, on top of what the others have used, so it is neither starved by them nor as dear as a choice.
     */
    Path probe(Set<BlockPos> targets, int accuracy) {
        return search(targets, accuracy, followRange(1), false, false, probeCap());
    }

    /** {@link #cross} at the same pace, within the budget it can use so. */
    CompanionSearch probeCross(Set<BlockPos> targets) {
        if (targets.isEmpty() || !canUpdatePath()) return null;
        return step(new Key(Set.copyOf(targets), 1, followRange(1), CompanionMoves.SEA, dig(true) == Dig.OFF ? Dig.OFF : Dig.SOFT), false, probeCap(), level.getGameTime(), budget);
    }

    /** {@link #probeCross} as from the top of a column not yet raised: the caller's own search, gone on with by each call (null: to be begun). */
    CompanionSearch probeCross(CompanionSearch search, BlockPos from, Set<BlockPos> targets) {
        if (!canUpdatePath()) return null;
        int cap = probeCap(); long now = level.getGameTime(), start = System.nanoTime();
        if (search == null && (search = begin(new Key(targets, 1, followRange(1), CompanionMoves.SEA, Dig.OFF), now, budget, from)) == null) return null;
        long before = search.expanded(); search.advance((int)Math.max(0, cap - tickCells), now);
        long cells = search.expanded() - before; searched += cells; tickShared += cells; maxTickCells = Math.max(maxTickCells, tickShared); spent(System.nanoTime() - start, cells);
        return search;
    }

    private int probeCap() {
        long now = level.getGameTime();
        roll(now);
        // Several searches begun in one tick share the one portion.
        if (probeTick != now) { probeTick = now; probeCap = (int)Math.min(CHOICE_CELLS, tickCells + PROBE_CELLS); }
        return probeCap;
    }

    /** {@code whole}: the answer is wanted now: the search goes on to its end whatever this tick's share. */
    Path search(Set<BlockPos> targets, int accuracy, float range, boolean whole) { return search(targets, accuracy, range, whole, false); }

    /** A walk of little haste, in a tick's plain share of cells: {@link #search} takes two and a half such shares, 10 ms and more in the open Nether. */
    Path unhurried(Set<BlockPos> targets, float range) {
        CompanionSearch search = advance(targets, 0, range, false, TICK_CELLS, false);
        return search == null ? null : search.state() == CompanionSearch.State.RUNNING ? BUSY : search.from(mob.position());
    }

    /** The way of a route (to the player, to work): it may bridge narrow lava with blocks from his bag (CompanionMoves.lay). */
    Path searchBridging(Set<BlockPos> targets, int accuracy, float range) { return search(targets, accuracy, range, false, true); }

    private Path search(Set<BlockPos> targets, int accuracy, float range, boolean whole, boolean bridges) {
        return search(targets, accuracy, range, whole, bridges, CHOICE_CELLS);
    }

    private Path search(Set<BlockPos> targets, int accuracy, float range, boolean whole, boolean bridges, int cap) {
        notSearched = false;
        if (path instanceof CompanionSearch.Found && !path.isDone() && targets.contains(path.getTarget())) return path;
        CompanionSearch search = advance(targets, accuracy, range, whole, cap, bridges);
        // No search came about at all (no cell to stand in, in the air): the answer is not known, not «no way».
        if (search == null) { notSearched = true; return null; }
        if (search.state() == CompanionSearch.State.RUNNING) return BUSY;
        ranOut = search.state() == CompanionSearch.State.EXHAUSTED && !search.complete();
        Path way = search.from(mob.position());
        return way;
    }

    /** Whether the last search did not run at all: the caller waits for the next tick instead of believing «no way». */
    private boolean notSearched;
    boolean lastNotSearched() { return notSearched; }

    /**
     * This tick's share of the search to these cells: the one begun before is gone on with, else a new one is begun (null if he
     * has no cell to stand in). A finished one that did not arrive is given again for a while, not searched from scratch.
     */
    /** A route's search (CompanionTravel): it may bridge narrow lava, as {@link #searchBridging}. */
    CompanionSearch advance(Set<BlockPos> targets, int accuracy, float range) { return advance(targets, accuracy, range, false, TICK_CELLS, true); }

    /**
     * This tick's share of the search for a leg of a way over a sea (CompanionCrossing): it lays as many blocks as it takes, digs with {@code stone}
     * where his tools last, and may end on its own bridge. Twice the cells of another: of a bridge every cell of the sea about is one.
     */
    CompanionSearch cross(Set<BlockPos> targets, boolean stone) {
        if (targets.isEmpty() || !canUpdatePath()) return null;
        Dig dig = dig(true);
        return step(new Key(Set.copyOf(targets), 1, followRange(1), CompanionMoves.SEA, dig == Dig.ALL && !stone ? Dig.SOFT : dig), false, TICK_CELLS, level.getGameTime(), 2 * budget);
    }

    /** How long a walk that arrived waits for the search that digs, in how many ticks (counted over all goals together). */
    private static final int HOLD = 10, HOLD_EVERY = 50;
    private long heldSince = -HOLD_EVERY;

    private boolean holds(long now) {
        if (now - heldSince >= HOLD_EVERY) heldSince = now;
        return now - heldSince < HOLD;
    }

    /**
     * The rule «обход вдвое» (spec): the walk is searched first; a way that digs is searched after it only for a goal within one search
     * whose walk is none or at least twice the straight one (no way that digs is cheaper than the straight walk), and taken only if the
     * walk is none or at least twice its ticks. Its tools must last for its stone (CompanionDigging.verdict), else it is searched again
     * without stone. Each search gets what is left of the tick's cells. The answer while the search that digs goes on is BUSY (the walk
     * that arrived is kept for it, {@link #holds}; while he digs his way no walk takes it from him), and with no walk the
     * search that digs is the answer while it goes on.
     */
    private CompanionSearch advance(Set<BlockPos> targets, int accuracy, float range, boolean whole, int cap, boolean bridges) {
        if (targets.isEmpty() || mob.getY() < level.getMinBuildHeight() || !canUpdatePath()) {
            // A search that did not run at all is no answer: said with the reason, so a wait is read from the world.
            dev.aicompanion.CompanionDiagnostics.event(mob instanceof CompanionEntity c ? c.diagnosticTrace() : "", "search_skipped",
                    "entity", mob.getUUID(), "at", mob.blockPosition(), "feetY", Math.round(mob.getY() * 100) / 100D,
                    "ground", mob.onGround(), "empty", targets.isEmpty(), "cells", targets.size());
            return null;
        }
        long now = level.getGameTime();
        Key walkKey = new Key(Set.copyOf(targets), accuracy, range, plugs(bridges), Dig.OFF);
        CompanionSearch walk = awaiting.remove(walkKey);
        if (walk == null || now - walk.ended > STALE) walk = step(walkKey, whole, cap, now, budget);
        if (walk == null || walk.state() == CompanionSearch.State.RUNNING || dig(bridges) == Dig.OFF || !(mob instanceof CompanionEntity c) || !digWorth(walk)
                || !walk.reached() && !standable(targets, accuracy)) return walk;
        Downgrade down = downgrade(walkKey, now);
        Key digKey = walkKey.with(down == null ? Dig.ALL : Dig.SOFT);
        // ponytail: with no walk, the search that digs gets an eighth of the cells, enough for a tunnel near the straight line: a goal no
        // one reaches (a player on a pillar, in a bedrock box) does not cost two whole searches each time, or the answer comes too late and
        // the self-rescue starts first. Ceiling: a tunnel found only past that is not dug; upgrade: go on from the walk's open cells instead.
        int cells = walk.reached() ? budget : budget / 8;
        CompanionSearch dug = step(digKey, whole, cap, now, cells);
        if (dug != null && dug.reached() && digKey.dig == Dig.ALL) {
            Downgrade unpaid = unpaid(c, walkKey, dug, now);
            if (unpaid != null) {
                down = unpaid;
                digKey = walkKey.with(Dig.SOFT);
                dug = step(digKey, whole, cap, now, cells);
            }
        }
        if (dug == null) return walk;
        if (dug.state() == CompanionSearch.State.RUNNING) {
            // ponytail: a walk that arrived waits for the search that digs for HOLD ticks in HOLD_EVERY (a goal asked anew at every step, a player
            // followed round a detour, is not held for ever: once the time is used it gets the walk). The search that digs ends in about ten
            // ticks (budget over a tick's share). Ceiling: one not done by then is not taken up, the walk is walked. Upgrade: judge it when
            // it ends and turn to the tunnel from where he stands on it. Not so while he digs (or did a moment ago): his tunnel is not left for a walk, whatever the time.
            if (walk.reached() && !digger.recently(now) && !holds(now)) return walk;
            if (awaiting.size() >= 8) awaiting.values().removeIf(old -> now - old.ended > STALE);
            awaiting.put(walkKey, walk);
            return dug;
        }
        // The way that digs found none: the walk, as it was; with no walk at all (the whole region searched), the way into the last tenth of the tools if there was one.
        if (!dug.reached()) return !walk.reached() && walk.complete() && down != null && down.reserve && down.key.equals(walkKey) ? down.dug : walk;
        return walk.reached() && walk.cost() < 2 * dug.cost() ? walk : dug;
    }

    /**
     * A goal a tunnel can lead to: some target has ground (or water) under it within its accuracy. A tunnel runs at his own level, so a
     * player in the air is no goal for one; with no walk to him, the search that digs is not made.
     */
    private boolean standable(Set<BlockPos> targets, int accuracy) {
        for (BlockPos target : targets)
            for (int down = 0; down <= accuracy + 1; down++) {
                BlockPos at = target.below(down);
                if (!level.hasChunkAt(at)) break;
                net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at);
                if (!state.getCollisionShape(level, at).isEmpty() || !state.getFluidState().isEmpty()) return true;
            }
        return false;
    }

    /** A way that digs may pay: the goal within one search, and no walk to it, or one at least twice as long as the straight walk. */
    private static boolean digWorth(CompanionSearch walk) {
        // ponytail: a goal beyond one search is walked to in legs that never dig; the digging starts once it is within one search. Ceiling:
        // a ridge with no walk round inside one search stops a far leg at its face (CompanionTravel's straight legs and side steps try on).
        // Upgrade: when the walk found no leg at all, let the leg of the search that digs end past its tunnel.
        // The straight walk to the nearest target is the least a way that digs costs: none to look for where the walk is under twice of it.
        return !walk.far() && (!walk.reached() || walk.least() > 0 && walk.cost() >= 2 * walk.least());
    }

    /**
     * The whole way the search that digs found, from where it was searched: every block of it must be paid for, not only those ahead of
     * where he stands now. Null if his tools last for it; else the note that it is not taken (and, with a reserve to dig into, that it may be).
     */
    private Downgrade unpaid(CompanionEntity c, Key walkKey, CompanionSearch dug, long now) {
        Path way = dug.from(dug.origin);
        CompanionDigging.Verdict verdict = way == null ? CompanionDigging.Verdict.NO : CompanionDigging.verdict(c, CompanionDigging.hardBlocks(way));
        if (verdict == CompanionDigging.Verdict.OK) return null;
        downgraded.removeIf(old -> now - old.at > STALE || old.changes != changes);
        if (downgraded.size() >= 16) downgraded.removeFirst();
        Downgrade down = new Downgrade(walkKey, dug, verdict == CompanionDigging.Verdict.RESERVE, now, changes);
        downgraded.add(down);
        return down;
    }

    /**
     * The search that digs went through stone the tools could not pay for lately, for these targets or ones within a few blocks of them.
     * ponytail: «a few blocks» is four, by the first target only; a player who walks farther away gets the stone way searched and refused
     * again (one search more, within the tick's cells). Upgrade: key it by the region of the way, not by its end.
     */
    private Downgrade downgrade(Key walkKey, long now) {
        BlockPos aim = walkKey.targets.iterator().next();
        for (Downgrade old : downgraded)
            if (now - old.at <= STALE && old.changes == changes && old.key.accuracy == walkKey.accuracy && old.key.range == walkKey.range
                    && old.key.plugs == walkKey.plugs && old.key.targets.iterator().next().distSqr(aim) <= 16) return old;
        return null;
    }

    /** This tick's share of one search: the one begun before is gone on with, else one is begun (null if he has no cell to stand in). */
    private CompanionSearch step(Key key, boolean whole, int cap, long now, int limit) {
        CompanionSearch search = searches.get(key);
        if (search != null && stale(search, now)) { searches.remove(key); search = null; }
        roll(now);
        long start = System.nanoTime();
        long cells = 0;
        try {
            if (search == null) {
                // Two searches to a goal (the walk and the one that digs): room for as many goals as before, or a slow one is begun anew for ever.
                if (searches.size() >= 16) searches.values().removeIf(old -> stale(old, now) || old.state() == CompanionSearch.State.RUNNING && now - old.born > 20);
                search = known(key, now);
                if (search == null) search = same(key, now, limit);
                if (search == null && (search = begin(key, now, limit, null)) != null) search.changes = changes;
                if (search == null) return null;
                searches.put(key, search);
            }
            int share = whole ? Integer.MAX_VALUE : (int)Math.max(0, cap - tickCells);
            long before = search.expanded();
            search.advance(share, now);
            saw(search, now);
            cells = search.expanded() - before;
            searched += cells;
            if (search.state() == CompanionSearch.State.FOUND) searches.remove(key);
            else if (search.complete() && search.expanded() > 0) explored.put(new Region(key.range, key.plugs, key.dig), search);
            if (search.state() == CompanionSearch.State.EXHAUSTED) flames = search.flames();
            return search;
        } finally {
            long elapsed = System.nanoTime() - start;
            if (key.dig != Dig.OFF) digNanos += elapsed;
            spent(elapsed, cells);
            if (!whole) { tickShared += cells; maxTickCells = Math.max(maxTickCells, tickShared); }
        }
    }

    /** Gone on with no longer: running too long, or finished and not arrived for good (kept a while; not if he has moved on from where it ended). */
    private boolean stale(CompanionSearch search, long now) {
        if (search.state() == CompanionSearch.State.RUNNING) return now - search.born > STALE;
        if (search.state() == CompanionSearch.State.FOUND) return true;
        if (now - search.ended > KEEP) return true;
        if (search.origin.distanceToSqr(mob.position()) <= 9) return false;
        Path way = search.from(mob.position());
        return way == null || way.getNodeCount() < 2;
    }

    /** The whole region reachable from here, expanded lately by a search that found none of its targets: the answer for others (none in it). */
    private CompanionSearch known(Key key, long now) {
        Region region = new Region(key.range, key.plugs, key.dig);
        CompanionSearch whole = explored.get(region);
        if (whole == null) return null;
        if (now - whole.ended > KEEP || !whole.originBlock.equals(mob.blockPosition())) { explored.remove(region); return null; }
        CompanionSearch quick = whole.answer(key.targets, key.accuracy, now);
        if (quick != null) quick.changes = whole.changes;
        return quick;
    }

    /**
     * A search to the same cells that has just ended with none, from this cell: of a smaller range, and no cell was left out for it; or content to
     * come less near. This one would go over the same cells of the same budget again (a goal out of reach on open ground cost each of them twice).
     * Not so once a block has changed near him since that one was begun: a wall opened behind it is seen by the search begun now.
     */
    private CompanionSearch same(Key key, long now, int limit) {
        for (var entry : searches.entrySet()) {
            Key other = entry.getKey(); CompanionSearch search = entry.getValue();
            if (search.state() == CompanionSearch.State.EXHAUSTED && !search.limited() && !search.far() && search.budget == limit && search.changes == changes && now - search.ended <= KEEP
                    && other.range <= key.range && other.accuracy >= key.accuracy && other.plugs == key.plugs && other.dig == key.dig
                    && other.targets.equals(key.targets) && search.originBlock.equals(mob.blockPosition())) return search;
        }
        return null;
    }

    /** Validate the reverse transitions of an already visible path using the same movement rules as the outward search. */
    public boolean canRetrace(Path path, int range) {
        CompanionNodeEvaluator own = evaluatorAround(range);
        try {
            CompanionMoves moves = new CompanionMoves(own, mob);
            for (int i = path.getNodeCount() - 1; i > 0; i--) {
                BlockPos previous = path.getNodePos(i - 1);
                boolean[] found = {false};
                moves.expand(path.getNode(i), (next, cost) -> {
                    if (next.asBlockPos().equals(previous)) found[0] = true;
                });
                if (!found[0]) return false;
            }
            return true;
        } finally { own.done(); }
    }

    private CompanionNodeEvaluator evaluatorAround(float range) {
        int i = (int)(range + 8);
        BlockPos at = mob.blockPosition();
        CompanionNodeEvaluator own = new CompanionNodeEvaluator();
        own.setCanPassDoors(evaluator.canPassDoors()); own.setCanOpenDoors(evaluator.canOpenDoors());
        own.setCanFloat(evaluator.canFloat()); own.setCanWalkOverFences(evaluator.canWalkOverFences());
        own.prepare(new net.minecraft.world.level.PathNavigationRegion(level, at.offset(-i, -i, -i), at.offset(i, i, i)), mob);
        own.keepOffBreath(CompanionDragonBreath.clouds(level, new net.minecraft.world.phys.AABB(at).inflate(i)));
        return own;
    }

    private CompanionSearch begin(Key key, long now, int limit, BlockPos from) {
        CompanionNodeEvaluator own = evaluatorAround(key.range);
        CompanionDigging digging = key.dig == Dig.OFF || !(mob instanceof CompanionEntity c) ? null : new CompanionDigging(c, own.level(), key.dig == Dig.ALL).overSea(key.plugs == CompanionMoves.SEA);
        CompanionSearch search = CompanionSearch.create(own, mob, from, key.targets, key.accuracy, key.range, now, key.plugs, digging);
        if (search == null) {
            // No cell to stand in at all (inside a block, on a crop's thin shape): said once, so a search that did not run is read.
            dev.aicompanion.CompanionDiagnostics.event(mob instanceof CompanionEntity c ? c.diagnosticTrace() : "", "search_not_started",
                    "entity", mob.getUUID(), "at", mob.blockPosition(), "feetY", Math.round(mob.getY() * 100) / 100D, "ground", mob.onGround());
            own.done();
        } else search.budget = limit;
        return search;
    }

    /**
     * A walk to one of these cells if a look finds one, {@link #GLANCE_CELLS} at the most, else null. For what is not worth a search to its end: that
     * the player followed is by now beside him (CompanionTravel), a stroll. Not kept: no answer to one who wants to know whether there is a way.
     */
    Path glance(Set<BlockPos> targets, int accuracy) {
        if (targets == null || !canUpdatePath()) return null;
        long now = level.getGameTime(), start = System.nanoTime();
        roll(now);
        CompanionSearch look = begin(new Key(targets, accuracy, followRange(1), 0, Dig.OFF), now, GLANCE_CELLS, null);
        if (look == null) return null;
        look.advance((int)Math.max(0, TICK_CELLS - tickCells), now);
        searched += look.expanded(); tickShared += look.expanded(); maxTickCells = Math.max(maxTickCells, tickShared);
        spent(System.nanoTime() - start, look.expanded());
        return look.reached() ? look.from(mob.position()) : null;
    }

    /**
     * A stroll beside the player, to a cell picked at random: only if it is near on foot. A cell of a cave under the ground he stands on has no way
     * to it, and finding that out took a tick's whole share for choices (1500 cells, 11 to 14 ms). Nor down a drop he cannot jump back up
     * (ticket 471): idle by the player on a ledge, he strolled off it and stayed below.
     */
    void stroll(double x, double y, double z, double speed) {
        Path way = glance(cellsOf(BlockPos.containing(x, y, z)), 1);
        for (int i = 0, from = mob.getBlockY(); way != null && i < way.getNodeCount(); i++) {
            if (from - way.getNode(i).y > 1) way = null;
            else from = way.getNode(i).y;
        }
        moveTo(way, speed);
    }

    /** The walk is over or its goal changed: the search to it is not gone on with. */
    void forget(CompanionSearch search) { searches.values().remove(search); }

    /**
     * Whether a search to these cells is going on from about here: a wide one sees all a short one would, so the short one, dropped
     * by a block change, is not begun again under it (with blocks changing every few ticks the wide one would else never get its
     * share). One begun farther off is no answer for here: the short one from here is asked.
     */
    boolean running(Set<BlockPos> targets, int accuracy, float range) {
        Key walk = new Key(Set.copyOf(targets), accuracy, range, plugs(true), Dig.OFF);
        for (Dig dig : Dig.values()) {
            CompanionSearch search = searches.get(walk.with(dig));
            if (search != null && search.state() == CompanionSearch.State.RUNNING && !stale(search, level.getGameTime())
                    && search.origin.distanceToSqr(mob.position()) <= 36) return true;
        }
        return false;
    }

    public Path search(Set<BlockPos> targets, int accuracy) { return search(targets, accuracy, followRange(1)); }

    /** The same, finished whatever this tick's share (for a GameTest that asks once and wants the answer, never BUSY). */
    public Path searchNow(Set<BlockPos> targets, int accuracy) { return search(targets, accuracy, followRange(1), true); }

    /** The same to one cell; a goal in the air is aimed at the ground under it, one in a wall at the air over it, as the game did. */
    Path search(BlockPos pos, int accuracy) {
        Set<BlockPos> cells = cellsOf(pos);
        return cells == null ? null : search(cells, accuracy);
    }

    /** The cell to search to for this goal (see {@link #search(BlockPos, int)}), or null if its chunk is not loaded. */
    Set<BlockPos> cellsOf(BlockPos pos) {
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(net.minecraft.core.SectionPos.blockToSectionCoord(pos.getX()), net.minecraft.core.SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk == null) return null;
        if (chunk.getBlockState(pos).isAir()) {
            BlockPos below = pos.below();
            while (below.getY() > level.getMinBuildHeight() && chunk.getBlockState(below).isAir()) below = below.below();
            if (below.getY() > level.getMinBuildHeight()) return Set.of(below.above());
            while (below.getY() < level.getMaxBuildHeight() && chunk.getBlockState(below).isAir()) below = below.above();
            pos = below;
        }
        if (!chunk.getBlockState(pos).isSolid()) return Set.of(pos);
        BlockPos above = pos.above();
        while (above.getY() < level.getMaxBuildHeight() && chunk.getBlockState(above).isSolid()) above = above.above();
        return Set.of(above);
    }

    /**
     * The same search with three times the range: a goal beyond one search is far, not lost, when this one finds the way. Same cell
     * budget, so no dearer than one search that fails.
     */
    public Path wide(Set<BlockPos> targets, int accuracy) { return search(targets, accuracy, followRange(3), false, true); }
    float followRange(int times) { return (float)(mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE) * times); }


    /** Choosing a partial route while a search runs is work outside the search slice. */
    Path partial(CompanionSearch search) {
        long start = System.nanoTime();
        try { return search.partialFrom(mob.position()); }
        finally {
            long elapsed = System.nanoTime() - start;
            partialNanos += elapsed;
            spent(elapsed, 0);
        }
    }

    /** The time of a search, as the meter has it. */
    private void roll(long now) { if (now != tickOf) { tickOf = now; tickNanos = tickCells = tickShared = 0; } }

    private void spent(long spent, long cells) {
        roll(level.getGameTime());
        tickCells += cells; tickNanos += spent; maxTickNanos = Math.max(maxTickNanos, tickNanos); nanos += spent;
    }

    /** Cells one tick's searches may expand together: counted in cells, not ms, so the answer does not depend on the machine's speed. */
    static final int TICK_CELLS = 600;
    /** Cells of one look ({@link #glance}): a third of a tick's share; for the player followed once a second at the most. */
    static final int GLANCE_CELLS = 200;
    /** Choices among many targets ask for the answer now and go through many searches; they get a larger share (a stone's faces: ten ticks to a search at 600 left him standing 10 s). */
    public static final int CHOICE_CELLS = 1500;
    /** The searches of this tick have expanded that many cells already: a choice that goes on searching waits for the next one. */
    boolean overBudget() { return tickOf == level.getGameTime() && tickCells >= CHOICE_CELLS; }

    /** Cells expanded and nanoseconds spent in searches so far; the difference of two readings is the cost of what lay between. */
    public record Meter(long nodes, long nanos, long maxTickNanos, long digNanos, long partialNanos) {
        public long walkNanos() { return nanos - digNanos - partialNanos; }
        public double ms() { return nanos / 1e6; }
        public double maxTickMs() { return maxTickNanos / 1e6; }
        public Meter since(Meter before) {
            return new Meter(nodes - before.nodes, nanos - before.nanos, maxTickNanos, digNanos - before.digNanos, partialNanos - before.partialNanos);
        }
    }

    public Meter meter() { return new Meter(searched, nanos, maxTickNanos, digNanos, partialNanos); }
    public void resetMaxTick() { maxTickNanos = 0; maxTickCells = 0; }
    /** The most cells the shared searches of one tick expanded so far (the diagnosis of a failure, asked for the answer now, is not counted). */
    public long maxTickCells() { return maxTickCells; }
    /** A smaller cell budget for every search from now on (GameTests that need a search to run out of it). */
    public void limitSearch(int cells) { budget = cells; }

    static Meter meterOf(CompanionEntity owner) { return owner.getNavigation() instanceof CompanionNavigation nav ? nav.meter() : new Meter(0, 0, 0, 0, 0); }

    /**
     * The route-outcome event of the journal: who led (the work), from where, to where, how it ended and why, ticks, straight distance in
     * blocks, cells and ms the searches took in between.
     */
    static void outcome(CompanionEntity owner, BlockPos from, BlockPos to, String outcome, String reason, long ticks, double length, Meter spent) {
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "route_outcome", "entity", owner.getUUID(),
                "activity", owner.work.job == null ? "none" : owner.work.job.name(), "from", from, "to", to, "outcome", outcome,
                "reason", reason, "ticks", ticks, "distance", Math.round(length), "nodes", spent.nodes(), "ms", Math.round(spent.ms() * 10) / 10.0,
                "walkSearchUs", spent.walkNanos() / 1000, "digSearchUs", spent.digNanos() / 1000, "partialPathUs", spent.partialNanos() / 1000);
    }
}
