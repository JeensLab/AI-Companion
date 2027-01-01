package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Why a template building gave up with «Не могу подойти …»: one {@code build_blocked} journal event with the verdict of the build loop's own
 * checks on each block still to set down and on the cells the site clearing still has to free. Runs once, at the moment of giving up, and
 * only reads: it changes neither the building's state nor the world nor the bag. The one exception is the route checks (a handful at most):
 * they ask the navigation for a short search, which keeps what it has found for the next ask, as a route search of the loop would.
 * Positions are relative to the building's corner, as in its template. Reason codes are listed with {@link #reason}.
 */
final class CompanionBuildDiagnostics {
    private static final int MAX_STEPS = 40, MAX_QUEUE = 20, ROUTE_CHECKS = 8, COLUMN_CHECKS = 4;
    private final CompanionHouse house;
    private final ServerLevel level;
    private final CompanionEntity owner;
    private final CompanionBuildReasons.Budget routeBudget = new CompanionBuildReasons.Budget(ROUTE_CHECKS);
    private final CompanionBuildReasons.Budget columnBudget = new CompanionBuildReasons.Budget(COLUMN_CHECKS);
    private Set<BlockPos> cells;

    private CompanionBuildDiagnostics(CompanionHouse house, ServerLevel level, CompanionEntity owner) { this.house = house; this.level = level; this.owner = owner; }

    /** Writes the event when the failed result is one of the two «Не могу подойти» endings of a template building. */
    static void blocked(CompanionHouse house, ServerLevel level, CompanionEntity owner, String where, CompanionHouse.Result result) {
        if (!dev.aicompanion.CompanionDiagnostics.enabled() || !house.template || house.base == null || house.building == null || house.loaded == null
                || result.state() != CompanionHouse.State.FAILED || !result.message().startsWith("Не могу подойти")) return;
        try { new CompanionBuildDiagnostics(house, level, owner).write(where, result.message()); }
        catch (RuntimeException ignored) { /* diagnostics never change the work */ }
    }

