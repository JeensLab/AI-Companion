package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What watching for a blocked route costs: mining stone picks a new solid block every second or two, and no way leads into one. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRescueWatchTests {
    /** No route search in the first second he stands before a hidden stone; the rescue is still due after three. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aShortStandBeforeAStoneSearchesNoRouteAndTheRescueIsStillOnTime(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 5; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.STONE);
        // The stone he wants is inside a cube: not in sight, no cell within a block of it.
        for (int x = 18; x <= 20; x++) for (int z = 15; z <= 17; z++) for (int y = 6; y <= 8; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        BlockPos stone = h.absolutePos(new BlockPos(19, 7, 16));
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        oleg.setFollowing(false);
        int[] stood = {0};
        long[] before = {0};
        h.onEachTick(() -> {
            if (stood[0] == 0) {
                if (!oleg.onGround()) return;
                // Only the watch runs, asked by the test once a tick: no goal of his searches beside it.
                oleg.setNoAi(true); oleg.gatheringDirt = true; oleg.movementIntent(stone);
                before[0] = CompanionNavigation.meterOf(oleg).nodes();
            }
            oleg.recovery.observe(); stood[0]++;
            long searched = CompanionNavigation.meterOf(oleg).nodes() - before[0];
            if (stood[0] == 15) h.assertTrue(searched == 0, "Searched " + searched + " cells for a way into a stone in his first 15 ticks before it");
            if (stood[0] == 50) h.assertTrue(!oleg.recovery.canStart(), "The rescue is due after 50 ticks already");
            if (stood[0] == 70) {
                h.assertTrue(searched > 0, "The rescue is due with no way ever looked for");
                h.assertTrue(oleg.recovery.canStart(), "Three seconds before a stone with no way to it and no rescue");
                h.succeed();
            }
        });
    }
}
