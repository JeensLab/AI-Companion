package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAskedPoint;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionSortGroups.Group;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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

    /** The sorting waits behind another task and the player walks 40 blocks off meanwhile: the chests by the asked point are sorted. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void sortQueuedBehindAnotherTaskIsDoneWhereAsked(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        var player = helper.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        CompanionAskedPoint asked = askedAt(helper, player.position());
        link.submit(List.of(new PlannedAction("wait", 4, 1)), "gametest-sort-asked-first", () -> false);
        var report = link.submit(List.of(SORT), "gametest-sort-asked", () -> false, asked);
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

    /** A step that moves him before the sorting makes the asked point stale: the sorting is where the player is then, as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void sortAfterAMovingStepIgnoresTheAskedPoint(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        var report = link.submit(List.of(new PlannedAction("come", 0, 1), SORT), "gametest-sort-asked-after-come", () -> false,
                askedAt(helper, helper.absoluteVec(new Vec3(1000.5, 1, 1000.5))));
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The plan has not finished yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.join() + ")");
        });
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

    /** What the model wrote in the item of the step is no point: only the port sets it. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void askedPointWrittenByTheModelIsDropped(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container[] chests = mixedThree(helper);
        Map<Item, Integer> before = totals(companion, chests);
        CompanionParkLink link = new CompanionParkLink(); link.bind(helper.getLevel().getServer(), companion.getOwnerId());
        Vec3 far = helper.absoluteVec(new Vec3(1000.5, 1, 1000.5));
        var forged = new PlannedAction("sort_chests", 0, 1, askedAt(helper, far).encode());
        var report = link.submit(List.of(forged), "gametest-sort-asked-forged", () -> false);
        helper.succeedWhen(() -> {
            helper.assertTrue(report.isDone(), "The sorting has not run yet");
            link.close();
            assertSorted(helper, companion, chests, before, "(report: " + report.join() + ")");
        });
    }
}
