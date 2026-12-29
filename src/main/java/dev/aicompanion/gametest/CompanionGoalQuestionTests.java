package dev.aicompanion.gametest;

import static dev.aicompanion.gametest.CompanionUrgentOrderTests.WANTED;
import static dev.aicompanion.gametest.CompanionUrgentOrderTests.count;
import static dev.aicompanion.gametest.CompanionUrgentOrderTests.owner;
import static dev.aicompanion.gametest.CompanionUrgentOrderTests.setup;
import static dev.aicompanion.gametest.CompanionUrgentOrderTests.vein;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** «Как там цель?» during a dig: answered at once, unless an order about the goal is still in line before it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoalQuestionTests {
    /** «Как там цель?» during a dig is answered at once and leaves the dig alone: not queued behind it, not refused when asked again. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void theGoalQuestionIsAnsweredDuringTheDig(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        vein(helper);
        ServerPlayer player = owner(helper, companion);
        var goal = CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1);
        helper.assertTrue(goal.success(), "No long goal: " + goal.message());
        CompanionParkLink link = new CompanionParkLink();
        link.bind(helper.getLevel().getServer(), player.getUUID());
        var dig = link.submit(List.of(new PlannedAction("gather_stone", 0, WANTED)), "goal-question-dig", () -> false);
        var asks = new java.util.ArrayList<java.util.concurrent.CompletableFuture<String>>();
        long[] asked = {-1, 0};
        String[] trace = {""};
        boolean[] checked = {false};
        // onEachTick, not succeedWhen: a late answer must fail the test, not be waited for.
        helper.onEachTick(() -> {
            if (asked[0] < 0) {
                if (count(companion, Items.COBBLESTONE) < 1) return;
                asked[0] = helper.getTick();
                asked[1] = companion.activeWorkId();
                trace[0] = companion.diagnosticTrace();
                for (int i = 0; i < 2; i++) asks.add(link.submit(List.of(new PlannedAction("goal_status", 0, 1)), "goal-question", () -> false));
            }
            if (checked[0] || helper.getTick() - asked[0] < 20) return;
            checked[0] = true;
            helper.assertTrue(asks.stream().allMatch(java.util.concurrent.CompletableFuture::isDone), "The question waits for the dig");
            helper.assertTrue(!dig.isDone() && companion.activeWorkId() == asked[1], "The question touched the dig: " + companion.getLastTaskResult());
            helper.assertTrue(asks.stream().allMatch(ask -> ask.join().startsWith("Цель «")), "Not the status: " + asks.stream().map(java.util.concurrent.CompletableFuture::join).toList());
            helper.assertTrue(companion.diagnosticTrace().equals(trace[0]), "The dig's journal trace went to the question");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(checked[0] && dig.isDone(), "Still digging: " + companion.getLastTaskResult());
            helper.assertTrue(count(companion, Items.COBBLESTONE) >= WANTED, "The dig was cut short: " + dig.join());
            CompanionEvents.executeAction(player, "goal_cancel", "", 1);
            link.close();
        });
    }

    /** A goal promised during the dig is still in line: the question after it must not deny it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void theGoalQuestionWaitsForAPromisedGoal(GameTestHelper helper) {
        questionBehind(helper, false);
    }

    /** «Отмени цель» is still in line behind the dig: the question after it must not report the goal as live. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void theGoalQuestionWaitsForTheCancel(GameTestHelper helper) {
        questionBehind(helper, true);
    }

    private static void questionBehind(GameTestHelper helper, boolean cancel) {
        CompanionEntity companion = setup(helper);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        vein(helper);
        ServerPlayer player = owner(helper, companion);
        if (cancel) {
            var goal = CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1);
            helper.assertTrue(goal.success(), "No long goal: " + goal.message());
        }
        CompanionParkLink link = new CompanionParkLink();
        link.bind(helper.getLevel().getServer(), player.getUUID());
        var dig = link.submit(List.of(new PlannedAction("gather_stone", 0, WANTED)), "goal-order-dig", () -> false);
        var order = new java.util.ArrayList<java.util.concurrent.CompletableFuture<String>>();
        helper.succeedWhen(() -> {
            if (order.isEmpty()) {
                helper.assertTrue(count(companion, Items.COBBLESTONE) >= 1, "Not digging yet");
                order.add(link.submit(List.of(cancel ? new PlannedAction("goal_cancel", 0, 1) : new PlannedAction("pursue_goal", 0, 1, "gear_up")), "goal-order", () -> false));
                order.add(link.submit(List.of(new PlannedAction("goal_status", 0, 1)), "goal-question", () -> false));
                helper.assertTrue(!order.getFirst().isDone(), "The goal order did not wait for the dig");
            }
            helper.assertTrue(dig.isDone() && order.stream().allMatch(java.util.concurrent.CompletableFuture::isDone), "Still working: " + companion.getLastTaskResult());
            String answer = order.getLast().join();
            helper.assertTrue(cancel ? answer.contains("отменена") : answer.startsWith("Цель «"), "The answer ran ahead of the goal order: " + answer);
            CompanionEvents.executeAction(player, "goal_cancel", "", 1);
            link.close();
        });
    }
}
