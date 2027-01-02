package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFarRange;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * No gravel, water or lava about (game 30.12, on the way to the dragon: «отведи меня туда», and the goal stood): a goal goes and looks farther
 * for them, as it does for food and wood. Copies of a scene stand 133 blocks apart, what is looked for 65 and more from the start.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRareFartherTests {
    private static final int START = 10;

    @AfterBatch(batch = "rare_farther") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Gravel well aside of the way he takes: he sees it, turns to it, digs his flint out of it and comes back with the flint and steel. */
    @GameTest(template = "large_search", batch = "rare_farther", skyAccess = true, timeoutTicks = 6000)
    public static void gravelSeenFarOffGivesTheFlint(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(3, new ItemStack(Items.IRON_INGOT));
        for (int x = 72; x < 78; x++) for (int z = 36; z < 42; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.GRAVEL);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c, "prepare_nether");
        h.succeedWhen(() -> {
            h.assertTrue(state(h, p) == CompanionAgenda.State.COMPLETED, "No flint and steel: " + report(h, p, c));
            h.assertTrue(walked(c, start) < 45, "Not back: " + report(h, p, c));
        });
    }

    /** A pond far off fills his bucket. */
    @GameTest(template = "large_search", batch = "rare_farther", skyAccess = true, timeoutTicks = 4800)
    public static void aPondFarOffFillsTheBucket(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(5, new ItemStack(Items.BUCKET));
        pool(h, Blocks.WATER);
        ServerPlayer p = goal(h, c, "defeat_ender_dragon");
        h.succeedWhen(() -> h.assertTrue(count(c, Items.WATER_BUCKET) == 1, "No water: " + report(h, p, c)));
    }

    /** Off the ground when he asks for a way (a jump, the tick he came into the world; CI 30.12): no way is searched then, and that is not «no way». */
    @GameTest(template = "large_search", batch = "rare_farther", skyAccess = true, timeoutTicks = 4800)
    public static void inTheAirHeDoesNotGiveTheSearchUp(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(5, new ItemStack(Items.BUCKET));
        pool(h, Blocks.WATER);
        ServerPlayer p = goal(h, c, "defeat_ender_dragon");
        h.onEachTick(() -> { if (h.getTick() < 60) c.setOnGround(false); });
        h.succeedWhen(() -> h.assertTrue(count(c, Items.WATER_BUCKET) == 1, "No water: " + report(h, p, c)));
    }

    /** A pool of lava far off, never seen before, gives the obsidian the portal lacks, and he comes back with it. */
    @GameTest(template = "large_search", batch = "rare_farther", skyAccess = true, timeoutTicks = 6000)
    public static void aPoolOfLavaFarOffGivesTheObsidian(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(5, new ItemStack(Items.WATER_BUCKET));
        c.setItem(6, new ItemStack(Items.OBSIDIAN, 8));
        pool(h, Blocks.LAVA);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c, "defeat_ender_dragon");
        c.setSearchRadius(64);
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.OBSIDIAN) >= 10 && count(c, Items.WATER_BUCKET) == 1, "No obsidian: " + report(h, p, c));
            h.assertTrue(walked(c, start) < 45, "Not back: " + report(h, p, c));
        });
    }

    @AfterBatch(batch = "rare_none") public static void noneOver(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** No gravel in all the country round: he looks to every side, comes back and says how far he went. */
    @GameTest(template = "large_search", batch = "rare_none", skyAccess = true, timeoutTicks = 9000)
    public static void noGravelAnywhereStopsTheGoalWithTheDistance(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(3, new ItemStack(Items.IRON_INGOT));
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c, "prepare_nether");
        double[] farthest = farthest(h, c);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED && farthest[0] > 60, "Not looked for: " + farthest[0] + " " + report(h, p, c));
            h.assertTrue(goal.reason().contains("отходил на"), "No distance: " + report(h, p, c));
            h.assertTrue(walked(c, start) < 45, "Not back: " + report(h, p, c));
        });
    }

    /** «За нужным для цели уходит дальше» off: the goal stops where it stands, as before. */
    @GameTest(template = "large_search", batch = "rare_none", skyAccess = true, timeoutTicks = 2400)
    public static void switchedOffHeAsksToBeLedThere(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(3, new ItemStack(Items.IRON_INGOT));
        ServerPlayer p = goal(h, c, "prepare_nether");
        CompanionFarRange.setOn(c, false);
        double[] farthest = farthest(h, c);
        h.succeedWhen(() -> h.assertTrue(state(h, p) == CompanionAgenda.State.BLOCKED && farthest[0] < 45, "Went " + farthest[0] + " " + report(h, p, c)));
    }

    /** A direct order for obsidian is no goal: with no lava about it is refused at once, as before. */
    @GameTest(template = "large_search", batch = "rare_none", skyAccess = true, timeoutTicks = 100)
    public static void aDirectOrderDoesNotGoLooking(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(5, new ItemStack(Items.WATER_BUCKET));
        owner(h, c);
        var plan = c.obtainPlan("minecraft:obsidian", 10);
        h.assertTrue(plan.refused(), "Not refused: " + plan);
        h.succeed();
    }

    @AfterBatch(batch = "rare_night") public static void nightOver(ServerLevel level) { level.setDayTime(1000); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** With nothing else left to do at night the goal waits for the morning, and then he goes. */
    @GameTest(template = "large_search", batch = "rare_night", skyAccess = true, timeoutTicks = 4800)
    public static void atNightHeWaitsForTheMorning(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(3, new ItemStack(Items.IRON_INGOT));
        BlockPos start = c.blockPosition();
        h.getLevel().setDayTime(18000);
        ServerPlayer p = goal(h, c, "prepare_nether");
        double[] farthest = farthest(h, c);
        boolean[] day = {false};
        h.runAtTickTime(1200, () -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.ACTIVE && goal.reason().contains("Гравия рядом нет, а ночью"), "Not waiting: " + report(h, p, c));
            h.assertTrue(farthest[0] < 45, "Went out at night: " + farthest[0]);
            h.getLevel().setDayTime(1000);
            day[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(day[0] && walked(c, start) > 45, "Not gone by day: " + report(h, p, c)));
    }

    @AfterBatch(batch = "rare_dusk") public static void duskOver(ServerLevel level) { level.setDayTime(1000); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** The wait for the morning is one wait (ticket 451): no step over and over till day. Gravel that turns up by him is tried at once. */
    @GameTest(template = "large_search", batch = "rare_dusk", skyAccess = true, timeoutTicks = 7000)
    public static void atNightTheGravelStepIsNotRunAgainTillGravelTurnsUp(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(3, new ItemStack(Items.IRON_INGOT));
        h.getLevel().setDayTime(18000);
        ServerPlayer p = goal(h, c, "prepare_nether");
        int[] starts = {0};
        boolean[] busy = {false}, put = {false};
        h.onEachTick(() -> {
            boolean now = c.hasActiveWorkOrder();
            if (h.getTick() > 1200 && !put[0] && now && !busy[0]) starts[0]++;
            busy[0] = now;
        });
        h.runAtTickTime(4000, () -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.ACTIVE && goal.reason().contains("подожду утра"), "Not waiting: " + report(h, p, c));
            h.assertTrue(starts[0] == 0, "Run again at night: " + starts[0]);
            BlockPos by = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            for (int x = 3; x < 7; x++) for (int z = 0; z < 4; z++) h.setBlock(new BlockPos(by.getX() + x, 1, by.getZ() + z), Blocks.GRAVEL);
            put[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(put[0] && count(c, Items.FLINT_AND_STEEL) == 1, "The gravel by him was not taken: " + report(h, p, c)));
    }

    /** «Продолжай» in that wait is a new try at once. */
    @GameTest(template = "large_search", batch = "rare_dusk", skyAccess = true, timeoutTicks = 4000)
    public static void atNightContinueTriesTheGravelAgain(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(3, new ItemStack(Items.IRON_INGOT));
        h.getLevel().setDayTime(18000);
        ServerPlayer p = goal(h, c, "prepare_nether");
        boolean[] asked = {false};
        h.runAtTickTime(2600, () -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.reason().contains("подожду утра") && !c.hasActiveWorkOrder(), "Not waiting: " + report(h, p, c));
            CompanionAgenda.resume(p, c);
            asked[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(asked[0] && c.hasActiveWorkOrder(), "No new try: " + report(h, p, c)));
    }

    /** A pool three by five behind a rim of stone, sixty-five blocks off. */
    private static void pool(GameTestHelper h, Block fluid) {
        for (int x = 71; x <= 75; x++) for (int z = 29; z <= 35; z++)
            h.setBlock(new BlockPos(x, 1, z), x == 71 || x == 75 || z == 29 || z == 35 ? Blocks.STONE : fluid);
    }

    private static double[] farthest(GameTestHelper h, CompanionEntity c) {
        BlockPos start = c.blockPosition();
        double[] farthest = {0};
        h.onEachTick(() -> farthest[0] = Math.max(farthest[0], walked(c, start)));
        return farthest;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        ServerPlayer p = CompanionReadyFoodTests.owner(h, c);
        // «Работа вдали» on, as in the game: without it he does not leave.
        c.setLifestyle(true, false);
        return p;
    }

    private static ServerPlayer goal(GameTestHelper h, CompanionEntity c, String playbook) {
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", playbook, 1).success(), "Goal not accepted");
        return p;
    }

    private static CompanionAgenda.State state(GameTestHelper h, ServerPlayer p) { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()).state(); }

    private static String report(GameTestHelper h, ServerPlayer p, CompanionEntity c) {
        var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
        return goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary() + " " + h.relativePos(c.blockPosition());
    }

    private static double walked(CompanionEntity c, BlockPos start) { return Math.sqrt(c.blockPosition().distSqr(start)); }

    private static int count(CompanionEntity c, Item item) { return CompanionAgendaTests.count(c, item); }

    /** A walled meadow over the arena, and him by its corner with all that a trip to the Nether wants. */
    private static CompanionEntity meadow(GameTestHelper h) {
        for (int x = 4; x < 124; x++) for (int z = 4; z < 124; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            if (x == 4 || x == 123 || z == 4 || z == 123) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), START, 1, START);
        CompanionReadyFoodTests.kit(c, 16);
        return c;
    }
}
