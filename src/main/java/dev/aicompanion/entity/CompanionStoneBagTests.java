package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The stone availability check of an order (review 2): it asks the shallow stair first and stops at the first usable face. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStoneBagTests {
    private static final int GROUND = 5;

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theStoneAvailabilitySearchStopsAtTheFirstFace(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            else if (border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        // A usable face high above him (the quarry's shallow stair looks only down, so the section search must find this one).
        h.setBlock(new BlockPos(16, 10, 16), Blocks.STONE);
        // A second stone-bearing layer in the sections above keeps more than one scan batch pending.
        for (int x = 0; x < 32; x += 2) for (int z = 0; z < 32; z += 2) h.setBlock(new BlockPos(x, 20, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 14, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        var stand = h.absolutePos(new BlockPos(12, GROUND + 1, 14));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        h.assertTrue(c.bag.stoneAvailable(h.getLevel()), "No stone face was found");
        h.assertTrue(c.bag.lastStoneScanBatches >= 1, "The shallow stair answered instead of the search");
        h.assertTrue(c.bag.lastStoneScanBatches <= 1, "The search read the whole radius: " + c.bag.lastStoneScanBatches + " batches");
        h.succeed();
    }
}
