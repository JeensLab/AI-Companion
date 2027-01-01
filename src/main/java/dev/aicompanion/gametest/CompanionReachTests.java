package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionReach;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Every way of {@link CompanionReach} is a walk: a stand cell beside a block, the foot of a column and the bank of a floor are
 * cells he must reach from where he is now. A camera sealed in bedrock has stands beside the pumpkin outside and no path to any
 * of them — for the walk, for the column and for the floor alike — and the same camera with one opening gives each of them. A
 * search that has not finished is waited for, never counted as an answer: a plain return in {@code succeedWhen} would pass on
 * the first tick's «searching» (the review, 409).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionReachTests {
    private static final BlockPos PUMPKIN = new BlockPos(14, 1, 8);
    private static final BlockPos HIGH_PUMPKIN = new BlockPos(14, 6, 8);

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aSealedCameraDoesNotPromiseAWalkToThePumpkinOutside(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = camera(h, false, false, 0);
        h.setBlock(PUMPKIN, Blocks.PUMPKIN);
        BlockPos pumpkin = h.absolutePos(PUMPKIN);
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, false, 16);
            if (how.pending()) h.fail("The way to the pumpkin outside is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.NONE, "A sealed camera promised a way to the pumpkin outside: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void theSameCameraWithOneOpeningPromisesAWalk(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = camera(h, true, false, 0);
        h.setBlock(PUMPKIN, Blocks.PUMPKIN);
        BlockPos pumpkin = h.absolutePos(PUMPKIN);
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, false, 16);
            if (how.pending()) h.fail("The way to the pumpkin outside is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.WALK || how.way() == CompanionReach.Way.ACROSS,
                    "An opening did not give a walk to the pumpkin outside: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aSealedCameraDoesNotPromiseAColumnToThePumpkinOverhead(GameTestHelper h) {
        arena(h);
        // The foot of the column under the pumpkin is the ground outside the camera, and no walk comes to it.
        CompanionEntity companion = camera(h, false, true, 4);
        h.setBlock(HIGH_PUMPKIN, Blocks.PUMPKIN);
        BlockPos pumpkin = h.absolutePos(HIGH_PUMPKIN);
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, true, 16);
            if (how.pending()) h.fail("The way to the pumpkin overhead is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.NONE,
                    "A sealed camera promised a column or a floor to the pumpkin overhead: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void theSameCameraWithOneOpeningBuildsUpToThePumpkinOverhead(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = camera(h, true, true, 4);
        h.setBlock(HIGH_PUMPKIN, Blocks.PUMPKIN);
        BlockPos pumpkin = h.absolutePos(HIGH_PUMPKIN);
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, true, 16);
            if (how.pending()) h.fail("The way to the pumpkin overhead is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.UP, "An opening did not give a column to the pumpkin overhead: " + how);
            h.assertTrue(how.steps() > 0, "A column to the pumpkin overhead asks no soil: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aLongDetourIsAWalkAndNotNoWay(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h, 8, 1, 8, false, 0);
        // Two walls with their gaps at opposite ends: the way round is some seventy blocks, the pumpkin twelve across.
        for (int z = 0; z <= 31; z++) for (int y = 1; y <= 3; y++) {
            if (z > 1) h.setBlock(new BlockPos(14, y, z), Blocks.STONE);
            if (z < 30) h.setBlock(new BlockPos(18, y, z), Blocks.STONE);
        }
        h.setBlock(new BlockPos(20, 1, 8), Blocks.PUMPKIN);
        BlockPos pumpkin = h.absolutePos(new BlockPos(20, 1, 8));
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, false, 16);
            if (how.pending()) h.fail("The way round the walls is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.WALK || how.way() == CompanionReach.Way.ACROSS,
                    "A detour of some seventy blocks was taken for no way: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aLedgeOfShortFeetDoesNotHideTheGroundFoot(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h, 8, 1, 8, true, 8);
        // A floating platform over the pumpkin: nine short feet on top of it, none of them a walk from the ground.
        for (int x = 13; x <= 15; x++) for (int z = 7; z <= 9; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        h.setBlock(new BlockPos(14, 6, 8), Blocks.PUMPKIN);
        BlockPos pumpkin = h.absolutePos(new BlockPos(14, 6, 8));
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, true, 16);
            if (how.pending()) h.fail("The way to the pumpkin is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.UP && how.steps() > 0,
                    "Six short feet on a ledge hid the ground foot behind them: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aPlantUnderTwoBlocksOfWaterIsDivedForFromTheSurface(GameTestHelper h) {
        arena(h);
        // A basin of stone with a column of water three deep: the plant at its bottom, two blocks of water over it, and the
        // swimmer's stand is the water at the surface — the cell over the plant alone is no way down to it.
        for (int y = 1; y <= 3; y++) {
            h.setBlock(new BlockPos(13, y, 8), Blocks.STONE);
            h.setBlock(new BlockPos(15, y, 8), Blocks.STONE);
            h.setBlock(new BlockPos(14, y, 7), Blocks.STONE);
            h.setBlock(new BlockPos(14, y, 9), Blocks.STONE);
            h.setBlock(new BlockPos(14, y, 8), Blocks.WATER);
        }
        h.setBlock(new BlockPos(14, 1, 8), Blocks.SEAGRASS);
        CompanionEntity companion = walker(h, 13, 4, 8, false, 0);
        BlockPos plant = h.absolutePos(new BlockPos(14, 1, 8));
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), plant, 4, true, false, 16);
            if (how.pending()) h.fail("The way to the plant under the water is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.WALK || how.way() == CompanionReach.Way.ACROSS,
                    "A plant under two blocks of water was taken for no way: " + how);
        });
    }

    /** A camera sealed in bedrock drinks no water: the plant outside is NONE, not a dive. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aSealedCameraDoesNotPromiseADiveToAWaterPlantOutside(GameTestHelper h) {
        arena(h);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(14, y, 8), Blocks.WATER);
        h.setBlock(new BlockPos(14, 1, 8), Blocks.SEAGRASS);
        CompanionEntity c = camera(h, false, false, 0);
        BlockPos plant = h.absolutePos(new BlockPos(14, 1, 8));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() >= 5, "Wait for tick 5");
            var how = CompanionReach.how(c, h.getLevel(), plant, 4, true, false, 16);
            if (how.pending()) h.fail("The dive to the water plant is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.NONE, "A sealed camera promised a dive to a water plant outside: " + how);
        });
    }

    /** A body in a jump asks again next tick: a camera sealed in bedrock is WAIT while the navigation may not search. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aSealedCameraInTheAirPromisesNoWalkYet(GameTestHelper h) {
        arena(h);
        h.setBlock(PUMPKIN, Blocks.PUMPKIN);
        CompanionEntity c = camera(h, false, false, 0);
        BlockPos pumpkin = h.absolutePos(PUMPKIN);
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() >= 5, "Wait for tick 5");
            c.setOnGround(false);
            var how = CompanionReach.how(c, h.getLevel(), pumpkin, 4, true, false, 16);
            h.assertTrue(how.way() == CompanionReach.Way.WAIT, "A body in the air got a way before the search: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aPumpkinOverAShaftOfFourIsNoWalk(GameTestHelper h) {
        // A platform of stone with a shaft of four through it: the pumpkin plugs its top, and the drop falls to a bottom four
        // below the feet of the cells beside it — deeper than a walk steps down.
        arena(h);
        for (int x = 6; x <= 20; x++) for (int z = 4; z <= 12; z++) for (int y = 1; y <= 4; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(14, y, 8), Blocks.AIR);
        h.setBlock(new BlockPos(14, 5, 8), Blocks.PUMPKIN);
        CompanionEntity companion = walker(h, 8, 5, 8, false, 0);
        BlockPos pumpkin = h.absolutePos(new BlockPos(14, 5, 8));
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, false, 16);
            if (how.pending()) h.fail("The way to the pumpkin over the shaft is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.NONE,
                    "A pumpkin over a shaft of four promised a way to a drop no walk comes to: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aPumpkinOverLavaIsNoColumn(GameTestHelper h) {
        arena(h);
        h.setBlock(new BlockPos(14, 1, 8), Blocks.LAVA);
        h.setBlock(HIGH_PUMPKIN, Blocks.PUMPKIN);
        CompanionEntity companion = walker(h, 8, 1, 8, true, 4);
        BlockPos pumpkin = h.absolutePos(HIGH_PUMPKIN);
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), pumpkin, 4, true, true, 16);
            if (how.pending()) h.fail("The way to the pumpkin over the lava is still searched: " + how);
            h.assertTrue(how.way() == CompanionReach.Way.NONE,
                    "A pumpkin over lava promised a column though its drop falls into the lava: " + how);
        });
    }

    /**
     * A stone the hand reaches from the eye but farther than 3.8 from the feet: the walk says «arrived», so the swing has to
     * begin there. With two different gates he stood and looked at it until the work gave up (the long runs, 110 s).
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aStoneReachedOnlyFromTheEyeIsMinedFromWhereHeStands(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h, 8, 1, 8, false, 0);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos stone = new BlockPos(9, 4, 9);
        // Off the middle of his cell, as a walk leaves him: 3.83 from the feet here, 3.78 from the middle.
        var off = h.absoluteVec(new net.minecraft.world.phys.Vec3(8.4, 1, 8.4));
        companion.moveTo(off.x, off.y, off.z);
        h.setBlock(stone, Blocks.STONE);
        h.assertTrue(companion.startWork("gather_stone", "", 1).success(), "Order not accepted: " + companion.getLastTaskResult());
        h.succeedWhen(() -> h.assertTrue(h.getBlockState(stone).isAir(), "He stands by the stone: " + companion.watchDetail()));
    }

    /** The floor of bedrock and air over it, as every fixture here begins. */
    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int y = 0; y <= 8; y++) for (int z = 0; z < 32; z++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
    }

    /** The camera of the review: he is sealed in obsidian at 7..9, with one opening east when {@code open}. */
    private static CompanionEntity camera(GameTestHelper h, boolean open, boolean buildWay, int soil) {
        for (int x = 7; x <= 9; x++) for (int z = 7; z <= 9; z++) for (int y = 1; y <= 3; y++) {
            if (x == 8 && z == 8 && y <= 2) continue; // the two air cells for the companion
            h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        }
        if (open) {
            h.setBlock(new BlockPos(9, 1, 8), Blocks.AIR);
            h.setBlock(new BlockPos(9, 2, 8), Blocks.AIR);
        }
        return walker(h, 8, 1, 8, buildWay, soil);
    }

    private static CompanionEntity walker(GameTestHelper h, int x, int y, int z, boolean buildWay, int soil) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, y, z);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 4, companion.getY(), companion.getZ() - 4);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        companion.setBuildWay(buildWay);
        if (soil > 0) companion.setItem(0, new ItemStack(Items.DIRT, soil));
        return companion;
    }
}
