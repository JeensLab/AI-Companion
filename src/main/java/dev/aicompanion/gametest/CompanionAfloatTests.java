package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Afloat in a pond, an order for a furnace or a chest on the bank goes on instead of waiting for firm ground. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAfloatTests {
    private static final int DEPTH = 4;
    private static final BlockPos BANK = new BlockPos(21, DEPTH + 1, 26);

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void afloatHeSmeltsInTheFurnaceOnTheBank(GameTestHelper h) {
        CompanionEntity companion = pond(h);
        h.setBlock(BANK, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 1));
        companion.setItem(1, new ItemStack(Items.COAL, 1));
        h.runAfterDelay(40, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", 1).success(), "Smelt order refused"));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.IRON_INGOT) == 1, companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void afloatHeTakesFromTheChestOnTheBank(GameTestHelper h) {
        CompanionEntity companion = pond(h);
        h.setBlock(BANK, Blocks.CHEST);
        ((Container) h.getBlockEntity(BANK)).setItem(0, new ItemStack(Items.COBBLESTONE, 3));
        h.runAfterDelay(40, () -> h.assertTrue(companion.startWork("take_items", "all", 64, "minecraft:chest").success(), "Take order refused"));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.COBBLESTONE) == 3, companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void afloatHeSetsDownTheChestAsked(GameTestHelper h) {
        CompanionEntity companion = pond(h);
        companion.setItem(0, new ItemStack(Items.CHEST, 1));
        h.runAfterDelay(40, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "place_block", "minecraft:chest", 1).success(), "Chest order refused"));
        h.succeedWhen(() -> {
            done(h, companion);
            boolean set = false;
            for (BlockPos pos : BlockPos.betweenClosed(0, DEPTH, 0, 31, DEPTH + 3, 31)) set |= h.getBlockState(pos).is(Blocks.CHEST);
            h.assertTrue(count(companion, Items.CHEST) == 0 && set, companion.getLastTaskResult());
        });
    }

    /**
     * The order comes as he floats at the edge of the pond, his feet a block under the water's top: the bank is in reach, so he stays
     * afloat for the bench (CompanionWorkCrafting.ashore), and it goes on the bank two blocks above his feet.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void afloatHeStillBuildsTheHouse(GameTestHelper h) {
        CompanionEntity companion = pond(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        h.runAfterDelay(40, () -> {
            // By now he has mostly climbed out by himself; about 1 run in 30 still had him here at the order.
            BlockPos floating = h.absolutePos(new BlockPos(24, DEPTH - 1, 25));
            companion.teleportTo(floating.getX() + .5, floating.getY() + .9, floating.getZ() + .5);
            h.assertTrue(companion.startWork("build_house", "", 1).success(), "House order refused");
        });
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.getLastTaskResult().startsWith("Дом готов"), companion.getLastTaskResult());
        });
    }

    /** As above by a bank a block higher than the water, his feet in its top block: the bench is still two blocks up, on the bank. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void afloatByABankABlockAboveTheWaterHeStillBuildsTheHouse(GameTestHelper h) {
        CompanionEntity companion = pond(h);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) if (Math.abs(x - 26) > 2 || Math.abs(z - 26) > 2) h.setBlock(new BlockPos(x, DEPTH + 1, z), Blocks.STONE);
        BlockPos bank = h.absolutePos(new BlockPos(26, DEPTH + 2, 21));
        owner(h, companion).teleportTo(bank.getX() + .5, bank.getY(), bank.getZ() + .5);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        h.runAfterDelay(40, () -> {
            BlockPos floating = h.absolutePos(new BlockPos(24, DEPTH, 25));
            companion.teleportTo(floating.getX() + .5, floating.getY() + .05, floating.getZ() + .5);
            h.assertTrue(companion.startWork("build_house", "", 1).success(), "House order refused");
        });
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.getLastTaskResult().startsWith("Дом готов"), companion.getLastTaskResult());
        });
    }

    /** His own furnace from the bag, the bank out of reach and the owner swimming beside him: he climbs out and sets it down there. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void afloatHeTakesHisOwnFurnaceAshore(GameTestHelper h) {
        CompanionEntity companion = pond(h, 3);
        BlockPos swim = h.absolutePos(new BlockPos(26, DEPTH, 24));
        owner(h, companion).teleportTo(swim.getX() + .5, swim.getY(), swim.getZ() + .5);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 1));
        companion.setItem(1, new ItemStack(Items.COAL, 1));
        companion.setItem(2, new ItemStack(Items.FURNACE, 1));
        h.runAfterDelay(40, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "smelt_items", "minecraft:raw_iron", 1).success(), "Smelt order refused"));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.IRON_INGOT) == 1, companion.getLastTaskResult());
        });
    }

    /** Ticket 328: out in the sea, the shore beyond both the bench's reach and four blocks, a craft ordered was refused where he swam. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void farFromTheShoreHeSwimsOutAndMakesTheLadder(GameTestHelper h) {
        CompanionEntity companion = swimmingFarOut(h);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.LADDER) == 3, companion.getLastTaskResult());
        });
    }

    /** The same for a craft the work prepares itself (the pickaxe), which walks ashore but looked no farther than four blocks. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void farFromTheShoreHeSwimsOutAndMakesThePickaxe(GameTestHelper h) {
        CompanionEntity companion = pond(h, 4);
        companion.setItem(0, new ItemStack(Items.SPRUCE_PLANKS, 4));
        companion.setItem(1, new ItemStack(Items.SPRUCE_LOG, 5));
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "craft_item", "minecraft:wooden_pickaxe", 1).success(), "Craft order refused"));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.WOODEN_PICKAXE) == 1, companion.getLastTaskResult());
        });
    }

    /** No way out of the water (walls round the pond): the refusal stays, with nothing spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void withNoShoreInReachTheBenchIsStillRefused(GameTestHelper h) {
        CompanionEntity companion = swimmingFarOut(h);
        for (int x = 21; x <= 31; x++) for (int z = 21; z <= 31; z++) if (x == 21 || x == 31 || z == 21 || z == 31)
            for (int y = DEPTH + 1; y <= DEPTH + 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 40 && !companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
            h.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("безопасное место для верстака"), companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 4 && count(companion, Items.STICK) == 7, "Materials spent");
        });
    }

    /** «Стоп» on the way to the shore ends the craft: no bench and no ladder later. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void stopOnTheWayToTheShoreEndsTheCraft(GameTestHelper h) {
        CompanionEntity companion = swimmingFarOut(h);
        h.runAfterDelay(12, companion::stopGatheringForPlayer);
        h.runAfterDelay(300, () -> {
            h.assertTrue(!companion.isWorking() && count(companion, Items.LADDER) == 0 && count(companion, Items.OAK_PLANKS) == 4, companion.getLastTaskResult());
            h.succeed();
        });
    }

    /** In the middle of a pond five blocks from each shore, ordered a ladder with sticks and planks for the bench in the bag. */
    private static CompanionEntity swimmingFarOut(GameTestHelper h) {
        CompanionEntity companion = pond(h, 4);
        companion.setItem(0, new ItemStack(Items.STICK, 7));
        companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 4));
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "craft_item", "minecraft:ladder", 1).success(), "Craft order refused"));
        return companion;
    }

    private static CompanionEntity pond(GameTestHelper h) { return pond(h, 2); }

    /** Stone to {@link #DEPTH} with a pond of {@code half} blocks each way round 26, 26; he floats in the middle, the owner stands on the bank. */
    private static CompanionEntity pond(GameTestHelper h, int half) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= DEPTH; y++)
            h.setBlock(new BlockPos(x, y, z), Math.abs(x - 26) <= half && Math.abs(z - 26) <= half ? Blocks.WATER : Blocks.STONE);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, DEPTH + 1, 16);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        BlockPos water = h.absolutePos(new BlockPos(26, DEPTH, 26)), bank = h.absolutePos(new BlockPos(26, DEPTH + 1, 23 - half));
        companion.teleportTo(water.getX() + .5, water.getY(), water.getZ() + .5);
        player.teleportTo(bank.getX() + .5, bank.getY(), bank.getZ() + .5);
        return companion;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(h.getTick() > 40 && !companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
        h.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
