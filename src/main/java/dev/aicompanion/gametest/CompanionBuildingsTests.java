package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionGroupLookup;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Review 22.10, К2: «наруби дерева» took any logs, a log cabin too; «добудь камня» took any cobblestone, a wall too. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildingsTests {
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void logCabinNextToATreeStaysStanding(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        // A cabin of logs with a plank roof, four blocks from him, nearer than the tree.
        for (int x = 8; x <= 12; x++) for (int z = 8; z <= 12; z++) {
            boolean wall = x == 8 || x == 12 || z == 8 || z == 12;
            for (int y = 1; y <= 3; y++) if (wall && !(x == 10 && z == 12 && y <= 2)) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
            h.setBlock(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
        }
        int cabin = count(h, Blocks.OAK_LOG);
        // A real tree with its crown farther away.
        for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(26, y, 26), Blocks.BIRCH_LOG);
        for (int x = 24; x <= 28; x++) for (int z = 24; z <= 28; z++) for (int y = 4; y <= 6; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        CompanionEntity companion = spawn(h);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == cabin, "The log cabin was chopped: " + (cabin - count(h, Blocks.OAK_LOG)) + " logs gone");
            // Some of the tree may go into a shovel for climbing soil: what counts is that the tree was chopped, not the cabin.
            h.assertTrue(count(h, Blocks.BIRCH_LOG) <= 2, "Did not get the tree: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void cobblestoneWallIsNotQuarried(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        for (int x = 10; x <= 15; x++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.COBBLESTONE);
        int wall = count(h, Blocks.COBBLESTONE);
        for (int x = 24; x <= 27; x++) for (int z = 24; z <= 27; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.startWork("gather_stone", "", 3);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Still working: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.COBBLESTONE) == wall, "The cobblestone wall was taken apart");
            h.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aLivingCrownDoesNotTurnABuildingIntoFirewood(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        for (int x = 11; x <= 13; x++) for (int y = 1; y <= 3; y++)
            h.setBlock(new BlockPos(x, y, 13), Blocks.OAK_LOG);
        h.setBlock(new BlockPos(12, 4, 13), Blocks.OAK_PLANKS);
        h.setBlock(new BlockPos(13, 3, 14), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        int logs = count(h, Blocks.OAK_LOG);
        var c = spawn(h);
        c.startGatheringLogs(3);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask(), "Still looking for wood");
            h.assertTrue(count(h, Blocks.OAK_LOG) == logs && carried(c, Items.OAK_LOG) == 0,
                    "The companion turned the wall into logs: " + c.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aPostPlacedByThePlayerStaysStanding(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        var c = spawn(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var pos = h.absolutePos(new BlockPos(18, 1, 16));
        var snapshot = BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), pos);
        h.getLevel().setBlock(pos, Blocks.OAK_LOG.defaultBlockState(), 3);
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snapshot, Blocks.AIR.defaultBlockState(), player));
        c.startGatheringLogs(1);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask(), "Still gathering");
            h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.OAK_LOG) && carried(c, Items.OAK_LOG) == 0, "Player's post was taken");
        });
    }

    /**
     * VILL5 review: a tree of the wild with a bee nest on its trunk, a torch the player stuck on it and a bench at its foot keeps its
     * living crown and stays a tree. Only wall blocks (planks, stairs, doors, glass…) turn timber beside leaves into a building.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void aTreeWithABeeNestATorchAndABenchByItIsStillATree(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(22, y, 22), Blocks.BIRCH_LOG);
        for (int x = 20; x <= 24; x++) for (int z = 20; z <= 24; z++) for (int y = 4; y <= 6; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        h.setBlock(new BlockPos(22, 3, 21), Blocks.BEE_NEST.defaultBlockState().setValue(BeehiveBlock.FACING, Direction.NORTH));
        h.setBlock(new BlockPos(21, 2, 22), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        h.setBlock(new BlockPos(23, 1, 22), Blocks.CRAFTING_TABLE);
        CompanionEntity companion = spawn(h);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.BIRCH_LOG) <= 2, "The tree with a nest, a torch and a bench was taken for a building: "
                    + count(h, Blocks.BIRCH_LOG) + " logs left, " + companion.getLastTaskResult());
        });
    }

    /** «Накопай земли» beside the player's dirt hut: its wall is the nearest soil, and he walks to the open ground instead. */
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void theDirtWallThePlayerLaidIsNotDugForSoil(GameTestHelper h) {
        floor(h, Blocks.STONE);
        for (int x = 21; x <= 24; x++) for (int z = 14; z <= 18; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
        for (int z = 14; z <= 18; z++) for (int y = 1; y <= 3; y++) laid(h, c, new BlockPos(17, y, z), Blocks.DIRT);
        h.assertTrue(c.startWork("gather_dirt", "", 8).success(), "Order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(count(h, Blocks.DIRT) == 15, "The player's wall was dug: " + count(h, Blocks.DIRT) + " of 15 blocks left");
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still digging: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed() && carried(c, Items.DIRT) == 8, c.getLastTaskResult());
        });
    }

    /** The owner, 20.11: he put sand down and asked for sand. With no other about, the order takes what he laid. */
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void sandThePlayerLaidIsDugWhenThereIsNoOther(GameTestHelper h) {
        floor(h, Blocks.STONE);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
        for (int z = 14; z <= 17; z++) laid(h, c, new BlockPos(19, 1, z), Blocks.SAND);
        h.assertTrue(c.startWork("gather_loose", "minecraft:sand", 4).success(), "Order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still digging: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed() && carried(c, Items.SAND) == 4, c.getLastTaskResult());
        });
    }

    /** «Наруби дров» at a tall tree with no soil in the bag: the soil for the column comes from the ground, not from the player's wall by the tree. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void theSoilForATallTreeIsNotTakenFromThePlayersWall(GameTestHelper h) {
        final int top = 9; // thick ground: soil for a column is dug only over eight solid blocks
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < top; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 22; x <= 25; x++) for (int z = 14; z <= 18; z++) h.setBlock(new BlockPos(x, top - 1, z), Blocks.DIRT);
        for (int y = top; y < top + 8; y++) h.setBlock(new BlockPos(14, y, 16), Blocks.OAK_LOG);
        CompanionEntity c = spawn(h, top);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        for (int z = 14; z <= 18; z++) for (int y = top; y <= top + 1; y++) laid(h, c, new BlockPos(17, y, z), Blocks.DIRT);
        h.assertTrue(c.startWork("gather_wood", "", 8).success(), "Order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            int wall = 0;
            for (int z = 14; z <= 18; z++) for (int y = top; y <= top + 1; y++) if (h.getBlockState(new BlockPos(17, y, z)).is(Blocks.DIRT)) wall++;
            h.assertTrue(wall == 10, "The player's wall was dug: " + wall + " of 10 blocks left");
            h.assertTrue(!c.isWorking() && !c.isGatheringTask() && !c.isRecoveringSupports(), "Still chopping: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.OAK_LOG) == 8 && carried(c, Items.DIRT) > 0, "The tree was not taken whole: " + c.getLastTaskResult());
        });
    }

    /** Game log 01.01: the log frames of the village gardens were «trees» to him, and the water ran over the village. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void theFrameOfAVillageGardenIsNotFirewood(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        garden(h, 8, 8, Blocks.OAK_LOG);
        int frame = count(h, Blocks.OAK_LOG);
        // A real tree with its crown farther away, smaller than the order: what is missing is not taken from the garden.
        for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(26, y, 26), Blocks.BIRCH_LOG);
        for (int x = 24; x <= 28; x++) for (int z = 24; z <= 28; z++) for (int y = 4; y <= 6; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        CompanionEntity companion = spawn(h);
        companion.startGatheringLogs(12);
        h.succeedWhen(() -> {
            h.assertTrue(count(h, Blocks.OAK_LOG) == frame, "The garden frame was chopped: " + (frame - count(h, Blocks.OAK_LOG)) + " logs gone");
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.BIRCH_LOG) <= 2, "Did not get the tree: " + companion.getLastTaskResult());
        });
    }

    /** Trunks with no leaves against a garden, beside its frame and on a bed inside it, and a stump apart: all trees still. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aTrunkAgainstAGardenIsStillFelled(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        garden(h, 8, 8, Blocks.OAK_LOG);
        int frame = count(h, Blocks.OAK_LOG);
        for (int y = 1; y <= 4; y++) {
            h.setBlock(new BlockPos(15, y, 12), Blocks.OAK_LOG); // side by side with the frame
            h.setBlock(new BlockPos(13, y, 12), Blocks.OAK_LOG); // in the garden, farmland beside its foot
        }
        h.setBlock(new BlockPos(18, 1, 18), Blocks.OAK_LOG);
        CompanionEntity companion = spawn(h);
        companion.startGatheringLogs(16);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            // 9 are the two trunks and the stump; some of them he may craft into a shovel on the way.
            h.assertTrue(count(h, Blocks.OAK_LOG) == frame && companion.getLastTaskResult().contains("срубил 9 из 16"),
                    "Want the trunks and the stump, not the frame of " + frame + ": " + count(h, Blocks.OAK_LOG) + " left, " + companion.getLastTaskResult());
        });
    }

    /** The savanna and snowy frames: with nothing but gardens about he says there are no trees. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void withOnlyGardensAboutThereIsNoWood(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        garden(h, 6, 8, Blocks.ACACIA_LOG);
        garden(h, 19, 8, Blocks.STRIPPED_SPRUCE_WOOD);
        h.setBlock(new BlockPos(19, 2, 8), Blocks.COMPOSTER);
        int acacia = count(h, Blocks.ACACIA_LOG), spruce = count(h, Blocks.STRIPPED_SPRUCE_WOOD);
        CompanionEntity companion = spawn(h);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            h.assertTrue(count(h, Blocks.ACACIA_LOG) == acacia && count(h, Blocks.STRIPPED_SPRUCE_WOOD) == spruce, "A garden frame was chopped");
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            h.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("не нашёл доступных деревьев")
                    && companion.getLastTaskResult().contains("Брёвна построек не разбираю"), companion.getLastTaskResult());
        });
    }

    /** A garden joins nothing: a trunk on one side of it and a timber wall on the other are a tree and a building. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aGardenDoesNotJoinATreeToAWall(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        garden(h, 8, 8, Blocks.OAK_LOG);
        for (int z = 10; z <= 12; z++) {
            for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(15, y, z), Blocks.OAK_LOG);
            h.setBlock(new BlockPos(15, 4, z), Blocks.OAK_PLANKS);
        }
        int standing = count(h, Blocks.OAK_LOG);
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(7, y, 11), Blocks.OAK_LOG);
        CompanionEntity companion = spawn(h);
        companion.startGatheringLogs(12);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == standing && companion.getLastTaskResult().contains("срубил 4 из 12"),
                    "Want the tree, not the garden or the wall of " + standing + ": " + count(h, Blocks.OAK_LOG) + " left, " + companion.getLastTaskResult());
        });
    }

    /** As on the plains: the frame is sunk level with the ground, and a trunk beside it stands a block higher than its logs. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aTrunkAboveASunkenGardenFrameIsStillFelled(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK);
        garden(h, 8, 8, Blocks.OAK_LOG);
        int frame = count(h, Blocks.OAK_LOG);
        for (int y = 2; y <= 5; y++) {
            h.setBlock(new BlockPos(15, y, 11), Blocks.OAK_LOG); // beside the frame's side
            h.setBlock(new BlockPos(15, y, 15), Blocks.OAK_LOG); // off its corner
        }
        CompanionEntity companion = spawn(h, 2);
        companion.startGatheringLogs(12);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == frame && companion.getLastTaskResult().contains("срубил 8 из 12"),
                    "Want the two trunks, not the frame of " + frame + ": " + count(h, Blocks.OAK_LOG) + " left, " + companion.getLastTaskResult());
        });
    }

    /** Game log 01.01: «добудь 40 дубовых брёвен» in a village took the posts of a house, and its roof hung in the air. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void oakLogsAreNotGatheredFromAHouse(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        house(h, 9, 9);
        int house = count(h, Blocks.OAK_LOG);
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(24, y, 24), Blocks.OAK_LOG);
        CompanionEntity c = spawn(h);
        h.assertTrue(c.startWork("gather_block", "minecraft:oak_log", 40).success(), "Order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(count(h, Blocks.OAK_LOG) >= house, "The house was taken apart: " + (house - count(h, Blocks.OAK_LOG)) + " logs gone");
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still gathering: " + c.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == house && carried(c, Items.OAK_LOG) == 4, "Did not get the tree: " + c.getLastTaskResult());
        });
    }

    /** The same order with nothing but the house about: refused, as with no such block near. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void withOnlyAHouseAboutThereAreNoOakLogs(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        house(h, 9, 9);
        int house = count(h, Blocks.OAK_LOG);
        CompanionEntity c = spawn(h);
        c.startWork("gather_block", "minecraft:oak_log", 4);
        h.succeedWhen(() -> {
            h.assertTrue(count(h, Blocks.OAK_LOG) == house && carried(c, Items.OAK_LOG) == 0, "The house was taken apart");
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still gathering: " + c.getLastTaskResult());
            h.assertTrue(!c.didLastTaskSucceed() && c.getLastTaskResult().startsWith("Рядом не нашёл")
                    && c.getLastTaskResult().contains("брёвна построек"), c.getLastTaskResult());
        });
    }

    /** «Наруби дерева» of no species answers with its own words: the reason goes with them. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void anOrderForWoodByAHouseSaysWhy(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        house(h, 9, 9);
        CompanionEntity c = spawn(h);
        h.assertTrue(c.startWork("gather_wood", "", 3).success(), "Order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still looking: " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().startsWith("Не нашёл доступного дерева")
                    && c.getLastTaskResult().contains("Брёвна построек не разбираю"), c.getLastTaskResult());
        });
    }

    /** The last log of a felled tree in a village hangs in its crown: still the tree, not the village's. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void theHangingTopOfAVillageTreeIsTaken(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(20, 3, 16), Blocks.OAK_LOG);
        var leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
        h.setBlock(new BlockPos(20, 4, 16), leaf);
        h.setBlock(new BlockPos(21, 3, 16), leaf);
        village(h, new BlockPos(8, 1, 8), new BlockPos(25, 6, 25));
        CompanionEntity c = spawn(h);
        c.startWork("gather_block", "minecraft:oak_log", 1);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still gathering: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.OAK_LOG) == 1, "The top log stays in the air: " + c.getLastTaskResult());
        });
    }

    /** The same of a 2x2 tree: its last four logs hang side by side. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void theHangingTopOfAWideVillageTreeIsTaken(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        var leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
        for (int x = 20; x <= 21; x++) for (int z = 16; z <= 17; z++) {
            h.setBlock(new BlockPos(x, 3, z), Blocks.OAK_LOG);
            h.setBlock(new BlockPos(x, 4, z), leaf);
        }
        village(h, new BlockPos(8, 1, 8), new BlockPos(25, 6, 25));
        CompanionEntity c = spawn(h);
        c.startWork("gather_block", "minecraft:oak_log", 4);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still gathering: " + c.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == 0 && carried(c, Items.OAK_LOG) == 4, "The top stays in the air: " + c.getLastTaskResult());
        });
    }

    /** A house as the plains build it: log posts at the corners, cobblestone and plank walls between them, no crown near. */
    private static void house(GameTestHelper h, int west, int north) {
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) for (int y = 1; y <= 3; y++) {
            boolean corner = (x == 0 || x == 4) && (z == 0 || z == 4), wall = x == 0 || x == 4 || z == 0 || z == 4;
            if (corner) h.setBlock(new BlockPos(west + x, y, north + z), Blocks.OAK_LOG);
            else if (wall && !(x == 2 && z == 4 && y <= 2)) h.setBlock(new BlockPos(west + x, y, north + z), y == 1 ? Blocks.COBBLESTONE : Blocks.OAK_PLANKS);
        }
    }

    /**
     * Logs that carry no sign of a building but stand in a village's piece (a meeting point's ring) are the village's: felled by no
     * order. A tree there with its living crown is a tree, and the same ring outside a village is timber as before.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aVillagesBareLogsStayAndItsTreeIsFelled(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        for (int x = 9; x <= 12; x++) for (int z = 9; z <= 12; z++)
            if (x == 9 || x == 12 || z == 9 || z == 12) h.setBlock(new BlockPos(x, 1, z), Blocks.STRIPPED_SPRUCE_WOOD);
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(22, y, 22), Blocks.BIRCH_LOG);
        for (int x = 20; x <= 24; x++) for (int z = 20; z <= 24; z++) for (int y = 4; y <= 5; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        int ring = count(h, Blocks.STRIPPED_SPRUCE_WOOD);
        village(h, new BlockPos(8, 1, 8), new BlockPos(25, 6, 25));
        CompanionEntity c = spawn(h);
        c.startGatheringLogs(12);
        h.succeedWhen(() -> {
            h.assertTrue(count(h, Blocks.STRIPPED_SPRUCE_WOOD) == ring, "The village's ring was chopped: " + (ring - count(h, Blocks.STRIPPED_SPRUCE_WOOD)));
            h.assertTrue(!c.isGatheringTask(), "Still gathering: " + c.getLastTaskResult());
            h.assertTrue(count(h, Blocks.BIRCH_LOG) == 0, "The tree in the village stands: " + c.getLastTaskResult());
        });
    }

    /** «Добудь все брёвна» counts what the gathering will take: the house's posts are none of it. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void allTheLogsAboutDoNotCountAHouses(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        house(h, 9, 9);
        CompanionEntity c = spawn(h);
        h.runAfterDelay(2, () -> {
            var none = CompanionGroupLookup.visibleCounts(c, "#minecraft:logs");
            h.assertTrue(none.values().stream().allMatch(count -> count <= 0), "The house's logs are counted: " + none);
            h.assertTrue(CompanionGroupLookup.noneVisible(c).contains("брёвна построек"), CompanionGroupLookup.noneVisible(c));
            for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(22, y, 22), Blocks.BIRCH_LOG);
            var counts = CompanionGroupLookup.visibleCounts(c, "#minecraft:logs");
            h.assertTrue(counts.getOrDefault("minecraft:birch_log", 0) == 4 && counts.getOrDefault("minecraft:oak_log", 0) == 0, counts.toString());
            h.succeed();
        });
    }

    /** An order for the block by name takes what the player set down, and one such log does not keep the tree it leans on. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aLogThePlayerSetDownIsStillGatheredByName(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(21, y, 16), Blocks.OAK_LOG);
        laid(h, c, new BlockPos(20, 1, 16), Blocks.OAK_LOG);
        laid(h, c, new BlockPos(12, 1, 16), Blocks.OAK_LOG);
        c.startWork("gather_block", "minecraft:oak_log", 5);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still gathering: " + c.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == 0 && carried(c, Items.OAK_LOG) == 5, c.getLastTaskResult());
        });
    }

    /** A leaf against a meeting point's ring makes no tree of it; a living tree in a village piece is gathered all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aLeafDoesNotFreeAVillagesRing(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        for (int x = 11; x <= 14; x++) for (int z = 11; z <= 14; z++)
            if (x == 11 || x == 14 || z == 11 || z == 14) h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_LOG);
        h.setBlock(new BlockPos(12, 2, 11), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        int ring = count(h, Blocks.OAK_LOG);
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(22, y, 22), Blocks.OAK_LOG);
        for (int x = 21; x <= 23; x++) for (int z = 21; z <= 23; z++) for (int y = 4; y <= 5; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        village(h, new BlockPos(8, 1, 8), new BlockPos(25, 6, 25));
        CompanionEntity c = spawn(h);
        c.startWork("gather_block", "minecraft:oak_log", 12);
        h.succeedWhen(() -> {
            h.assertTrue(count(h, Blocks.OAK_LOG) >= ring, "The village's ring was taken: " + count(h, Blocks.OAK_LOG) + " logs left");
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still gathering: " + c.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == ring && carried(c, Items.OAK_LOG) == 4, "Want the tree of 4: " + c.getLastTaskResult());
        });
    }

    /** A village's start with one piece over this box, written into the chunks as world generation would. */
    private static void village(GameTestHelper h, BlockPos from, BlockPos to) {
        var level = h.getLevel();
        BoundingBox box = BoundingBox.fromCorners(h.absolutePos(from), h.absolutePos(to));
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        StructurePiece piece = new StructurePiece(StructurePieceType.BURIED_TREASURE_PIECE, 0, box) {
            @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) { }
            @Override public void postProcess(WorldGenLevel world, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                              BoundingBox area, ChunkPos chunk, BlockPos pos) { }
        };
        ChunkPos home = new ChunkPos(h.absolutePos(from));
        level.getChunk(home.x, home.z).setStartForStructure(structure, new StructureStart(structure, home, 0, new PiecesContainer(List.of(piece))));
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++)
            level.getChunk(x, z).addReferenceForStructure(structure, home.toLong());
    }

    /** A bed as the villages lay it: a 7 by 7 frame of logs, farmland inside, water down the middle, wheat on it. */
    private static void garden(GameTestHelper h, int west, int north, Block log) {
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) {
            boolean edge = x == 0 || x == 6 || z == 0 || z == 6;
            h.setBlock(new BlockPos(west + x, 1, north + z), edge ? log : x == 3 ? Blocks.WATER : Blocks.FARMLAND);
            if (!edge && x != 3) h.setBlock(new BlockPos(west + x, 2, north + z), Blocks.WHEAT);
        }
    }

    /** A block the player sets down himself, as the game tells it. */
    static void laid(GameTestHelper h, CompanionEntity c, BlockPos cell, Block block) {
        BlockSnapshot before = BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell));
        h.setBlock(cell, block);
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(before, Blocks.AIR.defaultBlockState(), h.getLevel().getPlayerByUUID(c.getOwnerId())));
    }

    private static void floor(GameTestHelper h, Block top) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), x == 0 || z == 0 || x == 31 || z == 31 ? Blocks.BEDROCK : top);
    }

    private static CompanionEntity spawn(GameTestHelper h) { return spawn(h, 1); }

    private static CompanionEntity spawn(GameTestHelper h, int y) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, y, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ() - 2);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }

    private static int count(GameTestHelper h, Block block) {
        int count = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(30, 8, 30))) if (h.getBlockState(pos).is(block)) count++;
        return count;
    }

    private static int carried(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
