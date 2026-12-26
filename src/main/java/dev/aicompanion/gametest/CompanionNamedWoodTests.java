package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** «Наруби берёзы»: a named species is the only wood he looks for, counts and takes; no name is the nearest tree as before. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNamedWoodTests {
    private static final BlockPos NEAR_OAK = new BlockPos(18, 1, 16), FAR_BIRCH = new BlockPos(6, 1, 16);

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void birchAskedTheNearerOakStands(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_OAK, Blocks.OAK_LOG); trunk(h, FAR_BIRCH, Blocks.BIRCH_LOG);
        h.assertTrue(order(h, companion, "minecraft:birch_log", 2).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(count(companion, Items.BIRCH_LOG) >= 2 && count(companion, Items.OAK_LOG) == 0 && companion.didLastTaskSucceed(),
                    companion.getLastTaskResult() + " Bag=" + companion.getStoredItemsSummary());
            h.assertTrue(trunkLeft(h, NEAR_OAK, Blocks.OAK_LOG) == 3, "The oak was touched");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void birchAskedOnlyOaksRefusesAndNamesIt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_OAK, Blocks.OAK_LOG);
        h.assertTrue(order(h, companion, "minecraft:birch_log", 2).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(companion.getLastTaskResult().contains("Берёз") && !companion.didLastTaskSucceed(), "Refusal does not name birch: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_LOG) == 0 && trunkLeft(h, NEAR_OAK, Blocks.OAK_LOG) == 3, "An oak was chopped for a birch order");
        });
    }

    /** A birch walled in on every side: it is there, so the ending says he could not get to it, not that there is none. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBirchHeCannotGetToIsNotCalledMissing(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, FAR_BIRCH, Blocks.BIRCH_LOG);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 4; dy++)
            if (dx != 0 || dz != 0 || dy == 4) h.setBlock(FAR_BIRCH.offset(dx, dy, dz), Blocks.BEDROCK);
        h.assertTrue(order(h, companion, "minecraft:birch_log", 2).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(companion.getLastTaskResult().contains("не смог добраться") && !companion.didLastTaskSucceed(), "Ending: " + companion.getLastTaskResult());
            h.assertTrue(trunkLeft(h, FAR_BIRCH, Blocks.BIRCH_LOG) == 3, "The walled birch was chopped");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void noSpeciesTakesTheNearestTree(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_OAK, Blocks.OAK_LOG); trunk(h, FAR_BIRCH, Blocks.BIRCH_LOG);
        h.assertTrue(order(h, companion, "", 2).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(count(companion, Items.OAK_LOG) >= 2 && count(companion, Items.BIRCH_LOG) == 0 && companion.didLastTaskSucceed(),
                    companion.getLastTaskResult() + " Bag=" + companion.getStoredItemsSummary());
        });
    }

    @GameTest(template = "empty")
    public static void speciesSurvivesTheSplitAndOtherItemsMeanAnyLog(GameTestHelper h) {
        List<PlannedAction> plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"gather_wood\",\"item\":\"minecraft:birch_log\",\"count\":20}]"));
        h.assertTrue(plan.size() == 2 && plan.stream().allMatch(step -> step.item().equals("minecraft:birch_log")) && plan.stream().mapToInt(PlannedAction::count).sum() == 20,
                "Species lost in the split: " + plan);
        for (String bad : List.of("minecraft:stone", "minecraft:bamboo_block", "minecraft:birch_planks", "birch")) {
            var any = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"gather_wood\",\"item\":\"" + bad + "\",\"count\":2}]"));
            h.assertTrue(any.size() == 1 && any.get(0).item().isEmpty(), bad + " kept as a wood species: " + any);
        }
        // Any item of the species tag names it; no item is any log.
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"gather_wood\",\"item\":\"minecraft:stripped_birch_log\",\"count\":2},{\"action\":\"gather_wood\",\"count\":2}]")).size() == 2, "Stripped log or empty item refused");
        h.succeed();
    }

    /** An urgent order parks the rest of the chopping: the species goes with it, or the resumed order would take any tree. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void parkedOrderKeepsTheSpecies(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, FAR_BIRCH, Blocks.BIRCH_LOG);
        h.assertTrue(order(h, companion, "minecraft:birch_log", 3).success(), "Order not accepted");
        h.runAfterDelay(20, () -> {
            h.assertTrue(companion.parkWork(), "Nothing parked");
            CompoundTag tag = new CompoundTag();
            companion.saveWithoutId(tag);
            h.assertTrue("minecraft:birch_log".equals(tag.getString("ParkedItem")), "Parked item: '" + tag.getString("ParkedItem") + "'");
            h.succeed();
        });
    }

    /** «Добудь берёзовые брёвна» names the species; in a chain only what takes any planks stays any logs. */
    @GameTest(template = "tall_tree")
    public static void obtainedLogsKeepTheirSpeciesOnlyAtTheTop(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, new net.minecraft.world.item.ItemStack(Items.OAK_LOG, 5));
        var top = companion.obtainPlan("minecraft:birch_log", 3);
        h.assertTrue(top.steps().size() == 1 && top.steps().get(0).type().equals("gather_wood") && top.steps().get(0).item().equals("minecraft:birch_log")
                && top.steps().get(0).count() == 3, "Top-level species lost (oaks in the bag are no birch): " + top);
        var chain = companion.obtainPlan("minecraft:chest", 3);
        h.assertTrue(chain.steps().stream().filter(step -> step.type().equals("gather_wood")).allMatch(step -> step.item().isEmpty()), "Wood in a chain named a species: " + chain);
        h.succeed();
    }

    /** Every cell taken, one by a part stack of oak: no birch fits, and he says so before the first blow instead of hacking at log after log. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void birchWithNoRoomInTheBagIsNotHackedAt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_OAK, Blocks.BIRCH_LOG);
        fullBag(companion, new ItemStack(Items.OAK_LOG, 20));
        h.assertTrue(order(h, companion, "minecraft:birch_log", 3).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(companion.getLastTaskResult().contains("В сумке нет места для брёвен") && !companion.didLastTaskSucceed(), "Ending: " + companion.getLastTaskResult());
            h.assertTrue(trunkLeft(h, NEAR_OAK, Blocks.BIRCH_LOG) == 3, "The birch was chopped");
        });
    }

    /** The same bag and no species named: the nearer birch has no room, the oak farther off has, and it is the oak he takes. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void theWoodThatStillFitsIsChopped(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_OAK, Blocks.BIRCH_LOG); trunk(h, FAR_BIRCH, Blocks.OAK_LOG);
        fullBag(companion, new ItemStack(Items.OAK_LOG, 20));
        h.assertTrue(order(h, companion, "", 3).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(count(companion, Items.OAK_LOG) == 23 && companion.didLastTaskSucceed(), "Ending: " + companion.getLastTaskResult());
            h.assertTrue(trunkLeft(h, NEAR_OAK, Blocks.BIRCH_LOG) == 3, "The birch was chopped");
        });
    }

    /** Shears in a full bag and leaves round the trunk: the leaf cut out of the way needs no room, he does not cut the same one for ever. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aLeafWithNoRoomInTheBagStillComesOutOfTheWay(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_OAK, Blocks.BIRCH_LOG);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy < 3; dy++) if (dx != 0 || dz != 0)
            h.setBlock(NEAR_OAK.offset(dx, dy, dz), Blocks.BIRCH_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1));
        fullBag(companion, new ItemStack(Items.BIRCH_LOG, 20));
        companion.setItem(1, new ItemStack(Items.SHEARS));
        h.assertTrue(order(h, companion, "minecraft:birch_log", 3).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(count(companion, Items.BIRCH_LOG) == 23 && companion.didLastTaskSucceed(), "Ending: " + companion.getLastTaskResult());
        });
    }

    /** No shovel, no log for one that fits, but room for the soil he was asked for: he digs it with his hands. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void soilIsDugWhenOnlyTheLogsForAShovelHaveNoRoom(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        trunk(h, NEAR_OAK, Blocks.BIRCH_LOG);
        for (int x = 18; x < 22; x++) h.setBlock(new BlockPos(x, 1, 19), Blocks.DIRT);
        fullBag(companion, new ItemStack(Items.OAK_LOG, 1));
        companion.setItem(1, new ItemStack(Items.DIRT, 20));
        ServerPlayer owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "gather_dirt", "", 3).success(), "Order not accepted");
        h.succeedWhen(() -> {
            idle(h, companion);
            h.assertTrue(count(companion, Items.DIRT) == 23 && companion.didLastTaskSucceed(), "Ending: " + companion.getLastTaskResult());
        });
    }

    /** An axe in his hand and no empty cell: this stack and cobblestone in all the others. */
    private static void fullBag(CompanionEntity companion, ItemStack first) {
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        companion.setItem(0, first);
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
    }

    private static CompanionActionResult order(GameTestHelper h, CompanionEntity companion, String item, int count) {
        ServerPlayer owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        return CompanionEvents.executeAction(owner, "gather_wood", item, count);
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
    private static void idle(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking() && !companion.isRecoveringSupports(), "Work still active: " + companion.getLastTaskResult());
    }
    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
