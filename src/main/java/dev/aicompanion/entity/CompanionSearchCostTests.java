package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What the route searches cost the server tick, counted in the cells they expand (the time is the machine's): a search goes on where it was
 * while what it is asked for moves a step, and an answer is kept while nothing it was made from has changed.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSearchCostTests {
    /** The way round the wall is some 180 blocks: the search for it takes about ten ticks, the player's step four. */
    private static final int FOUND_WITHIN = 60;

    /** The player walks on behind a long wall: the way round it is found and walked while he walks, not once he stands. */
    @GameTest(template = "marathon_far", batch = "longwall", timeoutTicks = 200)
    public static void theWayRoundALongWallIsFoundWhileThePlayerWalksBehindIt(GameTestHelper h) {
        box(h, 39, 0, 0, 72, 14, 171, Blocks.AIR);
        box(h, 39, 1, 0, 39, 14, 122, Blocks.BARRIER);
        box(h, 61, 1, 0, 61, 14, 122, Blocks.BARRIER);
        box(h, 40, 1, 0, 60, 14, 0, Blocks.BARRIER);
        box(h, 40, 1, 121, 60, 14, 121, Blocks.BARRIER);
        box(h, 40, 1, 1, 60, 2, 120, Blocks.STONE);
        box(h, 50, 3, 1, 50, 6, 110, Blocks.OAK_PLANKS);
        CompanionEntity c = spawn(h, 51, 3, 25);
        c.setSearchRadius(64);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t % 4 == 0) { BlockPos at = h.absolutePos(new BlockPos(42, 3, 22 + t / 4)); player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5); }
            if (t == 0) c.setFollowing(true);
            var way = c.getNavigation().getPath();
            if (way != null && way.canReach() && way.getNodeCount() > 100) { h.succeed(); return; }
            h.assertTrue(t <= FOUND_WITHIN, "No whole way round the wall after " + t + " ticks of the player's walk, cells searched " + CompanionNavigation.meterOf(c).nodes());
        });
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int y, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, y, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(new BlockPos(x, y, z));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setFollowing(false);
        return c;
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
