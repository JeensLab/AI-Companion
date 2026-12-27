package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMineArena.DIAMOND_FEET;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/** The way up from a tunnel of his that is not the last one of the record. Arena as in the other mine tests. */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineOldTunnelTests {
    private static final int EARLIER = 14, LONG = 12, MOVED = 10, SURFACE_MARGIN = 2;

    private CompanionMineOldTunnelTests() { }

    /** Walking back from the earlier tunnel to begin the next one: the next is already in the record, with nothing dug yet. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void walksOutOfAnEarlierTunnel(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos foot = carveMine(h, c, 0).get(GROUND + 1 - DIAMOND_FEET);
        tunnel(h, c.mineSite(), foot, Direction.EAST, EARLIER);
        c.mineSite().openTunnel(Direction.WEST);
        climbFrom(h, c, foot.east(EARLIER));
    }

    /** The base of the tunnels moved on along the long one: the other one stays behind, off the stand that was the foot. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void walksOutOfATunnelLeftAtTheOldBase(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos foot = carveMine(h, c, 0).get(GROUND + 1 - DIAMOND_FEET);
        tunnel(h, c.mineSite(), foot, Direction.EAST, EARLIER);
        tunnel(h, c.mineSite(), foot, Direction.WEST, LONG);
        h.assertTrue(c.mineSite().rebase(MOVED, Direction.WEST), "The base did not move");
        climbFrom(h, c, foot.east(EARLIER));
    }

    private static void tunnel(GameTestHelper h, CompanionMineSite site, BlockPos foot, Direction direction, int length) {
        site.openTunnel(direction);
        for (int k = 1; k <= length; k++) {
            BlockPos cell = foot.relative(direction, k);
            h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            h.getLevel().setBlock(cell.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
            site.extendTunnel();
        }
    }

    private static void climbFrom(GameTestHelper h, CompanionEntity c, BlockPos here) {
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        CompanionMineClimbOutTests.climb(h, c, here, result -> h.assertTrue(result.success() && c.getBlockY() >= surface,
                "He said «" + result.message() + "» at height " + c.getBlockY() + " | " + report(c)));
    }
}
