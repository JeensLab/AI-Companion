package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * What the expedition does when a block it broke opens onto a cave (CompanionCaveSense says which kind). A safe cave is looked
 * over for diamond within sixteen blocks of the breach and two minutes, with the way back to his tunnel in hand; any other is
 * not entered. Either way the cave air that touches his mine is plugged with real blocks before the dig goes on. What is left open
 * is remembered in the mine's record and plugged when he is by it again.
 */
final class CompanionExpeditionCave {
    private enum Phase { IDLE, WAIT, EXPLORE, BACK, SEAL, STOCK }

    private static final int EXPLORE_RANGE = 16, EXPLORE_TICKS = 20 * 120, SPACING = 5, SETTLE = 30, PIT_TRIES = 60, SEAL_PATIENCE = 200, WATCH_EVERY = 10, LOOK_EVERY = 5, NOTES = 6;
    /** A cave of more cells than this is big: the stairs turn off from its plugs instead of cutting through them. */
    private static final int WIDE_CELLS = 60;
    private static final double ARRIVED = 2.5, CONTACT_SQR = 9, RECLOSE_SQR = 9;
    /** How far under his entrance a breach into air open to the sky still opens onto the outside: the slope the first stairs go down. */
    private static final int OUTSIDE_DEPTH = 6;

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    private final CompanionExpeditionOre ore;
    private final BooleanSupplier enough, stone;
    private final Set<BlockPos> sealed = new HashSet<>(), visited = new HashSet<>(), unreachable = new HashSet<>(), cleared = new HashSet<>();
    /** The plugs of big caves, among {@link #sealed}. */
    private final Set<BlockPos> wide = new HashSet<>();
    /** The cells of the steps under way while this cave was dealt with: one of them may have opened another, looked for once it is plugged. */
    private final Set<BlockPos> meanwhile = new LinkedHashSet<>();
    private final List<String> notes = new ArrayList<>();
    private Phase phase = Phase.IDLE;
    CompanionCaveSense.Cave cave;
    private Set<BlockPos> touch = new HashSet<>();
    BlockPos home;
    private BlockPos waypoint, pit;
    private String failure;
    private long until;
    private int seenBroken, idle, settle, taken, work, tries, scanFrom;
    /** His mine's own air as {@link #reclose} saw it last, and when: thousands of cells, not gathered anew every tick. */
    private Set<BlockPos> own;
    private long ownAt;
    /** The breach of an earlier order stone is being cut for, and those it was cut for once already in this expedition. */
    private BlockPos quarry;
    private final Set<BlockPos> quarried = new HashSet<>();
    /** The cells of the advance whose open ones have been judged, and how far. */
    private List<BlockPos> scanned;
    /** Mobs were in the cave when it opened: what lives there comes for him, so the breach is plugged before it is opened wider. */
    private boolean hostile;
    /** The step's time is out: no more of the advance is dug, what is closed of it stays closed. */
    private boolean late;
    /** A cave judged very dangerous has been dealt with: the expedition goes up his stairs. */
    private boolean retreat;
    /** That cave is very dangerous only for want of a block to plug it with: nothing in it drives him out of the mine. */
    private boolean bareHanded;
    /** The cell of the advance under way that a plug went into, until the expedition has taken it. */
    private BlockPos plugged;
    /** Stone was cut from the wall for this cave once already, and whether the cutting is for the plugs yet to lay (else for the judgement). */
    private boolean stocked, resealing;
    /** The cave cells left open in this expedition: its report and a later «стоп» name the ones still open. */
    private final Set<BlockPos> given = new LinkedHashSet<>();
    /** The air of the caves that drove him off in this expedition: never put into the mine's record. */
    private final Set<BlockPos> fled = new HashSet<>();

