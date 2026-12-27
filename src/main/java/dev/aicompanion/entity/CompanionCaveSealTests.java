package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCaveSealTests {
    /** TORCH: standing in the tunnel, his shoulder still extends 6 mm into the opening beside him. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "mine_seal_clearance")
    public static void stepsClearOfThePlugBeforeSealingTheCave(GameTestHelper h) {
        BlockPos feet = new BlockPos(5, 2, 5), opening = feet.east();
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(2, 2, 1)))
            h.setBlock(p, p.equals(feet) || p.equals(feet.above()) || p.equals(opening) || p.equals(opening.above()) ? Blocks.AIR : Blocks.STONE);
        // Let the new roof block the sky before the mine judges the opening.
        h.startSequence().thenIdle(20).thenExecute(() -> seal(h, feet, opening));
    }

    private static void seal(GameTestHelper h, BlockPos feet, BlockPos opening) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), feet);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        BlockPos stand = h.absolutePos(feet), plug = h.absolutePos(opening);
        c.work.mine.start(stand, Direction.NORTH);
        c.setPos(plug.getX() - c.getBbWidth() / 2.0 + .006, stand.getY(), stand.getZ() + .5);
        h.assertTrue(!h.getLevel().canSeeSky(plug), "Setup: the cave is still lit by the sky");
        c.setOnGround(true);
        h.assertTrue(c.getBoundingBox().intersects(new AABB(plug)), "Setup: the cave cell must be occupied");
        CompanionExpeditionDig dig = new CompanionExpeditionDig(c.work);
        CompanionExpeditionCave cave = new CompanionExpeditionCave(c.work, dig, new CompanionExpeditionOre(c.work, dig), () -> false, () -> false);
        List<BlockPos> tunnel = List.of(stand, stand.above());
        h.assertTrue(cave.tick(h.getLevel(), tunnel, true, false) && cave.busy(), "Setup: the breach was missed " + cave.phaseName() + " " + h.getBlockState(opening));
        cave.tick(h.getLevel(), tunnel, true, false);
        h.assertTrue(c.getMoveControl().hasWanted() && c.getMoveControl().getWantedX() < c.getX(), "He did not step back from the opening");
        h.assertTrue(CompanionSeal.available(c) == 2, "He spent a block before stepping back");
        h.succeedWhen(() -> {
            cave.tick(h.getLevel(), tunnel, true, false);
            h.assertTrue(!c.getBoundingBox().intersects(new AABB(plug)), "Still blocking the opening");
            h.assertTrue(h.getBlockState(opening).is(Blocks.COBBLESTONE) && h.getBlockState(opening.above()).is(Blocks.COBBLESTONE), "Breach still open: " + cave.notes());
            h.assertTrue(CompanionSeal.available(c) == 0 && c.work.mine.seals().containsAll(List.of(plug, plug.above())), "Expected two recorded plugs: " + c.work.mine.seals() + ", left " + CompanionSeal.available(c));
            h.assertTrue(c.blockPosition().equals(stand) && h.getBlockState(feet).isAir(), "He left or blocked the tunnel");
        });
    }
}
