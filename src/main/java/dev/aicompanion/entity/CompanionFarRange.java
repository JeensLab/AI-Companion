package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * A goal's search that finds nothing near goes on farther, as a player does: for food (game 26.12: the herds round the home were eaten and
 * the goal stood), for wood (runs of 26.12: eleven logs in all the country round, and the goal stood), and for gravel, water and lava (game
 * 30.12: on the way to the dragon, «отведи меня туда»). Towards where he has not looked yet, as far as {@link #LIMIT} (lava farther) from where he began, by day and under the sky, and back again. What he sees on the way is judged by the
 * ordinary rules of the order that searches.
 */
public final class CompanionFarRange {
    /** How far from where the search began he walks; he sees 32 to 64 blocks past that. */
    static final int LIMIT = 128;
    /** For lava: its pools are far rarer on the surface than gravel or water. */
    private static final int LAVA_LIMIT = 192;
    /** A way is worth taking if a route of this long gets at least this far. */
    private static final int PROBE = 32, ADVANCE = 24, ARRIVED = 8, NEAR_HOME = 32;
    /** Walks taken: one out, one the other way; for what is rare, one to each side. */
    static final int BOTH_WAYS = 2, ALL_WAYS = 4;
    /** A walk cut short (a fight, «стоп», a sighting that came to nothing) is not one of them, but he sets out this often at the most. */
    private static final int DEPARTURES = 6;
    private static final int SPENT_TICKS = 20 * 60 * 10, SAME_HUNT_TICKS = 20 * 60 * 5;
    private final CompanionWork w;
    /** The order's own conditions, the one for setting out apart (asked only then), and his words. */
    private final BooleanSupplier eligible, mayLeave;
    private final String leaving;
    private final int walksTaken;
    private int limit = LIMIT;
    /**
     * Lava: the walks go round (east, south, west, north, then the slants) — from one end to the next is new country, not the same
     * there and back — and «продолжай» goes where no walk has been yet.
     */
    private boolean round;
    private final Supplier<String> outward, homeward;
    /** What is searched for: what one search saw and gave up says nothing of a search for another thing. */
    private final Supplier<Object> sought;
    /** Where the search began and the walk under way; {@code back}: he is on his way home to it. */
    private BlockPos origin, target;
    private boolean back, lost;
    /** Walks taken to their end with nothing found, and all the times he set out. */
    private int walks, departures;
    /** Counts every setting out, for good: a look made on the way begins anew with each. */
    private int settingOut;
    private long task = -1, seen;
    /** Where walks went and found nothing, and where a search last gave the whole range up, how far out it got. Not saved: a reload looks anew. */
    private static final class Memory {
        final List<BlockPos> looked = new ArrayList<>();
        BlockPos spentAt;
        long spentUntil;
        int reached;
    }
    private final Map<Object, Memory> memories = new HashMap<>();
    private Object current = "";
    private Memory memory = new Memory();
    /** Seen on this search and found to be of no use: it ends no walk again. */
    private final java.util.Set<BlockPos> dismissed = new HashSet<>();
    /** Whether the night kept him from setting out (the goal then waits), and whether the way out is still being searched. */
    private boolean night, asking;
    /** «За нужным для цели уходит дальше». */
    private boolean on = true;

    CompanionFarRange(CompanionWork w, int walksTaken, BooleanSupplier eligible, BooleanSupplier mayLeave, Supplier<Object> sought, String leaving, Supplier<String> outward,
            Supplier<String> homeward) {
        this.w = w; this.walksTaken = walksTaken; this.eligible = eligible; this.mayLeave = mayLeave; this.sought = sought; this.leaving = leaving; this.outward = outward; this.homeward = homeward;
    }

    /** For gravel, water or lava, named so («Гравия»): one to each side, for they are rarer than trees, and not from down in the mine. */
    static CompanionFarRange rare(CompanionWork w, String what, String looking, BooleanSupplier eligible) {
        return new CompanionFarRange(w, ALL_WAYS, eligible, () -> !CompanionFacts.of(w.owner).belowMine(), () -> what, what + " рядом нет — поищу подальше.", () -> looking, () -> "Возвращаюсь.");
    }

    /** {@link #rare} for lava: farther, and round. */
    static CompanionFarRange lava(CompanionWork w) {
        CompanionFarRange range = rare(w, "Лавы", "Ищу лаву подальше.", () -> true);
        range.limit = LAVA_LIMIT;
        range.round = true;
        return range;
    }

    /** «Продолжай»: what was given up not long ago is looked for again, the ways not walked yet first; with all of them walked, anew. */
    void again() {
        if (!round) return;
        memories.values().forEach(memory -> {
            memory.spentUntil = 0;
            if (memory.looked.size() >= WAYS.length) memory.looked.clear();
        });
    }

    private static List<CompanionFarRange> all(CompanionEntity c) {
        return List.of(c.work.hunting.range(), c.gathering.range(), c.gathering.gravel(), c.waterFill.range(), c.work.obsidian.seen.range());
    }

    /** One switch for all the searches. */
    public static void setOn(CompanionEntity companion, boolean on) { all(companion).forEach(range -> range.on = on); }

    /** A new step of the goal begins. */
    static void newStep(CompanionEntity c) { all(c).forEach(range -> range.night = false); }

    static final String WOOD = "Дерева";

    /** What the night kept him from looking farther for in this step of the goal ({@link #WOOD}, «Лавы»), or null; the hunt has its own wait. */
    static String heldByNight(CompanionEntity c) {
        if (c.gathering.range().night) return WOOD;
        return all(c).stream().filter(range -> range.night && range.walksTaken == ALL_WAYS).map(range -> String.valueOf(range.sought.get())).findFirst().orElse(null);
    }

    /** Only a long goal's search, and only while he would not freeze out there with «Работа вдали» off. */
    private boolean applies(ServerLevel level) {
        return on && eligible.getAsBoolean() && !w.owner.autonomy().running() && level.dimension() == Level.OVERWORLD
                && CompanionAgenda.running(w.owner.getOwnerId()) && CompanionErrand.holdsChunks(w.owner, level);
    }

    /** A search cut short by a fight and begun again keeps its start and its walks: the limit is not measured anew from where it was cut. */
    private void sync(ServerLevel level) {
        // An order of the player, a deed of his own and another world are no part of the goal's walk: nothing is kept for them.
        if (!applies(level)) {
            origin = target = null; back = lost = false; walks = departures = 0;
            return;
        }
        Object what = sought.get();
        if (!what.equals(current)) { current = what; origin = target = null; back = lost = false; walks = departures = 0; }
        memory = memories.computeIfAbsent(what, unused -> new Memory());
        // Taken far from where it began (by the player, by a death): that place is no longer his to go back to.
        if (origin != null && flat(origin, w.owner.blockPosition()) > 2 * limit) { origin = target = null; walks = departures = 0; }
        long now = level.getGameTime();
        if (task != w.taskId) {
            task = w.taskId; target = null; back = lost = false;
            if (now - seen > SAME_HUNT_TICKS) origin = null;
            if (origin == null) walks = departures = 0;
        }
        seen = now;
    }

    /** First thing of the order's tick: the walk out or home. True while it takes the tick. {@code sighted} ends the walk out: what he looks for is in sight. */
    boolean walking(ServerLevel level, BooleanSupplier sighted) {
        sync(level);
        if (origin == null) return false;
        if (target != null) {
            if (sighted.getAsBoolean()) {
                target = null; w.owner.travel().reset();
                return false;
            }
            if (!level.isNight() && step(target)) return true;
            // A walk the night cut short is still to be taken.
            if (!level.isNight()) { memory.looked.add(target); walks++; }
            target = null; w.owner.travel().reset();
            return false;
        }
        return back && goHome(true);
    }

    /** What he looks for is in sight off the way, too far to be taken from here: this walk goes there. */
    void turn(BlockPos to) { if (target != null) target = to; }

    /** A search under way, out or home. */
    boolean under() { return origin != null; }

    /** A plan may count on this search: he would set out now (by night: in the morning), and has not looked all about here lately. */
    boolean wouldGo(ServerLevel level) {
        if (!applies(level) || !mayLeave.getAsBoolean()) return false;
        memory = memories.computeIfAbsent(sought.get(), unused -> new Memory());
        return !gaveUpHere(level);
    }

    /** The order has what it wanted: true while he walks back to where the search began. */
    boolean home() { return walkBack(true); }

    /** The order can do no more out here (a full bag, its time is up): back as at its end, without waiting for what lies on the ground. */
    boolean turnBack() { return walkBack(false); }

    private boolean walkBack(boolean loot) {
        if (origin == null || !(w.owner.level() instanceof ServerLevel level)) return false;
        sync(level);
        if (origin == null) return false;
        target = null;
        boolean going = goHome(loot);
        if (!going) { origin = null; walks = departures = 0; }
        return going;
    }

    /** Nothing to be had where he stands: true when he goes on (or home) instead of ending the order. */
    boolean farther(ServerLevel level) {
        asking = false;
        sync(level);
        if (!applies(level) || !mayLeave.getAsBoolean()) return false;
        // A night is no search: by day the ways are asked anew.
        if (level.isNight()) { walks = departures = 0; memory.spentUntil = 0; this.night |= nearTheSky(level); }
        if (origin == null) {
            if (gaveUpHere(level)) return false;
            // What was looked at is forgotten with the search that gave it up.
            if (memory.spentUntil != 0 && level.getGameTime() >= memory.spentUntil) memory.looked.clear();
            origin = w.owner.blockPosition(); walks = departures = 0; memory.reached = 0; lost = false; dismissed.clear();
        }
        if (!level.isNight() && nearTheSky(level)) {
            while (walks < walksTaken && departures < DEPARTURES) {
                BlockPos to = choose(level);
                if (to == BUSY) { asking = true; return true; }
                if (to == null) break;
                if (departures++ == 0) w.owner.autonomySay(leaving);
                target = to;
                settingOut++;
                return true;
            }
        }
        if (departures > 0 && !level.isNight()) { memory.spentAt = origin; memory.spentUntil = level.getGameTime() + SPENT_TICKS; }
        boolean going = goHome(true);
        // The search is over: the next one starts where he then stands, not where this one did.
        if (!going) origin = null;
        return going;
    }

    int settingOut() { return settingOut; }

    /** True when {@link #turnBack} would walk him somewhere. */
    boolean away() {
        if (!(w.owner.level() instanceof ServerLevel level)) return false;
        sync(level);
        return origin != null && !lost && flat(origin, w.owner.blockPosition()) > NEAR_HOME;
    }

    /** The way out is still being searched: the order asks again next tick, for a route's search left alone is dropped. */
    boolean asking() { return asking; }

    /** Logs or the like seen and found to be of no use. */
    void dismiss(java.util.Collection<BlockPos> useless) { dismissed.addAll(useless); }

    boolean dismissed(BlockPos pos) { return dismissed.contains(pos); }

    private boolean gaveUpHere(ServerLevel level) {
        return memory.spentAt != null && level.getGameTime() < memory.spentUntil && flat(memory.spentAt, w.owner.blockPosition()) < limit;
    }

    /** Under the sky, or under a roof or a shallow overhang: the route out is judged by the search. Not from down a cave. */
    private boolean nearTheSky(ServerLevel level) {
        BlockPos head = w.owner.blockPosition().above();
        return CompanionExpeditionRecord.underSky(level, head) || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, head.getX(), head.getZ()) - head.getY() <= 6;
    }

    /** The tail of the report of a search that found nothing: whether he went to look farther. */
    String note() { return departures > 0 ? " Ходил и подальше." : ""; }

    /** As {@link #note}, with how far he got; also while a search given up not long ago is not repeated. */
    String farNote(ServerLevel level) {
        return applies(level) && (departures > 0 || gaveUpHere(level)) ? " Ходил искать и подальше, отходил на " + CompanionWorkItems.blocks(memory.reached) + "." : "";
    }

    private boolean goHome(boolean loot) {
        if (lost || flat(origin, w.owner.blockPosition()) <= NEAR_HOME) { back = false; return false; }
        // What he got still lies where it fell: it is picked up first.
        if (loot && w.owner.hasPendingLoot()) return true;
        back = true;
        if (step(origin)) return true;
        lost = flat(origin, w.owner.blockPosition()) > NEAR_HOME;
        back = false; w.owner.travel().reset();
        return false;
    }

    /** One tick of the walk, run by the order's own clocks; false once there or given up. */
    private boolean step(BlockPos to) {
        if (flat(to, w.owner.blockPosition()) <= ARRIVED) return false;
        w.progressed();
        w.orderProgressTime = w.owner.level().getGameTime();
        if (!back) memory.reached = Math.max(memory.reached, (int) flat(origin, w.owner.blockPosition()));
        w.owner.workStatus(back ? homeward.get() : outward.get());
        return w.route.legs(to, ARRIVED) == CompanionTravel.Step.WALKING;
    }

    private static final BlockPos BUSY = new BlockPos(0, Integer.MIN_VALUE / 2, 0);
    private static final int[][] WAYS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {-1, -1}, {1, -1}};

    /** The end of the walk in the direction he has looked least, the one a route gets anywhere in; null when no way leads off. */
    private BlockPos choose(ServerLevel level) {
        if (!(w.owner.getNavigation() instanceof CompanionNavigation nav)) return null;
        // In the air (a jump, just come into the world) no search begins: that is no answer that there is no way.
        if (!nav.canSearch()) return BUSY;
        List<BlockPos> ends = new ArrayList<>();
        for (int[] way : WAYS) {
            double scale = limit / Math.hypot(way[0], way[1]);
            ends.add(origin.offset((int) Math.round(way[0] * scale), 0, (int) Math.round(way[1] * scale)));
        }
        // A stable sort: with nothing looked at yet they go as listed.
        if (!round) ends.sort(Comparator.comparingDouble((BlockPos end) -> -memory.looked.stream().mapToDouble(old -> flat(old, end)).min().orElse(1e9)));
        // A search begun anew may start NEAR_HOME off the last one: the same way then ends that much aside.
        int same = round ? NEAR_HOME + 16 : 16;
        BlockPos from = w.owner.blockPosition();
        for (BlockPos end : ends) {
            double far = flat(from, end);
            if (far < ADVANCE || memory.looked.stream().anyMatch(old -> flat(old, end) < same)) continue;
            int x = from.getX() + (int) Math.round((end.getX() - from.getX()) * PROBE / far), z = from.getZ() + (int) Math.round((end.getZ() - from.getZ()) * PROBE / far);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            Path path = nav.probe(Set.of(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z)), 1);
            if (path == CompanionNavigation.BUSY) return BUSY;
            if (path != null && path.getEndNode() != null && flat(from, path.getEndNode().asBlockPos()) >= ADVANCE) return end;
            memory.looked.add(end);
        }
        return null;
    }

    private static double flat(BlockPos a, BlockPos b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }
}
