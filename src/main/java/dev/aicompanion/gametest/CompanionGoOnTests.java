package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionGoOn;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMultitaskSupport.*;

/** «Продолжай» to one who is at work (play of 22.12): he dropped the iron he was digging for «У меня нет сохранённой цели». */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoOnTests {
    private static final int ORES = 4;

    private static CompanionEntity miner(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        for (int i = 0; i < ORES; i++) h.setBlock(new BlockPos(20, 1, 14 + i), Blocks.COAL_ORE);
        return companion;
    }

    /** At work with nothing put aside he says what he does; the work is the same one and is done to the end. */
    @GameTest(template = "tall_tree", batch = "go_on_work", timeoutTicks = 1200)
    public static void goOnToOneAtWorkLeavesTheWork(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        h.assertTrue(CompanionGoOn.answer(player, false) == null, "Idle, he said he had not stopped");
        CompanionParkLink link = link(h, companion);
        var report = link.submit(List.of(new PlannedAction("mine_ore", 0, ORES, "coal")), "gametest-go-on", () -> false);
        boolean[] asked = {false};
        h.succeedWhen(() -> {
            if (!asked[0]) {
                h.assertTrue(companion.hasActiveWorkOrder(), "He does not work: " + companion.getLastTaskResult());
                long work = companion.activeWorkId();
                String answer = CompanionGoOn.answer(player, true);
                h.assertTrue(answer != null && answer.startsWith("Я и не бросал. Сейчас"), "Not what he does: " + answer);
                h.assertTrue(companion.activeWorkId() == work && companion.hasActiveWorkOrder(), "The word touched his work");
                asked[0] = true;
            }
            h.assertTrue(report.isDone() && count(companion, Items.COAL) >= ORES, "Not mined: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** Between two steps of a plan there is no work, yet the plan runs; a long goal that was put aside gets the word instead, work or not. */
    @GameTest(template = "tall_tree", batch = "go_on_goal", timeoutTicks = 200)
    public static void goOnGoesToTheGoalPutAside(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        h.assertTrue("Я и не бросал.".equals(CompanionGoOn.answer(player, true)), "Between two steps: " + CompanionGoOn.answer(player, true));
        h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1).success(), "No long goal");
        h.assertTrue(CompanionEvents.executeAction(player, "goal_defer", "", 1).success(), "The goal was not put aside");
        var work = CompanionEvents.executeAction(player, "mine_ore", "coal", ORES);
        h.assertTrue(work.success() && companion.hasActiveWorkOrder(), "He does not work: " + work.message());
        String answer = CompanionGoOn.answer(player, true);
        h.assertTrue(answer == null, "The goal put aside was not offered the word: " + answer);
        CompanionEvents.executeAction(player, "goal_cancel", "", 1);
        h.assertTrue(CompanionGoOn.answer(player, true) != null, "Cancelled, the goal still holds the word");
        h.succeed();
    }
}
