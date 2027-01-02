package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A stair down of his own soil — the mirror of the column ({@link CompanionPillar}) for a drop that lies below his feet where no
 * walk reaches it (owner, 3.12: a harvest fell seventy below the island, and the pickup said «ни столба, ни моста»). Each cell
 * of the stair is one below and one aside from the cell he stands on, laid of what he carries; he steps down onto it and lays
 * the next, until his body is level with the drop and touches it. The way back climbs the stair and breaks every cell he leaves
 * behind, its block going straight back into his bag: nothing of his is left hanging in the air under the island.
 *
 * Geometry only: which cells a stair can take — room for the body, a floor to stand on, the world's border — never what the drop
 * is. The material comes in order: what he carries, and a refusal that names how much of it the stair asks.
 */
final class CompanionDescent {
    enum Outcome { WORKING, READY, FAILED }
    /** Ticks between two cells laid, and between two of his own taken back. */
    private static final int LAY_INTERVAL = 2, BREAK_INTERVAL = 4;
    /** Ticks one step may stand without him on it, and the walks one cell may spend. */
    private static final int STEP_TICKS = 80, LEGS = 6;
    /** Ticks the way back may spend before his own stair is left standing (another player may need the ground). */
    private static final int CLEANUP_TICKS = 4000;
    private static final int DROP_WAIT = 60;
    private static final double REACH_SQR = 16.0D;

    /**
     * One step of the stair: the cell he stands in, the cell under it, and whether he must lay that cell there — a floor already
     * in the world is taken as it is.
     */
    private record Step(BlockPos stand, BlockPos block, boolean lay) { }

    private final CompanionEntity owner;
    private BlockPos target;
    private BlockPos home;
    private final List<Step> plan = new ArrayList<>();
    private final List<BlockPos> placed = new ArrayList<>();
    /** What block he set in each own cell: a player's replacement, even of the same kind, is not his to take. */
    private final java.util.Map<BlockPos, net.minecraft.world.level.block.Block> placedBlocks = new java.util.HashMap<>();
    private BlockPos awaitingDrop;
    private int awaitingTicks;
    private int next;
    private int ticks, cooldown, stalledTicks, cleanupTicks, legs;
    private BlockPos walking;
    /** The cell of his stair he is stepping down onto: the walk is not read as «knocked off» halfway there. */
    private BlockPos stepping;
    private boolean recovering;
    /** On cleanup from the top he first walks down the built steps, then climbs and takes them back. */
    private boolean seekBottom;
    private boolean pausedForFight;
    private boolean fightNear;
    private int fightLookedAt = -1, fightWaited;
    private String failureReason = "";

    CompanionDescent(CompanionEntity owner) { this.owner = owner; }

    boolean isActive() { return target != null || !placed.isEmpty(); }
    boolean isRecovering() { return recovering; }
    boolean isFor(BlockPos cell) { return target != null && target.equals(cell); }
    int supportCount() { return placed.size(); }
    String failureReason() { return failureReason; }

