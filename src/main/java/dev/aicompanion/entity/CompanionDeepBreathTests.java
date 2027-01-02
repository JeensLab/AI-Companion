package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What of ticket 456 shows only inside the package: when he starts for air, and how often a place for his return is looked for. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDeepBreathTests {
    private CompanionDeepBreathTests() { }

    /** Held at the bottom of eighteen blocks of water with two thirds of his air, he is already on his way up: a third would not do. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void eighteenBlocksDownHeStartsUpWithTwoThirdsOfHisAir(GameTestHelper h) {
        box(h, 8, 1, 8, 12, 19, 12, Blocks.STONE);
        box(h, 10, 2, 10, 10, 19, 10, Blocks.WATER);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, 2, 10);
        BlockPos bed = h.absolutePos(new BlockPos(10, 2, 10));
        h.onEachTick(() -> c.teleportTo(bed.getX() + .5, bed.getY(), bed.getZ() + .5));
        h.runAfterDelay(5, () -> c.setAirSupply(200));
        h.runAfterDelay(15, () -> {
            h.assertTrue(c.breath.active(), "Still below with air " + c.getAirSupply());
            h.succeed();
        });
    }

    /** With no place found, the cavern is not searched again every second while the player stays where he is. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aReturnWithNoPlaceIsNotLookedForEverySecond(GameTestHelper h) {
        box(h, 8, 1, 8, 12, 9, 12, Blocks.STONE);
        box(h, 9, 2, 9, 11, 8, 11, Blocks.WATER);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(new BlockPos(10, 2, 10));
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        h.runAfterDelay(5, () -> {
            h.assertTrue(CompanionArrival.back(player) == null, "A place in a sealed cavern full of water");
            box(h, 9, 7, 9, 11, 8, 11, Blocks.AIR);
        });
        h.runAfterDelay(25, () -> h.assertTrue(CompanionArrival.back(player) == null, "Looked again after a second"));
        h.runAfterDelay(120, () -> {
            h.assertTrue(CompanionArrival.back(player) != null, "Never looked again");
            h.succeed();
        });
    }

    /** In a waterfall over a drop the air beside him has nothing under it: the way ends on the ledge or up the water, not in the fall. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void airBesideAWaterfallOverADropIsNoWay(GameTestHelper h) {
        box(h, 10, 1, 10, 22, 1, 22, Blocks.STONE);
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) h.setBlock(new BlockPos(16, 15, 16).relative(side), Blocks.STONE);
        var falling = Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 8);
        for (int y = 2; y <= 14; y++) h.setBlock(new BlockPos(16, y, 16), falling);
        h.setBlock(new BlockPos(16, 15, 16), Blocks.WATER);
        h.setBlock(new BlockPos(17, 7, 16), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 8, 16);
        var way = c.breath.wayToAir();
        h.assertTrue(!way.isEmpty(), "No way at all");
        BlockPos end = h.relativePos(way.getLast());
        // relativePos is turned half round in x and z; the ledge is the one cell beside the fall with something under it.
        var below = h.getLevel().getBlockState(way.getLast().below());
        h.assertTrue(!below.isAir() || !h.getLevel().getFluidState(way.getLast()).isEmpty(), "The way ends in the air over the drop: " + end.toShortString());
        h.succeed();
    }

    /**
     * In a flooded passage with the air behind him nearer than the air ahead, but the air ahead on his route still within his breath:
     * he swims on, and does not turn back at the same spot for ever. With no route there he turns back.
     */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void withAirAheadWithinHisBreathHeSwimsOn(GameTestHelper h) {
        box(h, 5, 1, 14, 34, 7, 18, Blocks.STONE);
        box(h, 7, 2, 16, 32, 3, 16, Blocks.WATER);
        box(h, 7, 4, 16, 7, 5, 16, Blocks.AIR);
        box(h, 32, 4, 16, 32, 5, 16, Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 19, 2, 16);
        BlockPos at = h.absolutePos(new BlockPos(19, 2, 16));
        var nodes = new java.util.ArrayList<Node>();
        for (int x = 19; x <= 32; x++) nodes.add(node(h, x, 2));
        nodes.add(node(h, 32, 3));
        boolean[] route = {true};
        h.onEachTick(() -> {
            c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
            c.setAirSupply(150);
            if (route[0]) c.getNavigation().moveTo(new Path(nodes, nodes.getLast().asBlockPos(), true), 1.0);
            else c.getNavigation().stop();
        });
        h.runAfterDelay(60, () -> {
            h.assertTrue(!c.breath.active(), "Turned back with air ahead on his route");
            route[0] = false;
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(c.breath.active(), "With no route he stayed below");
            h.succeed();
        });
    }

    private static Node node(GameTestHelper h, int x, int y) {
        BlockPos p = h.absolutePos(new BlockPos(x, y, 16));
        return new Node(p.getX(), p.getY(), p.getZ());
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
