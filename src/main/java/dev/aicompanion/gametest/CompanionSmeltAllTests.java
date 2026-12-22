package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionFailureMessages;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionParkHold;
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
import dev.aicompanion.entity.CompanionTaskBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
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
        h.assertTrue(said.equals("Не нашёл доступного дерева для подготовки. Переплавил всего 64 из 70 «Сырое железо», осталось 6."), "Said: " + said);

        // The server's own reason stays beside the count when the smelt itself came up short.
        var all = List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron"));
        String broken = CompanionDialogue.summarize(all, "План остановлен: Переплавил всего 64 из 70 «Сырое железо», осталось 6. Печь пропала или недоступна: что в ней было, не забрать.");
        h.assertTrue(broken.contains("64 из 70") && broken.contains("Печь пропала"), "Said: " + broken);
        // What went into the fire is said aloud too.
        String burnt = CompanionDialogue.summarize(all, "Переплавил 80 «Дубовое бревно» и забрал 80 «Древесный уголь». 48 ушло на растопку. В сумке: уголь.");
        h.assertTrue(burnt.contains("48 ушло на растопку"), "Said: " + burnt);
        // The count of «пожарь мясо» names no hunt: the reason is classed as it is without it.
        String meat = "Не успел закончить работу. Остановился, вещи у меня. Переплавил всего 3 из 5 порций мяса, осталось 2.";
        h.assertTrue(CompanionFailureMessages.kind(meat) == CompanionFailureMessages.Kind.TIMEOUT, "Classed as " + CompanionFailureMessages.kind(meat));
        String lost = "Переплавил всего 3 из 5 порций мяса, осталось 2. Печь пропала или недоступна: что в ней было, не забрать.";
        h.assertTrue(CompanionFailureMessages.kind(lost) == CompanionFailureMessages.Kind.OTHER, "Classed as " + CompanionFailureMessages.kind(lost));

        // A further round: the product is in the bag, so only what would take the raw material waits for it.
        var earlier = List.of(new CompanionParkHold.Parked("minecraft:raw_iron", "", false));
        var further = List.of(new CompanionParkHold.Parked("minecraft:raw_iron", "", true));
        for (PlannedAction free : new PlannedAction[] {new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"),
                new PlannedAction("give_items", 0, 1, "all"), new PlannedAction("store_items", 0, 1, "resources"), new PlannedAction("store_items", 0, 1, "")})
            h.assertTrue(CompanionParkHold.held(List.of(free), earlier) && !CompanionParkHold.held(List.of(free), further), "Waits for the whole chain: " + free);
        for (String[] gathered : new String[][] {{"hunt_animals", "cow", "minecraft:beef"}, {"gather_stone", "", "minecraft:cobblestone"},
                {"gather_wood", "logs", "minecraft:oak_log"}, {"gather_loose", "minecraft:sand", "minecraft:sand"}})
            h.assertTrue(!CompanionParkHold.held(List.of(new PlannedAction(gathered[0], 0, 4, gathered[1])), List.of(new CompanionParkHold.Parked(gathered[2], "", true))),
                    "Gathering waits for the whole chain: " + gathered[0]);
        for (PlannedAction takes : new PlannedAction[] {new PlannedAction("verify_item", 0, 1, "minecraft:raw_iron"),
                new PlannedAction("give_items", 0, 1, "minecraft:raw_iron"), new PlannedAction("smelt_items", 0, 1, "minecraft:raw_iron")})
            h.assertTrue(CompanionParkHold.held(List.of(takes), further), "Takes the raw material of the chain: " + takes);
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
        boolean[] reloaded = {false}, counted = {false};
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
                companion[0] = c = reload(h, c);
                reloaded[0] = true;
                // The second round cooks on as nobody's: a long goal is not told that ingots are still to come.
                var state = c.batchState(second[0]);
                counted[0] = state == null || state.status() != CompanionFurnaceBatches.Status.WAITING
                        || c.batches().cookingOutputs(h.getLevel()).contains(Items.IRON_INGOT);
            }
            // He may go for the orphan by himself; otherwise he is sent.
            if (ready(c, second[0]) && !c.isWorking()) collect(h, c, second[0]);
            h.assertTrue(!c.isWorking() && c.batches().summaries().isEmpty() && count(c, Items.IRON_INGOT) == 70, "Still cooking: " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Переплавил 70 «" + name(Items.RAW_IRON) + "»") && c.getLastTaskResult().contains("забрал 70 «"), c.getLastTaskResult());
            h.assertTrue(count(c, Items.RAW_IRON) == 0 && count(c, Items.COAL) == 0, "Wrong materials: " + c.getStoredItemsSummary());
            h.assertTrue(!counted[0], "A further round counted as ingots still cooking");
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
        boolean[] orphaned = {false}, parkedAgain = {false};
        h.onEachTick(() -> {
            if (companion.batches().summaries().stream().anyMatch(batch -> batch.id() != first)) parkedAgain[0] = true;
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
            var said = companion.autonomy().said();
            h.assertTrue(parkedAgain[0] && said.stream().noneMatch(line -> line.contains("Заложил")) && said.stream().anyMatch(line -> line.contains("Переплавил")),
                    "Parked again " + parkedAgain[0] + ", said " + said);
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
        // Stands for «отдай всё»: the same rule of the hold, and nothing leaves his bag.
        var everything = new PlannedAction("verify_item", 0, 1, "all");
        List<CompletableFuture<String>> asked = new ArrayList<>();
        long[] first = {0};
        boolean[] answered = {false};
        h.onEachTick(() -> {
            for (var batch : companion.batches().summaries()) {
                if (first[0] == 0) first[0] = batch.id();
                if (batch.id() == first[0] || !asked.isEmpty()) continue;
                asked.add(link.submit(List.of(raw), "gametest-smelt-all-queue-raw", () -> false));
                asked.add(link.submit(List.of(ingots), "gametest-smelt-all-queue-ingots", () -> false));
                asked.add(link.submit(List.of(everything), "gametest-smelt-all-queue-everything", () -> false));
            }
            if (!answered[0] && !asked.isEmpty() && asked.get(1).isDone() && asked.get(2).isDone() && !smelt.isDone())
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

    /** «Сплавь всё железо» of {@code raw} pieces with a check of all the ingots after it, cut at {@code now}, then «продолжай». */
    private static void cutAndResume(GameTestHelper h, int raw, java.util.function.BiPredicate<CompanionEntity, CompanionParkLink> now) {
        cutAndResume(h, raw, true, now);
    }
    private static void cutAndResume(GameTestHelper h, int raw, boolean checked, java.util.function.BiPredicate<CompanionEntity, CompanionParkLink> now) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 64)); companion.setItem(1, new ItemStack(Items.RAW_IRON, raw - 64));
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

    /** A reload with the second round half loaded: those furnaces are a batch all the same, and the chain goes on with the bag. */
    @GameTest(template = "tall_tree", batch = "smelt_all_reload_half", timeoutTicks = 7200)
    public static void aReloadWhileAFurtherRoundIsLoadedKeepsTheChain(GameTestHelper h) {
        CompanionEntity[] companion = {setup(h, Blocks.BLAST_FURNACE)};
        companion[0].setItem(0, new ItemStack(Items.RAW_IRON, 64)); companion[0].setItem(1, new ItemStack(Items.RAW_IRON, 24));
        companion[0].setItem(2, new ItemStack(Items.COAL, 12));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion[0]), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        boolean[] reloaded = {false};
        h.onEachTick(() -> {
            if (reloaded[0] || count(companion[0], Items.IRON_INGOT) != 64 || count(companion[0], Items.RAW_IRON) != 8) return;
            companion[0] = reload(h, companion[0]);
            reloaded[0] = true;
        });
        h.succeedWhen(() -> {
            CompanionEntity c = companion[0];
            h.assertTrue(reloaded[0], "Not reloaded yet: " + c.getLastTaskResult());
            for (var batch : c.batches().summaries()) if (ready(c, batch.id()) && !c.isWorking()) collect(h, c, batch.id());
            h.assertTrue(!c.isWorking() && c.batches().summaries().isEmpty() && count(c, Items.IRON_INGOT) == 88 && inFurnaces(h, Items.RAW_IRON) == 0,
                    "Left behind: " + c.getStoredItemsSummary() + ", raw in furnaces " + inFurnaces(h, Items.RAW_IRON) + " " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Переплавил 88 «") && c.getLastTaskResult().contains("забрал 88 «"), c.getLastTaskResult());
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

    /** A furnace broken in the first round, raw material taken from another: every piece is counted, and the reason is said aloud. */
    @GameTest(template = "tall_tree", batch = "smelt_all_broken", timeoutTicks = 4800)
    public static void aFurnaceBrokenInARoundKeepsTheSum(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        int[] taken = {0};
        h.onEachTick(() -> {
            if (taken[0] > 0 || count(companion, Items.RAW_IRON) != 6) return;
            h.setBlock(new BlockPos(19, 1, 12), Blocks.AIR);
            taken[0] = ((Container) h.getBlockEntity(new BlockPos(19, 1, 13))).removeItem(0, 2).getCount();
        });
        h.succeedWhen(() -> {
            done(h, companion);
            String report = companion.getLastTaskResult();
            h.assertTrue(taken[0] == 2 && !companion.didLastTaskSucceed(), "Taken " + taken[0] + ": " + report);
            var tally = java.util.regex.Pattern.compile("Переплавил всего (\\d+) из 70 «[^»]+», осталось (\\d+)\\.").matcher(report);
            h.assertTrue(tally.find(), "No count of all 70: " + report);
            int ingots = count(companion, Items.IRON_INGOT), bag = count(companion, Items.RAW_IRON);
            h.assertTrue(Integer.parseInt(tally.group(1)) == ingots && Integer.parseInt(tally.group(2)) == 68 - ingots, "Count against the bag " + ingots + ": " + report);
            int dropped = 0;
            for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(19, 1, 16))).inflate(12)))
                if (item.getItem().is(Items.RAW_IRON) || item.getItem().is(Items.IRON_INGOT)) dropped += item.getItem().getCount();
            int sum = ingots + bag + dropped + inFurnaces(h, Items.RAW_IRON, 13) + inFurnaces(h, Items.IRON_INGOT, 13) + taken[0];
            h.assertTrue(sum == 70, "Lost or doubled: " + sum + " " + companion.getStoredItemsSummary());
            String said = CompanionDialogue.summarize(List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron")), "План остановлен: " + report);
            h.assertTrue(said.contains("Переплавил всего") && said.contains("Печь пропала"), "Said: " + said);
        });
    }

    /** Nothing smelt: the report is the reason alone, with no count of nothing. */
    @GameTest(template = "tall_tree", batch = "smelt_all_nothing", timeoutTicks = 2400)
    public static void nothingSmeltHasNoCount(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 5)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        boolean[] broken = {false};
        h.onEachTick(() -> {
            if (broken[0]) return;
            for (int z = 12; z < 20 && !broken[0]; z++)
                if (((Container) h.getBlockEntity(new BlockPos(19, 1, z))).getItem(0).is(Items.RAW_IRON)) { h.setBlock(new BlockPos(19, 1, z), Blocks.AIR); broken[0] = true; }
        });
        h.succeedWhen(() -> {
            done(h, companion);
            String report = companion.getLastTaskResult();
            h.assertTrue(broken[0] && !companion.didLastTaskSucceed() && report.startsWith("Печь пропала") && !report.contains("Переплавил"), report);
        });
    }

    /** Raw material taken out of a furnace in the last round ends the order as done, as in any round before it. */
    @GameTest(template = "tall_tree", batch = "smelt_all_raw_taken", timeoutTicks = 4800)
    public static void rawTakenFromTheLastRoundIsDoneAllTheSame(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        int[] taken = {0};
        h.onEachTick(() -> {
            if (taken[0] > 0 || count(companion, Items.IRON_INGOT) != 64) return;
            for (int z = 12; z < 20; z++) taken[0] += ((Container) h.getBlockEntity(new BlockPos(19, 1, z))).removeItem(0, 64).getCount();
        });
        h.succeedWhen(() -> {
            done(h, companion);
            String report = companion.getLastTaskResult();
            h.assertTrue(taken[0] == 6 && companion.didLastTaskSucceed(), "Taken " + taken[0] + ": " + report);
            h.assertTrue(report.contains("Переплавил 64 «") && report.contains("забрал 64 «") && report.contains("Остальное забрали из печи до меня."), report);
        });
    }

    /** The bag fills up while the first round cooks: the ingots stuck in the furnaces are smelt, only the raw material is left. */
    @GameTest(template = "tall_tree", batch = "smelt_all_stuck", timeoutTicks = 4800)
    public static void aFullBagLeavesOnlyTheRawMaterialAsLeft(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 70)); companion.setItem(1, new ItemStack(Items.COAL, 9));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        boolean[] filled = {false};
        h.onEachTick(() -> {
            if (filled[0] || count(companion, Items.RAW_IRON) != 6) return;
            for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).isEmpty()) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
            filled[0] = true;
        });
        h.succeedWhen(() -> {
            done(h, companion);
            String report = companion.getLastTaskResult();
            h.assertTrue(filled[0] && !companion.didLastTaskSucceed() && report.contains("Часть не влезла"), report);
            h.assertTrue(report.contains("Переплавил всего 64 из 70 «" + name(Items.RAW_IRON) + "», осталось 6."), report);
        });
    }

    /** Logs to charcoal with nothing else to burn: the logs that went under the furnaces are said, not passed over. */
    @GameTest(template = "tall_tree", batch = "smelt_all_own_fuel", timeoutTicks = 7200)
    public static void rawMaterialBurntAsFuelIsSaid(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 64)); companion.setItem(1, new ItemStack(Items.OAK_LOG, 64));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:oak_log", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String report = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.OAK_LOG) == 0, report + " " + companion.getStoredItemsSummary());
            h.assertTrue(report.contains("Переплавил 80 «" + name(Items.OAK_LOG) + "»") && report.contains("48 ушло на растопку."), report);
        });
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

    /** Coal for one round and a half and not a tree around: the three furnaces loaded before the fuel ran out are collected all the same. */
    @GameTest(template = "tall_tree", batch = "smelt_all_dry_loaded", timeoutTicks = 4800)
    public static void aRoundHalfLoadedWhenTheFuelRunsOutIsCollected(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.BLAST_FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 64)); companion.setItem(1, new ItemStack(Items.RAW_IRON, 64));
        companion.setItem(2, new ItemStack(Items.COAL, 11));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        long work = companion.activeWorkId();
        // The order's own end: his walk for the furnaces later takes its place as the last result.
        CompanionActionResult[] ended = {null};
        h.onEachTick(() -> { if (ended[0] == null) ended[0] = companion.workResult(work); });
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(ended[0] != null && !ended[0].success() && ended[0].message().contains(" из 128 "), "Report: " + ended[0]);
            h.assertTrue(companion.batches().summaries().isEmpty() && count(companion, Items.IRON_INGOT) == 88 && count(companion, Items.RAW_IRON) == 40
                    && inFurnaces(h, Items.RAW_IRON) == 0 && inFurnaces(h, Items.IRON_INGOT) == 0,
                    "Left in the furnaces: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
        });
    }

    /** A further round of one kind of meat: the pieces of the round before are in the bag, so a request for them does not wait. */
    @GameTest(template = "tall_tree", batch = "smelt_all_meat_in_bag", timeoutTicks = 4800)
    public static void aFurtherRoundOfOneMeatHasItsProductInTheBag(GameTestHelper h) {
        CompanionEntity companion = setup(h, Blocks.SMOKER);
        companion.setItem(0, new ItemStack(Items.BEEF, 64)); companion.setItem(1, new ItemStack(Items.BEEF, 6)); companion.setItem(2, new ItemStack(Items.COAL, 10));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:meat", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        long first = companion.activeWorkId();
        companion.markParkable(first);
        long[] second = {0};
        h.succeedWhen(() -> {
            if (second[0] == 0) {
                h.assertTrue(ready(companion, first), "First round not ready: " + companion.batchState(first));
                second[0] = collect(h, companion, first);
                companion.markParkable(second[0]);
            }
            var batches = companion.batches().summaries();
            h.assertTrue(batches.size() == 1 && batches.getFirst().id() == second[0] && count(companion, Items.COOKED_BEEF) == 64, "Second round not parked: " + batches);
            h.assertTrue(batches.getFirst().further() && batches.getFirst().productInBag(), "The cooked beef in the bag is waited for: " + batches);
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

    /** The meat of the next kind leaves the bag before he loads it: it was never cooked, so it is not counted. */
    @GameTest(template = "tall_tree", batch = "smelt_all_kind_gone", timeoutTicks = 2400)
    public static void aKindOfMeatNeverLoadedIsNotCounted(GameTestHelper h) {
        meatGoneBetweenRounds(h, 10, 3, Items.PORKCHOP, "Пожарил и забрал 10 порций мяса (видов: 1)");
    }

    /** The rest of a kind already cooked leaves the bag: that kind is counted all the same. */
    @GameTest(template = "tall_tree", batch = "smelt_all_rest_gone", timeoutTicks = 4800)
    public static void aKindCookedInAnEarlierRoundIsCounted(GameTestHelper h) {
        meatGoneBetweenRounds(h, 70, 0, Items.BEEF, "Пожарил и забрал 64 порций мяса (видов: 1)");
    }

    /** «Пожарь мясо», and {@code gone} is taken from the bag as soon as he starts on the next round. */
    private static void meatGoneBetweenRounds(GameTestHelper h, int beef, int pork, Item gone, String said) {
        CompanionEntity companion = setup(h, Blocks.SMOKER);
        companion.setItem(0, new ItemStack(Items.BEEF, Math.min(beef, 64))); companion.setItem(1, new ItemStack(Items.BEEF, Math.max(0, beef - 64)));
        companion.setItem(2, new ItemStack(Items.PORKCHOP, pork)); companion.setItem(3, new ItemStack(Items.COAL, 10));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:meat", PlannedAction.ALL_CARRIED).success(), "Smelt order not accepted");
        boolean[] taken = {false};
        h.onEachTick(() -> {
            if (taken[0] || !companion.getLastTaskResult().contains("Пожарил одну часть") || count(companion, gone) == 0) return;
            for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(gone)) companion.setItem(slot, ItemStack.EMPTY);
            taken[0] = true;
        });
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(taken[0] && companion.didLastTaskSucceed() && companion.getLastTaskResult().contains(said), companion.getLastTaskResult());
        });
    }

    private static CompanionEntity reload(GameTestHelper h, CompanionEntity c) {
        var player = owner(h, c);
        var saved = new CompoundTag(); c.saveWithoutId(saved);
        c.discard();
        CompanionEntity back = AICompanionMod.COMPANION.get().create(h.getLevel()); back.load(saved);
        h.assertTrue(h.getLevel().addFreshEntity(back), "Not back in the world");
        CompanionEvents.getOwnedCompanion(player);
        return back;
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
    private static int inFurnaces(GameTestHelper h, Item item) { return inFurnaces(h, item, 12); }
    private static int inFurnaces(GameTestHelper h, Item item, int from) {
        int count = 0;
        for (int z = from; z < 20; z++) {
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
