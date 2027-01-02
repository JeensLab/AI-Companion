package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a jump can take: a drop resting on a frame three above the ground beside him (a portal's top corner) is collectable,
 * a drop resting on top of a ceiling three above his feet — a solid block over his head — is not (its stone would be broken
 * and left lying, as the cave endurance run showed).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDropReachTests {
    @GameTest(template = "tall_tree")
    public static void aDropOnTopOfACeilingThreeAboveIsNotCollectable(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        // Two blocks of ceiling over his head, the upper one broken: its drop rests on the lower one, three above his feet.
        h.setBlock(new BlockPos(16, 3, 16), Blocks.STONE);
        h.setBlock(new BlockPos(16, 4, 16), Blocks.STONE);
        BlockPos stand = h.absolutePos(new BlockPos(16, 1, 16));
        BlockPos broken = h.absolutePos(new BlockPos(16, 4, 16));
        h.assertTrue(!CompanionMiningNavigation.dropCollectable(h.getLevel(), broken, stand),
                "A drop resting on a ceiling above his head was called collectable");
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void aDropOnAFrameThreeAboveBesideHimIsCollectable(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        // A frame beside him, its top block two above the ground: the drop on it is three above his feet with a clear column.
        h.setBlock(new BlockPos(17, 2, 16), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(17, 3, 16), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(17, 4, 16), Blocks.GOLD_ORE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        BlockPos stand = h.absolutePos(new BlockPos(16, 1, 16));
        BlockPos broken = h.absolutePos(new BlockPos(17, 4, 16));
        h.assertTrue(!CompanionMiningNavigation.dropCollectable(h.getLevel(), broken, stand),
                "A stone gather would take a drop three above for a jump");
        h.assertTrue(CompanionMiningNavigation.dropTakenForOre(c, broken, stand),
                "A drop on a frame three above beside him was not collectable by the ore route");
        h.succeed();
    }

    /** An ore in a wall three blocks above his feet is taken by the jump at once: no walk over the open ground before it. */
    @GameTest(template = "way_high", timeoutTicks = 100)
    public static void aWallOreThreeAboveTheFeetIsTakenByTheJumpBeforeAnyWalk(GameTestHelper h) {
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) for (int y = 0; y <= 8; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(33, y, 32), Blocks.STONE);
        h.setBlock(new BlockPos(33, 4, 32), Blocks.IRON_ORE);
        // A platform beside the drop makes the walk's own promise a spot he cannot step up to, so the old order walked first.
        h.setBlock(new BlockPos(32, 2, 33), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 32, 1, 32);
        BlockPos stand = h.absolutePos(new BlockPos(32, 1, 32));
        BlockPos broken = h.absolutePos(new BlockPos(33, 4, 32));
        long walks = CompanionMiningNavigation.walkCells, calls = CompanionMiningNavigation.dropCalls;
        h.assertTrue(CompanionMiningNavigation.dropTakenForOre(c, broken, stand), "A drop three above beside him was not collectable");
        h.assertTrue(CompanionMiningNavigation.walkCells == walks && CompanionMiningNavigation.dropCalls == calls,
                "The jump was checked after a walk: " + (CompanionMiningNavigation.walkCells - walks) + " cells, "
                        + (CompanionMiningNavigation.dropCalls - calls) + " drop calls");
        h.succeed();
    }
}
