package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;

import java.util.Set;

/**
 * A long walk like a player's (game log 23.10, session aa07e605: the trees left were 70–90 blocks off over hills; the game's
 * pathfinder builds no route that long in one search, every tree was declared unreachable in 15 seconds without a single step).
 * The way is walked in legs: the whole route if it is found; otherwise the part of it that brings him closer; and where that runs
 * into a wall, a step to the side (left, right, half-left…) to get round it. Given up only after half a minute without coming closer.
 */
final class CompanionTravel {
    enum Step { WALKING, NEAR, FAILED }

    /** Without coming at least this much closer for this long, the walk is given up. */
    private static final int PATIENCE = 20 * 30;
    private static final double PROGRESS = 2;
    /** A side step: this far, at these turns from the direction of the goal. */
    private static final int SIDE_STEP = 20;
    /** A leg straight on towards the goal: this far. */
    private static final int STRAIGHT_LEG = 16;
    private static final int[] TURNS = {90, -90, 45, -45, 135, -135};

    private final CompanionEntity owner;
    private BlockPos goal;
    private Path leg;
    // The leg is only the best part found so far by a search that is still going (the whole route replaces it when found); the search running.
    private boolean legPartial;
    private CompanionSearch waiting;
    /**
     * Where the player was when the running search was begun. Half a second without an answer, and it goes on while he is within AIM_SHIFT
     * blocks of that place: begun anew at every step of his, a search of more than a few ticks (a long wall, a ravine between them) never
     * ended while he walked. Not from the first step: on a bump he only crosses there may be no way to him, and there is one a step on.
     */
    private BlockPos aim;
    private long unanswered;
    private static final int AIM_SHIFT = 8, AIM_AFTER = 10;
    /** When he may look again whether the player is by now nearer on foot than the way to {@link #aim} ({@link #sooner}). */
    private long lookAgain;
    private static final int LOOK_EVERY = 20;
    // The last step was only waiting for a search (no leg is being walked): the walk makes no progress meanwhile.
    private boolean searchOnly;
    /** Nothing yet to walk: a search is under way (nextLeg's answer). */
    private static final Path WAIT = CompanionNavigation.BUSY;
    private double best;
    /** How near the goal the caller wants him: the search is not made coarser than that (nextLeg). */
    private double near = 2;
    private long lastProgress;
    // Walking counts as progress for three times the time the straight way takes (a way round is longer, not endless).
    private long walkUntil;
    private final Stood stood = new Stood();
    private int turn;
    private boolean sideStep;
    // The player followed is sprinting: run as he does, however near.
    private boolean runs, leads;
    // The walk is a follow (the goal is the player and moves on), not a walk to a place.
    private boolean following;
    /**
     * The player followed was teleported (/tp, a pearl): since the last look he has moved farther than his own movement covers in
     * those ticks and {@link #LAG} more (their packets come in bunches). The leg in hand led to where he was, maybe off a ledge with
     * no way back up (ticket 151). Blocks a tick, the most: on foot {@link #ON_FOOT} or more with a higher speed (a sprinting jump),
     * in creative flight by his flying speed (sprint-flight is 1.09), riding {@link #RIDING} (a horse .73), with elytra, riptide or
     * in a boat {@link #FAST} (blue ice 3.64). What he did a look ago counts too, so a fall (up to 3.92) and a throw carry on.
     * Seen on foot from 3 blocks. A real move taken for a teleport costs one new search of the way.
     */
    private static final double ON_FOOT = .6, RIDING = 1.5, FAST = 4, SLACK = .3, GRAVITY_GAIN = .16;
    private static final int LAG = 2;
    private net.minecraft.world.phys.Vec3 seen;
    private long seenAt;
    private double acrossWas, downWas;
    boolean jumped;
    /** How many walks were begun anew for a teleport (GameTest). */
    int teleports;
    // He runs (sprints) up to this tick: set by every step that wants it, so it lapses by itself when the walk ends.
    private int runUntil;
    /** A walk this far from its goal is run, like a player holding Ctrl on a long way; nearer, at a walk. */
    private static final int RUN_FROM = 12;
    /** A sprinting player this far ahead is caught up with at this push (a mob's pace goes by its square: a tenth faster than his run). */
    private static final int CATCH_UP = 10;
    private static final double CATCH_UP_SPEED = 1.05;
    /**
     * Following a player on foot he walks a little faster than the player does, as he did at the old follow pace (base .30 and push
     * 1.15 are .251 blocks a tick, a mob's pace going by the square of the push): .251 over a player's walk of .2156 is 1.08 squared.
     * At the player's own pace he trailed eight to twelve blocks behind a walking player, not four.
     */
    private static final double FOLLOW_SPEED = 1.08;
    // The push the legs are walked at now: 1, or CATCH_UP_SPEED.
    private double pace = 1;
    private net.minecraft.world.phys.Vec3 legMoved;
    // A wide search that found no whole way to this goal is not repeated at every leg: when it was, in game ticks.
    private long wideFailedAt = Long.MIN_VALUE / 2;
    // The walk as the journal tells it: where and when it began, what the searches had cost by then; null once told.
    private BlockPos from;
    private long began;
    private CompanionNavigation.Meter meter;
    // The caller restarts a failed walk on the next tick: at most one FAILED event per this many ticks.
    private static final int FAILURE_EVENT_GAP = 200;
    private long lastFailureEvent = Long.MIN_VALUE;
    private static final int ABANDON_EVENT_GAP = 200;
    private long lastAbandonEvent = Long.MIN_VALUE;
    private BlockPos lastAbandoned;
    // A walk the caller stops this close to the goal counts as arrived.
    private static final double STOPPED_AT_GOAL = 3;
    private static final int NEAR_EVENT_GAP = 1200;
    private BlockPos lastNear;
    private long lastNearAt;

