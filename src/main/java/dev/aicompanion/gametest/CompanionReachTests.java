package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionReach;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A stand cell beside a block is only a way if he can walk to it: a camera sealed in bedrock has cells beside the pumpkin
 * outside, but no path to any of them. The same camera with one opening lets him walk out.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionReachTests {
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aSealedCameraDoesNotPromiseAWalkToThePumpkinOutside(GameTestHelper h) {
        CompanionEntity companion = setup(h, false);
        BlockPos pumpkin = new BlockPos(14, 1, 8);
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), h.absolutePos(pumpkin), 4, true, false, 16);
            if (how.way() == CompanionReach.Way.WAIT) return;
            h.assertTrue(how.way() != CompanionReach.Way.WALK && how.way() != CompanionReach.Way.ACROSS,
                    "A sealed camera promised a walk to the pumpkin outside: " + how);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theSameCameraWithOneOpeningPromisesAWalk(GameTestHelper h) {
        CompanionEntity companion = setup(h, true);
        BlockPos pumpkin = new BlockPos(14, 1, 8);
        h.succeedWhen(() -> {
            var how = CompanionReach.how(companion, h.getLevel(), h.absolutePos(pumpkin), 4, true, false, 16);
            if (how.way() == CompanionReach.Way.WAIT) return;
            h.assertTrue(how.way() == CompanionReach.Way.WALK || how.way() == CompanionReach.Way.ACROSS,
                    "An opening did not give a walk to the pumpkin outside: " + how);
        });
    }

    private static CompanionEntity setup(GameTestHelper h, boolean open) {
        for (int x = 0; x < 32; x++) for (int y = 0; y <= 8; y++) for (int z = 0; z < 32; z++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 4, companion.getY(), companion.getZ() - 4);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        companion.setBuildWay(false);
        for (int x = 7; x <= 9; x++) for (int z = 7; z <= 9; z++) for (int y = 1; y <= 3; y++) {
            if (x == 8 && z == 8 && y <= 2) continue; // the two air cells for the companion
            h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        }
        if (open) {
            h.setBlock(new BlockPos(9, 1, 8), Blocks.AIR);
            h.setBlock(new BlockPos(9, 2, 8), Blocks.AIR);
        }
        h.setBlock(new BlockPos(14, 1, 8), Blocks.PUMPKIN);
        return companion;
    }
}
