package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFurnaceBatches;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** «Сплавь всё»: a stack a round until the bag has none, one count over all of them. Eight fast furnaces keep a round short. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSmeltAllTests {
    @GameTest(template = "empty")
    public static void theWordsOfSmeltingEverything(GameTestHelper h) {
        for (String[] order : new String[][] {{"Олег, сплавь всё железо", "minecraft:raw_iron"}, {"сплавь всю медь, пожалуйста", "minecraft:raw_copper"}}) {
            PlannedAction action = CompanionWorkCommands.parse(order[0], "Олег");
            h.assertTrue(action != null && action.type().equals("smelt_items") && action.item().equals(order[1]) && action.count() == PlannedAction.ALL_CARRIED, order[0] + ": " + action);
        }
        // The words the direct command does not take go to the model, which has to answer with a plan.
        for (String order : new String[] {"Сплавь всё сырое железо", "сплавь всё железо, что есть"})
            h.assertTrue(OpenRouterClient.requiresAction(order), "Not an order: " + order);
        PlannedAction five = CompanionWorkCommands.parse("сплавь 5 железа", "Олег");
        h.assertTrue(five != null && five.count() == 5, "A named number changed: " + five);
        for (String other : new String[] {"не сплавь всё железо", "сплавь всё железо и сложи в сундук"})
            h.assertTrue(CompanionWorkCommands.parse(other, "Олег") == null, "Taken as the command: " + other);

        var mine = new CompanionReply("ок", List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore")));
        h.assertTrue(CompanionPlanRequirements.apply("добудь железо и сплавь", mine).actions().stream().anyMatch(step -> step.type().equals("smelt_items")
                && step.item().equals("minecraft:raw_iron") && step.count() == PlannedAction.ALL_CARRIED), "«Сплавь» lost after the ore");
        h.assertTrue(CompanionPlanRequirements.apply("добудь железо, только не сплавь", mine).actions().stream().noneMatch(step -> step.type().equals("smelt_items")), "Smelted against «не»");

        // The server owns the deadline of «всё»; a named number keeps the client's limit.
        h.assertTrue(CompanionServerPlanPort.limitSeconds(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")) == 0, "«Всё» has a client limit");
        h.assertTrue(CompanionServerPlanPort.limitSeconds(new PlannedAction("smelt_items", 0, 64, "minecraft:raw_iron")) > 64 * 10, "A named number lost its limit");

        String said = CompanionDialogue.summarize(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")),
                "План остановлен: Не нашёл доступного дерева для подготовки. Вещи сохранил. Переплавил всего 64 из 70 «Сырое железо», осталось 6.");
        h.assertTrue(said.equals("Переплавил всего 64 из 70 «Сырое железо», осталось 6. Топить больше нечем."), "Said: " + said);
        h.succeed();
    }

    /** A named number is one round of that many, the rest stays in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void aNamedNumberStartsNoSecondRound(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 8)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", 5).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && !companion.getLastTaskResult().contains("всего"), companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 5 && count(companion, Items.RAW_IRON) == 3, "Wrong amount: " + companion.getStoredItemsSummary());
        });
    }

    /** The second round parks, the world is reloaded while it cooks: the collection still counts the first round, and nothing doubles. */
    @GameTest(template = "tall_tree", timeoutTicks = 7200)
    public static void everythingKeepsOneCountOverParkingAndReload(GameTestHelper h) {
        CompanionEntity[] companion = {setup(h, Blocks.BLAST_FURNACE)};
        companion[0].setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion[0].setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion[0]), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        long first = companion[0].activeWorkId();
        companion[0].markParkable(first);
        long[] second = {0};
        boolean[] reloaded = {false};
        h.succeedWhen(() -> {
            CompanionEntity c = companion[0];
            if (second[0] == 0) {
                h.assertTrue(ready(c, first), "First round not ready: " + c.batchState(first));
                second[0] = collect(h, c, first);
                c.markParkable(second[0]);
            }
            if (!reloaded[0]) {
                CompanionActionResult parked = c.workResult(second[0]);
                h.assertTrue(parked != null && parked.status() == CompanionActionResult.Status.PARKED, "Second round not parked: " + parked);
                h.assertTrue(count(c, Items.IRON_INGOT) == 64 && count(c, Items.RAW_IRON) == 0, "First round: " + c.getStoredItemsSummary());
                var player = owner(h, c);
                var saved = new CompoundTag(); c.saveWithoutId(saved);
                c.discard();
                companion[0] = c = AICompanionMod.COMPANION.get().create(h.getLevel()); c.load(saved);
                h.assertTrue(h.getLevel().addFreshEntity(c), "Not back in the world");
                CompanionEvents.getOwnedCompanion(player);
                reloaded[0] = true;
            }
            // He may go for the orphan by himself; otherwise he is sent.
            if (ready(c, second[0]) && !c.isWorking()) collect(h, c, second[0]);
            h.assertTrue(!c.isWorking() && c.batches().summaries().isEmpty() && count(c, Items.IRON_INGOT) == 70, "Still cooking: " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Переплавил 70 «" + name(Items.RAW_IRON) + "»") && c.getLastTaskResult().contains("забрал 70 «"), c.getLastTaskResult());
            h.assertTrue(count(c, Items.RAW_IRON) == 0 && count(c, Items.COAL) == 0, "Wrong materials: " + c.getStoredItemsSummary());
        });
    }

    /** Coal for the first round only and not a tree around: what is done and what is left is said, and the rest stays raw. */
    @GameTest(template = "tall_tree", batch = "smelt_all_dry", timeoutTicks = 4800)
    public static void fuelRunsOutHalfWayAndBothCountsAreSaid(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 8));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Переплавил всего 64 из 70 «" + name(Items.RAW_IRON) + "», осталось 6."),
                    companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 64 && count(companion, Items.RAW_IRON) == 6, "Lost or doubled: " + companion.getStoredItemsSummary());
        });
    }

    /** «Стой» while the second round cooks: the report counts both rounds, and every piece is in the bag or in a furnace. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void stopInTheSecondRoundLosesNothing(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        long work = companion.activeWorkId();
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            if (stopped[0] || count(companion, Items.IRON_INGOT) < 64 || inFurnaces(h, Items.RAW_IRON) == 0) return;
            CompanionEvents.executeAction(owner(h, companion), "stop", "", 1);
            stopped[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] && !companion.isWorking(), "No second round yet: " + companion.getLastTaskResult());
            CompanionActionResult result = companion.workResult(work);
            h.assertTrue(result != null && result.status() == CompanionActionResult.Status.CANCELLED && result.message().contains("Переплавил всего 64 из 70"), "Report: " + result);
            int iron = count(companion, Items.RAW_IRON) + count(companion, Items.IRON_INGOT) + inFurnaces(h, Items.RAW_IRON) + inFurnaces(h, Items.IRON_INGOT);
            h.assertTrue(iron == 70, "Iron lost or duplicated: " + iron);
        });
    }

    /** «Пожарь мясо» of everything: more than a stack of one kind is cooked whole before the next kind. */
    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void everyPieceOfEveryMeatIsCooked(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.SMOKER);
        companion.setItem(0, new ItemStack(Items.BEEF, 64)); companion.setItem(1, new ItemStack(Items.BEEF, 6));
        companion.setItem(2, new ItemStack(Items.PORKCHOP, 2)); companion.setItem(3, new ItemStack(Items.COAL, 10));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:meat", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Пожарил и забрал 72 порций мяса (видов: 2)"), companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 70 && count(companion, Items.COOKED_PORKCHOP) == 2, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** The player takes ready ingots out of a furnace: smelt all the same, so the next round starts; «забрал» counts what came to his hands. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void productTakenByThePlayerStartsTheNextRoundAllTheSame(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        int[] loadedFor = {0}, taken = {0};
        h.onEachTick(() -> {
            // All of round one is in the furnaces and he has had time to read their output.
            if (taken[0] > 0 || count(companion, Items.RAW_IRON) != 6 || ++loadedFor[0] < 20) return;
            for (int z = 12; z < 20 && taken[0] == 0; z++) {
                Container oven = (Container) h.getBlockEntity(new BlockPos(19, 1, z));
                if (oven.getItem(2).getCount() >= 2) taken[0] = oven.removeItem(2, 2).getCount();
            }
        });
        h.succeedWhen(() -> {
            done(h, companion);
            String report = companion.getLastTaskResult();
            h.assertTrue(taken[0] == 2 && companion.didLastTaskSucceed(), "Taken " + taken[0] + ": " + report);
            h.assertTrue(report.contains("Переплавил 70 «") && report.contains("забрал 68 «") && report.contains("Остальное забрали из печи до меня."), report);
            h.assertTrue(count(companion, Items.IRON_INGOT) == 68 && count(companion, Items.RAW_IRON) == 0, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** What was left for round two is gone from the bag before he loads it: the order is done, not failed. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void rawGoneFromTheBagBetweenRoundsIsNoFailure(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        boolean[] gone = {false};
        h.onEachTick(() -> {
            if (gone[0] || !companion.getLastTaskResult().contains("закладываю остальное")) return;
            for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(Items.RAW_IRON)) companion.setItem(slot, ItemStack.EMPTY);
            gone[0] = true;
        });
        h.succeedWhen(() -> {
            done(h, companion);
            String report = companion.getLastTaskResult();
            h.assertTrue(gone[0] && companion.didLastTaskSucceed() && report.contains("Переплавил 64 «") && report.contains("забрал 64 «"), report);
            h.assertTrue(count(companion, Items.IRON_INGOT) == 64 && count(companion, Items.RAW_IRON) == 0, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** «Забери своё железо» for an abandoned «всё»: he stands by the batch asked for, the next round parks as any long smelt does. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void aCollectionSentForParksItsNextRound(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        long first = companion.activeWorkId();
        companion.markParkable(first);
        long[] second = {0};
        h.succeedWhen(() -> {
            if (second[0] == 0) {
                h.assertTrue(ready(companion, first), "First round not ready: " + companion.batchState(first));
                companion.batches().orphan(first);
                CompanionActionResult started = CompanionEvents.executeAction(owner(h, companion), "collect_smelt", "minecraft:iron_ingot", 1);
                h.assertTrue(started.success(), "Collection refused: " + started);
                second[0] = companion.activeWorkId();
            }
            CompanionActionResult parked = companion.workResult(second[0]);
            h.assertTrue(parked != null && parked.status() == CompanionActionResult.Status.PARKED, "Second round not parked: " + parked + " " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 64, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** He goes for an abandoned batch by himself far from the area of his deeds: the next round takes the furnaces he emptied, not a new one. */
    @GameTest(template = "tall_tree", batch = "smelt_all_deed", timeoutTicks = 7200)
    public static void aDeedFarFromItsAreaUsesTheSameFurnaces(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        for (int z = 12; z < 20; z++) h.setBlock(new BlockPos(19, 1, z), Blocks.AIR);
        for (int z = 19; z < 27; z++) h.setBlock(new BlockPos(27, 1, z), Blocks.BLAST_FURNACE);
        // The area of his deeds is remembered in the far corner, further than the leash from every furnace.
        var home = companion.position();
        var corner = h.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 2.5));
        companion.teleportTo(corner.x, corner.y, corner.z);
        CompanionEvents.executeAction(owner(h, companion), "autonomy", "on", 1);
        CompanionEvents.executeAction(owner(h, companion), "autonomy", "off", 1);
        companion.teleportTo(home.x, home.y, home.z);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9)); companion.setItem(2, new ItemStack(Items.FURNACE));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        long first = companion.activeWorkId();
        companion.markParkable(first);
        boolean[] orphaned = {false};
        h.onEachTick(() -> {
            if (orphaned[0] || !ready(companion, first)) return;
            companion.batches().orphan(first);
            orphaned[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(orphaned[0] && !companion.isWorking() && companion.batches().summaries().isEmpty() && count(companion, Items.IRON_INGOT) == 70,
                    "Still cooking: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            int furnaces = 0;
            for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++)
                if (h.getBlockState(new BlockPos(x, 1, z)).is(Blocks.FURNACE) || h.getBlockState(new BlockPos(x, 1, z)).is(Blocks.BLAST_FURNACE)) furnaces++;
            h.assertTrue(furnaces == 8 && count(companion, Items.FURNACE) == 1, "A new furnace: " + furnaces + " set down, " + companion.getStoredItemsSummary());
        });
    }

    /** The coal would do for a stack, not for all 70 pieces: no smoker is made of the logs the later round needs as fuel. */
    @GameTest(template = "tall_tree", batch = "smelt_all_smoker", timeoutTicks = 2400)
    public static void noSmokerFromTheFuelOfALaterRound(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.FURNACE);
        h.setBlock(new BlockPos(16, 1, 14), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.BEEF, 64)); companion.setItem(1, new ItemStack(Items.BEEF, 6));
        companion.setItem(2, new ItemStack(Items.COAL, 8)); companion.setItem(3, new ItemStack(Items.OAK_LOG, 4)); companion.setItem(4, new ItemStack(Items.FURNACE));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:meat", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(count(companion, Items.BEEF) == 6, "Round one not loaded: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_LOG) == 4 && count(companion, Items.SMOKER) == 0 && count(companion, Items.FURNACE) == 1, "Bag: " + companion.getStoredItemsSummary());
            for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.assertTrue(!h.getBlockState(new BlockPos(x, 1, z)).is(Blocks.SMOKER), "A smoker was set down");
            CompanionEvents.executeAction(owner(h, companion), "stop", "", 1);
        });
    }

    /**
     * Through the queue, as the player's orders go: while a further round cooks, a request for the product runs at once from the bag, one for
     * the raw material still waits, and the smelt ends with one report.
     */
    @GameTest(template = "tall_tree", batch = "smelt_all_queue", timeoutTicks = 6000)
    public static void aFurtherRoundHoldsTheRawMaterialOnly(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        CompanionParkLink link = link(h, companion);
        var smelt = link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")), "gametest-smelt-all-queue", () -> false);
        var ingots = new PlannedAction("verify_item", 0, 64, "minecraft:iron_ingot");
        var raw = new PlannedAction("verify_item", 0, 1, "minecraft:raw_iron");
        List<CompletableFuture<String>> asked = new ArrayList<>();
        long[] first = {0};
        boolean[] answered = {false};
        h.onEachTick(() -> {
            for (var batch : companion.batches().summaries()) {
                if (first[0] == 0) first[0] = batch.id();
                if (batch.id() == first[0] || !asked.isEmpty()) continue;
                asked.add(link.submit(List.of(raw), "gametest-smelt-all-queue-raw", () -> false));
                asked.add(link.submit(List.of(ingots), "gametest-smelt-all-queue-ingots", () -> false));
            }
            if (!answered[0] && !asked.isEmpty() && asked.get(1).isDone() && !smelt.isDone())
                answered[0] = link.tasks().stream().anyMatch(task -> task.steps().getFirst().equals(raw) && task.status() == CompanionTaskQueue.Status.QUEUED);
        });
        h.succeedWhen(() -> {
            h.assertTrue(smelt.isDone(), "Smelt still running: " + link.tasks() + " " + companion.getLastTaskResult());
            h.assertTrue(answered[0], "The ingots waited for the whole chain, or the raw material did not: " + link.tasks());
            String report = smelt.join();
            h.assertTrue(report.contains("Переплавил 70 «") && report.indexOf("Переплавил") == report.lastIndexOf("Переплавил") && !report.contains("Заложил"), report);
            h.assertTrue(count(companion, Items.IRON_INGOT) == 70 && companion.batches().summaries().isEmpty(), "Bag: " + companion.getStoredItemsSummary());
            link.close();
        });
    }

    /** An urgent order while the second round cooks: «продолжай» goes for that round, not for the batch of the first one. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_parked", timeoutTicks = 6000)
    public static void aCutWhileTheSecondRoundCooksIsTakenUpAgain(GameTestHelper h) {
        List<Long> batches = new ArrayList<>();
        cutAndResume(h, (companion, link) -> {
            for (var batch : companion.batches().summaries()) if (!batches.contains(batch.id())) batches.add(batch.id());
            return batches.size() == 2 && link.tasks().getFirst().status() == CompanionTaskQueue.Status.WAITING;
        });
    }

    /** The same before the second round is loaded: no batch is left to collect, so «продолжай» smelts what the bag still holds. */
    @GameTest(template = "tall_tree", batch = "smelt_all_cut_loading", timeoutTicks = 6000)
    public static void aCutBeforeTheSecondRoundParksSmeltsTheRest(GameTestHelper h) {
        cutAndResume(h, (companion, link) -> companion.getLastTaskResult().contains("закладываю остальное"));
    }

    /** «Сплавь всё железо» with a check of all 70 ingots after it, cut at {@code now}, then «продолжай». */
    private static void cutAndResume(GameTestHelper h, java.util.function.BiPredicate<CompanionEntity, CompanionParkLink> now) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        CompanionParkLink link = link(h, companion);
        var smelt = link.submit(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron"),
                new PlannedAction("verify_item", 0, 70, "minecraft:iron_ingot")), "gametest-smelt-all-cut", () -> false);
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
            h.assertTrue(count(companion, Items.IRON_INGOT) == 70 && count(companion, Items.RAW_IRON) == 0 && companion.batches().summaries().isEmpty(),
                    "Left behind: " + companion.getStoredItemsSummary() + " " + report);
            link.close();
        });
    }

    private static CompanionParkLink link(GameTestHelper h, CompanionEntity companion) {
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        return link;
    }

    /** A floor, the companion with his mock owner, and eight furnaces of one kind in a row. */
    private static CompanionEntity setup(GameTestHelper h, Block furnace) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int z = 12; z < 20; z++) h.setBlock(new BlockPos(19, 1, z), furnace);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        return companion;
    }
    private static net.minecraft.server.level.ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }
    private static boolean ready(CompanionEntity companion, long batch) {
        var state = companion.batchState(batch);
        return state != null && state.status() == CompanionFurnaceBatches.Status.READY;
    }
    private static long collect(GameTestHelper h, CompanionEntity companion, long batch) {
        CompanionActionResult started = CompanionEvents.executeAction(owner(h, companion), "collect_smelt", String.valueOf(batch), 1);
        h.assertTrue(started.success(), "Collection refused: " + started);
        return companion.activeWorkId();
    }
    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
    }
    private static String name(Item item) { return new ItemStack(item).getHoverName().getString(); }
    private static int inFurnaces(GameTestHelper h, Item item) {
        int count = 0;
        for (int z = 12; z < 20; z++) {
            Container oven = (Container) h.getBlockEntity(new BlockPos(19, 1, z));
            for (int slot = 0; slot < oven.getContainerSize(); slot++) if (oven.getItem(slot).is(item)) count += oven.getItem(slot).getCount();
        }
        return count;
    }
    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
