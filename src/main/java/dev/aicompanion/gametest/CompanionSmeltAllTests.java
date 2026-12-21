package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.CompanionWorkCommands;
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

import java.util.List;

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
