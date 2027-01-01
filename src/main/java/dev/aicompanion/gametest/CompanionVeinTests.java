package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/** A vein is taken to its end from the faces of the diamonds mined, and nothing but them tells where he opens the rock. Arena as in the other mine tests. */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionVeinTests {
    private static final int TUNNEL = 2, ORDER = 8, WATCH = 100, ON = 4, TIMEOUT = 1200;

    private CompanionVeinTests() { }

    private static void set(GameTestHelper h, BlockPos pos, Block block) { h.getLevel().setBlock(pos, block.defaultBlockState(), 2 | 16); }

    private static boolean is(GameTestHelper h, BlockPos pos, Block block) { return h.getLevel().getBlockState(pos).is(block); }

    private static void ore(GameTestHelper h, BlockPos... cells) { for (BlockPos cell : cells) set(h, cell, Blocks.DEEPSLATE_DIAMOND_ORE); }

    private static boolean taken(GameTestHelper h, List<BlockPos> cells) { return cells.stream().noneMatch(cell -> is(h, cell, Blocks.DEEPSLATE_DIAMOND_ORE)); }

    /** He stands at the end of a tunnel of two cells west of the foot; returns that cell, whose south side is rock. */
    private static BlockPos atTunnelEnd(GameTestHelper h, CompanionEntity c) {
        carveMine(h, c, TUNNEL);
        BlockPos end = c.mineSite().foot().relative(Direction.WEST, TUNNEL);
        c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
        return end;
    }

    /** Four diamonds in the south wall, one showing, each next one edge to edge with the one before it behind a block of rock. */
    private static List<BlockPos> vein(GameTestHelper h, BlockPos end) {
        BlockPos first = end.south(), second = first.south().above(), third = first.west().south(), fourth = third.south().above();
        ore(h, first, second, third, fourth);
        return List.of(first, second, third, fourth);
    }

    /** The order begins once he stands on the floor after the teleport. */
    private static void ordered(GameTestHelper h, CompanionEntity c, boolean[] started) {
        if (started[0]) return;
        h.assertTrue(c.onGround(), "He has not landed yet");
        start(h, c, ORDER);
        started[0] = true;
    }

    /**
     * The whole vein is taken. A diamond of its own, shut in three blocks from the nearest of the vein, stays in the rock, and the rock on a face
     * of the vein with nothing behind it is opened all the same.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void takesTheWholeVeinAndNotTheClosedDiamondBeside(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos end = atTunnelEnd(h, c);
        List<BlockPos> vein = vein(h, end);
        BlockPos closed = end.south().east(2).south(2), bare = end.south().east();
        ore(h, closed);
        boolean[] started = {false};
        h.onEachTick(() -> h.assertTrue(is(h, closed, Blocks.DEEPSLATE_DIAMOND_ORE), "He took the diamond shut in the rock | " + report(c)));
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(taken(h, vein) && count(c, Items.DIAMOND) >= vein.size(), "Vein left in the rock: " + vein.stream().filter(cell -> is(h, cell, Blocks.DEEPSLATE_DIAMOND_ORE)).count() + " | " + report(c));
            h.assertTrue(is(h, bare, Blocks.AIR), "The bare face of the first diamond is not opened | " + report(c));
            h.assertTrue(c.mineSite().tunnels().get(0).length() >= ON, "The tunnel has not gone on | " + report(c));
        });
    }

    /** Lava behind one face and water behind another: those two stay shut, a dry face is opened. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void leavesTheFacesWithLavaOrWaterBehind(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos end = atTunnelEnd(h, c), diamond = end.south();
        ore(h, diamond);
        set(h, diamond.south(2), Blocks.LAVA);
        set(h, diamond.above(2), Blocks.WATER);
        boolean[] started = {false};
        h.onEachTick(() -> h.assertTrue(is(h, diamond.south(), Blocks.DEEPSLATE) && is(h, diamond.above(), Blocks.DEEPSLATE), "He opened a face onto a liquid | " + report(c)));
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(is(h, diamond.east(), Blocks.AIR), "The dry face is not opened | " + report(c));
        });
    }

    /** A diamond in the floor beside him, next to the foot of the stairs: the floor of the stairs and the one under his feet stay. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void leavesTheStairsAndTheFloorUnderHim(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos end = atTunnelEnd(h, c), diamond = end.east().below(), foot = c.mineSite().foot();
        ore(h, diamond);
        boolean[] started = {false};
        h.onEachTick(() -> h.assertTrue(is(h, foot.below(), Blocks.DEEPSLATE) && is(h, end.below(), Blocks.DEEPSLATE), "He opened a floor | " + report(c)));
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(is(h, diamond.south(), Blocks.AIR) || is(h, diamond.below(), Blocks.AIR), "No face of the diamond opened | " + report(c));
        });
    }

    /** One pickaxe and nothing to make another: it takes the diamond and is not worn on the rock round it. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theLastPickaxeIsNotSpentRoundTheVein(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (!c.getItem(slot).is(Items.TORCH) && !c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
        BlockPos end = atTunnelEnd(h, c), diamond = end.south();
        ore(h, diamond);
        boolean[] started = {false};
        int[] after = {0};
        h.onEachTick(() -> {
            for (Direction side : Direction.values()) if (side != Direction.NORTH) h.assertTrue(is(h, diamond.relative(side), Blocks.DEEPSLATE), "The rock round it opened: " + side + " | " + report(c));
            if (count(c, Items.DIAMOND) >= 1) after[0]++;
        });
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(after[0] >= WATCH, "Still watching | " + report(c));
        });
    }

    /** «Стой» as the first diamond comes out, then the order again: the diamonds are with him, the vein is finished and the tunnel goes on. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aStopInTheVeinLosesNothingAndIsTakenUp(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        List<BlockPos> vein = vein(h, atTunnelEnd(h, c));
        boolean[] started = {false};
        int[] stopped = {0};
        h.onEachTick(() -> {
            if (stopped[0] == 0 && started[0] && is(h, vein.get(0), Blocks.AIR)) { c.stopGatheringForPlayer(); stopped[0] = 1; }
            else if (stopped[0] > 0 && stopped[0]++ == WATCH / 2) start(h, c, ORDER);
        });
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(stopped[0] > WATCH / 2, "Not stopped and taken up yet | " + report(c));
            h.assertTrue(taken(h, vein) && count(c, Items.DIAMOND) >= vein.size(), "Vein not finished after the stop | " + report(c));
            h.assertTrue(c.mineSite().tunnels().get(0).length() >= ON, "The tunnel has not gone on | " + report(c));
        });
    }
}
