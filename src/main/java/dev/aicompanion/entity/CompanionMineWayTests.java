package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
        h.assertTrue(way(h, mine, end).equals(usual), "The walk of a retreat cannot take gravel out");
        h.assertTrue(CompanionMineWay.toSurface(mine, h.getLevel(), end).get(0).equals(end), "For the climb a fall of gravel is a plug to take out");
        h.setBlock(cell, Blocks.AIR);
        // Deeper than him the tunnel is listed only while it is sound.
        h.setBlock(cell.east(), Blocks.LAVA);
        h.assertTrue(way(h, mine, foot.east(MID)).get(0).equals(foot.east(MID)), "Lava beyond him is listed: " + way(h, mine, foot.east(MID)));
        h.setBlock(cell.east(), Blocks.AIR);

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
        // A base that is no stand of his any more (cleared past truncate): the tunnel off it is not joined to the entrance through rock.
        CompoundTag orphaned = tag.copy();
        BlockPos gone = foot.above(2);
        orphaned.getCompound(CompanionMineSite.KEY).getList("Left", Tag.TAG_COMPOUND).getCompound(0).putLong("Base", gone.asLong());
        loaded.load(orphaned);
        h.assertTrue(way(h, loaded, gone.east(LENGTH)).equals(CompanionMineSite.wayUp(loaded)), "A tunnel off a base that is gone: " + way(h, loaded, gone.east(LENGTH)));
        tag.getCompound(CompanionMineSite.KEY).remove("Left");
        loaded.load(tag);
        h.assertTrue(loaded.exists() && loaded.left.isEmpty(), "A save without the list does not load");
        moved.truncate(0);
        h.assertTrue(moved.left.isEmpty(), "A tunnel off a stand that is gone is still kept: " + moved.left);
        h.succeed();
    }

    /** A trip after iron puts the stairs below aside: the tunnels left down there are kept with them, those it dug itself after it. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void theTunnelsLeftOutliveATripAfterIron(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos entrance = h.absolutePos(new BlockPos(4, 9, 8));
        mine.start(entrance, Direction.NORTH);
        for (int k = 1; k <= 6; k++) mine.reached(entrance.north(k).below(k));
        BlockPos low = mine.foot(), cut = mine.stands().get(1);
        mine.openTunnel(Direction.EAST);
        for (int k = 0; k < LENGTH; k++) mine.extendTunnel();
        mine.openTunnel(Direction.WEST);
        for (int k = 0; k < MID; k++) mine.extendTunnel();
        h.assertTrue(mine.rebase(MID, Direction.WEST), "Base not moved");
        List<BlockPos> whole = List.copyOf(mine.stands());
        CompanionMineWay.Left deep = mine.left.get(0);

        // In the old tunnel the route begins with the walk back to its base, below the cut: from there up, never on down.
        List<BlockPos> route = new java.util.ArrayList<>(List.of(low.east(2), low.east()));
        route.addAll(whole.subList(whole.indexOf(low), whole.size()));
        CompanionExpeditionIron.Way way = CompanionExpeditionIron.way(whole, 1, route, 0);
        h.assertTrue(way.index() == 0 && way.route().equals(List.of(low.east(2), low.east(), low, whole.get(4), whole.get(3), whole.get(2), cut)), "The way up to iron's level: " + way);

        mine.putAside(2);
        mine.openTunnel(Direction.EAST);
        for (int k = 0; k < MID; k++) mine.extendTunnel();
        h.assertTrue(mine.rebase(1, Direction.SOUTH), "Iron's base not moved");
        mine.truncate(2);
        CompoundTag tag = new CompoundTag();
        mine.save(tag);
        CompanionMineSite loaded = new CompanionMineSite();
        loaded.load(tag);
        loaded.openTunnel(Direction.WEST);
        for (int k = 0; k < MID; k++) loaded.extendTunnel();
        loaded.takeBack();
        h.assertTrue(loaded.stands().equals(whole), "The stairs below: " + loaded.stands());
        h.assertTrue(loaded.left.contains(deep), "The tunnel left below is forgotten: " + loaded.left);
        for (Direction side : new Direction[] {Direction.EAST, Direction.WEST})
            h.assertTrue(loaded.left.contains(new CompanionMineWay.Left(cut, new CompanionMineSite.Tunnel(side, MID))), "Iron's tunnel " + side + " is forgotten: " + loaded.left);

        // Iron's base has moved on and stays so: the run to it is a tunnel off the cut again, the tunnels off its far end are at least no caves.
        CompanionMineSite on = new CompanionMineSite();
        on.load(tag);
        on.openTunnel(Direction.WEST);
        for (int k = 0; k < LENGTH; k++) on.extendTunnel();
        h.assertTrue(on.rebase(MID, Direction.WEST), "Iron's base not moved west");
        on.openTunnel(Direction.SOUTH);
        for (int k = 0; k < MID; k++) on.extendTunnel();
        java.util.Set<BlockPos> air = CompanionMineSite.mineCells(on);
        on.takeBack();
        h.assertTrue(on.left.contains(new CompanionMineWay.Left(cut, new CompanionMineSite.Tunnel(Direction.WEST, MID))), "The run of the moved base is forgotten: " + on.left);
        air.removeAll(CompanionMineSite.mineCells(on));
        air.removeAll(on.dug());
        h.assertTrue(air.isEmpty(), "His own air reads as a cave: " + air);

        // A mine that never went deeper goes on down after the iron: its tunnels stay his.
        CompanionMineSite fresh = new CompanionMineSite();
        fresh.start(entrance, Direction.NORTH);
        fresh.reached(cut);
        fresh.openTunnel(Direction.NORTH);
        for (int k = 0; k < LENGTH; k++) fresh.extendTunnel();
        fresh.reached(cut.north().below());
        h.assertTrue(fresh.tunnels().isEmpty() && fresh.left.contains(new CompanionMineWay.Left(cut, new CompanionMineSite.Tunnel(Direction.NORTH, LENGTH))), "Iron's tunnel over the next steps reads as a cave: " + fresh.left);

        // Cut back above iron's level meanwhile: the stairs below are not his any more, nor the tunnels off them.
        loaded.load(tag);
        loaded.truncate(1);
        loaded.takeBack();
        h.assertTrue(loaded.stands().size() == 1 && loaded.left.isEmpty(), "Kept off stands that are gone: " + loaded.left);
        h.succeed();
    }

    /** Two trips after iron in a row, the second cut at the same stand, lower or higher: the stairs put aside by the first stay. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void aSecondTripAfterIronKeepsTheStairsBelow(GameTestHelper h) {
        for (int second : new int[] {2, 3, 1}) {
            CompanionMineSite mine = stairs(h);
            List<BlockPos> whole = List.copyOf(mine.stands());
            mine.putAside(2);
            BlockPos landing = mine.foot().east();
            mine.reached(landing);
            mine.reached(landing.east().below());
            java.util.Set<BlockPos> air = CompanionMineSite.mineCells(mine);
            mine.putAside(second);
            mine.takeBack();
            h.assertTrue(mine.stands().equals(whole), "Second cut after " + second + " stands lost the stairs below: " + mine.stands());
            air.removeAll(CompanionMineSite.mineCells(mine));
            air.removeAll(mine.dug());
            h.assertTrue(air.isEmpty(), "Second cut after " + second + ": his own air reads as a cave: " + air);
        }
        h.succeed();
    }

    /** Stairs and a tunnel put aside are his own air: while aside, after a restart, and when they can no longer be put back. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void theStairsPutAsideStayHisOwnAir(GameTestHelper h) {
        CompanionMineSite mine = stairs(h);
        mine.openTunnel(Direction.EAST);
        for (int k = 0; k < LENGTH; k++) mine.extendTunnel();
        java.util.Set<BlockPos> air = CompanionMineSite.mineCells(mine);
        mine.putAside(2);
        h.assertTrue(CompanionMineSite.mineCells(mine).containsAll(air), "Put aside, his stairs read as a cave");
        CompoundTag tag = new CompoundTag();
        mine.save(tag);
        mine.restart(mine.foot(), Direction.WEST);
        h.assertTrue(mine.dug().containsAll(air), "After a restart the stairs put aside read as a cave");
        mine.load(tag);
        // Cut back above the stand he was cut at: that stand goes by the cut itself, only what was aside is judged here.
        CompanionShaftPlan.column(mine.foot()).forEach(air::remove);
        mine.truncate(1);
        mine.takeBack();
        java.util.Set<BlockPos> left = new java.util.HashSet<>(air);
        left.removeAll(CompanionMineSite.mineCells(mine));
        left.removeAll(mine.dug());
        h.assertTrue(left.isEmpty(), "Not put back, the stairs read as a cave: " + left);
        h.succeed();
    }

    private static CompanionMineSite stairs(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos entrance = h.absolutePos(new BlockPos(4, 9, 8));
        mine.start(entrance, Direction.NORTH);
        for (int k = 1; k <= 6; k++) mine.reached(entrance.north(k).below(k));
        return mine;
    }

    private static List<BlockPos> way(GameTestHelper h, CompanionMineSite mine, BlockPos here) {
        return CompanionMineWay.up(mine, h.getLevel(), here);
    }
}
