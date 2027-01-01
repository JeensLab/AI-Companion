package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Fixtures shared by the plan, placement, hostile and snapshot tests. */
final class CompanionSpecTestKit {
    private CompanionSpecTestKit() { }

    /** A flat test floor with an owned companion. */
    static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel(); p.teleportTo(c.getX() - 4, c.getY(), c.getZ() - 4);
        c.setOwnerId(p.getUUID()); p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        c.setSearchRadius(16); return c;
    }

    static void done(GameTestHelper h, CompanionEntity c) { h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "Still working: " + c.getLastTaskResult()); }

    static int blocks(GameTestHelper h, Block b) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(31, 5, 31))) if (h.getBlockState(p).is(b)) n++;
        return n;
    }
}
