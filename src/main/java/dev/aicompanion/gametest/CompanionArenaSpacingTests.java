package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.RetryOptions;
import net.minecraft.gametest.framework.StructureGridSpawner;
import net.minecraft.gametest.framework.StructureUtils;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Arenas of one batch run at once; one must not see the tables and chests the next one puts down. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionArenaSpacingTests {
    /** Wider than his searches for tables and chests (32) and for logs, stone and ore (up to 128); vanilla leaves 5 by X and 6 by Z. */
    public static final int GAP = 129;
    /** The game lays eight arenas in a row before it starts the next one. */
    private static final int PER_ROW = 8;
    /** High above the arena floor so no probe structure meets a scene; its cleared base is turned back to air. */
    private static final int PROBE_HEIGHT = 250;

    @GameTest(template = "empty")
    public static void anArenaStandsFarFromItsLeftNeighbour(GameTestHelper h) { assertGridGap(h, PER_ROW, true); }

    @GameTest(template = "empty")
    public static void anArenaStandsFarFromItsNeighbourInTheNextRow(GameTestHelper h) { assertGridGap(h, 1, false); }

    /** Lays two arenas with the game's own spawner and measures the gap between them, without a second test to wait for. */
    private static void assertGridGap(GameTestHelper h, int perRow, boolean alongX) {
        ServerLevel level = h.getLevel();
        StructureGridSpawner spawner = new StructureGridSpawner(h.absolutePos(new BlockPos(0, PROBE_HEIGHT, 0)), perRow, false);
        GameTestInfo first = spawner.spawnStructure(probe(level, "first")).orElseThrow();
        GameTestInfo second = spawner.spawnStructure(probe(level, "second")).orElseThrow();
        try {
            AABB a = first.getStructureBounds(), b = second.getStructureBounds();
            double gap = alongX
                    ? Math.max(a.minX, b.minX) - Math.min(a.maxX, b.maxX)
                    : Math.max(a.minZ, b.minZ) - Math.min(a.maxZ, b.maxZ);
            h.assertTrue(gap >= GAP, "Neighbouring arenas are only " + gap + " blocks apart");
            h.succeed();
        } finally {
            clear(level, first);
            clear(level, second);
        }
    }

    private static GameTestInfo probe(ServerLevel level, String name) {
        TestFunction function = new TestFunction("arena_spacing_probe", name, AICompanionMod.MOD_ID + ":empty", 1, 0L, false, helper -> { });
        return new GameTestInfo(function, Rotation.NONE, level, RetryOptions.noRetries());
    }

    private static void clear(ServerLevel level, GameTestInfo info) {
        BoundingBox box = StructureUtils.getStructureBoundingBox(info.getStructureBlockEntity());
        StructureUtils.clearSpaceForStructure(box, level);
        // clearSpaceForStructure fills the two layers under a structure with stone; turn them back to air so no arena below is roofed.
        BlockPos.betweenClosedStream(box.minX() - 2, box.minY() - 3, box.minZ() - 3, box.maxX() + 3, box.minY() - 2, box.maxZ() + 3)
                .forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
    }
}