    /**
     * One tick toward a drop below him: the stair planned from the cell he stands on, then cell by cell laid and stepped down,
     * until his body touches the drop. FAILED with the real reason — how much soil the stair asks and what he carries, or the
     * cell it cannot step into.
     */
    Outcome tickTowardCell(net.minecraft.world.entity.item.ItemEntity drop) {
        if (!(owner.level() instanceof ServerLevel level)) return Outcome.FAILED;
        BlockPos cell = drop.blockPosition();
        // Cleanup already stands on the stair: the pickup keeps waiting for it instead of giving the drop up.
        if (recovering) return Outcome.WORKING;
        // The stair is a way of his own, so the player's switch holds it as it holds a column and a floor (PATH7, #105).
        if (!owner.buildWay()) return fail("спуск не строю: «Строить себе путь» выключен");

        if (target == null || !cell.equals(target)) {
            // A stair of his own still stands: it comes back before another one is planned, or its cells would be forgotten
            // in the air with nothing to take them down.
            if (!placed.isEmpty()) { requestCleanup(); return Outcome.WORKING; }
            target = cell.immutable();
            plan.clear(); placed.clear(); next = 0; ticks = stalledTicks = 0; cooldown = 0; walking = null; stepping = null;
            if (!planStair(level, cell)) { String why = failureReason; clear(); failureReason = why; return Outcome.FAILED; }
            dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "descent_planned", "entity", owner.getUUID(),
                    "drop", cell.toShortString(), "home", home.toShortString(), "cells", plan.size());
        }
        if (next >= plan.size()) {
            // The stair reaches the drop's level; READY means his own body reaches the item itself, not merely its cell.
            if (owner.loot.touches(owner.position(), drop)) { stalledTicks = 0; return Outcome.READY; }
            // The item lies at the far edge of its cell: lean the last step toward it, bounded, then give up and clean up.
            if (++stalledTicks > 20) return fail("не дотянулся до выпавшего");
            owner.getNavigation().stop();
            owner.getMoveControl().setWantedPosition(drop.getX(), owner.getY(), drop.getZ(), .55D);
            return Outcome.WORKING;
        }
        if (++ticks > STEP_TICKS * (plan.size() + 2)) return fail("не успел спуститься");
        if (ticks % 20 == 0) dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "descent_step", "entity", owner.getUUID(),
                "drop", cell, "next", next, "cells", plan.size(), "placed", placed.size(), "at", owner.blockPosition(), "ground", owner.onGround());
        if (cooldown > 0) { cooldown--; return Outcome.WORKING; }
        if (next >= plan.size()) return fail("спуск пройден, а выпавшее не достаю");
        // A step down under way: he is between two cells of his own stair, and only his landing is looked for.
        if (stepping != null) {
            if (at(stepping)) { next++; stepping = null; stalledTicks = 0; cooldown = LAY_INTERVAL; walking = null; return Outcome.WORKING; }
            // The world may have changed since planning: the landing cell must still be free for his body and have its floor.
            if (!CompanionMiningNavigation.standable(owner, stepping)
                    || level.getBlockState(stepping.below()).getCollisionShape(level, stepping.below()).isEmpty())
                return fail("ступень занята");
            if (owner.distanceToSqr(stepping.getX() + .5D, stepping.getY(), stepping.getZ() + .5D) > 4.0D)
                return walkByRoute(stepping, "не вернулся на свою клетку");
            if (++stalledTicks > STEP_TICKS) return fail("не шагнул вниз");
            owner.getNavigation().stop();
            owner.getMoveControl().setWantedPosition(stepping.getX() + .5D, stepping.getY(), stepping.getZ() + .5D, .55D);
            return Outcome.WORKING;
        }
        Step step = plan.get(next);
        BlockPos from = next == 0 ? home : plan.get(next - 1).stand();
        // A fight or a blow can carry him off the stair: return to its cell by the game's own path, never a straight line.
        if (!at(from)) return walkByRoute(from, "не вернулся на свою клетку");
        stalledTicks = 0;
        walking = null;
        BlockPos stand = step.stand();
        // The world may have changed since planning: a torch or a sign in the floor cell has no collision, but is not ours to
        // replace (the review, 411). Check it before taking soil in hand.
        BlockState floorNow = level.getBlockState(step.block());
        if (floorNow.getCollisionShape(level, step.block()).isEmpty()) {
            if (!floorNow.canBeReplaced()) return fail("место опоры занято: " + floorNow.getBlock().getName().getString());
            owner.getNavigation().stop();
            if (!prepareSoil()) return fail("Не могу взять землю в руку, проверь место в моей сумке");
            ItemStack hand = owner.getMainHandItem();
            BlockState state = ((BlockItem) hand.getItem()).getBlock().defaultBlockState();
            if (!state.canSurvive(level, step.block()) || !level.setBlockAndUpdate(step.block(), state)) return fail("Не удалось поставить опору");
            owner.rememberPlaced(step.block());
            placed.add(step.block().immutable());
            placedBlocks.put(step.block().immutable(), state.getBlock());
            owner.animateAction(1, step.block(), hand);
            hand.shrink(1);
            if (hand.isEmpty()) owner.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            owner.setChanged();
            owner.swing(InteractionHand.MAIN_HAND);
            var sound = state.getSoundType(level, step.block(), owner);
            level.playSound(null, step.block(), sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) * 0.5F, sound.getPitch() * 0.8F);
            level.gameEvent(GameEvent.BLOCK_PLACE, step.block(), GameEvent.Context.of(owner, state));
        }
        // The landing cell can be occupied by now (a player's block): check it before he steps in.
        if (!CompanionMiningNavigation.standable(owner, stand)) return fail("ступень занята");
        // A real step down: the game's move control takes him over the edge; only his own landing ends the step.
        owner.getNavigation().stop();
        owner.workStatus("Спускаюсь к выпавшему.");
        stepping = stand;
        owner.getMoveControl().setWantedPosition(stand.getX() + .5D, stand.getY(), stand.getZ() + .5D, .55D);
        return Outcome.WORKING;
    }

    /**
     * The stair from the cell he stands on to the drop: each step one below and one aside, a floor already there taken as it is,
     * an air cell under it laid with his own soil. It ends on the level of the drop, one across from it at most, so his body
     * touches it from the last cell. The cells it lays are its own floor, one below each step, so a cell of the stair standing over
     * a cell it has planned is as solid as a block of the world. Null with the reason when the geometry gives no stair or the soil
     * is short.
     */
    private boolean planStair(ServerLevel level, BlockPos drop) {
        BlockPos feet = owner.blockPosition();
        int dropY = drop.getY();
        if (feet.getY() <= dropY) { failureReason = "выпавшее не ниже меня"; return false; }
        int span = owner.temporaryPillar.waySpan();
        // The stair may start at his own cell, or at a cell of his own floor about him that a stair can begin from (a step inside
        // his floor has that floor over the cell below him, so no stair starts there): nearest first.
        List<BlockPos> starts = new ArrayList<>();
        starts.add(feet);
        for (int dx = -10; dx <= 10; dx++) for (int dz = -10; dz <= 10; dz++) {
            if (dx == 0 && dz == 0) continue;
            BlockPos cell = feet.offset(dx, 0, dz);
            if (CompanionMiningNavigation.standable(owner, cell)) starts.add(cell.immutable());
        }
        starts.sort(java.util.Comparator.comparingDouble(cell -> cell.distSqr(feet)));
        for (BlockPos start : starts) {
            List<Step> found = walkDown(level, drop, start, span);
            dev.aicompanion.AICompanionMod.LOGGER.debug("descent start {} -> {}", start.toShortString(), found == null ? "no" : found.size() + " cells");
            if (found == null) continue;
            int soil = 0;
            for (Step step : found) if (step.lay()) soil++;
            int carried = soilCount();
            if (soil > carried) {
                failureReason = "нужно " + soil + " земли на спуск, а у меня " + carried;
                return false;
            }
            home = start;
            plan.addAll(found);
            return true;
        }
        failureReason = "некуда шагнуть вниз с " + feet.toShortString();
        return false;
    }

    /** One cell of the way down searched: where he stands, the cells the stair lays to it, and how deep. */
    private record Down(BlockPos stand, Set<BlockPos> planned, int depth) { }

    /**
     * The stair walked down from {@code start} to a cell level with the drop and one across from it at most: a breadth of steps
     * down and aside, the cells the stair has laid taken as its own floor, and each cell of his stair walked once (two ways to the
     * same cell are one cell). Null when no stair of the span comes to the drop.
     */
    private List<Step> walkDown(ServerLevel level, BlockPos drop, BlockPos start, int span) {
        java.util.Deque<Down> open = new java.util.ArrayDeque<>();
        java.util.Map<BlockPos, Down> seen = new java.util.HashMap<>();
        java.util.Map<BlockPos, BlockPos> parent = new java.util.HashMap<>();
        java.util.Map<BlockPos, Step> via = new java.util.HashMap<>();
        open.add(new Down(start, Set.of(), 0));
        seen.put(start, open.peek());
        int budget = 4000, deepest = 0;
        while (!open.isEmpty() && budget-- > 0) {
            Down node = open.poll();
            if (node.stand().getY() <= drop.getY()) {
                if (Math.abs(node.stand().getX() - drop.getX()) <= 1 && Math.abs(node.stand().getZ() - drop.getZ()) <= 1)
                    return path(node.stand(), parent, via);
                continue;
            }
            if (node.depth() > span) continue;
            deepest = Math.max(deepest, node.depth());
            for (Direction d : nearestFirst(node.stand(), drop)) {
                Step step = choose(level, node.stand(), drop, node.planned(), d);
                if (step == null || seen.containsKey(step.stand())) continue;
                // The stair keeps near the drop's own column: it may go a few cells out to pass the floor over it, and comes back
                // to the drop. Without that bound the breadth wanders over every cell of the pit.
                if (Math.abs(step.stand().getX() - drop.getX()) > 3 || Math.abs(step.stand().getZ() - drop.getZ()) > 3) continue;
                Set<BlockPos> planned = new java.util.HashSet<>(node.planned());
                if (step.lay()) planned.add(step.block());
                Down next = new Down(step.stand(), Set.copyOf(planned), node.depth() + 1);
                seen.put(step.stand(), next);
                parent.put(step.stand(), node.stand());
                via.put(step.stand(), step);
                open.add(next);
            }
        }
        dev.aicompanion.AICompanionMod.LOGGER.debug("descent walk from {} seen {} deepest {} budget left {}", start.toShortString(), seen.size(), deepest, budget);
        return null;
    }

    /** The steps of the stair from the cell reached back to the one he stands on, top to bottom. */
    private List<Step> path(BlockPos end, java.util.Map<BlockPos, BlockPos> parent, java.util.Map<BlockPos, Step> via) {
        List<Step> back = new ArrayList<>();
        for (BlockPos at = end; via.containsKey(at); at = parent.get(at)) back.add(via.get(at));
        java.util.Collections.reverse(back);
        return back;
    }

    /** The directions from a cell, nearest the drop first. */
    private List<Direction> nearestFirst(BlockPos from, BlockPos drop) {
        List<Direction> order = new ArrayList<>();
        for (Direction d : Direction.Plane.HORIZONTAL) order.add(d);
        order.sort(java.util.Comparator.comparingInt(d -> 2 * (Math.abs(from.getX() + d.getStepX() - drop.getX())
                + Math.abs(from.getZ() + d.getStepZ() - drop.getZ()))));
        return order;
    }

    /** The step of the stair down from {@code from} in this direction, or null where it cannot be taken. */
    private Step choose(ServerLevel level, BlockPos from, BlockPos drop, Set<BlockPos> planned, Direction d) {
        BlockPos stand = from.offset(d.getStepX(), -1, d.getStepZ());
        BlockPos block = stand.below();
        if (!level.hasChunkAt(stand) || !level.hasChunkAt(block) || !level.getWorldBorder().isWithinBounds(stand)) return null;
        if (!level.getFluidState(stand).isEmpty() || !level.getFluidState(stand.above()).isEmpty()) return null;
        BlockState floor = level.getBlockState(block);
        boolean solid = !floor.getCollisionShape(level, block).isEmpty() || planned.contains(block);
        boolean lay = false;
        if (solid) {
            // A floor already there (or one this stair is laying): his feet must stand on its own top, not a step above or below.
            if (!planned.contains(block) && !CompanionMiningNavigation.standsAtCellBottom(owner, stand)) return null;
        } else {
            // Air: his own soil laid there, the cell taking a block and his body standing on its top.
            if (!floor.canBeReplaced()) return null;
            // The drop's own cell takes no block: a cell laid there would push the drop up out of his reach.
            if (block.equals(drop)) return null;
            lay = true;
        }
        // Room for his body where he would stand and on the way down into it: the cell, the one over it and the one over that,
        // free of the world's blocks and of the stair's own (an earlier cell of it, or the floor he walked off, over the next step
        // would leave his head in a block as he steps down).
        for (int up = 0; up <= 2; up++) {
            BlockPos cell = stand.above(up);
            if (planned.contains(cell) || !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) return null;
        }
        if (!level.noCollision(owner, new AABB(stand.getX() + .2D, stand.getY(), stand.getZ() + .2D,
                stand.getX() + .8D, stand.getY() + owner.getBbHeight(), stand.getZ() + .8D))) return null;
        return new Step(stand.immutable(), block.immutable(), lay);
    }

    /** The cells of the stair still standing, top to bottom: for the GameTest observer. */
    java.util.List<BlockPos> cells() { return List.copyOf(placed); }

    /** Every floor cell of the plan, including the ready stone ones: for the GameTest observer. */
    java.util.List<BlockPos> planCells() { return plan.stream().map(Step::block).toList(); }

    /** His feet are on this cell of his own stair (its middle, or near enough: a body on a cell's edge is on it). */
    private boolean at(BlockPos cell) {
        return owner.onGround() && Math.abs(owner.getY() - cell.getY()) < .5D
                && Math.abs(owner.getX() - (cell.getX() + .5D)) <= .9D && Math.abs(owner.getZ() - (cell.getZ() + .5D)) <= .9D;
    }

    /**
     * The stair comes back: he climbs it cell by cell and breaks each cell he leaves behind, its block into his bag, until he
     * stands on the ground he started from and nothing of his is left in the air.
     */
    void requestCleanup() {
        if (recovering) return;
        if (!isActive()) { clear(); return; }
        recovering = true;
        cooldown = cleanupTicks = stalledTicks = legs = 0;
        walking = null;
        seekBottom = true;
        fightNear = false; fightLookedAt = -1; fightWaited = 0;
        owner.getNavigation().stop();
    }

    /** The stair back waits for a fight as a column's descent does: the steps are his way out of the crowd's reach. */
    boolean waitsForFight() {
        if (!recovering) return false;
        if (fightLookedAt < 0 || owner.tickCount - fightLookedAt >= 20) {
            int near = CompanionHighGround.nearby(owner);
            if (near == 0 && owner.getTarget() instanceof net.minecraft.world.entity.monster.Monster foe && foe.isAlive()
                    && owner.distanceToSqr(foe) < 49) near = 2;
            if (near != 0 && fightLookedAt >= 0) fightWaited += Math.min(owner.tickCount - fightLookedAt, 40);
            fightLookedAt = owner.tickCount;
            fightNear = near != 0 && fightWaited <= (near == 2 ? 20 * 120 : 20 * 30);
        }
        if (fightNear) pausedForFight = true;
        return fightNear;
    }

    /** Called every tick by the recovery goal: true once the last of his stair is back in his bag or left standing. */
    boolean tickCleanup() {
        if (!(owner.level() instanceof ServerLevel level)) return true;
        if (!recovering) requestCleanup();
        if (!recovering) return true;
        if (pausedForFight) { pausedForFight = false; seekBottom = true; }
        if (cooldown > 0) { cooldown--; return false; }
        if (awaitingDrop != null) {
            if (owner.loot.pendingNear(awaitingDrop, 1) && ++awaitingTicks <= DROP_WAIT) return false;
            awaitingDrop = null;
            awaitingTicks = 0;
        }
        if (placed.isEmpty()) { clear(); return true; }
        // A player's block or an old save's unproven cell is not his to take; drop it from the stair before any walk down.
        placed.removeIf(cell -> {
            boolean mine = stillMine(level, cell);
            if (!mine) placedBlocks.remove(cell);
            return !mine;
        });
        if (placed.isEmpty()) { clear(); return true; }
        if (++cleanupTicks > CLEANUP_TICKS && owner.onGround()) {
            failureReason = "Спуск оставил на месте: не успел разобрать";
            owner.work.warnPillar(failureReason);
            owner.workStatus(failureReason);
            clear();
            return true;
        }
        if (cleanupTicks % 20 == 0) dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "descent_cleanup", "entity", owner.getUUID(),
                "at", owner.blockPosition(), "home", home.toShortString(), "left", placed.size(), "recovering", recovering, "ground", owner.onGround());
        BlockPos feet = owner.blockPosition();
        BlockPos support = feet.below();
        // Cleanup from the top first walks down the built steps (one at a time, the way he came down), then climbs and takes
        // them back: from the top the lower cells are out of reach, and a path search may think a one-wide stair is no walk.
        if (seekBottom) {
            BlockPos lowestStand = placed.stream().min(java.util.Comparator.comparingInt(BlockPos::getY))
                    .map(BlockPos::above).orElse(null);
            if (lowestStand == null || feet.getY() <= lowestStand.getY() || at(lowestStand)) seekBottom = false;
            else if (!onStair(feet) && !at(home == null ? lowestStand : home)) {
                // Off the stair (a fight, a blow): walk back to it by a real path, not a straight line through a wall.
                if (walkByRoute(home == null ? lowestStand : home, "нижние ступени недосягаемы") == Outcome.FAILED) {
                    leaveCleanup("Спуск оставил на месте: нижние ступени недосягаемы");
                    return true;
                }
                return false;
            } else {
                BlockPos next = nextLowerStand(feet, lowestStand.getY());
                if (next == null) seekBottom = false;
                else {
                    if (!next.equals(walking)) { walking = next; stalledTicks = 0; }
                    owner.getNavigation().stop();
                    owner.getMoveControl().setWantedPosition(next.getX() + .5D, next.getY(), next.getZ() + .5D, .55D);
                    if (++stalledTicks > STEP_TICKS && owner.onGround()) {
                        leaveCleanup("Спуск оставил на месте: нижние ступени недосягаемы");
                        return true;
                    }
                    return false;
                }
            }
        }
        // Up the way he came down: the stair is a walk of one-block steps, so the game's own path takes him home while he takes
        // his cells out from under him — the cell he stands on is never broken, only the ones he has already left. The next cell
        // is read only with his feet down: in the air over a step his feet are one above it, and the cell above that one is a step
        // of two he cannot take (the jump of a stair cell is one block).
        boolean homeCell = owner.onGround() && owner.blockPosition().equals(home);
        if (!homeCell) {
            if (owner.onGround() && owner.getNavigation().isDone()) {
                // No walk of the game's up the stair: it is his own cells, one up and one aside. Follow only those, never a
                // cave ledge two blocks above that he cannot jump onto (the mine series' stuck stair, 16.12).
                BlockPos upStand = null;
                double bestUp = Double.MAX_VALUE;
                // Follow the whole plan, including steps laid on a ready cave floor; own placed cells remain for a reloaded stair.
                for (Step step : plan) {
                    BlockPos candidate = step.stand();
                    if (candidate.getY() != feet.getY() + 1) continue;
                    if (!CompanionMiningNavigation.standable(owner, candidate)) continue;
                    double distance = candidate.distSqr(feet);
                    if (distance > 9.0D || distance >= bestUp) continue;
                    bestUp = distance;
                    upStand = candidate;
                }
                if (upStand == null) for (BlockPos floor : placed) {
                    BlockPos candidate = floor.above();
                    if (candidate.getY() != feet.getY() + 1) continue;
                    if (!CompanionMiningNavigation.standable(owner, candidate)) continue;
                    double distance = candidate.distSqr(feet);
                    if (distance > 9.0D || distance >= bestUp) continue;
                    bestUp = distance;
                    upStand = candidate;
                }
                if (upStand != null) {
                    int busy = owner.work.route.busyAnswers(), notSearched = owner.work.route.notSearchedAnswers();
                    Path up = owner.work.route.toCells(java.util.Set.of(upStand));
                    if (up != null && up.canReach()) CompanionMiningNavigation.walk(owner, up);
                    else if (owner.work.route.busyAnswers() == busy && owner.work.route.notSearchedAnswers() == notSearched) walkUp(upStand);
                } else {
                    int busy = owner.work.route.busyAnswers(), notSearched = owner.work.route.notSearchedAnswers();
                    Path wayHome = owner.work.route.toCells(java.util.Set.of(home));
                    if (wayHome != null && wayHome.canReach()) CompanionMiningNavigation.walk(owner, wayHome);
                    else if (owner.work.route.busyAnswers() != busy || owner.work.route.notSearchedAnswers() != notSearched) {
                        // The search is running or did not run this tick: no jump yet, home may still be found.
                    } else if (!owner.blockPosition().equals(home)) {
                        failureReason = "Спуск оставил на месте: не нашёл пути домой";
                        owner.work.warnPillar(failureReason);
                        owner.workStatus(failureReason);
                        clear();
                        return true;
                    }
                }
            }
        }
        BlockPos pick = null;
        int lowest = Integer.MAX_VALUE;
        for (BlockPos cell : placed) {
            // Only the cells well under his feet: the step he stands on and the one below it are what he may still fall back onto
            // (in the air over his stair his feet are one above it, and a jump missed from the step above drops him two — taking that
            // cell left him nothing to climb onto). On home's own cell the last of them goes: there is no fall left to break.
            if (!homeCell && (cell.equals(support) || cell.getY() > feet.getY() - 3)) continue;
            if (owner.distanceToSqr(cell.getCenter()) > REACH_SQR) continue;
            if (cell.getY() < lowest) { lowest = cell.getY(); pick = cell; }
        }
        if (pick != null) { take(level, pick); return false; }
        // Nothing below him in reach: he still stands on a cell of his own stair, and the walk home lifts him off it.
        if (homeCell && placed.contains(support)) { take(level, support); return false; }
        if (placed.isEmpty()) { clear(); return true; }
        // A fight or a blow can leave him above steps he can no longer reach: walk down to the lowest of them again, by
        // the game's own path, rather than stand at the top (the review, 411).
        BlockPos lowestStand = placed.stream().min(java.util.Comparator.comparingInt(BlockPos::getY)).map(BlockPos::above).orElse(null);
        if (lowestStand != null && owner.blockPosition().getY() - lowestStand.getY() > 3 && !at(lowestStand)) {
            seekBottom = true;
            return false;
        }
        return false;
    }

    /** Leave what is still standing, telling the player why, instead of waiting out the cleanup clock. */
    private void leaveCleanup(String why) {
        failureReason = why;
        owner.work.warnPillar(why);
        owner.workStatus(why);
        clear();
    }

    /** One of his own cells taken back, its drop into the world for the pickup; false while the tool cannot take it. */
    private void take(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !stillMine(level, pos)) { dropOwnership(pos); return; }
        owner.takeToolForBlock(state);
        if (state.requiresCorrectToolForDrops() && !owner.getMainHandItem().isCorrectToolForDrops(state)) { owner.putToolAway(); return; }
        ItemStack tool = owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, pos, null, owner, tool);
        if (!level.destroyBlock(pos, false, owner, 512)) { owner.putToolAway(); return; }
        CompanionTools.wearOnBreak(tool, level, state, pos, owner);
        owner.swing(InteractionHand.MAIN_HAND);
        owner.putToolAway();
        dropOwnership(pos);
        if (drops.isEmpty()) { cooldown = BREAK_INTERVAL; stalledTicks = 0; cleanupTicks = 0; return; }
        // A stair cell may hang over the drop: its block goes into the world where he stands, and the pickup takes it there
        // before the next cell goes (the review, 411). Nothing is put straight into the bag.
        owner.dropHarvest(owner.blockPosition(), drops);
        awaitingDrop = owner.blockPosition().immutable();
        awaitingTicks = 0;
        cooldown = BREAK_INTERVAL;
        stalledTicks = 0;
        cleanupTicks = 0;
    }

    private void dropOwnership(BlockPos pos) {
        placed.remove(pos);
        placedBlocks.remove(pos);
    }

    /** Whether the block in this cell of his stair is still the one he set down there. */
    private boolean stillMine(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return false;
        if (owner.getOwnerId() != null && CompanionPlayerBuilds.get(level.getServer()).placedNatural(owner.getOwnerId(), level).test(pos)) return false;
        net.minecraft.world.level.block.Block expected = placedBlocks.get(pos);
        return expected != null && state.getBlock() == expected;
    }

    /** Whether his feet are on one of this stair's stands, or on its top cell. */
    private boolean onStair(BlockPos feet) {
        if (home != null && at(home)) return true;
        for (BlockPos floor : placed) if (at(floor.above())) return true;
        // A step laid on ready stone or a player's block is not in placed, but it is still a stand of the stair: without it
        // he bounces between the stone and home after a fight (the review, 411).
        for (Step step : plan) if (at(step.stand())) return true;
        return false;
    }

    /** The next built stair stand below his feet, not below the lowest remaining own cell: to step down to before taking them. */
    private BlockPos nextLowerStand(BlockPos feet, int minY) {
        BlockPos best = null;
        for (Step step : plan) {
            BlockPos at = step.stand();
            if (at.getY() >= feet.getY() || at.getY() < minY) continue;
            if (!CompanionMiningNavigation.standable(owner, at)) continue;
            if (best == null || at.getY() > best.getY()) best = at;
        }
        if (best == null) for (BlockPos floor : placed) {
            BlockPos at = floor.above();
            if (at.getY() >= feet.getY() || at.getY() < minY) continue;
            if (!CompanionMiningNavigation.standable(owner, at)) continue;
            if (best == null || at.getY() > best.getY()) best = at;
        }
        return best;
    }

    /** Walk back to a stair cell by a real path; false only when no way is there and the search is not busy. */
    private Outcome walkByRoute(BlockPos cell, String failure) {
        if (walking == null || !walking.equals(cell)) { walking = cell.immutable(); stalledTicks = 0; }
        if (!owner.getNavigation().isDone()) return Outcome.WORKING;
        int busy = owner.work.route.busyAnswers(), notSearched = owner.work.route.notSearchedAnswers();
        Path way = owner.work.route.toCells(java.util.Set.of(cell));
        if (way != null && way.canReach()) { CompanionMiningNavigation.walk(owner, way); stalledTicks = 0; return Outcome.WORKING; }
        if (owner.work.route.busyAnswers() != busy || owner.work.route.notSearchedAnswers() != notSearched) return Outcome.WORKING;
        return ++stalledTicks > STEP_TICKS ? fail(failure) : Outcome.WORKING;
    }

    /** A walk to the cell of his stair above him: a step up the way he came down, taken as the column's own jump is. */
    private boolean walkUp(BlockPos cell) {
        if (!cell.equals(walking)) { walking = cell; legs = 0; }
        if (at(cell)) return true;
        owner.workStatus("Возвращаюсь по своему спуску.");
        // A cell one up and aside is no walk of the game's: his feet take a step of a block only with a jump, as the column's. The
        // jump is asked at the pace the column asks it, slow: a cell of the stair is one wide, and a run onto it carries him past.
        owner.getNavigation().stop();
        owner.getMoveControl().setWantedPosition(cell.getX() + .5D, cell.getY(), cell.getZ() + .5D, .55D);
        // A goal holding the jump flag can keep the game's own jump from him (the recovery goal holds it): while his feet stay
        // down the mob's jump is made straight, the same call the game makes for it, as the column's own jump does.
        if (owner.onGround() && cell.getY() > owner.getY() + .4D) { owner.getJumpControl().jump(); owner.jumpFromGround(); }
        return false;
    }

    /** The soil he carries for a stair now: what the bag and the hands hold. */
    private int soilCount() {
        int count = isSoil(owner.getMainHandItem()) ? owner.getMainHandItem().getCount() : 0;
        if (isSoil(owner.getOffhandItem())) count += owner.getOffhandItem().getCount();
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            ItemStack stack = owner.getItem(slot);
            if (isSoil(stack)) count += stack.getCount();
        }
        return count;
    }

    private boolean prepareSoil() {
        if (isSoil(owner.getMainHandItem())) return true;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            ItemStack stack = owner.getItem(slot);
            if (isSoil(stack)) {
                owner.equipForSupport(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                return isSoil(owner.getMainHandItem());
            }
        }
        if (isSoil(owner.getOffhandItem())) {
            String item = BuiltInRegistries.ITEM.getKey(owner.getOffhandItem().getItem()).toString();
            owner.unequipForSupport("offhand");
            owner.equipForSupport(item);
        }
        return isSoil(owner.getMainHandItem());
    }

    /** Stone goes under his feet only with a pickaxe at hand: broken by hand it would drop nothing, and the cell would be lost. */
    private boolean isSoil(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item && CompanionPillar.isSoilBlock(item.getBlock())
                && (item.getBlock() == Blocks.DIRT || item.getBlock() == Blocks.COARSE_DIRT || item.getBlock() == Blocks.ROOTED_DIRT || hasPickaxe());
    }

    private boolean hasPickaxe() {
        if (owner.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) return true;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (owner.getItem(slot).is(net.minecraft.tags.ItemTags.PICKAXES)) return true;
        return false;
    }

    private Outcome fail(String reason) {
        failureReason = reason;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "descent_failed", "entity", owner.getUUID(),
                "drop", target, "why", reason, "cells", placed.size());
        requestCleanup();
        return Outcome.FAILED;
    }

    /** What the stair holds, for the journal of a save and a reload. */
    void save(net.minecraft.nbt.CompoundTag tag) {
        if (placed.isEmpty() && home == null) return;
        if (home != null) {
            tag.putLong("DescentHome", home.asLong());
            tag.putString("DescentDimension", owner.level().dimension().location().toString());
        }
        net.minecraft.nbt.ListTag cells = new net.minecraft.nbt.ListTag();
        for (BlockPos cell : placed) cells.add(net.minecraft.nbt.LongTag.valueOf(cell.asLong()));
        tag.put("DescentCells", cells);
        net.minecraft.nbt.ListTag blocks = new net.minecraft.nbt.ListTag();
        for (BlockPos cell : placed) {
            var entry = new net.minecraft.nbt.CompoundTag();
            entry.putLong("Pos", cell.asLong());
            var block = placedBlocks.get(cell);
            if (block != null) entry.putString("Block", BuiltInRegistries.BLOCK.getKey(block).toString());
            blocks.add(entry);
        }
        tag.put("DescentBlocks", blocks);
    }

    void load(net.minecraft.nbt.CompoundTag tag) {
        clear();
        var saved = tag.getList("DescentCells", net.minecraft.nbt.Tag.TAG_LONG);
        for (int index = 0; index < saved.size(); index++) placed.add(BlockPos.of(((net.minecraft.nbt.LongTag) saved.get(index)).getAsLong()));
        if (placed.isEmpty()) return;
        String dimension = owner.level().dimension().location().toString();
        if (tag.contains("DescentDimension", net.minecraft.nbt.Tag.TAG_STRING) && !dimension.equals(tag.getString("DescentDimension"))) {
            clear();
            return;
        }
        home = tag.contains("DescentHome", net.minecraft.nbt.Tag.TAG_LONG) ? BlockPos.of(tag.getLong("DescentHome")) : owner.blockPosition();
        var blocks = tag.getList("DescentBlocks", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int index = 0; index < blocks.size(); index++) {
            var entry = (net.minecraft.nbt.CompoundTag) blocks.get(index);
            if (!entry.contains("Block", net.minecraft.nbt.Tag.TAG_STRING)) continue;
            var id = net.minecraft.resources.ResourceLocation.tryParse(entry.getString("Block"));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) continue;
            placedBlocks.put(BlockPos.of(entry.getLong("Pos")), BuiltInRegistries.BLOCK.get(id));
        }
        requestCleanup();
    }

    private void clear() {
        target = null;
        home = null;
        plan.clear();
        placed.clear();
        placedBlocks.clear();
        awaitingDrop = null;
        awaitingTicks = 0;
        next = ticks = cooldown = stalledTicks = cleanupTicks = legs = 0;
        walking = null;
        stepping = null;
        recovering = false;
        seekBottom = false;
    }
}
