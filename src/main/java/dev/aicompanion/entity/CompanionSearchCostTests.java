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
            for (int more = 1; !nav.overBudget(); more++) nav.search(Set.of(sealed), 1, nav.followRange(1) + more);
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

    /** The room is opened while the search is still going on, at a cell it has gone over already: the way in is found within a second of its answer, not five. */
    @GameTest(template = "marathon_far", timeoutTicks = 200)
    public static void aRoomOpenedBehindASearchGoingOnIsSeenWithinASecond(GameTestHelper h) {
        box(h, 0, 0, 0, 80, 8, 80, Blocks.AIR);
        box(h, 0, 1, 0, 80, 1, 80, Blocks.STONE);
        for (int[] side : new int[][]{{0, 0, 80, 0}, {0, 80, 80, 80}, {0, 0, 0, 80}, {80, 0, 80, 80}}) box(h, side[0], 2, side[1], side[2], 7, side[3], Blocks.BARRIER);
        BlockPos goal = sealed(h, 40, 2, 40);
        CompanionEntity c = spawn(h, 34, 2, 42);
        c.setSearchRadius(64);
        long[] opened = {-1}, answered = {-1};
        h.onEachTick(() -> {
            if (h.getTick() < 20) return;
            var reach = c.work.route.cells(Set.of(goal), 1);
            if (opened[0] < 0) {
                h.assertTrue(reach.busy() || h.getTick() < 24, "The search took no ticks: " + reach.reason());
                if (CompanionNavigation.meterOf(c).nodes() < 2000) return;
                box(h, 40, 2, 42, 40, 3, 42, Blocks.AIR);
                opened[0] = h.getTick();
                return;
            }
            if (reach.found()) { h.succeed(); return; }
            if (answered[0] < 0 && !reach.busy()) answered[0] = h.getTick();
            h.assertTrue(answered[0] < 0 || h.getTick() - answered[0] <= 40, "The room opened at " + opened[0] + ", «no way» said at " + answered[0] + " still holds");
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

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
