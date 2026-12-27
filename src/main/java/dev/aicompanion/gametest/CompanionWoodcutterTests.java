package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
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

/** Woodcutting like a player: finish the swing before picking up, replace and upgrade the axe, reach hanging crowns. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWoodcutterTests {
    /** Game log 22.10: «каменный топор + тридцать дерева + в сундук» was rejected whole because one step asked for 30 logs. */
    @GameTest(template = "empty")
    public static void bigWoodRequestIsSplitInsteadOfRejectingWholePlan(GameTestHelper h) {
        List<PlannedAction> plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"craft_item\",\"item\":\"minecraft:stone_axe\"},"
                + "{\"action\":\"gather_wood\",\"count\":30},{\"action\":\"store_items\",\"item\":\"logs\"}]"));
        h.assertTrue(plan.size() == 4 && plan.get(1).count() == 16 && plan.get(2).count() == 14
                && plan.get(1).type().equals("gather_wood") && plan.get(2).type().equals("gather_wood")
                && plan.get(0).item().equals("minecraft:stone_axe") && plan.get(3).type().equals("store_items"), "Wood request not split in order: " + plan);
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"gather_wood\",\"count\":64}]")).stream()
                .mapToInt(PlannedAction::count).sum() == 64, "Split changed the requested amount");
        boolean rejected = false;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"gather_wood\",\"count\":65}]")); } catch (IllegalStateException expected) { rejected = true; }
        h.assertTrue(rejected, "Over-limit amount accepted");
        rejected = false;
        StringBuilder long_ = new StringBuilder("[");
        for (int i = 0; i < 9; i++) long_.append("{\"action\":\"follow\"},");
        long_.append("{\"action\":\"gather_wood\",\"count\":64}]");
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString(long_.toString())); } catch (IllegalStateException expected) { rejected = true; }
        h.assertTrue(rejected, "Split plan longer than the step limit accepted");
        h.succeed();
    }

    /** Game log 22.10: a fresh drop's pickup pulled Oleg off the next log mid-swing, so its cracks started over. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void pickupWaitsUntilTheCurrentLogIsBroken(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(18, y, 16), Blocks.OAK_LOG);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.OAK_LOG) == 3 && companion.didLastTaskSucceed(), companion.getLastTaskResult());
            h.assertTrue(companion.abandonedWoodSwings() == 0, "Swings thrown away mid-block: " + companion.abandonedWoodSwings());
        });
    }

    /** Game log 22.10: the axe broke far from the remembered bench and Oleg kept chopping by hand. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void brokenAxeIsReplacedWithStoneAxeAwayFromRememberedBench(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(2, 1, 2), Blocks.CRAFTING_TABLE); // remembered, but more than a short walk away
        ItemStack axe = new ItemStack(Items.WOODEN_AXE); axe.setDamageValue(axe.getMaxDamage() - 1);
        companion.setItemSlot(EquipmentSlot.MAINHAND, axe);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 3)); companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 8));
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(18, y, 16), Blocks.OAK_LOG);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && trunkLeft(h, 18, 16) == 0, companion.getLastTaskResult());
            ItemStack stone = companion.getMainHandItem();
            h.assertTrue(stone.is(Items.STONE_AXE) && stone.getDamageValue() > 0, "No real stone axe used after the break: " + companion.getStoredItemsSummary());
            h.assertTrue(count(companion, Items.WOODEN_AXE) == 0 && count(companion, Items.COBBLESTONE) == 0, "Tool or stone appeared for free: " + companion.getStoredItemsSummary());
            h.assertTrue(blocks(h, Blocks.CRAFTING_TABLE) == 2 && h.getBlockState(new BlockPos(2, 1, 2)).is(Blocks.CRAFTING_TABLE), "Expected a new bench from own wood next to the work");
        });
    }

    /** Game log 27.10: past the requested count Oleg chopped the rest of a 32-log dark oak by hand, though spare logs make a bench and an axe. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void axeIsMadeForTheRestOfTheTreeAfterTheTarget(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); // the tree repays wood, not iron
        for (int x = 18; x <= 19; x++) for (int y = 1; y <= 3; y++) for (int z = 16; z <= 17; z++) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
        companion.startGatheringLogs(1);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && trunkLeft(h, 18, 16) + trunkLeft(h, 19, 16) + trunkLeft(h, 18, 17) + trunkLeft(h, 19, 17) == 0, companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 3, "Iron spent on an axe nobody ordered: " + companion.getStoredItemsSummary());
            h.assertTrue(companion.getMainHandItem().is(Items.WOODEN_AXE) && companion.getMainHandItem().getDamageValue() > 0, "Rest of the tree chopped by hand: " + companion.getStoredItemsSummary());
            // Bench and axe come from 3 of the 12 logs: 12 planks less 4 for the bench, 3 for the head and 2 for 4 sticks.
            h.assertTrue(count(companion, Items.OAK_LOG) == 9 && count(companion, Items.OAK_PLANKS) == 3 && count(companion, Items.STICK) == 2
                    && blocks(h, Blocks.CRAFTING_TABLE) == 1, "Axe not paid with real wood: " + companion.getStoredItemsSummary());
        });
    }

    /** Three spare logs but two left on the tree: an axe would cost more than it saves, so the spare logs stay the player's. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void noAxeIsMadeForTheLastLogsOfATree(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        for (int x = 18; x <= 19; x++) for (int y = 1; y <= 2; y++) for (int z = 16; z <= 17; z++) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.OAK_LOG) == 8 && count(companion, Items.WOODEN_AXE) == 0
                    && blocks(h, Blocks.CRAFTING_TABLE) == 0, companion.getLastTaskResult() + " Bag=" + companion.getStoredItemsSummary());
        });
    }

    /** Logs in the bag before the order are not spare: counted from the order alone, two of them would buy an axe for the last logs. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void carriedLogsAreNotSpentOnAnAxeAfterTheTarget(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 2)); // 8 planks: short of a bench and an axe while the log is owed
        for (int x = 18; x <= 19; x++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, 16), Blocks.OAK_LOG);
        companion.startGatheringLogs(1);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.OAK_LOG) == 8 && count(companion, Items.WOODEN_AXE) == 0
                    && blocks(h, Blocks.CRAFTING_TABLE) == 0, companion.getLastTaskResult() + " Bag=" + companion.getStoredItemsSummary());
        });
    }

    /** Stone and a bench a few steps away: Oleg walks over and makes the better axe before chopping on. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void woodenAxeIsUpgradedAtNearbyWorkbench(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos bench = new BlockPos(10, 1, 16); h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_AXE));
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 3)); companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 8));
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(21, y, 16), Blocks.OAK_LOG);
        boolean[] visited = {false};
        h.onEachTick(() -> visited[0] |= companion.position().distanceToSqr(h.absoluteVec(bench.getCenter())) < 4.2 * 4.2);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && trunkLeft(h, 21, 16) == 0, companion.getLastTaskResult());
            h.assertTrue(visited[0] && blocks(h, Blocks.CRAFTING_TABLE) == 1, "Did not walk to the existing bench or placed another one");
            h.assertTrue(companion.getMainHandItem().is(Items.STONE_AXE) && companion.getMainHandItem().getDamageValue() > 0, "Stone axe not made or not used");
            h.assertTrue(count(companion, Items.WOODEN_AXE) == 1 && count(companion, Items.COBBLESTONE) == 0, "Old axe lost or stone not spent: " + companion.getStoredItemsSummary());
        });
    }

    /** Iron and diamond upgrades are for the pickaxe only; a player does not forge an iron axe for chopping. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void spareIngotsAreNotMadeIntoAnAxeWhileChopping(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos bench = new BlockPos(10, 1, 16); h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 4)); companion.setItem(1, new ItemStack(Items.STICK, 4));
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(21, y, 16), Blocks.OAK_LOG);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && trunkLeft(h, 21, 16) == 0, companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_AXE) == 0 && count(companion, Items.IRON_INGOT) == 4 && count(companion, Items.STONE_AXE) == 1,
                    "Iron axe made on its own: " + companion.getStoredItemsSummary());
        });
    }

    /** «Сруби три дерева» among four of them: he took it for three logs and stopped after one tree. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void threeTreesSaidAreThreeTreesFelled(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        int[][] trees = {{20, 16}, {20, 21}, {15, 21}, {10, 20}};
        for (int[] tree : trees) for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(tree[0], y, tree[1]), Blocks.OAK_LOG);
        PlannedAction order = CompanionWorkCommands.parse("Сруби три дерева", "Олег");
        h.assertTrue(companion.startWork(order.type(), order.item(), order.count()).success(), "Order rejected");
        h.succeedWhen(() -> {
            done(h, companion);
            long felled = java.util.Arrays.stream(trees).filter(tree -> trunkLeft(h, tree[0], tree[1]) == 0).count();
            long whole = java.util.Arrays.stream(trees).filter(tree -> trunkLeft(h, tree[0], tree[1]) == 5).count();
            h.assertTrue(felled == 3 && whole == 1, "Felled " + felled + ", untouched " + whole + ": " + companion.getLastTaskResult());
        });
    }

    /** The trunk is gone and the crown hangs: the only climb is right under it, which used to be excluded. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void hangingCrownIsReachedFromDirectlyBelow(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        companion.setItem(0, new ItemStack(Items.DIRT, 6));
        // A stone ceiling with one hole: every side column is blocked, only the cell under the logs stays open.
        for (int x = 16; x <= 20; x++) for (int z = 14; z <= 18; z++) if (x != 18 || z != 16) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        BlockPos lower = new BlockPos(18, 7, 16);
        h.setBlock(lower, Blocks.OAK_LOG); h.setBlock(lower.above(), Blocks.OAK_LOG);
        boolean[] climbed = {false};
        h.onEachTick(() -> climbed[0] |= companion.getTemporarySupportCount() > 0);
        companion.startGatheringLogs(2);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(h.getBlockState(lower).isAir() && h.getBlockState(lower.above()).isAir(), "Hanging logs left: " + companion.getLastTaskResult());
            h.assertTrue(climbed[0] && count(companion, Items.OAK_LOG) == 2, "No real climb or logs lost: " + companion.getStoredItemsSummary());
            h.assertTrue(companion.getTemporarySupportCount() == 0 && count(companion, Items.DIRT) == 6, "Supports not recovered: " + companion.getStoredItemsSummary());
        });
    }

    /** Grass in every cell he could raise a column in: it comes out and he climbs, the top of the tree does not stay hanging. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void grassWhereTheColumnGoesDoesNotStopTheClimb(GameTestHelper h) {
        CompanionEntity companion = plants(h, Blocks.SHORT_GRASS);
        BlockPos lower = new BlockPos(18, 7, 16);
        companion.startGatheringLogs(2);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(h.getBlockState(lower).isAir() && h.getBlockState(lower.above()).isAir(), "Hanging logs left: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_LOG) == 2 && count(companion, Items.DIRT) == 6, "Logs or supports lost: " + companion.getStoredItemsSummary());
        });
    }

    /** A flower is no grass: he leaves it and raises the column in the one cell that has none. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aFlowerWhereTheColumnGoesSendsHimToAFreeCell(GameTestHelper h) {
        CompanionEntity companion = plants(h, Blocks.POPPY);
        BlockPos lower = new BlockPos(18, 7, 16), free = new BlockPos(20, 1, 17);
        h.setBlock(free, Blocks.AIR);
        int flowers = blocks(h, Blocks.POPPY);
        companion.startGatheringLogs(2);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(h.getBlockState(lower).isAir() && h.getBlockState(lower.above()).isAir(), "Hanging logs left: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_LOG) == 2 && blocks(h, Blocks.POPPY) == flowers, "Flowers left: " + blocks(h, Blocks.POPPY) + " of " + flowers);
        });
    }

    /** A meadow with this plant in every cell about him, two logs of a crown hanging over it, an axe and soil for a column in the bag. */
    private static CompanionEntity plants(GameTestHelper h, Block plant) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        companion.setItem(0, new ItemStack(Items.DIRT, 6));
        for (int x = 12; x <= 24; x++) for (int z = 10; z <= 22; z++) { h.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK); h.setBlock(new BlockPos(x, 1, z), plant); }
        for (int y = 7; y <= 8; y++) h.setBlock(new BlockPos(18, y, 16), Blocks.OAK_LOG);
        return companion;
    }

    /** TREE5: within four blocks of his eyes, but the stone ceiling leaves no line of sight. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void doesNotCutAnOverheadLogThroughStone(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        BlockPos log = new BlockPos(16, 5, 16);
        for (int x = 13; x <= 19; x++) for (int z = 13; z <= 19; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        h.setBlock(log, Blocks.OAK_LOG);
        companion.startGatheringLogs(1);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(!companion.didLastTaskSucceed() && h.getBlockState(log).is(Blocks.OAK_LOG)
                    && count(companion, Items.OAK_LOG) == 0, companion.getLastTaskResult());
        });
    }

    /**
     * Game log 22.10: Oleg stood 2.5 blocks from his own bench and still reported "cannot reach the bench".
     * Usability looked only at the bench centre. A player uses a bench whose top is visible over a block in front of it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void benchIsUsableWhenOnlyItsTopIsVisible(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(16, 1, 16), Blocks.STONE); // a block in front hides the bench's side and centre
        BlockPos bench = new BlockPos(17, 1, 16); h.setBlock(bench, Blocks.CRAFTING_TABLE);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), new net.minecraft.world.phys.Vec3(15.5, 1, 16.5));
        BlockPos absoluteBench = h.absolutePos(bench);
        h.runAfterDelay(20, () -> {
            h.assertTrue(companion.onGround(), "Fixture: companion is not standing");
            int blockedCentre = 0;
            for (double fx = .35; fx <= .651; fx += .05) for (double fz = .35; fz <= .651; fz += .05) {
                var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(15 + fx, 1, 16 + fz));
                companion.setPos(at.x, at.y, at.z);
                var hit = h.getLevel().clip(new net.minecraft.world.level.ClipContext(companion.getEyePosition(), absoluteBench.getCenter(),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, companion));
                if (!hit.getBlockPos().equals(absoluteBench)) blockedCentre++;
                h.assertTrue(companion.hasCraftingTableNearby(), "Bench with a visible top not usable from " + String.format("%.2f, %.2f", fx, fz));
            }
            h.assertTrue(blockedCentre > 0, "Fixture no longer hides the bench centre");
            h.succeed();
        });
    }

    /** Game log 22.10: down a slope from his bench Oleg stopped the whole order instead of setting down a new bench from his logs. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void unreachableRememberedBenchIsReplacedFromOwnWood(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos walled = new BlockPos(27, 1, 16); // farther than the "never replace" distance of 8
        for (int x = 26; x <= 28; x++) for (int y = 1; y <= 3; y++) for (int z = 15; z <= 17; z++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        h.setBlock(walled, Blocks.CRAFTING_TABLE); // remembered and close, but no way to walk to it
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 3)); companion.setItem(1, new ItemStack(Items.OAK_LOG, 4));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:stone_pickaxe", 1).success(), "Craft order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.STONE_PICKAXE) == 1, companion.getLastTaskResult());
            // The bench set down from own wood is a travelling one: used, then picked up and carried.
            h.assertTrue(blocks(h, Blocks.CRAFTING_TABLE) == 1 && h.getBlockState(walled).is(Blocks.CRAFTING_TABLE) && count(companion, Items.CRAFTING_TABLE) == 1,
                    "Expected own bench used and carried along: " + companion.getStoredItemsSummary());
            h.assertTrue(count(companion, Items.COBBLESTONE) == 0 && count(companion, Items.OAK_LOG) < 4, "Materials not really spent: " + companion.getStoredItemsSummary());
        });
    }

    /**
     * Series w, restart and void-3 of seed 7 (21.11): down in a cut under a cliff, his bench on top of it, no walk up and no wood for a new one.
     * The way out of a cut to a bench above (cutting steps up, as a player does) was only tried for a bench already chosen, and a bench with
     * no walk to it was never chosen: «Помню верстак неподалёку, но пройти к нему сейчас не могу» five times over. He climbs out to it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBenchAboveHisCutIsClimbedOutTo(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        for (int x = 12; x <= 20; x++) for (int y = 1; y <= 8; y++) for (int z = 12; z <= 20; z++) {
            boolean shaft = Math.abs(x - 16) <= 1 && Math.abs(z - 16) <= 1;
            h.setBlock(new BlockPos(x, y, z), shaft ? Blocks.AIR : Blocks.STONE);
        }
        BlockPos bench = new BlockPos(19, 9, 16);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(bench));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:iron_pickaxe", 1).success(), "Craft order not accepted");
        java.util.Set<String> said = new java.util.LinkedHashSet<>();
        h.onEachTick(() -> said.add(companion.getLastTaskResult()));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.IRON_PICKAXE) == 1, "No iron pickaxe; he said " + said);
            h.assertTrue(h.getBlockState(bench).is(Blocks.CRAFTING_TABLE) && blocks(h, Blocks.CRAFTING_TABLE) == 0, "Not his bench on the cliff used: " + companion.getStoredItemsSummary());
        });
    }

    /**
     * Review of M5: the climb out to a bench above him went through a house too. A bench on the roof of a hut of planks, he inside with blocks in his
     * bag: the order is refused as it was before, and neither the hut nor the ground round it is touched, no block of his laid.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBenchOnTheRoofOverHimIsNoWayCutThroughTheHouse(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        for (int x = 11; x <= 21; x++) for (int y = 1; y <= 8; y++) for (int z = 11; z <= 21; z++) {
            int ring = Math.max(Math.abs(x - 16), Math.abs(z - 16));
            boolean hut = y <= 5 && ring == 2 || y == 6 && ring <= 2;
            h.setBlock(new BlockPos(x, y, z), hut ? Blocks.OAK_PLANKS : y == 1 && ring >= 3 ? Blocks.DIRT : Blocks.AIR);
        }
        BlockPos bench = new BlockPos(16, 7, 16);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(bench));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        companion.setItem(2, new ItemStack(Items.COBBLESTONE, 16));
        int planks = around(h, Blocks.OAK_PLANKS), dirt = around(h, Blocks.DIRT);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:iron_pickaxe", 1).success(), "Craft order not accepted");
        java.util.Set<String> said = new java.util.LinkedHashSet<>();
        h.onEachTick(() -> said.add(companion.getLastTaskResult()));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.getLastTaskResult().contains("Помню верстак"), "Not the refusal of a bench with no way to it; he said " + said);
            h.assertTrue(around(h, Blocks.OAK_PLANKS) == planks && around(h, Blocks.DIRT) == dirt && around(h, Blocks.COBBLESTONE) == 0 && count(companion, Items.COBBLESTONE) == 16,
                    "The hut or the ground was cut, or a block of his laid: planks " + around(h, Blocks.OAK_PLANKS) + "/" + planks + ", dirt " + around(h, Blocks.DIRT) + "/" + dirt
                            + ", cobblestone laid " + around(h, Blocks.COBBLESTONE) + "; he said " + said);
        });
    }

    /**
     * Review of M5: the end of the climb out to a bench that cannot be got to. Down a shaft of bedrock with no block to lay, the bench on top: the order
     * ends «Не смог добраться до верстака» after one wait for the way up, his things kept.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBenchAboveAShaftHeCannotCutIsGivenUp(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        for (int x = 12; x <= 20; x++) for (int y = 1; y <= 8; y++) for (int z = 12; z <= 20; z++) {
            boolean shaft = Math.abs(x - 16) <= 1 && Math.abs(z - 16) <= 1;
            h.setBlock(new BlockPos(x, y, z), shaft ? Blocks.AIR : Blocks.BEDROCK);
        }
        BlockPos bench = new BlockPos(19, 9, 16);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(bench));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:iron_pickaxe", 1).success(), "Craft order not accepted");
        int[] ticks = new int[2];
        h.onEachTick(() -> { ticks[0]++; if (companion.getLastTaskResult().contains("Выбираюсь наверх")) ticks[1]++; });
        h.succeedWhen(() -> {
            done(h, companion);
            String report = "he said «" + companion.getLastTaskResult() + "» after " + ticks[0] + " ticks, " + ticks[1] + " of them on the way up";
            h.assertTrue(companion.getLastTaskResult().contains("Не смог добраться до верстака"), "Not the end of a bench he could not get to: " + report);
            h.assertTrue(ticks[1] <= GIVEN_UP, "The wait for the way up went round: " + report);
            h.assertTrue(count(companion, Items.IRON_INGOT) == 3 && count(companion, Items.STICK) == 2 && h.getBlockState(bench).is(Blocks.CRAFTING_TABLE), "His things are not kept: " + report);
        });
    }
    /**
     * Review of the climb: the check for a building looked only a few blocks round his feet, while the steps may go twenty out. A bench on a cliff top
     * with a ring of fence two blocks from it (a yard), he in a cut ten blocks below it and well beyond that reach of the feet: the order is refused
     * as before, and neither the fence nor the rock between is cut.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBenchByAYardFarFromHisFeetIsNoWayCutThroughIt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        for (int x = 12; x <= 20; x++) for (int y = 1; y <= 8; y++) for (int z = 12; z <= 20; z++) {
            boolean shaft = Math.abs(x - 16) <= 1 && Math.abs(z - 16) <= 1;
            h.setBlock(new BlockPos(x, y, z), shaft ? Blocks.AIR : Blocks.STONE);
        }
        BlockPos bench = new BlockPos(19, 9, 16);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        for (int x = 17; x <= 21; x++) for (int z = 14; z <= 18; z++)
            if (Math.max(Math.abs(x - 19), Math.abs(z - 16)) == 2) for (int y = 9; y <= 10; y++) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_FENCE);
        companion.rememberPlaced(h.absolutePos(bench));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        int stone = around(h, Blocks.STONE), fence = around(h, Blocks.OAK_FENCE);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:iron_pickaxe", 1).success(), "Craft order not accepted");
        java.util.Set<String> said = new java.util.LinkedHashSet<>();
        h.onEachTick(() -> said.add(companion.getLastTaskResult()));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.getLastTaskResult().contains("Помню верстак"), "Not the refusal of a bench with no way to it; he said " + said);
            h.assertTrue(around(h, Blocks.STONE) == stone && around(h, Blocks.OAK_FENCE) == fence,
                    "The rock or the yard was cut: stone " + around(h, Blocks.STONE) + "/" + stone + ", fence " + around(h, Blocks.OAK_FENCE) + "/" + fence + "; he said " + said);
        });
    }

    /**
     * Review of the climb: the check knew only crafted-looking blocks, and the rescue digs raw stone. A bench on the roof of a hut of andesite the
     * player set down himself (the game tells of each block, as CompanionPlayerBuilds learns it), no door, he inside: refused as before, the hut whole.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBenchOnTheRoofOfAStoneHutOfThePlayersIsNoWayCutThroughIt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        for (int x = 11; x <= 21; x++) for (int y = 1; y <= 8; y++) for (int z = 11; z <= 21; z++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 11; x <= 21; x++) for (int y = 1; y <= 6; y++) for (int z = 11; z <= 21; z++) {
            int ring = Math.max(Math.abs(x - 16), Math.abs(z - 16));
            if (y <= 5 && ring == 2 || y == 6 && ring <= 2) placedByPlayer(h, companion, new BlockPos(x, y, z), Blocks.ANDESITE);
        }
        BlockPos bench = new BlockPos(16, 7, 16);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(bench));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        int hut = around(h, Blocks.ANDESITE);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:iron_pickaxe", 1).success(), "Craft order not accepted");
        java.util.Set<String> said = new java.util.LinkedHashSet<>();
        h.onEachTick(() -> said.add(companion.getLastTaskResult()));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.getLastTaskResult().contains("Помню верстак"), "Not the refusal of a bench with no way to it; he said " + said);
            h.assertTrue(around(h, Blocks.ANDESITE) == hut, "The hut was cut: andesite " + around(h, Blocks.ANDESITE) + "/" + hut + "; he said " + said);
        });
    }

    /** A block set down by the player, as the game tells it (CompanionPlayerBuilds learns his buildings so). */
    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos cell, Block block) {
        h.setBlock(cell, block);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)), Blocks.GRASS_BLOCK.defaultBlockState(), player));
    }

    /** One wait for the self-rescue (30 s) and the two tries of the approach after it, in ticks. */
    private static final int GIVEN_UP = 1200;

    private static int around(GameTestHelper h, Block block) {
        int result = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(9, 1, 9), new BlockPos(23, 12, 23))) if (h.getBlockState(pos).is(block)) result++;
        return result;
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
    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking() && !companion.isRecoveringSupports(), "Work still active: " + companion.getLastTaskResult());
    }
    private static int trunkLeft(GameTestHelper h, int x, int z) {
        int left = 0; for (int y = 1; y <= 8; y++) if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.OAK_LOG)) left++; return left;
    }
    private static int blocks(GameTestHelper h, Block block) {
        int result = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(31, 4, 31))) if (h.getBlockState(pos).is(block)) result++;
        return result;
    }
    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
