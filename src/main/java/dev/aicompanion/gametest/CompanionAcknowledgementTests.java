package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionAcknowledgement;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionSingleRouteTests.box;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Issue 13, decision 3: the canned «Сейчас сделаю» of a model plan is said when the server takes the order, not before. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAcknowledgementTests {
    private static final PlannedAction DIG = new PlannedAction("gather_dirt", 0, 3);
    private static final PlannedAction WAIT = new PlannedAction("wait", 2, 1);

    /** One model plan in the queue: what was said of it, in order, with the notices of its link. */
    private static final class Order {
        final List<String> said = new ArrayList<>();
        final CompletableFuture<String> report;
        Order(CompanionParkLink link, PlannedAction... steps) {
            report = link.submit(List.of(steps), "gametest-ack", () -> false, null, said::add,
                    new CompanionAcknowledgement(() -> said.add("ack")));
        }
    }

    private static CompanionEntity scene(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 6, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, 2, 31, Blocks.DIRT);
        return CompanionSingleRouteTests.spawn(h, 16, 3, 16);
    }

    private static void finish(GameTestHelper h, CompanionParkLink link, Order order, List<String> expected) {
        h.succeedWhen(() -> {
            h.assertTrue(order.report.isDone(), "The order is not done: " + order.said);
            h.assertTrue(order.said.equals(expected), "Said " + order.said + ", report " + order.report.join());
            link.close();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "ack_refused")
    public static void aRefusedOrderPromisesNothing(GameTestHelper h) {
        CompanionEntity c = scene(h);
        var link = CompanionMultitaskSupport.link(h, c);
        var action = new PlannedAction("equip_item", 0, 1, "minecraft:diamond_sword");
        var order = new Order(link, action);
        h.succeedWhen(() -> {
            h.assertTrue(order.report.isDone(), "Not answered");
            h.assertTrue(order.said.isEmpty(), "Promised before a refusal: " + order.said);
            h.assertTrue(!CompanionDialogue.summarize(List.of(action), order.report.join()).isBlank(), "No reason: " + order.report.join());
            link.close();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "ack_taken")
    public static void theTakenOrderIsAcknowledgedOnce(GameTestHelper h) {
        CompanionEntity c = scene(h);
        var link = CompanionMultitaskSupport.link(h, c);
        var order = new Order(link, DIG, new PlannedAction("follow", 0, 1));
        h.runAfterDelay(2, () -> {
            h.assertTrue(!order.report.isDone() && order.said.equals(List.of("ack")), "Not acknowledged on acceptance: " + order.said);
            finish(h, link, order, List.of("ack"));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "ack_line")
    public static void anOrderInLineSaysItWaits(GameTestHelper h) {
        CompanionEntity c = scene(h);
        var link = CompanionMultitaskSupport.link(h, c);
        var first = link.submit(List.of(WAIT), "gametest-ack-first", () -> false);
        var order = new Order(link, DIG);
        h.assertTrue(order.said.equals(List.of(CompanionAcknowledgement.LATER)), "In line: " + order.said);
        h.onEachTick(() -> h.assertTrue(first.isDone() || !order.said.contains("ack"), "Acknowledged before its turn"));
        finish(h, link, order, List.of(CompanionAcknowledgement.LATER, "ack"));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "ack_stop")
    public static void nothingIsAcknowledgedAfterStop(GameTestHelper h) {
        CompanionEntity c = scene(h);
        var link = CompanionMultitaskSupport.link(h, c);
        link.submit(List.of(WAIT), "gametest-ack-first", () -> false);
        var order = new Order(link, DIG);
        link.cancelAll(false, true);
        h.runAfterDelay(80, () -> finish(h, link, order, List.of(CompanionAcknowledgement.LATER)));
    }

    /** Work of his own that the queue does not hold: the order is turned away and tried again, and he says it waits. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "ack_busy")
    public static void anOrderBehindHisOwnWorkSaysItWaits(GameTestHelper h) {
        CompanionEntity c = scene(h);
        var link = CompanionMultitaskSupport.link(h, c);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var work = CompanionEvents.executeAction(player, "gather_dirt", "", 4, "auto");
        h.assertTrue(work.success() && c.busyForOrders(), "No work of his own: " + work.message());
        var order = new Order(link, DIG);
        h.runAfterDelay(2, () -> {
            h.assertTrue(order.said.equals(List.of(CompanionAcknowledgement.LATER)), "Busy: " + order.said);
            finish(h, link, order, List.of(CompanionAcknowledgement.LATER, "ack"));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "ack_given_up")
    public static void aGivenUpPartPromisesNothing(GameTestHelper h) {
        CompanionEntity c = scene(h);
        var link = CompanionMultitaskSupport.link(h, c);
        var order = new Order(link, new PlannedAction("obtain_item", 0, 1, "minecraft:bedrock"), WAIT);
        finish(h, link, order, List.of());
    }

    @GameTest(template = "empty")
    public static void onlyAPlanHoldsItsWords(GameTestHelper h) {
        var talk = new CompanionReply("Незер жаркий.", List.of());
        h.assertTrue(CompanionAcknowledgement.saidAtOnce(talk, talk.text()).equals("Незер жаркий."), "The model's own words were held");
        var plan = new CompanionReply("Ладно, жду здесь.", List.of(WAIT));
        h.assertTrue(CompanionAcknowledgement.saidAtOnce(plan, plan.text()).isEmpty(), "A plan's words were said at once");
        h.assertTrue(!CompanionDialogue.summarize(List.of(WAIT), "Такое поручение уже выполняется или стоит в очереди. Повторно не запускаю.").isBlank(),
                "A repeated order got no answer at all");
        h.succeed();
    }
}