    private void write(String where, String message) {
        var steps = house.steps;
        cells = new HashSet<>();
        for (var step : steps) { cells.add(step.pos()); if (step.second() != null) cells.add(step.second()); }
        int gate = house.order.gate();
        int loopStage = Integer.MAX_VALUE;
        for (int index = 0; index < steps.size(); index++)
            if (!house.placed.get(index) && !house.room.skips(index, steps) && house.order.buildable(index, gate)) loopStage = Math.min(loopStage, steps.get(index).stage());
        List<Integer> left = new ArrayList<>();
        for (int index = 0; index < steps.size(); index++) if (!house.placed.get(index)) left.add(index);
        left.sort(Comparator.<Integer>comparingInt(index -> steps.get(index).stage()).thenComparingDouble(index -> owner.distanceToSqr(steps.get(index).pos().getCenter())));
        List<String> rows = new ArrayList<>();
        for (int index : CompanionBuildReasons.upTo(left, MAX_STEPS)) rows.add(row(index, gate, loopStage));
        List<String> queued = new ArrayList<>();
        var queue = house.clearing.queued();
        for (BlockPos pos : CompanionBuildReasons.upTo(queue, MAX_QUEUE)) queued.add(queueRow(pos));
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "build_blocked",
                "entity", owner.getUUID(), "where", where, "message", message, "building", house.building.name(), "base", house.base.toShortString(),
                "rotation", house.rotation.name(), "placed", house.placed.cardinality(), "total", house.total, "position", owner.blockPosition().toShortString(),
                "relative", owner.blockPosition().subtract(house.base).toShortString(), "gate", gate == Integer.MAX_VALUE ? -1 : gate,
                "loopStage", loopStage == Integer.MAX_VALUE ? -1 : loopStage, "onScaffold", house.onScaffold, "skipAffordable", house.skipAffordable,
                "cleared", house.cleared, "scaffolds", house.scaffolds, "scaffoldTried", house.scaffoldTried.size(), "noColumn", house.noColumn.size(),
                "unreachable", house.unreachable.size(), "remaining", left.size(), "steps", String.join(" ; ", rows),
                "queueSize", queue.size(), "queue", String.join(" ; ", queued));
    }

    // ---- the blocks of the building

    private String row(int index, int gate, int loopStage) {
        var step = house.steps.get(index);
        StringBuilder flags = new StringBuilder();
        if (house.unreachable.contains(index)) flags.append(" marked_unreachable");
        if (house.noColumn.contains(index)) flags.append(" in_noColumn");
        if (step.stage() > loopStage) flags.append(" later_stage");
        return rel(step.pos()) + " " + id(step.state()) + " stage=" + step.stage() + " " + reason(index, step, gate) + flags;
    }

    /**
     * The first reason the loop does not take the block, in the order of its checks: no_material (the bag has none; cannot_get: nor can he get
     * it), held_by_gate (a lower stage lacks material that he can get), held_by_door (a door goes last), occupied (somebody stands in its cell
     * or below it), not_free (a world block stands in its cell: diggable or not_his, in_sight from where he stands), unsupported (no solid
     * neighbour), placeable_now (the loop would take it), no_stand_cell (no cell on the ground within reach and in sight; rejected=counts),
     * route_none / route_partial / route_busy / route_unchecked (the short search to the stand cells, the first few only), scaffold_limit
     * (twelve columns used), column_none (no dirt column helps; counts and the best ground cells) or column_available (a column would help).
     */
    private String reason(int index, CompanionHouse.Step step, int gate) {
        var steps = house.steps;
        if (!house.order.affordable(step)) return CompanionBuildReasons.noMaterial(house.materials.cannotGet(step.item()));
        if (step.stage() > gate) return CompanionBuildReasons.heldByGate(gate);
        if (!house.order.buildable(index, gate)) return CompanionBuildReasons.heldByDoor();
        if (house.room.skips(index, steps)) {
            Entity who = house.room.occupant(level, step);
            return CompanionBuildReasons.occupied(who == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(who.getType()) + "@" + rel(who.blockPosition()));
        }
        if (!house.site.free(level, step)) return notFree(step);
        if (!house.site.supported(level, step)) return CompanionBuildReasons.unsupported();
        if (house.canPlaceFromHere(level, step)) return CompanionBuildReasons.placeableNow();
        var stand = stand(step.pos(), step.second());
        if (stand.feet.isEmpty()) return CompanionBuildReasons.noStandCell(stand.rejected);
        String route = route(stand.feet);
        if (CompanionBuildReasons.routeIsOk(route)) return CompanionBuildReasons.routeOk(stand.feet.size());
        String head = CompanionBuildReasons.route(route, stand.feet.size());
        if (house.scaffolds >= CompanionHouse.MAX_SCAFFOLDS) return CompanionBuildReasons.withScaffoldLimit(head);
        if (!columnBudget.take()) return CompanionBuildReasons.withColumnUnchecked(head);
        return head + " " + column(step.pos(), step.second());
    }

    private String notFree(CompanionHouse.Step step) {
        StringBuilder out = new StringBuilder();
        for (BlockPos cell : step.second() == null ? new BlockPos[]{step.pos()} : new BlockPos[]{step.pos(), step.second()}) {
            if (house.site.vacant(level, cell)) continue;
            BlockState state = level.getBlockState(cell);
            String why = house.clearing.obstruction(level, cell) == null ? "diggable" : "not_his";
            out.append(rel(cell)).append(' ').append(id(state)).append(' ').append(why).append(" in_sight=").append(house.visible(level, owner.getEyePosition(), cell)).append(' ');
        }
        return CompanionBuildReasons.notFree(out.toString().stripTrailing());
    }

    // ---- where he could stand

    private record Stand(Set<BlockPos> feet, Map<String, Integer> rejected) { }

    /** The cells the loop's route() takes as goals for a block at {@code pos}: on the ground within four blocks, free for his body, the block in sight. */
    private Stand stand(BlockPos pos, BlockPos second) {
        Set<BlockPos> feet = new HashSet<>();
        Map<String, Integer> rejected = new LinkedHashMap<>();
        for (int y = house.site.lowestStand(pos); y <= house.site.highestStand(pos); y++) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            BlockPos foot = new BlockPos(pos.getX() + dx, house.base.getY() + y, pos.getZ() + dz);
            if (house.multiLoad() && y > 1 && !house.scaffold.roof() && !CompanionScaffoldColumns.insideBalcony(house, foot)) continue;
            if (!level.hasChunkAt(foot) || !level.hasChunkAt(foot.below())) { rejected.merge("unloaded", 1, Integer::sum); continue; }
            if (!level.getFluidState(foot).isEmpty() || !level.getFluidState(foot.above()).isEmpty()) { rejected.merge("fluid", 1, Integer::sum); continue; }
            if (!level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) { rejected.merge("no_floor", 1, Integer::sum); continue; }
            AABB body = new AABB(foot.getX() + .2, foot.getY(), foot.getZ() + .2, foot.getX() + .8, foot.getY() + owner.getBbHeight(), foot.getZ() + .8);
            if (body.intersects(new AABB(pos)) || second != null && body.intersects(new AABB(second))) { rejected.merge("body_in_block", 1, Integer::sum); continue; }
            if (!level.noCollision(owner, body)) { rejected.merge("collision", 1, Integer::sum); continue; }
            if (!house.visible(level, Vec3.atBottomCenterOf(foot).add(0, owner.getEyeHeight(), 0), pos)) { rejected.merge("not_visible", 1, Integer::sum); continue; }
            feet.add(foot);
        }
        return new Stand(feet, rejected);
    }

    /** ok / partial (a path that stops short) / none / busy (this tick's cells are spent) / unchecked (the checks of this event are used up). */
    private String route(Set<BlockPos> goals) {
        if (!routeBudget.take() || !(owner.getNavigation() instanceof CompanionNavigation nav)) return CompanionBuildReasons.ROUTE_UNCHECKED;
        Path path = nav.search(goals, 0);
        return path == CompanionNavigation.BUSY ? CompanionBuildReasons.ROUTE_BUSY : path == null ? CompanionBuildReasons.ROUTE_NONE
                : path.canReach() ? CompanionBuildReasons.ROUTE_FOUND : CompanionBuildReasons.ROUTE_PARTIAL;
    }

    // ---- the dirt column

    private record Ground(BlockPos pos, int progress, String why, int levels) { }

    /** The search of CompanionScaffoldColumns.find again, counting why each ground cell fails (the code, then the first three best with the detail). */
    private String column(BlockPos pos, BlockPos second) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Ground> grounds = new ArrayList<>();
        int floorY = house.base.getY();
        int upper = house.multiLoad() ? house.building.upperFloor() : 1;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -2; dy <= upper; dy++) {
            BlockPos ground = new BlockPos(pos.getX() + dx, floorY + dy, pos.getZ() + dz);
            if (dy > 1 && !CompanionScaffoldColumns.insideBalcony(house, ground)) continue;
            Ground best = ground(ground, pos, second);
            counts.merge(best.why.split(":")[0], 1, Integer::sum);
            grounds.add(best);
        }
        grounds.sort(Comparator.<Ground>comparingInt(g -> -g.progress).thenComparingInt(Ground::levels).thenComparingDouble(g -> owner.distanceToSqr(g.pos.getCenter())));
        List<Ground> top = grounds.subList(0, Math.min(3, grounds.size()));
        List<String> best = new ArrayList<>();
        for (Ground g : top) best.add(rel(g.pos) + " " + g.why);
        String head;
        if (!grounds.isEmpty() && grounds.get(0).progress == CompanionBuildReasons.GROUND_READY) {
            Ground ok = grounds.get(0);
            // The loop asks the way to the foot of the first five options; one is enough here.
            String foot = route(Set.of(ok.pos));
            head = CompanionBuildReasons.routeIsOk(foot) ? CompanionBuildReasons.columnAvailable() : CompanionBuildReasons.columnNoneFoot(foot);
        } else head = CompanionBuildReasons.columnNone();
        return CompanionBuildReasons.column(head, counts, best);
    }

    /** How far a ground cell gets in the column search (progress 5: it would be an option); the reason where it stops. */
    private Ground ground(BlockPos ground, BlockPos pos, BlockPos second) {
        if (!level.hasChunkAt(ground)) return new Ground(ground, CompanionBuildReasons.GROUND_UNLOADED, "unloaded", 0);
        if (cells.contains(ground)) return new Ground(ground, CompanionBuildReasons.GROUND_UNLOADED, "ground_in_building", 0);
        if (house.scaffoldTried.contains(ground)) return new Ground(ground, CompanionBuildReasons.GROUND_UNLOADED, "ground_tried", 0);
        if (!level.getBlockState(ground.below()).isFaceSturdy(level, ground.below(), Direction.UP)) return new Ground(ground, CompanionBuildReasons.GROUND_UNLOADED, "no_floor", 0);
        Ground best = new Ground(ground, CompanionBuildReasons.GROUND_TAKEN, "cell_taken", 0);
        for (int levels = 1; levels <= CompanionScaffold.MAX_HEIGHT; levels++) {
            BlockPos block = ground.above(levels - 1);
            BlockState state = level.getBlockState(block);
            if (cells.contains(block) || !level.getFluidState(block).isEmpty() || !state.canBeReplaced() || !state.getCollisionShape(level, block).isEmpty()) {
                // The column cannot go higher: what the best level reached stays.
                return levels == 1 ? new Ground(ground, CompanionBuildReasons.GROUND_TAKEN, "cell_taken:" + id(state) + "@" + rel(block), 1) : best;
            }
            BlockPos feet = ground.above(levels);
            Ground here;
            if (cells.contains(feet) || cells.contains(feet.above())) here = new Ground(ground, CompanionBuildReasons.GROUND_BLOCKED, "feet_in_building@" + rel(feet), levels);
            else if (!level.hasChunkAt(feet.above())) here = new Ground(ground, CompanionBuildReasons.GROUND_BLOCKED, "unloaded_above", levels);
            else if (!level.noCollision(new AABB(feet.getX(), feet.getY(), feet.getZ(), feet.getX() + 1, feet.getY() + 2, feet.getZ() + 1))) here = new Ground(ground, CompanionBuildReasons.GROUND_BLOCKED, "no_headroom:" + blocking(feet), levels);
            else {
                AABB body = new AABB(ground.getX() + .2, feet.getY(), ground.getZ() + .2, ground.getX() + .8, feet.getY() + owner.getBbHeight(), ground.getZ() + .8);
                if (body.intersects(new AABB(pos)) || second != null && body.intersects(new AABB(second))) here = new Ground(ground, CompanionBuildReasons.GROUND_BODY, "body_in_block", levels);
                else if (!house.visible(level, Vec3.atBottomCenterOf(feet).add(0, owner.getEyeHeight(), 0), pos)) here = new Ground(ground, CompanionBuildReasons.GROUND_NOT_VISIBLE, "not_visible", levels);
                else return new Ground(ground, CompanionBuildReasons.GROUND_READY, "option(levels=" + levels + ")", levels);
            }
            if (here.progress > best.progress || best.levels == 0) best = here;
        }
        return best;
    }

    /** The first block with a collision shape in the two cells a body standing at {@code feet} takes. */
    private String blocking(BlockPos feet) {
        for (BlockPos cell : new BlockPos[]{feet, feet.above()}) {
            BlockState state = level.getBlockState(cell);
            if (!state.getCollisionShape(level, cell).isEmpty()) return id(state) + "@" + rel(cell);
        }
        return "?";
    }

    // ---- what the site clearing still has to free

    private String queueRow(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        String why = state.isAir() ? "air" : house.clearing.obstruction(level, pos) == null ? "diggable" : "not_his";
        StringBuilder out = new StringBuilder(rel(pos) + " " + id(state) + " " + why);
        if (house.clearing.extra(pos)) out.append(" round_the_box");
        out.append(" in_sight=").append(house.visible(level, owner.getEyePosition(), pos));
        var stand = stand(pos, null);
        out.append(" feet=").append(stand.feet.size());
        if (stand.feet.isEmpty()) return out + " no_stand_cell(rejected=" + stand.rejected + ")";
        return out + " route_" + route(stand.feet);
    }

    private String rel(BlockPos pos) { var r = pos.subtract(house.base); return r.getX() + "," + r.getY() + "," + r.getZ(); }
    private static String id(BlockState state) { return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(); }
}
