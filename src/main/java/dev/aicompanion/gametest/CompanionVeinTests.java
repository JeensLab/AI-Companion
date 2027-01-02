package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionShaftPlan;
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
    private static final int TUNNEL = 2, ORDER = 8, WATCH = 100, ON = 4, TIMEOUT = 1200, LONG_TIMEOUT = 3600;
    /** Where the half-dug stairs end, and how far into the digging of a face the stop comes. */
    private static final int HALF_DOWN = 6, MID_DIG = 5;
    /** Rock opened for one vein at the most, and what a blob's faces show of it at the least once he has got there. */
    /** A tunnel whose end is out of a vein's reach from the foot of the stairs. */
    private static final int LONG_TUNNEL = 12;
    private static final int CAP = 24, NEAR_CAP = 16, LINE = 10, MOST = 16, FAR = 16;
    /** Cells from the foot to the arena's north wall. */
    private static final int NORTH_ROOM = 3;

    private CompanionVeinTests() { }

    private static void set(GameTestHelper h, BlockPos pos, Block block) { h.getLevel().setBlock(pos, block.defaultBlockState(), 2 | 16); }

    private static boolean is(GameTestHelper h, BlockPos pos, Block block) { return h.getLevel().getBlockState(pos).is(block); }

    private static void ore(GameTestHelper h, BlockPos... cells) { for (BlockPos cell : cells) set(h, cell, Blocks.DEEPSLATE_DIAMOND_ORE); }

    private static boolean taken(GameTestHelper h, List<BlockPos> cells) { return cells.stream().noneMatch(cell -> is(h, cell, Blocks.DEEPSLATE_DIAMOND_ORE)); }

    /** He stands at the end of a tunnel of two cells west of the foot; returns that cell, whose south side is rock. */
    private static BlockPos atTunnelEnd(GameTestHelper h, CompanionEntity c) { return atTunnelEnd(h, c, TUNNEL); }

    private static BlockPos atTunnelEnd(GameTestHelper h, CompanionEntity c, int length) {
        carveMine(h, c, length);
        BlockPos end = c.mineSite().foot().relative(Direction.WEST, length);
        c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
        return end;
    }

    /** He stands at the foot of stairs dug only part of the way down, with rock enough under him; returns that cell. */
    private static BlockPos atHalfDown(GameTestHelper h, CompanionEntity c) {
        var entrance = h.absolutePos(new BlockPos(CompanionMineArena.CENTER, CompanionMineArena.GROUND + 1, CompanionMineArena.CENTER));
        var stairs = CompanionShaftPlan.stands(entrance, Direction.NORTH, CompanionMineArena.GROUND + 1 - HALF_DOWN);
        for (BlockPos stand : stairs) for (BlockPos cell : CompanionShaftPlan.column(stand)) set(h, cell, Blocks.AIR);
        c.mineSite().start(entrance, Direction.NORTH);
        for (BlockPos stand : stairs.subList(1, stairs.size())) c.mineSite().reached(stand);
        BlockPos foot = c.mineSite().foot();
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        return foot;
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

    /** A diamond in the end of the tunnel at the feet: the floor under it is that of the next step, so it stays and the tunnel goes on the same way. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theTunnelGoesOnAfterADiamondAtItsEnd(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos diamond = atTunnelEnd(h, c).west();
        ore(h, diamond);
        boolean[] started = {false};
        h.onEachTick(() -> h.assertTrue(is(h, diamond.below(), Blocks.DEEPSLATE), "He opened the floor of the next step | " + report(c)));
        h.succeedWhen(() -> {
            ordered(h, c, started);
            var tunnel = c.mineSite().tunnels().get(0);
            h.assertTrue(count(c, Items.DIAMOND) >= 1 && tunnel.direction() == Direction.WEST && tunnel.length() >= ON, "The tunnel has not gone on | " + report(c));
        });
    }

    /** On the stairs, a diamond in the wall with another straight behind it: the second shows only through the hole of the first. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aDiamondRightBehindTheTakenOneOnTheStairsIsTaken(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos foot = atHalfDown(h, c), first = foot.east(), second = first.east();
        ore(h, first, second);
        boolean[] started = {false};
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(taken(h, List.of(first, second)) && count(c, Items.DIAMOND) >= 2, "A diamond is left behind the first | " + report(c));
        });
    }

    /** «Стой» while a face is being dug, then the order again: that face is still his to open, and the diamond behind it is taken. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aStopWhileAFaceIsDugLosesNoneOfTheVein(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos first = atTunnelEnd(h, c).south(), face = first.above(), second = face.south();
        ore(h, first, second);
        // The other rock the second shows from: with bedrock there, the face above the first is the only way to it.
        set(h, first.south(), Blocks.BEDROCK);
        boolean[] started = {false};
        int[] digging = {0}, stopped = {0};
        h.onEachTick(() -> {
            if (stopped[0] > 0) {
                if (stopped[0]++ == WATCH / 2) start(h, c, ORDER);
            } else if (started[0] && is(h, first, Blocks.AIR) && ++digging[0] == MID_DIG) {
                h.assertTrue(is(h, face, Blocks.DEEPSLATE), "The face is open before the stop | " + report(c));
                c.stopGatheringForPlayer();
                stopped[0] = 1;
            }
        });
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(stopped[0] > WATCH / 2, "Not stopped and taken up yet | " + report(c));
            h.assertTrue(taken(h, List.of(first, second)) && count(c, Items.DIAMOND) >= 2, "The face left at the stop is lost | " + report(c));
        });
    }

    /** A line of diamonds has more rock round it than one vein is given: no more than that is opened. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = LONG_TIMEOUT)
    public static void noMoreRockThanTheCapIsOpenedForOneVein(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos end = atTunnelEnd(h, c);
        List<BlockPos> line = java.util.stream.IntStream.rangeClosed(1, LINE).mapToObj(end::south).toList();
        line.forEach(cell -> ore(h, cell));
        // The rock against the line, less the row the tunnel itself digs.
        List<BlockPos> round = line.stream().flatMap(cell -> java.util.Arrays.stream(Direction.values()).map(cell::relative)).distinct()
                .filter(cell -> !line.contains(cell) && cell.getZ() != end.getZ()).toList();
        boolean[] started = {false};
        int[] after = {0};
        h.onEachTick(() -> {
            long open = round.stream().filter(cell -> is(h, cell, Blocks.AIR)).count();
            h.assertTrue(open <= CAP, "Rock opened for one vein: " + open + " | " + report(c));
            if (open >= NEAR_CAP) after[0]++;
        });
        h.succeedWhen(() -> {
            if (!started[0]) h.assertTrue(c.onGround(), "He has not landed yet");
            if (!started[0]) { start(h, c, MOST); started[0] = true; }
            h.assertTrue(after[0] >= WATCH && c.mineSite().tunnels().get(0).length() >= FAR, "Still watching, rock open: " + round.stream().filter(cell -> is(h, cell, Blocks.AIR)).count() + ", diamonds: " + count(c, Items.DIAMOND) + " | " + report(c));
        });
    }

    /** No room in the bag for the rock of a face: he makes some and goes on with the vein. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aFullBagInTheVeinDoesNotDropItsFaces(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos end = atTunnelEnd(h, c);
        List<BlockPos> vein = vein(h, end);
        // The diamonds have a stack to go to; only the rock has no room.
        boolean diamonds = false;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            if (!c.getItem(slot).isEmpty()) continue;
            c.setItem(slot, new ItemStack(diamonds ? Items.WOODEN_SWORD : Items.DIAMOND));
            diamonds = true;
        }
        boolean[] started = {false};
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(taken(h, vein) && count(c, Items.DIAMOND) >= vein.size(), "Vein left with a full bag | " + report(c));
        });
    }

    /** A diamond in the wall at the foot of the stairs, before any tunnel is on the record: the floor of the first one stays and it goes that way. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theFirstTunnelGoesWhereADiamondAtTheFootWas(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        carveMine(h, c, 0);
        BlockPos foot = c.mineSite().foot(), diamond = foot.north();
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        ore(h, diamond);
        boolean[] started = {false};
        h.onEachTick(() -> h.assertTrue(is(h, diamond.below(), Blocks.DEEPSLATE), "He opened the floor of the first tunnel | " + report(c)));
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(count(c, Items.DIAMOND) >= 1 && c.mineSite().tunnels().stream().anyMatch(t -> t.direction() == Direction.NORTH && t.length() >= NORTH_ROOM),
                    "The tunnel has not gone that way | " + report(c));
        });
    }

    /** Two diamonds one under the other with bedrock round them: he takes both and never ends up two down in the hole. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aHoleOfTheVeinDoesNotTakeHimTwoDown(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        // Higher than the mine's tunnels: under them the arena has no two cells of rock before its bedrock.
        BlockPos foot = atHalfDown(h, c), end = foot.relative(Direction.WEST, TUNNEL), top = end.south();
        c.mineSite().openTunnel(Direction.WEST);
        for (int k = 1; k <= TUNNEL; k++) {
            for (BlockPos cell : List.of(foot.relative(Direction.WEST, k), foot.relative(Direction.WEST, k).above())) set(h, cell, Blocks.AIR);
            c.mineSite().extendTunnel();
        }
        c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
        for (BlockPos cell : List.of(top, top.below())) {
            for (Direction side : Direction.Plane.HORIZONTAL) if (!cell.relative(side).equals(end)) set(h, cell.relative(side), Blocks.BEDROCK);
        }
        ore(h, top, top.below());
        boolean[] started = {false};
        int[] after = {0};
        h.onEachTick(() -> {
            // In the hole itself: the stairs he goes on down by are another matter.
            h.assertTrue(!started[0] || c.blockPosition().getX() != top.getX() || c.blockPosition().getZ() != top.getZ() || c.getY() > end.getY() - 1.5, "He is two down in the hole | " + report(c));
            if (count(c, Items.DIAMOND) >= 2) after[0]++;
        });
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(after[0] >= WATCH * 3, "Still watching | " + report(c));
        });
    }

    /** A diamond a block of rock behind the one taken: no cell sees it through the hole of one block, so the rock over the hole is opened too. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aDiamondSeenAtTheBackOfAOneBlockHoleIsReached(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos end = atTunnelEnd(h, c), first = end.south(), second = end.south(3);
        ore(h, first, second);
        boolean[] started = {false};
        h.succeedWhen(() -> {
            ordered(h, c, started);
            h.assertTrue(taken(h, List.of(first, second)) && count(c, Items.DIAMOND) >= 2, "The diamond at the back of the hole is left | " + report(c));
        });
    }

    /** «Стой» in a vein far down a tunnel with the player beside him, then the order again: he takes it up where he stands, not from the foot of the stairs. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aStopFarDownATunnelKeepsTheVein(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos end = atTunnelEnd(h, c, LONG_TUNNEL);
        List<BlockPos> vein = vein(h, end);
        // The player is there with him: stopped, he follows and so stays by the vein.
        h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()).teleportTo(end.getX() + 1.5, end.getY(), end.getZ() + .5);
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
        });
    }
}
