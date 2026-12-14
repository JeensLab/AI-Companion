package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The expedition's fallback look for a diamond beside his tunnel follows the same rule as every look for ore: a line of sight to an open face. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTunnelSightTests {
    /**
     * Review of #405: an open cell in front of a diamond two blocks from the tunnel, and a stone wall between him and that cell. The fallback
     * took the diamond through the wall. With the wall gone, the same diamond is taken (the control).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aDiamondBehindAWallIsNotTakenBesideTheTunnel(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        c.setFollowing(false);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        BlockPos diamond = h.absolutePos(new BlockPos(19, 2, 16));
        h.setBlock(new BlockPos(19, 2, 16), Blocks.DIAMOND_ORE);
        for (int z = 14; z <= 18; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(17, y, z), Blocks.STONE);
        var ore = new CompanionExpeditionOre(c.work, new CompanionExpeditionDig(c.work));
        BlockPos behindWall = ore.findBesideTunnel(h.getLevel());
        h.assertTrue(behindWall == null, "Took the diamond at " + behindWall + " through the wall");
        for (int z = 14; z <= 18; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(17, y, z), Blocks.AIR);
        BlockPos open = ore.findBesideTunnel(h.getLevel());
        h.assertTrue(diamond.equals(open), "The diamond in plain sight is not taken: " + open);
        h.succeed();
    }
}
