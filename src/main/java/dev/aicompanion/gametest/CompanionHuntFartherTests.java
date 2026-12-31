package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFarRange;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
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
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Not fed: " + goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary() + " " + h.relativePos(c.blockPosition()));
            h.assertTrue(!cow.isAlive() && walked(c, start) < 45, "Cow alive " + cow.isAlive() + ", he stands at " + h.relativePos(c.blockPosition()));
        });
    }

    /** The dragon's arrows lack only feathers, and the chickens are ninety blocks off (game 31.12: «куриц больше не нашёл», and the goal stood). */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 4800)
    public static void chickensNinetyBlocksOffGiveTheFeathersForTheArrows(GameTestHelper h) {
        CompanionEntity c = corridor(h, 16);
        BlockPos start = c.blockPosition();
        ItemStack[] dragonKit = {new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.OBSIDIAN, 10), new ItemStack(Items.BOW),
                new ItemStack(Items.ARROW, 64), new ItemStack(Items.ARROW, 16), new ItemStack(Items.FLINT, 4), new ItemStack(Items.STICK, 4), new ItemStack(Items.CRAFTING_TABLE)};
        for (int i = 0; i < dragonKit.length; i++) c.setItem(7 + i, dragonKit[i]);
        // A dozen: a chicken gives no feather to two.
        for (int i = 0; i < 12; i++) h.spawn(EntityType.CHICKEN, START + 90 + i % 4, 1, 63 + i / 4).setNoAi(true);
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "defeat_ender_dragon", 1).success(), "Goal not accepted");
        h.succeedWhen(() -> h.assertTrue(CompanionAgendaTests.count(c, Items.ARROW) >= 96 && walked(c, start) < 45,
                "Arrows " + CompanionAgendaTests.count(c, Items.ARROW) + " " + report(h, p, c)));
    }

    /** No animal anywhere: he looks farther, comes back and says so once, instead of four tries in a second. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 6000)
    public static void aHuntThatFindsNothingFarOrNearStopsTheGoalOnce(GameTestHelper h) {
        CompanionEntity c = corridor(h, 14);
        BlockPos start = c.blockPosition();
        ServerPlayer p = owner(h, c);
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

    /** Under the roof of a house by day he still sets out. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 4800)
    public static void fromUnderARoofHeStillGoesFarther(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        for (int x = 4; x < 15; x++) for (int z = 60; z < 69; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
        var cow = cow(h, START + 90, 64);
        ServerPlayer p = goal(h, c);
        h.succeedWhen(() -> h.assertTrue(state(h, p) == CompanionAgenda.State.COMPLETED && !cow.isAlive(), "Not fed: " + report(h, p, c)));
    }

    /** «За нужным для цели уходит дальше» off: he does not leave. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 2400)
    public static void switchedOffHeDoesNotLeave(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        cow(h, START + 90, 64);
        ServerPlayer p = goal(h, c);
        CompanionFarRange.setOn(c, false);
        stays(h, c, p);
    }

    /** «Работа вдали от игрока» off: out there he would freeze, so he does not go. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 2400)
    public static void withoutWorkFarOffHeDoesNotLeave(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        cow(h, START + 90, 64);
        ServerPlayer p = owner(h, c);
        p.getPersistentData().putBoolean(CompanionChunks.CHUNK_LOADING_ENABLED, false);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
        stays(h, c, p);
    }

    /** A cow walled in close by is no end of the hunt: he goes on to the one farther off. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 4800)
    public static void aWalledInCowNearDoesNotEndTheHunt(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        var shut = walledCow(h, START + 8, 62);
        var cow = cow(h, START + 90, 64);
        ServerPlayer p = goal(h, c);
        h.succeedWhen(() -> h.assertTrue(state(h, p) == CompanionAgenda.State.COMPLETED && !cow.isAlive() && shut.isAlive(), "Not fed: " + report(h, p, c)));
    }

    /** A walled-in cow seen far off does not leave him standing out there. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 6000)
    public static void aWalledInCowFarOffIsLeftAndHeComesBack(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        BlockPos start = c.blockPosition();
        walledCow(h, START + 100, 64);
        ServerPlayer p = goal(h, c);
        // Judged as the goal stops: later he walks to the player whatever the hunt did.
        h.onEachTick(() -> {
            if (state(h, p) != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(walked(c, start) < 45, "Left out there: " + walked(c, start) + " " + report(h, p, c));
            h.succeed();
        });
    }

    /** Led to the herd after a hunt that found nothing, he does not walk back to where that one began. */
    @GameTest(template = "large_search", batch = "hunt_farther", skyAccess = true, timeoutTicks = 8000)
    public static void ledToTheHerdHeDoesNotWalkBack(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c);
        long[] led = {0};
        h.onEachTick(() -> {
            if (state(h, p) != CompanionAgenda.State.BLOCKED) return;
            if (led[0] == 0) {
                led[0] = h.getTick();
                c.teleportTo(c.getX() + 60, c.getY(), c.getZ());
                p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
                h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted again");
            } else if (h.getTick() > led[0] + 20) {
                System.out.println("R278DBG led " + walked(c, start) + " after " + (h.getTick() - led[0]) + " " + report(h, p, c));
                h.assertTrue(walked(c, start) > 40, "He walked back: " + h.relativePos(c.blockPosition()) + " " + report(h, p, c));
                h.succeed();
            }
        });
    }

    @AfterBatch(batch = "hunt_night") public static void nightOver(ServerLevel level) { level.setDayTime(1000); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** At night with only a calf near the goal waits for the morning instead of giving up. */
    @GameTest(template = "large_search", batch = "hunt_night", skyAccess = true, timeoutTicks = 600)
    public static void atNightACalfNearDoesNotStopTheGoal(GameTestHelper h) {
        CompanionEntity c = corridor(h, 15);
        cow(h, START + 8, 64).setBaby(true);
        // Set by the scene itself, not before the batch: copies of it run without the batch hooks.
        h.getLevel().setDayTime(18000);
        ServerPlayer p = goal(h, c);
        h.runAtTickTime(400, () -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() != CompanionAgenda.State.BLOCKED && goal.reason().contains("подожду утра"), report(h, p, c));
            h.succeed();
        });
    }

    @AfterBatch(batch = "hunt_morning") public static void morningOver(ServerLevel level) { level.setDayTime(1000); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Night fell on the walk: in the morning he looks farther again instead of giving up where he waited. */
    @GameTest(template = "large_search", batch = "hunt_morning", skyAccess = true, timeoutTicks = 6000)
    public static void inTheMorningHeLooksFartherAgain(GameTestHelper h) {
        CompanionEntity c = corridor(h, 14);
        BlockPos start = c.blockPosition();
        h.getLevel().setDayTime(1000);
        ServerPlayer p = goal(h, c);
        double[] farthest = {0};
        boolean[] day = {false};
        h.runAtTickTime(200, () -> h.getLevel().setDayTime(18000));
        h.runAtTickTime(900, () -> { h.getLevel().setDayTime(1000); day[0] = true; });
        h.onEachTick(() -> { if (day[0]) farthest[0] = Math.max(farthest[0], walked(c, start)); });
        h.succeedWhen(() -> h.assertTrue(day[0] && state(h, p) == CompanionAgenda.State.BLOCKED && farthest[0] > 60,
                "Farthest after the night " + farthest[0] + " " + report(h, p, c)));
    }

    private static void stays(GameTestHelper h, CompanionEntity c, ServerPlayer p) {
        BlockPos start = c.blockPosition();
        double[] farthest = {0};
        h.onEachTick(() -> farthest[0] = Math.max(farthest[0], walked(c, start)));
        h.succeedWhen(() -> h.assertTrue(state(h, p) == CompanionAgenda.State.BLOCKED && farthest[0] < 45, "Went " + farthest[0] + " " + report(h, p, c)));
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        ServerPlayer p = CompanionReadyFoodTests.owner(h, c);
        // «Работа вдали» on, as in the game: without it he does not leave.
        c.setLifestyle(true, false);
        return p;
    }

    private static ServerPlayer goal(GameTestHelper h, CompanionEntity c) {
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
        return p;
    }

    private static CompanionAgenda.State state(GameTestHelper h, ServerPlayer p) { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()).state(); }

    private static String report(GameTestHelper h, ServerPlayer p, CompanionEntity c) {
        var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
        return goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " " + h.relativePos(c.blockPosition());
    }

    private static Cow cow(GameTestHelper h, int x, int z) {
        Cow cow = h.spawn(EntityType.COW, x, 1, z);
        cow.setNoAi(true);
        return cow;
    }

    private static Cow walledCow(GameTestHelper h, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (dx != 0 || dz != 0) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(x + dx, y, z + dz), Blocks.BEDROCK);
        return cow(h, x, z);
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
