package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAskedPoint;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionSortGroups.Group;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static dev.aicompanion.gametest.CompanionSortingTests.chestsHolding;
import static dev.aicompanion.gametest.CompanionSortingTests.mixedThree;
import static dev.aicompanion.gametest.CompanionSortingTests.setup;
import static dev.aicompanion.gametest.CompanionSortingTests.totals;

/** «Разложи сундуки» is done where the player was when he asked, not where he stands when the queue reaches it (issue 266, item 4). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSortAskedPointTests {
    private static final PlannedAction SORT = new PlannedAction("sort_chests", 0, 1);

    private static CompanionAskedPoint askedAt(GameTestHelper helper, Vec3 at) { return CompanionAskedPoint.of(helper.getLevel().dimension(), at); }

    private static void assertSorted(GameTestHelper helper, CompanionEntity companion, Container[] chests, Map<Item, Integer> before, String sorted) {
        helper.assertTrue(!companion.hasActiveWorkOrder(), "Still working: " + companion.getLastTaskResult());
        helper.assertTrue(companion.didLastTaskSucceed(), "The sorting failed: " + companion.getLastTaskResult());
        helper.assertTrue(totals(companion, chests).equals(before), "Items lost or doubled");
        for (Group group : Group.values()) helper.assertTrue(chestsHolding(chests, group) <= 1, group + " is in several chests " + sorted);
    }

    @GameTest(template = "empty")
    public static void sortDoesNotPromiseAnImmediateStartBeforeSubmission(GameTestHelper helper) {
        helper.assertTrue(CompanionDialogue.acknowledge(List.of(SORT)).isBlank(), "Sorting promised before the queue was checked");
        var wood = new PlannedAction("gather_wood", 0, 1);
        helper.assertTrue(CompanionDialogue.acknowledge(List.of(SORT, wood)).isBlank(), "Announced the next step before sorting");
        helper.assertTrue(CompanionDialogue.acknowledge(List.of(wood, SORT)).equals(CompanionDialogue.acknowledge(List.of(wood))),
                "A later sorting silenced the first step");
        helper.succeed();
    }

    /** The sorting waits behind another task and the player walks 40 blocks off meanwhile: the chests by the asked point are sorted. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void sortQueuedBehindAnotherTaskIsDoneWhereAsked(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        var player = helper.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        CompanionAskedPoint asked = askedAt(helper, player.position());
        link.submit(List.of(new PlannedAction("wait", 4, 1)), "gametest-sort-asked-first", () -> false);
        var notices = new ArrayList<String>();
        var report = link.submit(List.of(SORT), "gametest-sort-asked", () -> false, asked, notices::add);
        helper.assertTrue(notices.size() == 1 && notices.getFirst().contains("в очереди"), "No queue notice: " + notices);
        boolean[] away = {false};
        helper.onEachTick(() -> {
            if (!away[0]) { player.teleportTo(player.getX() + 40, player.getY(), player.getZ()); away[0] = true; }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The sorting has not run yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.join() + ")");
        });
    }

    /** Said on the road, then the player went to his chests (another request moved him): the point has no chests, so the sorting is around the player. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void askedOnTheRoadAndPlayerNowAtHisChestsSortsAroundThePlayer(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        var player = helper.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        Vec3 atChests = player.position(), road = helper.absoluteVec(new Vec3(30.5, 1, 30.5));
        player.teleportTo(road.x, road.y, road.z);
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(new PlannedAction("wait", 4, 1)), "gametest-sort-road-first", () -> false);
        var report = link.submit(List.of(SORT), "gametest-sort-road", () -> false, askedAt(helper, road));
        boolean[] back = {false};
        helper.onEachTick(() -> {
            if (!back[0]) { player.teleportTo(atChests.x, atChests.y, atChests.z); back[0] = true; }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The sorting has not run yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.join() + ")");
        });
    }

    /** A point far away and in no loaded chunk is no point: the sorting is around the player. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void askedPointFarAndUnloadedFallsBackToThePlayer(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        var notices = new ArrayList<String>();
        var asked = askedAt(helper, helper.absoluteVec(new Vec3(1000.5, 1, 1000.5)));
        var report = link.submit(List.of(SORT), "gametest-sort-asked-far", () -> false, asked, notices::add);
        helper.assertTrue(notices.equals(List.of("Проверю сундуки.")), "Unexpected notice for immediate sorting: " + notices);
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The sorting has not run yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.join() + ")");
        });
    }

    /** The player is more than 64 blocks from the asked point (with chests) when the order runs: he is the one the sorting is around, and nothing is there. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void askedPointBeyondTheCapFromThePlayerIsIgnored(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        var player = helper.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        CompanionAskedPoint asked = askedAt(helper, player.position());
        link.submit(List.of(new PlannedAction("wait", 4, 1)), "gametest-sort-cap-first", () -> false);
        var report = link.submit(List.of(SORT), "gametest-sort-cap", () -> false, asked);
        boolean[] away = {false};
        helper.onEachTick(() -> {
            if (!away[0]) { player.teleportTo(player.getX() + 70, player.getY(), player.getZ()); away[0] = true; }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The sorting has not run yet");
            link.close();
            helper.assertTrue(report.join().contains("Рядом с тобой сундуков не вижу"), "The sorting went to a point 70 blocks from the player: " + report.join());
            helper.assertTrue(totals(companion, chests).equals(before), "Items lost or doubled");
        });
    }

    /**
     * An urgent order puts the sorting aside, from the line and from the plan it is a later step of; «продолжай» is said 40 blocks off, and the chests by
     * the asked point are sorted all the same (review of #508).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void aSortingPutAsideInTheLineKeepsItsPlace(GameTestHelper helper) { putAside(helper, List.of(new PlannedAction("wait", 4, 1)), List.of(SORT)); }

    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void aSortingPutAsideWithTheRestOfAPlanKeepsItsPlace(GameTestHelper helper) { putAside(helper, List.of(new PlannedAction("wait", 4, 1), SORT)); }

    @SafeVarargs
    private static void putAside(GameTestHelper helper, List<PlannedAction>... requests) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        var player = helper.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        CompanionAskedPoint asked = askedAt(helper, player.position());
        for (var request : requests) link.submit(request, "gametest-sort-aside", () -> false, asked);
        List<java.util.concurrent.CompletableFuture<String>> report = new ArrayList<>();
        helper.runAfterDelay(8, () -> {
            link.markUrgent();
            link.cancelAll(false, false, true);
            link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-sort-aside-urgent", () -> false);
            player.teleportTo(player.getX() + 40, player.getY(), player.getZ());
        });
        helper.runAfterDelay(70, () -> report.add(link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "gametest-sort-aside-go-on", () -> false, askedAt(helper, player.position()))));
        helper.succeedWhen(() -> {
            helper.assertTrue(!report.isEmpty() && report.getFirst().isDone(), "«Продолжай» has not run yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.getFirst().join() + ")");
        });
    }

    /** «Разложи сундуки» said at two places is two requests, said twice at one place is one. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void sortsAskedAtTwoPlacesAreBothQueued(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        Vec3 base = helper.absoluteVec(new Vec3(5.5, 1, 5.5));
        List<PlannedAction> plan = List.of(SORT);
        link.submit(List.of(new PlannedAction("wait", 4, 1)), "gametest-sort-two-first", () -> false);
        link.submit(plan, "gametest-sort-two", () -> false, askedAt(helper, base));
        boolean again = link.contains(plan, askedAt(helper, base.add(2, 0, 0))), other = link.contains(plan, askedAt(helper, base.add(20, 0, 0)));
        link.cancelAll(false); link.close();
        helper.assertTrue(again, "The same request from the same place was not taken for a repeat");
        helper.assertTrue(!other, "The request from another place was taken for a repeat");
        helper.succeed();
    }

    /** The point of another dimension is no point here: the sorting is around the player. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void askedPointOfAnotherDimensionIsIgnored(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        Vec3 far = helper.absoluteVec(new Vec3(1000.5, 1, 1000.5));
        var report = link.submit(List.of(SORT), "gametest-sort-asked-nether", () -> false, new CompanionAskedPoint("minecraft:the_nether", far.x, far.y, far.z));
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The sorting has not run yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.join() + ")");
        });
    }

    /** What the model wrote in the item of the step is no point: only the port sets it. A forged point at loaded chests 19 blocks off is not obeyed. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void askedPointWrittenByTheModelIsDropped(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        Container[] decoys = {chestAt(helper, 9, 30), chestAt(helper, 12, 30)};
        decoys[0].setItem(0, new ItemStack(Items.COBBLESTONE, 64)); decoys[0].setItem(1, new ItemStack(Items.OAK_LOG, 20)); decoys[0].setItem(2, new ItemStack(Items.BREAD, 5));
        decoys[1].setItem(0, new ItemStack(Items.IRON_ORE, 8)); decoys[1].setItem(1, new ItemStack(Items.BONE, 6)); decoys[1].setItem(2, new ItemStack(Items.COBBLESTONE, 40));
        List<ItemStack> decoysBefore = snapshot(decoys);
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        var forged = new PlannedAction("sort_chests", 0, 1, askedAt(helper, helper.absoluteVec(new Vec3(12.5, 1, 30.5))).encode());
        var report = link.submit(List.of(forged), "gametest-sort-asked-forged", () -> false);
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The sorting has not run yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.join() + ")");
            List<ItemStack> now = snapshot(decoys);
            for (int i = 0; i < now.size(); i++) helper.assertTrue(ItemStack.matches(now.get(i), decoysBefore.get(i)), "The chests at the forged point were touched, cell " + i);
        });
    }

    private static Container chestAt(GameTestHelper helper, int x, int z) {
        BlockPos pos = new BlockPos(x, 1, z); helper.setBlock(pos, Blocks.CHEST); return (Container)helper.getBlockEntity(pos);
    }

    private static List<ItemStack> snapshot(Container[] chests) {
        List<ItemStack> all = new ArrayList<>();
        for (Container chest : chests) for (int slot = 0; slot < chest.getContainerSize(); slot++) all.add(chest.getItem(slot).copy());
        return all;
    }
}
