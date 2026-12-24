package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.gametest.CompanionSingleRouteTests;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Ticket 36: a walk dropped by an outside travel().reset() is told once in the journal (route_outcome), not lost. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTravelResetTests {
    /** A caller that alternates walk and reset every tick is told once; a different goal is a different walk. */
    @GameTest(template = "empty")
    public static void resetOfAFarWalkTellsAbandonedOncePerGoal(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            int before = CompanionSingleRouteTests.routeEvents(c).size();
            BlockPos a = c.blockPosition().offset(20, 0, 0);
            for (int i = 0; i < 4; i++) { c.travel().toward(a, 2); c.travel().reset(); c.travel().reset(); }
            List<String> told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"ABANDONED\"") && told.getFirst().contains("\"reason\":\"reset\""), "Events: " + told);
            c.travel().toward(c.blockPosition().offset(20, 0, 10), 2);
            c.travel().reset();
            told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(told.size() == 2 && told.getLast().contains("\"outcome\":\"ABANDONED\""), "Events: " + told);
            h.succeed();
        });
    }

    /** «Иди ко мне» ends with «Я рядом.»: that is one NEAR, never an ABANDONED. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void comeToAStandingPlayerEndsWithOneNear(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 20, 1, 16);
        int before = CompanionSingleRouteTests.routeEvents(c).size();
        h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking(), "Still coming: " + c.getLastTaskResult());
            List<String> told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"NEAR\"") && told.getFirst().contains("\"reason\":\"arrived\""), "Events: " + told);
        });
    }

    /** An order cancelled in the middle of its far walk tells the walk at once, with the order's own activity. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void orderCancelledMidWalkTellsAbandonedWithItsActivity(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 28, 1, 16);
        h.assertTrue(CompanionEvents.executeAction(player, "remember_place", "дом2", 1).success(), "Place not remembered");
        int before = CompanionSingleRouteTests.routeEvents(c).size();
        h.assertTrue(CompanionEvents.executeAction(player, "go_to_place", "дому2", 1).success(), "Place walk not accepted");
        h.runAfterDelay(10, () -> {
            h.assertTrue(c.isWorking(), "The order ended before the cancel: " + c.getLastTaskResult());
            c.work.cancel();
            h.runAfterDelay(10, () -> {
                List<String> told = CompanionSingleRouteTests.routeEvents(c);
                told = told.subList(before, told.size());
                h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"ABANDONED\"") && told.getFirst().contains("\"activity\":\"PLACE\""), "Events: " + told);
                h.succeed();
            });
        });
    }

    /** Following ends within the goal's stop distance: the walk arrived (NEAR), it was not abandoned. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void endOfFollowingAStandingPlayerIsNotAbandoned(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 26, 1, 16);
        int before = CompanionSingleRouteTests.routeEvents(c).size();
        c.setFollowing(true);
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceToSqr(player) <= 16, "Still walking up");
            h.assertTrue(h.getTick() > 100, "Settling");
            List<String> told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(!told.isEmpty() && told.stream().noneMatch(line -> line.contains("ABANDONED")), "Events: " + told);
        });
    }

    @GameTest(template = "empty")
    public static void resetAfterArrivalAddsNothing(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            int before = CompanionSingleRouteTests.routeEvents(c).size();
            c.travel().toward(c.blockPosition().offset(1, 0, 0), 3);
            c.travel().reset();
            List<String> told = CompanionSingleRouteTests.routeEvents(c).subList(before, CompanionSingleRouteTests.routeEvents(c).size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"NEAR\""), "Events: " + told);
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void resetAtTheGoalCountsAsArrived(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            int before = CompanionSingleRouteTests.routeEvents(c).size();
            BlockPos goal = c.blockPosition().offset(20, 0, 0);
            c.travel().toward(goal, 2);
            c.teleportTo(goal.getX() + .5, goal.getY(), goal.getZ() + .5);
            c.travel().reset();
            List<String> told = CompanionSingleRouteTests.routeEvents(c).subList(before, CompanionSingleRouteTests.routeEvents(c).size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"NEAR\""), "Events: " + told);
            var event = com.google.gson.JsonParser.parseString(told.getFirst()).getAsJsonObject();
            for (String key : List.of("walkSearchUs", "digSearchUs", "partialPathUs"))
                h.assertTrue(event.has(key) && event.get(key).getAsLong() >= 0, "Missing phase: " + key);
            h.succeed();
        });
    }

    private static net.minecraft.server.level.ServerPlayer owned(GameTestHelper h, CompanionEntity c, int x, int y, int z) {
        var player = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(new BlockPos(x, y, z));
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return player;
    }

    /** PARA8: polling a partial path on every tick must not recheck every earlier cell against the targets. */
    @GameTest(template = "empty", batch = "partial_route")
    public static void partialRoutesOnlyCheckNewCells(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            BlockPos start = c.blockPosition();
            var eval = new CompanionNodeEvaluator();
            eval.prepare(new net.minecraft.world.level.PathNavigationRegion(h.getLevel(), start.offset(-32, -8, -32), start.offset(32, 8, 32)), c);
            var goals = new java.util.LinkedHashSet<BlockPos>() {
                int scans;
                @Override public java.util.Iterator<BlockPos> iterator() { scans++; return super.iterator(); }
            };
            // No floor at this height: the best partial path ends on the ground under the nearer goal.
            goals.add(start.offset(10, 6, 0));
            goals.add(start.offset(16, 6, 0));
            long now = h.getLevel().getGameTime();
            var search = CompanionSearch.create(eval, c, goals, 0, 24, now, 0, null);
            h.assertTrue(search != null, "No start for the search");
            search.budget = 80;
            var nav = (CompanionNavigation)c.getNavigation();
            var before = nav.meter();
            goals.scans = 0;
            for (int i = 0; i < 8; i++) {
                search.advance(10, now + i);
                var path = nav.partial(search);
                h.assertTrue(path != null && !path.canReach(), "No partial path or an airborne goal was reached");
                h.assertTrue(path.getEndNode().x >= start.getX() + 9, "Lost the nearest cell at slice " + i);
            }
            var spent = nav.meter().since(before);
            h.assertTrue(spent.partialNanos() == spent.nanos() && spent.walkNanos() == 0 && spent.digNanos() == 0, "Partial path charged twice");
            var path = search.from(c.position());
            h.assertTrue(path != null && path.getEndNode().asBlockPos().equals(start.east(10)), "Wrong final approach");
            h.assertTrue(goals.scans <= search.expanded() + 8, "Target scans: " + goals.scans + " for " + search.expanded() + " cells");
            h.succeed();
        });
    }

    private static CompanionEntity floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 4, 1, 16);
        c.setFollowing(false);
        c.setLifestyle(false, false);
        return c;
    }
}
