package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;

/**
 * «Выкопай всю руду», «набери всю воду» (ticket 52): «всё» is no number but the end of what there is — the reachable ore of the kind in
 * honest sight while the bag has room, and every empty bucket of his. Without the word the order keeps its count.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineAllTests {
    static final int SURFACE = 6; // feet level above the top layer of the buried arena
    private static final String NO_MORE = "Больше доступной руды «железная руда» рядом нет.";

    /** Twenty two iron ore in the face of a wall: all of them, past the sixteen of one order, and the end is a success. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void allTheOreInSightIsMinedPastSixteen(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 1, 2, 11, 21);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && result.message().startsWith("Добыл 22 блока ") && result.message().contains(NO_MORE),
                    "Not all of it: " + result);
            String heard = heard(result.message());
            h.assertTrue("Готово, накопал железа: 22 блока руды. Больше доступной рядом нет.".equals(heard), "Heard: " + heard);
            h.assertTrue(count(companion, Items.RAW_IRON) == 22, "Raw iron: " + companion.getStoredItemsSummary());
            for (BlockPos ore : ores) h.assertTrue(h.getBlockState(ore).isAir(), "Ore left at " + ore);
        });
    }

    /** The ten minutes of an order run from the last ore block mined: a time almost spent at the start still ends with all of it. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void everyOreBlockMinedRenewsTheTimeOfAnOrderForAll(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, 1, 2, 11, 21);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        deadlineIn(h, companion, 300);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 22,
                    count(companion, Items.RAW_IRON) + " of 22 | " + companion.getLastTaskResult());
        });
    }

    /** Nothing in sight: the honest refusal of any order, with nothing dug, and the line the player hears says he found none. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void allWithNothingInSightIsTheHonestRefusal(GameTestHelper h) {
        CompanionEntity companion = buried(h);
        BlockPos ore = new BlockPos(16, 3, 23); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().startsWith("Добыл 0 блоков «железная руда»")
                    && result.message().contains("Не вижу рядом руды"), "Result: " + result);
            String said = CompanionDialogue.summarize(List.of(new PlannedAction("mine_ore", 0, PlannedAction.ALL_CARRIED, "minecraft:iron_ore")),
                    "План остановлен: " + result.message());
            h.assertTrue("Не нашёл железа поблизости.".equals(said), "Heard: " + said);
            h.assertTrue(h.getBlockState(ore).is(Blocks.IRON_ORE), "Ore taken");
            for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) for (int y = 1; y < SURFACE; y++)
                h.assertTrue(!h.getBlockState(new BlockPos(x, y, z)).isAir(), "Dug at " + x + "," + y + "," + z);
        });
    }

    /** One ore in the wall and one he sees on a pillar too high for him: the order ends, with what he got and what he could not reach. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void anOreOutOfReachStillEndsAnOrderForAll(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos near = new BlockPos(20, 2, 16), high = new BlockPos(24, 9, 16);
        h.setBlock(near, Blocks.IRON_ORE);
        for (int y = 1; y < high.getY(); y++) h.setBlock(new BlockPos(high.getX(), y, high.getZ()), Blocks.BEDROCK);
        h.setBlock(high, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.contains("Добыл 1 блок ") && said.contains(NO_MORE)
                    && said.contains("К 1 не нашёл безопасного хода"), "Result: " + said);
            String heard = heard(said);
            h.assertTrue("Готово, накопал железа — один блок руды. До остальной руды («железная руда») не докопаться безопасно.".equals(heard), "Heard: " + heard);
            h.assertTrue(h.getBlockState(high).is(Blocks.IRON_ORE) && h.getBlockState(near).isAir(), "Wrong ore taken");
        });
    }

    /** Room in the bag for two more raw iron: the order for all ends there, done, and says why the rest stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aFullBagEndsAnOrderForAllAsDone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 2, 2, 13, 19);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 62));
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.contains("Добыл 2 блока ") && said.contains("В сумке больше нет места, остальную руду оставил."),
                    "Result: " + said);
            String heard = CompanionDialogue.summarize(List.of(new PlannedAction("mine_ore", 0, PlannedAction.ALL_CARRIED, "minecraft:iron_ore")), said);
            h.assertTrue("Готово, накопал железа: 2 блока руды. Сумка забита, остальную оставил.".equals(heard), "Heard: " + heard);
            h.assertTrue(count(companion, Items.RAW_IRON) == 64 && ores.stream().filter(ore -> h.getBlockState(ore).is(Blocks.IRON_ORE)).count() == 5,
                    "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** «Ко мне» in the middle: the rest put aside is still all of it, through a save and a load too. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void anOrderForAllPutAsideResumesAsAll(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 2, 2, 11, 21);
        ores.addAll(face(h, 3, 3, 11, 21));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionEntity[] current = {companion};
        int[] stage = {0};
        h.onEachTick(() -> {
            if (stage[0] != 0 || count(companion, Items.RAW_IRON) < 2) return;
            stage[0] = 1;
            CompanionEvents.executeAction(player, "come", "", 1);
            CompoundTag data = new CompoundTag();
            companion.saveWithoutId(data);
            boolean saved = "mine_ore".equals(data.getString("ParkedAction")) && data.getInt("ParkedCount") == PlannedAction.ALL_CARRIED;
            companion.discard();
            h.runAfterDelay(1, () -> {
                CompanionEntity replacement = AICompanionMod.COMPANION.get().create(h.getLevel());
                replacement.load(data);
                h.getLevel().addFreshEntity(replacement);
                current[0] = replacement;
                stage[0] = saved ? 2 : -1;
            });
        });
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(stage[0] >= 0, "The order for all was not saved as one: " + companion.getLastTaskResult());
            h.assertTrue(stage[0] == 2, "Not reloaded yet");
            done(h, current[0]);
            h.assertTrue(count(current[0], Items.RAW_IRON) == ores.size(), count(current[0], Items.RAW_IRON) + " of " + ores.size() + " | " + current[0].getLastTaskResult());
        });
    }

    /** The stone over an ore at his feet does not fit the bag: that ore is left, the open ones are still taken while their drop fits. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aFullBagForTheStoneInTheWayLeavesOnlyThatOre(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos low = new BlockPos(20, 1, 16);
        h.setBlock(low, Blocks.IRON_ORE);
        List<BlockPos> open = face(h, 2, 2, 12, 13);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 10));
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.contains("Добыл 2 блока ") && said.contains("В сумке больше нет места, остальную руду оставил."),
                    "Result: " + said);
            h.assertTrue(count(companion, Items.RAW_IRON) == 12 && h.getBlockState(low).is(Blocks.IRON_ORE)
                    && open.stream().allMatch(ore -> h.getBlockState(ore).isAir()), "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** A vein that runs out of the zone of the order: followed to its edge and no further. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void anOrderForAllFollowsAVeinNoFurtherThanItsZone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        companion.moveTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(16.5, 1, 4.5)));
        // Four blocks to the side: z = 19 is the last one within the sixteen of where the order starts.
        h.setBlock(new BlockPos(20, 1, 23), Blocks.STONE);
        List<BlockPos> vein = face(h, 2, 2, 16, 23);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.contains("Добыл 4 блока "), "Result: " + said);
            for (int i = 0; i < vein.size(); i++) h.assertTrue(h.getBlockState(vein.get(i)).is(Blocks.IRON_ORE) == i >= 4, "Wrong at " + vein.get(i));
        });
    }

    /** The pickaxe breaks and there is no wood for another: what was mined is kept in the end of the order. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aPickaxeWornOutKeepsWhatAnOrderForAllMined(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, 2, 2, 14, 19);
        ItemStack worn = new ItemStack(Items.STONE_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 2);
        companion.setItemSlot(EquipmentSlot.MAINHAND, worn);
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.startsWith("Добыл 2 блока ") && said.contains("Кирки не осталось"), "Result: " + said);
            String heard = heard(said);
            h.assertTrue("Готово, накопал железа: 2 блока руды. Кирки не осталось, новую сделать не получилось.".equals(heard), "Heard: " + heard);
        });
    }

    /** The iron pickaxe of an order for all the gold breaks and there is no iron for another: the gold mined is kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aWornPickaxeWithNoIronForAnotherKeepsTheGold(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, Blocks.GOLD_ORE, 2, 2, 14, 19);
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 2);
        companion.setItemSlot(EquipmentSlot.MAINHAND, worn);
        h.assertTrue(companion.startWork("mine_ore", "gold", PlannedAction.ALL_CARRIED).success(), "Order for all the gold not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.startsWith("Добыл 2 блока «золотая руда»") && said.contains("Кирки не осталось"), "Result: " + said);
            h.assertTrue(count(companion, Items.RAW_GOLD) == 2, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** «Выкопай всю руду» is an order for each kind: one that is not in sight does not stop the others, first or last. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aKindNotInSightDoesNotStopTheNextOne(GameTestHelper h) {
        oneKindMissing(h, all("iron"), all("coal"));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aLastKindNotInSightIsNoFailureOfThePlan(GameTestHelper h) {
        oneKindMissing(h, all("coal"), all("iron"));
    }

    private static void oneKindMissing(GameTestHelper h, PlannedAction first, PlannedAction second) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> coal = face(h, Blocks.COAL_ORE, 2, 2, 14, 16);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var plan = plan(h, companion, first, second);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(!report.contains("План остановлен") && report.contains("Добыл 3 блока «угольная руда»")
                    && report.contains("Добыл 0 блоков «железная руда»"), "Report: " + report);
            h.assertTrue(coal.stream().allMatch(ore -> h.getBlockState(ore).isAir()), "Coal left");
            String heard = CompanionDialogue.summarize(List.of(first, second), report);
            h.assertTrue("Готово, накопал угля: 3 блока руды. Больше доступной рядом нет. Железа не нашёл.".equals(heard), "Heard: " + heard);
        });
    }

    /** No kind at all in sight: still the refusal, and the report names each. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void noKindInSightIsStillARefusal(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var plan = plan(h, companion, all("iron"), all("coal"));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(report.contains("План остановлен: Добыл 0 блоков «угольная руда»") && report.contains("«железная руда»"), "Report: " + report);
        });
    }

    /** «Ко мне», «продолжай» in a plan: the ore step goes on as all of it, and the plan after it. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void anOrderForAllInAPlanPutAsideResumesAsAll(GameTestHelper h) {
        putAsideInAPlan(h, (companion, iron) -> count(companion, Items.RAW_IRON) >= 1 && iron.stream().anyMatch(ore -> !h.getBlockState(ore).isAir()));
    }

    /** Called away with the last ore just broken: the resumed step finds nothing more and is done with what it had mined. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void putAsideWithItsOreAllTakenTheStepIsDoneNotFailed(GameTestHelper h) {
        putAsideInAPlan(h, (companion, iron) -> companion.isWorking() && "IRON".equals(String.valueOf(work(companion, "ore")))
                && iron.stream().allMatch(ore -> h.getBlockState(ore).isAir()));
    }

    private static void putAsideInAPlan(GameTestHelper h, BiPredicate<CompanionEntity, List<BlockPos>> callAway) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> iron = face(h, 2, 2, 12, 15), coal = face(h, Blocks.COAL_ORE, 2, 2, 18, 20);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(all("iron"), all("coal")), "gametest-mine-all-park", () -> false);
        List<CompletableFuture<String>> orders = new ArrayList<>();
        h.onEachTick(() -> {
            if (orders.isEmpty()) {
                if (!callAway.test(companion, iron)) return;
                link.cancelAll(false, false, true);
                orders.add(link.submit(List.of(new PlannedAction("come", 0, 1)), "gametest-mine-all-come", () -> false));
            } else if (orders.size() == 1 && orders.getFirst().isDone())
                orders.add(link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-mine-all-resume", () -> false));
        });
        h.succeedWhen(() -> {
            h.assertTrue(orders.size() == 2 && orders.getLast().isDone(), "Not resumed yet: " + companion.getLastTaskResult());
            String report = orders.getLast().join();
            h.assertTrue(!report.contains("План остановлен") && report.contains("Добыл 4 блока «железная руда»")
                    && report.contains("Добыл 3 блока «угольная руда»"), "Report: " + report);
            h.assertTrue(count(companion, Items.RAW_IRON) == 4 && count(companion, Items.COAL) >= 3, "Bag: " + companion.getStoredItemsSummary());
            for (List<BlockPos> ores : List.of(iron, coal)) for (BlockPos ore : ores) h.assertTrue(h.getBlockState(ore).isAir(), "Ore left at " + ore);
        });
    }

    /** Nothing left to dig for the order (the bag is full): a call away does not put it aside, and a plan goes on without its step. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aDoneOrderForAllIsNotPutAside(GameTestHelper h) {
        CompanionEntity companion = bagForTwoMore(h);
        // A one-time check: its failure is kept and asserted on every tick after.
        String[] wrong = {null};
        boolean[] checked = {false};
        h.onEachTick(() -> {
            if (checked[0] || !companion.isWorking() || !Boolean.TRUE.equals(work(companion, "oreDone"))) return;
            checked[0] = true;
            if (companion.parkWork(false)) { wrong[0] = "A finished order was put aside"; return; }
            if (!companion.parkWork(true)) { wrong[0] = "The step of a plan was not noted"; return; }
            PlannedAction next = new PlannedAction("follow", 0, 1);
            companion.deferPlan(List.of(all("iron"), next), companion.planDeferToken());
            List<PlannedAction> rest = companion.takeDeferredPlan();
            if (!rest.equals(List.of(next))) wrong[0] = "The finished step stays in the plan: " + rest;
        });
        h.succeedWhen(() -> {
            h.assertTrue(checked[0], "The order is not done yet");
            h.assertTrue(wrong[0] == null, wrong[0]);
        });
    }

    /** A plan cut with only that done step left: nothing is put aside, and nothing is said of it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aDoneStepAloneIsNotToldAsPutAside(GameTestHelper h) {
        CompanionEntity companion = bagForTwoMore(h);
        long[] cut = {-1};
        h.onEachTick(() -> {
            if (cut[0] >= 0 || !companion.isWorking() || !Boolean.TRUE.equals(work(companion, "oreDone"))) return;
            cut[0] = h.getTick();
            companion.parkWork(true);
            companion.deferPlan(List.of(all("iron")), companion.planDeferToken());
        });
        h.succeedWhen(() -> {
            h.assertTrue(cut[0] >= 0 && h.getTick() >= cut[0] + 60, "Not watched long enough yet");
            h.assertTrue(!companion.autonomyLine().startsWith("Отложил"), "Said: " + companion.autonomyLine());
            h.assertTrue(companion.takeDeferredPlan().isEmpty(), "A rest is kept");
        });
    }

    /** An order for all the ore with room in the bag for two more raw iron, and seven of them in the wall. */
    private static CompanionEntity bagForTwoMore(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, 2, 2, 13, 19);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 62));
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        return companion;
    }

    /** «Ко мне» while he is getting iron for the pickaxe of the gold: what is put aside is all of the gold. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aGoldOrderForAllPutAsideInItsIronStageStaysGoldAndAll(GameTestHelper h) {
        goldPutAsideInItsIronStage(h, PlannedAction.ALL_CARRIED);
    }

    /** The same with a number: what is put aside is that many of the gold, not the numbers of the iron. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aGoldOrderWithANumberPutAsideInItsIronStageKeepsIt(GameTestHelper h) {
        goldPutAsideInItsIronStage(h, 3);
    }

    private static void goldPutAsideInItsIronStage(GameTestHelper h, int count) {
        CompanionEntity companion = flat(h);
        wall(h);
        h.setBlock(new BlockPos(20, 2, 15), Blocks.GOLD_ORE);
        h.setBlock(new BlockPos(20, 2, 18), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "gold", count).success(), "Order for the gold not accepted");
        String[] saved = {null};
        h.onEachTick(() -> {
            if (saved[0] != null || work(companion, "goalOre") == null) return;
            boolean parked = companion.parkWork(false);
            CompoundTag data = new CompoundTag();
            companion.saveWithoutId(data);
            saved[0] = parked + " " + data.getString("ParkedAction") + " " + data.getString("ParkedItem") + " " + data.getInt("ParkedCount");
        });
        h.succeedWhen(() -> h.assertTrue(("true mine_ore minecraft:gold_ore " + count).equals(saved[0]), "Put aside: " + saved[0]));
    }

    /** The water of his fall still stands: it goes back into a bucket of his first, and «all» is what is empty after that. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, skyAccess = true)
    public static void allTheWaterWithHisOwnPoolStandingIsNoFailure(GameTestHelper h) {
        CompanionEntity companion = shore(h);
        companion.setItem(0, new ItemStack(Items.WATER_BUCKET));
        companion.setItem(1, new ItemStack(Items.BUCKET, 2));
        companion.moveTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(16.5, 13, 16.5)));
        boolean[] ordered = {false};
        h.onEachTick(() -> {
            if (ordered[0] || count(companion, Items.BUCKET) != 3) return;
            ordered[0] = companion.startWork("fill_bucket", "minecraft:water_bucket", PlannedAction.ALL_CARRIED).success();
        });
        h.succeedWhen(() -> {
            h.assertTrue(ordered[0], "Not poured yet");
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.WATER_BUCKET) == 3,
                    companion.getStoredItemsSummary() + " · " + companion.getLastTaskResult());
        });
    }

    /** PR #472 review: a number said of another part of a compound order leaves «всё» of this one alone. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aNumberOfAnotherPartLeavesAllAlone(GameTestHelper h) {
        String iron = "{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}";
        String coal = "{\"action\":\"mine_ore\",\"item\":\"minecraft:coal_ore\",\"count\":2}";
        String water = "{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":1}";
        List<String> wrong = new java.util.ArrayList<>();
        for (String said : new String[]{"добудь всё железо, потом добудь 2 угля", "Добудь ВСЁ железо, затем добудь два угля", "добудь всё железо и добудь пару угля",
                "добудь всё железо, добудь 2 угля", "добудь 2 угля, потом добудь всё железо", "добудь всё железо и 2 угля", "добудь всё железо. добудь стак угля"}) {
            var steps = modelPlan(said, "[" + iron + "," + coal + "]");
            if (steps.size() != 2 || steps.getFirst().count() != PlannedAction.ALL_CARRIED || steps.getLast().count() != 2) wrong.add("«" + said + "» -> " + steps);
        }
        for (String said : new String[]{"наполни все вёдра, потом добудь 2 угля", "наполни все ведра и добудь 2 угля", "добудь 2 угля, потом набери всю воду"}) {
            var steps = modelPlan(said, "[" + water + "," + coal + "]");
            if (steps.size() != 2 || !steps.getFirst().type().equals("fill_bucket") || steps.getLast().count() != 2) wrong.add("«" + said + "» -> " + steps);
        }
        // A number of the model's that he said himself stays exactly, however he put the words around it.
        for (String said : new String[]{"5 штук", "пять", "накопай только 5", "5 блоков руды хватит", "5 блока железной руды", "пять блоков мне хватит",
                "5 блоков нам хватит", "5 блоков вполне хватит", "5 блоков пока хватит", "5 блоков будет достаточно", "5 мне хватит", "мне хватит 5 блоков",
                "но не больше 5 блоков", "где-то до 5 блоков", "штук 5", "блоков пять хватит", "не больше, чем 5", "5 максимум", "5 блоков не больше",
                "5 блоков и хватит", "5 блоков - достаточно", "5 блоков нужно", "больше 5 не надо", "достаточно 5", "достаточно пяти", "лимит 5",
                "лимит 5 блоков", "остановись на 5", "остановись на 5 блоках", "пока не будет 5 блоков", "5 блочков", "5 руд хватит",
                "хватит и 5", "мне надо 5 блоков", "накопай пару|2", "десяти блоков хватит|10", "до десяти блоков|10", "шести хватит|6",
                "не больше пятнадцати|15", "хватит двадцати|20", "не больше восьми|8", "не больше двадцати пяти|25", "не больше стака|48", "два стака хватит|48"}) {
            String[] c = said.split("\\|");
            exact("добудь всё железо, " + c[0], c.length > 1 ? Integer.parseInt(c[1]) : 5, c.length > 1 ? Integer.parseInt(c[1]) : 5, wrong);
        }
        for (String said : new String[]{"добудь всё железо (5 блоков)", "добудь 5 блоков, всё железо", "добудь всё железо 5 блоков",
                "добудь всё железо, 5 блоков хватит, а потом добудь 2 угля"}) exact(said, 5, 5, wrong);
        // A number of the model's that he did not say takes nothing from «всё»: distances, heights and other things' numbers.
        for (String tail : new String[]{"в радиусе 20 блоков", "в 20 блоках", "не дальше 20 блоков", "но не дальше чем на 20 блоков",
                "не отходи больше чем на 20 блоков", "отходи максимум на 20 блоков", "глубина 20 блоков", "радиусом 20 блоков", "пройди 20 блоков",
                "отойди на 20 блоков", "спустись до 20", "копай до 20", "на высоте до 20", "на 20 блоков вниз", "и поставь 5 блоков", "за 5 минут"}) {
            exact("добудь всё железо, " + tail, 4, PlannedAction.ALL_CARRIED, wrong);
        }
        for (String said : new String[]{"набери всю воду в 3 ведра", "набери всю воду, в 3 ведра", "набери всю воду и хватит 3"}) {
            var steps = modelPlan(said, "[" + water.replace("\"count\":1", "\"count\":3") + "]");
            if (!steps.getFirst().type().equals("obtain_item") || steps.getFirst().count() != 3) wrong.add("«" + said + "» -> " + steps);
        }
        // A number that is not the model's is of something else, whatever that is.
        for (String tail : new String[]{"и дай мне 5 факелов", "и дай мне 5", "и отдай мне 5 железа", "и убей 2 зомби", "и иди на 100 64 200",
                "и сплавь 5", "в радиусе 10 блоков", "и один алмаз",
                "и сломай 5 блоков земли", "в 10 блоках отсюда", "на расстоянии 10 блоков", "10 блоков вокруг", "до заката", "до 5 утра", "и дойди до 100 64 200"}) {
            exact("добудь всё железо " + tail, 4, PlannedAction.ALL_CARRIED, wrong);
        }
        // «2 штуки» is of the ore named before it.
        for (String said : new String[]{"добудь уголь, 2 штуки, потом всё железо добудь", "добудь всё железо, потом добудь уголь, 2 штуки"}) {
            var steps = modelPlan(said, "[" + iron + "," + coal + "]");
            if (steps.getFirst().count() != PlannedAction.ALL_CARRIED || steps.getLast().count() != 2) wrong.add("«" + said + "» -> " + steps);
        }
        for (String said : new String[]{"добудь всё железо, уголь, по 5 блоков"}) {
            var steps = modelPlan(said, "[" + iron.replace(":4}", ":5}") + "," + coal.replace(":2}", ":5}") + "]");
            if (steps.size() != 2 || steps.stream().anyMatch(step -> step.count() != 5)) wrong.add("«" + said + "» -> " + steps);
        }
        // A number that may or may not be of the ore, or of which ore: he asks.
        for (String said : new String[]{"добудь всё железо 5 сплавь", "добудь всё железо и 5 листвы", "добудь всё железо для 2 кирок",
                "добудь всё железо и уголь, 5 штук", "добудь весь уголь и всё железо, не больше 5 блоков"}) {
            var steps = modelPlan(said, "[" + iron + "," + coal + "]");
            if (!steps.isEmpty()) wrong.add("«" + said + "» is not asked about: " + steps);
        }
        for (String said : new String[]{"добудь всё золото и 5 железа", "добудь 5 железа и всё золото"}) {
            var steps = modelPlan(said, "[" + iron.replace(":4}", ":5}") + "," + iron.replace("iron_ore", "gold_ore") + "]");
            if (steps.size() != 2 || steps.getFirst().count() != 5 || steps.getLast().count() != PlannedAction.ALL_CARRIED) wrong.add("«" + said + "» -> " + steps);
        }
        // Another thing has the very number of the model's default: the number is of that thing, not of the ore.
        String four = "{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}";
        String torches = "{\"action\":\"craft_item\",\"item\":\"minecraft:torch\",\"count\":4}";
        String pickaxe = "{\"action\":\"craft_item\",\"item\":\"minecraft:iron_pickaxe\",\"count\":1}";
        String[][] equal = {
                {"добудь всё железо, потом добудь 4 угля", four + "," + coal.replace(":2}", ":4}"), "0 4"},
                {"добудь всё железо и 4 алмаза", four + "," + four.replace("iron_ore", "diamond_ore"), "0 4"},
                {"сделай 4 факела и добудь всё железо", torches + "," + four, "4 0"},
                {"добудь 4 железа и весь уголь", four + "," + coal.replace(":2}", ":4}"), "4 0"},
                {"наполни все вёдра и сделай одну кирку", water + "," + pickaxe, "0 1"},
                {"добудь всё железо и один алмаз", four.replace(":4}", ":1}") + "," + four.replace("iron_ore", "diamond_ore").replace(":4}", ":1}"), "0 1"},
                {"добудь всё железо, 4 штуки, и сделай 4 факела", four + "," + torches, "4 4"},
                {"добудь всё железо, 4 блоков хватит, и 4 факела сделай", four + "," + torches, "4 4"},
                {"добудь всё железо, не больше 4, и сделай 4 факела", four + "," + torches, "4 4"}};
        for (String[] c : equal) {
            var steps = modelPlan(c[0], "[" + c[1] + "]");
            String counts = steps.stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[2])) wrong.add("«" + c[0] + "» -> " + steps);
        }
        var buckets = modelPlan("наполни все вёдра и отдай мне 2 ведра", "[" + water + "]");
        if (!buckets.getFirst().type().equals("fill_bucket")) wrong.add("the buckets handed over -> " + buckets);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** One iron step of the model's with {@code count}: what the words leave of it, a long one summed over its pieces. */
    static void exact(String said, int count, int expected, List<String> wrong) {
        var steps = modelPlan(said, "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":" + count + "}]");
        int left = steps.stream().mapToInt(PlannedAction::count).sum();
        if (left != expected || expected == PlannedAction.ALL_CARRIED && steps.size() != 1) wrong.add("«" + said + "» " + count + " -> " + steps);
    }

    /** The words: «всю», «всё» make the ore step one order for all of it, by a direct command or the model's plan; nothing else does. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void onlyTheWordAllTakesTheCountOffAnOreOrder(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        Object[][] direct = {
                {"добудь всё железо, что видишь", "mine_ore", 0}, {"Олег, выкопай весь уголь", "mine_ore", 0}, {"накопай всю медь рядом", "mine_ore", 0},
                {"добудь железо всё", "mine_ore", 0}, {"добудь все алмазы рядом", "mine_ore", 0},
                {"добудь железо", "mine_ore", 4}, {"добудь 5 железа", "mine_ore", 5}, {"добудь железо сколько сможешь", "mine_ore", 16},
                {"добудь все алмазы", "pursue_goal", 16}};
        for (Object[] phrase : direct) {
            String route = CompanionLocalCommands.route((String) phrase[0], "Олег");
            PlannedAction step = route == null ? null : CompanionLocalCommands.actions(route).getFirst();
            if (step == null || !step.type().equals(phrase[1]) || step.count() != (int) phrase[2]) wrong.add("«" + phrase[0] + "» -> " + route);
        }
        String iron = "{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\"}", coal = "{\"action\":\"mine_ore\",\"item\":\"minecraft:coal_ore\"}";
        for (String said : new String[]{"выкопай всю руду", "Выкопай, пожалуйста, всю руду", "добудь всё железо и уголь всё", "там руда, выкопай всё",
                "добудь всю железную руду и уголь, что видишь, весь уголь", "накопай всё, что видишь"}) {
            var steps = modelPlan(said, "[" + iron + "," + coal + "]");
            if (!steps.stream().allMatch(step -> step.count() == PlannedAction.ALL_CARRIED) || steps.size() != 2) wrong.add("«" + said + "» -> " + steps);
        }
        // A clause that forbids something else does not take «всё» from the ore.
        for (String said : new String[]{"выкопай всё железо, только не уходи далеко", "выкопай всё железо, только не трогай алмазы",
                "выкопай всю руду, не трогай алмазы", "не копай уголь, добудь всё железо", "не уходи далеко, выкопай всё железо",
                "нужно всю железную руду выкопать", "давай выкопаем всё железо", "добудь-ка всё железо"}) {
            var steps = modelPlan(said, "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}]");
            if (steps.getFirst().count() != PlannedAction.ALL_CARRIED) wrong.add("«" + said + "» -> " + steps);
        }
        // «Всю» of what is made of it, of a time, of a purpose, a remark on the past, a forbidding: no order for all.
        for (String said : new String[]{"добудь железа на всю железную броню", "накопай железа на все железные инструменты",
                "добудь железо, чтобы сделать всю железную броню", "добудь золота на всю золотую броню", "накопай угля на все железные руды",
                "добудь угля на всю руду в сундуке", "ты уже выкопал все? добудь еще железа", "копай железо всю ночь", "добывай уголь весь день",
                "не надо копать всю руду, добудь железа", "копай не всю руду", "всю руду не копай, добудь железа",
                "добудь еще железа, я потратил все железо", "добудь железа, все железо кончилось"}) {
            var steps = modelPlan(said, "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4},"
                    + "{\"action\":\"mine_ore\",\"item\":\"minecraft:coal_ore\",\"count\":4},"
                    + "{\"action\":\"mine_ore\",\"item\":\"minecraft:gold_ore\",\"count\":4}]");
            if (steps.stream().anyMatch(step -> step.count() == PlannedAction.ALL_CARRIED)) wrong.add("«" + said + "» takes all: " + steps);
        }
        String water = "[{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":3}]";
        if (!modelPlan("набери всю воду в 3 ведра", water).getFirst().type().equals("obtain_item")) wrong.add("a number of buckets is not said over «всю»");
        if (!modelPlan("не набирай всю воду, хватит трех ведер", water).isEmpty()) wrong.add("forbidden water is taken");
        var carefully = modelPlan("набери всю воду, только не утони", water);
        if (!carefully.getFirst().type().equals("fill_bucket")) wrong.add("«не утони» takes «всю» from the water: " + carefully);
        for (String said : new String[]{"Олег, наполни все вёдра", "наполни все вёдра водой", "набери воды во все вёдра", "заполни все пустые вёдра"}) {
            String route = CompanionLocalCommands.route(said, "Олег");
            // «Набери воды во все вёдра» stays the model's (CompanionWaterFillTests); its plan is made the order for all below.
            if (!said.startsWith("набери") && !"companion work fill_bucket 0 minecraft:water_bucket".equals(route)) wrong.add("«" + said + "» -> " + route);
            var filled = modelPlan(said.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'), water);
            if (!filled.getFirst().type().equals("fill_bucket")) wrong.add("«" + said + "» by the model -> " + filled);
        }
        for (String said : new String[]{"наполни все 3 ведра водой", "не наполняй все ведра", "заполни все ведра лавой"}) {
            String route = CompanionLocalCommands.route(said, "Олег");
            if (route != null && route.contains("fill_bucket 0")) wrong.add("«" + said + "» -> " + route);
        }
        if (!modelPlan("не наполняй все ведра", water).isEmpty()) wrong.add("forbidden filling is taken");
        // The codec splits a long order for water: it is still one order for all.
        var many = modelPlan("набери, пожалуйста, всю воду", "[{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":100}]");
        if (!many.equals(List.of(new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, "minecraft:water_bucket")))) wrong.add("long order for water: " + many);
        // A long list of one kind is one order for all of it.
        var long40 = modelPlan("добудь всё железо", "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":40}]");
        if (long40.size() != 1 || long40.getFirst().count() != PlannedAction.ALL_CARRIED) wrong.add("one kind is not one order: " + long40);
        // Not the word «all», or not of the ore: the count stays what it was.
        for (String said : new String[]{"добудь железо", "ну всё, накопай железа", "накопай железа и всё", "накопай железа, это всё", "все равно накопай железа",
                "добудь железо, пока все спят", "добудь всё железо, 4 штуки", "не выкапывай всю руду, добудь железа"}) {
            var steps = modelPlan(said, "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}]");
            if (steps.stream().anyMatch(step -> step.type().equals("mine_ore") && step.count() == PlannedAction.ALL_CARRIED)) wrong.add("«" + said + "» takes all");
        }
        var smelting = modelPlan("добудь руду железа и переплавь всё железо",
                "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4},{\"action\":\"smelt_items\",\"item\":\"minecraft:raw_iron\"}]");
        if (smelting.getFirst().count() == PlannedAction.ALL_CARRIED) wrong.add("«всё» of the smelting took the ore: " + smelting);
        var coalOnly = modelPlan("выкопай весь уголь и железо", "[" + iron + "," + coal + "]");
        if (coalOnly.getFirst().count() == PlannedAction.ALL_CARRIED || coalOnly.getLast().count() != PlannedAction.ALL_CARRIED) wrong.add("«весь уголь»: " + coalOnly);
        // The model itself still cannot write it: its count is checked as before.
        try {
            CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":0}]"));
            wrong.add("the codec takes count 0 for ore from the model");
        } catch (IllegalStateException expected) { }
        PlannedAction all = new PlannedAction("mine_ore", 0, PlannedAction.ALL_CARRIED, "minecraft:iron_ore");
        if (CompanionServerPlanPort.limitSeconds(all) != 0) wrong.add("the plan cuts an order for all after " + CompanionServerPlanPort.limitSeconds(all) + " s");
        String told = CompanionDialogue.describeAll(List.of(all));
        if (told.contains("0") || !told.contains("всё")) wrong.add("described as «" + told + "»");
        h.assertTrue(wrong.isEmpty(), "Wrong: " + wrong);
        h.succeed();
    }

    /** «Набери всю воду»: every empty bucket of his filled, however many; the full one stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void allTheWaterIsAsManyBucketsAsAreEmpty(GameTestHelper h) {
        CompanionEntity companion = shore(h);
        companion.setItem(0, new ItemStack(Items.BUCKET, 3));
        companion.setItem(1, new ItemStack(Items.WATER_BUCKET));
        companion.setItem(2, new ItemStack(Items.BUCKET));
        String route = CompanionLocalCommands.route("Олег, набери всю воду", "Олег");
        h.assertTrue("companion work fill_bucket 0 minecraft:water_bucket".equals(route), "Not a direct order: " + route);
        var plan = CompanionPlanRunner.run(CompanionLocalCommands.actions(route),
                new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-water-all", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.WATER_BUCKET) == 5 && count(companion, Items.BUCKET) == 0,
                    "Buckets: " + companion.getStoredItemsSummary() + " · " + plan.join().report());
            h.assertTrue(plan.join().report().contains("Набрал воды в вёдра: 4 шт."), plan.join().report());
        });
    }

    /** No empty bucket: the refusal of today, by the direct order and by the model's plan alike; nothing is made for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void allTheWaterWithNoEmptyBucketIsRefused(GameTestHelper h) {
        CompanionEntity companion = shore(h);
        companion.setItem(0, new ItemStack(Items.WATER_BUCKET));
        companion.setItem(1, new ItemStack(Items.IRON_INGOT, 3));
        var steps = modelPlan("набери всю воду", "[{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":1}]");
        h.assertTrue(steps.equals(List.of(new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, "minecraft:water_bucket"))), "Plan: " + steps);
        h.assertTrue(!CompanionDialogue.describeAll(steps).contains("0"), "Described as «" + CompanionDialogue.describeAll(steps) + "»");
        // Without the word the model's plan is left alone.
        h.assertTrue(modelPlan("набери воды", "[{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":1}]").getFirst().type().equals("obtain_item"),
                "A plain order for water changed");
        var plan = CompanionPlanRunner.run(steps, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-water-none", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(plan.join().report().contains("Нет пустого ведра."), plan.join().report());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 3 && count(companion, Items.WATER_BUCKET) == 1, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    static List<PlannedAction> modelPlan(String said, String json) {
        return CompanionPlanRequirements.apply(said, new CompanionReply("ок", CompanionPlanCodec.parsePlan(JsonParser.parseString(json)))).actions();
    }

    static CompanionEntity flat(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        bind(h, companion);
        return companion;
    }

    /** A stone wall three high across the arena at x=20..23, facing Oleg. */
    static void wall(GameTestHelper h) {
        for (int x = 20; x <= 23; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
    }

    /** Iron ore in the face of the wall turned to him. */
    static List<BlockPos> face(GameTestHelper h, int fromY, int toY, int fromZ, int toZ) {
        return face(h, Blocks.IRON_ORE, fromY, toY, fromZ, toZ);
    }

    static List<BlockPos> face(GameTestHelper h, Block block, int fromY, int toY, int fromZ, int toZ) {
        List<BlockPos> ores = new ArrayList<>();
        for (int y = fromY; y <= toY; y++) for (int z = fromZ; z <= toZ; z++) {
            BlockPos ore = new BlockPos(20, y, z);
            h.setBlock(ore, block);
            ores.add(ore);
        }
        return ores;
    }

    private static CompanionEntity buried(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK
                    : y <= 3 ? Blocks.STONE : y == SURFACE - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, SURFACE, 16);
        bind(h, companion);
        return companion;
    }

    /** A lake of living water let into flat ground, and Oleg beside it. */
    private static CompanionEntity shore(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 19; x <= 23; x++) for (int z = 14; z <= 18; z++) {
            h.setBlock(new BlockPos(x, 2, z), Blocks.WATER);
            h.assertTrue(h.getLevel().getFluidState(h.absolutePos(new BlockPos(x, 2, z))).isSourceOfType(Fluids.WATER), "No water");
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 3, 16);
        bind(h, companion);
        companion.setFollowing(false);
        return companion;
    }

    static void bind(GameTestHelper h, CompanionEntity companion) {
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
    }

    private static void deadlineIn(GameTestHelper h, CompanionEntity companion, int ticks) {
        try {
            var work = CompanionEntity.class.getDeclaredField("work"); work.setAccessible(true);
            var deadline = work.get(companion).getClass().getDeclaredField("deadline"); deadline.setAccessible(true);
            deadline.setLong(work.get(companion), h.getLevel().getGameTime() + ticks);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static PlannedAction all(String ore) {
        return new PlannedAction("mine_ore", 0, PlannedAction.ALL_CARRIED, "minecraft:" + ore + "_ore");
    }

    static CompletableFuture<CompanionPlanRunner.Outcome> plan(GameTestHelper h, CompanionEntity companion, PlannedAction... steps) {
        return CompanionPlanRunner.run(List.of(steps), new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-mine-all", () -> false));
    }

    /** What the player hears at the end of a plan of one order for all the iron. */
    private static String heard(String report) {
        return CompanionDialogue.summarize(List.of(all("iron")), report);
    }

    /** A field of his current work, as it is now. */
    static Object work(CompanionEntity companion, String name) {
        try {
            var work = CompanionEntity.class.getDeclaredField("work"); work.setAccessible(true);
            var field = work.get(companion).getClass().getDeclaredField(name); field.setAccessible(true);
            return field.get(work.get(companion));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
    }

    static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
