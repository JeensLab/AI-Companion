package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A staircase cut up through the rock towards the entrance on the surface when the record's way up is gone (a restart under the ground
 * whose cells above lie across rock, water or a cave): what a player does with a pickaxe and a lost mine. One step is a cell ahead and one
 * higher: the cell over his head, the step and the cell over it come out, a floor is laid under the step where there is none, liquid
 * beside it is sealed first, and he steps up. At the goal's height the steps go level towards it, and the goal's cell is the arrival. With
 * every step up shut (water over the rock on each side: the pocket of an aquifer, runs descent and void of seed 7) the step is level,
 * never straight back, as a player tunnels out from under a lake before he cuts up. A side that cannot be opened is not tried from the
 * same stand again.
 */
final class CompanionExpeditionStairsUp {
    enum Result { WORKING, ARRIVED, STUCK, NO_TOOL }

    private static final int MAX_STEPS = 256, STEP_PATIENCE = 20 * 40, MAX_SEALS = 32, MAX_STUCK = 6, MAX_BACK = 16, BOB = 2;
    /**
     * A step is shut when a block of a player's making lies this close to a cell it cuts (a box): a staircase never comes up in a house or a dugout through
     * its plain floor or roof. Three, because a hut of seven by seven outside, the commonest small build, has no floor cell farther than three from one of
     * its walls; more would shut off every pit beside a base, less would let the stairs come up in a room of five. Torches are no sign: his own path torches look the same.
     */
    private static final int BUILT_NEAR = 3;
    private static final String NO_FLOOR = "в пути наверх нет пола, а блоков, чтобы его настелить, нет";

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    /** Where each step goes into the mine's record of the way up; none for a climb for another goal (to the player), which leaves the record alone and says its own line. */
    private final Consumer<BlockPos> record;
    private final String status;
    /**
     * The stairs of his ways are walked on after it (a short staircase up to his old stairs over a pit): no step cuts the floor of one of their steps or lays
     * a floor into one, not even in the second pass. A staircase to the surface leaves them behind, and its way out from under a lake may run under the
     * entrance of the pit.
     */
    private final boolean keepsStairs;
    private final Set<Long> refused = new HashSet<>();
    /** Of those, the sides shut at this stand by an ore the full bag has no cell for. */
    private final Set<Long> ores = new HashSet<>();
    private boolean leavingOre;
    /** Cells no step touches: the blocks a player stands on (a climb to him must not dig out his floor). */
    private Set<BlockPos> kept = Set.of();
    /** The stands this climb has stood on: a level step back onto one goes round a chamber with no way out, not up (a pit in bedrock). */
    private final Set<BlockPos> stood = new HashSet<>();
    /** The steps taken, the last one on top: out of a dead end he goes back down them. */
    private final ArrayDeque<Step> trail = new ArrayDeque<>();
    private record Step(BlockPos from, Direction dir) { }
    /** The stand he goes back to out of a dead end. */
    private BlockPos back;
    private int backs;
    private BlockPos goal, from, to;
    private Direction dir;
    private List<BlockPos> cells = List.of();
    private int index, steps, stepTicks, seals, stuck;
    private boolean moved;
    private CompanionExpeditionFloor laying;
    /** The rule that closed each side at the stand he is planning from, for the diagnostics when none is left. */
    private final Map<String, String> shutBy = new LinkedHashMap<>();
    /** A side was left for want of a block to lay its floor, at the stand he is planning from: said as the reason if no side is left. */
    private boolean noFloor;
    /** A side was left because its floor would cork his old stairs; and, with no other side left, such a floor is laid after all. */
    private boolean corked, corks;
    private String why = "";

    CompanionExpeditionStairsUp(CompanionWork w, CompanionExpeditionDig dig) { this(w, dig, true, null); }