    CompanionTravel(CompanionEntity owner) { this.owner = owner; }

    /**
     * A walk's patience runs by the game's clock, and time he did not tick (his chunk stood still) is not held against it: back from there,
     * he has not tried yet. Each patience looks here every time it is judged, and moves its marks by the answer.
     */
    static final class Stood {
        private long at = -1;
        private int ticked;
        /** Game ticks since the last look in which he did not tick; none at the first. */
        long since(CompanionEntity c) {
            long now = c.level().getGameTime();
            long still = at < 0 ? 0 : Math.max(0, now - at - (c.tickCount - ticked));
            at = now; ticked = c.tickCount;
            return still;
        }
    }

    private void drop() { if (waiting != null && owner.getNavigation() instanceof CompanionNavigation nav) nav.forget(waiting); waiting = null; }

    BlockPos goal() { return goal; }
    /** He is to sprint now (the swimming stroke applies it every tick, together with the fast swim). */
    boolean running() { return owner.tickCount < runUntil; }
    /**
     * The walk follows the player there (not a mob being hunted, a portal, a place of work); the goal is where the player was
     * at the last step, a tick ago.
     */
    boolean follows(BlockPos player) { return following && goal != null && goal.distSqr(player) <= 4; }
    /** The last step was only waiting for a search: he stands and the order's stall time goes on. */
    boolean searchOnly() { return searchOnly; }
    /** The walk ended where its caller needed it (the goal's level, not its distance): told as arrived, then over. */
    void arrived() { told("NEAR", "arrived"); reset(); }
    /** The leg being walked comes all the way to the goal: a route to it exists. */
    boolean onRoute() { return leg != null && leg.canReach(); }
    /** Also the destination for a self-rescue: a goal given up must not look like a trap afterwards. */
    void reset() {
        if (meter != null && goal != null) {
            if (distance() <= STOPPED_AT_GOAL) told("NEAR", "stopped at the goal");
            else told("ABANDONED", "reset");
        }
        clear();
        jumped = false;
    }
    /** The same without telling: a goal that moves on (a hunted mob) starts a new walk at every step, a line per block would be spam. */
    private void clear() { meter = null; if (goal != null) owner.movementIntent(null); drop(); goal = null; leg = null; legPartial = false; turn = 0; sideStep = false; legMoved = null; wideFailedAt = Long.MIN_VALUE / 2; }

