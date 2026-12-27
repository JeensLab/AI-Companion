package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionWaySearch;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The search about him is no X-ray: a block walled in on every side is neither counted nor named, and a block he can see is.
 * A block past the first few dozen asked is still asked when none of them answers, so the pumpkin on even ground behind a ledge
 * of unreachable ones is found (the review, 409).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWaySearchTests {
    /** Nothing refused by the caller's own rule: every block of the item about him is his. */
    private static final CompanionWaySearch.Mine ANY = pos -> null;

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aBlockWalledInIsNeitherCountedNorNamed(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h);
        // The nearer pumpkin is walled in on every side; the farther one lies on the open ground, not behind its walls.
        h.setBlock(new BlockPos(12, 1, 8), Blocks.PUMPKIN);
        for (BlockPos shell : new BlockPos[]{new BlockPos(11, 1, 8), new BlockPos(13, 1, 8),
                new BlockPos(12, 1, 7), new BlockPos(12, 1, 9), new BlockPos(12, 2, 8)}) h.setBlock(shell, Blocks.STONE);
        h.setBlock(new BlockPos(8, 1, 16), Blocks.PUMPKIN);
        BlockPos open = h.absolutePos(new BlockPos(8, 1, 16));
        BlockPos named = CompanionWaySearch.nearestBlock(companion, h.getLevel(), Items.PUMPKIN, ANY);
        h.assertTrue(open.equals(named), "Expected the visible pumpkin from the starting position, got " + named);
        h.succeedWhen(() -> {
            var result = CompanionWaySearch.search(companion, h.getLevel(), Items.PUMPKIN, ANY);
            h.assertTrue(result.candidates() == 1, "A pumpkin walled in on every side was counted: " + result);
            h.assertTrue(result.count() == 1, "The search did not count the pumpkin on the open ground: " + result);
            h.assertTrue(result.nearest() != null && result.nearest().pos().equals(open),
                    "The search did not choose the pumpkin on the open ground: " + result);
            h.assertTrue(open.equals(CompanionWaySearch.nearestBlock(companion, h.getLevel(), Items.PUMPKIN, ANY)),
                    "The nearest block named is the one walled in, not the one in sight: "
                            + CompanionWaySearch.nearestBlock(companion, h.getLevel(), Items.PUMPKIN, ANY));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aBlockWalledInAloneIsNoFindAtAll(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h);
        h.setBlock(new BlockPos(12, 1, 8), Blocks.PUMPKIN);
        for (BlockPos shell : new BlockPos[]{new BlockPos(11, 1, 8), new BlockPos(13, 1, 8),
                new BlockPos(12, 1, 7), new BlockPos(12, 1, 9), new BlockPos(12, 2, 8)}) h.setBlock(shell, Blocks.STONE);
        var result = CompanionWaySearch.search(companion, h.getLevel(), Items.PUMPKIN, ANY);
        h.assertTrue(result.candidates() == 0, "A pumpkin walled in on every side was counted: " + result);
        h.assertTrue(result.settled(), "A search of one walled-in block is not settled: " + result);
        h.assertTrue(CompanionWaySearch.nearestBlock(companion, h.getLevel(), Items.PUMPKIN, ANY) == null,
                "A pumpkin walled in on every side was named as the nearest");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aBlockInAClosedCaveIsNotNamed(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h);
        // The pumpkin has an open face inside a closed chamber, but the stone wall at x=11 hides it from him.
        h.setBlock(new BlockPos(12, 1, 8), Blocks.PUMPKIN);
        h.setBlock(new BlockPos(13, 1, 8), Blocks.AIR);
        h.setBlock(new BlockPos(13, 2, 8), Blocks.AIR);
        for (int x = 11; x <= 13; x++) for (int z = 7; z <= 9; z++) for (int y = 1; y <= 3; y++) {
            if (x == 12 && z == 8 && y == 1 || x == 13 && z == 8 && y <= 2) continue;
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        h.succeedWhen(() -> {
            var result = CompanionWaySearch.search(companion, h.getLevel(), Items.PUMPKIN, ANY);
            h.assertTrue(result.candidates() == 1, "The pumpkin in the closed chamber did not pass the face test: " + result);
            h.assertTrue(CompanionWaySearch.nearestBlock(companion, h.getLevel(), Items.PUMPKIN, ANY) == null,
                    "A pumpkin in a closed chamber was named through the stone");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void blocksPastTheAskLimitAreReportedAsNotLooked(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h);
        // A hundred pumpkins on a floating platform: none of them is a walk from the ground.
        for (int x = 10; x <= 19; x++) for (int z = 4; z <= 13; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        for (int x = 10; x <= 19; x++) for (int z = 4; z <= 13; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.PUMPKIN);
        h.setBlock(new BlockPos(20, 1, 8), Blocks.PUMPKIN);
        h.succeedWhen(() -> {
            var available = CompanionWaySearch.available(companion, h.getLevel(), Items.PUMPKIN, ANY);
            h.assertTrue(available.more(), "A search that stopped before looking at every block said it was finished: " + available);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aReachableBlockPastTheFirstAskedOnesIsStillAsked(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = walker(h);
        // Five by five pumpkins on a platform of stone four blocks up: no walk climbs there, and they are the nearest of all.
        for (int x = 10; x <= 14; x++) for (int z = 6; z <= 10; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        for (int x = 10; x <= 14; x++) for (int z = 6; z <= 10; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.PUMPKIN);
        h.setBlock(new BlockPos(20, 1, 8), Blocks.PUMPKIN);
        BlockPos ground = h.absolutePos(new BlockPos(20, 1, 8));
        h.succeedWhen(() -> {
            var result = CompanionWaySearch.search(companion, h.getLevel(), Items.PUMPKIN, ANY);
            h.assertTrue(result.count() == 1, "The pumpkin on even ground past the ledge of unreachable ones was not found: " + result);
            h.assertTrue(result.nearest() != null && result.nearest().pos().equals(ground),
                    "The search chose another pumpkin than the one on even ground: " + result);
        });
    }

    /** The floor of bedrock and air over it. */
    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int y = 0; y <= 8; y++) for (int z = 0; z < 32; z++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
    }

    private static CompanionEntity walker(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 4, companion.getY(), companion.getZ() - 4);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        companion.setBuildWay(false);
        return companion;
    }
}
