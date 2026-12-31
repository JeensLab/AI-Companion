package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import dev.aicompanion.entity.CompanionPlaybooks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionPortalBuildTests.GROUND;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.PORTALS;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.blocks;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.count;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.frameOnTheGrass;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.ground;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.putOut;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.run;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.spawn;

/** A frame of the player's begun or standing, and the order to light it (CompanionPortalBuildTests has no room left). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalBegunTests {
    /** A frame of the player's without its two top blocks, no obsidian in the bag: what stands of it is not mined for the rest. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = PORTALS + "_begun")
    public static void aFrameBegunIsNotTakenApartForItsOwnObsidian(GameTestHelper h) {
        ground(h);
        frameOnTheGrass(h, 2);
        for (int x = 14; x <= 15; x++) h.setBlock(new BlockPos(x, GROUND + 5, 14), Blocks.AIR);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.FLINT_AND_STEEL));
        c.setItem(1, new ItemStack(Items.DIAMOND_PICKAXE));
        int stood = blocks(h, Blocks.OBSIDIAN).size();
        var future = run(h, c, "[{\"action\":\"build_portal\",\"item\":\"light\"}]");
        h.onEachTick(() -> h.assertTrue(blocks(h, Blocks.OBSIDIAN).size() >= stood, "Mined out of the frame: " + blocks(h, Blocks.OBSIDIAN).size() + " of " + stood));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Running: " + c.getLastTaskResult());
            putOut(h);
        });
    }

    /** The corners of a player's frame are not obsidian to finish it with: two blocks short, the dragon goal gets exactly two (review #694). */
    @GameTest(template = "tall_tree", batch = PORTALS + "_corners")
    public static void theCornersOfAFrameBegunAreNotObsidianToFinishIt(GameTestHelper h) {
        ground(h);
        frameOnTheGrass(h, 2);
        for (int x = 14; x <= 15; x++) h.setBlock(new BlockPos(x, GROUND + 5, 14), Blocks.AIR);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.FLINT_AND_STEEL));
        var book = CompanionPlaybooks.of("defeat_ender_dragon", 0).milestones();
        var obsidian = book.stream().filter(m -> m.label(false).equals("10 обсидиана")).findFirst().orElseThrow();
        h.startSequence().thenIdle(5).thenExecute(() -> {
            var begun = c.startWork("build_portal", "light", 1);
            h.assertTrue(begun != null && begun.status() == CompanionActionResult.Status.SHORTAGE, "No shortage: " + begun);
            var facts = CompanionFacts.of(c);
            var steps = obsidian.method(facts, false, book);
            h.assertTrue(!obsidian.satisfied(facts, false, book) && steps.get(steps.size() - 1).count() == 2, "Not two to get: " + steps);
            c.setItem(1, new ItemStack(Items.OBSIDIAN, 2));
            h.assertTrue(obsidian.satisfied(CompanionFacts.of(c), false, book), "Two carried are not enough");
        }).thenSucceed();
    }

    /** «Зажги портал» with the flint and steel to be made, the player strolling off meanwhile: no second frame goes up. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = PORTALS + "_walked_off")
    public static void toLightItNoSecondFrameIsBuiltAfterTheFlintAndSteelIsMade(GameTestHelper h) {
        ground(h);
        frameOnTheGrass(h, 2);
        h.setBlock(new BlockPos(8, GROUND + 1, 18), Blocks.FURNACE);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.OBSIDIAN, 10));
        c.setItem(1, new ItemStack(Items.DIRT, 4));
        c.setItem(2, new ItemStack(Items.RAW_IRON));
        c.setItem(4, new ItemStack(Items.COAL));
        c.setItem(3, new ItemStack(Items.FLINT));
        int stood = blocks(h, Blocks.OBSIDIAN).size();
        var future = run(h, c, "[{\"action\":\"build_portal\",\"item\":\"light\"}]");
        // The iron is smelted first, ten seconds: the player is gone long before the flint and steel is made.
        BlockPos off = h.absolutePos(new BlockPos(20, GROUND + 1, 27));
        h.runAfterDelay(40, () -> h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()).teleportTo(off.getX() + .5, off.getY(), off.getZ() + .5));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Running: " + c.getLastTaskResult());
            h.assertTrue(h.getTick() > 40 && count(c, Items.RAW_IRON) == 0, "No iron smelted");
            h.assertTrue(blocks(h, Blocks.OBSIDIAN).size() == stood && count(c, Items.OBSIDIAN) == 10,
                    "A second frame: " + blocks(h, Blocks.OBSIDIAN).size() + " obsidian set, " + count(c, Items.OBSIDIAN) + " carried");
            putOut(h);
        });
    }

    /**
     * His own frame stopped half way: the dragon goal counts what stands in it as obsidian he has, so its next stage is not ten more
     * (hunt-portal, 29.12). Stopped with six set, then with all ten set and only the fire missing; left far behind, it does not count.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = PORTALS + "_frame_counts")
    public static void obsidianInHisUnfinishedFrameIsNotGotAgain(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        var owner = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.OBSIDIAN, 10));
        c.setItem(1, new ItemStack(Items.FLINT_AND_STEEL));
        c.setItem(2, new ItemStack(Items.DIRT, 4));
        var book = CompanionPlaybooks.of("defeat_ender_dragon", 0).milestones();
        var obsidian = book.stream().filter(m -> m.label(false).equals("10 обсидиана")).findFirst().orElseThrow();
        var portal = book.stream().filter(m -> m.label(false).equals("портал в Незер")).findFirst().orElseThrow();
        run(h, c, "[{\"action\":\"build_portal\"}]");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(blocks(h, Blocks.OBSIDIAN).size() >= 6, "Not six yet")).thenExecute(() -> {
            CompanionEvents.executeAction(owner, "stop", "", 1);
            var facts = CompanionFacts.of(c);
            int set = blocks(h, Blocks.OBSIDIAN).size(), left = count(c, Items.OBSIDIAN);
            h.assertTrue(set < 10 && set + left == 10, "Not stopped half way: " + set + " set, " + left + " carried");
            h.assertTrue(obsidian.satisfied(facts, false, book) && !portal.satisfied(facts, false, book), "He goes for obsidian again: " + set + " set, " + left + " carried");
            // Two of those carried are gone: only they are got.
            ItemStack bag = c.getMainHandItem();
            for (int slot = 0; !bag.is(Items.OBSIDIAN); slot++) bag = c.getItem(slot);
            bag.shrink(2);
            var short2 = CompanionFacts.of(c);
            var steps = obsidian.method(short2, false, book);
            h.assertTrue(!obsidian.satisfied(short2, false, book) && steps.get(steps.size() - 1).count() == 10 - set, "Not " + (10 - set) + " to get: " + steps);
            bag.grow(2);
            run(h, c, "[{\"action\":\"build_portal\"}]");
        }).thenWaitUntil(() -> h.assertTrue(blocks(h, Blocks.OBSIDIAN).size() == 10, "Not ten yet")).thenExecute(() -> {
            CompanionEvents.executeAction(owner, "stop", "", 1);
            var facts = CompanionFacts.of(c);
            h.assertTrue(count(c, Items.OBSIDIAN) == 0 && !facts.portal(), "Lit already");
            h.assertTrue(obsidian.satisfied(facts, false, book) && !portal.satisfied(facts, false, book), "Ten set, unlit: he goes for ten more");
            owner.teleportTo(owner.getX(), owner.getY() + 60, owner.getZ());
            h.assertTrue(!obsidian.satisfied(CompanionFacts.of(c), false, book), "A frame left far behind still counts");
            // With the goal under way he may build beside himself, far from the player: that frame is taken up again, so it counts.
            var taken = CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 0);
            h.assertTrue(taken.success() && obsidian.satisfied(CompanionFacts.of(c), false, book), "His frame beside him, the player far off, is not counted: " + taken);
            CompanionEvents.executeAction(owner, "stop", "", 1);
            putOut(h);
        }).thenSucceed();
    }

    private static long clock;

    @net.minecraft.gametest.framework.BeforeBatch(batch = PORTALS + "_night")
    public static void night(net.minecraft.server.level.ServerLevel level) { clock = level.getDayTime(); level.setDayTime(18000); }

    @net.minecraft.gametest.framework.AfterBatch(batch = PORTALS + "_night")
    public static void day(net.minecraft.server.level.ServerLevel level) { level.setDayTime(clock); }

    /** Dark, torches in his bag: the light he puts down for the way does not take a cell of the frame («Место под портал заняли»). */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = PORTALS + "_cave")
    public static void inADarkCaveHisTorchStaysOutOfTheFrame(GameTestHelper h) {
        ground(h);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, GROUND + 6, z), Blocks.BEDROCK);
        buildsInTheDark(h);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = PORTALS + "_night")
    public static void atNightHisTorchStaysOutOfTheFrame(GameTestHelper h) {
        ground(h);
        buildsInTheDark(h);
    }

    /**
     * He stands before the frame's far column, a bottom of it set already: the first cell he would light from there is the foot of
     * that column, and the light falls due while the near one goes up.
     */
    private static void buildsInTheDark(GameTestHelper h) {
        h.setBlock(new BlockPos(10, GROUND, 11), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(11, GROUND, 11), Blocks.OBSIDIAN);
        CompanionEntity c = spawn(h);
        BlockPos stand = h.absolutePos(new BlockPos(12, GROUND + 1, 12));
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setItem(0, new ItemStack(Items.OBSIDIAN, 8));
        c.setItem(1, new ItemStack(Items.FLINT_AND_STEEL));
        c.setItem(3, new ItemStack(Items.DIRT, 4));
        // The light settles a few ticks after the roof or the hour: ordered once it is dark.
        var future = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<dev.aicompanion.client.CompanionPlanRunner.Outcome>>();
        h.runAfterDelay(20, () -> {
            h.assertTrue(c.lighting().dark(h.getLevel()), "SETUP: not dark");
            c.setItem(2, new ItemStack(Items.TORCH, 16));
            c.tickCount = 15;
            future.set(run(h, c, "[{\"action\":\"build_portal\",\"item\":\"here\"}]"));
        });
        h.succeedWhen(() -> {
            h.assertTrue(future.get() != null && future.get().isDone(), "Plan still running: " + c.getLastTaskResult());
            String report = future.get().join().report();
            h.assertTrue(report.contains("Портал готов."), "Not built: " + report + " torches at " + blocks(h, Blocks.TORCH));
            h.assertTrue(count(c, Items.TORCH) < 16, "SETUP: no torch of his went down");
            putOut(h);
        });
    }
}