    /** {@link #toward} ahead of a player he leads: a far point is no reason to run off from them. */
    Step lead(BlockPos target, double near, boolean runs) {
        this.runs = runs; following = false; leads = true;
        return step(target, near);
    }

    /** The follow goal's look at the player, each time it runs, also while Oleg is in the air and cannot walk on (see {@link #jumped}). */
    void watch(net.minecraft.server.level.ServerPlayer player) {
        long now = player.level().getGameTime();
        if (seen != null) {
            var moved = player.position().subtract(seen);
            double ticks = Math.max(1, now - seenAt), span = ticks + LAG, top = topSpeed(player), across = moved.horizontalDistance();
            if (goal != null && (across > SLACK + span * Math.max(top, acrossWas) || moved.y > SLACK + span * top
                    || -moved.y > SLACK + span * Math.max(top, downWas + GRAVITY_GAIN))) jumped = true;
            acrossWas = Math.min(FAST, across / ticks); downWas = Math.min(FAST, Math.max(0, -moved.y) / ticks);
        }
        seen = player.position(); seenAt = now;
    }

    private static double topSpeed(net.minecraft.server.level.ServerPlayer player) {
        if (player.isFallFlying() || player.isAutoSpinAttack() || player.getVehicle() instanceof net.minecraft.world.entity.vehicle.Boat) return FAST;
        if (player.isPassenger()) return RIDING;
        if (player.getAbilities().flying) return Math.max(ON_FOOT, 24 * player.getAbilities().getFlyingSpeed());
        return Math.max(ON_FOOT, 4.5 * player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
    }

    /**
     * Towards a goal that moves on (the player walking): the walk keeps its legs and its measure of progress while the goal
     * shifts by less than sixteen blocks (so does its time bound: a player on the move does not extend it); a larger jump starts a new walk.
     * {@code runs}: the player is sprinting, so is he.
     */
    Step follow(BlockPos target, double near, boolean runs) {
        this.runs = runs; following = true; leads = false;
        if (goal != null && !target.equals(goal) && goal.distSqr(target) <= 16 * 16) { goal = target.immutable(); best = Math.min(best, distance()); }
        return step(target, near);
    }

    /** One tick of walking towards the goal; NEAR once within {@code near} blocks, the caller then works it as usual. */
    Step toward(BlockPos target, double near) {
        runs = false; following = false; leads = false;
        return step(target, near);
    }

    private Step step(BlockPos target, double near) {
        this.near = near;
        if (!(owner.level() instanceof ServerLevel level)) return Step.FAILED;
        long now = level.getGameTime();
        long still = stood.since(owner);
        lastProgress += still; walkUntil += still;
        // A teleport starts the walk anew, its patience too. Only once he stands: stopped in a jump or on a ladder he would fall.
        boolean again = jumped && (owner.onGround() || owner.isInWater());
        if (again) { jumped = false; teleports++; owner.getNavigation().stop(); }
        if (again || !target.equals(goal)) { clear(); goal = target.immutable(); best = distance(); lastProgress = now; walkUntil = now + (long)(3 * distance() / .19) + 200; from = owner.blockPosition(); began = now; meter = CompanionNavigation.meterOf(owner); }
        owner.movementIntent(goal);
        double distance = distance();
        // Not while on a ladder or vine: stopped there he slides down it (game 28.10: «Я рядом.» by the top, then down and up again).
        if (distance <= near && (owner.onGround() || !owner.onClimbable())) { owner.getNavigation().stop(); told("NEAR", "arrived"); return Step.NEAR; }
        if (runs || !leads && distance > RUN_FROM) runUntil = owner.tickCount + 3;
        // At the player's own pace the follow still lost him: each new leg costs a few ticks, and the gap to a sprinting player grew
        // by a third of a block a second (game 28.10: 9.6 to 14.6 blocks in 18 s). Fallen behind, he runs a little faster to catch up.
        pace = runs && distance > CATCH_UP ? CATCH_UP_SPEED : following && !running() ? FOLLOW_SPEED : 1;
        owner.getNavigation().setSpeedModifier(pace);
        if (distance + PROGRESS <= best) { best = distance; lastProgress = now; turn = 0; }
        // Along a whole route that winds away from the goal (a mine, a tunnel) the straight distance first grows: walking counts.
        // Only on a leg that arrives (its end within the search's accuracy of the goal), not on side steps and parts that only head that way.
        // Across the ground and as far as the goal's own progress: jumping on the spot or tossing in a current is no walking (game 24.11:
        // pressed by a current against a trunk, he bobbed a block and a half up and down in the water for a minute; in the falling water
        // of a ravine he was tossed about a block to and fro; the walk never failed, and nothing else was tried).
        if (arrives(near) && now < walkUntil
                && (legMoved == null || Math.hypot(owner.getX() - legMoved.x, owner.getZ() - legMoved.z) >= PROGRESS)) { legMoved = owner.position(); lastProgress = now; }
        if (now - lastProgress > PATIENCE) { owner.getNavigation().stop(); told("FAILED", "no progress for half a minute"); return Step.FAILED; }
        if (!owner.onGround() && !owner.isInWater()) return Step.WALKING;
        boolean over = leg == null || owner.getNavigation().isDone() || owner.getNavigation().isStuck();
        searchOnly = false;
        // A leg is over (or there was none): the next one. A search still going on is given its share every tick, and while it goes
        // on the best part of the way found so far is walked; the whole route takes over when it is found. A whole one is walked to its
        // end, unless the player is much nearer by now.
        Path next = !over && !legPartial ? sooner(now, owner.getNavigation().getPath()) : nextLeg(level, distance, !over);
        if (next == WAIT) {
            searchOnly = over;
            if (over) {
                Path part = waiting == null ? null : nav().partial(waiting);
                if (part != null && part.getNodeCount() > 1 && endDistance(part) + 3 <= distance) { leg = part; legPartial = true; searchOnly = false; CompanionMiningNavigation.walk(owner, leg, pace); }
            }
            return Step.WALKING;
        }
        if (!over) {
            if (next != null && next.canReach()) { leg = next; legPartial = false; walkUntil = Math.max(walkUntil, bound(now, near)); CompanionMiningNavigation.walk(owner, leg, pace); }
            return Step.WALKING;
        }
        leg = next; legPartial = false;
        walkUntil = Math.max(walkUntil, bound(now, near));
        if (leg == null) { owner.getNavigation().stop(); told("FAILED", "no leg found"); return Step.FAILED; }
        CompanionMiningNavigation.walk(owner, leg, pace);
        return Step.WALKING;
    }

    /** A whole way to the goal that is longer than the straight line promised: walking it counts as progress for as long as it takes (else the walk bound cuts it off). */
    private long bound(long now, double near) {
        return arrives(near) ? now + CompanionRoute.farLimit(CompanionMiningNavigation.length(owner, leg)) : 0;
    }

    /** What he walks now leads all the way, not only nearer. */
    boolean wholeWay() { return leg != null && !legPartial && leg.canReach(); }

    /** The leg comes all the way to the goal, or to where the player followed was when it was searched for ({@link #aim}). */
    private boolean arrives(double near) { return leg != null && leg.canReach() && endDistance(leg) <= near + 2 + (following ? AIM_SHIFT : 0); }

    /**
     * The next leg, or WAIT while the search for it is going on. {@code wholeOnly}: a leg is being walked (the best part so far),
     * and only the whole route is wanted, no other kind of leg.
     */
    private Path nextLeg(ServerLevel level, double distance, boolean wholeOnly) {
        boolean going = following && waiting != null && waiting.state() == CompanionSearch.State.RUNNING;
        if (!going) unanswered = level.getGameTime();
        if (!going || level.getGameTime() - unanswered < AIM_AFTER || aim.distSqr(goal) > AIM_SHIFT * AIM_SHIFT) {
            if (!goal.equals(aim)) waiting = null;
            aim = goal;
        } else {
            Path sooner = sooner(level.getGameTime(), null);
            if (sooner != null) return sooner;
        }
        // The whole way, or the part of it that ends nearer the goal: on rough ground the search runs out of steps before it arrives.
        if (!sideStep) {
            Set<BlockPos> cells = nav().cellsOf(aim);
            boolean wideGoing = nav().running(Set.of(aim), 2, nav().followRange(3));
            // Not coarser than the caller's «near»: two blocks along the axes counted him there already, a route of one cell was no leg,
            // and a walk asked to come within 1.5 (into a portal level with the floor) stopped two short for good (GameTest 09.11).
            CompanionSearch main = cells == null || wideGoing ? null : nav().advance(cells, near < 2 ? 1 : 2, nav().followRange(1));
            if (main != null && main.state() == CompanionSearch.State.RUNNING) { waiting = main; return WAIT; }
            Path route = main == null ? null : main.from(owner.position());
            if (route != null && route.getNodeCount() > 1 && route.canReach()) return found(route);
            // The way round may be longer than one search walks (a mine winding up, a cave, a cliff trail): a wider one still finds it
            // whole. For a goal within its reach it is asked before a part of the short one that merely ends nearer, which can lead into
            // a dead end; a goal beyond it is walked to by the parts nearer, as before. Reach: half as far again as one search sees: farther
            // out the wide search fails at its cell budget (3500 cells, 14 ms in one tick on the polygon's far hills) and finds nothing.
            boolean within = distance <= owner.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE) * 1.5;
            Path round = within || wholeOnly ? wideRound(level) : null;
            if (round != null) return round;
            boolean part = !wholeOnly && route != null && route.getNodeCount() > 1 && endDistance(route) + 3 <= distance;
            // No way to where he was a moment ago says nothing of where he is now: searched for anew. The leg towards one far off serves both.
            if (!aim.equals(goal) && (within || !part)) { waiting = null; return nextLeg(level, distance, wholeOnly); }
            if (wholeOnly) return null;
            if (part) return route;
            round = within ? null : wideRound(level);
            if (round != null) return round;
        }
        // Straight on towards it, a short leg at a time, as a player heads for what he sees (marathon 23.10, «берег»: back from the
        // island the long search through the water found no part that came nearer, and the side steps led him off across the sea).
        if (!sideStep) {
            double dx = goal.getX() + .5 - owner.getX(), dz = goal.getZ() + .5 - owner.getZ(), length = Math.hypot(dx, dz);
            if (length > 8) {
                double step = Math.min(STRAIGHT_LEG, length);
                BlockPos column = BlockPos.containing(owner.getX() + dx / length * step, 0, owner.getZ() + dz / length * step);
                if (level.hasChunkAt(column)) {
                    BlockPos point = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                    Path ahead = nav().search(point, 2);
                    if (ahead == WAIT) { waiting = null; return WAIT; }
                    if (ahead != null && ahead.getNodeCount() > 1 && endDistance(ahead) + 3 <= distance) return ahead;
                }
            }
        }
        // Into a wall or a cliff: round it, like a player trying left and right. Each side step is walked to its end. Not for a goal
        // this near: the player on a roof or a pillar is not walked round for a minute (the self-rescue takes him there).
        if (Math.hypot(goal.getX() + .5 - owner.getX(), goal.getZ() + .5 - owner.getZ()) <= STRAIGHT_LEG) return null;
        while (turn < TURNS.length) {
            double angle = Math.atan2(goal.getZ() - owner.getZ(), goal.getX() - owner.getX()) + Math.toRadians(TURNS[turn++]);
            int x = (int) Math.floor(owner.getX() + Math.cos(angle) * SIDE_STEP), z = (int) Math.floor(owner.getZ() + Math.sin(angle) * SIDE_STEP);
            if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
            BlockPos point = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            Path aside = nav().search(point, 2);
            if (aside == WAIT) { turn--; waiting = null; return WAIT; }
            if (aside != null && aside.getNodeCount() > 3 && (aside.canReach() || endDistance(aside, point) + 6 <= SIDE_STEP)) {
                sideStep = false;
                return aside;
            }
        }
        return null;
    }

