package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The record of the way up from an earlier tunnel: when it is taken, what shuts it, what of it is saved. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineWayTests {
    private static final int SIZE = 9, LENGTH = 6, MID = 3;

    private CompanionMineWayTests() { }

    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void anEarlierTunnelIsTheWayUpOnlyWhileItIsSound(GameTestHelper h) {
        for (int x = 0; x < 2 * SIZE; x++) for (int z = 0; z < SIZE; z++) for (int y = 0; y < 4; y++) h.setBlock(new BlockPos(x, y, z), y == 1 || y == 2 ? Blocks.AIR : Blocks.STONE);
        BlockPos foot = h.absolutePos(new BlockPos(1, 1, 4)), end = foot.east(LENGTH);
        CompanionMineSite mine = new CompanionMineSite();
        mine.start(foot, Direction.NORTH);
        mine.openTunnel(Direction.EAST);
        for (int k = 0; k < LENGTH; k++) mine.extendTunnel();
        mine.openTunnel(Direction.WEST);
        List<BlockPos> usual = CompanionMineSite.wayUp(mine);
        h.assertTrue(way(h, mine, end).get(0).equals(end), "The way from the earlier tunnel does not start where he is: " + way(h, mine, end));
        BlockPos cell = new BlockPos(1 + MID, 1, 4);
        for (Block block : new Block[] {Blocks.LAVA, Blocks.WATER, Blocks.STONE}) {
            h.setBlock(cell, block);
            h.assertTrue(way(h, mine, end).equals(usual), "He follows the record into " + block);
            h.setBlock(cell, Blocks.AIR);
        }
        h.setBlock(cell.below(), Blocks.AIR);
        h.assertTrue(way(h, mine, end).equals(usual), "He follows the record into a hole");
        h.setBlock(cell.below(), Blocks.STONE);
        h.setBlock(cell, Blocks.GRAVEL);
        h.assertTrue(way(h, mine, end).get(0).equals(end), "A fall of gravel is a plug to take out, not the end of the record");
        h.setBlock(cell, Blocks.AIR);

        // The base moves west: the tunnel east stays behind, is saved, and is forgotten with the stand it hangs on.
        CompanionMineSite moved = new CompanionMineSite();
        BlockPos stair = foot.south().above();
        moved.start(stair, Direction.NORTH);
        moved.reached(foot);
        moved.openTunnel(Direction.EAST);
        for (int k = 0; k < LENGTH; k++) moved.extendTunnel();
        moved.openTunnel(Direction.WEST);
        for (int k = 0; k < MID; k++) moved.extendTunnel();
        h.assertTrue(moved.rebase(MID, Direction.WEST) && moved.left.size() == 1, "The tunnel left behind is not kept: " + moved.left);
        CompoundTag tag = new CompoundTag();
        moved.save(tag);
        CompanionMineSite loaded = new CompanionMineSite();
        loaded.load(tag);
        h.assertTrue(loaded.left.equals(moved.left), "Left over the save: " + loaded.left);
        h.assertTrue(way(h, loaded, end).get(0).equals(end) && way(h, loaded, end).contains(foot), "No way from the tunnel left behind: " + way(h, loaded, end));
        tag.getCompound(CompanionMineSite.KEY).remove("Left");
        loaded.load(tag);
        h.assertTrue(loaded.exists() && loaded.left.isEmpty(), "A save without the list does not load");
        moved.truncate(0);
        h.assertTrue(moved.left.isEmpty(), "A tunnel off a stand that is gone is still kept: " + moved.left);
        h.succeed();
    }

    private static List<BlockPos> way(GameTestHelper h, CompanionMineSite mine, BlockPos here) {
        return CompanionMineWay.up(mine, h.getLevel(), here);
    }
}
