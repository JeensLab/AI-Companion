package dev.aicompanion.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionContainers;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Barrels, shulker boxes, furnaces, hoppers and dispensers as places to put things in and take things from.
 * Every test has a batch of its own: the tests of one batch run side by side, and a container of the next test is within his reach.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionContainerTests {
    @GameTest(template = "empty")
    public static void unfinishedDepositsKeepTheirOwnDestinations(GameTestHelper h) {
        var barrel = new PlannedAction("store_items", 0, 1, "minecraft:stone", "auto", "minecraft:barrel");
        var second = new PlannedAction("store_items", 0, 1, "minecraft:coal", "auto", "minecraft:barrel");
        var marker = new PlannedAction("store_items", 0, 1, "minecraft:stone", "auto", CompanionContainers.MARKER + "дача");
        var home = new PlannedAction("store_items", 0, 1, "minecraft:coal", "auto", "home");
        var inside = new PlannedAction("store_items", 0, 1, "minecraft:stone", "auto", "inside_house");
        String stone = "«" + CompanionDialogue.itemName(barrel.item()) + "»", coal = "«" + CompanionDialogue.itemName(second.item()) + "»";
        String skipped = CompanionDialogue.describeAll(List.of(barrel, marker, barrel, second, home, inside));
        h.assertValueEqual(skipped, "сложить в бочку " + stone + ", " + coal + ", сложить в сундук у метки «дача» " + stone
                + ", отнести домой " + coal + ", сложить в сундук в доме " + stone, "Mixed up the skipped deposits");
        h.succeed();
    }

    private static final BlockPos NEAR = new BlockPos(22, 1, 16);

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_take_barrel")
    public static void takesEverythingFromANamedBarrel(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container barrel = container(helper, NEAR, Blocks.BARREL);
        barrel.setItem(0, new ItemStack(Items.COBBLESTONE, 10));
        barrel.setItem(5, new ItemStack(Items.OAK_LOG, 6));
        helper.assertTrue(companion.startWork("take_items", "all", 64, "minecraft:barrel").success(), "The order for the barrel was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
            helper.assertTrue(barrel.isEmpty() && count(companion, Items.COBBLESTONE) == 10 && count(companion, Items.OAK_LOG) == 6,
                    "The barrel was not emptied into the bag");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_take_furnace")
    public static void takesOnlyTheResultFromAFurnace(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container furnace = container(helper, NEAR, Blocks.FURNACE);
        // Sticks do not smelt: the furnace stays cold and its slots stay as set.
        furnace.setItem(0, new ItemStack(Items.STICK, 3));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT));
        helper.assertTrue(companion.startWork("take_items", "all", 64, "minecraft:furnace").success(), "The order for the furnace was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
            helper.assertTrue(count(companion, Items.IRON_INGOT) == 1 && furnace.getItem(2).isEmpty(), "The result was not taken");
            helper.assertTrue(furnace.getItem(0).getCount() == 3 && furnace.getItem(1).getCount() == 2, "Input or fuel was taken");
            helper.assertTrue(count(companion, Items.STICK) == 0 && count(companion, Items.COAL) == 0, "Input or fuel reached the bag");
        });
    }

    /** SLOTX (#105): «забери всё из печи» empties the input and the fuel too, not only the result. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_take_furnace_all")
    public static void takesEveryCellOfAFurnaceWhenAskedForEverything(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container furnace = container(helper, NEAR, Blocks.FURNACE);
        furnace.setItem(0, new ItemStack(Items.STICK, 3));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT));
        helper.assertTrue(companion.startWork("take_items", "all", 64, "minecraft:furnace", "any").success(), "The order for the furnace was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
            helper.assertTrue(furnace.isEmpty() && count(companion, Items.STICK) == 3 && count(companion, Items.COAL) == 2
                    && count(companion, Items.IRON_INGOT) == 1, "Not every cell reached the bag");
        });
    }

    /** «Забери уголь из печи»: a thing named by its id comes from whichever cell holds it; the rest stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_take_furnace_named")
    public static void aNamedThingIsTakenFromTheFurnaceCellItLiesIn(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container furnace = container(helper, NEAR, Blocks.FURNACE);
        furnace.setItem(0, new ItemStack(Items.STICK, 3));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        helper.assertTrue(companion.startWork("take_items", "minecraft:coal", 64, "minecraft:furnace").success(), "The order for the furnace was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(count(companion, Items.COAL) == 2 && furnace.getItem(1).isEmpty(), "The fuel was not taken: " + companion.getLastTaskResult());
            helper.assertTrue(furnace.getItem(0).getCount() == 3 && count(companion, Items.STICK) == 0, "The input was taken too");
        });
    }

    /** «Положи вещи в печь»: the coal goes under the fire, the dirt on top, whichever lies first in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_store_furnace_cells")
    public static void fuelGoesUnderTheFireAndTheRestOnTop(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container furnace = container(helper, NEAR, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.COAL, 8));
        companion.setItem(1, new ItemStack(Items.DIRT, 5));
        helper.assertTrue(companion.startWork("store_items", "all", 0, "minecraft:furnace").success(), "The order for the furnace was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(furnace.getItem(1).is(Items.COAL) && furnace.getItem(1).getCount() == 8, "The coal is not in the fuel: " + furnace.getItem(1));
            helper.assertTrue(furnace.getItem(0).is(Items.DIRT) && furnace.getItem(0).getCount() == 5, "The dirt is not on top: " + furnace.getItem(0));
        });
    }

    /** Review: a wooden pickaxe is fuel too, but is not burnt unasked; coal waits in the bag while the fire holds charcoal. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_store_furnace_tools")
    public static void onlyPlainFuelGoesUnderTheFireAndNeverOnTop(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container furnace = container(helper, NEAR, Blocks.FURNACE);
        furnace.setItem(1, new ItemStack(Items.CHARCOAL, 2));
        companion.setItem(0, new ItemStack(Items.WOODEN_PICKAXE));
        companion.setItem(1, new ItemStack(Items.COAL, 8));
        helper.assertTrue(companion.startWork("store_items", "all", 0, "minecraft:furnace").success(), "The order for the furnace was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(furnace.getItem(1).is(Items.CHARCOAL) && count(companion, Items.COAL) == 8, "The coal left the bag: " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(0).is(Items.WOODEN_PICKAXE), "The pickaxe is not on top: " + furnace.getItem(0));
        });
    }

    /** «Положи брёвна в топку»: a log cooks into charcoal, but the cell the player named wins. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_store_furnace_fuel")
    public static void theNamedFuelCellTakesWhatCouldAlsoCook(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container furnace = container(helper, NEAR, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 4));
        helper.assertTrue(companion.startWork("store_items", "minecraft:oak_log", 0, "minecraft:furnace", "fuel").success(), "The order was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(furnace.getItem(1).is(Items.OAK_LOG) && furnace.getItem(1).getCount() == 4 && furnace.getItem(0).isEmpty(),
                    "The logs are not in the fuel: " + furnace.getItem(0) + " / " + furnace.getItem(1));
        });
    }

    /** The brewing stand: blaze powder in its fuel, the wart in the ingredient, a bottle in each of the three bottle cells. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_store_brewing")
    public static void aBrewingStandGetsEachThingInItsCell(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container stand = container(helper, NEAR, Blocks.BREWING_STAND);
        companion.setItem(0, new ItemStack(Items.GLASS_BOTTLE, 4));
        companion.setItem(1, new ItemStack(Items.BLAZE_POWDER, 2));
        companion.setItem(2, new ItemStack(Items.NETHER_WART, 3));
        helper.assertTrue(companion.startWork("store_items", "all", 0, "minecraft:brewing_stand").success(), "The order for the stand was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            // The stand burns one powder into its fuel gauge as soon as it lies there: one of the two is left.
            helper.assertTrue(stand.getItem(4).is(Items.BLAZE_POWDER) && count(companion, Items.BLAZE_POWDER) == 0, "Fuel: " + stand.getItem(4));
            helper.assertTrue(stand.getItem(3).is(Items.NETHER_WART) && stand.getItem(3).getCount() == 3, "Ingredient: " + stand.getItem(3));
            for (int bottle = 0; bottle < 3; bottle++) helper.assertTrue(stand.getItem(bottle).is(Items.GLASS_BOTTLE), "Bottle cell " + bottle + ": " + stand.getItem(bottle));
            helper.assertTrue(count(companion, Items.GLASS_BOTTLE) == 1, "The fourth bottle did not stay in the bag");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_store_furnace")
    public static void neverPutsIntoTheResultSlotOfAFurnace(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container furnace = container(helper, NEAR, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 4));
        helper.assertTrue(companion.startWork("store_items", "all", 0, "minecraft:furnace").success(), "The order for the furnace was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(furnace.getItem(2).isEmpty() && furnace.getItem(1).isEmpty() && furnace.getItem(0).is(Items.IRON_INGOT),
                    "The furnace slots broke their rules");
            helper.assertTrue(furnace.getItem(0).getCount() + count(companion, Items.IRON_INGOT) == 4, "Ingots were lost or doubled");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_store_hopper")
    public static void fillsAHopperToItsFiveSlotsAndNoMore(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container hopper = container(helper, NEAR, Blocks.HOPPER);
        Item[] kinds = {Items.COBBLESTONE, Items.DIRT, Items.OAK_LOG, Items.SAND, Items.GRAVEL, Items.ANDESITE};
        for (int slot = 0; slot < kinds.length; slot++) companion.setItem(slot, new ItemStack(kinds[slot], 64));
        helper.assertTrue(companion.startWork("store_items", "all", 0, "minecraft:hopper").success(), "The order for the hopper was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            int inHopper = 0, inBag = 0;
            for (Item kind : kinds) { inHopper += count(hopper, kind); inBag += count(companion, kind); }
            helper.assertTrue(inHopper == 5 * 64 && inBag == 64, "Hopper " + inHopper + ", bag " + inBag);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_kind_missing")
    public static void refusesToStoreWhenTheNamedKindIsNotThere(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container chest = container(helper, NEAR, Blocks.CHEST);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        helper.assertTrue(companion.startWork("store_items", "stone", 5, "minecraft:barrel").success(), "The order was refused at the start");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(!companion.didLastTaskSucceed() && chest.isEmpty() && count(companion, Items.COBBLESTONE) == 5,
                    "A chest took what a barrel was asked for");
        });
    }

    /** The scene of the review of PR 127: a chest 6 blocks away, a shulker box and a barrel next to him; «в сундук» is the chest. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_chest_store")
    public static void anUnnamedStoreOrderUsesTheChestNotTheNearerBarrelOrShulkerBox(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container chest = container(helper, NEAR, Blocks.CHEST);
        Container shulker = container(helper, new BlockPos(16, 1, 18), Blocks.SHULKER_BOX);
        Container barrel = container(helper, new BlockPos(14, 1, 16), Blocks.BARREL);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        helper.assertTrue(companion.startWork("store_items", "stone", 1, "near_player").success(), "Store order not accepted");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
            helper.assertTrue(count(chest, Items.COBBLESTONE) == 16 && count(companion, Items.COBBLESTONE) == 0, "The chest did not take the stone");
            helper.assertTrue(shulker.isEmpty() && barrel.isEmpty(), "The shulker box or the barrel took what the chest was asked for");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_chest_take")
    public static void anUnnamedTakeOrderEmptiesTheChestAndLeavesTheShulkerBoxAlone(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container chest = container(helper, NEAR, Blocks.CHEST);
        Container shulker = container(helper, new BlockPos(16, 1, 18), Blocks.SHULKER_BOX);
        chest.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        shulker.setItem(0, new ItemStack(Items.DIAMOND, 5));
        helper.assertTrue(companion.startWork("take_items", "all", 64, "near_player").success(), "Take order not accepted");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
            helper.assertTrue(chest.isEmpty() && count(companion, Items.IRON_INGOT) == 3, "The chest was not emptied into the bag");
            helper.assertTrue(count(shulker, Items.DIAMOND) == 5 && count(companion, Items.DIAMOND) == 0, "The shulker box was emptied by an order for a chest");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "containers_switched_off")
    public static void withTheSettingOffAnOrderForABarrelIsRefusedHonestly(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        companion.setOtherContainers(false);
        Container barrel = container(helper, NEAR, Blocks.BARREL);
        Container chest = container(helper, new BlockPos(24, 1, 16), Blocks.CHEST);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        var result = companion.startWork("store_items", "stone", 5, "minecraft:barrel");
        helper.assertTrue(!result.success() && result.message().contains("выключены в настройках"), "The order was not refused honestly: " + result.message());
        helper.assertTrue(!companion.hasActiveWorkOrder() && barrel.isEmpty() && chest.isEmpty() && count(companion, Items.COBBLESTONE) == 5,
                "Something moved after the refusal");
        var take = companion.startWork("take_items", "all", 64, "minecraft:furnace");
        helper.assertTrue(!take.success() && !companion.hasActiveWorkOrder(), "A take from a furnace was accepted: " + take.message());
        helper.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "containers_barrel_reply")
    public static void aDisabledBarrelOrderExplainsTheRefusalWithoutPromising(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        companion.setOtherContainers(false);
        Container barrel = container(helper, NEAR, Blocks.BARREL);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        var reply = CompanionPlanCodec.decode(JsonParser.parseString("""
                {"content":"Сейчас сложу в бочку.", "tool_calls":[{"function":{"name":"queue_companion_plan","arguments":{
                 "steps":[{"action":"store_items","item":"stone","count":5,"location":"minecraft:barrel"}]}}}]}
                """).getAsJsonObject());
        var plan = reply.actions();
        var port = new CompanionServerPlanPort(helper.getLevel().getServer(), companion.getOwnerId(), "gametest-barrel-reply", () -> false);
        var outcome = CompanionPlanRunner.run(plan, port);
        helper.succeedWhen(() -> {
            helper.assertTrue(outcome.isDone(), "Waiting for the barrel refusal");
            String summary = CompanionDialogue.summarize(plan, outcome.join().report());
            String speech = CompanionDialogue.heard(plan, summary, false, false);
            helper.assertTrue(reply.text().isBlank() && speech.contains("выключены в настройках"),
                    "Unexpected barrel replies: " + reply.text() + " / " + speech);
            helper.assertTrue(!companion.hasActiveWorkOrder() && barrel.isEmpty() && count(companion, Items.COBBLESTONE) == 5,
                    "A disabled barrel order moved items or started work");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_switched_off_chest")
    public static void withTheSettingOffAnOrderForAChestStillWorks(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        companion.setOtherContainers(false);
        Container chest = container(helper, NEAR, Blocks.CHEST);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        helper.assertTrue(companion.startWork("store_items", "stone", 1, "near_player").success(), "The chest order was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed() && count(chest, Items.COBBLESTONE) == 5, companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_switched_off_sort")
    public static void withTheSettingOffTheSortingLeavesBarrelsAlone(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        companion.setOtherContainers(false);
        Container barrel = container(helper, NEAR, Blocks.BARREL);
        barrel.setItem(0, new ItemStack(Items.BREAD, 4));
        companion.startWork("sort_chests", "", 1);
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().equals("Рядом с тобой сундуков не вижу."), companion.getLastTaskResult());
            helper.assertTrue(count(barrel, Items.BREAD) == 4, "The barrel was touched");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theSettingIsSavedAndAnOldSaveWithoutItLoadsOn(GameTestHelper helper) {
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        helper.assertTrue(companion.otherContainers(), "Not on by default");
        companion.setOtherContainers(false);
        CompoundTag saved = new CompoundTag();
        companion.addAdditionalSaveData(saved);
        companion.setOtherContainers(true);
        companion.readAdditionalSaveData(saved);
        helper.assertTrue(!companion.otherContainers(), "The off setting was not kept in the save");
        saved.remove("OtherContainers");
        companion.setOtherContainers(false);
        companion.readAdditionalSaveData(saved);
        helper.assertTrue(companion.otherContainers(), "A save without the setting did not load as on");
        helper.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3000, batch = "containers_sorting")
    public static void sortingLeavesFurnacesAndHoppersAlone(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container a = container(helper, new BlockPos(9, 1, 13), Blocks.CHEST);
        Container b = container(helper, new BlockPos(12, 1, 13), Blocks.CHEST);
        Container furnace = container(helper, new BlockPos(14, 1, 13), Blocks.FURNACE);
        Container hopper = container(helper, new BlockPos(10, 1, 15), Blocks.HOPPER);
        a.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        a.setItem(1, new ItemStack(Items.OAK_LOG, 5));
        a.setItem(2, new ItemStack(Items.BONE, 3));
        b.setItem(0, new ItemStack(Items.BREAD, 10));
        b.setItem(1, new ItemStack(Items.COBBLESTONE, 3));
        companion.startWork("sort_chests", "", 1);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.hasActiveWorkOrder() && companion.didLastTaskSucceed(), companion.getLastTaskResult());
            helper.assertTrue(furnace.isEmpty() && hopper.isEmpty(), "A furnace or a hopper was used as a home chest");
            helper.assertTrue(count(a, Items.COBBLESTONE) + count(b, Items.COBBLESTONE) == 67, "Cobblestone was lost or doubled");
            helper.assertTrue(count(a, Items.OAK_LOG) + count(b, Items.OAK_LOG) == 5, "Logs were lost or doubled");
            helper.assertTrue(count(a, Items.BONE) + count(b, Items.BONE) == 3 && count(a, Items.BREAD) + count(b, Items.BREAD) == 10,
                    "Bones or bread were lost or doubled");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void containerNamesAreUnderstoodInCommandsAndPlans(GameTestHelper helper) {
        PlannedAction store = CompanionWorkCommands.parse("Олег, сложи 10 камня в бочку", "Олег");
        helper.assertTrue(store != null && "store_items".equals(store.type()) && store.count() == 10 && "stone".equals(store.item())
                && "minecraft:barrel".equals(store.location()), "Store command: " + store);
        PlannedAction take = CompanionWorkCommands.parse("забери все из бочки", "Олег");
        helper.assertTrue(take != null && "take_items".equals(take.type()) && "all".equals(take.item())
                && "minecraft:barrel".equals(take.location()), "Take command: " + take);
        PlannedAction oven = CompanionWorkCommands.parse("забери вещи из печи", "Олег");
        helper.assertTrue(oven != null && "minecraft:furnace".equals(oven.location()), "Furnace command: " + oven);
        PlannedAction old = CompanionWorkCommands.parse("сложи камень в сундук", "Олег");
        helper.assertTrue(old != null && old.count() == 1 && "near_player".equals(old.location()), "The old chest command changed: " + old);
        PlannedAction oldTake = CompanionWorkCommands.parse("забери 5 камня из сундука", "Олег");
        helper.assertTrue(oldTake != null && oldTake.count() == 5 && "near_player".equals(oldTake.location()), "The old take command changed: " + oldTake);
        String hopperPlan = "[{\"action\":\"store_items\",\"item\":\"stone\",\"count\":4,\"location\":\"minecraft:hopper\"}]";
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString(hopperPlan));
        helper.assertTrue("minecraft:hopper".equals(plan.get(0).location()), "A hopper location was not kept");
        String[] refused = {"[{\"action\":\"craft_item\",\"item\":\"minecraft:stick\",\"location\":\"minecraft:barrel\"}]",
                "[{\"action\":\"store_items\",\"item\":\"stone\",\"location\":\"minecraft:diamond_block\"}]"};
        for (String bad : refused) {
            boolean rejected = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(bad)); } catch (IllegalStateException expected) { rejected = true; }
            helper.assertTrue(rejected, "Accepted: " + bad);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theChatPathKeepsTheContainerKind(GameTestHelper helper) {
        Object[][] orders = {
                {"положи вещи в бочку", "store_items", PlannedAction.ALL_CARRIED, "minecraft:barrel"},
                {"Олег, сложи 10 камня в бочку", "store_items", 10, "minecraft:barrel"},
                {"забери всё из печи", "take_items", 64, "minecraft:furnace"},
                {"забери 5 камня из шалкера", "take_items", 5, "minecraft:shulker_box"},
                {"сложи камень в сундук", "store_items", 1, "near_player"},
                {"забери 5 камня из сундука", "take_items", 5, "near_player"}};
        for (Object[] order : orders) {
            String command = CompanionLocalCommands.route((String)order[0], "Олег");
            helper.assertTrue(command != null, "Not routed locally: " + order[0]);
            PlannedAction step = CompanionLocalCommands.action(command);
            helper.assertTrue(step.type().equals(order[1]) && step.count() == (int)order[2] && step.location().equals(order[3]),
                    order[0] + " -> " + command + " -> " + step);
        }
        PlannedAction barrelOrder = CompanionLocalCommands.action(CompanionLocalCommands.route("положи вещи в бочку", "Олег"));
        helper.assertTrue(CompanionDialogue.acknowledge(List.of(barrelOrder)).isBlank(), "Promised a barrel before the server checked the setting");
        helper.assertTrue(CompanionDialogue.describe(barrelOrder).contains("в бочку"), "The order lost the barrel");
        var wood = new PlannedAction("gather_wood", 0, 1);
        helper.assertTrue(CompanionDialogue.acknowledge(List.of(barrelOrder, wood)).isBlank(), "Announced a later step before checking the barrel");
        PlannedAction chestOrder = CompanionLocalCommands.action(CompanionLocalCommands.route("сложи камень в сундук", "Олег"));
        helper.assertTrue(CompanionDialogue.acknowledge(List.of(chestOrder)).contains("в сундук"), "The chest wording changed");
        PlannedAction oldForm = CompanionLocalCommands.action("companion work store_items 1 resources");
        helper.assertTrue("near_player".equals(oldForm.location()) && oldForm.count() == 1 && "resources".equals(oldForm.item()), "Old form: " + oldForm);
        helper.succeed();
    }

    /** «Всё» from a furnace or a brewing stand means every cell; «вещи» the result as before; a cell is named only for a block that has it. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aCellIsNamedOnlyForABlockThatHasIt(GameTestHelper helper) {
        Object[][] orders = {
                {"забери всё из печи", "minecraft:furnace", "any"},
                {"забери все вещи из коптильни", "minecraft:smoker", "any"},
                {"забери вещи из печи", "minecraft:furnace", "auto"},
                {"забери всё из бочки", "minecraft:barrel", "auto"},
                {"забери всё из варочной стойки", "minecraft:brewing_stand", "any"},
                {"положи вещи в варочную стойку", "minecraft:brewing_stand", "auto"}};
        for (Object[] order : orders) {
            String command = CompanionLocalCommands.route((String)order[0], "Олег");
            PlannedAction step = command == null ? null : CompanionLocalCommands.action(command);
            helper.assertTrue(step != null && step.location().equals(order[1]) && step.slot().equals(order[2]), order[0] + " -> " + command + " -> " + step);
        }
        String fuel = "[{\"action\":\"store_items\",\"item\":\"minecraft:coal\",\"slot\":\"fuel\",\"location\":\"minecraft:blast_furnace\"}]";
        helper.assertTrue("fuel".equals(CompanionPlanCodec.parsePlan(JsonParser.parseString(fuel)).get(0).slot()), "The fuel cell was not kept");
        // A cell the block has not, or an equipment slot, on a store or take step is the plain order: the plan is not refused for it.
        String[] plain = {
                "[{\"action\":\"store_items\",\"item\":\"stone\",\"slot\":\"fuel\",\"location\":\"minecraft:barrel\"}]",
                "[{\"action\":\"take_items\",\"item\":\"all\",\"slot\":\"any\",\"location\":\"near_player\"}]",
                "[{\"action\":\"store_items\",\"item\":\"all\",\"slot\":\"any\",\"location\":\"minecraft:furnace\"}]",
                "[{\"action\":\"store_items\",\"item\":\"all\",\"slot\":\"result\",\"location\":\"minecraft:furnace\"}]",
                "[{\"action\":\"store_items\",\"item\":\"stone\",\"slot\":\"mainhand\"}]"};
        for (String step : plain)
            helper.assertTrue("auto".equals(CompanionPlanCodec.parsePlan(JsonParser.parseString(step)).get(0).slot()), "Not the plain order: " + step);
        String[] refused = {
                "[{\"action\":\"craft_item\",\"item\":\"minecraft:stick\",\"slot\":\"result\"}]",
                "[{\"action\":\"equip_item\",\"item\":\"minecraft:iron_sword\",\"slot\":\"fuel\"}]"};
        for (String bad : refused) {
            boolean rejected = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(bad)); } catch (IllegalStateException expected) { rejected = true; }
            helper.assertTrue(rejected, "Accepted: " + bad);
        }
        helper.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_chat_barrel")
    public static void aSpokenOrderForABarrelReachesTheBarrel(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container barrel = container(helper, NEAR, Blocks.BARREL);
        Container chest = container(helper, new BlockPos(24, 1, 16), Blocks.CHEST);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        PlannedAction step = CompanionLocalCommands.action(CompanionLocalCommands.route("сложи 10 камня в бочку", "Олег"));
        helper.assertTrue(companion.startWork(step.type(), step.item(), step.count(), step.location()).success(), "The spoken order was refused");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
            String summary = CompanionDialogue.summarize(List.of(step), companion.getLastTaskResult());
            helper.assertTrue(summary.contains("Сложил") && summary.contains("в бочку"), "The result lost the barrel: " + summary);
            helper.assertTrue(count(barrel, Items.COBBLESTONE) == 10 && count(companion, Items.COBBLESTONE) == 6 && chest.isEmpty(),
                    "Wrong split: barrel " + count(barrel, Items.COBBLESTONE) + ", bag " + count(companion, Items.COBBLESTONE));
            AABB around = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(40);
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).isEmpty(), "Items were dropped");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "containers_blocked_shulker")
    public static void aShulkerBoxWithABlockOnItsLidIsNotOpened(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        Container shulker = container(helper, NEAR, Blocks.SHULKER_BOX);
        helper.setBlock(NEAR.above(), Blocks.STONE);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        helper.assertTrue(companion.startWork("store_items", "stone", 5, "minecraft:shulker_box").success(), "The order was refused at the start");
        helper.succeedWhen(() -> {
            done(helper, companion);
            helper.assertTrue(!companion.didLastTaskSucceed() && shulker.isEmpty() && count(companion, Items.COBBLESTONE) == 5,
                    "The closed shulker box was opened: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theModelCanNameAContainer(GameTestHelper helper) {
        String offered = locationEnum(OpenRouterClient.planTool()).toString();
        for (String kind : new String[] {"minecraft:barrel", "minecraft:furnace", "minecraft:hopper", "minecraft:shulker_box", "near_player", "inside_house"})
            helper.assertTrue(offered.contains("\"" + kind + "\""), "The plan schema does not offer " + kind + ": " + offered);
        helper.assertTrue(!offered.contains("chest"), "A chest id is offered, it means near_player: " + offered);
        for (String location : CompanionPlanCodec.LOCATIONS) {
            String plan = "[{\"action\":\"store_items\",\"item\":\"stone\",\"count\":4,\"location\":\"" + location + "\"}]";
            helper.assertTrue(location.equals(CompanionPlanCodec.parsePlan(JsonParser.parseString(plan)).get(0).location()), "Not accepted: " + location);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aPlacementRequestKeepsTheNamedContainerStep(GameTestHelper helper) {
        PlannedAction named = new PlannedAction("store_items", 0, 1, "all", "auto", "minecraft:barrel");
        CompanionReply reply = CompanionPlanRequirements.apply("поставь верстак и сложи вещи в бочку", new CompanionReply("", List.of(named)));
        long stores = reply.actions().stream().filter(step -> "store_items".equals(step.type())).count();
        helper.assertTrue(stores == 1 && reply.actions().stream().anyMatch(step -> "minecraft:barrel".equals(step.location())),
                "The barrel step was replaced: " + reply.actions());
        PlannedAction chest = new PlannedAction("store_items", 0, 1, "all", "auto", "minecraft:chest");
        CompanionReply inHouse = CompanionPlanRequirements.apply("поставь сундук в доме", new CompanionReply("", List.of(chest)));
        helper.assertTrue(inHouse.actions().stream().anyMatch(step -> "store_items".equals(step.type()) && "inside_house".equals(step.location())),
                "A chest step lost the house: " + inHouse.actions());
        helper.succeed();
    }

    private static JsonElement locationEnum(JsonElement node) {
        if (node.isJsonObject()) {
            JsonObject object = node.getAsJsonObject();
            if (object.has("location") && object.get("location").isJsonObject() && object.getAsJsonObject("location").has("enum"))
                return object.getAsJsonObject("location").get("enum");
            for (var entry : object.entrySet()) {
                JsonElement found = locationEnum(entry.getValue());
                if (found != null) return found;
            }
        }
        return node.isJsonArray() ? firstLocation(node.getAsJsonArray()) : null;
    }

    private static JsonElement firstLocation(JsonArray array) {
        for (JsonElement element : array) {
            JsonElement found = locationEnum(element);
            if (found != null) return found;
        }
        return null;
    }

    /** Game 15.11: «сундука у нас нет» with a chest 4 blocks away. The snapshot names chests and barrels nearby, a double chest once. */
    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "containers_nearby_line")
    public static void theSnapshotNamesTheChestsAndBarrelsNearby(GameTestHelper helper) {
        CompanionEntity companion = setup(helper);
        container(helper, NEAR, Blocks.CHEST);
        container(helper, new BlockPos(10, 1, 10), Blocks.BARREL);
        container(helper, new BlockPos(16, 1, 22), Blocks.FURNACE);
        BlockState left = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        helper.setBlock(new BlockPos(20, 1, 24), left.setValue(ChestBlock.TYPE, ChestType.LEFT));
        helper.setBlock(new BlockPos(21, 1, 24), left.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        String line = CompanionContainers.nearbyLine(helper.getLevel(), companion.blockPosition(), companion.getSearchRadius(), true);
        BlockPos chest = helper.absolutePos(NEAR), barrel = helper.absolutePos(new BlockPos(10, 1, 10));
        helper.assertTrue(line.contains("сундук " + chest.getX() + "," + chest.getY() + "," + chest.getZ() + " (6 блоков)"), "No chest: " + line);
        helper.assertTrue(line.contains("бочка (minecraft:barrel) " + barrel.getX() + "," + barrel.getY() + "," + barrel.getZ()), "No barrel: " + line);
        helper.assertTrue(line.split(" блоков\\)", -1).length - 1 == 3, "Not three (furnace out, double chest once): " + line);
        helper.succeed();
    }

    private static Container container(GameTestHelper helper, BlockPos pos, Block block) {
        helper.setBlock(pos, block);
        return (Container)helper.getBlockEntity(pos);
    }

    private static CompanionEntity setup(GameTestHelper helper) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = helper.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return companion;
    }

    private static int count(Container bag, Item item) {
        int count = 0;
        for (int slot = 0; slot < bag.getContainerSize(); slot++) if (bag.getItem(slot).is(item)) count += bag.getItem(slot).getCount();
        return count;
    }

    private static void done(GameTestHelper helper, CompanionEntity companion) {
        helper.assertTrue(!companion.isGatheringTask(), companion.getLastTaskResult());
    }
}