    /** The whole way to {@link #aim}: its search is over (whatever goes on of it is no search of the next leg), and the next step looks where the player is by now. */
    private Path found(Path way) { waiting = null; lookAgain = 0; return way; }

    /**
     * The player followed is no longer where he was searched for, and a much shorter walk leads to where he is (he came through the wall,
     * jumped down beside him, walked back): that walk, or null. A look of a few cells once a second.
     * {@code walked}: the whole way to where he was. Left only if it is a way round, and for a walk half as long as the rest of it at the most:
     * of two ways about as long (the player pacing behind the middle of a wall) the first is kept. Null: that way is still searched for, and
     * a walk fairly straight will do (one round something is left to the search, which weighs it against digging).
     */
    private Path sooner(long now, Path walked) {
        if (!following || goal.equals(aim) || now < lookAgain) return null;
        double straight = 2 * distance() + AIM_SHIFT;
        int left = walked == null ? 0 : walked.getNodeCount() - walked.getNextNodeIndex();
        if (walked != null && left < straight) return null;
        Set<BlockPos> cells = nav().cellsOf(goal);
        // Over the edge of a roof, or falling: the ground far under him is not where he is.
        if (cells == null || goal.getY() - cells.iterator().next().getY() > 1) return null;
        lookAgain = now + LOOK_EVERY;
        // Two blocks off, a cell on this side of a wall the player stands against would do.
        Path way = nav().glance(cells, 1);
        if (way == null || way.getNodeCount() < 2 || way.getNodeCount() > (walked == null ? straight : left / 2)) return null;
        drop();
        aim = goal;
        return way;
    }

