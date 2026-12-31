package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A long goal and things left over a hundred blocks below the body that came back: farther than the pickup of the goal reaches, so he
 * walks there as after a death without a goal. One straight flight of stairs leads down from the landing he stands on; it rises out
 * of the structure, so every scene has the sky open: the barrier ceiling of a closed one stops him on the steps a quarter of the way.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaDeepThingsTests {
    private static final int DEPTH = 100, FOOT = 4, TOP = FOOT + DEPTH;

    private CompanionAgendaDeepThingsTests() { }

    @AfterBatch(batch = "agenda_deep") public static void afterDeep(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_deep_reload") public static void afterReload(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_deep_stop") public static void afterStop(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_deep_shut") public static void afterShut(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_deep_died") public static void afterDied(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_deep_boat") public static void afterBoat(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_deep_off") public static void afterOff(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @GameTest(template = "tall_tree", batch = "agenda_deep", timeoutTicks = 4000, skyAccess = true)
    public static void thingsDeepUnderTheBodyAreWalkedFor(GameTestHelper h) { walkedFor(h, false); }

    /** The world loaded in the middle of the way: the walk is not saved, the goal sends him again. */
    @GameTest(template = "tall_tree", batch = "agenda_deep_reload", timeoutTicks = 4000, skyAccess = true)
    public static void aReloadOnTheWayDownSendsHimAgain(GameTestHelper h) { walkedFor(h, true); }

    private static void walkedFor(GameTestHelper h, boolean reload) {
        var s = scene(h, true);
        int[] walking = {0};
        boolean[] busy = {false};
        h.onEachTick(() -> {
            CompanionEntity c = s.body[0];
            if (!c.deathTrip.active()) return;
            busy[0] |= c.hasActiveWorkOrder();
            if (++walking[0] == 100 && reload) {
                var saved = c.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                c.discard();
                s.body[0] = AICompanionMod.COMPANION.get().create(h.getLevel());
                s.body[0].load(saved);
                h.getLevel().addFreshEntity(s.body[0]);
            }
        });
        h.succeedWhen(() -> {
            CompanionEntity c = s.body[0];
            h.assertTrue(walking[0] > (reload ? 100 : 0), "He did not set out: " + c.autonomy().said() + " " + c.deathTrip.lastLine());
            h.assertTrue(CompanionAgendaTests.count(c, Items.IRON_PICKAXE) == 1 && CompanionAgendaTests.count(c, Items.DIAMOND) == 1,
                    "Not both things, once each: " + c.getStoredItemsSummary() + ", at " + c.blockPosition().toShortString() + ", " + c.deathTrip.lastLine());
            for (ItemEntity item : s.things) h.assertTrue(!item.isAlive(), "Still lying as well: " + item.getItem());
            var goal = goal(h, s.player);
            h.assertTrue(goal != null && goal.deathPlace() == null, "The goal still looks for them");
            h.assertTrue(!busy[0], "A step of the goal ran in the middle of the walk");
            clear(h);
        });
    }

    /** «Стоп» on the way leaves the things and the try; «продолжай» goes on to them, though an order put the walk off. */
    @GameTest(template = "tall_tree", batch = "agenda_deep_stop", timeoutTicks = 4000, skyAccess = true)
    public static void stopAndGoOnTakesTheWalkUpAgain(GameTestHelper h) {
        var s = scene(h, true);
        CompanionEntity c = s.body[0];
        long[] stopped = {-1};
        h.onEachTick(() -> {
            if (stopped[0] < 0 && c.deathTrip.active() && h.getTick() >= 100) {
                CompanionEvents.executeAction(s.player, "stop", "", 1);
                stopped[0] = h.getTick();
            }
            if (stopped[0] >= 0 && h.getTick() == stopped[0] + 100) {
                h.assertTrue(!c.deathTrip.active(), "Went on after «стоп»");
                var goal = goal(h, s.player);
                h.assertTrue(goal != null && goal.deathPlace() != null, "The place was given up with «стоп»");
                for (ItemEntity item : s.things) h.assertTrue(item.isAlive() && item.getItem().getCount() == 1, "Gone: " + item.getItem());
                CompanionEvents.executeAction(s.player, "goal_resume", "long", 1);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] >= 0, "Never on the way: " + c.autonomy().said());
            h.assertTrue(CompanionAgendaTests.count(c, Items.IRON_PICKAXE) == 1 && CompanionAgendaTests.count(c, Items.DIAMOND) == 1,
                    "Not taken after «продолжай»: " + c.getStoredItemsSummary() + ", " + c.autonomy().said() + " " + c.deathTrip.lastLine());
            clear(h);
        });
    }

    /** No way down: the walk ends in its own time, the things lie on, and the goal goes on. */
    @GameTest(template = "tall_tree", batch = "agenda_deep_shut", timeoutTicks = 6000, skyAccess = true)
    public static void withNoWayDownTheGoalGoesOn(GameTestHelper h) {
        var s = scene(h, false);
        CompanionEntity c = s.body[0];
        boolean[] walked = {false};
        h.onEachTick(() -> walked[0] |= c.deathTrip.active());
        h.succeedWhen(() -> {
            h.assertTrue(walked[0], "He did not set out: " + c.autonomy().said());
            var goal = goal(h, s.player);
            h.assertTrue(!c.deathTrip.active() && goal != null && goal.deathPlace() == null, "The goal still waits at tick " + h.getTick() + ": " + c.deathTrip.lastLine());
            for (ItemEntity item : s.things) h.assertTrue(item.isAlive() && item.getItem().getCount() == 1, "A thing left behind is gone: " + item.getItem());
            clear(h);
        });
    }

    /** Killed on the way with nothing picked up: that was the one try, so the body that comes back is not sent down the same way. */
    @GameTest(template = "tall_tree", batch = "agenda_deep_died", timeoutTicks = 600, skyAccess = true)
    public static void aDeathOnTheWayWasTheOneTry(GameTestHelper h) {
        var s = scene(h, true);
        CompanionEntity c = s.body[0];
        h.onEachTick(() -> {
            if (c.isAlive() && c.deathTrip.active()) c.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        });
        h.succeedWhen(() -> {
            var goal = goal(h, s.player);
            h.assertTrue(!c.isAlive() && goal != null && goal.deathPlace() == null, "The goal would send him there again");
            clear(h);
        });
    }

    /** In the player's boat the walk would never tick: he gets out and goes. */
    @GameTest(template = "tall_tree", batch = "agenda_deep_boat", timeoutTicks = 4000, skyAccess = true)
    public static void seatedInABoatHeGetsOutForHisThings(GameTestHelper h) {
        var s = scene(h, true);
        CompanionEntity c = s.body[0];
        deck(h, Blocks.STONE);
        var boat = new net.minecraft.world.entity.vehicle.Boat(h.getLevel(), c.getX(), c.getY(), c.getZ());
        h.getLevel().addFreshEntity(boat);
        h.assertTrue(s.player.startRiding(boat, true) && c.startRiding(boat, true), "Not seated");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isPassenger() && CompanionAgendaTests.count(c, Items.IRON_PICKAXE) == 1 && CompanionAgendaTests.count(c, Items.DIAMOND) == 1,
                    "Not taken: seated " + c.isPassenger() + ", walking " + c.deathTrip.active() + ", " + c.getStoredItemsSummary() + ", " + c.deathTrip.lastLine());
            s.player.stopRiding();
            boat.discard();
            deck(h, Blocks.AIR);
            clear(h);
        });
    }

    /** Room round the top landing, so that getting out of a boat there is not a fall. */
    private static void deck(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        for (int x = TOP; x <= TOP + 5; x++) for (int z = 1; z <= 8; z++) h.setBlock(new BlockPos(x, DEPTH, z), block);
    }

    /** The chunks up there come up in real time, not in ticks: an idle server runs 600 ticks in 0.3 s, before they are there. */
    @GameTest(template = "tall_tree", batch = "agenda_deep_off", timeoutTicks = 4000, skyAccess = true)
    public static void withTheReturnSwitchedOffTheyStayTooFar(GameTestHelper h) {
        var s = scene(h, true);
        CompanionEntity c = s.body[0];
        c.setDeathRecovery(false);
        boolean[] walked = {false};
        h.onEachTick(() -> walked[0] |= c.deathTrip.active());
        h.succeedWhen(() -> {
            var goal = goal(h, s.player);
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(!walked[0] && c.autonomy().said().stream().anyMatch(line -> line.contains("слишком далеко")), "Set out with the switch off: " + c.autonomy().said());
            clear(h);
        });
    }

    private record Scene(ServerPlayer player, CompanionEntity[] body, ItemEntity[] things) { }

    private static dev.aicompanion.entity.CompanionAgendaData.Goal goal(GameTestHelper h, ServerPlayer player) {
        return CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
    }

    /** The body on the top landing with a gear goal, his death told to it, a pickaxe and a diamond of his on the floor far below. */
    private static Scene scene(GameTestHelper h, boolean stairs) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        c.setHealth(c.getMaxHealth());
        // The goal is taken while he still stands in the structure: up there, chunks away, the world does not find him until they are
        // brought up to full a few ticks later (forced for that, and so that he ticks there), and the order is refused «не загружен».
        force(h, true);
        CompanionAgendaDeathTests.start(h, player);
        if (stairs) stairs(h, Blocks.STONE);
        landing(h, Blocks.STONE);
        BlockPos stand = h.absolutePos(new BlockPos(TOP, 1 + DEPTH, 4));
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        player.teleportTo(stand.getX() + 1.5, stand.getY(), stand.getZ() + .5);
        BlockPos place = h.absolutePos(new BlockPos(2, 1, 4));
        ItemEntity[] things = {thing(h, place, Items.IRON_PICKAXE), thing(h, h.absolutePos(new BlockPos(2, 1, 6)), Items.DIAMOND)};
        DeathTestKit.place(h, c, place, 100, things);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        return new Scene(player, new CompanionEntity[] {c}, things);
    }

    private static ItemEntity thing(GameTestHelper h, BlockPos at, Item kind) {
        ItemEntity item = DeathTestKit.stack(h, at, new ItemStack(kind));
        item.setDeltaMovement(0, 0, 0);
        item.setUnlimitedLifetime();
        return item;
    }

    /** Two wide, {@link #DEPTH} steps up eastwards from the floor. */
    private static void stairs(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        for (int step = 0; step < DEPTH; step++) for (int z = 4; z <= 5; z++) h.setBlock(new BlockPos(FOOT + step, 1 + step, z), block);
    }

    private static void landing(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        for (int x = TOP; x <= TOP + 1; x++) for (int z = 4; z <= 5; z++) h.setBlock(new BlockPos(x, DEPTH, z), block);
    }

    private static void force(GameTestHelper h, boolean on) {
        for (int x = 0; x <= TOP + 5; x++) for (int z = 1; z <= 8; z++) {
            var chunk = new net.minecraft.world.level.ChunkPos(h.absolutePos(new BlockPos(x, 0, z)));
            h.getLevel().setChunkForced(chunk.x, chunk.z, on);
        }
    }

    /** The stairs stand outside the structure the game clears, so the test takes them down. */
    private static void clear(GameTestHelper h) {
        stairs(h, Blocks.AIR);
        landing(h, Blocks.AIR);
        force(h, false);
    }
}
