package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A wood order in a wide wood of logs: its search is spread over ticks and picks the tree the search of one tick picked. The goal is ticked by
 * hand (he has no AI), so what one of its ticks reads is counted alone, whatever else runs on the server.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLogSpreadTests {
    /** Cells of log sections one tick of the order may read: the tick's budget and the section it ended in. */
    private static final int MOST_CELLS = 64_100;
    /** Known logs one tick may ask about: the tick's budget at the work of one log. */
    private static final int MOST_TESTS = 3_800;

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void oneTickOfAWoodOrderReadsABoundedPartOfAWideWood(GameTestHelper h) {
        // Two solid layers of logs, some 28 000 of them, and one tree of its own beside him.
        for (int x = 4; x < 124; x++) for (int z = 4; z < 124; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            if (Math.abs(x - 64) > 7 || Math.abs(z - 64) > 7) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
        }
        BlockPos tree = new BlockPos(67, 1, 64);
        tree(h, tree);
        CompanionEntity c = companion(h, new BlockPos(64, 1, 64));
        h.runAfterDelay(2, () -> {
            var goal = order(c, 8);
            long most = 0;
            for (int tick = 1; tick <= 40; tick++) {
                c.setOnGround(true);
                long before = CompanionLogSearch.cellsRead;
                goal.tick();
                most = Math.max(most, CompanionLogSearch.cellsRead - before);
                if (tick == 1) h.assertTrue(h.absolutePos(tree).equals(field(goal, "target")), "The tree beside him was not chosen on the first tick: " + field(goal, "target"));
            }
            h.assertTrue(most <= MOST_CELLS, "One tick of the order read " + most + " cells");
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theSpreadSearchChoosesAsTheWholeSearchDoes(GameTestHelper h) {
        var random = new java.util.Random(303);
        // Scattered logs over many sections, with many of equal score, up to forty above the ground.
        for (int i = 0; i < 3000; i++) h.setBlock(new BlockPos(4 + random.nextInt(120), 1 + random.nextInt(i % 5 == 0 ? 40 : 4), 4 + random.nextInt(120)), Blocks.OAK_LOG);
        h.runAfterDelay(2, () -> {
            var level = h.getLevel();
            var tag = net.minecraft.tags.BlockTags.LOGS;
            BlockPos first = h.absolutePos(new BlockPos(64, 1, 64)), second = h.absolutePos(new BlockPos(30, 3, 41));
            int waited = 0;
            for (int radius : new int[]{40, 64}) for (BlockPos from : new BlockPos[]{first, first.offset(7, 1, -5), second.offset(-20, 2, 30)}) {
                // A refused part: the nearest of all, so the answer reaches far and the order among equals counts.
                java.util.function.Predicate<BlockPos> ok = pos -> (pos.getX() + pos.getZ() & 3) != 0;
                for (int refuse : new int[]{0, 400}) {
                    var whole = new java.util.LinkedHashSet<>(CompanionLogSearch.find(level, first, radius, tag));
                    var gone = new java.util.HashSet<>(whole.stream().limit(refuse).toList());
                    var spread = new CompanionLogCandidates();
                    spread.search(level, first, radius, tag);
                    for (int look = 0; look < 2; look++) {
                        var expected = whole.stream().filter(pos -> !gone.contains(pos) && ok.test(pos))
                                .sorted(java.util.Comparator.comparingDouble(pos -> pos.distSqr(from) + Math.max(0, pos.getY() - from.getY()) * 4)).limit(64).toList();
                        java.util.List<BlockPos> found = null;
                        for (int tick = 0; found == null && tick < 100; tick++, waited++) {
                            spread.newTick();
                            found = spread.nearest(from, from.getY(), 0, gone::contains, ok, pos -> false, 64);
                        }
                        h.assertTrue(expected.equals(found), "Look " + look + ", radius " + radius + ": not the logs of the whole search, expected "
                                + expected.stream().limit(3).toList() + ", got " + (found == null ? "none" : found.stream().limit(3).toList()));
                        // A look from another place is added after the first.
                        whole.addAll(CompanionLogSearch.find(level, second, radius, tag));
                        spread.search(level, second, radius, tag);
                    }
                }
            }
            h.assertTrue(waited > 24, "Every answer came within its first tick: nothing was spread");
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aStopAndANewOrderMidSearchStartTheSearchAnew(GameTestHelper h) {
        // One log in each of many sections: fewer than the sixty-four he chooses from, so the whole radius is read before he chooses.
        for (int x = 10; x < 124; x += 16) for (int z = 10; z < 124; z += 16) {
            h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_LOG);
        }
        BlockPos west = new BlockPos(30, 1, 64), east = new BlockPos(98, 1, 64);
        tree(h, west);
        CompanionEntity c = companion(h, new BlockPos(44, 1, 64));
        h.runAfterDelay(2, () -> {
            var goal = order(c, 8);
            c.setOnGround(true);
            goal.tick();
            h.assertTrue(field(goal, "target") == null && Boolean.TRUE.equals(field(goal, "treeSearching")), "The search did not take more than one tick: the scene proves nothing");
            c.stopGathering();
            h.assertTrue(!goal.canContinueToUse(), "Stop did not end the goal");
            goal.stop();
            // The next order finds him elsewhere, by another tree.
            h.setBlock(west, Blocks.AIR);
            tree(h, east);
            BlockPos there = h.absolutePos(new BlockPos(94, 1, 64));
            c.moveTo(there.getX() + .5, there.getY(), there.getZ() + .5);
            c.startGatheringLogs(8);
            goal.start();
            h.assertTrue(field(goal, "searchCandidates") == null, "The stopped search was kept");
            for (int tick = 0; field(goal, "target") == null && tick < 60; tick++) { c.setOnGround(true); goal.tick(); }
            h.assertTrue(h.absolutePos(east).equals(field(goal, "target")), "Not the tree by the new place: " + field(goal, "target"));
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void aWideWoodHeHasNoRoomForIsAskedAboutABoundedPartATick(GameTestHelper h) {
        // Two solid layers of oak and room in the bag for birch alone: coal, unlike dirt, is not thrown away for it.
        for (int x = 4; x < 124; x++) for (int z = 4; z < 124; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            if (Math.abs(x - 64) > 7 || Math.abs(z - 64) > 7) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
        }
        CompanionEntity c = companion(h, new BlockPos(64, 1, 64));
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, slot == 0 ? new ItemStack(Items.BIRCH_LOG) : new ItemStack(Items.COAL, 64));
        h.runAfterDelay(2, () -> {
            var goal = order(c, 8);
            long tested = 0, read = 0;
            int ticks = 0;
            while (c.isGatheringTask() && ticks < 100) {
                c.setOnGround(true);
                long testedBefore = CompanionLogSearch.logsTested, readBefore = CompanionLogSearch.cellsRead;
                goal.tick();
                ticks++;
                tested = Math.max(tested, CompanionLogSearch.logsTested - testedBefore);
                read = Math.max(read, CompanionLogSearch.cellsRead - readBefore);
            }
            h.assertTrue(tested <= MOST_TESTS && read <= MOST_CELLS, "One tick of the order asked about " + tested + " logs and read " + read + " cells");
            h.assertTrue(CompanionEntity.FULL_BAG_FOR_LOGS.equals(c.getLastTaskResult()) && ticks > 1 && ticks <= 40,
                    "Not the full bag within two seconds: " + ticks + " ticks, " + c.getLastTaskResult());
            // Room made in the middle of the look: what was refused is asked about again.
            var again = order(c, 8);
            for (int tick = 0; tick < 3; tick++) { c.setOnGround(true); again.tick(); }
            h.assertTrue(c.isGatheringTask() && field(again, "target") == null, "The look ended too early to free room in its middle");
            c.setItem(1, ItemStack.EMPTY);
            for (int tick = 0; field(again, "target") == null && c.isGatheringTask() && tick < 60; tick++) { c.setOnGround(true); again.tick(); }
            BlockPos target = (BlockPos) field(again, "target");
            h.assertTrue(target != null && target.distSqr(c.blockPosition()) <= 8 * 8 + 1, "With room made the nearest oak was not chosen: " + target + ", " + c.getLastTaskResult());
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aTreeAtHandDoesNotWaitForTheWholeRadius(GameTestHelper h) {
        // Fewer logs than the sixty-four he chooses from, each in a section of its own.
        for (int x = 10; x < 124; x += 16) for (int z = 10; z < 124; z += 16) h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_LOG);
        BlockPos beside = new BlockPos(36, 1, 68);
        tree(h, beside);
        CompanionEntity c = companion(h, new BlockPos(34, 1, 68));
        h.runAfterDelay(2, () -> {
            var goal = order(c, 8);
            c.setOnGround(true);
            goal.tick();
            h.assertTrue(h.absolutePos(beside).equals(field(goal, "target")), "The tree at his hand waited: " + field(goal, "target"));
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aLogChoppedByAnotherMidLookIsNotAmongTheAnswer(GameTestHelper h) {
        // Fewer logs than the sixty-four asked for: the whole radius is read before the answer, over more than one tick.
        for (int x = 10; x < 124; x += 16) for (int z = 26; z < 124; z += 16) h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_LOG);
        BlockPos near = new BlockPos(54, 1, 64);
        h.setBlock(near, Blocks.OAK_LOG);
        h.runAfterDelay(2, () -> {
            BlockPos from = h.absolutePos(new BlockPos(44, 1, 64)), chopped = h.absolutePos(near);
            var asked = new java.util.HashSet<BlockPos>();
            java.util.function.Predicate<BlockPos> ok = pos -> { asked.add(pos); return h.getLevel().getBlockState(pos).is(Blocks.OAK_LOG); };
            var spread = new CompanionLogCandidates();
            spread.search(h.getLevel(), from, 64, net.minecraft.tags.BlockTags.LOGS);
            java.util.List<BlockPos> found = spread.nearest(from, from.getY(), 0, pos -> false, ok, pos -> false, 64);
            h.assertTrue(found == null && asked.contains(chopped), "The log was not passed before the first tick ended: the scene proves nothing");
            h.setBlock(near, Blocks.AIR);
            for (int tick = 0; found == null && tick < 60; tick++) { spread.newTick(); found = spread.nearest(from, from.getY(), 0, pos -> false, ok, pos -> false, 64); }
            h.assertTrue(found != null && found.size() > 40 && !found.contains(chopped), "The chopped log is still given: " + (found == null ? "no answer" : found.size() + " logs, first " + found.getFirst()));
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void carriedOffMidLookHeChoosesFromWhereHeIsNow(GameTestHelper h) {
        for (int x = 10; x < 124; x += 16) for (int z = 10; z < 124; z += 16) h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_LOG);
        BlockPos east = new BlockPos(98, 1, 64);
        tree(h, east);
        CompanionEntity c = companion(h, new BlockPos(44, 1, 64));
        h.runAfterDelay(2, () -> {
            var goal = order(c, 8);
            c.setOnGround(true);
            goal.tick();
            h.assertTrue(field(goal, "target") == null && Boolean.TRUE.equals(field(goal, "treeSearching")), "The search did not take more than one tick: the scene proves nothing");
            BlockPos there = h.absolutePos(new BlockPos(94, 1, 64));
            c.moveTo(there.getX() + .5, there.getY(), there.getZ() + .5);
            for (int tick = 0; field(goal, "target") == null && tick < 60; tick++) { c.setOnGround(true); goal.tick(); }
            h.assertTrue(h.absolutePos(east).equals(field(goal, "target")), "Not the tree by the new place: " + field(goal, "target"));
            h.succeed();
        });
    }

    private static void tree(GameTestHelper h, BlockPos foot) {
        h.setBlock(foot.below(), Blocks.GRASS_BLOCK);
        h.setBlock(foot, Blocks.OAK_LOG);
        h.setBlock(foot.above(), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.DISTANCE, 1));
    }

    private static CompanionEntity companion(GameTestHelper h, BlockPos at) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at.getX(), at.getY(), at.getZ());
        c.setNoAi(true);
        c.setSearchRadius(64);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX(), c.getY(), c.getZ());
        c.setOwnerId(owner.getUUID());
        return c;
    }

    private static CompanionGatherGoals.GatherLogsGoal order(CompanionEntity c, int logs) {
        c.startGatheringLogs(logs);
        var goal = new CompanionGatherGoals.GatherLogsGoal(c);
        goal.start();
        return goal;
    }

    private static Object field(Object of, String name) {
        try {
            var field = of.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
