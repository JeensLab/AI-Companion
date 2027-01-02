package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Game log 22.10 (build f21ae3e) and Tolik's screenshot: «Нужно подойти к известному верстаку. Известные места: minecraft:furnace
 * на 21, 70, -129 …» — the house was refused because a bench was remembered somewhere far away, and the list was read aloud.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBenchTests {
    /** A bench remembered 21 blocks away is too far to walk to: like the other orders, he sets down his own and builds. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void farRememberedBenchDoesNotStopTheHouse(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos far = new BlockPos(1, 1, 1);
        h.setBlock(far, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(far));
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        h.assertTrue(companion.startWork("build_house", "", 1).success(), "House work rejected");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().startsWith("Дом готов"), companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(far).is(Blocks.CRAFTING_TABLE), "The remembered bench was taken");
        });
    }

    /** His bench is sunk in the ground, and the cell over it is the first he looks at for the furnace: it goes beside, and the bench still makes the pickaxe. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void theFurnaceIsNotSetOnTopOfHisBenchInTheGround(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos at = companion.blockPosition(), bench = at.offset(-1, -1, -1);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, 1, 3)))
            h.getLevel().setBlockAndUpdate(pos, (pos.getY() < at.getY() ? Blocks.DIRT : Blocks.AIR).defaultBlockState());
        h.getLevel().setBlockAndUpdate(bench, Blocks.CRAFTING_TABLE.defaultBlockState());
        companion.rememberPlaced(bench);
        companion.setItem(0, new ItemStack(Items.FURNACE));
        companion.setItem(1, new ItemStack(Items.IRON_INGOT, 3));
        companion.setItem(2, new ItemStack(Items.STICK, 2));
        var placed = companion.placeBlockResult("minecraft:furnace");
        h.assertTrue(placed.success() && h.getLevel().getBlockState(bench.above()).isAir(), "The furnace is on the bench: " + placed.message());
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "craft_item", "minecraft:iron_pickaxe", 1).success(), "Craft order refused");
        h.succeedWhen(() -> h.assertTrue(count(companion, Items.IRON_PICKAXE) == 1, companion.getLastTaskResult()));
    }

    /** Where the sealed bench of the next two tests stands: six blocks east of him, shut in bedrock on every side, so that no way leads to it. */
    private static final BlockPos SEALED = new BlockPos(22, 2, 3);

    /** At the north edge of the arena, an oak beside him and a bench he remembers (it is seen, as the neighbouring arena's was) but cannot reach. */
    private static CompanionEntity sealedBenchAndAnOak(GameTestHelper h) {
        CompanionEntity companion = CompanionHouseTests.groundedSetup(h);
        CompanionHouseTests.noTrees(h);
        CompanionHouseTests.tools(companion);
        CompanionHouseTests.playerAway(h);
        BlockPos start = h.absolutePos(new BlockPos(16, CompanionHouseTests.GROUND + 1, 3));
        companion.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(20, y, 4), Blocks.OAK_LOG);
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(19, 5, 3), new BlockPos(21, 6, 5))) if (h.getBlockState(pos).isAir()) h.setBlock(pos, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        h.setBlock(SEALED, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(SEALED));
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) h.setBlock(SEALED.relative(side), Blocks.BEDROCK);
        return companion;
    }

    /**
     * A bench he remembers but no way leads to (in the game a table behind a wall, in the tests the next arena's, seen over the edge),
     * an empty bag and an oak beside him: the order ended «Помню верстак неподалёку, но пройти к нему сейчас не могу, а дерева на новый
     * не хватает» instead of cutting the tree. Now he cuts it and makes the pickaxe (a 3×3 recipe: at a bench of his own).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void unreachableBenchDoesNotStopTheOrderFromAnEmptyBagBesideATree(GameTestHelper h) {
        CompanionEntity companion = sealedBenchAndAnOak(h);
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "craft_item", "minecraft:wooden_pickaxe", 1).success(), "Craft order refused");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.WOODEN_PICKAXE) == 1, companion.getLastTaskResult());
        });
    }

    /** A craft at a bench has no wood trip to follow: the tree in sight changes nothing, the refusal still names the bench, not the planks. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void unreachableBenchWithATreeInSightIsStillSaidAsTheBenchForABenchCraft(GameTestHelper h) {
        CompanionEntity companion = sealedBenchAndAnOak(h);
        companion.setItem(0, new ItemStack(Items.WHEAT, 3));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "craft_item", "minecraft:bread", 1).success(), "Craft order refused");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
            h.assertTrue(companion.getLastTaskResult().contains("Помню верстак неподалёку"), "The refusal is not the bench's: " + companion.getLastTaskResult());
        });
    }

    /** A bench eight blocks away: he walks to it and makes the ladder, instead of «go to the known bench» and a list of places. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void benchAFewStepsAwayIsWalkedToForAnyRecipe(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos bench = new BlockPos(24, 1, 16);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(bench));
        companion.setItem(0, new ItemStack(Items.STICK, 7));
        var result = CompanionEvents.executeAction(owner(h, companion), "craft_item", "minecraft:ladder", 1);
        h.assertTrue(result.success(), "Craft order refused: " + result.message());
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.LADDER) == 3 && count(companion, Items.STICK) == 0, companion.getLastTaskResult());
            int benches = 0;
            for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(31, 4, 31))) if (h.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) benches++;
            h.assertTrue(benches == 1, "Another bench was set down: " + benches);
        });
    }

    /**
     * Nurik's game 06.12: deep in the mine with a bench and stone but no wood, the stone pickaxe was refused three times for want of
     * «Бамбук» — the stick recipe the search happened to try first. The refusal names the wood a player would go for.
     */
    @GameTest(template = "empty")
    public static void aStonePickaxeShortOfWoodNamesTheLogsNotTheBamboo(GameTestHelper h) {
        var bag = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        bag.set(0, new ItemStack(Items.CRAFTING_TABLE));
        bag.set(1, new ItemStack(Items.COBBLESTONE, 12));
        var plan = dev.aicompanion.entity.CompanionCrafting.plan(h.getLevel(), bag, "minecraft:stone_pickaxe", 1, false);
        h.assertTrue(!plan.success() && plan.shortage(), "The shortage was not a shortage: " + plan.message());
        String said = plan.message().toLowerCase(java.util.Locale.ROOT);
        h.assertTrue(said.contains("log") && !said.contains("bamboo"), "The logs are not named: " + plan.message());
        h.succeed();
    }

    /**
     * The refusal names what the bag really lacks, not a way the search tried around it: a shield from spruce logs lacks the iron
     * (the oak planks that fell short before the spruce ones were made are no answer); a torch with no coal lacks the coal, not
     * the coal block it would come from; a coal block from five coal lacks the coal, not itself.
     */
    @GameTest(template = "empty")
    public static void theRefusalNamesWhatIsMissingNotAWayAroundIt(GameTestHelper h) {
        var bag = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        bag.set(0, new ItemStack(Items.SPRUCE_LOG, 2));
        var shield = dev.aicompanion.entity.CompanionCrafting.plan(h.getLevel(), bag, "minecraft:shield", 1, true);
        h.assertTrue(!shield.success() && shield.message().contains("«Iron Ingot»"), "The shield's iron is not named: " + shield.message());
        bag.set(0, new ItemStack(Items.STICK, 4));
        var torch = dev.aicompanion.entity.CompanionCrafting.plan(h.getLevel(), bag, "minecraft:torch", 4, false);
        h.assertTrue(!torch.success() && torch.message().contains("«Coal»"), "The torch's coal is not named: " + torch.message());
        bag.set(0, new ItemStack(Items.COAL, 5));
        var block = dev.aicompanion.entity.CompanionCrafting.plan(h.getLevel(), bag, "minecraft:coal_block", 1, true);
        h.assertTrue(!block.success() && block.message().contains("«Coal»"), "The coal block's coal is not named: " + block.message());
        h.succeed();
    }

    /**
     * Game 15.11 (AgentTest, a pit under dark oak crowns): afloat in water with planks and logs, the pickaxe order said
     * «Сейчас подготовлюсь» and stood 90 s until the stall stop, the bench never set down nor the pickaxe made.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void afloatHeStillMakesThePickaxe(GameTestHelper h) { afloatPickaxe(h, false, 4, 40); }

    /** A bench known at the base makes his new one a travelling bench: set down from the water by a bank in reach, he takes it back afloat too. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void afloatHeTakesHisTravellingBenchBack(GameTestHelper h) { afloatPickaxe(h, true, 2, 0); }

    private static void afloatPickaxe(GameTestHelper h, boolean baseBench, int depth, int settle) {
        CompanionEntity companion = setup(h);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= depth; y++)
            h.setBlock(new BlockPos(x, y, z), x >= 24 && x <= 28 && z >= 24 && z <= 28 ? Blocks.WATER : Blocks.STONE);
        if (baseBench) { h.setBlock(new BlockPos(8, depth + 1, 8), Blocks.CRAFTING_TABLE); companion.rememberPlaced(h.absolutePos(new BlockPos(8, depth + 1, 8))); }
        companion.teleportTo(h.absolutePos(new BlockPos(26, depth, 26)).getX() + .5, h.absolutePos(new BlockPos(26, depth, 26)).getY(), h.absolutePos(new BlockPos(26, depth, 26)).getZ() + .5);
        owner(h, companion).teleportTo(h.absolutePos(new BlockPos(26, depth + 1, 21)).getX() + .5, h.absolutePos(new BlockPos(26, depth + 1, 21)).getY(), h.absolutePos(new BlockPos(26, depth + 1, 21)).getZ() + .5);
        companion.setItem(0, new ItemStack(Items.SPRUCE_PLANKS, 4));
        companion.setItem(1, new ItemStack(Items.SPRUCE_LOG, 5));
        // Settled afloat in deep water (40 ticks), bobbing a little under the surface as in the game, the bank is two blocks over his feet:
        // out of reach for the bench. Ordered at once in shallow water, it is in reach and the bench is set down from the water.
        Runnable order = () -> h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "craft_item", "minecraft:wooden_pickaxe", 1).success(), "Craft order refused");
        if (settle == 0) order.run(); else h.runAfterDelay(settle, order);
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() >= settle && !companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.WOODEN_PICKAXE) == 1, companion.getLastTaskResult());
            if (baseBench) h.assertTrue(companion.getLastTaskResult().contains("забрал"), companion.getLastTaskResult());
        });
    }

    /**
     * #149: the walk to a bench is decided by one plan instead of two (a plan of 64 chests costs 7-15 ms, in the tick of the order).
     * The answer must stay the one both plans gave: possible at a bench, and here either needing one set down or impossible. And a
     * plan that does not send him to the bench is the plan made here (craftItemResult takes it as it is). Items whose chain touches
     * the 3×3 grid, the bench or the cutter and some that do not, the rich bag and the empty one, without and with a stonecutter in
     * reach: a sweep of every recipe held the server thread for 15 s in one tick.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void theWalkToABenchIsTheOneThatTwoPlansGave(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos bench = new BlockPos(24, 1, 16);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        companion.rememberPlaced(h.absolutePos(bench));
        var level = h.getLevel();
        String[] items = {"minecraft:chest", "minecraft:oak_planks", "minecraft:stick", "minecraft:crafting_table", "minecraft:furnace", "minecraft:torch",
                "minecraft:stone_stairs", "minecraft:stone_brick_stairs", "minecraft:iron_pickaxe", "minecraft:anvil", "minecraft:bread", "minecraft:oak_door", "minecraft:bucket"};
        ItemStack[][] bags = {
                {new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.IRON_INGOT, 64),
                        new ItemStack(Items.IRON_BLOCK, 64), new ItemStack(Items.WHEAT, 32), new ItemStack(Items.COAL, 32), new ItemStack(Items.STONE, 64)},
                {}};
        int walks = 0, checked = 0, same = 0;
        for (boolean cutter : new boolean[] {false, true}) {
            if (cutter) h.setBlock(new BlockPos(17, 1, 16), Blocks.STONECUTTER);
            for (ItemStack[] bag : bags) {
                for (int slot = 0; slot < companion.getContainerSize(); slot++) companion.setItem(slot, ItemStack.EMPTY);
                for (int slot = 0; slot < bag.length; slot++) companion.setItem(slot, bag[slot].copy());
                var carried = new java.util.ArrayList<ItemStack>();
                for (int slot = 0; slot < companion.getContainerSize(); slot++) carried.add(companion.getItem(slot).copy());
                for (String item : items) {
                    var atBench = dev.aicompanion.entity.CompanionCrafting.plan(level, carried, item, 8, true, cutter);
                    var here = dev.aicompanion.entity.CompanionCrafting.plan(level, carried, item, 8, false, cutter);
                    boolean twoPlans = atBench.success() && (here.placeTable() || !here.success());
                    String why = " for 8 " + item + " (cutter " + cutter + ", bag " + carried.stream().filter(s -> !s.isEmpty()).toList() + ")";
                    h.assertTrue(companion.benchWalkNeeded(item, 8) == twoPlans, "The walk to a bench is not " + twoPlans + why);
                    // Not sent to the bench, the craft takes the plan made at it: it must be the one made here.
                    if (atBench.success() && !atBench.needsBench()) {
                        h.assertTrue(here.success() && !here.placeTable() && here.message().equals(atBench.message())
                                && net.minecraft.world.item.ItemStack.listMatches(here.inventory(), atBench.inventory()), "The plan here is not the one at a bench" + why);
                        same++;
                    }
                    checked++;
                    if (twoPlans) walks++;
                }
            }
        }
        h.assertTrue(walks > 4 && walks < checked && same > 4, "The sweep proves nothing: " + walks + " walks, " + same + " plans alike, of " + checked);
        h.succeed();
    }


    /**
     * A bow with enchantments or a name is not spent as a plain ingredient, as the game's recipe book does not spend it: a plain one is
     * taken, worn or not, or made of sticks and string, and with neither the craft is refused and nothing leaves the bag.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aSpecialBowOrRodIsNotAnIngredient(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        ItemStack power = new ItemStack(Items.BOW), worn = new ItemStack(Items.BOW), named = new ItemStack(Items.FISHING_ROD);
        power.enchant(h.getLevel().registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.POWER), 1);
        worn.setDamageValue(50);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Счастливая"));
        ItemStack stone = new ItemStack(Items.COBBLESTONE, 7), dust = new ItemStack(Items.REDSTONE);
        // The special one lies first each time: the old craft took whichever came first.
        craftKeeping(h, companion, "minecraft:dispenser", true, power, worn, stone, dust);
        craftKeeping(h, companion, "minecraft:dispenser", true, power, stone, dust, new ItemStack(Items.STICK, 3), new ItemStack(Items.STRING, 3));
        craftKeeping(h, companion, "minecraft:dispenser", false, power, stone, dust);
        craftKeeping(h, companion, "minecraft:carrot_on_a_stick", true, named, new ItemStack(Items.FISHING_ROD), new ItemStack(Items.CARROT));
        h.succeed();
    }

    /** Crafts one of the item from this bag: the first stack stays whatever comes of it, and no plain one like it is left over. */
    private static void craftKeeping(GameTestHelper h, CompanionEntity companion, String item, boolean made, ItemStack... bag) {
        for (int slot = 0; slot < companion.getContainerSize(); slot++) companion.setItem(slot, slot < bag.length ? bag[slot].copy() : ItemStack.EMPTY);
        var result = companion.craftItemResult(item, 1);
        String after = item + ": " + result.message() + " Bag: " + companion.getStoredItemsSummary();
        h.assertTrue(result.success() == made, (made ? "Not made, " : "Made of the special one, ") + after);
        boolean kept = false;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) kept |= ItemStack.matches(companion.getItem(slot), bag[0]);
        h.assertTrue(kept && count(companion, bag[0].getItem()) == 1, "The special one was spent, " + after);
        if (!made) for (int slot = 0; slot < bag.length; slot++) h.assertTrue(count(companion, bag[slot].getItem()) == bag[slot].getCount(), "Something was spent on a refusal, " + after);
    }

    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        return companion;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