    /** {@code stone}: cuts stone from the rock beside him for this tick, false once it has got what it can. */
    CompanionExpeditionCave(CompanionWork w, CompanionExpeditionDig dig, CompanionExpeditionOre ore, BooleanSupplier enough, BooleanSupplier stone) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
        this.ore = ore;
        this.enough = enough;
        this.stone = stone;
    }

    boolean busy() { return phase != Phase.IDLE; }

    /** The explore time runs on the game clock: a stretch spent elsewhere is not taken from it. */
    void delay(long ticks) { if (phase == Phase.EXPLORE) until += ticks; }

    /**
     * The step's time is out: a safe cave is not looked over, and a look under way ends; what is left is the way back and the plugs. No more
     * of the advance is dug either, so a breach it has half opened is plugged on his side, as for a cave with mobs.
     */
    void hurry() {
        if (phase == Phase.IDLE) return;
        hostile = late = true;
        if (phase == Phase.WAIT) sealing();
        else if (phase == Phase.EXPLORE) until = 0;
    }

    String phaseName() { return phase.name(); }

    /** True once after a very dangerous cave has been sealed as far as he could; the expedition then retreats. */
    boolean takeRetreat() {
        boolean now = retreat && phase == Phase.IDLE;
        if (now) retreat = false;
        return now;
    }

    boolean bareHanded() { return bareHanded; }

    /** A very dangerous cave sends him up and is remembered, so no later step of the mine is dug back into it. */
    private void markRetreat(CompanionCaveSense.Danger danger, CompanionCaveSense.Facts facts, String where) {
        if (danger != CompanionCaveSense.Danger.VERY_DANGEROUS) return;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "cave_very_dangerous", "entity", owner.getUUID(), "where", where,
                "reasons", CompanionCaveSense.veryReasons(facts), "breach", cave.breach(), "position", owner.blockPosition());
        // A second cave with nothing to plug it does not make a retreat from the monsters of the first one a mere turn aside.
        bareHanded = CompanionCaveSense.onlyBlocksLack(facts) && (bareHanded || !retreat);
        retreat = true;
        flee();
    }

    /** A cave that drives him off: no way is dug into it again, and he does not come back to plug it either. */
    private void flee() {
        w.mine.shun(cave.air());
        fled.addAll(cave.air());
        for (BlockPos cell : cave.air()) w.mine.breaches.remove(cell);
    }

    /** The cell of the advance under way a plug went into (once), or null; if the advance needs the cell, the expedition gives it up. */
    BlockPos takePlugged() { BlockPos now = plugged; plugged = null; return now; }

    /** Left before it was dealt with (a wound sends him up): its air is shunned as a very dangerous cave's is, so no way leads back into it. */
    void abandon() { if (busy() && cave != null) flee(); }

    /** He goes up now: the cave episode stops, nothing is explored during the retreat. */
    void close() {
        if (!busy()) return;
        keepOpen();
        ore.limit(pos -> true);
        phase = Phase.IDLE;
        cave = null;
        waypoint = pit = null;
        retreat = false;
        seenBroken = dig.broken;
        meanwhile.clear();
    }

    /** What the stall watchdog sees move: plugs placed and places reached. */
    int progress() { return work; }

    String failure() { return failure; }

    String notes() {
        String all = String.join(" ", notes);
        return all.contains("Пролом заделать") ? all : (all + leftOpen()).strip();
    }

    /** The word of what he leaves open in this expedition: empty when nothing is. */
    String leftOpen() {
        Set<BlockPos> open = left();
        if (owner.level() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            for (BlockPos hole : given) if (level.isLoaded(hole) && CompanionShaftPlan.open(level, hole)) open.add(hole);
        }
        // A cell his stairs or a tunnel have taken over since is no breach.
        if (!open.isEmpty()) open.removeAll(CompanionMineBreaches.own(w.mine));
        if (open.isEmpty()) return "";
        return connected(open) ? " Пролом в пещеру остался открытым." : " Проломы в пещеру остались открытыми.";
    }

    /** Cells joined by their sides, whatever the shape, are one breach. */
    private static boolean connected(Set<BlockPos> cells) {
        Set<BlockPos> rest = new HashSet<>(cells);
        List<BlockPos> reached = new ArrayList<>(List.of(cells.iterator().next()));
        rest.remove(reached.get(0));
        for (int i = 0; i < reached.size(); i++) {
            for (Direction side : Direction.values()) {
                BlockPos next = reached.get(i).relative(side);
                if (rest.remove(next)) reached.add(next);
            }
        }
        return rest.isEmpty();
    }

    /** The cells a plug stands in: a tunnel through one of them would open the cave again. */
    boolean crossesSeal(List<BlockPos> cells) {
        for (BlockPos cell : cells) if (sealed.contains(cell)) return true;
        return false;
    }

    /** The cells a plug of a big cave stands in: stairs through one of them would open it again, step after step. */
    boolean crossesWide(List<BlockPos> cells) {
        for (BlockPos cell : cells) if (wide.contains(cell)) return true;
        return false;
    }

    private void keepPlug(BlockPos cell) {
        w.mine.sealed(cell);
        sealed.add(cell);
        if (cave.truncated() || cave.air().size() > WIDE_CELLS) wide.add(cell);
    }

    void reset() {
        given.clear();
        fled.clear();
        own = null;
        quarry = null;
        quarried.clear();
        phase = Phase.IDLE;
        cave = null;
        touch = new HashSet<>();
        home = waypoint = pit = null;
        failure = null;
        sealed.clear();
        wide.clear();
        cleared.clear();
        meanwhile.clear();
        visited.clear();
        unreachable.clear();
        notes.clear();
        ore.limit(pos -> true);
        seenBroken = dig.broken;
        idle = settle = taken = work = tries = 0;
        hostile = late = retreat = stocked = resealing = bareHanded = false;
        plugged = null;
        scanned = null;
        scanFrom = 0;
    }

    /**
     * True while the cave has this tick. {@code planCells}: the cells of the advance under way (none between advances);
     * {@code mining}: he is digging his mine, not walking it or fetching ore from afar; {@code down}: digging it or walking down it.
     */
    boolean tick(ServerLevel level, List<BlockPos> planCells, boolean mining, boolean down) {
        if (failure != null) return true;
        if (phase == Phase.IDLE) {
            // Not on the way up: the last block of the bag may be what gets him out.
            if (down && reclose(level, planCells)) return true;
            if (mining && judgeOpen(level, planCells)) return true;
            if (dig.broken == seenBroken) return false;
            seenBroken = dig.broken;
            return mining && dig.lastBroken != null && detect(level, planCells, dig.lastBroken);
        }
        calm();
        meanwhile.addAll(planCells);
        return switch (phase) {
            case WAIT -> waiting(level, planCells);
            case EXPLORE -> explore(level);
            case BACK -> back();
            case STOCK -> stocking(level);
            case IDLE, SEAL -> seal(level, planCells);
        };
    }

    /** A cell of the advance that is open when the advance starts (an interrupted one) is judged like a broken one. */
    private boolean judgeOpen(ServerLevel level, List<BlockPos> planCells) {
        if (planCells != scanned) { scanned = planCells; scanFrom = 0; }
        while (scanFrom < planCells.size()) {
            BlockPos cell = planCells.get(scanFrom++);
            if (level.isLoaded(cell) && CompanionShaftPlan.open(level, cell) && detect(level, planCells, cell)) return true;
        }
        return false;
    }

    /** The cell {@code at} is open and may open onto air that is not his mine: judge it. */
    private boolean detect(ServerLevel level, List<BlockPos> planCells, BlockPos at) {
        sealed.remove(at);
        wide.remove(at);
        w.mine.unsealed(at);
        Set<BlockPos> mine = dig.mineAir(planCells);
        mine.add(at);
        // The stairs a restart forgot are his own air, no cave; the plugs still go only where the mine of the record touches the cave.
        Set<BlockPos> own = new HashSet<>(mine);
        own.addAll(w.mine.dug());
        List<BlockPos> mouth = new ArrayList<>();
        for (Direction side : Direction.values()) {
            BlockPos next = at.relative(side);
            if (!own.contains(next) && level.isLoaded(next) && CompanionShaftPlan.open(level, next)) mouth.add(next);
        }
        if (mouth.isEmpty()) return false;
        CompanionCaveSense.Cave found = CompanionCaveSense.fill(level, at, mouth, own);
        if (found.surface() && outside(at)) return false;
        cave = found.surface() ? belowTheOutside(found) : found;
        touch = mine;
        stocked = resealing = false;
        CompanionCaveSense.Facts facts = CompanionCaveSense.sense(w, level, cave, false);
        // With no block to plug with every cave is very dangerous: stone is cut from the wall first, and the cave judged with it in the bag.
        if (facts.seals() == 0) { stocked = true; phase = Phase.STOCK; return true; }
        judged(facts);
        return true;
    }

    /** A breach he left open before: it is only plugged, not looked over again. */
    private boolean known(List<BlockPos> mouth) { return w.mine.breaches.cells().containsAll(mouth); }

    /**
     * Air open to the sky is the outside only by his entrance: deeper down a ravine or a hall open above is a cave like any other, its side
     * plugged and never entered (Oleg 05.12; seed 20261031: the stairs cut into such a ravine, left unplugged, and the zombies and creepers
     * of its floor killed him there).
     */
    private boolean outside(BlockPos at) {
        // The stairs' own top: a restart on open ground (a slope below the first entrance) begins new stairs there, under the ground the surface one is kept.
        BlockPos top = w.mine.buried() || w.mine.entrance() == null ? w.mine.origin() : w.mine.entrance();
        return top == null || at.getY() >= top.getY() - OUTSIDE_DEPTH;
    }

    /** Such a cave without its air by the surface: the outside there, his entrance's among it, is neither plugged nor shunned. */
    private CompanionCaveSense.Cave belowTheOutside(CompanionCaveSense.Cave found) {
        Set<BlockPos> air = new LinkedHashSet<>();
        for (BlockPos cell : found.air()) if (!outside(cell) || found.mouth().contains(cell)) air.add(cell);
        return new CompanionCaveSense.Cave(found.breach(), found.mouth(), air, found.truncated(), found.surface(), found.lava(), found.drop());
    }

    private void judged(CompanionCaveSense.Facts facts) {
        CompanionCaveSense.Danger danger = CompanionCaveSense.judge(cave, facts);
        hostile = facts.hostiles() > 0;
        note("Наткнулся на пещеру (" + CompanionCaveSense.describe(cave, facts) + ").");
        markRetreat(danger, facts, "found");
        // On his way up from the cave before it he only plugs this one.
        phase = danger == CompanionCaveSense.Danger.SAFE && !retreat && !known(cave.mouth()) ? Phase.WAIT : Phase.SEAL;
        idle = 0;
    }

    /** Stone from the rock beside him, while there is any to cut; then the judgement, or the plugs, go on with what he has. */
    private boolean stocking(ServerLevel level) {
        if (stone.getAsBoolean()) return true;
        if (resealing) { phase = Phase.SEAL; idle = 0; }
        else judged(CompanionCaveSense.sense(w, level, cave, false));
        return true;
    }

    /** A safe cave is entered between two advances, never in the middle of one. */
    private boolean waiting(ServerLevel level, List<BlockPos> planCells) {
        if (!planCells.isEmpty()) return false;
        CompanionCaveSense.Facts facts = CompanionCaveSense.sense(w, level, cave, true);
        CompanionCaveSense.Danger now = CompanionCaveSense.judge(cave, facts);
        if (now != CompanionCaveSense.Danger.SAFE) { markRetreat(now, facts, "waiting"); sealing(); return true; }
        home = owner.blockPosition();
        until = level.getGameTime() + EXPLORE_TICKS;
        visited.clear();
        unreachable.clear();
        visited.add(cave.breach());
        taken = settle = 0;
        BlockPos breach = cave.breach();
        ore.limit(pos -> pos.distSqr(breach) <= EXPLORE_RANGE * EXPLORE_RANGE);
        phase = Phase.EXPLORE;
        return true;
    }

    private boolean explore(ServerLevel level) {
        if (pit != null) { plug(); return true; }
        long now = level.getGameTime();
        if (enough.getAsBoolean() || now >= until) return leave("");
        CompanionCaveSense.Facts watched = now % WATCH_EVERY == 0 ? CompanionCaveSense.sense(w, level, cave, true) : null;
        CompanionCaveSense.Danger watch = watched == null ? CompanionCaveSense.Danger.SAFE : CompanionCaveSense.judge(cave, watched);
        if (watch != CompanionCaveSense.Danger.SAFE) {
            markRetreat(watch, watched, "explore");
            return leave("В пещере стало опасно, вернулся.");
        }
        if (settle > 0) { settle--; return true; }
        if (ore.busy() || now % LOOK_EVERY == 0) {
            switch (ore.step(level, CompanionExpeditionOre.Mode.SIGHT)) {
                case WORKING -> { return true; }
                case DONE -> { if (ore.tookDiamond) taken++; work++; settle = SETTLE; pit = dig.lastBroken; tries = 0; return true; }
                case FULL -> { return leave(CompanionExpeditionDig.BAG_FULL); }
                case NONE -> { }
            }
        }
        if (waypoint == null) {
            waypoint = nextWaypoint(level);
            if (waypoint == null) return leave("");
        }
        switch (w.route.legs(waypoint, ARRIVED)) {
            case WALKING -> {
                if (goesRound()) {
                    w.route.legsEnd(false);
                    w.route.stop();
                    visited.add(waypoint);
                    waypoint = null;
                }
            }
            case NEAR -> { visited.add(waypoint); waypoint = null; work++; }
            case FAILED -> { unreachable.add(waypoint); waypoint = null; }
        }
        return true;
    }

    /** The way to the place leaves the cave: seen through a slit, it is reached round by his stairs and the surface, which is no look about the cave. */
    private boolean goesRound() {
        Path path = owner.getNavigation().getPath();
        if (path == null) return false;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            if (path.getNodePos(i).distSqr(cave.breach()) > CompanionCaveSense.RADIUS * CompanionCaveSense.RADIUS) return true;
        }
        return false;
    }

    /** The hole an ore left is filled at once, so that no pit is left in the cave floor; if it cannot be, it stays. */
    private void plug() {
        CompanionSeal.Result result = CompanionSeal.place(owner, pit);
        if (result == CompanionSeal.Result.PLACED) work++;
        if (result == CompanionSeal.Result.OCCUPIED && owner.getBoundingBox().intersects(new AABB(pit))) stepOut();
        if (result != CompanionSeal.Result.PLACED && result != CompanionSeal.Result.NO_BLOCK && ++tries < PIT_TRIES) return;
        pit = null;
    }

    /** He picked the ore up by stepping into its hole: out of it again, so that it can be filled. */
    private void stepOut() {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos out = pit.above().relative(side);
            if (!CompanionMiningNavigation.standable(owner, out)) continue;
            dig.walkTo(out);
            return;
        }
    }

    /**
     * The nearest place in range not yet looked from, which he can walk back up from. Never deeper than a safe drop below his tunnel: the
     * cave is looked over from its own level, as its drop at the breach is judged (run tbr4 of 314159/void-4: a place thirteen blocks down
     * took him over a fall into the water of a cave full of creepers, dead there).
     */
    BlockPos nextWaypoint(ServerLevel level) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        // The cells of a floor with no way up, by one walk over it: not a walk of the whole floor from each of its cells.
        Set<BlockPos> dead = new HashSet<>();
        for (BlockPos cell : cave.air()) {
            double distance = owner.distanceToSqr(Vec3.atBottomCenterOf(cell));
            if (distance >= bestDistance || cell.distSqr(cave.breach()) > EXPLORE_RANGE * EXPLORE_RANGE || unreachable.contains(cell)) continue;
            if (cell.getY() < home.getY() - CompanionCaveSense.DROP_DANGEROUS) continue;
            if (!CompanionMiningNavigation.standable(owner, cell) || seen(cell)) continue;
            if (dead.contains(cell) || !CompanionMiningNavigation.walksBackUp(owner, cell, home.getY(), dead)) { unreachable.add(cell); continue; }
            best = cell;
            bestDistance = distance;
        }
        return best;
    }

    private boolean seen(BlockPos cell) {
        for (BlockPos place : visited) if (place.distSqr(cell) < SPACING * SPACING) return true;
        return false;
    }

    private boolean leave(String why) {
        ore.limit(pos -> true);
        waypoint = null;
        note((taken > 0 ? "Взял в пещере алмазов: " + taken + ". " : "Алмазов в пещере не взял. ") + why);
        phase = Phase.BACK;
        return true;
    }

    private boolean back() {
        switch (w.route.legs(home, ARRIVED)) {
            case WALKING -> { }
            case NEAR -> {
                // The legs end within two blocks of home, which can still be the first cell of the cave: the last steps are his own, round a
                // corner when the straight push meets rock (most returns that failed in the series stopped here, two blocks from home).
                if (!onCaveSide((ServerLevel) owner.level())) sealing();
                else if (dig.reach(home)) sealing();
                else if (dig.walkStuck()) failure = "Не смог вернуться из пещеры в свой тоннель.";
            }
            case FAILED -> failure = "Не смог вернуться из пещеры в свой тоннель.";
        }
        return true;
    }

    /** A shut cell (a fence post of a shaft the cave opened into) is no cell of the mine: he stands beside it, on the cave side of his stairs. */
    private boolean onCaveSide(ServerLevel level) {
        BlockPos here = owner.blockPosition();
        return cave.air().contains(here) || !CompanionShaftPlan.open(level, here);
    }

    private void sealing() {
        phase = Phase.SEAL;
        idle = 0;
    }

    /** Plugs the cave air that touches his mine, nearest first; false once nothing is left to do, or while the advance has to open the way to it. */
    private boolean seal(ServerLevel level, List<BlockPos> planCells) {
        touch.addAll(planCells);
        // The cave behind a cell that will not be dug any more is shut off by that very cell: no hole of his (it was told as one left open).
        if (planCells.isEmpty() || late) touch.removeIf(cell -> !CompanionShaftPlan.open(level, cell));
        List<BlockPos> open = openTouching(level);
        if (open.isEmpty()) return another(level, planCells) || finish("Пролом заделал.");
        if (++idle > SEAL_PATIENCE) {
            dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "cave_left_open", "entity", owner.getUUID(), "feet", owner.position(), "cells", open.stream().limit(NOTES).map(BlockPos::toShortString).toList(),
                    "open", open.size(), "stand", String.valueOf(CompanionExpeditionStand.standFor(owner, level, touch, cave.air(), open.get(0))), "advance", planCells.size(), "seals", CompanionSeal.available(owner));
            return finish("Пролом заделать до конца не вышло.");
        }
        if (onCaveSide(level)) return stepBack(level, open.get(0));
        if (sealLavaBehind(level, open)) return true;
        boolean occupied = false;
        for (BlockPos cell : open) {
            if (!CompanionSeal.replaceable(level, cell)) {
                // A thing in the way of the plug (a rail, a web, a torch) is broken by hand, and only from where the plug itself could be laid.
                if (!CompanionSeal.reachable(owner, cell)) continue;
                // Patience back for the first thing in a cell only: one that keeps coming back (his own path torch, ticket 125) held the plug off for ever.
                if (w.breaking.tick(level, cell)) { level.destroyBlock(cell, true, owner); w.breaking.reset(); if (cleared.add(cell.immutable())) idle = 0; }
                return true;
            }
            switch (CompanionSeal.place(owner, cell)) {
                case PLACED -> { keepPlug(cell); work++; idle = 0; return true; }
                case NO_BLOCK -> {
                    if (stocked) return finish("Пролом заделать нечем.");
                    stocked = resealing = true;
                    phase = Phase.STOCK;
                    return true;
                }
                case OCCUPIED -> occupied |= !owner.getBoundingBox().intersects(new AABB(cell)) && hostileIn(level, cell);
                case OUT_OF_REACH -> { }
            }
        }
        if (occupied) { plugBreach(level, planCells); return true; }
        BlockPos stand = CompanionExpeditionStand.standFor(owner, level, touch, cave.air(), open.get(0));
        if (stand == null) return hostile && plugBreach(level, planCells) || planCells.isEmpty();
        // The normal arrival tolerance leaves him anywhere in the cell, his shoulder in the plug or the hole hidden by the wall: on to the very spot.
        Vec3 spot = stand.equals(owner.blockPosition()) ? CompanionExpeditionStand.spot(level, stand, open.get(0)) : null;
        if (spot != null) owner.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, 1);
        else if (!dig.reach(stand) && dig.walkStuck()) idle = SEAL_PATIENCE;
        return true;
    }

    /** A lava source by a hole, in sight now, is plugged before the hole: the plug would hide it for good, right beside the next step. */
    private boolean sealLavaBehind(ServerLevel level, List<BlockPos> open) {
        // The holes come first when a mob may come through them or the blocks are only enough for them.
        if (hostile || CompanionSeal.available(owner) <= open.size()) return false;
        for (BlockPos cell : open) {
            for (BlockPos near : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))) {
                if (!level.getFluidState(near).is(FluidTags.LAVA) || !level.getFluidState(near).isSource() || !CompanionSeal.place(owner, near).placed()) continue;
                w.mine.sealed(near.immutable());
                work++;
                idle = 0;
                return true;
            }
        }
        return false;
    }

    /**
     * The cave side cannot be plugged now: out of sight past the half-opened advance (only the feet cell is broken) of a cave with mobs,
     * or a mob stands in it. The block goes back into the hole on his side at once, instead of opening the rest of the breach or waiting while what lives
     * there comes for him.
     */
    private boolean plugBreach(ServerLevel level, List<BlockPos> planCells) {
        for (BlockPos cell : planCells) {
            if (!CompanionShaftPlan.open(level, cell) || !facesCave(level, cell)) continue;
            if (!CompanionSeal.replaceable(level, cell) || !CompanionSeal.plug(owner, cell).placed()) continue;
            keepPlug(cell);
            work++;
            idle = 0;
            plugged = cell;
            return true;
        }
        return false;
    }

    /** Only what attacks is a reason to plug his own cell: a pig or a bat in the way walks off. */
    private static boolean hostileIn(ServerLevel level, BlockPos cell) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(cell), e -> e instanceof Enemy && e.isAlive()).isEmpty();
    }

    private boolean facesCave(ServerLevel level, BlockPos cell) {
        for (Direction side : Direction.values()) {
            BlockPos next = cell.relative(side);
            if (cave.air().contains(next) && CompanionShaftPlan.open(level, next)) return true;
        }
        return false;
    }

    /** The plug is never laid with him on the cave side: first back to a cell of his mine. */
    private boolean stepBack(ServerLevel level, BlockPos target) {
        BlockPos stand = CompanionExpeditionStand.standFor(owner, level, touch, cave.air(), target);
        if (stand != null && !dig.reach(stand)) idle = dig.walkStuck() ? SEAL_PATIENCE : idle;
        return true;
    }

    /**
     * A cell opened while he dealt with this cave was never judged (ticket 264: two caves at one step, one plugged and called done): each
     * open one is judged now, from where he stands, before the plugs are called done.
     */
    private boolean another(ServerLevel level, List<BlockPos> planCells) {
        List<BlockPos> advance = new ArrayList<>(planCells);
        for (BlockPos cell : meanwhile) if (level.isLoaded(cell) && CompanionShaftPlan.open(level, cell)) advance.add(cell);
        for (var cells = meanwhile.iterator(); cells.hasNext();) {
            BlockPos cell = cells.next();
            cells.remove();
            if (level.isLoaded(cell) && CompanionShaftPlan.open(level, cell) && detect(level, advance, cell)) return true;
        }
        return false;
    }

    private boolean finish(String text) {
        if (text.startsWith("Пролом заделать")) keepOpen();
        meanwhile.clear();
        // A breach left open is told however many notes there are already.
        if (!text.startsWith("Пролом заделать")) note(text);
        else if (!notes.contains(text)) notes.add(text);
        phase = Phase.IDLE;
        cave = null;
        waypoint = null;
        stocked = resealing = false;
        seenBroken = dig.broken;
        return false;
    }

    /**
     * The cave cells open onto his mine: of the cave being dealt with, and of the air the steps under way opened onto and he has not judged yet
     * (ticket 289: a second cave of the same step).
     */
    private Set<BlockPos> left() {
        Set<BlockPos> found = new LinkedHashSet<>();
        if (phase == Phase.IDLE || cave == null || !(owner.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return found;
        for (BlockPos hole : openTouching(level)) {
            for (Direction side : Direction.values()) {
                BlockPos next = hole.relative(side);
                if (touch.contains(next) && !sealed.contains(next) && level.isLoaded(next) && CompanionShaftPlan.open(level, next)) found.add(hole);
            }
        }
        Set<BlockPos> own = dig.mineAir(List.of());
        own.addAll(w.mine.dug());
        own.addAll(meanwhile);
        for (BlockPos cell : meanwhile) {
            if (!level.isLoaded(cell) || !CompanionShaftPlan.open(level, cell) || outside(cell)) continue;
            for (Direction side : Direction.values()) {
                BlockPos next = cell.relative(side);
                if (!own.contains(next) && !cave.air().contains(next) && level.isLoaded(next) && CompanionShaftPlan.open(level, next)) found.add(next);
            }
        }
        return found;
    }

    private void keepOpen() { given.addAll(left()); }

    /**
     * Puts the cells open now into the mine's record: at the end of the order and at a save. A cave that drove him up is left out,
     * for want of a block too.
     */
    void remember() {
        if (!(owner.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        Set<BlockPos> open = left();
        open.addAll(given);
        if (open.isEmpty()) return;
        open.removeAll(fled);
        open.removeAll(CompanionMineBreaches.own(w.mine));
        for (BlockPos hole : open) if (level.isLoaded(hole) && CompanionShaftPlan.open(level, hole)) w.mine.breaches.add(hole);
    }

    /**
     * The mine is about to start again at {@code at}. Off his own air that may be inside the very cave: the side of an old breach the
     * mine is on is then unknown, and a plug could shut his way to the old stairs or to the new ones, so the breaches are forgotten.
     */
    void restarting(BlockPos at) {
        own = null;
        if (CompanionMineBreaches.own(w.mine).contains(at)) return;
        given.clear();
        w.mine.breaches.clear();
    }

    /**
     * The breaches of earlier orders: one within three blocks is plugged in passing, before it could be judged and looked over as a new
     * cave. He does not walk to one, so one out of reach just stays in the record. Only from a cell of his own mine: from the cave side
     * the plug would shut him off from it. With no block, stone is cut where he stands, once for a breach. True while this tick is its.
     */
    private boolean reclose(ServerLevel level, List<BlockPos> planCells) {
        if (level.dimension() != Level.OVERWORLD) return false;
        if (quarry != null) {
            if (stone.getAsBoolean()) return true;
            quarry = null;
            seenBroken = dig.broken;
        }
        for (BlockPos hole : List.copyOf(w.mine.breaches.cells())) {
            if (!level.isLoaded(hole)) continue;
            // Something solid stands there now, his or the player's.
            if (!level.getBlockState(hole).getCollisionShape(level, hole).isEmpty()) { w.mine.breaches.remove(hole); continue; }
            if (hole.distSqr(owner.blockPosition()) > RECLOSE_SQR) continue;
            long now = level.getGameTime();
            if (own == null || now - ownAt >= WATCH_EVERY) { own = CompanionMineBreaches.own(w.mine); ownAt = now; }
            // His stairs or a tunnel took the cell over: no breach any more.
            if (own.contains(hole)) { w.mine.breaches.remove(hole); continue; }
            if (!own.contains(owner.blockPosition()) || planCells.contains(hole)) continue;
            // A thing in the hole itself (a torch, a web) is broken first, as seal() does; once, one that comes back is left.
            if (!CompanionSeal.replaceable(level, hole)) {
                if (cleared.contains(hole) || !CompanionSeal.reachable(owner, hole)) continue;
                if (w.breaking.tick(level, hole)) { level.destroyBlock(hole, true, owner); w.breaking.reset(); cleared.add(hole); }
                return true;
            }
            // Lava behind it goes first, the hole at the next tick.
            if (sealLavaBehind(level, List.of(hole))) continue;
            CompanionSeal.Result result = CompanionSeal.plug(owner, hole);
            if (result == CompanionSeal.Result.NO_BLOCK && quarried.add(hole)) { quarry = hole; return true; }
            if (!result.placed()) continue;
            w.mine.sealed(hole);
            w.mine.breaches.remove(hole);
            sealed.add(hole);
            work++;
        }
        return false;
    }

    /** Open cells of the cave beside the mine (or beside the advance under way), nearest first. */
    private List<BlockPos> openTouching(ServerLevel level) {
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos cell : cave.air()) {
            if (!level.isLoaded(cell) || !CompanionShaftPlan.open(level, cell)) continue;
            for (Direction side : Direction.values()) {
                BlockPos next = cell.relative(side);
                if (touch.contains(next) && !sealed.contains(next)) { cells.add(cell); break; }
            }
        }
        cells.sort((a, b) -> Double.compare(owner.distanceToSqr(Vec3.atCenterOf(a)), owner.distanceToSqr(Vec3.atCenterOf(b))));
        return cells;
    }

    /** A creeper is struck only when the guard lets him (see {@link CompanionCreeperGuard#fights}), and a chase does not lead him into the cave. */
    private void calm() {
        LivingEntity target = owner.getTarget();
        if (target instanceof Creeper && !owner.creeperGuard.fights() || shuns(target)) owner.setTarget(null);
    }

    /** A target standing in the cave while he is not exploring it: the melee goal runs ahead of the work, so it must not follow it in. */
    private boolean guards(LivingEntity target) {
        return target != null && phase != Phase.IDLE && phase != Phase.EXPLORE && cave != null && cave.air().contains(target.blockPosition());
    }

    /**
     * No fight now: the target is in the cave and out of reach (in reach, he strikes it where he stands, see {@link #guards}), or he is
     * himself on the cave side while the plug is yet to be laid, and the way back to his mine comes first. Never a mob within three blocks
     * of him: it is on him already, and walking away from it, or laying a plug, is a blow in the back.
     */
    boolean shuns(LivingEntity target) {
        if (target == null || owner.distanceToSqr(target) <= CONTACT_SQR) return false;
        boolean outside = (phase == Phase.SEAL || phase == Phase.BACK) && cave != null && cave.air().contains(owner.blockPosition());
        return outside || guards(target) && !owner.isWithinMeleeAttackRange(target);
    }

    private void note(String text) {
        String line = text.strip();
        if (!line.isEmpty() && notes.size() < NOTES) notes.add(line);
    }
}
