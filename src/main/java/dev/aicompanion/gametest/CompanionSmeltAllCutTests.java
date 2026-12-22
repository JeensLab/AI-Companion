package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAutonomy;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFurnaceBatches;
import dev.aicompanion.entity.CompanionTaskBoard;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static dev.aicompanion.gametest.CompanionSmeltAllTests.*;

/** «Сплавь всё» cut short: a stop, a cancel or an urgent order in the middle of the chain, and «продолжай» after it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSmeltAllCutTests {
    /** An urgent order while the second round cooks: «продолжай» goes for that round, not for the batch of the first one. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_parked", timeoutTicks = 6000)
    public static void aCutWhileTheSecondRoundCooksIsTakenUpAgain(GameTestHelper h) {
        List<Long> batches = new ArrayList<>();
        cutAndResume(h, 70, (companion, link) -> {
            for (var batch : companion.batches().summaries()) if (!batches.contains(batch.id())) batches.add(batch.id());
            return batches.size() == 2 && link.tasks().getFirst().status() == CompanionTaskQueue.Status.WAITING;
        });
    }

    /** The same before the second round is loaded: no batch is left to collect, so «продолжай» smelts what the bag still holds. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_loading", timeoutTicks = 6000)
    public static void aCutBeforeTheSecondRoundParksSmeltsTheRest(GameTestHelper h) {
        cutAndResume(h, 70, (companion, link) -> companion.getLastTaskResult().contains("закладываю остальное"));
    }

    /** One order with no step after it, cut between its rounds (a wood trip is the long case of it): «продолжай» smelts the rest all the same. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_one_step", timeoutTicks = 6000)
    public static void aOneStepSmeltCutBetweenRoundsKeepsItsRest(GameTestHelper h) {
        cutAndResume(h, 70, false, (companion, link) -> companion.getLastTaskResult().contains("закладываю остальное"));
    }

    /** The same with two furnaces of the second round loaded and one to go: they are a batch, and «продолжай» takes it up. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_half", timeoutTicks = 7200)
    public static void aCutWhileTheSecondRoundIsLoadedIsTakenUpAgain(GameTestHelper h) {
        cutAndResume(h, 88, (companion, link) -> count(companion, Items.IRON_INGOT) == 64 && count(companion, Items.RAW_IRON) == 8);
    }

    /**
     * One order with no step after it, cut while round one cooks parked and the bag holds more: the batch is the order now. Nothing is
     * put aside, «продолжай» goes for that batch, and no further furnace is set down for what is in the bag.
     */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_one_step_parked", timeoutTicks = 6000)
    public static void aOneStepSmeltCutWhileItCooksIsItsBatch(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 64)); companion.setItem(1, new ItemStack(Items.RAW_IRON, 6));
        companion.setItem(2, new ItemStack(Items.COAL, 12)); companion.setItem(3, new ItemStack(Items.FURNACE));
        cutOneStepAndResume(h, companion, 70, link -> !link.tasks().isEmpty() && link.tasks().getFirst().status() == CompanionTaskQueue.Status.WAITING, false);
    }

    /** The same with round one loaded and not parked, two pieces cook too quickly for that: «иди сюда», then «продолжай» collects them. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_first", timeoutTicks = 2400)
    public static void aFirstRoundCutAtItsFurnaceIsCollectedOnContinue(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 2)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        companion.setItem(2, new ItemStack(Items.FURNACE));
        cutOneStepAndResume(h, companion, 2, link -> count(companion, Items.RAW_IRON) == 0 && inFurnaces(h, Items.RAW_IRON) == 2, true);
    }

    private static void cutOneStepAndResume(GameTestHelper h, CompanionEntity companion, int raw,
            java.util.function.Predicate<CompanionParkLink> now, boolean come) {
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")), "gametest-smelt-all-one", () -> false);
        List<String> lines = CompanionStopResumeTests.spoken(h, companion);
        int[] since = {-1};
        h.onEachTick(() -> {
            h.assertTrue(!String.valueOf(lines).contains("Отложил:"), "Put aside as well as parked: " + lines);
            h.assertTrue(count(companion, Items.FURNACE) == 1, "A second smelt beside the loaded one: " + companion.getLastTaskResult());
            if (since[0] < 0) {
                if (!now.test(link)) return;
                link.markUrgent();
                link.cancelAll(false, false, true);
                if (come) h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "come", "", 1).success(), "The call was refused");
                since[0] = 0;
            } else if (++since[0] == 40) {
                h.assertTrue(!companion.batches().summaries().isEmpty(), "No batch to collect: " + companion.getStoredItemsSummary());
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-smelt-all-one-resume", () -> false);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(since[0] > 40 && !companion.isWorking() && companion.batches().summaries().isEmpty() && count(companion, Items.IRON_INGOT) == raw
                    && count(companion, Items.RAW_IRON) == 0, "Left behind: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** Two of the four furnaces of round one loaded, a step after it: «продолжай» collects those two and smelts the rest, one chain. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_first_half", timeoutTicks = 6000)
    public static void aCutWhileTheFirstRoundIsLoadedIsTakenUpAgain(GameTestHelper h) {
        cutAndResume(h, 30, (companion, link) -> count(companion, Items.RAW_IRON) == 14);
    }

    /** A batch of a named number is another order: it does not stand for «всё», which smelts what the bag holds. */
    @GameTest(template = "tall_tree", batch = "smelt_all_numbered_batch", timeoutTicks = 2400)
    public static void aNamedNumbersBatchIsNotTheRestOfEverything(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 14)); companion.setItem(1, new ItemStack(Items.COAL, 3));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", 8).success(), "Smelt order not accepted");
        long work = companion.activeWorkId();
        companion.markDeedParkable(work);
        var all = List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron"));
        h.succeedWhen(() -> {
            h.assertTrue(companion.batchState(work) != null && !companion.isWorking(), "Not parked yet: " + companion.getLastTaskResult());
            companion.deferPlan(all, companion.planDeferToken());
            var steps = companion.takeDeferredPlan();
            h.assertTrue(steps.equals(all), "Rest: " + steps);
        });
    }

    /** «Сплавь всё железо» of {@code raw} pieces with a check of all the ingots after it, cut at {@code now}, then «продолжай». */
    private static void cutAndResume(GameTestHelper h, int raw, java.util.function.BiPredicate<CompanionEntity, CompanionParkLink> now) {
        cutAndResume(h, raw, true, now);
    }
    private static void cutAndResume(GameTestHelper h, int raw, boolean checked, java.util.function.BiPredicate<CompanionEntity, CompanionParkLink> now) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, Math.min(raw, 64))); companion.setItem(1, new ItemStack(Items.RAW_IRON, Math.max(raw - 64, 0)));
        companion.setItem(2, new ItemStack(Items.COAL, 12));
        CompanionParkLink link = link(h, companion);
        var all = new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron");
        var smelt = link.submit(checked ? List.of(all, new PlannedAction("verify_item", 0, raw, "minecraft:iron_ingot")) : List.of(all),
                "gametest-smelt-all-cut", () -> false);
        List<CompletableFuture<String>> resumed = new ArrayList<>();
        int[] since = {-1};
        h.onEachTick(() -> {
            if (since[0] < 0) {
                if (smelt.isDone() || !now.test(companion, link)) return;
                link.markUrgent();
                link.cancelAll(false, false, true);
                since[0] = 0;
            } else if (++since[0] == 40) resumed.add(link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-smelt-all-resume", () -> false));
        });
        h.succeedWhen(() -> {
            h.assertTrue(!resumed.isEmpty() && resumed.getFirst().isDone(), "Not resumed yet: " + link.tasks() + " " + companion.getLastTaskResult());
            String report = resumed.getFirst().join();
            h.assertTrue(!report.contains("План остановлен:"), report);
            h.assertTrue(count(companion, Items.IRON_INGOT) == raw && count(companion, Items.RAW_IRON) == 0 && companion.batches().summaries().isEmpty(),
                    "Left behind: " + companion.getStoredItemsSummary() + " " + report);
            link.close();
        });
    }

    /** «Стоп» ends the chain: the walk after it only collects what is in the furnaces, and the rest stays raw. */
    @GameTest(template = "tall_tree", batch = "smelt_all_stop", timeoutTicks = 4800)
    public static void aStopEndsTheChain(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")), "gametest-smelt-all-stop", () -> false);
        boolean[] stopped = {false};
        h.succeedWhen(() -> {
            if (!stopped[0]) {
                h.assertTrue(!link.tasks().isEmpty() && link.tasks().getFirst().status() == CompanionTaskQueue.Status.WAITING, "Not parked yet: " + companion.getLastTaskResult());
                link.cancelAll(false);
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "stop", "", 1).success(), "The stop was refused");
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "follow", "", 1).success(), "The call was refused");
                stopped[0] = true;
            }
            h.assertTrue(!companion.isWorking() && companion.batches().summaries().isEmpty() && count(companion, Items.IRON_INGOT) == 64,
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.RAW_IRON) == 6 && inFurnaces(h, Items.RAW_IRON) == 0, "He went on after «стоп»: " + companion.getStoredItemsSummary());
            h.assertTrue(companion.getLastTaskResult().contains("Переплавил 64 «"), companion.getLastTaskResult());
            link.close();
        });
    }

    /** «Хватит, просто будь рядом» while his own smelt of all the iron cooks its first round: he collects that round, the rest stays raw. */
    @GameTest(template = "tall_tree", batch = "smelt_all_own_off_parked", timeoutTicks = 4800)
    public static void switchingHisDeedsOffEndsHisParkedChain(GameTestHelper h) { ownSmeltSwitchedOff(h, true); }

    /** The same said while he still loads that round. */
    @GameTest(template = "tall_tree", batch = "smelt_all_own_off_loading", timeoutTicks = 4800)
    public static void switchingHisDeedsOffEndsTheChainHeLoads(GameTestHelper h) { ownSmeltSwitchedOff(h, false); }

    private static void ownSmeltSwitchedOff(GameTestHelper h, boolean parked) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        // Wood, stone and a pickaxe enough: of his own deeds only the smelting is left.
        companion.setItem(0, new ItemStack(Items.OAK_LOG, CompanionAutonomy.WOOD_STOCK)); companion.setItem(1, new ItemStack(Items.COBBLESTONE, CompanionAutonomy.STONE_STOCK));
        companion.setItem(2, new ItemStack(Items.STONE_PICKAXE)); companion.setItem(3, new ItemStack(Items.COAL, 16));
        companion.setItem(4, new ItemStack(Items.RAW_IRON, 64)); companion.setItem(5, new ItemStack(Items.RAW_IRON, 6));
        companion.autonomy().setEnabled(true);
        boolean[] off = {false};
        h.onEachTick(() -> {
            if (off[0] || inFurnaces(h, Items.RAW_IRON) == 0) return;
            boolean waiting = companion.batches().summaries().stream().anyMatch(CompanionFurnaceBatches.Summary::orphan);
            if (waiting != parked) return;
            off[0] = true;
            h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "autonomy", "off", 1).success(), "Not switched off");
        });
        h.succeedWhen(() -> {
            h.assertTrue(off[0] && !companion.isWorking() && companion.batches().summaries().isEmpty() && inFurnaces(h, Items.RAW_IRON) == 0,
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            int ingots = count(companion, Items.IRON_INGOT), raw = count(companion, Items.RAW_IRON);
            h.assertTrue(ingots > 0 && raw >= 6 && ingots + raw == 70, "He went on after the switch: " + companion.getStoredItemsSummary());
        });
    }

    /** The player's own «сплавь всё железо» goes on after «просто будь рядом», while the queue waits for it. */
    @GameTest(template = "tall_tree", batch = "smelt_all_order_off", timeoutTicks = 6000)
    public static void switchingHisDeedsOffLeavesThePlayersChain(GameTestHelper h) { orderedSmeltSwitchedOff(h, false); }

    /** Nor does it end one cut by an urgent order, which nobody waits for any more. */
    @GameTest(template = "tall_tree", batch = "smelt_all_order_cut_off", timeoutTicks = 6000)
    public static void switchingHisDeedsOffLeavesThePlayersCutChain(GameTestHelper h) { orderedSmeltSwitchedOff(h, true); }

    private static void orderedSmeltSwitchedOff(GameTestHelper h, boolean cut) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 64)); companion.setItem(1, new ItemStack(Items.RAW_IRON, 6)); companion.setItem(2, new ItemStack(Items.COAL, 9));
        companion.autonomy().setEnabled(true);
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")), "gametest-smelt-all-order-off", () -> false);
        boolean[] off = {false};
        h.onEachTick(() -> {
            if (off[0] || link.tasks().isEmpty() || link.tasks().getFirst().status() != CompanionTaskQueue.Status.WAITING) return;
            off[0] = true;
            if (cut) { link.markUrgent(); link.cancelAll(false, false, true); }
            h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "autonomy", "off", 1).success(), "Not switched off");
        });
        h.succeedWhen(() -> {
            h.assertTrue(off[0] && !companion.isWorking() && companion.batches().summaries().isEmpty() && count(companion, Items.IRON_INGOT) == 70,
                    "The order was not finished: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** «Прервать дело» in the tasks window on a smelt that no request of the queue holds: a cancel all the same, the chain ends. */
    @GameTest(template = "tall_tree", batch = "smelt_all_button", timeoutTicks = 4800)
    public static void theCancelButtonEndsTheChain(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 64)); companion.setItem(1, new ItemStack(Items.RAW_IRON, 24));
        companion.setItem(2, new ItemStack(Items.COAL, 12));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        boolean[] cancelled = {false};
        h.onEachTick(() -> {
            if (cancelled[0] || count(companion, Items.IRON_INGOT) != 64 || count(companion, Items.RAW_IRON) != 8) return;
            CompanionTaskBoard.control(owner(h, companion), CompanionTaskBoard.read(owner(h, companion)), "cancel_work");
            cancelled[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(cancelled[0] && !companion.isWorking() && companion.batches().summaries().isEmpty() && inFurnaces(h, Items.RAW_IRON) == 0,
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 80 && count(companion, Items.RAW_IRON) == 8, "He went on after the cancel: " + companion.getStoredItemsSummary());
        });
    }

    /**
     * «Отмена» with a further round in the furnaces releases it, as any smelt of a cancelled order: nothing goes for it later. A few
     * pieces cook too quickly to park, so the smelt's own work loads the next round, and the queue's task owns no batch for it.
     */
    @GameTest(template = "tall_tree", batch = "smelt_all_cancel_half", timeoutTicks = 4800)
    public static void aPlayersCancelReleasesTheRoundBeingLoaded(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.SMOKER);
        companion.setItem(0, new ItemStack(Items.PORKCHOP, 3)); companion.setItem(1, new ItemStack(Items.BEEF, 2)); companion.setItem(2, new ItemStack(Items.COAL, 4));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:meat")), "gametest-smelt-all-cancel", () -> false);
        int[] since = {-1};
        h.onEachTick(() -> {
            if (since[0] >= 0) since[0]++;
            else if (count(companion, Items.COOKED_PORKCHOP) == 3 && count(companion, Items.BEEF) == 0) { link.cancelAll(false, true); since[0] = 0; }
        });
        h.succeedWhen(() -> {
            h.assertTrue(since[0] >= 40, "Not cancelled yet: " + companion.getLastTaskResult());
            h.assertTrue(!companion.isWorking() && companion.batches().summaries().isEmpty(), "Still his to collect: " + companion.batches().summaries());
            h.assertTrue(inFurnaces(h, Items.BEEF) + inFurnaces(h, Items.COOKED_BEEF) == 2 && count(companion, Items.COOKED_BEEF) == 0,
                    "Lost or doubled: " + companion.getStoredItemsSummary());
            link.close();
        });
    }

    /** A collection of «всё» cut once more, its batch gone: «продолжай» smelts what the bag holds, or drops the step when it holds none. */
    @GameTest(template = "tall_tree", batch = "smelt_all_rest", timeoutTicks = 200)
    public static void aCollectionNamedByItsProductWithNoBatchLeftSmeltsTheRest(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        var collect = new PlannedAction("collect_smelt", 0, PlannedAction.ALL_CARRIED, "minecraft:iron_ingot", "minecraft:raw_iron");
        var check = new PlannedAction("verify_item", 0, 70, "minecraft:iron_ingot");
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 6));
        companion.deferPlan(List.of(collect, check), companion.planDeferToken());
        var steps = companion.takeDeferredPlan();
        h.assertTrue(steps.equals(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron"), check)), "Rest: " + steps);
        companion.setItem(0, ItemStack.EMPTY);
        companion.deferPlan(List.of(collect, check), companion.planDeferToken());
        steps = companion.takeDeferredPlan();
        h.assertTrue(steps.equals(List.of(check)), "Rest with an empty bag: " + steps);
        h.succeed();
    }

    /** «Прервать дело» on other work while a queued «всё» cooks: that work alone is cancelled, the chain smelts the whole stock. */
    @GameTest(template = "tall_tree", batch = "smelt_all_other_cancel", timeoutTicks = 4800)
    public static void theCancelOfOtherWorkLeavesTheQueuedChain(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        CompanionParkLink link = link(h, companion);
        var smelt = link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")), "gametest-smelt-all-other", () -> false);
        boolean[] cancelled = {false};
        h.onEachTick(() -> {
            if (cancelled[0] || companion.isWorking() || link.tasks().getFirst().status() != CompanionTaskQueue.Status.WAITING) return;
            h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "come", "", 1).success() && companion.activeWorkId() > 0, "No other work");
            CompanionTaskBoard.control(owner(h, companion), CompanionTaskBoard.read(owner(h, companion)), "cancel_work");
            h.assertTrue(!companion.isWorking(), "Not cancelled");
            cancelled[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(cancelled[0] && smelt.isDone(), "Smelt still running: " + link.tasks() + " " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 70 && smelt.join().contains("Переплавил 70 «"), "The chain ended early: " + smelt.join());
            link.close();
        });
    }

    /** «Отменить» in the tasks window on «забери своё железо»: the chain of that batch ends, what is in the furnaces is only collected. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cancel_collect", timeoutTicks = 4800)
    public static void aPlayersCancelOfACollectionByNameEndsItsChain(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        long first = companion.activeWorkId();
        companion.markParkable(first);
        CompanionParkLink link = link(h, companion);
        boolean[] asked = {false}, cancelled = {false};
        h.onEachTick(() -> {
            if (!asked[0]) {
                if (!ready(companion, first)) return;
                companion.batches().orphan(first);
                link.submit(List.of(new PlannedAction("collect_smelt", 0, 1, "minecraft:iron_ingot")), "gametest-smelt-all-collect", () -> false);
                asked[0] = true;
            } else if (!cancelled[0] && companion.isWorking()) cancelled[0] = link.cancel(link.tasks().getFirst().id());
        });
        h.succeedWhen(() -> {
            h.assertTrue(cancelled[0] && !companion.isWorking() && companion.batches().summaries().isEmpty() && count(companion, Items.IRON_INGOT) == 64,
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.RAW_IRON) == 6 && inFurnaces(h, Items.RAW_IRON) == 0, "He went on after the cancel: " + companion.getStoredItemsSummary());
            link.close();
        });
    }

    /** A further round the smelt's own work was loading when he was called away: «продолжай» collects it instead of smelting an empty bag. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_own", timeoutTicks = 1200)
    public static void aCutRoundOfTheSmeltsOwnWorkIsCollectedOnContinue(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.SMOKER);
        companion.setItem(0, new ItemStack(Items.PORKCHOP, 2)); companion.setItem(1, new ItemStack(Items.BEEF, 2)); companion.setItem(2, new ItemStack(Items.COAL, 4));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:meat"),
                new PlannedAction("verify_item", 0, 2, "minecraft:cooked_beef")), "gametest-smelt-all-own", () -> false);
        List<CompletableFuture<String>> resumed = new ArrayList<>();
        int[] since = {-1};
        h.onEachTick(() -> {
            if (since[0] < 0) {
                if (count(companion, Items.COOKED_PORKCHOP) != 2 || count(companion, Items.BEEF) != 0) return;
                link.markUrgent();
                link.cancelAll(false, false, true);
                since[0] = 0;
            } else if (++since[0] == 40) resumed.add(link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-smelt-all-own-resume", () -> false));
        });
        h.succeedWhen(() -> {
            h.assertTrue(!resumed.isEmpty() && resumed.getFirst().isDone(), "Not resumed yet: " + link.tasks() + " " + companion.getLastTaskResult());
            String report = resumed.getFirst().join();
            h.assertTrue(!report.contains("План остановлен:") && count(companion, Items.COOKED_BEEF) == 2 && companion.batches().summaries().isEmpty(),
                    "Left behind: " + companion.getStoredItemsSummary() + " " + report);
            link.close();
        });
    }
}
