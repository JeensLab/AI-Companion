package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The cell two up for the house's bench is looked for by the same rule as any block of his: in reach and in sight (review of #420). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTableSiteTests {
    /** Empty air, stone under his feet at 16, 2, 16; he stands at 16, 3, 16 with his feet just above the block. */
    private static CompanionEntity scene(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 10; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        h.setBlock(new BlockPos(16, 2, 16), Blocks.STONE);
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 3, 16);
        BlockPos feet = h.absolutePos(new BlockPos(16, 3, 16));
        oleg.teleportTo(feet.getX() + .5, feet.getY() + .05, feet.getZ() + .5);
        return oleg;
    }

    private static BlockPos tableSite(GameTestHelper h, CompanionEntity oleg) {
        return oleg.work.house.site.tableSite(h.getLevel(), h.absolutePos(new BlockPos(16, 3, 16)), 1, 1);
    }

    /** The only support in reach is behind a wall, two high (the cell above it is in the site's reserved margin). */
    @GameTest(template = "tall_tree", timeoutTicks = 40)
    public static void aBenchCellTwoUpBehindAWallIsNotASite(GameTestHelper h) {
        CompanionEntity oleg = scene(h);
        for (int y = 3; y <= 4; y++) h.setBlock(new BlockPos(17, y, 16), Blocks.STONE);
        h.setBlock(new BlockPos(18, 4, 16), Blocks.STONE);
        BlockPos site = tableSite(h, oleg);
        h.assertTrue(site == null, "The bench site is behind the wall: " + site);
        h.succeed();
    }

    /** The same bank in the open: the cell two up on it is a site. */
    @GameTest(template = "tall_tree", timeoutTicks = 40)
    public static void aBenchCellTwoUpOnAnOpenBankIsASite(GameTestHelper h) {
        CompanionEntity oleg = scene(h);
        h.setBlock(new BlockPos(18, 4, 16), Blocks.STONE);
        BlockPos site = tableSite(h, oleg);
        h.assertTrue(h.absolutePos(new BlockPos(18, 5, 16)).equals(site), "The bench site is not on the open bank: " + site);
        h.succeed();
    }

    /** A chicken stands in the only cell there is: a bench goes into it no more than any other block does. */
    @GameTest(template = "tall_tree", timeoutTicks = 40)
    public static void aBenchCellWithAnAnimalInItIsNotASite(GameTestHelper h) {
        CompanionEntity oleg = scene(h);
        h.setBlock(new BlockPos(18, 2, 16), Blocks.STONE);
        var cell = new BlockPos(18, 3, 16);
        h.assertTrue(h.absolutePos(cell).equals(tableSite(h, oleg)), "The premise: the cell is a bench site while nobody is in it");
        var chicken = h.spawn(EntityType.CHICKEN, cell);
        chicken.setNoAi(true);
        BlockPos site = tableSite(h, oleg);
        h.assertTrue(site == null, "The bench site is in the chicken: " + site);
        h.succeed();
    }
}