    /** The whole way by the wide search, or null; a search that found none is not repeated for five seconds. */
    private Path wideRound(ServerLevel level) {
        long now = level.getGameTime();
        if (now - wideFailedAt < 100) return null;
        CompanionSearch wide = nav().advance(Set.of(aim), 2, nav().followRange(3));
        if (wide != null && wide.state() == CompanionSearch.State.RUNNING) { waiting = wide; return WAIT; }
        Path round = wide == null ? null : wide.from(owner.position());
        if (round != null && round.getNodeCount() > 1 && round.canReach()) return found(round);
        if (aim.equals(goal)) wideFailedAt = now;
        return null;
    }

    /** The route-outcome event of the journal, once per walk: arrived, failed, or dropped by an outside reset(). */
    private void told(String outcome, String reason) {
        if (meter == null || goal == null) return;
        long now = owner.level().getGameTime();
        if (outcome.equals("FAILED")) {
            if (lastFailureEvent != Long.MIN_VALUE && now - lastFailureEvent < FAILURE_EVENT_GAP) { meter = null; return; }
            lastFailureEvent = now;
        }
        // Some callers alternate a walk and a reset every tick: one ABANDONED per goal per this many ticks.
        if (outcome.equals("ABANDONED")) {
            if (lastAbandoned != null && lastAbandoned.distSqr(goal) <= 4 && now - lastAbandonEvent < ABANDON_EVENT_GAP) { meter = null; return; }
            lastAbandoned = goal; lastAbandonEvent = now;
        }
        // Standing near a player he cannot see, the caller restarts the walk every tick: one NEAR per goal for a while.
        if (outcome.equals("NEAR")) {
            if (lastNear != null && lastNear.distSqr(goal) <= 4 && now - lastNearAt < NEAR_EVENT_GAP) { meter = null; return; }
            lastNear = goal; lastNearAt = now;
        }
        CompanionNavigation.outcome(owner, from, goal, outcome, reason, now - began, Math.sqrt(from.distSqr(goal)),
                CompanionNavigation.meterOf(owner).since(meter));
        meter = null;
    }

    private CompanionNavigation nav() { return (CompanionNavigation)owner.getNavigation(); }
    private double distance() { return Math.sqrt(owner.distanceToSqr(goal.getCenter())); }
    private double endDistance(Path path) { return endDistance(path, goal); }
    private static double endDistance(Path path, BlockPos to) {
        var end = path.getEndNode();
        return end == null ? Double.MAX_VALUE : Math.sqrt(end.asBlockPos().distSqr(to));
    }
}
