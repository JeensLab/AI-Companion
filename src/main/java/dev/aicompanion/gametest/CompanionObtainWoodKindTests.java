package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionCrafting;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionObtain;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Task 153: a recipe that takes planks of one wood is served by that wood only; one that takes any planks takes any. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionObtainWoodKindTests {
    private static final BlockPos NEAR_BIRCH = new BlockPos(18, 1, 16), FAR_OAK = new BlockPos(6, 1, 16);

    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindDoor")
    public static void anOakDoorWithBirchPlanksInTheBagIsMadeOfOak(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_BIRCH, Blocks.BIRCH_LOG); trunk(h, FAR_OAK, Blocks.OAK_LOG);
        companion.setItem(0, new ItemStack(Items.BIRCH_PLANKS, 4));
        var run = obtain(h, companion, "minecraft:oak_door");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_DOOR) >= 1, "No oak door: " + run.join().report() + " Bag=" + companion.getStoredItemsSummary());
            h.assertTrue(trunkLeft(h, NEAR_BIRCH, Blocks.BIRCH_LOG) == 3, "A birch was felled for an oak door");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindNone")
    public static void anOakDoorWithNoOakAboutSaysSo(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_BIRCH, Blocks.BIRCH_LOG);
        companion.setItem(0, new ItemStack(Items.BIRCH_PLANKS, 4));
        var run = obtain(h, companion, "minecraft:oak_door");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(report.contains("Дуба рядом не нашёл") && count(companion, Items.OAK_DOOR) == 0, report);
            h.assertTrue(trunkLeft(h, NEAR_BIRCH, Blocks.BIRCH_LOG) == 3 && count(companion, Items.BIRCH_PLANKS) == 4, "Birch was used: " + companion.getStoredItemsSummary());
        });
    }

    /** Plan only: any planks, mixed, make a table, sticks and a chest, and no wood is named for them. */
    @GameTest(template = "empty", batch = "woodKindAny")
    public static void recipesThatTakeAnyPlanksStillTakeAny(GameTestHelper h) {
        var mixed = List.of(new ItemStack(Items.BIRCH_PLANKS, 5), new ItemStack(Items.OAK_PLANKS, 3));
        for (String item : List.of("minecraft:crafting_table", "minecraft:stick", "minecraft:chest")) {
            var plan = CompanionObtain.plan(h.getLevel(), mixed, true, item, 1);
            h.assertTrue(plan.steps().equals(List.of(new CompanionObtain.Step("craft_item", item, 1))), item + ": " + plan);
        }
        var bare = CompanionObtain.plan(h.getLevel(), List.of(), true, "minecraft:chest", 1);
        h.assertTrue(bare.steps().equals(List.of(new CompanionObtain.Step("gather_wood", "", 2), new CompanionObtain.Step("craft_item", "minecraft:chest", 1))), "Chest: " + bare);
        h.succeed();
    }

    /** Plan only: planks asked for by name, nether stems, bamboo, stripped logs, and a gate whose sticks must not eat the oak. */
    @GameTest(template = "empty", batch = "woodKindPlans")
    public static void aNamedWoodIsCountedByItsOwnPlanksAndLogs(GameTestHelper h) {
        var planks = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.BIRCH_PLANKS, 40)), true, "minecraft:oak_planks", 4);
        h.assertTrue(planks.steps().equals(List.of(new CompanionObtain.Step("gather_wood", "minecraft:oak_log", 1), new CompanionObtain.Step("craft_item", "minecraft:oak_planks", 4))), "Planks: " + planks);
        var crimson = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.OAK_LOG, 8)), true, "minecraft:crimson_door", 1);
        h.assertTrue(crimson.steps().contains(new CompanionObtain.Step("gather_wood", "minecraft:crimson_stem", 2)), "Crimson: " + crimson);
        for (Item log : List.of(Items.STRIPPED_OAK_LOG, Items.OAK_WOOD)) {
            var door = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(log, 2)), true, "minecraft:oak_door", 1);
            h.assertTrue(door.steps().equals(List.of(new CompanionObtain.Step("craft_item", "minecraft:oak_door", 1))), log + ": " + door);
        }
        for (Item block : List.of(Items.BAMBOO_BLOCK, Items.STRIPPED_BAMBOO_BLOCK)) {
            var door = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(block, 3)), true, "minecraft:bamboo_door", 1);
            h.assertTrue(door.steps().equals(List.of(new CompanionObtain.Step("craft_item", "minecraft:bamboo_door", 1))), block + ": " + door);
        }
        var noBamboo = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.OAK_PLANKS, 40)), true, "minecraft:bamboo_door", 1);
        h.assertTrue(noBamboo.refused() || noBamboo.steps().stream().noneMatch(step -> step.type().equals("gather_wood")), "Logs cut for bamboo: " + noBamboo);
        // A gate is two oak planks and four sticks of any wood: the oak it holds is left for the gate, the sticks come of the birch.
        var gate = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.OAK_PLANKS, 2), new ItemStack(Items.BIRCH_PLANKS, 2)), true, "minecraft:oak_fence_gate", 1);
        h.assertTrue(gate.steps().equals(List.of(new CompanionObtain.Step("craft_item", "minecraft:oak_fence_gate", 1))), "Gate: " + gate);
        // The chest of a chest boat takes any planks, the boat inside the chain oak: short of planks for the chest, any logs do.
        var boat = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.OAK_PLANKS, 5), new ItemStack(Items.SPRUCE_PLANKS, 3)), true, "minecraft:oak_chest_boat", 1);
        h.assertTrue(boat.steps().contains(new CompanionObtain.Step("gather_wood", "", 2)), "Chest boat: " + boat);
        h.succeed();
    }

    /** A barrel takes slabs of any wood: a birch forest and an empty bag are enough for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindBarrelForest")
    public static void aBarrelIsMadeInABirchForest(GameTestHelper h) {
        CompanionEntity companion = equipped(h);
        trunk(h, NEAR_BIRCH, Blocks.BIRCH_LOG); trunk(h, FAR_OAK, Blocks.BIRCH_LOG);
        made(h, companion, "minecraft:barrel", Items.BARREL, 1);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindBarrelBag")
    public static void aBarrelIsMadeOfTheBirchPlanksInTheBag(GameTestHelper h) {
        CompanionEntity companion = equipped(h);
        companion.setItem(4, new ItemStack(Items.BIRCH_PLANKS, 9));
        made(h, companion, "minecraft:barrel", Items.BARREL, 1);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindBarrelShort")
    public static void aBarrelShortOfPlanksTakesABirchLog(GameTestHelper h) {
        CompanionEntity companion = equipped(h);
        trunk(h, NEAR_BIRCH, Blocks.BIRCH_LOG);
        companion.setItem(4, new ItemStack(Items.BIRCH_PLANKS, 7));
        made(h, companion, "minecraft:barrel", Items.BARREL, 1);
    }

    /** The fence takes four oak planks and two sticks, and the sticks are made of the birch. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindFence")
    public static void anOakFenceTakesItsSticksFromTheBirch(GameTestHelper h) {
        CompanionEntity companion = equipped(h);
        companion.setItem(4, new ItemStack(Items.OAK_PLANKS, 4));
        companion.setItem(5, new ItemStack(Items.BIRCH_PLANKS, 4));
        made(h, companion, "minecraft:oak_fence", Items.OAK_FENCE, 3);
    }

    /** The chest takes any planks and must not take the oak the boat is made of, whichever stack lies first: no tree is felled. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindBoatOakFirst")
    public static void anOakChestBoatWithOakFirstInTheBagFellsNoOak(GameTestHelper h) {
        chestBoat(h, new ItemStack(Items.OAK_PLANKS, 5), new ItemStack(Items.SPRUCE_PLANKS, 8));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindBoatSpruceFirst")
    public static void anOakChestBoatWithSpruceFirstInTheBagFellsNoOak(GameTestHelper h) {
        chestBoat(h, new ItemStack(Items.SPRUCE_PLANKS, 8), new ItemStack(Items.OAK_PLANKS, 5));
    }

    private static void chestBoat(GameTestHelper h, ItemStack first, ItemStack second) {
        CompanionEntity companion = equipped(h);
        trunk(h, NEAR_BIRCH, Blocks.OAK_LOG);
        companion.setItem(4, first);
        companion.setItem(5, second);
        var run = obtain(h, companion, "minecraft:oak_chest_boat");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_CHEST_BOAT) == 1, "No chest boat: " + run.join().report() + " Bag=" + companion.getStoredItemsSummary());
            h.assertTrue(trunkLeft(h, NEAR_BIRCH, Blocks.OAK_LOG) == 3, "An oak was felled with the planks in the bag");
        });
    }

    /** Stone tools in the bag and a crafting table by him. */
    private static CompanionEntity equipped(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, new ItemStack(Items.STONE_AXE));
        companion.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(2, new ItemStack(Items.STONE_SHOVEL));
        h.setBlock(new BlockPos(16, 1, 18), Blocks.CRAFTING_TABLE);
        return companion;
    }
    private static void made(GameTestHelper h, CompanionEntity companion, String item, Item result, int least) {
        var run = obtain(h, companion, item);
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, result) >= least, "Not made: " + run.join().report() + " Bag=" + companion.getStoredItemsSummary());
        });
    }

    /** A lack of iron is found as fast as before however many woods the planks are of: the search has its cap. */
    @GameTest(template = "empty", batch = "woodKindSearch")
    public static void aShieldWithoutIronNamesTheIron(GameTestHelper h) {
        var shield = CompanionCrafting.plan(h.getLevel(), bag(new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.BIRCH_PLANKS, 8),
                new ItemStack(Items.SPRUCE_PLANKS, 8)), "minecraft:shield", 1, true);
        h.assertTrue(!shield.success() && shield.shortage() && shield.missingItem() == Items.IRON_INGOT && !shield.message().contains("слишком сложная"), shield.message());
        var barrel = CompanionCrafting.plan(h.getLevel(), bag(new ItemStack(Items.OAK_PLANKS, 3), new ItemStack(Items.BIRCH_PLANKS, 2),
                new ItemStack(Items.SPRUCE_PLANKS, 2), new ItemStack(Items.JUNGLE_PLANKS, 2)), "minecraft:barrel", 1, true);
        h.assertTrue(barrel.success(), barrel.message());
        h.succeed();
    }

    /** What the recipe asks for by name is the last to be spent on its sticks and its bench. */
    @GameTest(template = "empty", batch = "woodKindSpare")
    public static void sticksAndTheBenchSpareTheNamedWood(GameTestHelper h) {
        var fences = CompanionCrafting.plan(h.getLevel(), bag(new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.BIRCH_PLANKS, 4)), "minecraft:oak_fence", 6, true);
        h.assertTrue(fences.success(), fences.message());
        var door = CompanionCrafting.plan(h.getLevel(), bag(new ItemStack(Items.OAK_PLANKS, 6), new ItemStack(Items.BIRCH_PLANKS, 4)), "minecraft:oak_door", 1, false);
        h.assertTrue(door.success(), door.message());
        h.succeed();
    }

    /** The bench takes the spare birch log, not the planks the door asks for. */
    @GameTest(template = "empty", batch = "woodKindLogBench")
    public static void theBenchSparesTheDoorsOakWithABirchLogToUse(GameTestHelper h) {
        var door = CompanionCrafting.plan(h.getLevel(), bag(new ItemStack(Items.OAK_PLANKS, 6), new ItemStack(Items.BIRCH_LOG, 1)), "minecraft:oak_door", 1, false);
        h.assertTrue(door.success(), door.message());
        h.succeed();
    }

    /** A slab is any wood: one left of another kind sends him after no tree. */
    @GameTest(template = "empty", batch = "woodKindScrapSlab")
    public static void aScrapSlabOfAnotherWoodIsNoReasonToFellOak(GameTestHelper h) {
        var carried = bag(new ItemStack(Items.BIRCH_PLANKS, 12), new ItemStack(Items.MANGROVE_PLANKS, 6), new ItemStack(Items.OAK_SLAB, 1));
        var plan = CompanionObtain.plan(h.getLevel(), carried, true, "minecraft:barrel", 1);
        h.assertTrue(plan.steps().equals(List.of(new CompanionObtain.Step("craft_item", "minecraft:barrel", 1))), "Barrel: " + plan);
        var barrel = CompanionCrafting.plan(h.getLevel(), carried, "minecraft:barrel", 1, true);
        h.assertTrue(barrel.success(), barrel.message());
        h.succeed();
    }

    /** A saw of slabs takes three planks of one wood: two birch make none of the composter's two, so both are sawn of oak. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindScrapPlanks")
    public static void aComposterWithTwoScrapBirchPlanksIsMade(GameTestHelper h) {
        CompanionEntity companion = equipped(h);
        // Two lone logs, not a trunk: a tree is felled whole, and its spare wood would hide a plan a log short.
        h.setBlock(FAR_OAK, Blocks.OAK_LOG);
        h.setBlock(NEAR_BIRCH, Blocks.OAK_LOG);
        companion.setItem(4, new ItemStack(Items.BIRCH_PLANKS, 2));
        made(h, companion, "minecraft:composter", Items.COMPOSTER, 1);
    }

    /** Plan only: a carried log is its four planks, so four oak logs are five saws of slabs and four composters need no more wood. */
    @GameTest(template = "empty", batch = "woodKindSlabLogs")
    public static void fourCompostersOfFourCarriedLogsNeedNoWood(GameTestHelper h) {
        var four = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.OAK_LOG, 4)), true, "minecraft:composter", 4);
        h.assertTrue(four.steps().equals(List.of(new CompanionObtain.Step("craft_item", "minecraft:composter", 4))), "Four: " + four);
        h.succeed();
    }

    /** No table and one log about: a bench made first would eat the birch the slabs are sawn of, so it is made after them. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "woodKindBenchAfter")
    public static void aComposterWithNoTableKeepsTheBirchForItsSlabs(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, new ItemStack(Items.STONE_AXE));
        h.setBlock(FAR_OAK, Blocks.OAK_LOG);
        companion.setItem(4, new ItemStack(Items.BIRCH_PLANKS, 6));
        made(h, companion, "minecraft:composter", Items.COMPOSTER, 1);
    }

    /** The stacks in a bag with free cells for what is crafted. */
    private static List<ItemStack> bag(ItemStack... stacks) {
        List<ItemStack> bag = new java.util.ArrayList<>(java.util.Collections.nCopies(27, ItemStack.EMPTY));
        for (int slot = 0; slot < stacks.length; slot++) bag.set(slot, stacks[slot]);
        return bag;
    }
    private static java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome> obtain(GameTestHelper h, CompanionEntity companion, String item) {
        var port = new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-wood-kind", () -> false);
        return CompanionPlanRunner.run(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"obtain_item\",\"item\":\"" + item + "\",\"count\":1}]")), port);
    }
    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }
    private static void trunk(GameTestHelper h, BlockPos base, Block log) {
        for (int y = 0; y < 3; y++) h.setBlock(base.above(y), log);
    }
    private static int trunkLeft(GameTestHelper h, BlockPos base, Block log) {
        int left = 0; for (int y = 0; y < 3; y++) if (h.getBlockState(base.above(y)).is(log)) left++; return left;
    }
    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