    CompanionExpeditionStairsUp(CompanionWork w, CompanionExpeditionDig dig, boolean recordsWay, String status) {
        this(w, dig, recordsWay ? cell -> w.mine.wayCut(cell) : null, status, false);
    }

    CompanionExpeditionStairsUp(CompanionWork w, CompanionExpeditionDig dig, Consumer<BlockPos> record, String status, boolean keepsStairs) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
        this.record = record;
        this.status = status;
        this.keepsStairs = keepsStairs;
    }

    void begin(BlockPos goal) {
        reset();
        this.goal = goal;
    }

    /** A goal that moves with him (the lip of the pit he stands in now): the stairs keep what they have done. */
    void aim(BlockPos goal) { this.goal = goal; }

    /** The cells that stay as they are, taken again at every tick. */
    void keep(Set<BlockPos> cells) { kept = cells; }

    int steps() { return steps; }

    String why() { return why; }

    Result tick(ServerLevel level) {
        if (back != null) {
            if (!dig.reach(back) && !dig.walkStuck()) return Result.WORKING;
            back = null;
            dig.forget();
        }
        if (to == null) {
            BlockPos here = stand(level);
            // Level or higher than the goal and next to it on the ground: the height is no part of the distance (a goal below him is reached from above).
            if (here.getY() >= goal.getY() && Math.abs(here.getX() - goal.getX()) + Math.abs(here.getZ() - goal.getZ()) <= 1) return Result.ARRIVED;
            if (!plan(level, here)) return leaveOre() || goBack() ? Result.WORKING : Result.STUCK;
            // A seal placed this tick is no step: the side is looked at again next tick.
            if (to == null) return Result.WORKING;
        }
        if (++stepTicks > STEP_PATIENCE) return giveUp(level, "patience");
        if (!moved) {
            if (index < cells.size()) return open(level);
            if (laying != null) {
                switch (dig.lay(laying)) {
                    case LAID -> laying = null;
                    case NO_BLOCK -> { noFloor = true; return giveUp(level, "no floor block"); }
                    case FAILED -> { return giveUp(level, "floor"); }
                    case WORKING, PLACED -> { return Result.WORKING; }
                }
            }
            if (!dig.reach(to)) return dig.walkStuck() ? giveUp(level, "walk") : Result.WORKING;
            moved = true;
        }
        dig.flush();
        if (record != null) record.accept(to);
        stood.add(from);
        stood.add(to);
        trail.addLast(new Step(from, dir));
        steps++;
        stuck = 0;
        leavingOre = false;
        ores.clear();
        owner.workStatus(status != null ? status : "Своей лестницы наверх нет, прокапываю новую: ступень " + steps + ", ноги на высоте " + to.getY() + ".");
        to = null;
        return steps >= MAX_STEPS ? stop("лестница наверх вышла слишком длинной") : Result.WORKING;
    }

    /** The next step, a cell up while below the goal and level at its height or when every step up is shut: towards the goal where the rock allows, else along the last direction, else any side left; false when every side is shut. */
    private boolean plan(ServerLevel level, BlockPos here) {
        boolean up = here.getY() < goal.getY();
        noFloor = false;
        shutBy.clear();
        corks = corked = false;
        if (step(level, here, up, false) || up && step(level, here, false, true)) return true;
        corks = corked;
        if (corks && (step(level, here, up, false) || up && step(level, here, false, true))) return true;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "stairs_up_shut", "entity", owner.getUUID(), "from", here, "goal", goal, "sides", shutBy);
        why = closed();
        return false;
    }

    /**
     * No side is left at this stand (the wall of a cave, bedrock): a step back, and another way from there, as a player digs. Want of a floor block is
     * another matter: every way needs one, and the climb says so.
     */
    private boolean goBack() {
        if (keepsStairs || noFloor || trail.isEmpty() || backs >= MAX_BACK) return false;
        Step last = trail.removeLast();
        refused.add(key(last.from(), last.dir()));
        back = last.from();
        dir = null;
        backs++;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "stairs_up_back", "entity", owner.getUUID(), "to", back, "direction", last.dir(), "backs", backs);
        owner.workStatus("Тупик. Вернусь на ступень и прокопаю в другую сторону.");
        return true;
    }

    private boolean step(ServerLevel level, BlockPos here, boolean up, boolean sideways) {
        CompanionShaftPlan.Avoid own = w.mine.avoid();
        Set<BlockPos> waded = waded(level, here);
        Set<BlockPos> shut = new HashSet<>(own.forbidden());
        shut.addAll(kept);
        Predicate<BlockPos> built = CompanionShaftPlan.nearBuilt(level, here.offset(-1, 0, -1), here.offset(1, 3, 1), BUILT_NEAR, owner::placedByMe);
        for (Set<BlockPos> forbidden : List.of(shut, kept)) {
            if (corked && !corks && forbidden != shut) break;
            CompanionShaftPlan.Avoid avoid = new CompanionShaftPlan.Avoid(forbidden, own.refused(), built, waded);
            for (Direction d : order(here)) {
                String side = d.getName() + (up ? "_up" : "_level");
                if (refused.contains(key(here, d))) { shutBy.put(side, "given_up_here"); continue; }
                if (sideways && dir != null && d == dir.getOpposite()) { shutBy.put(side, "back"); continue; }
                BlockPos step = up ? here.relative(d).above() : here.relative(d);
                if (!up && stood.contains(step)) { shutBy.put(side, "stood"); continue; }
                List<BlockPos> column = up ? List.of(here.above(2), step, step.above()) : List.of(step, step.above());
                // The floor of a step of his stairs, or a step over one of them (its floor would be laid into it): see keepsStairs.
                if (keepsStairs && (column.stream().anyMatch(w.mine::carriesStand) || w.mine.carriesStand(step.below(2)))) { shutBy.put(side, "own_stairs"); continue; }
                // To the surface too, another side comes first: a floor laid into the feet or the head of an old step corks the stairs, and no walk up them
                // breaks his own block (run 0101b: two minutes shut in under it). Only with every other side shut, up and level, is it laid there (plan).
                if (!corks && (w.mine.carriesStand(step.below(2)) || w.mine.carriesStand(step.below(3)))) { corked = true; shutBy.put(side, "own_stairs"); continue; }
                CompanionShaftPlan.Hazard hazard = CompanionShaftPlan.assess(level, here, column, List.of(step.below()), w.mine.seals(), avoid, true);
                switch (hazard.kind()) {
                    case BLOCKED -> { shutBy.put(side, hazard.rule().equals("shunned") ? "built_near" : hazard.rule()); continue; }
                    case SEAL -> {
                        // The liquid is sealed from where he stands, and the side looked at again next tick.
                        if (seals >= MAX_SEALS) { shutBy.put(side, "seals_spent"); continue; }
                        CompanionSeal.Result placed = CompanionSeal.place(owner, hazard.cell());
                        if (placed.placed()) { w.mine.sealed(hazard.cell()); seals++; return true; }
                        if (placed == CompanionSeal.Result.NO_BLOCK) { stop("жидкость на пути наверх надо заделать, а блоков для этого в сумке нет"); return false; }
                        refused.add(key(here, d));
                        shutBy.put(side, "seal_failed");
                        continue;
                    }
                    case FLOOR -> {
                        // A floor fills a gap of one block over a block that bears it (a sturdy top: not air, not water or lava), never a bridge.
                        BlockPos under = hazard.cell().below();
                        if (!level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)) { shutBy.put(side, "floor_on_nothing"); continue; }
                        // With no block to lay, the side that needs none comes first (the rock cut at a wall is the floor blocks of the next steps).
                        if (CompanionSeal.available(owner) == 0) { noFloor = true; shutBy.put(side, "no_floor_block"); continue; }
                        laying = new CompanionExpeditionFloor(hazard.cell());
                    }
                    case OK -> laying = null;
                }
                from = here;
                to = step;
                dir = d;
                cells = column;
                index = 0;
                stepTicks = 0;
                moved = false;
                return true;
            }
        }
        return false;
    }

    /**
     * The cell the step is cut from: bobbing under the top of water (the cell over his feet is water too), the top water cell of his column
     * (no more than {@link #BOB} over his feet). Seed 7, a lake in a pit: bobbing a hair under its top, the cell under it was taken (or the floor
     * of a shallow pool, the first one with firm ground under it), every side of it was water, and the way up was «закрыт» until a higher bob.
     * With his feet in the top water cell the cell is found as on land: a bank beside him is the better stand (the same lake, run water of seed 7).
     */
    private BlockPos stand(ServerLevel level) {
        BlockPos feet = owner.blockPosition();
        if (!level.getFluidState(feet).is(FluidTags.WATER) || !level.getFluidState(feet.above()).is(FluidTags.WATER)) return CompanionExpeditionRecord.standingCell(level, owner);
        for (int up = 0; up < BOB && level.getFluidState(feet.above()).is(FluidTags.WATER); up++) feet = feet.above();
        return level.getFluidState(feet.above()).is(FluidTags.WATER) ? CompanionExpeditionRecord.standingCell(level, owner) : feet;
    }

    /** The water of his own stand, feet or head: he wades in it, as a player climbs out of a pool, and no block can go where he is. Lava is no wade. */
    private static Set<BlockPos> waded(ServerLevel level, BlockPos stand) {
        Set<BlockPos> cells = new HashSet<>(2);
        for (BlockPos cell : List.of(stand, stand.above())) if (level.getFluidState(cell).is(FluidTags.WATER)) cells.add(cell);
        return cells;
    }

    /** The cell is shut by something other than water: the same look with the water round it left out, lava still shuts it. */
    private boolean shutByBlock(ServerLevel level, BlockPos cell) {
        Set<BlockPos> liquid = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))) if (level.getFluidState(pos).is(FluidTags.WATER)) liquid.add(pos.immutable());
        CompanionShaftPlan.Avoid dry = new CompanionShaftPlan.Avoid(Set.of(), (stand, d) -> false, c -> false, liquid);
        return CompanionShaftPlan.classify(level, from, cell, w.mine.seals(), dry, laying == null ? null : laying.cell).kind() == CompanionShaftPlan.Kind.BLOCKED;
    }

    private List<Direction> order(BlockPos here) {
        int dx = goal.getX() - here.getX(), dz = goal.getZ() - here.getZ();
        List<Direction> order = new ArrayList<>(4);
        if (Math.abs(dx) >= Math.abs(dz) && dx != 0) order.add(dx > 0 ? Direction.EAST : Direction.WEST);
        else if (dz != 0) order.add(dz > 0 ? Direction.SOUTH : Direction.NORTH);
        if (dir != null && !order.contains(dir)) order.add(dir);
        for (Direction d : Direction.Plane.HORIZONTAL) if (!order.contains(d)) order.add(d);
        // The short staircase winds: with the side toward its goal shut (his old stairs straight over the pit), the side that keeps nearest to the goal
        // comes next, not the run on away from it, which came back over his own steps and laid its floors into them.
        if (keepsStairs) order.sort(java.util.Comparator.comparingDouble(d -> here.relative(d).atY(goal.getY()).distSqr(goal)));
        return order;
    }

    private Result open(ServerLevel level) {
        if (!dig.reach(from)) return dig.walkStuck() ? giveUp(level, "walk") : Result.WORKING;
        BlockPos cell = cells.get(index);
        // The cell was free when the step was planned: a player who has walked onto it since keeps his floor, and this side is given up.
        if (kept.contains(cell)) return giveUp(level, "protected");
        CompanionShaftPlan.Avoid wading = new CompanionShaftPlan.Avoid(Set.of(), (stand, d) -> false, c -> false, waded(level, from));
        CompanionShaftPlan.Hazard flowed = CompanionShaftPlan.classify(level, from, cell, w.mine.seals(), wading, laying == null ? null : laying.cell);
        // A block put into the cell by a player since it was planned (a chest, planks) shuts this side; in his mine water he cannot seal is for the wading, not a block (a climb to the player gives the side up either way).
        if (flowed.kind() == CompanionShaftPlan.Kind.BLOCKED && (!w.expedition.active() || shutByBlock(level, cell))) return giveUp(level, "blocked");
        if (flowed.kind() == CompanionShaftPlan.Kind.SEAL) {
            CompanionSeal.Result placed = CompanionSeal.place(owner, flowed.cell());
            if (placed.placed()) { w.mine.sealed(flowed.cell()); seals++; return Result.WORKING; }
            return placed == CompanionSeal.Result.NO_BLOCK ? stop("жидкость на пути наверх надо заделать, а блоков для этого в сумке нет") : giveUp(level, "seal");
        }
        // Said for this one blow: the same dig takes the ore of the mine, and a diamond there is never left.
        dig.leavesOre = leavingOre;
        CompanionExpeditionDig.Status dug = dig.digUp(level, cell);
        dig.leavesOre = false;
        switch (dug) {
            case DONE -> index++;
            // An ore the pickaxe in the bag cannot take (a diamond with a stone one) shuts that side, not the climb; rock he cannot dig ends it.
            case NO_TOOL -> {
                if (!level.getBlockState(cell).is(net.neoforged.neoforge.common.Tags.Blocks.ORES)) { why = "нечем копать"; return Result.NO_TOOL; }
                return giveUp(level, "no tool for ore");
            }
            // No cell for an ore: round it first, so that it stays for another day; with every side so, through it (leaveOre).
            case FULL -> {
                if (dig.makeRoom(level)) return Result.WORKING;
                ores.add(key(from, dir));
                return giveUp(level, "bag full for ore");
            }
            case STUCK, NO_HAND -> { dig.diagnoseDig(cell); dig.forget(); return giveUp(level, "dig"); }
            case WORKING -> { }
        }
        return Result.WORKING;
    }

    /** The side is not tried from this stand again; too many such sides in a row end the climb. */
    private Result giveUp(ServerLevel level, String what) {
        if (from != null && dir != null) refused.add(key(from, dir));
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "stairs_up_refused", "entity", owner.getUUID(), "from", from, "direction", dir, "what", what, "steps", steps);
        to = null;
        laying = null;
        dig.forget();
        return ++stuck > MAX_STUCK && !leaveOre() ? stop(closed()) : Result.WORKING;
    }

    /** No side is left but those an ore shuts for want of a cell: a full bag ends no climb, he cuts through it and what it drops stays lying, till the next step. */
    private boolean leaveOre() {
        if (ores.isEmpty() || leavingOre) return false;
        leavingOre = true;
        refused.removeAll(ores);
        ores.clear();
        stuck = 0;
        return true;
    }

    private String closed() { return noFloor ? NO_FLOOR : "путь наверх закрыт"; }

    private Result stop(String reason) {
        why = reason;
        to = null;
        return Result.STUCK;
    }

    private static long key(BlockPos stand, Direction d) { return stand.asLong() * 4 + d.get2DDataValue(); }

    void reset() {
        // The stone held back mid-column falls where it was cut: a climb that ends or is begun again leaves none in the record.
        dig.flush();
        kept = Set.of();
        refused.clear();
        ores.clear();
        leavingOre = false;
        stood.clear();
        trail.clear();
        back = null;
        backs = 0;
        goal = from = to = null;
        dir = null;
        cells = List.of();
        index = steps = stepTicks = seals = stuck = 0;
        moved = false;
        laying = null;
        noFloor = false;
        why = "";
    }
}
