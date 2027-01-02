package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.aicompanion.gametest.CompanionPortalTests.*;

/**
 * «Иди к даче», «веди домой» with the place in the other dimension (CompanionPortalLeg): through the portal he knows and on to the place.
 * The landing in the Nether is a closed room with its own lit portal at the scaled point, so the game brings him out there.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalLegTests {
    private static final int GROUND = 5;
    private static final BlockPos GATE = new BlockPos(15, GROUND + 2, 16), HOME = new BlockPos(5, GROUND + 1, 24);

    @AfterBatch(batch = "leg_there")
    public static void afterThere(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_led")
    public static void afterLed(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_after_brew")
    public static void afterBrew(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_led_on")
    public static void afterLedOn(ServerLevel level) { afterPassage(level); }
    @AfterBatch(batch = "leg_led_resumed")
    public static void afterLedResumed(ServerLevel level) { afterPassage(level); }
    @AfterBatch(batch = "leg_led_ahead")
    public static void afterLedAhead(ServerLevel level) { afterPassage(level); }
    @AfterBatch(batch = "leg_gone")
    public static void afterGone(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_haul")
    public static void afterHaul(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_flap")
    public static void afterFlap(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_wait")
    public static void afterWait(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_together")
    public static void afterTogether(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_far")
    public static void afterFar(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_reload")
    public static void afterReload(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @AfterBatch(batch = "leg_off")
    public static void afterOff(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_switched")
    public static void afterSwitched(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @AfterBatch(batch = "leg_two")
    public static void afterTwo(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_goal")
    public static void afterGoal(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_top")
    public static void afterTop(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_other")
    public static void afterOther(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** «Отнеси ресы к даче», «охраняй дачу», a plan that calls him back after the walk: the player stays, so he does not leave. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_two")
    public static void aWalkWithMoreToDoAfterItDoesNotLeave(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        var plans = List.of(CompanionLocalCommands.actions("companion place carry дача"), CompanionLocalCommands.actions("companion place guard дача"),
                List.of(new PlannedAction("go_to_place", 0, 1, "дача"), new PlannedAction("come", 0, 1)));
        var run = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome>>();
        int[] at = {0};
        h.runAfterDelay(2, () -> s.here().setItem(0, new ItemStack(Items.DIAMOND, 3)));
        h.succeedWhen(() -> {
            s.keep.run();
            h.assertTrue(h.getTick() > 3, "Not yet");
            h.assertTrue(s.there() == null, "Left through the portal on " + plans.get(at[0]) + ": " + s.said());
            if (run.get() == null) run.set(CompanionPlanRunner.run(plans.get(at[0]), new CompanionServerPlanPort(h.getLevel().getServer(),
                    s.owner.getUUID(), "gametest-leg-two-" + at[0], () -> false)));
            h.assertTrue(run.get().isDone(), "Running " + plans.get(at[0]) + ": " + s.said());
            String report = run.get().join().report();
            h.assertTrue(report.contains("в другом измерении"), "On " + plans.get(at[0]) + ": " + report);
            CompanionEvents.executeAction(s.owner, "stop", "", 1);
            run.set(null);
            h.assertTrue(++at[0] == plans.size(), "Next plan");
            h.assertTrue(s.here().getItem(0).getCount() == 3, "The bag: " + s.here().getItem(0));
            s.close();
        });
    }

    /** The spare home of the diamond goal is in the Nether: the diamonds are not carried through the portal. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "leg_goal")
    public static void aGoalsOwnWalkTakesNoPortal(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        h.runAfterDelay(2, () -> {
            var sent = CompanionEvents.executeGoal(s.owner, "go_to_place", "дача", 1, "auto", "gametest-leg-goal", "near_player");
            h.assertTrue(!sent.success() && sent.message().contains("в другом измерении") && !s.here().busyForOrders(), "Taken: " + sent.message());
            s.close();
            h.succeed();
        });
    }

    /** A portal remembered by its top while its column could not be read: seen nearer, he walks in at its foot. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_top")
    public static void aPortalKnownByItsTopIsEnteredAtItsFoot(GameTestHelper h) {
        Scene s = scene(h, 6, 3);
        var lit = Blocks.NETHER_PORTAL.defaultBlockState();
        h.runAfterDelay(2, () -> {
            for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 3; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, 16)), Blocks.AIR.defaultBlockState(), 18);
            s.here().rememberPlaced(h.absolutePos(GATE.above(2)));
            h.assertTrue(s.go("дача", "auto").success(), "Not sent");
            for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 3; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, 16)), lit, 18);
        });
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "Not there: " + s.said());
            s.close();
        });
    }

    /** The portal goes out in the Overworld: another one far off is not walked to in silence, one near is named. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_other")
    public static void aPortalGoneOutIsNotSwappedForAFarOne(GameTestHelper h) {
        Scene s = scene(h, 3, 3);
        BlockPos far = h.absolutePos(GATE).offset(200, 0, 0), near = h.absolutePos(new BlockPos(28, GROUND + 2, 16));
        var lit = Blocks.NETHER_PORTAL.defaultBlockState();
        Runnable douse = () -> {
            for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 4; y++) h.setBlock(new BlockPos(x, y, 16), Blocks.AIR);
        };
        h.runAfterDelay(2, () -> {
            h.getLevel().setBlock(far, lit, 18);
            s.here().rememberPlaced(far);
            h.assertTrue(s.go("дача", "auto").success(), "Not sent");
            douse.run();
        });
        h.runAfterDelay(20, () -> {
            CompanionEntity here = s.here();
            h.assertTrue(here.getLastTaskResult().contains("погас или сломан") && !here.busyForOrders(), "Off to the far one: " + s.said());
            lightPortal(h);
            h.getLevel().setBlock(near, lit, 18);
            here.rememberPlaced(near);
            // Dark for a while, the first one was forgotten.
            here.rememberPlaced(h.absolutePos(GATE));
            h.assertTrue(s.go("дача", "auto").success(), "Not sent again");
            douse.run();
        });
        h.runAfterDelay(30, () -> {
            h.assertTrue(s.here().autonomyLine().contains("пойду через другой") && s.here().busyForOrders(), "The other one: " + s.said());
            h.getLevel().setBlock(far, Blocks.AIR.defaultBlockState(), 18);
            h.getLevel().setBlock(near, Blocks.AIR.defaultBlockState(), 18);
            s.close();
            h.succeed();
        });
    }

    /** There and back: to a mark in the Nether, stopped after the crossing and taken up by «продолжай»; then home by the portal he came out of, the player staying in the Nether. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_there")
    public static void toAMarkInTheNetherAndHomeAgain(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        int[] step = {0};
        h.runAfterDelay(2, () -> {
            var sent = s.go("дача", "auto");
            h.assertTrue(sent.success(), "Not sent: " + sent.message());
            step[0] = 1;
        });
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there(), here = s.here();
            if (step[0] == 1) {
                h.assertTrue(over != null && over.busyForOrders(), "Not crossed with the order: " + s.said());
                CompanionEvents.executeAction(s.owner, "stop", "", 1);
                h.assertTrue(!over.busyForOrders(), "Not stopped");
                var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
                h.assertTrue(on.success(), "Not taken up: " + on.message());
                step[0] = 2;
            }
            if (step[0] == 2) {
                h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "In the Nether: " + s.said());
                // Said by the player in the Nether, far from him, who stays there: he goes home alone.
                s.owner.teleportTo(s.nether, s.mark.getX() + 60, s.mark.getY(), s.mark.getZ() + .5, 0, 0);
                var home = s.go("дом", "auto");
                h.assertTrue(home.success(), "Home: " + home.message());
                step[0] = 3;
            }
            h.assertTrue(step[0] == 3 && here != null && here.getLastTaskResult().contains("Пришёл к метке «дом»"), "Back: " + s.said());
            s.close();
        });
    }

    /** «Продолжай» is about what was broken off last: the walk through the portal, not the brew stopped before it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "leg_after_brew")
    public static void goOnTakesTheWalkNotTheOlderBrew(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        CompanionEntity c = s.here();
        h.setBlock(new BlockPos(8, GROUND + 1, 18), Blocks.BREWING_STAND);
        for (int slot = 0; slot < 3; slot++) c.setItem(slot, net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER));
        c.setItem(3, new ItemStack(Items.NETHER_WART));
        c.setItem(4, new ItemStack(Items.GLISTERING_MELON_SLICE));
        c.setItem(5, new ItemStack(Items.BLAZE_POWDER));
        h.runAfterDelay(2, () -> {
            var brew = CompanionEvents.executeAction(s.owner, "brew_potions", "healing", 3);
            h.assertTrue(brew.success(), "No brew: " + brew.message());
            CompanionEvents.executeAction(s.owner, "stop", "", 1);
        });
        h.runAfterDelay(8, () -> {
            var sent = s.go("дача", "auto");
            h.assertTrue(sent.success(), "Not sent: " + sent.message());
        });
        h.runAfterDelay(12, () -> {
            CompanionEvents.executeAction(s.owner, "stop", "", 1);
            var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
            h.assertTrue(on.success() && dev.aicompanion.entity.CompanionPortalLeg.on(c), "Not the walk: " + on.message() + " " + c.workPhase());
            s.close();
            h.succeed();
        });
    }

    /** «Веди»: the player left behind is waited for before the portal and behind it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_led")
    public static void ledHeWaitsForThePlayerOnBothSides(GameTestHelper h) {
        Scene s = scene(h, 15, 8);
        stand(h, s.owner, new BlockPos(2, GROUND + 1, 28));
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "lead").success(), "Not sent"));
        h.runAfterDelay(150, () -> {
            CompanionEntity here = s.here();
            h.assertTrue(here != null && here.blockPosition().closerThan(h.absolutePos(new BlockPos(15, GROUND + 1, 8)), 4), "Went without the player: " + s.said());
            stand(h, s.owner, new BlockPos(13, GROUND + 1, 13));
        });
        int[] waited = {0};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            h.assertTrue(over != null, "Not through: " + s.said());
            if (s.owner.level() != s.nether) {
                h.assertTrue(over.busyForOrders() && !over.blockPosition().closerThan(s.mark, 3), "Walked on alone: " + s.said());
                h.assertTrue(++waited[0] > 100, "Waiting");
                s.owner.teleportTo(s.nether, s.mark.getX() - 5.5, s.mark.getY(), s.mark.getZ() + .5, 0, 0);
            }
            h.assertTrue(over.getLastTaskResult().contains("Пришёл к метке «дача»"), "After the player: " + s.said());
            s.close();
        });
    }

    /** Led through the portal, he waits for one left behind on the other side as well, and for one who went back into it: the walk there is still «веди». */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "leg_led_on")
    public static void ledHeWaitsForOneLeftBehindBeyondThePortal(GameTestHelper h) { ledOn(h, false); }

    /** The same after «стоп» and «продолжай» said there. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_led_resumed")
    public static void ledAndTakenUpBeyondThePortalHeStillWaits(GameTestHelper h) { ledOn(h, true); }

    private static void ledOn(GameTestHelper h, boolean resumed) {
        Scene s = scene(h, 15, 8);
        stand(h, s.owner, new BlockPos(13, GROUND + 1, 13));
        BlockPos end = passage(s);
        CompanionMarkers.get(s.nether.getServer()).add(s.owner.getUUID(), "поляна", Level.NETHER, end, 0);
        goOnceAlive(h, s, end);
        long[] over = {-1}, back = {-1};
        boolean[] waited = {false};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity c = s.there();
            h.assertTrue(c != null, "Not through");
            long since = h.getTick() - over[0];
            if (over[0] < 0) {
                h.assertTrue(!resumed || c.busyForOrders(), "Not taken up behind the portal yet");
                besidePortal(s);
                over[0] = h.getTick();
                if (resumed) {
                    CompanionEvents.executeAction(s.owner, "stop", "", 1);
                    var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
                    h.assertTrue(on.success(), "Not taken up: " + on.message());
                }
            } else if (!waited[0]) {
                // Waited for already, he goes back into the Overworld for longer than the minute he is waited for on the way.
                if (!resumed && back[0] < 0) {
                    h.assertTrue(c.getLastTaskResult().contains("Не отставай"), "Not waiting on the way: " + c.blockPosition() + " " + c.getLastTaskResult());
                    stand(h, s.owner, new BlockPos(13, GROUND + 1, 13));
                    back[0] = h.getTick();
                }
                if (!resumed && h.getTick() == back[0] + 1300) besidePortal(s);
                h.assertTrue(resumed ? since >= 300 : h.getTick() >= back[0] + 1500, "Too early to tell");
                h.assertTrue(c.busyForOrders() && !c.blockPosition().closerThan(end, 6), "Walked on alone: " + c.blockPosition() + " " + c.getLastTaskResult());
                h.assertTrue(resumed || s.heard.lines("Я по ту сторону портала, жду тебя") > 0 && s.heard.lines("останусь здесь") == 0, "Not told that he waits");
                waited[0] = true;
                s.owner.teleportTo(s.nether, end.getX() + .5, end.getY(), end.getZ() + .5, 0, 0);
            }
            h.assertTrue(waited[0] && c.getLastTaskResult().contains("Пришёл к метке «поляна»"), "After the player: " + c.blockPosition() + " " + c.getLastTaskResult());
            s.close();
        });
    }

    /** The player who came over first and ran on ahead is not gone after: he walks to the mark. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_led_ahead")
    public static void ledHeDoesNotGoAfterOneWhoRanAhead(GameTestHelper h) {
        Scene s = scene(h, 15, 8);
        stand(h, s.owner, new BlockPos(13, GROUND + 1, 13));
        BlockPos end = passage(s);
        CompanionMarkers.get(s.nether.getServer()).add(s.owner.getUUID(), "поляна", Level.NETHER, end, 0);
        goOnceAlive(h, s, end);
        boolean[] after = {false};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity c = s.there();
            h.assertTrue(c != null, "Not through");
            if (s.owner.level() != s.nether) s.owner.teleportTo(s.nether, end.getX() + .5, end.getY(), end.getZ() - 3.5, 0, 0);
            after[0] |= c.getLastTaskResult().contains("Иду к тебе");
            h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «поляна»"), "On the way: " + c.blockPosition() + " " + c.getLastTaskResult());
            h.assertTrue(!after[0], "Went after the player");
            s.close();
        });
    }

    /** Sent once the whole passage ticks: on a loaded host its chunks came to life seconds after the ticks ran on, and he stood frozen on the edge of one. */
    private static void goOnceAlive(GameTestHelper h, Scene s, BlockPos end) {
        boolean[] sent = {false};
        h.onEachTick(() -> {
            if (sent[0] || h.getTick() < 2 || !s.nether.isPositionEntityTicking(end) || !s.nether.isPositionEntityTicking(end.offset(0, 0, -16))) return;
            sent[0] = true;
            h.assertTrue(s.go("поляна", "lead").success(), "Not sent");
        });
    }

    private static void besidePortal(Scene s) { s.owner.teleportTo(s.nether, s.room.getX() + 4.5, s.room.getY() + 1, s.room.getZ() - 4.5, 0, 0); }

    /** A closed passage out of the room, longer than he lets the player fall behind, its chunks held till the batch is over; its far end. */
    private static BlockPos passage(Scene s) {
        BlockPos from = s.room.offset(4, 1, 7), end = s.room.offset(4, 1, 30);
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-1, -1, 1), end.offset(1, 2, 1))) s.nether.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), 18);
        for (BlockPos pos : BlockPos.betweenClosed(from, end.above())) s.nether.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
        for (int dz = 0; dz <= 32; dz += 16) s.nether.setChunkForced(from.getX() >> 4, from.getZ() + dz >> 4, true);
        // A chunk ticks what is in it only with those two about it made: made here, not while the ticks run.
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 4; z++) s.nether.getChunk((from.getX() >> 4) + x, (from.getZ() >> 4) + z);
        forgetPaths(s.nether, from.offset(-1, -1, 1), end.offset(1, 2, 1));
        return end;
    }

    /**
     * A block set in a chunk that does not tick yet tells the level nothing (Level.markAndNotifyBlock), and the level keeps the path type it had
     * worked out for the cell: the wall of an earlier scene's room there stayed a wall to the search, with «no way» out of the portal.
     */
    private static void forgetPaths(ServerLevel level, BlockPos from, BlockPos to) {
        BlockPos.betweenClosed(from, to).forEach(level.getPathTypeCache()::invalidate);
    }

    private static void afterPassage(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        for (long chunk : nether.getForcedChunks().toLongArray())
            nether.setChunkForced(net.minecraft.world.level.ChunkPos.getX(chunk), net.minecraft.world.level.ChunkPos.getZ(chunk), false);
    }

    /** The portal goes out on the way: an honest line, the order kept, and «продолжай» after it is lit again. With none known, one line and no walk. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_gone")
    public static void aPortalGoneOutKeepsTheOrder(GameTestHelper h) {
        Scene s = scene(h, 3, 3);
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "auto").success(), "Not sent"));
        h.runAfterDelay(6, () -> {
            for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 4; y++) h.setBlock(new BlockPos(x, y, 16), Blocks.AIR);
        });
        h.runAfterDelay(20, () -> {
            CompanionEntity here = s.here();
            h.assertTrue(here.getLastTaskResult().contains("погас или сломан") && !here.busyForOrders(), "Gone out: " + s.said());
            var none = s.go("дача", "auto");
            h.assertTrue(!none.success() && none.message().contains("Горящего портала туда я не знаю"), "With no portal: " + none.message());
            lightPortal(h);
            var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
            h.assertTrue(on.success(), "Not taken up: " + on.message());
        });
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "Not there: " + s.said());
            s.close();
        });
    }

    /** «Отнеси ресурсы домой» with the home across a known portal: the old refusal, not a walk through it and no crash. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "leg_haul")
    public static void aHaulHomeAcrossThePortalIsRefused(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        h.runAfterDelay(2, () -> {
            CompanionEntity c = s.here();
            var markers = CompanionMarkers.get(s.nether.getServer());
            for (var mark : List.copyOf(markers.all(s.owner.getUUID()))) markers.remove(s.owner.getUUID(), mark.id());
            markers.add(s.owner.getUUID(), "дом", Level.NETHER, s.mark, 0);
            c.setItem(0, new ItemStack(Items.DIAMOND, 3));
            var none = c.startWork("store_items", "resources", 1, "home");
            h.assertTrue(!none.success() && none.message().contains("в другом измерении"), "No home here: " + none.message());
            // A chest of the player's here is only a guess at home: it is no home while he said where it is.
            BlockPos chest = new BlockPos(9, GROUND + 1, 16);
            h.setBlock(chest, Blocks.CHEST);
            NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(chest)),
                    Blocks.GRASS_BLOCK.defaultBlockState(), s.owner));
            var guess = c.startWork("store_items", "resources", 1, "home");
            h.assertTrue(!guess.success() && guess.message().contains("в другом измерении") && c.getItem(0).getCount() == 3, "A guessed home: " + guess.message());
            // With no portal known the walk is told how to learn one; a haul goes through none and is not.
            for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 4; y++) h.setBlock(new BlockPos(x, y, 16), Blocks.AIR);
            var dark = c.startWork("store_items", "resources", 1, "home");
            h.assertTrue(!dark.success() && dark.message().endsWith("не дойти."), "No portal known: " + dark.message());
            s.close();
            h.succeed();
        });
    }

    /** Led, the player falls behind again and again: no pause is a failed try at the portal, and «жду тебя» is said once. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_flap")
    public static void manyPausesNeitherFailNorRepeat(GameTestHelper h) {
        Scene s = scene(h, 15, 3);
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "lead").success(), "Not sent"));
        for (int round = 0; round < 6; round++) {
            h.runAfterDelay(5 + round * 16, () -> stand(h, s.owner, new BlockPos(29, GROUND + 1, 29)));
            h.runAfterDelay(15 + round * 16, () -> {
                if (s.here() != null) s.owner.teleportTo(h.getLevel(), s.here().getX() + 2, s.here().getY(), s.here().getZ(), 0, 0);
            });
        }
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            h.assertTrue(over != null, "Not through: " + s.said());
            if (s.owner.level() != s.nether) s.owner.teleportTo(s.nether, s.mark.getX() - 5.5, s.mark.getY(), s.mark.getZ() + .5, 0, 0);
            h.assertTrue(over.getLastTaskResult().contains("Пришёл к метке «дача»"), "After the pauses: " + s.said());
            long lines = s.heard.lines("Жду тебя, пойдём");
            h.assertTrue(lines == 1, "Said " + lines + " times");
            s.close();
        });
    }

    /** Led, he waits longer than the minute and a half of an idle order on both sides, and gives up after three minutes in his own words. */
    @GameTest(template = "tall_tree", timeoutTicks = 9000, batch = "leg_wait")
    public static void aLongWaitIsNoStallAndEndsInItsOwnWords(GameTestHelper h) {
        Scene s = scene(h, 15, 8);
        stand(h, s.owner, new BlockPos(29, GROUND + 1, 29));
        // The queue's own net over the walk leaves room for the two waits.
        int limit = CompanionServerPlanPort.PORTAL_WALK_SECONDS, plain = CompanionServerPlanPort.limitSeconds(new PlannedAction("go_to_place", 0, 1, "дача"));
        h.assertTrue(limit >= CompanionServerPlanPort.WORK_LIMIT_SECONDS + 2 * 180, "The plan cuts a led walk after " + limit + " s");
        h.assertTrue(plain == CompanionServerPlanPort.WORK_LIMIT_SECONDS, "A walk in one dimension holds the queue for " + plain + " s");
        h.runAfterDelay(2, () -> {
            h.assertTrue(!dev.aicompanion.entity.CompanionPortalLeg.on(s.here()), "On a portal walk before the order");
            h.assertTrue(s.go("дача", "lead").success() && dev.aicompanion.entity.CompanionPortalLeg.on(s.here()), "Not sent through the portal");
        });
        h.runAfterDelay(2000, () -> {
            CompanionEntity here = s.here();
            h.assertTrue(here != null && here.busyForOrders() && here.getLastTaskResult().contains("Жду тебя у портала"), "Before the portal: " + s.said());
            stand(h, s.owner, new BlockPos(15, GROUND + 1, 12));
        });
        long[] over = {0};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity there = s.there();
            h.assertTrue(there != null, "Not through: " + s.said());
            if (over[0] == 0) over[0] = h.getTick();
            if (h.getTick() - over[0] < 2000) {
                h.assertTrue(h.getTick() - over[0] < 20 || there.busyForOrders() && there.getLastTaskResult().contains("Жду тебя у портала"), "Behind the portal: " + s.said());
                h.fail("Waiting");
            }
            h.assertTrue(there.getLastTaskResult().contains("Не дождался тебя у портала"), "The end: " + s.said());
            s.close();
        });
    }

    /** «Пошли домой» from the Nether, together: led through the portal as before it; with the portal far, the old course to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_together")
    public static void homeFromTheNetherTogetherIsLed(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "auto").success(), "Not sent"));
        int[] step = {0};
        long[] waitFrom = {0};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there(), here = s.here();
            if (step[0] == 0) {
                h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "To the Nether: " + s.said());
                s.owner.teleportTo(s.nether, over.getX() + 1, over.getY(), over.getZ(), 0, 0);
                var order = CompanionLocalCommands.actions(CompanionLocalCommands.route("пошли домой", "Олег", List.of("дом"), true)).getLast();
                h.assertTrue(s.go(order.item(), order.slot()).success(), "Home not taken");
                s.owner.teleportTo(s.nether, s.mark.getX() + 60, s.mark.getY(), s.mark.getZ() + .5, 0, 0);
                step[0] = 1;
                waitFrom[0] = h.getTick();
            }
            if (step[0] == 1) {
                h.assertTrue(over != null, "Went without the player: " + s.said());
                h.assertTrue(h.getTick() - waitFrom[0] > 100, "Watched a while");
                s.owner.teleportTo(s.nether, over.getX() + 1, over.getY(), over.getZ(), 0, 0);
                step[0] = 2;
            }
            if (step[0] == 2) {
                h.assertTrue(here != null, "Not back: " + s.said());
                s.owner.teleportTo(h.getLevel(), here.getX() + 1, here.getY(), here.getZ(), 0, 0);
                step[0] = 3;
            }
            h.assertTrue(here != null && here.getLastTaskResult().contains("Пришёл к метке «дом»"), "Home: " + s.said());
            h.assertTrue("companion place lead дом".equals(CompanionLocalCommands.route("веди меня домой", "Олег", List.of("дом"), true)), "«веди меня домой»");
            for (String said : List.of("отведи меня домой", "проведи нас домой", "доведи домой"))
                h.assertTrue("companion place lead дом".equals(CompanionLocalCommands.route(said, "Олег", List.of("дом"), true)), "«" + said + "»");
            s.close();
        });
    }

    /** With the portal farther than a short walk in the Nether, the way home is the course to it, which knows the Nether. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_far")
    public static void aFarPortalInTheNetherIsTheOldCourse(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "auto").success(), "Not sent"));
        dev.aicompanion.entity.CompanionActionResult[] home = {null};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            if (home[0] == null) {
                h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "To the Nether: " + s.said());
                // The portal he came out of goes out; one he has been by stands 80 blocks off. Copies run at once stand a few blocks
                // apart in the Nether, so it need not be the one of this room.
                for (BlockPos pos : BlockPos.betweenClosed(over.blockPosition().offset(-48, -3, -48), over.blockPosition().offset(48, 4, 48)))
                    if (s.nether.getBlockState(pos).is(Blocks.NETHER_PORTAL)) s.nether.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
                BlockPos far = over.blockPosition().offset(80, 0, 0);
                s.nether.setBlock(far, Blocks.NETHER_PORTAL.defaultBlockState(), 18);
                over.rememberPlaced(far);
                s.owner.teleportTo(s.nether, over.getX() + 1, over.getY(), over.getZ(), 0, 0);
                home[0] = s.go("дом", "auto");
                CompanionEvents.executeAction(s.owner, "stop", "", 1);
                s.nether.setBlock(far, Blocks.AIR.defaultBlockState(), 18);
            }
            h.assertTrue(home[0].success() && home[0].message().contains("к порталу"), "Far off: " + home[0].message());
            s.close();
        });
    }

    /** A home named by word, not by a mark; the world saved and loaded in the middle of the walk, on an errand's record; the switch off. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_reload")
    public static void aNamedHomeSurvivesAReload(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        h.runAfterDelay(2, () -> {
            var markers = CompanionMarkers.get(s.nether.getServer());
            for (var mark : List.copyOf(markers.all(s.owner.getUUID()))) if (mark.name().equals("дом")) markers.remove(s.owner.getUUID(), mark.id());
            stand(h, s.owner, HOME);
            h.assertTrue(CompanionEvents.executeAction(s.owner, "set_home", "", 1).success(), "Home not taken");
            s.owner.getPersistentData().putBoolean(CompanionChunks.CHUNK_LOADING_ENABLED, false);
            var off = s.go("дача", "auto");
            h.assertTrue(!off.success() && off.message().contains("«Работа вдали от игрока»") && !s.here().busyForOrders(), "Switch off: " + off.message());
            s.owner.getPersistentData().remove(CompanionChunks.CHUNK_LOADING_ENABLED);
            h.assertTrue(s.go("дача", "auto").success(), "Not sent");
        });
        int[] step = {0};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there(), here = s.here();
            if (step[0] == 0) {
                h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "To the Nether: " + s.said());
                s.owner.teleportTo(s.nether, s.mark.getX() + 60, s.mark.getY(), s.mark.getZ() + .5, 0, 0);
                // As after an errand for items: its record is on him when the walk home is said.
                var errand = new net.minecraft.nbt.CompoundTag();
                errand.putLong("Home", h.absolutePos(GATE).asLong());
                errand.putLong("Deadline", s.nether.getGameTime() + 6000);
                reload(h, s, over, errand);
                step[0] = 1;
                h.fail("Loaded");
            }
            if (step[0] == 1) {
                h.assertTrue(over != null && over.tickCount > 2, "Not ticking yet");
                var home = s.go("дом", "auto");
                h.assertTrue(home.success(), "The named home: " + home.message());
                step[0] = 2;
                h.fail("Walking");
            }
            if (step[0] == 2) {
                reload(h, s, over, null);
                step[0] = 3;
                h.fail("Loaded in the middle of the walk");
            }
            if (step[0] == 3) {
                h.assertTrue(over != null && over.tickCount > 2, "Not ticking yet");
                var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
                h.assertTrue(on.success(), "Not taken up: " + on.message());
                step[0] = 4;
            }
            h.assertTrue(here != null && here.blockPosition().closerThan(h.absolutePos(HOME), 3) && !here.busyForOrders(), "Home: " + s.said());
            s.close();
        });
    }

    /** «Дорога через портал» off: a walk and a plan step to the other dimension are refused with its name; the walk here is as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_off")
    public static void withTheRoadOffTheOtherDimensionIsRefused(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        var run = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.runAfterDelay(2, () -> {
            dev.aicompanion.entity.CompanionPortalLeg.setOn(s.owner, false);
            for (String slot : List.of("auto", "lead")) {
                var sent = s.go("дача", slot);
                h.assertTrue(!sent.success() && sent.message().contains("«Дорога через портал»") && !s.here().busyForOrders(), "Road off, " + slot + ": " + sent.message());
            }
            run.set(CompanionPlanRunner.run(CompanionLocalCommands.actions("companion place lead дача"),
                    new CompanionServerPlanPort(h.getLevel().getServer(), s.owner.getUUID(), "gametest-leg-off", () -> false)));
        });
        boolean[] near = {false};
        h.succeedWhen(() -> {
            s.keep.run();
            h.assertTrue(s.there() == null, "Through the portal: " + s.said());
            if (!near[0]) {
                h.assertTrue(run.get() != null && run.get().isDone(), "The plan: " + s.said());
                String report = run.get().join().report();
                h.assertTrue(report.contains("«Дорога через портал»"), "The plan's answer: " + report);
                var here = s.go("дом", "auto");
                h.assertTrue(here.success(), "In his own world: " + here.message());
                near[0] = true;
            }
            h.assertTrue(s.here() != null && s.here().getLastTaskResult().contains("Пришёл к метке «дом»"), "Home: " + s.said());
            s.close();
        });
    }

    /** The switch turned off on the way: he does not go through, «продолжай» says why, and with it on again takes the walk up. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_switched")
    public static void theRoadSwitchedOffOnTheWayStopsBeforeThePortal(GameTestHelper h) {
        Scene s = scene(h, 3, 3);
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "auto").success(), "Not sent"));
        h.runAfterDelay(6, () -> dev.aicompanion.entity.CompanionPortalLeg.setOn(s.owner, false));
        h.runAfterDelay(40, () -> {
            CompanionEntity here = s.here();
            h.assertTrue(here != null && !here.busyForOrders() && here.getLastTaskResult().contains("выключили"), "Switched off: " + s.said());
            var off = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
            h.assertTrue(!off.success() && off.message().contains("«Дорога через портал»"), "Taken up while off: " + off.message());
            dev.aicompanion.entity.CompanionPortalLeg.setOn(s.owner, true);
            var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
            h.assertTrue(on.success(), "Not taken up: " + on.message());
        });
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            h.assertTrue(h.getTick() > 40 && over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "Not there: " + s.said());
            s.close();
        });
    }

    /** The abilities: one phrase, about the portal, goes with the switch. The answer reads the client setting, loaded here for the while. */
    @GameTest(template = "empty", batch = "leg_abilities")
    public static void thePortalRoadIsNamedOnlyWithItsSwitchOn(GameTestHelper h) {
        String command = CompanionLocalCommands.route("расскажи все умения", "Олег");
        net.neoforged.fml.config.ConfigTracker.acceptSyncedConfig(net.neoforged.fml.config.ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
        try {
            dev.aicompanion.OpenRouterConfig.PORTAL_ROAD.set(true);
            String enabled = dev.aicompanion.client.CompanionAbilities.answer(command);
            dev.aicompanion.OpenRouterConfig.PORTAL_ROAD.set(false);
            String disabled = dev.aicompanion.client.CompanionAbilities.answer(command);
            var gone = dev.aicompanion.client.CompanionAbilities.phrases().stream().filter(p -> enabled.contains(p) && !disabled.contains(p)).toList();
            var added = dev.aicompanion.client.CompanionAbilities.phrases().stream().filter(p -> !enabled.contains(p) && disabled.contains(p)).toList();
            h.assertTrue(gone.size() == 1 && gone.getFirst().contains("через портал") && added.isEmpty(), "The switch takes out " + gone + ", adds " + added);
        } finally {
            dev.aicompanion.OpenRouterConfig.SPEC.acceptConfig(null);
        }
        h.succeed();
    }

    /** The world saved and loaded around him: a new entity out of his saved data, with an errand's record when one is given. */
    private static void reload(GameTestHelper h, Scene s, CompanionEntity c, net.minecraft.nbt.CompoundTag errand) {
        var tag = c.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        if (errand != null) tag.put("Errand", errand);
        c.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
        CompanionEntity loaded = AICompanionMod.COMPANION.get().create(s.nether);
        loaded.load(tag);
        h.assertTrue(s.nether.addFreshEntity(loaded), "Not loaded");
    }

    private static void stand(GameTestHelper h, ServerPlayer owner, BlockPos cell) {
        BlockPos at = h.absolutePos(cell);
        owner.teleportTo(h.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
    }

    private record Scene(GameTestHelper h, ServerLevel nether, UUID id, ServerPlayer owner, BlockPos room, BlockPos mark, Runnable keep,
                         CompanionPortalTests.Heard heard) {
        dev.aicompanion.entity.CompanionActionResult go(String name, String slot) { return CompanionEvents.executeAction(owner, "go_to_place", name, 1, slot); }
        CompanionEntity here() { return h.getLevel().getEntity(id) instanceof CompanionEntity c ? c : null; }
        CompanionEntity there() { return nether.getEntity(id) instanceof CompanionEntity c ? c : null; }
        String said() {
            CompanionEntity c = here() != null ? here() : there();
            return c == null ? "he is nowhere" : (there() != null ? "Nether " : "Overworld ") + c.blockPosition().toShortString() + ": " + c.getLastTaskResult() + noWay(c);
        }
        /** CI has seen «нет пути» in the room, not reproduced here: what a search from where he stands says, and what stands between. */
        private String noWay(CompanionEntity c) {
            if (c != there() || !c.getLastTaskResult().contains("нет пути")) return "";
            var path = ((dev.aicompanion.entity.CompanionNavigation)c.getNavigation()).searchNow(java.util.Set.of(mark), 2);
            var said = new StringBuilder(" [mark chunk ").append(nether.getChunkSource().getChunkNow(mark.getX() >> 4, mark.getZ() >> 4) != null)
                    .append(", on ground ").append(c.onGround()).append(", search now ").append(path == null ? "none" : path.getNodeCount() + " nodes to " + path.getEndNode() + " reaches " + path.canReach());
            for (BlockPos pos : BlockPos.betweenClosed(c.blockPosition().getX() - 1, mark.getY(), c.blockPosition().getZ() - 1, mark.getX() + 1, mark.getY() + 1, mark.getZ() + 1))
                if (!nether.getBlockState(pos).isAir()) said.append(", ").append(nether.getBlockState(pos).getBlock().getDescriptionId()).append(' ').append(pos.toShortString());
            return said.append(']').toString();
        }
        void close() {
            var markers = CompanionMarkers.get(nether.getServer());
            for (var mark : List.copyOf(markers.all(owner.getUUID()))) markers.remove(owner.getUUID(), mark.id());
            for (BlockPos pos : BlockPos.betweenClosed(room.offset(-6, 1, -6), room.offset(6, 5, 6))) nether.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
            CompanionEntity c = here() != null ? here() : there();
            if (c != null) {
                dev.aicompanion.entity.CompanionChunks.release(c.getUUID());
                c.discard();
            }
            nether.getServer().getPlayerList().remove(owner);
        }
    }

    /** The Overworld arena with a lit portal, the room in the Nether it leads to, a mark «дача» in that room and a mark «дом» here. */
    private static Scene scene(GameTestHelper h, int x, int z) {
        ground(h);
        lightPortal(h);
        var heard = heard(h);
        CompanionEntity companion = heard.companion();
        BlockPos start = h.absolutePos(new BlockPos(x, GROUND + 1, z));
        companion.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        stand(h, heard.owner(), new BlockPos(x + 1, GROUND + 1, z + 1));
        companion.rememberPlaced(h.absolutePos(GATE));
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        Runnable keep = prepareLanding(h, nether, GATE);
        BlockPos gate = h.absolutePos(GATE), room = new BlockPos(gate.getX() / 8, 70, gate.getZ() / 8);
        // Another scene's portal below this room is nearer to the height he comes from: the game would let him out there, not here.
        var pois = nether.getPoiManager();
        pois.ensureLoadedAndValid(nether, room, 16);
        for (BlockPos old : pois.getInSquare(type -> type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.NETHER_PORTAL), room, 24,
                net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY).map(poi -> poi.getPos()).toList()) nether.setBlock(old, Blocks.AIR.defaultBlockState(), 18);
        for (BlockPos pos : BlockPos.betweenClosed(room.offset(-7, 0, -7), room.offset(7, 6, 7)))
            nether.setBlock(pos, Math.abs(pos.getX() - room.getX()) == 7 || Math.abs(pos.getZ() - room.getZ()) == 7 || pos.getY() == room.getY()
                    || pos.getY() == room.getY() + 6 ? Blocks.BEDROCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 18);
        var lit = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X);
        for (int dx = -1; dx <= 2; dx++) for (int dy = 1; dy <= 5; dy++)
            nether.setBlock(room.offset(dx, dy, 0), dx == -1 || dx == 2 || dy == 1 || dy == 5 ? Blocks.OBSIDIAN.defaultBlockState() : lit, 18);
        forgetPaths(nether, room.offset(-7, 0, -7), room.offset(7, 6, 7));
        BlockPos mark = room.offset(5, 1, 5);
        // The test server's ticks outrun the threads that bring the room's chunks to life: he stood frozen on the edge of one for 900 of them,
        // and the walk had «no way». Till the whole room ticks, a tick there takes some time.
        h.onEachTick(() -> {
            if (nether.getEntity(companion.getUUID()) == null || java.util.stream.Stream.of(room.offset(-6, 1, -6), room.offset(-6, 1, 6), room.offset(6, 1, -6), room.offset(6, 1, 6)).allMatch(nether::isPositionEntityTicking)) return;
            keep.run();
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
        });
        var owner = heard.owner();
        var markers = CompanionMarkers.get(nether.getServer());
        markers.add(owner.getUUID(), "дача", Level.NETHER, mark, 0);
        markers.add(owner.getUUID(), "дом", Level.OVERWORLD, h.absolutePos(HOME), 0);
        return new Scene(h, nether, companion.getUUID(), owner, room, mark, keep, heard);
    }
}
