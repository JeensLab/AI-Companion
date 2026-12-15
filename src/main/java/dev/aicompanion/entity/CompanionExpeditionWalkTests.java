package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The walk of the retreat, on the package-private class it tests. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionExpeditionWalkTests {
    private CompanionExpeditionWalkTests() { }

    /**
     * Review of #421: a blow that leaves him nearer to the next cell than to the one ahead does not carry him past the cell ahead when a wall stands between
     * him and the next cell (the entrance is in his sight, the next cell is behind the rock): the walk stays on the entrance. The same place with the rock
     * gone is the way on: the walk goes on from the next cell.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void thrownTowardTheNextCellBehindRockHeIsNotPastTheCellAhead(GameTestHelper h) {
        for (int x = 0; x <= 30; x++) for (int z = 0; z <= 30; z++) for (int y = 0; y <= 6; y++) h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : Blocks.AIR);
        BlockPos entrance = h.absolutePos(new BlockPos(14, 1, 16)), next = h.absolutePos(new BlockPos(17, 1, 16));
        BlockPos spot = h.absolutePos(new BlockPos(17, 1, 18));
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 17, 1, 18);
        c.moveTo(spot.getX() + .25, spot.getY(), spot.getZ() + .5);
        CompanionExpeditionWalk walk = new CompanionExpeditionWalk(new CompanionExpeditionDig(c.work));
        h.setBlock(new BlockPos(17, 1, 17), Blocks.STONE);
        h.setBlock(new BlockPos(17, 2, 17), Blocks.STONE);
        walk.set(List.of(entrance, next), 0);
        walk.past(c);
        h.assertTrue(walk.index() == 0, "Past the entrance with the rock between him and the next cell: index " + walk.index());
        h.setBlock(new BlockPos(17, 1, 17), Blocks.AIR);
        h.setBlock(new BlockPos(17, 2, 17), Blocks.AIR);
        walk.past(c);
        h.assertTrue(walk.index() == 1, "Not past the entrance with the way to the next cell open: index " + walk.index());
        h.succeed();
    }
}
