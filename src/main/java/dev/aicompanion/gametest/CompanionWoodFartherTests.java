package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFarRange;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * No tree within the 64 blocks a goal looks in (runs of 26.12: the goal stood): a goal's search for wood goes on farther and comes back.
 * The goal here lacks a diamond sword and has not a splinter of wood for its stick and bench.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWoodFartherTests {
    private static final int START = 10;

    @AfterBatch(batch = "wood_farther") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** A tree 76 blocks off, past the 64 he looks in: he walks there, fells it, comes back and makes the sword. */
    @GameTest(template = "large_search", batch = "wood_farther", skyAccess = true, timeoutTicks = 4800)
    public static void aTreeFartherOffIsFelledForTheGoal(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        tree(h, 80, 40);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(state(h, p) == CompanionAgenda.State.COMPLETED, "No sword: " + report(h, p, c));
            h.assertTrue(walked(c, start) < 45, "Not back: " + report(h, p, c));
        });
    }

    @AfterBatch(batch = "wood_none") public static void noneOver(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** No tree anywhere: he looks farther, comes back and says how far he went; «продолжай» does not walk the same way again at once. */
    @GameTest(template = "large_search", batch = "wood_none", skyAccess = true, timeoutTicks = 6000)
    public static void noTreeAnywhereStopsTheGoalWithTheDistance(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c);
        double[] farthest = {0};
        long[] resumed = {0};
        boolean[] spoke = {false};
        h.onEachTick(() -> {
            farthest[0] = Math.max(farthest[0], walked(c, start));
            spoke[0] |= c.getLastTaskResult().contains("с дровами");
        });
        h.succeedWhen(() -> {
            h.assertTrue(!spoke[0], "Said he carries wood with none");
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "Not stopped: " + report(h, p, c));
            h.assertTrue(goal.reason().contains("отходил на"), "No distance: " + report(h, p, c));
            h.assertTrue(walked(c, start) < 45, "Not back: " + report(h, p, c));
            if (resumed[0] == 0) {
                h.assertTrue(farthest[0] > 60, "He did not look farther: " + farthest[0]);
                resumed[0] = h.getTick();
                farthest[0] = 0;
                h.assertTrue(CompanionAgenda.resume(p, c).success(), "Not resumed");
            }
            h.assertTrue(h.getTick() > resumed[0] + 20, "Just resumed");
            h.assertTrue(farthest[0] < 45, "Walked the same way again: " + farthest[0]);
        });
    }

    /** «За нужным для цели уходит дальше» off: the goal stops where it stands, as before. */
    @GameTest(template = "large_search", batch = "wood_none", skyAccess = true, timeoutTicks = 2400)
    public static void switchedOffHeDoesNotLookFarther(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        ServerPlayer p = goal(h, c);
        CompanionFarRange.setOn(c, false);
        double[] farthest = farthest(h, c);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED && farthest[0] < 45 && !goal.reason().contains("отходил"), "Went " + farthest[0] + " " + report(h, p, c));
        });
    }

    /** A direct order to fell a tree is no goal: he looks as far as ever and says there is none. */
    @GameTest(template = "large_search", batch = "wood_none", skyAccess = true, timeoutTicks = 1200)
    public static void aDirectOrderDoesNotGoFarther(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "gather_wood", "", 3).success(), "Order not accepted");
        double[] farthest = farthest(h, c);
        h.runAtTickTime(600, () -> {
            h.assertTrue(!c.hasActiveWorkOrder() && farthest[0] < 45, "Went " + farthest[0] + " | " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** «Стоп» on the way out ends the walk. */
    @GameTest(template = "large_search", batch = "wood_none", skyAccess = true, timeoutTicks = 3000)
    public static void stopOnTheWayEndsTheWalk(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c);
        long[] stopped = {0};
        double[] at = {0};
        h.onEachTick(() -> {
            if (stopped[0] == 0) {
                if (walked(c, start) < 30) return;
                stopped[0] = h.getTick();
                at[0] = walked(c, start);
                h.assertTrue(CompanionEvents.executeAction(p, "stop", "", 1).success(), "Not stopped");
                return;
            }
            h.assertTrue(walked(c, start) < at[0] + 8, "He walked on: " + report(h, p, c));
            if (h.getTick() < stopped[0] + 300) return;
            h.assertTrue(state(h, p) != CompanionAgenda.State.ACTIVE, "The goal goes on: " + report(h, p, c));
            h.succeed();
        });
    }

    /**
     * A wall across the first way, and him well out in the open: the search for a route that way takes several ticks. Asked for again only
     * after it had been dropped, it never ended and he stood where he was.
     */
    @GameTest(template = "large_search", batch = "wood_farther", skyAccess = true, timeoutTicks = 4800)
    public static void aSearchThatTakesTicksStillSetsOut(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        for (int z = 5; z < 123; z++) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(58, y, z), Blocks.BEDROCK);
        var middle = h.absolutePos(new BlockPos(40, 1, 50));
        c.teleportTo(middle.getX() + .5, middle.getY(), middle.getZ() + .5);
        tree(h, 40, 118);
        ServerPlayer p = goal(h, c);
        h.succeedWhen(() -> h.assertTrue(state(h, p) == CompanionAgenda.State.COMPLETED, "No sword: " + report(h, p, c)));
    }

    @AfterBatch(batch = "wood_houses") public static void housesOver(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Two log houses come into sight before the tree does: neither is a tree, and neither costs him one of his walks. */
    @GameTest(template = "large_search", batch = "wood_houses", skyAccess = true, timeoutTicks = 4800)
    public static void housesOnTheWayDoNotUseUpTheWalks(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        house(h, 78, 40);
        house(h, 92, 52);
        tree(h, 100, 70);
        ServerPlayer p = goal(h, c);
        h.succeedWhen(() -> h.assertTrue(state(h, p) == CompanionAgenda.State.COMPLETED, "No sword: " + report(h, p, c)));
    }

    /** Stopped twice on the way, «продолжай» sends him on: a walk he did not finish is not a walk that found nothing. */
    @GameTest(template = "large_search", batch = "wood_farther", skyAccess = true, timeoutTicks = 6000)
    public static void walksCutShortDoNotGiveTheSearchUp(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        tree(h, 100, 70);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c);
        int[] stops = {0};
        h.onEachTick(() -> {
            if (stops[0] >= 2 || walked(c, start) < 20 + 20 * stops[0]) return;
            stops[0]++;
            h.assertTrue(CompanionEvents.executeAction(p, "stop", "", 1).success(), "Not stopped");
            h.assertTrue(CompanionAgenda.resume(p, c).success(), "Not resumed");
        });
        h.succeedWhen(() -> h.assertTrue(stops[0] == 2 && state(h, p) == CompanionAgenda.State.COMPLETED, "Stops " + stops[0] + ": " + report(h, p, c)));
    }

    /** The bag fills far out: he still comes back to where he set out from. */
    @GameTest(template = "large_search", batch = "wood_none", skyAccess = true, timeoutTicks = 3000)
    public static void aFullBagFarOutBringsHimBack(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c);
        boolean[] filled = {false};
        h.onEachTick(() -> {
            if (!filled[0]) {
                if (walked(c, start) < 70) return;
                filled[0] = true;
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                return;
            }
            if (c.hasActiveWorkOrder()) return;
            h.assertTrue(walked(c, start) < 45, "Left out there: " + walked(c, start) + " " + report(h, p, c));
            h.succeed();
        });
    }

    /** The bag fills while he stands on his column at the far tree: the column comes down first, then he walks back. */
    @GameTest(template = "large_search", batch = "wood_farther", skyAccess = true, timeoutTicks = 4800)
    public static void aFullBagOnAColumnTakesItDownBeforeTheWayBack(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        c.setItem(3, new ItemStack(Items.DIRT, 16));
        for (int y = 1; y <= 12; y++) h.setBlock(new BlockPos(100, y, 70), Blocks.OAK_LOG);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            h.setBlock(new BlockPos(100 + dx, 13, 70 + dz), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        BlockPos start = c.blockPosition();
        ServerPlayer p = goal(h, c);
        boolean[] filled = {false};
        h.onEachTick(() -> {
            if (!filled[0]) {
                if (walked(c, start) < 70 || !c.temporaryPillar().isActive() || columns(h) == 0) return;
                filled[0] = true;
                for (int slot = 0; slot < c.getContainerSize(); slot++) {
                    var held = c.getItem(slot);
                    if (held.isEmpty()) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                    else if (held.is(net.minecraft.tags.ItemTags.LOGS)) held.setCount(held.getMaxStackSize());
                }
                return;
            }
            if (c.hasActiveWorkOrder()) return;
            h.assertTrue(walked(c, start) < 45, "Left out there: " + walked(c, start) + " " + report(h, p, c));
            h.assertTrue(columns(h) == 0, "Column left standing: " + columns(h) + " " + report(h, p, c));
            h.succeed();
        });
    }

    /** Blocks of dirt standing by the tall tree. */
    private static int columns(GameTestHelper h) {
        int standing = 0;
        for (int x = 94; x <= 106; x++) for (int z = 64; z <= 76; z++) for (int y = 1; y <= 12; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.DIRT)) standing++;
        return standing;
    }

    /** Wood for a shovel he can do without is no reason to go far: he digs the gravel for his flint by hand. */
    @GameTest(template = "large_search", batch = "wood_none", skyAccess = true, timeoutTicks = 4800)
    public static void woodForAShovelIsNotWorthTheWalk(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        CompanionReadyFoodTests.kit(c, 16);
        c.setItem(3, new ItemStack(Items.IRON_INGOT));
        for (int x = 16; x < 22; x++) for (int z = 8; z < 14; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.GRAVEL);
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
        double[] farthest = farthest(h, c);
        h.succeedWhen(() -> h.assertTrue(state(h, p) == CompanionAgenda.State.COMPLETED && farthest[0] < 45, "Went " + farthest[0] + " " + report(h, p, c)));
    }

    @AfterBatch(batch = "wood_night") public static void nightOver(ServerLevel level) { level.setDayTime(1000); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** At night the goal waits instead of stopping, and in the morning he looks farther. */
    @GameTest(template = "large_search", batch = "wood_night", skyAccess = true, timeoutTicks = 4800)
    public static void atNightTheGoalWaitsForTheMorning(GameTestHelper h) {
        CompanionEntity c = meadow(h);
        BlockPos start = c.blockPosition();
        // Set by the scene itself, not before the batch: copies of it run without the batch hooks.
        h.getLevel().setDayTime(18000);
        ServerPlayer p = goal(h, c);
        double[] farthest = farthest(h, c);
        boolean[] day = {false};
        h.runAtTickTime(1800, () -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.ACTIVE && goal.reason().contains("подожду утра"), "Not waiting: " + report(h, p, c));
            h.assertTrue(farthest[0] < 45, "Went out at night: " + farthest[0]);
            h.getLevel().setDayTime(1000);
            day[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(day[0] && walked(c, start) > 45, "Not gone by day: " + report(h, p, c)));
    }

    @AfterBatch(batch = "wood_bow") public static void bowOver(ServerLevel level) { level.setDayTime(1000); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** The bow put off, string given at night and no tree about: he waits for the morning and makes the bow, not leaves for the Nether without one. */
    @GameTest(template = "large_search", batch = "wood_bow", skyAccess = true, timeoutTicks = 4800)
    public static void atNightTheBowWithStringGivenWaitsForWood(GameTestHelper h) {
        h.getLevel().setDayTime(1000);
        CompanionEntity c = meadow(h);
        dragonKit(h, c);
        c.setItem(7, new ItemStack(Items.ARROW, 96));
        ServerPlayer p = dragon(h, c);
        // The one more go before the portal is behind him: what brings the bow back is the string.
        var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
        field(goal, "bowPutOff", true);
        marks(goal, "bowTried").add("trip:nether");
        h.runAtTickTime(100, () -> {
            h.getLevel().setDayTime(18000);
            c.setItem(8, new ItemStack(Items.STRING, 3));
        });
        boolean[] day = {false};
        h.runAtTickTime(1500, () -> {
            h.getLevel().setDayTime(1000);
            tree(h, START + 8, START);
            day[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(day[0] && java.util.stream.IntStream.range(0, c.getContainerSize()).anyMatch(slot -> c.getItem(slot).is(Items.BOW)), "No bow: " + report(h, p, c)));
    }

    @AfterBatch(batch = "wood_arrows") public static void arrowsOver(ServerLevel level) { level.setDayTime(1000); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Night falls while he looks for gravel for the arrows short: with a bow in the bag the road does not wait for the morning. */
    @GameTest(template = "large_search", batch = "wood_arrows", skyAccess = true, timeoutTicks = 4800)
    public static void duskOverTheArrowsDoesNotHoldTheRoad(GameTestHelper h) {
        h.getLevel().setDayTime(1000);
        CompanionEntity c = meadow(h);
        dragonKit(h, c);
        c.setItem(7, new ItemStack(Items.BOW)); c.setItem(8, new ItemStack(Items.ARROW, 16)); c.setItem(9, new ItemStack(Items.STICK, 8));
        c.setItem(10, new ItemStack(Items.FEATHER, 8)); c.setItem(11, new ItemStack(Items.STONE_SHOVEL));
        ServerPlayer p = dragon(h, c);
        var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
        marks(goal, "reached").addAll(java.util.List.of("set_out", "trip:nether", "trip:fortress", "eyes"));
        h.runAtTickTime(60, () -> h.getLevel().setDayTime(18000));
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 60 && goal.state() == CompanionAgenda.State.TOGETHER, "Not on the road: " + report(h, p, c)));
    }

    /** The meadow's kit made up to everything of the dragon goal before the bow and after it. */
    private static void dragonKit(GameTestHelper h, CompanionEntity c) {
        c.setItem(1, new ItemStack(Items.DIAMOND_SWORD)); c.setItem(3, new ItemStack(Items.COBBLESTONE, 64)); c.setItem(4, new ItemStack(Items.FLINT_AND_STEEL));
        c.setItem(5, new ItemStack(Items.WATER_BUCKET)); c.setItem(6, new ItemStack(Items.OBSIDIAN, 10)); c.setItem(12, new ItemStack(Items.COOKED_BEEF, 16));
        h.setBlock(new BlockPos(START + 3, 1, START), Blocks.CRAFTING_TABLE);
        CompanionPortalBuildTests.litPortal(h, START - 4, 1, START + 4);
    }

    private static ServerPlayer dragon(GameTestHelper h, CompanionEntity c) {
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "defeat_ender_dragon", 1).success(), "Goal not accepted");
        return p;
    }

    private static void field(CompanionAgendaData.Goal goal, String name, Object value) {
        try {
            var field = CompanionAgendaData.Goal.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(goal, value);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    @SuppressWarnings("unchecked")
    private static java.util.Set<String> marks(CompanionAgendaData.Goal goal, String name) {
        try {
            var field = CompanionAgendaData.Goal.class.getDeclaredField(name);
            field.setAccessible(true);
            return (java.util.Set<String>) field.get(goal);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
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

    private static ServerPlayer goal(GameTestHelper h, CompanionEntity c) {
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "gear_up", 2).success(), "Goal not accepted");
        return p;
    }

    private static CompanionAgenda.State state(GameTestHelper h, ServerPlayer p) { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()).state(); }

    private static String report(GameTestHelper h, ServerPlayer p, CompanionEntity c) {
        var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
        return goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary() + " " + h.relativePos(c.blockPosition());
    }

    private static double walked(CompanionEntity c, BlockPos start) { return Math.sqrt(c.blockPosition().distSqr(start)); }

    private static void tree(GameTestHelper h, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            h.setBlock(new BlockPos(x + dx, 4, z + dz), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
    }

    /** A hut of log posts with plank walls between them: a building, not trees. */
    private static void house(GameTestHelper h, int x, int z) {
        for (int y = 1; y <= 3; y++) for (int dx = 0; dx <= 2; dx++) for (int dz = 0; dz <= 2; dz++) {
            if (dx == 1 && dz == 1) continue;
            h.setBlock(new BlockPos(x + dx, y, z + dz), dx == 1 || dz == 1 ? Blocks.OAK_PLANKS : Blocks.OAK_LOG);
        }
    }

    /**
     * A walled meadow over the arena, and him by its corner in diamond gear but for the sword. Copies of a scene stand 133 blocks apart:
     * the tree at (80, 40) is out of the 64 blocks he looks in from the next arena's start too.
     */
    private static CompanionEntity meadow(GameTestHelper h) {
        for (int x = 4; x < 124; x++) for (int z = 4; z < 124; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            if (x == 4 || x == 123 || z == 4 || z == 123) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), START, 1, START);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); c.setItem(1, new ItemStack(Items.DIAMOND, 2)); c.setItem(2, new ItemStack(Items.COOKED_BEEF, 16));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET)); c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS)); c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        return c;
    }
}
