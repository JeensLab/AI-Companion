package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The herds round the home were eaten (game 26.12): a goal's hunt for food goes on farther than he sees, and comes back. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHuntFartherTests {
    private static final int START = 8;

    @AfterBatch(batch = "hunt_farther") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** A cow ninety blocks off, far past the thirty-two he sees: he walks there, brings the meat, cooks it and is back. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 4800)
    public static void aCowNinetyBlocksOffIsHuntedForTheGoal(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        BlockPos start = c.blockPosition();
        var cow = h.spawn(EntityType.COW, START + 90, 1, 64);
        cow.setNoAi(true);
        ServerPlayer p = CompanionReadyFoodTests.owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Not fed: " + goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary() + " " + h.relativePos(c.blockPosition()));
            h.assertTrue(!cow.isAlive() && walked(c, start) < 45, "Cow alive " + cow.isAlive() + ", he stands at " + h.relativePos(c.blockPosition()));
        });
    }

    /** No animal anywhere: he looks farther, comes back and says so once, instead of four tries in a second. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 6000)
    public static void aHuntThatFindsNothingFarOrNearStopsTheGoalOnce(GameTestHelper h) {
        CompanionEntity c = corridor(h, 14);
        BlockPos start = c.blockPosition();
        ServerPlayer p = CompanionReadyFoodTests.owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
        double[] farthest = {0};
        h.onEachTick(() -> farthest[0] = Math.max(farthest[0], walked(c, start)));
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "Not stopped: " + goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult());
            h.assertTrue(farthest[0] > 60, "He did not look farther: " + farthest[0]);
            h.assertTrue(goal.counter("food")[0] <= 1 && goal.reason().contains("Принеси"), "Tries " + goal.counter("food")[0] + ": " + goal.reason());
            h.assertTrue(walked(c, start) < 45, "Not back: " + h.relativePos(c.blockPosition()));
        });
    }

    private static double walked(CompanionEntity c, BlockPos start) { return Math.sqrt(c.blockPosition().distSqr(start)); }

    /** A walled corridor along the arena, with the kit of the goal but for the last food, and a furnace and coal to cook it. */
    private static CompanionEntity corridor(GameTestHelper h, int steaks) {
        for (int x = 4; x < 124; x++) for (int z = 60; z < 69; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            if (x == 4 || x == 123 || z == 60 || z == 68) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), START, 1, 64);
        CompanionReadyFoodTests.kit(c, steaks);
        c.setItem(5, new ItemStack(Items.FURNACE)); c.setItem(6, new ItemStack(Items.COAL, 4));
        return c;
    }
}
