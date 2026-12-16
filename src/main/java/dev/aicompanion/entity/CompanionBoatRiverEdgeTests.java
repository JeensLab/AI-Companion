package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Issue 157: a line on the very edge of a river cell passed the planner while the helm refused the step beside it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBoatRiverEdgeTests {
    private CompanionBoatRiverEdgeTests() { }

    private static boolean river(GameTestHelper h, int x, int z) {
        return h.getLevel().getBiome(h.absolutePos(new BlockPos(x, 2, z))).is(BiomeTags.IS_RIVER);
    }

    /** River west of x on both rows, open ocean three cells east of it. */
    private static boolean edge(GameTestHelper h, int x, int z) {
        if (!river(h, x - 1, z) || !river(h, x - 1, z + 1)) return false;
        for (int dx = 0; dx <= 2; dx++) if (river(h, x + dx, z) || river(h, x + dx, z + 1)) return false;
        return true;
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 40, batch = "boat_river_edge")
    public static void aLineKeepsOffTheRiverEdgeBesideItOnRequest(GameTestHelper h) {
        for (int x = 1; x <= 31; x++) for (int z = 2; z <= 19; z++) for (int y = 0; y <= 3; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : y <= 2 ? Blocks.WATER : Blocks.AIR);
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), new Vec3(2.5, 1, 10.5));
        var server = h.getLevel().getServer();
        var source = server.createCommandSourceStack().withLevel(h.getLevel()).withPermission(4).withSuppressedOutput();
        BlockPos from = h.absolutePos(new BlockPos(6, 0, 3)), to = h.absolutePos(new BlockPos(14, 8, 18));
        server.getCommands().performPrefixedCommand(source, "fillbiome " + from.getX() + " " + from.getY() + " " + from.getZ() + " "
                + to.getX() + " " + to.getY() + " " + to.getZ() + " minecraft:river");
        // The biome edge is blurred and depends on where the test sits: find where it really is at the water level.
        int edge = -1, row = -1;
        for (int z = 7; z <= 13 && edge < 0; z++) for (int x = 7; x <= 24 && edge < 0; x++) if (edge(h, x, z)) { edge = x; row = z; }
        h.assertTrue(edge > 0, "No clean river edge");
        Vec3 onEdge = new Vec3(h.absoluteVec(new Vec3(edge, 0, 0)).x, h.absoluteVec(new Vec3(0, 2.5, 0)).y, h.absoluteVec(new Vec3(0, 0, row + .1)).z);
        Vec3 beside = onEdge.add(1, 0, 0);
        h.assertTrue(!CompanionBoatRoute.clearWaterLine(oleg, h.getLevel(), onEdge, onEdge.add(0, 0, 1.2), true),
                "A line grazing the river cell was accepted");
        h.assertTrue(CompanionBoatRoute.clearWaterLine(oleg, h.getLevel(), onEdge, onEdge.add(0, 0, .8), true),
                "A move inside his own cell beside the river was refused");
        h.assertTrue(CompanionBoatRoute.clearWaterLine(oleg, h.getLevel(), beside, beside.add(0, 0, 1.2), true),
                "A line a block from the river cell was refused");
        h.assertTrue(CompanionBoatRoute.clearWaterLine(oleg, h.getLevel(), onEdge, onEdge.add(0, 0, 1.2), false),
                "Without the river rule the edge line must stay clear");
        h.succeed();
    }
}
