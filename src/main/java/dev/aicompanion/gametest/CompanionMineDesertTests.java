package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.gametest.CompanionDiamondGoalTests.Rig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.CENTER;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.GROUND;

/**
 * The diamond goal in a desert (ticket 191, point 21): his stairs go through soil and stone, not sand, sandstone or terracotta, and with none of
 * it within twelve blocks the goal stopped for good at once, with grass in sight. The kit is complete: no errand takes him off the sand first.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineDesertTests {
    /** The sand reaches this far from him on every side; past it the grass of the arena. */
    private static final int SAND = 14;
    private static final int FARTHER = 15, FAR_MINE = 100;
    /** A pad of sand so high over the arenas that no other ground is within the look for an entrance from it. */
    private static final int PAD_Y = 80, PAD = 5;
    /** A plateau of sand with sheer cliffs, within the height the look for an entrance reaches and past any fall or jump of his. */
    private static final int PLATEAU = 13, TOP = GROUND + 18;

    /** Sand all round him, grass fifteen blocks off: he walks to the grass and digs his stairs there. Under the open sky: with the arena's ceiling on, the look reads that for the ground. */
    @GameTest(template = "marathon_cave", timeoutTicks = 2400, skyAccess = true)
    public static void walksOffTheSandToDigTheMine(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        for (int x = CENTER - SAND; x <= CENTER + SAND; x++) for (int z = CENTER - SAND; z <= CENTER + SAND; z++)
            for (int y = GROUND - 3; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), y == GROUND ? Blocks.SAND : Blocks.SANDSTONE);
        CompanionDiamondGoalTests.start(h, r, 1);
        CompanionEntity c = r.c();
        h.onEachTick(() -> h.assertTrue(CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + CompanionDiamondGoalTests.report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(c.mineSite().exists(), "No mine begun | " + CompanionDiamondGoalTests.report(h, r));
            BlockPos entrance = CompanionDiamondGoalTests.rel(h, c.mineSite().entrance());
            h.assertTrue(Math.max(Math.abs(entrance.getX() - CENTER), Math.abs(entrance.getZ() - CENTER)) > SAND, "The entrance is on the sand: " + entrance.toShortString());
            h.assertTrue(c.mineSite().stands().size() >= 3, "No stairs dug yet | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(c.mineSite().restarts() == 0, "Not dug where he set out for: restarts " + c.mineSite().restarts());
        });
    }

    /** Grass at the foot of a cliff and grass on the plateau he stands on, as far off: he digs in the one he can walk to. */
    @GameTest(template = "marathon_cave", timeoutTicks = 1200, skyAccess = true)
    public static void picksTheGroundAtHisHeightNotUnderTheCliff(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        plateau(h);
        for (int x = CENTER + PLATEAU + 1; x <= CENTER + PLATEAU + 9; x++) for (int z = CENTER - PLATEAU; z <= CENTER + PLATEAU; z++)
            for (int y = GROUND + 1; y <= TOP; y++) h.setBlock(new BlockPos(x, y, z), y == TOP ? Blocks.GRASS_BLOCK : y > TOP - 3 ? Blocks.DIRT : Blocks.STONE);
        put(h, r, new BlockPos(CENTER, TOP + 1, CENTER));
        CompanionDiamondGoalTests.start(h, r, 1);
        CompanionEntity c = r.c();
        h.succeedWhen(() -> {
            h.assertTrue(c.mineSite().exists(), "No mine begun | " + CompanionDiamondGoalTests.report(h, r));
            BlockPos entrance = CompanionDiamondGoalTests.rel(h, c.mineSite().entrance());
            h.assertTrue(entrance.getY() == TOP + 1, "The entrance is under the cliff: " + entrance.toShortString());
            h.assertTrue(c.mineSite().stands().size() >= 3, "No stairs dug yet | " + CompanionDiamondGoalTests.report(h, r));
        });
    }

    /**
     * The only grass in sight is at the foot of the cliffs: he cannot get to it, and the goal stops and says where to lead him. Led to grass on the other
     * side and told to go on, he digs there, and does not go back to the spot he could not reach.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 4000, skyAccess = true)
    public static void digsWhereHeIsLedAfterAnEntranceOutOfReach(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        plateau(h);
        put(h, r, new BlockPos(CENTER, TOP + 1, CENTER));
        CompanionDiamondGoalTests.start(h, r, 1);
        CompanionEntity c = r.c();
        BlockPos led = new BlockPos(CENTER + PLATEAU + 6, GROUND + 1, CENTER);
        String[] reason = {null};
        h.succeedWhen(() -> {
            if (reason[0] == null) {
                h.assertTrue(CompanionDiamondGoalTests.state(h, r) == CompanionAgenda.State.BLOCKED, "The goal has not stopped | " + CompanionDiamondGoalTests.report(h, r));
                reason[0] = CompanionDiamondGoalTests.goal(h, r).reason();
                put(h, r, led);
                h.assertTrue(CompanionAgenda.resume(r.p(), c).success(), "The goal does not go on");
            }
            h.assertTrue(c.mineSite().exists() && c.mineSite().stands().size() >= 3, "No stairs dug yet | " + CompanionDiamondGoalTests.report(h, r));
            BlockPos entrance = CompanionDiamondGoalTests.rel(h, c.mineSite().entrance());
            h.assertTrue(entrance.distManhattan(led) <= PLATEAU, "He left the ground he was led to for " + entrance.toShortString());
            h.assertTrue(reason[0].contains("Отведи меня"), "He did not say what to do: " + reason[0]);
        });
    }

    /** Nearer, grass one block thick on terracotta, as a wooded badlands has it; farther, grass on earth and stone: he walks to the farther one. */
    @GameTest(template = "marathon_cave", timeoutTicks = 2400, skyAccess = true)
    public static void walksPastAThinCoatOfGrassOnTerracotta(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        for (int x = 1; x <= CENTER + FARTHER; x++) for (int z = 1; z < CompanionDiamondGoalTests.SIZE - 1; z++) {
            boolean coat = x >= CENTER - 20 && x <= CENTER - 15 && Math.abs(z - CENTER) <= 4;
            for (int y = GROUND - 6; y < GROUND; y++) h.setBlock(new BlockPos(x, y, z), coat ? Blocks.TERRACOTTA : Blocks.SANDSTONE);
            h.setBlock(new BlockPos(x, GROUND, z), coat ? Blocks.GRASS_BLOCK : Blocks.SAND);
        }
        CompanionDiamondGoalTests.start(h, r, 1);
        CompanionEntity c = r.c();
        h.succeedWhen(() -> {
            h.assertTrue(c.mineSite().exists(), "No mine begun | " + CompanionDiamondGoalTests.report(h, r));
            BlockPos entrance = CompanionDiamondGoalTests.rel(h, c.mineSite().entrance());
            h.assertTrue(entrance.getX() > CENTER + SAND, "The entrance is not on the deep ground: " + entrance.toShortString());
            h.assertTrue(c.mineSite().stands().size() >= 3, "No stairs dug yet | " + CompanionDiamondGoalTests.report(h, r));
        });
    }

    /** A mine of an earlier day a hundred blocks off and grass fifteen blocks off: he digs on the grass, he does not walk off to the old mine. */
    @GameTest(template = "marathon_cave", timeoutTicks = 2400, skyAccess = true)
    public static void prefersTheGroundNearbyToAnOldMineFarOff(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        sand(h, SAND);
        oldMine(h, r);
        CompanionDiamondGoalTests.start(h, r, 1);
        CompanionEntity c = r.c();
        h.onEachTick(() -> h.assertTrue(CompanionDiamondGoalTests.rel(h, c.blockPosition()).getX() <= CENTER + SAND + 4, "He set out for the old mine | " + CompanionDiamondGoalTests.report(h, r)));
        h.succeedWhen(() -> {
            BlockPos entrance = CompanionDiamondGoalTests.rel(h, c.mineSite().entrance());
            h.assertTrue(entrance.getX() < CENTER + SAND + 4, "He keeps to the old mine | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(c.mineSite().stands().size() >= 3, "No stairs dug yet | " + CompanionDiamondGoalTests.report(h, r));
        });
    }

    /** With no ground for a stair anywhere round him the old mine is still where he goes, and its record stays. */
    @GameTest(template = "marathon_cave", timeoutTicks = 1200, skyAccess = true)
    public static void goesToTheOldMineWhenAllRoundIsSand(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        sand(h, CompanionDiamondGoalTests.SIZE);
        BlockPos old = oldMine(h, r);
        CompanionDiamondGoalTests.start(h, r, 1);
        CompanionEntity c = r.c();
        h.succeedWhen(() -> {
            h.assertTrue(c.mineSite().exists() && c.mineSite().entrance().equals(old), "The old mine is given up | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(CompanionDiamondGoalTests.rel(h, c.blockPosition()).getX() > CENTER + 15, "He does not set out for the old mine | " + CompanionDiamondGoalTests.report(h, r));
        });
    }

    /**
     * A stop that came again sends him up his stairs, and they come out on sandstone: he looks farther for ground and begins anew there,
     * instead of saying there is no way up and going down the same stairs.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 2400, skyAccess = true)
    public static void looksFartherAfterClimbingOutOntoSand(GameTestHelper h) {
        CompanionEntity c = sentUpOntoSand(h, SAND);
        h.succeedWhen(() -> {
            BlockPos entrance = CompanionDiamondGoalTests.rel(h, c.mineSite().entrance());
            h.assertTrue(Math.max(Math.abs(entrance.getX() - CENTER), Math.abs(entrance.getZ() - CENTER)) > SAND,
                    "No mine off the sand: " + c.getLastTaskResult() + " | at " + CompanionDiamondGoalTests.rel(h, c.blockPosition()).toShortString());
            h.assertTrue(c.mineSite().stands().size() >= 3, "No stairs dug yet | " + c.getLastTaskResult());
        });
    }

    /** The same with sand all round: he asks to be led to good ground, and the stairs that led him here are not what he goes on with there. */
    @GameTest(template = "marathon_cave", timeoutTicks = 1200, skyAccess = true)
    public static void withNoGroundAfterTheClimbTheOldStairsAreForgotten(GameTestHelper h) {
        CompanionEntity c = sentUpOntoSand(h, CompanionDiamondGoalTests.SIZE);
        h.succeedWhen(() -> {
            h.assertTrue(c.getLastTaskResult().contains("Отведи меня туда"), "He does not ask to be led | " + c.getLastTaskResult());
            h.assertTrue(!c.mineSite().exists(), "The stairs that led him onto the sand are still his mine");
        });
    }

    /** Five steps down his own stairs with the same stop three times over, and sandstone this far round their top: his order for diamonds begins with the climb. */
    private static CompanionEntity sentUpOntoSand(GameTestHelper h, int reach) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        sand(h, reach);
        CompanionEntity c = r.c();
        CompanionMineSite site = c.mineSite();
        site.start(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), absolute(h, Direction.NORTH));
        BlockPos stand = new BlockPos(CENTER, GROUND + 1, CENTER);
        for (int step = 1; step <= 7; step++) {
            stand = stand.offset(0, step <= 5 ? -1 : 0, -1);
            for (int up = 0; up < 3; up++) h.setBlock(stand.above(up), Blocks.AIR);
            if (step <= 5) site.reached(h.absolutePos(stand));
        }
        BlockPos at = h.absolutePos(stand);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        for (int i = 0; i < 3; i++) site.stopped(at, 1);
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "The order was not accepted: " + c.getLastTaskResult());
        return c;
    }

    /** Sandstone, which holds over an open cell, for the top of the ground this far from the middle of the arena. */
    private static void sand(GameTestHelper h, int reach) {
        for (int x = Math.max(1, CENTER - reach); x <= Math.min(CompanionDiamondGoalTests.SIZE - 2, CENTER + reach); x++)
            for (int z = Math.max(1, CENTER - reach); z <= Math.min(CompanionDiamondGoalTests.SIZE - 2, CENTER + reach); z++)
                for (int y = GROUND - 3; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.SANDSTONE);
    }

    /** A mine with three steps dug, {@link #FAR_MINE} blocks off. */
    private static BlockPos oldMine(GameTestHelper h, Rig r) {
        BlockPos entrance = new BlockPos(CENTER + FAR_MINE, GROUND + 1, CENTER);
        CompanionMineSite site = r.c().mineSite();
        site.start(h.absolutePos(entrance), absolute(h, Direction.EAST));
        for (int step = 1; step <= 3; step++) site.reached(h.absolutePos(entrance.offset(step, -step, 0)));
        return h.absolutePos(entrance);
    }

    /** A direction of the arena in the world: a test may stand rotated. */
    private static Direction absolute(GameTestHelper h, Direction side) {
        BlockPos d = h.absolutePos(BlockPos.ZERO.relative(side)).subtract(h.absolutePos(BlockPos.ZERO));
        return Direction.getNearest(d.getX(), 0, d.getZ());
    }

    private static void plateau(GameTestHelper h) {
        for (int x = CENTER - PLATEAU; x <= CENTER + PLATEAU; x++) for (int z = CENTER - PLATEAU; z <= CENTER + PLATEAU; z++)
            for (int y = GROUND + 1; y <= TOP; y++) h.setBlock(new BlockPos(x, y, z), y == TOP ? Blocks.SAND : Blocks.SANDSTONE);
    }

    private static void put(GameTestHelper h, Rig r, BlockPos to) {
        BlockPos at = h.absolutePos(to);
        r.c().teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        r.p().teleportTo(at.getX() + .5, at.getY(), at.getZ() + 2.5);
    }

    /** Nothing but sand as far as he looks: the goal stops and says what ground he needs, so the player can lead him to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void saysWhatGroundHeNeedsWhereAllIsSand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int x = CENTER - PAD; x <= CENTER + PAD; x++) for (int z = CENTER - PAD; z <= CENTER + PAD; z++) {
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(x, PAD_Y - 2, z)), Blocks.SANDSTONE.defaultBlockState());
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(x, PAD_Y - 1, z)), Blocks.SAND.defaultBlockState());
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, PAD_Y, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        ItemStack[] bag = CompanionDiamondGoalTests.supplies(32, 4);
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        Rig r = CompanionDiamondGoalTests.bind(h, c, 2);
        CompanionDiamondGoalTests.start(h, r, 1);
        h.succeedWhen(() -> {
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) == CompanionAgenda.State.BLOCKED, "The goal has not stopped | " + CompanionDiamondGoalTests.report(h, r));
            String reason = CompanionDiamondGoalTests.goal(h, r).reason();
            h.assertTrue(reason.contains("не песок") && reason.contains("Отведи меня"), "He does not say what ground he needs: " + reason);
        });
    }
}
