package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What the route searches cost the server tick, counted in the cells they expand (the time is the machine's): a search goes on where it was
 * while what it is asked for moves a step, and an answer is kept while nothing it was made from has changed.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSearchCostTests {
    /** The way round the wall is some 180 blocks: the search for it takes about ten ticks, the player's step four. */
    private static final int FOUND_WITHIN = 60;

    /** The player walks on behind a long wall: the way round it is found and walked while he walks, not once he stands. */
    @GameTest(template = "marathon_far", batch = "longwall", timeoutTicks = 200)
    public static void theWayRoundALongWallIsFoundWhileThePlayerWalksBehindIt(GameTestHelper h) {
        box(h, 39, 0, 0, 72, 14, 171, Blocks.AIR);
        box(h, 39, 1, 0, 39, 14, 122, Blocks.BARRIER);
        box(h, 61, 1, 0, 61, 14, 122, Blocks.BARRIER);
        box(h, 40, 1, 0, 60, 14, 0, Blocks.BARRIER);
        box(h, 40, 1, 121, 60, 14, 121, Blocks.BARRIER);
        box(h, 40, 1, 1, 60, 2, 120, Blocks.STONE);
        box(h, 50, 3, 1, 50, 6, 110, Blocks.OAK_PLANKS);
        CompanionEntity c = spawn(h, 51, 3, 25);
        c.setSearchRadius(64);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t % 4 == 0) { BlockPos at = h.absolutePos(new BlockPos(42, 3, 22 + t / 4)); player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5); }
            if (t == 0) c.setFollowing(true);
            var way = c.getNavigation().getPath();
            if (way != null && way.canReach() && way.getNodeCount() > 100) { h.succeed(); return; }
            h.assertTrue(t <= FOUND_WITHIN, "No whole way round the wall after " + t + " ticks of the player's walk, cells searched " + CompanionNavigation.meterOf(c).nodes());
        });
    }

    /** The player comes to his side of the wall while the way round it is still searched for: met there, that way is not set out on. */
    @GameTest(template = "marathon_far", batch = "longwall", timeoutTicks = 300)
    public static void thePlayerComingThroughTheWallDuringTheSearchIsNotWalkedRoundTo(GameTestHelper h) { throughTheWall(h, 12); }

    /** The player comes to his side while he walks the way round: he turns back to him, not on to its end by the place the player left. */
    @GameTest(template = "marathon_far", batch = "longwall", timeoutTicks = 300)
    public static void thePlayerComingThroughTheWallTurnsHimBackFromTheWayRound(GameTestHelper h) { throughTheWall(h, 50); }

    /** The one way round the wall leads away from the player: at tick {@code crosses} he comes through it. */
    private static void throughTheWall(GameTestHelper h, int crosses) {
        CompanionEntity c = byTheWall(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        double[] apart = {0};
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t <= crosses && t % 4 == 0 || t == crosses) stand(h, player, t < crosses ? 48 : 52, 3, 12 + (t < crosses ? t / 4 % 2 : 0));
            if (t == 0) c.setFollowing(true);
            if (t < crosses) return;
            if (t == crosses) {
                h.assertTrue(onTheWayRound(c) == crosses > 20, (crosses > 20 ? "Not on the way round yet" : "On the way round already") + ": nothing is shown");
                apart[0] = c.distanceTo(player);
            }
            if (c.distanceTo(player) < 5) { h.succeed(); return; }
            h.assertTrue(c.distanceTo(player) < apart[0] + 12, "He walks away from the player on his side: " + c.distanceTo(player) + " blocks, " + apart[0] + " when he came, " + (t - crosses) + " ticks ago");
            h.assertTrue(t < crosses + 200, "Not by the player " + (t - crosses) + " ticks after he came to his side: " + c.distanceTo(player) + " blocks");
        });
    }

    /** The player behind the wall comes up to it and steps off again while he walks the way round: the cells on this side of it are not where the player is. */
    @GameTest(template = "marathon_far", batch = "longwall", timeoutTicks = 300)
    public static void thePlayerTouchingTheWallFromBehindDoesNotTurnHimBack(GameTestHelper h) {
        CompanionEntity c = byTheWall(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        int[] round = {-1};
        double[] z = {0, 0};
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t % 4 == 0) stand(h, player, round[0] >= 0 && t / 4 % 4 < 2 ? 49 : 48, 3, 12 + t / 4 % 2);
            if (t == 0) c.setFollowing(true);
            if (round[0] < 0) {
                if (onTheWayRound(c)) { round[0] = t; z[0] = z[1] = c.getZ(); }
                else h.assertTrue(t <= FOUND_WITHIN, "Not on the way round after " + t + " ticks: nothing is shown");
                return;
            }
            z[1] = Math.max(z[1], c.getZ());
            h.assertTrue(c.getZ() > z[1] - 2, "He turns back from the way round " + (t - round[0]) + " ticks after he set out: " + (z[1] - c.getZ()) + " blocks back");
            if (t < round[0] + 150) return;
            h.assertTrue(z[1] - z[0] > 20, "He does not walk the way round: " + (z[1] - z[0]) + " blocks in 150 ticks");
            h.succeed();
        });
    }

    /** Oleg on one side of a wall 110 blocks long, a passage between its far end and the barriers. */
    private static CompanionEntity byTheWall(GameTestHelper h) {
        box(h, 39, 0, 0, 72, 14, 122, Blocks.AIR);
        box(h, 39, 1, 0, 39, 14, 122, Blocks.BARRIER);
        box(h, 61, 1, 0, 61, 14, 122, Blocks.BARRIER);
        box(h, 40, 1, 0, 60, 14, 0, Blocks.BARRIER);
        box(h, 40, 1, 121, 60, 14, 121, Blocks.BARRIER);
        box(h, 40, 1, 1, 60, 2, 120, Blocks.STONE);
        box(h, 50, 3, 1, 50, 6, 110, Blocks.OAK_PLANKS);
        CompanionEntity c = spawn(h, 55, 3, 32);
        c.setSearchRadius(64);
        return c;
    }

    private static boolean onTheWayRound(CompanionEntity c) {
        var way = c.getNavigation().getPath();
        return way != null && way.canReach() && way.getNodeCount() > 100;
    }

    /** The player paces on a rock no way leads up to, then steps down from it: seen within a second, not once the searches for the rock have ended. */
    @GameTest(template = "marathon_far", timeoutTicks = 200)
    public static void thePlayerSteppingDownFromWhereNoWayLeadsIsSeenWithinASecond(GameTestHelper h) {
        box(h, 0, 0, 0, 111, 0, 119, Blocks.BEDROCK);
        box(h, 0, 1, 0, 111, 1, 119, Blocks.STONE);
        box(h, 66, 2, 58, 70, 7, 62, Blocks.STONE);
        CompanionEntity c = spawn(h, 56, 2, 60);
        c.setSearchRadius(64);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        int down = 14;
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t < down && t % 4 == 0) stand(h, player, 68 + t / 4 % 2, 8, 60);
            if (t == down) stand(h, player, 72, 2, 60);
            if (t == 0) c.setFollowing(true);
            var way = c.getNavigation().getPath();
            boolean whole = way != null && !way.isDone() && way.canReach() && way.getEndNode() != null && way.getEndNode().asBlockPos().distSqr(player.blockPosition()) <= 9;
            if (t < down) { h.assertTrue(!whole, "A way up the rock"); return; }
            if (whole) { h.succeed(); return; }
            h.assertTrue(t <= down + 25, "No whole way to the player " + (t - down) + " ticks after he stepped down, " + c.distanceTo(player) + " blocks off, cells searched " + CompanionNavigation.meterOf(c).nodes());
        });
    }

    /** The player steps about beside him on flat ground, where they are most of the time: ten seconds of it cost next to nothing. */
    @GameTest(template = "marathon_far", timeoutTicks = 300)
    public static void besideAPlayerPacingOnFlatGroundNextToNothingIsSearched(GameTestHelper h) {
        CompanionEntity c = besideThePacing(h, false);
        long[] before = {0};
        h.runAtTickTime(10, () -> before[0] = CompanionNavigation.meterOf(c).nodes());
        h.runAtTickTime(210, () -> {
            long cells = CompanionNavigation.meterOf(c).nodes() - before[0];
            h.assertTrue(cells < 300, "Cells searched in ten seconds beside him: " + cells);
            h.succeed();
        });
    }

    /** The same over a cave: a stroll to a cell down there, which no way leads to, is given up after a look, not after a tick's whole share of 1500 cells. */
    @GameTest(template = "marathon_far", timeoutTicks = 600)
    public static void aStrollIntoTheCaveUnderHisFeetIsNotSearchedForAWholeTick(GameTestHelper h) {
        CompanionEntity c = besideThePacing(h, true);
        h.onEachTick(() -> {
            var nav = (CompanionNavigation) c.getNavigation();
            if (h.getTick() < 10) return;
            if (h.getTick() == 10) nav.resetMaxTick();
            // By itself a stroll comes once in some six seconds; four cells in five picked for one are in the cave.
            for (var goal : c.goalSelector.getAvailableGoals()) if (goal.getGoal() instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal stroll) stroll.trigger();
            h.assertTrue(nav.maxTickCells() <= 300, "Cells searched in one tick beside him: " + nav.maxTickCells());
            // A way on the open ground beside him takes a dozen or two: so many were for a cell of the cave.
            if (nav.maxTickCells() >= 200) h.succeed();
        });
    }

    /** He stands on wide flat ground, the player five to seven blocks off steps into another cell every five ticks; {@code cave}: the ground is hollow. */
    private static CompanionEntity besideThePacing(GameTestHelper h, boolean cave) {
        box(h, 0, 0, 0, 60, 0, 60, Blocks.BEDROCK);
        box(h, 0, 1, 0, 60, 5, 60, Blocks.STONE);
        if (cave) box(h, 0, 3, 0, 60, 4, 60, Blocks.AIR);
        CompanionEntity c = spawn(h, 30, 6, 30);
        c.setSearchRadius(64);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setFollowing(true);
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t >= 0 && t % 5 == 0) stand(h, player, 35 + t / 5 % 3, 6, 30 + t / 15 % 2);
        });
        return c;
    }

    /** The stairs down are planned in a tick whose cells are spent: one start is asked and the rest wait; the plan of the next tick is the same as ever. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void noStairIsPlannedOnceTheTicksCellsAreSpent(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 5; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y < 3 ? Blocks.STONE : Blocks.DIRT);
        BlockPos sealed = sealed(h, 25, 6, 25);
        CompanionEntity c = spawn(h, 16, 6, 16);
        CompanionQuarry.Plan[] free = {null};
        h.runAtTickTime(20, () -> { free[0] = CompanionQuarry.find(c, 8); h.assertTrue(free[0] != null, "No stairs on open ground"); });
        h.runAtTickTime(30, () -> {
            var nav = (CompanionNavigation) c.getNavigation();
            for (int more = 1; !nav.overBudget(); more++) nav.search(Set.of(sealed), 1, nav.followRange(1) - more);
            int busy = c.work.route.busyAnswers();
            h.assertTrue(CompanionQuarry.find(c, 8) == null, "Planned with no cell to search a way by");
            busy = c.work.route.busyAnswers() - busy;
            h.assertTrue(busy == 1, "Starts asked for nothing: " + busy);
        });
        h.runAtTickTime(40, () -> {
            var again = CompanionQuarry.find(c, 8);
            h.assertTrue(again != null && again.start().equals(free[0].start()) && again.cells().equals(free[0].cells()), "Another plan after the busy tick: " + again);
            h.succeed();
        });
    }

    /** A tree on a rock no way leads up to, a cow walking about under it, through the cells he would chop from: the answer comes as if there were none. */
    @GameTest(template = "marathon_far", timeoutTicks = 200)
    public static void aCowAmongTheCellsATreeIsChoppedFromDoesNotHoldTheChoice(GameTestHelper h) {
        box(h, 0, 0, 0, 50, 17, 50, Blocks.AIR);
        box(h, 0, 1, 0, 50, 1, 50, Blocks.STONE);
        for (int[] side : new int[][]{{0, 0, 50, 0}, {0, 50, 50, 50}, {0, 0, 0, 50}, {50, 0, 50, 50}}) box(h, side[0], 2, side[1], side[2], 7, side[3], Blocks.BARRIER);
        box(h, 30, 2, 20, 39, 7, 29, Blocks.STONE);
        box(h, 34, 8, 24, 34, 13, 24, Blocks.OAK_LOG);
        CompanionEntity c = spawn(h, 6, 2, 24);
        c.setSearchRadius(16);
        List<BlockPos> logs = new ArrayList<>();
        for (int y = 8; y <= 13; y++) logs.add(h.absolutePos(new BlockPos(34, y, 24)));
        Cow cow = h.spawn(EntityType.COW, new BlockPos(33, 8, 24));
        cow.setNoAi(true); cow.setNoGravity(true);
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 20;
            if (t < 0) return;
            BlockPos at = h.absolutePos(new BlockPos(32 + t % 5, 8, 22 + t / 5 % 2));
            cow.setPos(at.getX() + .5, at.getY(), at.getZ() + .5);
            var reach = c.work.route.nearest(logs, new CompanionRoute.Need(4, true, false, false));
            h.assertTrue(!reach.found(), "A way up the rock");
            if (!reach.busy()) { h.assertTrue(t > 0, "Answered in one tick: nothing is shown"); h.succeed(); return; }
            h.assertTrue(t <= 20, "No answer in " + t + " ticks, cells searched " + CompanionNavigation.meterOf(c).nodes());
        });
    }

    /** A herd in a pen beside him steps about, the one cow a way leads to is far round a wall: chosen as soon as from a herd that stands (three ticks of search). */
    @GameTest(template = "marathon_far", timeoutTicks = 300)
    public static void aHerdThatStepsAboutDoesNotHoldTheChoiceOfTheCow(GameTestHelper h) {
        box(h, 0, 0, 0, 60, 8, 62, Blocks.AIR);
        box(h, 0, 1, 0, 60, 1, 62, Blocks.STONE);
        for (int[] side : new int[][]{{0, 0, 60, 0}, {0, 62, 60, 62}, {0, 0, 0, 62}, {60, 0, 60, 62}}) box(h, side[0], 2, side[1], side[2], 4, side[3], Blocks.BARRIER);
        box(h, 25, 2, 0, 25, 5, 57, Blocks.OAK_PLANKS);
        box(h, 12, 2, 26, 19, 2, 34, Blocks.OAK_FENCE);
        box(h, 13, 2, 27, 18, 2, 33, Blocks.AIR);
        List<Cow> herd = new ArrayList<>();
        for (int i = 0; i < 12; i++) { Cow cow = h.spawn(EntityType.COW, new BlockPos(14 + i % 4, 2, 28 + i / 4 * 2)); cow.setNoAi(true); herd.add(cow); }
        Cow far = h.spawn(EntityType.COW, new BlockPos(35, 2, 30));
        far.setNoAi(true);
        CompanionEntity c = spawn(h, 9, 2, 30);
        c.setSearchRadius(64);
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 20;
            if (t < 0) return;
            Cow steps = herd.get(t % herd.size());
            steps.setPos(steps.getX(), steps.getY(), steps.getZ() + (t / herd.size() % 2 == 0 ? 1 : -1));
            if (t == 0) h.assertTrue(CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "hunt_animals", "minecraft:cow", 1).success(), "Hunt not accepted");
            if (far.getUUID().equals(c.work.gameTarget)) { h.succeed(); return; }
            h.assertTrue(t <= 7, "No cow chosen in " + t + " ticks, target " + c.work.gameTarget + ", cells searched " + CompanionNavigation.meterOf(c).nodes());
        });
    }

    /** Somebody out of reach paces to and fro on wide ground: looked for once a second, not at each step (a whole search is some six thousand cells). */
    @GameTest(template = "marathon_far", timeoutTicks = 200)
    public static void aGoalPacingOutOfReachIsNotSearchedForAtEachStep(GameTestHelper h) {
        box(h, 0, 0, 0, 111, 0, 119, Blocks.BEDROCK);
        box(h, 0, 1, 0, 111, 1, 119, Blocks.STONE);
        CompanionEntity c = spawn(h, 56, 2, 60);
        c.setSearchRadius(64);
        long[] before = {-1};
        int[] stood = {0};
        h.onEachTick(() -> {
            if (before[0] < 0) {
                if (!c.onGround()) return;
                c.setNoAi(true); c.gatheringDirt = true; before[0] = CompanionNavigation.meterOf(c).nodes();
            }
            c.movementIntent(h.absolutePos(new BlockPos(61 + stood[0] / 6 % 4, 8, 60 + stood[0] / 24 % 3)));
            c.recovery.observe();
            if (++stood[0] < 64) return;
            long cells = CompanionNavigation.meterOf(c).nodes() - before[0];
            h.assertTrue(cells > 0 && cells <= 4 * CompanionSearch.BUDGET, "Cells searched in three seconds: " + cells + ", the rescue due: " + c.recovery.canStart());
            h.assertTrue(c.recovery.canStart(), "The rescue is not due after three seconds with no way");
            h.succeed();
        });
    }

    /** His own deeds on, he digs below his workplace: that a block may go is looked into once while he swings at it, and anew when a block near him changes. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void theWayBackIsLookedForOnceWhileHeSwingsAtABlock(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, 6, 31, Blocks.STONE);
        // A pit three deep, a stair up its west side.
        box(h, 14, 4, 16, 18, 6, 16, Blocks.AIR);
        h.setBlock(new BlockPos(15, 4, 16), Blocks.STONE);
        box(h, 14, 4, 16, 14, 5, 16, Blocks.STONE);
        CompanionEntity c = spawn(h, 10, 7, 16);
        BlockPos swung = h.absolutePos(new BlockPos(19, 5, 16));
        h.runAtTickTime(10, () -> c.autonomy().setEnabled(true));
        h.runAtTickTime(20, () -> { BlockPos at = h.absolutePos(new BlockPos(17, 4, 16)); c.setPos(at.getX() + .5, at.getY(), at.getZ() + .5); });
        h.runAtTickTime(30, () -> {
            h.assertTrue(c.autonomy().protectsReturn() && CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung), "The block may not go with the stair whole");
            var kept = c.autonomy().returnKept;
            h.assertTrue(CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung) && c.autonomy().returnKept == kept, "The way back is looked for again at the next swing");
            h.setBlock(new BlockPos(15, 4, 16), Blocks.AIR);
            h.assertTrue(!CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung) || c.autonomy().returnKept != kept, "The stair is gone and the old answer stands");
            c.autonomy().setEnabled(false);
            h.succeed();
        });
    }

    /** A player's order for an ore, his own deeds off, he below the step he came down from: that climb is looked for once while he swings, too. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void theClimbBackFromAnOreIsLookedForOnceWhileHeSwings(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, 6, 31, Blocks.STONE);
        box(h, 14, 4, 16, 18, 6, 16, Blocks.AIR);
        h.setBlock(new BlockPos(15, 4, 16), Blocks.STONE);
        box(h, 14, 4, 16, 14, 5, 16, Blocks.STONE);
        CompanionEntity c = spawn(h, 10, 7, 16);
        BlockPos swung = h.absolutePos(new BlockPos(19, 5, 16)), exit = h.absolutePos(new BlockPos(13, 7, 16));
        h.runAtTickTime(20, () -> { BlockPos at = h.absolutePos(new BlockPos(17, 4, 16)); c.setPos(at.getX() + .5, at.getY(), at.getZ() + .5); });
        h.runAtTickTime(30, () -> {
            h.assertTrue(!c.autonomy().protectsReturn() && CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung, exit), "The block may not go with the stair whole");
            var kept = c.autonomy().returnKept;
            h.assertTrue(kept != null && CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung, exit) && c.autonomy().returnKept == kept, "The climb is looked for again at the next swing");
        });
        // The stair goes without a word to the navigation, as water would take it: the answer still stands, and the blow itself looks anew.
        // Asked for in this very tick: a block that a scene beside this one changes between two ticks takes the answer away too.
        h.runAtTickTime(35, () -> {
            h.assertTrue(CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung, exit), "The way back is lost with the stair whole");
            h.getLevel().setBlock(h.absolutePos(new BlockPos(15, 4, 16)), Blocks.AIR.defaultBlockState(), 0);
            h.assertTrue(CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung, exit), "The scene is wrong: the answer is not held");
            c.work.oreExit = exit;
            h.assertTrue(!c.work.oreMining.harvestOreCell(h.getLevel(), swung) && h.getLevel().getBlockState(swung).is(Blocks.STONE), "The blow took the block by the old answer");
            c.work.oreExit = null;
        });
        // Past the second the old answer is gone too.
        h.runAtTickTime(60, () -> {
            h.assertTrue(!CompanionMiningNavigation.keepsReturnWhileSwinging(c, swung, exit), "The stair is gone and the old answer stands");
            h.succeed();
        });
    }

    /**
     * Twice the same goal in a sealed room, asked for every second. A block that comes and goes far from where he can walk costs no search;
     * the room opened, the next answer is a way into it.
     */
    @GameTest(template = "marathon_far", timeoutTicks = 700)
    public static void aBlockChangedFarFromWhereHeCanWalkCostsNoSearch(GameTestHelper h) {
        box(h, 0, 0, 0, 20, 8, 20, Blocks.AIR);
        box(h, 0, 1, 0, 20, 1, 20, Blocks.STONE);
        for (int[] side : new int[][]{{0, 0, 20, 0}, {0, 20, 20, 20}, {0, 0, 0, 20}, {20, 0, 20, 20}}) box(h, side[0], 2, side[1], side[2], 7, side[3], Blocks.BARRIER);
        BlockPos goal = sealed(h, 11, 2, 11);
        CompanionEntity c = spawn(h, 5, 2, 5);
        c.setSearchRadius(16);
        long[] cells = new long[3];
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 20;
            if (t < 0) return;
            if (t % 200 == 0 && t / 200 < 3) cells[t / 200] = CompanionNavigation.meterOf(c).nodes();
            if (t < 400) {
                if (t >= 200 && t % 5 == 0) h.setBlock(new BlockPos(10, 4, 60), t % 10 == 0 ? Blocks.STONE : Blocks.AIR);
                if (t % 20 == 0) h.assertTrue(!c.work.route.cells(Set.of(goal), 1).found(), "A way into the sealed room");
                return;
            }
            if (t == 400) {
                long still = cells[1] - cells[0], changing = cells[2] - cells[1];
                h.assertTrue(still > 0 && changing <= still, "Cells searched with a block changing far off: " + changing + ", with none: " + still);
                box(h, 11, 2, 13, 11, 3, 13, Blocks.AIR);
            }
            if (c.work.route.cells(Set.of(goal), 1).found()) { h.succeed(); return; }
            h.assertTrue(t <= 402, "The opened room is not seen");
        });
    }

    /** A goal nobody gets to on open ground: the wider search would go over the same cells as the one before it, and is not made. */
    @GameTest(template = "marathon_far", batch = "outofreach", timeoutTicks = 200)
    public static void aGoalOutOfReachOnOpenGroundIsSearchedForOnce(GameTestHelper h) {
        box(h, 0, 0, 0, 111, 0, 119, Blocks.BEDROCK);
        box(h, 0, 1, 0, 111, 1, 119, Blocks.STONE);
        BlockPos goal = sealed(h, 66, 2, 58);
        CompanionEntity c = spawn(h, 56, 2, 60);
        c.setSearchRadius(64);
        h.onEachTick(() -> {
            if (h.getTick() < 20) return;
            var reach = c.work.route.cells(Set.of(goal), 1);
            if (reach.busy()) return;
            long cells = CompanionNavigation.meterOf(c).nodes();
            h.assertTrue(!reach.found() && cells >= CompanionSearch.BUDGET, "Not searched for: " + reach.reason() + ", cells " + cells);
            h.assertTrue(cells <= CompanionSearch.BUDGET + CompanionSearch.BUDGET / 8, "Cells searched for one «no way»: " + cells);
            h.succeed();
        });
    }

    /** Three cows on open ground, none to be got to: one search to all of them and one to each, then he goes to look closer, not ten seconds of standing. */
    @GameTest(template = "marathon_far", batch = "outofreach", timeoutTicks = 400)
    public static void aHerdOutOfReachIsAskedForOnceAndEachCowOnce(GameTestHelper h) {
        box(h, 0, 0, 0, 111, 0, 119, Blocks.BEDROCK);
        box(h, 0, 1, 0, 111, 1, 119, Blocks.STONE);
        for (int i = 0; i < 3; i++) {
            sealed(h, 40 + i * 14, 2, 80);
            h.spawn(EntityType.COW, 42 + i * 14, 2, 82).setNoAi(true);
        }
        CompanionEntity c = spawn(h, 56, 2, 60);
        c.setSearchRadius(64);
        long[] before = {-1};
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 20;
            if (t < 0) return;
            if (t == 0) {
                before[0] = CompanionNavigation.meterOf(c).nodes();
                h.assertTrue(CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "hunt_animals", "minecraft:cow", 2).success(), "Hunt not accepted");
                return;
            }
            long cells = CompanionNavigation.meterOf(c).nodes() - before[0];
            h.assertTrue(cells <= 5 * CompanionSearch.BUDGET, "Cells searched for three cows out of reach by tick " + t + ": " + cells);
            if (!c.getLastTaskResult().startsWith("Иду к животным")) return;
            h.assertTrue(cells >= CompanionSearch.BUDGET, "The cows were not searched for: " + cells);
            h.succeed();
        });
    }

    /** The room is opened behind the search that is going on: that one ends with none, and the wider one, begun in the world as it is now, finds the way in at once. */
    @GameTest(template = "marathon_far", batch = "outofreach", timeoutTicks = 200)
    public static void aRoomOpenedBehindTheSearchIsFoundByTheNextOne(GameTestHelper h) {
        box(h, 0, 0, 0, 111, 0, 119, Blocks.BEDROCK);
        box(h, 0, 1, 0, 111, 1, 119, Blocks.STONE);
        BlockPos goal = sealed(h, 66, 2, 58);
        CompanionEntity c = spawn(h, 56, 2, 60);
        c.setSearchRadius(64);
        c.setDigThrough(false);
        long[] opened = {-1};
        h.onEachTick(() -> {
            if (h.getTick() < 20) return;
            boolean found = c.work.route.cells(Set.of(goal), 1).found();
            if (opened[0] < 0) {
                h.assertTrue(!found, "A way into the sealed room");
                if (CompanionNavigation.meterOf(c).nodes() < 2000) return;
                box(h, 66, 2, 60, 66, 3, 60, Blocks.AIR);
                opened[0] = h.getTick();
                return;
            }
            if (found) { h.succeed(); return; }
            h.assertTrue(h.getTick() - opened[0] <= 15, "The room opened at " + opened[0] + " is still shut to him");
        });
    }

    /** Three cows out of reach near him and a free one farther off: when the three have failed he goes for the fourth, not towards the nearest of the three. */
    @GameTest(template = "marathon_far", batch = "outofreach", timeoutTicks = 400)
    public static void theFreeCowBehindThreeOutOfReachIsStillFound(GameTestHelper h) {
        box(h, 0, 0, 0, 111, 0, 159, Blocks.BEDROCK);
        box(h, 0, 1, 0, 111, 1, 159, Blocks.STONE);
        for (int[] at : new int[][]{{24, 83}, {84, 83}, {54, 53}}) {
            sealed(h, at[0], 2, at[1]);
            h.spawn(EntityType.COW, at[0] + 2, 2, at[1] + 2).setNoAi(true);
        }
        Cow free = h.spawn(EntityType.COW, 56, 2, 143);
        free.setNoAi(true);
        CompanionEntity c = spawn(h, 56, 2, 85);
        c.setSearchRadius(64);
        h.runAtTickTime(20, () -> h.assertTrue(CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "hunt_animals", "minecraft:cow", 1).success(), "Hunt not accepted"));
        h.onEachTick(() -> {
            if (free.getUUID().equals(c.work.gameTarget) || free.blockPosition().equals(c.work.gameTravel)) h.succeed();
            else h.assertTrue(c.work.gameTravel == null, "He sets out for a cow out of reach: " + c.getLastTaskResult());
        });
    }

    /** A room of bedrock 5 by 5, its corner here; the cell in its middle. */
    private static BlockPos sealed(GameTestHelper h, int x, int y, int z) {
        box(h, x, y, z, x + 4, y + 3, z + 4, Blocks.BEDROCK);
        box(h, x + 1, y, z + 1, x + 3, y + 2, z + 3, Blocks.AIR);
        return h.absolutePos(new BlockPos(x + 2, y, z + 2));
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int y, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, y, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(new BlockPos(x, y, z));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setFollowing(false);
        return c;
    }

    private static void stand(GameTestHelper h, net.minecraft.server.level.ServerPlayer player, int x, int y, int z) {
        BlockPos at = h.absolutePos(new BlockPos(x, y, z));
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
