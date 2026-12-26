package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A hatch in the floor on his way (ticket 191, point 14): the game calls the cell over any trapdoor safe, open or shut, and he walked over the
 * open one and fell in. The rock is bedrock, so no way of his is dug; the floor he walks on is at y 10, his feet at y 11.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHatchTests {
    private static final int FEET = 11, MIDDLE = 15;

    /** In the middle of an open floor, a shaft five deep under it: he walks to the player on its far side round the hole. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void goesRoundAnOpenHatchInTheFloor(GameTestHelper h) {
        rock(h);
        shaft(h, MIDDLE, true);
        comesWithoutFalling(h, 22, MIDDLE);
    }

    /**
     * A corridor a step higher ends over an open hatch and turns aside there: his route does not drop into it, but takes the loop down past it. Asked of
     * the route: at a run he is over a hole one block wide before he has fallen into it, and falls where he slows down over it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void noRouteDropsIntoAnOpenHatch(GameTestHelper h) {
        rock(h);
        box(h, 4, FEET, MIDDLE - 4, 26, FEET + 2, MIDDLE + 4, Blocks.BEDROCK);
        box(h, 5, FEET + 1, MIDDLE, 14, FEET + 2, MIDDLE, Blocks.AIR);
        box(h, 8, FEET, MIDDLE, 8, FEET, MIDDLE, Blocks.AIR);
        box(h, 15, FEET, MIDDLE - 1, 15, FEET + 2, MIDDLE, Blocks.AIR);
        box(h, 15, FEET, MIDDLE - 1, 24, FEET + 2, MIDDLE - 1, Blocks.AIR);
        box(h, 11, FEET + 1, MIDDLE, 11, FEET + 2, MIDDLE + 2, Blocks.AIR);
        box(h, 12, FEET, MIDDLE + 2, 24, FEET + 2, MIDDLE + 2, Blocks.AIR);
        box(h, 24, FEET, MIDDLE - 1, 24, FEET + 2, MIDDLE + 2, Blocks.AIR);
        shaft(h, 15, true);
        CompanionEntity c = spawn(h, new BlockPos(8, FEET, MIDDLE));
        BlockPos goal = h.absolutePos(new BlockPos(18, FEET, MIDDLE - 1)), hatch = h.absolutePos(new BlockPos(15, FEET, MIDDLE));
        // The search answers null while it is still going on: asked again every tick until it has an answer.
        h.succeedWhen(() -> {
            Path path = c.getNavigation().createPath(goal, 0);
            h.assertTrue(path != null && path.canReach(), "No route");
            for (int i = 0; i < path.getNodeCount(); i++) h.assertTrue(!path.getNodePos(i).equals(hatch), "The route drops into the open hatch");
        });
    }

    /** Two open hatches side by side across a corridor one block wide, the way round them a loop of the corridor. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void goesByTheLoopOfACorridorPastOpenHatches(GameTestHelper h) {
        rock(h);
        corridor(h);
        box(h, 12, FEET, MIDDLE - 2, 18, FEET + 2, MIDDLE - 2, Blocks.AIR);
        for (int x : new int[] {12, 18}) box(h, x, FEET, MIDDLE - 1, x, FEET + 2, MIDDLE - 1, Blocks.AIR);
        shaft(h, MIDDLE, true);
        shaft(h, MIDDLE + 1, true);
        comesWithoutFalling(h, 22, MIDDLE);
    }

    /** The same with hatches laid on the floor over the hole, as when a player sets one from above: open, they stand in the cell his feet would be in. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void goesByTheLoopOfACorridorPastOpenHatchesOnTheFloor(GameTestHelper h) {
        rock(h);
        corridor(h);
        box(h, 12, FEET, MIDDLE - 2, 18, FEET + 2, MIDDLE - 2, Blocks.AIR);
        for (int x : new int[] {12, 18}) box(h, x, FEET, MIDDLE - 1, x, FEET + 2, MIDDLE - 1, Blocks.AIR);
        for (int x : new int[] {MIDDLE, MIDDLE + 1}) {
            box(h, x, FEET - 6, MIDDLE, x, FEET - 1, MIDDLE, Blocks.AIR);
            hatch(h, x, FEET, true);
        }
        comesWithoutFalling(h, 22, MIDDLE);
    }

    /**
     * An open hatch with ground right under it is no hole, nor one laid on the floor over a ladder: with no other way he walks through the one that stands
     * on the floor, over the two sunk in it and past the ladder.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void walksPastAnOpenHatchWithGroundUnderIt(GameTestHelper h) {
        rock(h);
        corridor(h);
        hatch(h, MIDDLE - 3, FEET, true);
        hatch(h, MIDDLE, FEET - 1, true);
        hatch(h, MIDDLE + 1, FEET - 1, true);
        box(h, MIDDLE + 3, FEET - 6, MIDDLE, MIDDLE + 3, FEET - 1, MIDDLE, Blocks.LADDER);
        hatch(h, MIDDLE + 3, FEET, true);
        comes(h, 24, MIDDLE);
    }

    /** A shut hatch is a floor: with no other way he walks over it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void walksOverAShutHatch(GameTestHelper h) {
        rock(h);
        corridor(h);
        shaft(h, MIDDLE, false);
        comesWithoutFalling(h, 22, MIDDLE);
    }

    /** A flight one block wide under three open hatches sunk in the floor, to a cellar four deep: down it to the player, no step of it a hole. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void takesTheStairsDownUnderOpenHatches(GameTestHelper h) {
        stairsUnderHatches(h);
        comes(h, new BlockPos(8, FEET, MIDDLE), new BlockPos(22, FEET - 4, MIDDLE));
    }

    /** The same flight up out of the cellar. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void takesTheStairsUpUnderOpenHatches(GameTestHelper h) {
        stairsUnderHatches(h);
        comes(h, new BlockPos(22, FEET - 4, MIDDLE), new BlockPos(8, FEET, MIDDLE));
    }

    /** The flight under hatches whose plates stand across it, each at his chest or head: he does not go in, but takes the open flight four blocks aside (ticket 226). */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void takesTheOpenStairsNotTheOnesUnderPlatesAcross(GameTestHelper h) { besidePlatesAcross(h, Direction.EAST); }

    /** The same with each plate on the far edge of its cell. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void takesTheOpenStairsNotTheOnesUnderPlatesOnTheFarEdge(GameTestHelper h) { besidePlatesAcross(h, Direction.WEST); }

    private static void besidePlatesAcross(GameTestHelper h, Direction facing) {
        stairsUnderHatches(h);
        box(h, 18, FEET - 4, 10, 24, FEET - 2, 16, Blocks.AIR);
        for (int i = 0; i < 3; i++) {
            BlockPos hatch = new BlockPos(15 + i, FEET - 1, MIDDLE);
            h.setBlock(hatch, h.getBlockState(hatch).setValue(TrapDoorBlock.FACING, facing));
            box(h, 15 + i, FEET - 1 - i, 11, 15 + i, FEET - 1, 11, Blocks.AIR);
        }
        comes(h, new BlockPos(8, FEET, MIDDLE), new BlockPos(22, FEET - 4, MIDDLE));
    }

    /** A cellar as deep as he may fall, with no ladder: he drops into it through the open hatch, unhurt. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void dropsThroughAnOpenHatchIntoAShallowCellar(GameTestHelper h) {
        rock(h);
        box(h, 14, FEET - 3, 13, 22, FEET - 2, 17, Blocks.AIR);
        hatch(h, MIDDLE, FEET - 1, true);
        CompanionEntity c = comes(h, new BlockPos(8, FEET, MIDDLE), new BlockPos(20, FEET - 3, MIDDLE));
        h.onEachTick(() -> h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt by the fall: " + c.getHealth()));
    }

    /** An open hatch over the top of a ladder is a rung to the game: down to the player in the cellar, and up again to him when he has left it. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void climbsTheLadderDownAndUpThroughAnOpenHatch(GameTestHelper h) {
        rock(h);
        box(h, 14, FEET - 6, 13, 22, FEET - 4, 17, Blocks.AIR);
        box(h, MIDDLE, FEET - 6, 16, MIDDLE, FEET - 4, 16, Blocks.BEDROCK);
        box(h, MIDDLE, FEET - 6, MIDDLE, MIDDLE, FEET - 2, MIDDLE, Blocks.LADDER);
        hatch(h, MIDDLE, FEET - 1, true);
        CompanionEntity c = spawn(h, new BlockPos(8, FEET, MIDDLE));
        ServerPlayer player = player(h, c);
        put(h, player, new BlockPos(20, FEET - 6, MIDDLE));
        order(h, c);
        boolean[] down = {false};
        h.succeedWhen(() -> {
            arrived(h, c, player);
            if (!down[0]) {
                down[0] = true;
                put(h, player, new BlockPos(8, FEET, MIDDLE));
                order(h, c);
            }
            h.assertTrue(c.getY() > h.absolutePos(new BlockPos(0, FEET, 0)).getY() - .9, "Down the ladder, not up yet: at " + at(h, c));
        });
    }

    /** In a corridor one block wide with no way round, a pit no deeper than a safe fall under the open hatch is jumped like any other. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void jumpsOverAnOpenHatchWithAShallowPitUnderIt(GameTestHelper h) {
        rock(h);
        corridor(h);
        box(h, MIDDLE, FEET - 3, MIDDLE, MIDDLE, FEET - 2, MIDDLE, Blocks.AIR);
        hatch(h, MIDDLE, FEET - 1, true);
        comesWithoutFalling(h, 22, MIDDLE);
    }

    /** Steps down to the east from x 15, the middle one a whole block, the others stairs; each under an open hatch in the floor. */
    private static void stairsUnderHatches(GameTestHelper h) {
        rock(h);
        box(h, 18, FEET - 4, 14, 24, FEET - 2, 16, Blocks.AIR);
        for (int i = 0; i < 3; i++) {
            box(h, 15 + i, FEET - 1 - i, MIDDLE, 15 + i, FEET - 1, MIDDLE, Blocks.AIR);
            h.setBlock(new BlockPos(15 + i, FEET - 2 - i, MIDDLE), i == 1 ? Blocks.BEDROCK.defaultBlockState() : Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
            hatch(h, 15 + i, FEET - 1, true);
        }
    }

    /** From x 8 to the player, never lower than the floor. */
    private static void comesWithoutFalling(GameTestHelper h, int x, int z) {
        CompanionEntity c = comes(h, x, z);
        double floor = h.absolutePos(new BlockPos(0, FEET, 0)).getY();
        h.onEachTick(() -> h.assertTrue(c.getY() > floor - .9, "Fell into the hatch: at " + at(h, c)));
    }

    private static CompanionEntity comes(GameTestHelper h, int x, int z) { return comes(h, new BlockPos(8, FEET, MIDDLE), new BlockPos(x, FEET, z)); }

    private static CompanionEntity comes(GameTestHelper h, BlockPos from, BlockPos to) {
        CompanionEntity c = spawn(h, from);
        ServerPlayer player = player(h, c);
        put(h, player, to);
        order(h, c);
        h.succeedWhen(() -> arrived(h, c, player));
        return c;
    }

    private static void order(GameTestHelper h, CompanionEntity c) { h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted"); }

    private static void arrived(GameTestHelper h, CompanionEntity c, ServerPlayer player) {
        h.assertTrue(!c.isWorking() && c.didLastTaskSucceed() && c.distanceToSqr(player) <= 25 && Math.abs(c.getY() - player.getY()) < 1.5, "Not come: " + c.getLastTaskResult() + ", at " + at(h, c));
    }

    private static void rock(GameTestHelper h) {
        box(h, 0, 0, 0, 31, FEET - 1, 31, Blocks.BEDROCK);
        box(h, 0, FEET, 0, 31, 23, 31, Blocks.AIR);
    }

    /** One block wide from x 5 to x 25, closed at both ends, too high to climb out of. */
    private static void corridor(GameTestHelper h) {
        box(h, 4, FEET, MIDDLE - 4, 26, FEET + 2, MIDDLE + 4, Blocks.BEDROCK);
        box(h, 5, FEET, MIDDLE, 25, FEET + 2, MIDDLE, Blocks.AIR);
    }

    /** A hatch in the floor over a shaft five deep; shut, it is his floor. */
    private static void shaft(GameTestHelper h, int x, boolean open) {
        box(h, x, FEET - 6, MIDDLE, x, FEET - 2, MIDDLE, Blocks.AIR);
        hatch(h, x, FEET - 1, open);
    }

    /** The plate of the open one stands along his way, so it holds nobody up and shuts nobody out. */
    private static void hatch(GameTestHelper h, int x, int y, boolean open) {
        h.setBlock(new BlockPos(x, y, MIDDLE), Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
                .setValue(TrapDoorBlock.OPEN, open).setValue(TrapDoorBlock.FACING, Direction.NORTH));
    }

    private static CompanionEntity spawn(GameTestHelper h, BlockPos at) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        put(h, owner, at);
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        return c;
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    private static void put(GameTestHelper h, ServerPlayer player, BlockPos at) {
        BlockPos stand = h.absolutePos(at);
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
    }

    private static String at(GameTestHelper h, CompanionEntity c) { return h.relativePos(c.blockPosition()).toShortString(); }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
