package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.*;
import dev.aicompanion.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLivingTests {
    @GameTest(template = "tall_tree", timeoutTicks = 180)
    public static void creeperTargetsNearestCompanionAndExplodes(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true);
        var creeper = helper.spawn(EntityType.CREEPER, 18, 1, 16);
        helper.succeedWhen(() -> helper.assertTrue(creeper.isRemoved(), "Creeper did not use its normal fuse near Oleg"));
    }
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void guardFollowsMovingOwner(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setProtecting(true); double start = companion.getX();
        var player = helper.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos dest = helper.absolutePos(new BlockPos(27, 1, 16)); player.teleportTo(dest.getX() + .5, dest.getY(), dest.getZ() + .5);
        helper.succeedWhen(() -> helper.assertTrue(companion.isProtecting() && companion.getX() > start + 5 && companion.distanceToSqr(player) < 25, "Guard stayed behind"));
    }
    @GameTest(template = "tall_tree", timeoutTicks = 250)
    public static void guardAttacksThreatWhileFollowing(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD)); companion.setProtecting(true);
        var zombie = helper.spawn(EntityType.ZOMBIE, 18, 1, 16); zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // daylight: no burning instead of a hit
        helper.succeedWhen(() -> helper.assertTrue(zombie.getHealth() < 20 && companion.isProtecting(), "Guard did not fight a nearby threat"));
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void retrievesExactAmountAndLeavesOtherItems(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container chest = chest(helper, 22); chest.setItem(0, new ItemStack(Items.OAK_LOG, 15)); chest.setItem(1, new ItemStack(Items.DIAMOND, 3));
        companion.startWork("take_items", "logs", 7);
        helper.succeedWhen(() -> { done(helper, companion); helper.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.OAK_LOG) == 7 && count(chest, Items.OAK_LOG) == 8 && count(chest, Items.DIAMOND) == 3, companion.getLastTaskResult()); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void takesAllIncludingToolsWithoutDuplication(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container chest = chest(helper, 22);
        chest.setItem(0, new ItemStack(Items.OAK_LOG, 8)); chest.setItem(1, new ItemStack(Items.WOODEN_AXE));
        companion.startWork("take_items", "all", 1);
        helper.succeedWhen(() -> { done(helper, companion); helper.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.OAK_LOG) == 8 && count(companion, Items.WOODEN_AXE) == 1 && chest.isEmpty(), companion.getLastTaskResult()); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void fullBagPreservesChestContents(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container chest = chest(helper, 22); chest.setItem(0, new ItemStack(Items.OAK_LOG, 10));
        for (int slot = 0; slot < 27; slot++) companion.setItem(slot, new ItemStack(Items.DIAMOND, 64));
        companion.startWork("take_items", "logs", 7);
        helper.succeedWhen(() -> { done(helper, companion); helper.assertTrue(!companion.didLastTaskSucceed() && count(chest, Items.OAK_LOG) == 10 && count(companion, Items.OAK_LOG) == 0, "Chest items lost with full bag"); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void partialWithdrawalReportsShortage(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container chest = chest(helper, 22); chest.setItem(0, new ItemStack(Items.OAK_LOG, 3)); companion.startWork("take_items", "logs", 7);
        helper.succeedWhen(() -> { done(helper, companion); helper.assertTrue(!companion.didLastTaskSucceed() && count(companion, Items.OAK_LOG) == 3 && chest.isEmpty(), "Partial withdrawal claimed full success or lost items"); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void chestMaterialsCanThenBeCrafted(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container chest = chest(helper, 22); chest.setItem(0, new ItemStack(Items.OAK_LOG, 4)); companion.startWork("take_items", "logs", 4);
        helper.succeedWhen(() -> { done(helper, companion); helper.assertTrue(count(companion, Items.OAK_LOG) == 4, companion.getLastTaskResult());
            helper.assertTrue(companion.craftItemResult("minecraft:wooden_pickaxe", 1).success() && count(companion, Items.WOODEN_PICKAXE) == 1 && chest.isEmpty(), "Retrieved resources not usable for crafting"); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 140)
    public static void placementAndCraftingExposeTimedAnimationAndItem(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true); companion.setItem(0, new ItemStack(Items.CHEST));
        helper.assertTrue(companion.placeBlockResult("minecraft:chest").success() && companion.actionAnimation() == 1 && companion.actionItem().is(Items.CHEST) && count(companion, Items.CHEST) == 0, "Placement missing animation or duplicated material");
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 4));
        helper.runAtTickTime(15, () -> {
            helper.assertTrue(companion.actionAnimation() == 0, "Placement pose stuck");
            helper.assertTrue(companion.craftItemResult("minecraft:wooden_sword", 1).success() && companion.actionAnimation() != 0, "Crafting pose missing");
        });
        helper.runAtTickTime(40, () -> { helper.assertTrue(companion.actionAnimation() == 0 && count(companion, Items.WOODEN_SWORD) == 1, "Crafting did not complete or pose stuck"); helper.succeed(); });
    }
    @GameTest(template = "tall_tree")
    public static void aBedAndADoorStandWithBothHalves(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true);
        companion.setItem(0, new ItemStack(Items.WHITE_BED)); companion.setItem(1, new ItemStack(Items.OAK_DOOR));
        var placedBed = companion.placeBlockResult("minecraft:white_bed");
        helper.assertTrue(placedBed.success(), placedBed.message());
        // Both halves are read from the world: the foot and the head, then the lower and the upper one.
        var bed = found(helper, Blocks.WHITE_BED);
        helper.assertTrue(bed.size() == 2, "Halves of the bed: " + bed);
        var placedDoor = companion.placeBlockResult("minecraft:oak_door");
        helper.assertTrue(placedDoor.success(), placedDoor.message());
        var door = found(helper, Blocks.OAK_DOOR);
        helper.assertTrue(door.size() == 2 && door.get(1).equals(door.get(0).above()), "Halves of the door: " + door);
        helper.assertTrue(count(companion, Items.WHITE_BED) == 0 && count(companion, Items.OAK_DOOR) == 0, "Not spent from the bag");
        helper.succeed();
    }
    /** Tall grass is two cells of one plant: its upper half goes as the lower one is built over, and must not take the door with it. */
    @GameTest(template = "tall_tree")
    public static void aDoorSetInTallGrassStandsWhole(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true);
        for (int x = 12; x <= 20; x++) for (int z = 12; z <= 20; z++) if (x != 16 || z != 16) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            net.minecraft.world.level.block.DoublePlantBlock.placeAt(helper.getLevel(), Blocks.TALL_GRASS.defaultBlockState(), helper.absolutePos(new BlockPos(x, 1, z)), 2);
        }
        companion.setItem(0, new ItemStack(Items.OAK_DOOR));
        var placed = companion.placeBlockResult("minecraft:oak_door");
        var door = found(helper, Blocks.OAK_DOOR);
        helper.assertTrue(placed.success() && door.size() == 2 && door.get(1).equals(door.get(0).above()), "Halves of the door: " + door + ", " + placed.message());
        helper.assertItemEntityNotPresent(Items.OAK_DOOR, new BlockPos(16, 1, 16), 6);
        helper.succeed();
    }
    @GameTest(template = "tall_tree")
    public static void noRoomForTheSecondHalfSpendsNothing(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true);
        // One free cell beside him and stone everywhere else: a single block fits there, a bed or a door does not.
        for (int x = 12; x <= 20; x++) for (int z = 12; z <= 20; z++) for (int y = 1; y <= 4; y++)
            if (!(x == 16 && z == 16 && y <= 2) && !(x == 17 && z == 16 && y == 1)) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        // Over it a top slab: his eyes still see under it into the cell, the upper half of a door has no room.
        helper.setBlock(new BlockPos(17, 2, 16), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        companion.setItem(0, new ItemStack(Items.WHITE_BED)); companion.setItem(1, new ItemStack(Items.OAK_DOOR)); companion.setItem(2, new ItemStack(Items.COBBLESTONE));
        var bed = companion.placeBlockResult("minecraft:white_bed");
        var door = companion.placeBlockResult("minecraft:oak_door");
        helper.assertTrue(!bed.success() && !door.success(), bed.message() + " / " + door.message());
        helper.assertTrue(count(companion, Items.WHITE_BED) == 1 && count(companion, Items.OAK_DOOR) == 1
                && helper.getBlockState(new BlockPos(17, 1, 16)).isAir(), "Something was spent or left standing");
        helper.assertTrue(companion.placeBlockResult("minecraft:cobblestone").success(), "The one free cell is not usable at all");
        helper.succeed();
    }
    /** A bed or a door whose item names a side or a half of its own: the other half goes where the room is, the player's block beside it stays. */
    @GameTest(template = "tall_tree")
    public static void theItemsOwnStateDoesNotMoveTheSecondHalf(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true);
        for (int x = 12; x <= 20; x++) for (int z = 12; z <= 20; z++) for (int y = 1; y <= 4; y++)
            if (!(x == 16 && z == 16 && y <= 2) && !(x >= 17 && x <= 18 && z == 16 && y == 1)) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 17; x <= 18; x++) helper.setBlock(new BlockPos(x, 2, 16), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        BlockPos players = new BlockPos(17, 1, 15), foot = new BlockPos(17, 1, 16), head = new BlockPos(18, 1, 16);
        helper.setBlock(players, Blocks.DIAMOND_BLOCK);
        ItemStack bed = new ItemStack(Items.WHITE_BED);
        bed.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.HEAD));
        companion.setItem(0, bed);
        var placed = companion.placeBlockResult("minecraft:white_bed");
        helper.assertTrue(helper.getBlockState(players).is(Blocks.DIAMOND_BLOCK), "The player's block is gone: " + helper.getBlockState(players));
        helper.assertTrue(placed.success() && helper.getBlockState(foot).is(Blocks.WHITE_BED) && helper.getBlockState(foot).getValue(BedBlock.PART) == BedPart.FOOT
                && helper.getBlockState(head).is(Blocks.WHITE_BED) && helper.getBlockState(head).getValue(BedBlock.PART) == BedPart.HEAD, placed.message());
        helper.setBlock(foot, Blocks.AIR); helper.setBlock(head, Blocks.STONE); helper.setBlock(foot.above(), Blocks.AIR);
        ItemStack door = new ItemStack(Items.OAK_DOOR);
        door.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        companion.setItem(0, door);
        var stands = companion.placeBlockResult("minecraft:oak_door");
        helper.assertTrue(stands.success() && helper.getBlockState(foot).is(Blocks.OAK_DOOR) && helper.getBlockState(foot.above()).is(Blocks.OAK_DOOR)
                && helper.getBlockState(foot).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER, stands.message() + " " + helper.getBlockState(foot));
        helper.succeed();
    }
    @GameTest(template = "tall_tree")
    public static void aPlacedBlockKeepsTheDataOfItsItem(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true);
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(java.util.List.of(new ItemStack(Items.DIAMOND, 64))));
        shulker.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("loot"));
        ItemStack hive = new ItemStack(Items.BEEHIVE);
        hive.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(BeehiveBlock.HONEY_LEVEL, 5));
        companion.setItem(0, shulker); companion.setItem(1, hive);
        helper.assertTrue(companion.placeBlockResult("minecraft:shulker_box").success(), companion.getLastTaskResult());
        var box = (net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity) helper.getLevel().getBlockEntity(found(helper, Blocks.SHULKER_BOX).getFirst());
        helper.assertTrue(count(box, Items.DIAMOND) == 64 && box.getCustomName() != null, "In the box: " + count(box, Items.DIAMOND) + ", name " + box.getCustomName());
        helper.assertTrue(companion.placeBlockResult("minecraft:beehive").success(), companion.getLastTaskResult());
        var placed = helper.getLevel().getBlockState(found(helper, Blocks.BEEHIVE).getFirst());
        helper.assertTrue(placed.getValue(BeehiveBlock.HONEY_LEVEL) == 5, "The honey is gone: " + placed);
        helper.succeed();
    }
    /** The cells of this kind round the middle of the floor, the lowest first. */
    private static java.util.List<BlockPos> found(GameTestHelper helper, net.minecraft.world.level.block.Block block) {
        BlockPos middle = helper.absolutePos(new BlockPos(16, 1, 16));
        return BlockPos.betweenClosedStream(middle.offset(-5, 0, -5), middle.offset(5, 4, 5))
                .filter(pos -> helper.getLevel().getBlockState(pos).is(block)).map(BlockPos::immutable)
                .sorted(java.util.Comparator.comparingInt((BlockPos pos) -> pos.getY())).toList();
    }
    @GameTest(template = "tall_tree", timeoutTicks = 220)
    public static void distantWorkHasBoundedTickingChunkLeasesAndReleasesThem(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setFollowing(false);
        var player = helper.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        player.teleportTo(player.getX() + 180, player.getY(), player.getZ());
        helper.runAtTickTime(110, () -> {
            helper.assertTrue(CompanionChunks.ticketCount(companion.getUUID()) == 25 && companion.tickCount > 80, "Distant companion not held in ticking chunks");
            companion.setLifestyle(false, false);
        });
        helper.runAtTickTime(160, () -> { helper.assertTrue(CompanionChunks.ticketCount(companion.getUUID()) == 0, "Chunk leases did not release"); helper.succeed(); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 40)
    public static void spontaneousObservationsUseChanceCooldownAndDisableSwitch(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setNoAi(true);
        // New conversations start quietly. Mature the saved opportunity explicitly to test chance/deduplication below.
        companion.tickCount = 300;
        var saved = new net.minecraft.nbt.CompoundTag(); companion.addAdditionalSaveData(saved);
        var cadence = new net.minecraft.nbt.CompoundTag(); cadence.putLong("Next", helper.getLevel().getGameTime());
        saved.put("SocialCadence", cadence); companion.readAdditionalSaveData(saved);
        for (long seed = 0; seed < 10000; seed++) { companion.getRandom().setSeed(seed); if (companion.getRandom().nextFloat() < .35F) { companion.getRandom().setSeed(seed); break; } }
        companion.observeEvent("test", "Рядом действительно находится дерево.");
        helper.assertTrue(companion.socialSequence() == 1 && companion.socialObservation().contains("дерево"), "Observation missing");
        for (int n = 0; n < 20; n++) companion.observeEvent("another:" + n, "Второе наблюдение");
        helper.assertTrue(companion.socialSequence() == 1, "Ambient speech flooded without cooldown");
        companion.setLifestyle(false, false); companion.observeEvent("disabled", "Не должно быть речи");
        helper.assertTrue(companion.socialSequence() == 1, "Disable switch ignored"); helper.succeed();
    }
    @GameTest(template = "empty")
    public static void proximityVoiceDecodesStereoWavToMonoWithoutAudioHardware(GameTestHelper helper) throws Exception {
        var stereo = new javax.sound.sampled.AudioFormat(24000, 16, 2, true, false);
        byte[] samples = new byte[960];
        for (int index = 0; index < samples.length; index += 4) { samples[index] = 50; samples[index + 2] = 50; }
        var bytes = new java.io.ByteArrayOutputStream();
        try (var input = new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(samples), stereo, samples.length / 4)) { javax.sound.sampled.AudioSystem.write(input, javax.sound.sampled.AudioFileFormat.Type.WAVE, bytes); }
        var decoded = VoicePcm.decode(bytes.toByteArray());
        helper.assertTrue(decoded.format().getChannels() == 1 && decoded.format().getSampleSizeInBits() == 16 && !decoded.format().isBigEndian() && decoded.bytes().length == samples.length / 2, "Voice is not positional-compatible mono PCM");
        boolean rejected = false; try { VoicePcm.decode(new byte[]{1, 2, 3}); } catch (Exception expected) { rejected = true; }
        helper.assertTrue(rejected, "Invalid audio accepted"); helper.succeed();
    }
    @GameTest(template = "empty")
    public static void withdrawalCommandsAndPlansPreserveCountsAndNegations(GameTestHelper helper) {
        var action = CompanionWorkCommands.parse("Олег, забери 7 бревен из сундука", "Олег");
        helper.assertTrue(action != null && action.type().equals("take_items") && action.item().equals("logs") && action.count() == 7, "Withdrawal command lost count");
        helper.assertTrue(CompanionWorkCommands.parse("не забирай вещи из сундука", "Олег") == null, "Negation became a withdrawal");
        helper.assertTrue(CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString("[{\"action\":\"take_items\",\"item\":\"minecraft:oak_log\",\"count\":3},{\"action\":\"craft_item\",\"item\":\"minecraft:wooden_pickaxe\"}]")).size() == 2, "Withdrawal crafting chain rejected"); helper.succeed();
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void groundPickupDoesNotPauseForTenSecondsAfterEachLog(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        BlockPos log = new BlockPos(19, 1, 16); helper.setBlock(log, Blocks.OAK_LOG); long[] broken = {-1}, picked = {-1};
        companion.startGatheringLogs(1);
        helper.onEachTick(() -> {
            if (broken[0] < 0 && helper.getBlockState(log).isAir()) broken[0] = helper.getTick();
            if (picked[0] < 0 && count(companion, Items.OAK_LOG) == 1) picked[0] = helper.getTick();
        });
        helper.succeedWhen(() -> { helper.assertTrue(picked[0] >= 0 && broken[0] >= 0, companion.getLastTaskResult()); done(helper, companion);
            helper.assertTrue(companion.didLastTaskSucceed() && picked[0] - broken[0] < 60 && helper.getTick() - broken[0] < 65, "Pickup or completion stalled after one log: picked=" + (picked[0] - broken[0]) + " done=" + (helper.getTick() - broken[0])); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 650)
    public static void mergedHarvestWithOlderUntaggedPileIsStillCollected(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); BlockPos log = new BlockPos(19, 1, 16); helper.setBlock(log, Blocks.OAK_LOG);
        // An item inside the still-solid log is ejected in a random direction and can
        // travel beyond merge range before harvest. Create the actual merge partner
        // at the drop after mining instead of accidentally testing two unrelated piles.
        boolean[] added = {false};
        helper.onEachTick(() -> {
            if (added[0] || !helper.getBlockState(log).isAir()) return;
            var drops = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    companion.getBoundingBox().inflate(12), item -> item.getItem().is(Items.OAK_LOG));
            if (drops.isEmpty()) return;
            var source = drops.getFirst();
            var pile = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), source.getX(), source.getY(), source.getZ(), new ItemStack(Items.OAK_LOG, 8));
            pile.setDeltaMovement(0, 0, 0); helper.getLevel().addFreshEntity(pile); added[0] = true;
        });
        companion.startGatheringLogs(1);
        helper.succeedWhen(() -> { helper.assertTrue(added[0], "Merge fixture not created"); done(helper, companion); helper.assertTrue(count(companion, Items.OAK_LOG) == 9, "Merged log survivor lost from harvest tracking: " + companion.getStoredItemsSummary()); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void highTreeLootIsRecoveredAfterClimbingAndSupportCleanup(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); companion.setItem(0, new ItemStack(Items.DIRT, 6)); companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        for (int y = 1; y <= 7; y++) helper.setBlock(new BlockPos(19, y, 16), Blocks.OAK_LOG);
        companion.startGatheringLogs(6);
        helper.succeedWhen(() -> { done(helper, companion);
            helper.assertTrue(count(companion, Items.OAK_LOG) == 7 && count(companion, Items.DIRT) == 6 && companion.getTemporarySupportCount() == 0,
                    "Tree or support drop left behind: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult()); });
    }
    /** A cell diagonally behind a block beside the chest shows the chest only past that block's corner: the stand cell and the reach check must call that in sight alike. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "chest_cell_sight")
    public static void chestIsTakenFromACellBesideTheBlockNextToIt(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container chest = chestBesideABlock(helper, companion); chest.setItem(0, new ItemStack(Items.OAK_LOG, 4));
        companion.startWork("take_items", "logs", 4);
        helper.succeedWhen(() -> { done(helper, companion); helper.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.OAK_LOG) == 4 && chest.isEmpty(), companion.getLastTaskResult()); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "chest_cell_sight_store")
    public static void chestIsStoredIntoFromACellBesideTheBlockNextToIt(GameTestHelper helper) {
        CompanionEntity companion = setup(helper); Container chest = chestBesideABlock(helper, companion); companion.setItem(0, new ItemStack(Items.OAK_LOG, 4));
        companion.startWork("store_items", "logs", 4);
        helper.succeedWhen(() -> { done(helper, companion); helper.assertTrue(companion.didLastTaskSucceed() && count(chest, Items.OAK_LOG) == 4 && count(companion, Items.OAK_LOG) == 0, companion.getLastTaskResult()); });
    }
    private static Container chestBesideABlock(GameTestHelper helper, CompanionEntity companion) {
        BlockPos chest = new BlockPos(10, 2, 20), cell = helper.absolutePos(new BlockPos(9, 1, 18));
        helper.setBlock(new BlockPos(10, 1, 20), Blocks.STONE); helper.setBlock(new BlockPos(10, 1, 19), Blocks.STONE);
        helper.setBlock(new BlockPos(10, 2, 19), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP)); helper.setBlock(chest, Blocks.CHEST);
        companion.teleportTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5);
        return (Container)helper.getBlockEntity(chest);
    }
    private static CompanionEntity setup(GameTestHelper helper) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = helper.makeMockServerPlayerInLevel(); player.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5); companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID()); CompanionEvents.getOwnedCompanion(player); return companion;
    }
    private static Container chest(GameTestHelper helper, int x) { BlockPos pos = new BlockPos(x, 1, 16); helper.setBlock(pos, Blocks.CHEST); return (Container)helper.getBlockEntity(pos); }
    private static int count(Container bag, Item item) { int count = 0; for (int slot = 0; slot < bag.getContainerSize(); slot++) if (bag.getItem(slot).is(item)) count += bag.getItem(slot).getCount(); return count; }
    private static void done(GameTestHelper helper, CompanionEntity companion) { helper.assertTrue(!companion.isGatheringTask(), companion.getLastTaskResult()); }
}
