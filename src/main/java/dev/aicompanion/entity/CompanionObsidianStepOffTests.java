package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Stepping off the cell he must pour or scoop into: a wall on the side he is off to must not hold him there. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionObsidianStepOffTests {
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void stepsOffToTheOpenSideOfANiche(GameTestHelper h) {
        for (int x = 2; x <= 8; x++) for (int z = 2; z <= 8; z++) h.setBlock(x, 1, z, Blocks.STONE);
        // A niche open to the west only; he would step east, into its back.
        for (int[] wall : new int[][]{{6, 4}, {6, 5}, {6, 6}, {5, 4}, {5, 6}})
            for (int y = 2; y <= 3; y++) h.setBlock(wall[0], y, wall[1], Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 5, 2, 5);
        BlockPos water = h.absolutePos(new BlockPos(5, 2, 5));
        // A little east of the middle, so that «away from the water» is east whatever the spawn did.
        c.setPos(c.getX() + .1, c.getY(), c.getZ());
        CompanionObsidianFlood flood = new CompanionObsidianFlood(c);
        // Height left out: a jump at the wall is no step off.
        AABB column = new AABB(water).expandTowards(0, 2, 0);
        h.onEachTick(() -> {
            if (!c.getBoundingBox().intersects(column)) h.succeed();
            else flood.stepOff(water);
        });
    }
}
