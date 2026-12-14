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
    @GameTest(template = "empty")
    public static void resetOfAFarWalkTellsAbandonedOnce(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            int before = CompanionSingleRouteTests.routeEvents(c).size();
            c.travel().toward(c.blockPosition().offset(20, 0, 0), 2);
            c.travel().reset();
            c.travel().reset();
            List<String> told = CompanionSingleRouteTests.routeEvents(c).subList(before, CompanionSingleRouteTests.routeEvents(c).size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"ABANDONED\"") && told.getFirst().contains("\"reason\":\"reset\""), "Events: " + told);
            h.succeed();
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
