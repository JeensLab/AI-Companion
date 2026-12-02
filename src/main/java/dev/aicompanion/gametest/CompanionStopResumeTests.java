package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFurnaceBatches;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static dev.aicompanion.gametest.CompanionMultitaskSupport.*;

import java.util.List;

/** «Стой» in the middle of a smelt, then «продолжай» or «забери своё железо»: he goes back for what he left in the furnace (play of 30.11). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStopResumeTests {
    /** «Продолжай» after «стой» sends him for the smelt still cooking; he waits it out at the furnace and tells what he took. */
    @GameTest(template = "tall_tree", batch = "stop_resume", timeoutTicks = 3600)
    public static void resumeAfterStayCollectsTheSmelt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos furnace = new BlockPos(19, 1, 16); h.setBlock(furnace, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-stop-resume", () -> false);
        int[] stage = {0};
        h.succeedWhen(() -> {
            if (stage[0] == 0) {
                h.assertTrue(status(link, "smelt_items") == CompanionTaskQueue.Status.WAITING, "Not parked yet: " + companion.getLastTaskResult());
                link.cancelAll(false);
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "wait", "", 1).success(), "«Стой» was refused");
                var batch = batchState(companion);
                h.assertTrue(batch != null && batch.orphan() && batch.status() == CompanionFurnaceBatches.Status.WAITING, "Not an orphan still cooking: " + batch);
                var resumed = CompanionEvents.executeAction(owner(h, companion), "goal_resume", "", 1);
                h.assertTrue(resumed.status() == dev.aicompanion.entity.CompanionActionResult.Status.ACCEPTED, "«Продолжай» did not send him: " + resumed.message());
                stage[0] = 1;
            }
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 4 && container(h, furnace).isEmpty() && companion.batches().summaries().isEmpty(),
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(companion.autonomyLine().contains("забрал 4"), "He did not tell the end: " + companion.autonomy().said());
            link.close();
        });
    }

    /**
     * «Забери своё …» through the queue while the orphan still cooks: he stands by it and takes it, it is not parked again as a smelt he just
     * loaded (review); another product named finds nothing.
     */
    @GameTest(template = "tall_tree", batch = "stop_resume", timeoutTicks = 3600)
    public static void collectOrderStandsByCookingOrphan(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos furnace = new BlockPos(19, 1, 16); h.setBlock(furnace, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-stop-collect", () -> false);
        java.util.concurrent.CompletableFuture<?>[] order = {null};
        h.succeedWhen(() -> {
            if (order[0] == null) {
                h.assertTrue(status(link, "smelt_items") == CompanionTaskQueue.Status.WAITING, "Not parked yet: " + companion.getLastTaskResult());
                link.cancelAll(false);
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "wait", "", 1).success(), "«Стой» was refused");
                var other = CompanionEvents.executeAction(owner(h, companion), "collect_smelt", "minecraft:iron_ingot", 1);
                h.assertTrue(!other.success(), "He went for iron that is not there: " + other.message());
                order[0] = link.submit(List.of(new PlannedAction("collect_smelt", 0, 1, "minecraft:cooked_beef")), "gametest-stop-collect-order", () -> false);
            }
            h.assertTrue(companion.batches().summaries().stream().noneMatch(b -> !b.orphan()), "Parked again as the order's: " + companion.batches().summaries());
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 4 && container(h, furnace).isEmpty() && companion.batches().summaries().isEmpty() && order[0].isDone(),
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(!String.valueOf(companion.getLastTaskResult()).contains("Заложил"), "Told a smelt he did not load: " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** The words: his «продолжай, что ты там делал» is the resume, «забери своё железо» his smelt, a bare «забери из печи» stays the take from a furnace. */
    @GameTest(template = "tall_tree", batch = "stop_resume", timeoutTicks = 200)
    public static void resumeAndCollectWords(GameTestHelper h) {
        String resume = "companion goal resume", collect = "companion collect";
        String[][] routes = {{"Всё, продолжай, что ты там делал?", resume}, {"продолжай то, что начал", resume}, {"Олег, продолжи что делал", resume},
                {"забери своё железо", collect + " minecraft:iron_ingot"}, {"Олег, забери свои слитки", collect}, {"забери плавку", collect}, {"забери свое из печи", collect},
                {"забери свою плавку, пожалуйста", collect}, {"забери своё золото из печки", collect + " minecraft:gold_ingot"}};
        for (String[] route : routes) {
            String routed = CompanionLocalCommands.route(route[0], "Олег");
            h.assertTrue(route[1].equals(routed), "«" + route[0] + "» went to " + routed + ", not " + route[1]);
        }
        for (String other : new String[] {"забери из печи", "не продолжай, что ты делал", "забери железо из сундука", "забери своё железо из сундука",
                "забери свои слитки с земли", "забери своё"})
            h.assertTrue(!String.valueOf(CompanionLocalCommands.route(other, "Олег")).startsWith(collect) && !resume.equals(CompanionLocalCommands.route(other, "Олег")),
                    "«" + other + "» went to " + CompanionLocalCommands.route(other, "Олег"));
        var step = CompanionLocalCommands.action(collect + " minecraft:iron_ingot");
        h.assertTrue(step.type().equals("collect_smelt") && step.item().equals("minecraft:iron_ingot"), "Collect is not the smelt collection: " + step);
        CompanionEntity companion = setup(h);
        var none = CompanionEvents.executeAction(owner(h, companion), "collect_smelt", "", 1);
        h.assertTrue(!none.success() && none.message().contains("нет моей плавки"), "No smelt, yet: " + none.message());
        h.succeed();
    }
}
