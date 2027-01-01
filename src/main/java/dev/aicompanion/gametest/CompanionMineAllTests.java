package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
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
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.FEATHER, 64));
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

    /** No room for one kind of «всю руду»: the kinds that still fit are mined, and he says what he got and what stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aFullBagForOneKindDoesNotStopTheOthers(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> iron = face(h, 2, 2, 11, 13), copper = face(h, Blocks.COPPER_ORE, 2, 2, 15, 16),
                lapis = face(h, Blocks.LAPIS_ORE, 2, 2, 19, 20);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 62));
        companion.setItem(1, new ItemStack(Items.LAPIS_LAZULI, 10));
        for (int slot = 2; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.FEATHER, 64));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        PlannedAction[] steps = {all("iron"), all("copper"), all("lapis")};
        var plan = plan(h, companion, steps);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(!report.contains("План остановлен") && lapis.stream().allMatch(ore -> h.getBlockState(ore).isAir()), "Report: " + report);
            h.assertTrue(copper.stream().allMatch(ore -> h.getBlockState(ore).is(Blocks.COPPER_ORE))
                    && iron.stream().filter(ore -> h.getBlockState(ore).isAir()).count() == 2, "Wrong ore taken: " + report);
            String heard = CompanionDialogue.summarize(List.of(steps), report);
            h.assertTrue("Готово, накопал железа и лазурита: 4 блока руды. Сумка забита, остальную оставил.".equals(heard), "Heard: " + heard);
        });
    }

    /** No room for the first kind and none of the second in sight: the refusal still names the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aFullBagIsSaidWhenTheOtherKindIsNotThere(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, 2, 2, 14, 16);
        for (int slot = 0; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.FEATHER, 64));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        PlannedAction[] steps = {all("iron"), all("coal")};
        var plan = plan(h, companion, steps);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            String heard = CompanionDialogue.summarize(List.of(steps), report);
            h.assertTrue(report.contains("План остановлен") && heard.contains("Сумка забита") && heard.contains("Угля не нашёл."), heard + " | " + report);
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
        // His own from before is no part of what the order brought.
        int before = 5;
        companion.setItem(3, new ItemStack(Items.RAW_IRON, before));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionEntity[] current = {companion};
        int[] stage = {0};
        h.onEachTick(() -> {
            if (stage[0] != 0 || count(companion, Items.RAW_IRON) < before + 2) return;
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
            h.assertTrue(count(current[0], Items.RAW_IRON) == before + ores.size(), count(current[0], Items.RAW_IRON) + " of " + (before + ores.size()) + " | " + current[0].getLastTaskResult());
            // The blocks mined before the save are counted with the rest.
            h.assertTrue(current[0].getLastTaskResult().startsWith("Добыл " + ores.size() + " блок"), "Count: " + current[0].getLastTaskResult());
            h.assertTrue(current[0].getLastTaskResult().contains("прибавилось " + ores.size() + " «"), "Gain: " + current[0].getLastTaskResult());
        });
    }

    /** Put aside and resumed, and nothing of the resumed part reaches the bag: said so, whatever the first part brought. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void aLostDropOfAResumedOrderForAllIsNotDone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 2, 2, 11, 21);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        int[] stage = {0};
        long[] order = {0};
        h.onEachTick(() -> {
            if (stage[0] == 0 && count(companion, Items.RAW_IRON) >= 1 && ores.stream().anyMatch(ore -> !h.getBlockState(ore).isAir())
                    && companion.parkWork(false)) stage[0] = 1;
            else if (stage[0] == 1 && !companion.isWorking() && CompanionEvents.executeAction(player, "goal_resume", "", 1).success()) {
                stage[0] = 2;
                order[0] = companion.activeWorkId();
            } else if (stage[0] == 2) {
                for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, companion.getBoundingBox().inflate(12)))
                    if (drop.getItem().is(Items.RAW_IRON)) drop.discard();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stage[0] == 2, "Not resumed: " + stage[0] + " " + companion.getLastTaskResult());
            CompanionActionResult result = companion.workResult(order[0]);
            h.assertTrue(result != null && !result.success() && result.message().contains("Выпавшее не достал"), "Result: " + result);
            h.assertTrue(ores.stream().allMatch(ore -> h.getBlockState(ore).isAir()), "Ore left: " + result);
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
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.FEATHER, 64));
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
        PlannedAction[] steps = {all("iron"), all("coal"), all("copper"), all("lapis")};
        var plan = plan(h, companion, steps);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(report.contains("План остановлен: Добыл 0 блоков «лазуритовая руда»") && report.contains("«железная руда»"), "Report: " + report);
            String heard = CompanionDialogue.summarize(List.of(steps), report);
            h.assertTrue("Не нашёл руды поблизости.".equals(heard), "Heard: " + heard);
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
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.FEATHER, 64));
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

    /** An order for all is not cut by the clock of a plan and is told as «всё», never as a count of none. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anOrderForAllIsNotTimedAndIsToldAsAll(GameTestHelper h) {
        PlannedAction all = all("iron");
        h.assertTrue(CompanionServerPlanPort.limitSeconds(all) == 0, "The plan cuts an order for all after " + CompanionServerPlanPort.limitSeconds(all) + " s");
        String told = CompanionDialogue.describeAll(List.of(all));
        h.assertTrue(!told.contains("0") && told.contains("всё"), "Described as «" + told + "»");
        List<PlannedAction> butCoal = List.of(all("iron"), all("copper"), all("lapis"), all("gold"), all("redstone"), all("diamond"),
                all("emerald"), all("quartz"));
        h.assertTrue("добыть руду (всё, что вижу, кроме угля)".equals(CompanionDialogue.describeAll(butCoal)), CompanionDialogue.describeAll(butCoal));
        List<PlannedAction> every = new ArrayList<>(butCoal);
        every.add(all("coal"));
        h.assertTrue("добыть руду (всё, что вижу)".equals(CompanionDialogue.describeAll(every)), CompanionDialogue.describeAll(every));
        String water = CompanionDialogue.describeAll(List.of(new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, "minecraft:water_bucket")));
        h.assertTrue(!water.contains("0"), "Described as «" + water + "»");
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
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-water-all", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.WATER_BUCKET) == 5 && count(companion, Items.BUCKET) == 0,
                    "Buckets: " + companion.getStoredItemsSummary() + " · " + plan.join().report());
            h.assertTrue(plan.join().report().contains("Набрал воды в вёдра: 4 шт."), plan.join().report());
        });
    }

    /** No empty bucket: the refusal of today; nothing is made for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void allTheWaterWithNoEmptyBucketIsRefused(GameTestHelper h) {
        CompanionEntity companion = shore(h);
        companion.setItem(0, new ItemStack(Items.WATER_BUCKET));
        companion.setItem(1, new ItemStack(Items.IRON_INGOT, 3));
        var steps = CompanionLocalCommands.actions(CompanionLocalCommands.route("набери всю воду", "Олег"));
        var plan = CompanionPlanRunner.run(steps, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-water-none", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(plan.join().report().contains("Нет пустого ведра."), plan.join().report());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 3 && count(companion, Items.WATER_BUCKET) == 1, "Bag: " + companion.getStoredItemsSummary());
        });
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
        return CompanionPlanRunner.run(List.of(steps), new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-mine-all", () -> false));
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
