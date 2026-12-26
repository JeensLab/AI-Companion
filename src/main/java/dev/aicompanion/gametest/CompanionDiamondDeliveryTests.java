package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.*;

/**
 * The end of the diamond goal when the player cannot be reached (a sealed box): the diamonds are delivered one of three ways in turn, and the goal is
 * done with each. Hands (the other tests of the goal), a chest of the home after the time of the hand-over, and kept for the meeting.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDiamondDeliveryTests {
    private static final int TIMEOUT = 30000, DIAMONDS = 2;
    /** The time the hand-over has (CompanionAgendaDiamonds.HAND_OVER_TICKS) and a little over: the clock is moved on rather than waited for. */
    private static final int HAND_OVER_TIME = 9100;
    private static final BlockPos HOME_CHEST = new BlockPos(CENTER + 15, GROUND + 1, CENTER + 15), NEAR_CHEST = new BlockPos(CENTER + 2, GROUND + 1, CENTER), BOX = new BlockPos(CENTER - 16, GROUND + 1, CENTER - 16);

    @AfterBatch(batch = "delivery_chest") public static void afterChest(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "delivery_meeting") public static void afterMeeting(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "delivery_pause") public static void afterPause(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "delivery_full") public static void afterFull(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** A home with a chest, and another chest that is nearer to him than the home and is not of it: the diamonds go to the home's, whole, into the chest. */
    @GameTest(template = "marathon_cave", batch = "delivery_chest", timeoutTicks = TIMEOUT)
    public static void anUnreachablePlayerGetsTheDiamondsInAChestOfTheHome(GameTestHelper h) {
        Rig r = unreachable(h, true, false);
        boolean[] jumped = {false};
        h.onEachTick(() -> watch(h, r, jumped));
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, goal " + state(h, r) + " | home chest " + diamonds(h, HOME_CHEST) + " | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(diamonds(h, HOME_CHEST) == DIAMONDS, "The home chest holds " + diamonds(h, HOME_CHEST) + " of " + DIAMONDS + " diamonds | " + report(h, r));
            h.assertTrue(diamonds(h, NEAR_CHEST) == 0, "Diamonds in a chest that is not of the home | " + report(h, r));
            h.assertTrue(count(r.c(), Items.DIAMOND) == 0 && r.c().keptForPlayer(Items.DIAMOND) == 0 && givenToPlayer(h, r) == 0,
                    "Diamonds in the bag " + count(r.c(), Items.DIAMOND) + ", kept " + r.c().keptForPlayer(Items.DIAMOND) + ", with the player " + givenToPlayer(h, r));
            survivesASave(h, r, "chest", 1);
        });
    }

    /** No home: the goal still ends, the diamonds stay with him apart from the bag, and fall at the player's feet when he comes near. */
    @GameTest(template = "marathon_cave", batch = "delivery_meeting", timeoutTicks = TIMEOUT)
    public static void withNoHomeTheDiamondsAreKeptAndThrownWhenThePlayerComes(GameTestHelper h) { keptForTheMeeting(h, unreachable(h, false, false)); }

    /** Two diamonds that do not stack (one is renamed) are kept and thrown both, as one stack of two is. */
    @GameTest(template = "marathon_cave", batch = "delivery_meeting", timeoutTicks = TIMEOUT)
    public static void aRenamedDiamondIsKeptForTheMeetingToo(GameTestHelper h) {
        ItemStack renamed = new ItemStack(Items.DIAMOND);
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Мой"));
        keptForTheMeeting(h, unreachable(h, false, false, new ItemStack(Items.DIAMOND), renamed));
    }

    private static void keptForTheMeeting(GameTestHelper h, Rig r) {
        boolean[] met = {false}, jumped = {false};
        h.onEachTick(() -> {
            watch(h, r, jumped);
            if (!met[0] && state(h, r) == CompanionAgenda.State.COMPLETED) {
                h.assertTrue(r.c().keptForPlayer(Items.DIAMOND) == DIAMONDS && count(r.c(), Items.DIAMOND) == 0 && givenToPlayer(h, r) == 0 && diamonds(h, NEAR_CHEST) == 0,
                        "The goal ended with the diamonds kept " + r.c().keptForPlayer(Items.DIAMOND) + ", in the bag " + count(r.c(), Items.DIAMOND) + ", with the player " + givenToPlayer(h, r) + " | " + report(h, r));
                met[0] = true;
                // The player comes out of the box and stands beside him.
                r.p().teleportTo(r.c().getX() + 1.5, r.c().getY(), r.c().getZ());
            }
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, met " + met[0] + ", goal " + state(h, r) + " | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(met[0], "The goal did not end | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && r.c().keptForPlayer(Items.DIAMOND) == 0, "At the meeting the player has " + givenToPlayer(h, r) + " of " + DIAMONDS + ", he still keeps " + r.c().keptForPlayer(Items.DIAMOND));
            survivesASave(h, r, "meeting", 0);
        });
    }

    /** The home's chest has no room: nothing is lost, nothing is set down elsewhere, the diamonds are kept for the meeting. */
    @GameTest(template = "marathon_cave", batch = "delivery_full", timeoutTicks = TIMEOUT)
    public static void aFullChestAtHomeLeavesTheDiamondsForTheMeeting(GameTestHelper h) {
        Rig r = unreachable(h, true, true);
        boolean[] jumped = {false};
        h.onEachTick(() -> watch(h, r, jumped));
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, goal " + state(h, r) + " | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(r.c().keptForPlayer(Items.DIAMOND) == DIAMONDS && count(r.c(), Items.DIAMOND) == 0, "Kept " + r.c().keptForPlayer(Items.DIAMOND) + ", in the bag " + count(r.c(), Items.DIAMOND) + " | " + report(h, r));
            h.assertTrue(diamonds(h, HOME_CHEST) == 0 && diamonds(h, NEAR_CHEST) == 0, "Diamonds in a chest | " + report(h, r));
        });
    }

    /**
     * Review of the delivery: the time of the hand-over is the time spent trying it. The first try is stopped by «стоп», the world goes on longer than that
     * time while the goal stands, and then the player is beside him and says «продолжай»: the diamonds go into his hands, not to the meeting.
     */
    @GameTest(template = "marathon_cave", batch = "delivery_pause", timeoutTicks = TIMEOUT)
    public static void aLongPauseBetweenTriesLeavesTheHandsTheirTime(GameTestHelper h) {
        Rig r = unreachable(h, false, false);
        int[] stage = {0}, idle = {0};
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (stage[0] == 0 && CompanionAgenda.running(r.p().getUUID()) && r.c().hasActiveWorkOrder()) {
                stage[0] = 1;
                CompanionEvents.executeAction(r.p(), "stop", "", 1);
                // The player comes out of the box and stands beside him.
                r.p().teleportTo(r.c().getX() + 1.5, r.c().getY(), r.c().getZ());
            } else if (stage[0] == 1 && !CompanionAgenda.running(r.p().getUUID()) && ++idle[0] > 100) {
                stage[0] = 2;
                // The stopped try has finished (its end comes a few ticks after the stop) and its clock stands: the world goes on longer than the time of the hand-over.
                var time = h.getLevel().getServer().getWorldData().overworldData();
                time.setGameTime(time.getGameTime() + HAND_OVER_TIME);
                h.assertTrue(CompanionEvents.executeAction(r.p(), "goal_resume", "", 1).success(), "The goal did not resume | " + report(h, r));
            }
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, stage " + stage[0] + ", goal " + state(h, r) + " | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            var goal = CompanionAgendaData.get(h.getLevel().getServer()).active(r.p().getUUID());
            h.assertTrue(goal != null && "hand".equals(goal.delivery()) && givenToPlayer(h, r) == DIAMONDS,
                    "Delivered '" + (goal == null ? "" : goal.delivery()) + "', with the player " + givenToPlayer(h, r) + ", kept " + r.c().keptForPlayer(Items.DIAMOND) + " | " + report(h, r));
        });
    }

    private static Rig unreachable(GameTestHelper h, boolean home, boolean full) { return unreachable(h, home, full, new ItemStack(Items.DIAMOND, DIAMONDS)); }

    /** The goal with the diamonds in the bag and the player in a bedrock box; with the home, a chest there (full, if asked) and another near him that is not of the home. */
    private static Rig unreachable(GameTestHelper h, boolean home, boolean full, ItemStack... diamonds) {
        ItemStack[] kit = supplies(32, 4);
        ItemStack[] bag = Arrays.copyOf(kit, kit.length + diamonds.length);
        System.arraycopy(diamonds, 0, bag, kit.length, diamonds.length);
        Rig r = rig(h, false, bag);
        h.setBlock(NEAR_CHEST, Blocks.CHEST);
        if (home) {
            h.setBlock(HOME_CHEST, Blocks.CHEST);
            if (full) {
                Container chest = (Container) h.getLevel().getBlockEntity(h.absolutePos(HOME_CHEST));
                for (int slot = 0; slot < chest.getContainerSize(); slot++) chest.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            BlockPos stand = h.absolutePos(HOME_CHEST.offset(0, 0, -1));
            r.p().teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
            h.assertTrue(CompanionEvents.executeAction(r.p(), "set_home", "", 1).success(), "SETUP: the home was not named");
        }
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            h.setBlock(BOX.offset(dx, -1, dz), Blocks.BEDROCK);
            h.setBlock(BOX.offset(dx, 2, dz), Blocks.BEDROCK);
            if (dx != 0 || dz != 0) { h.setBlock(BOX.offset(dx, 0, dz), Blocks.BEDROCK); h.setBlock(BOX.offset(dx, 1, dz), Blocks.BEDROCK); }
        }
        BlockPos inside = h.absolutePos(BOX);
        r.p().teleportTo(inside.getX() + .5, inside.getY(), inside.getZ() + .5);
        start(h, r, DIAMONDS);
        return r;
    }

    /** The goal must not stop; once the hand-over has begun its time is over at once (its clock is moved on, nothing else is). */
    private static void watch(GameTestHelper h, Rig r, boolean[] jumped) {
        h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
        if (!jumped[0] && CompanionAgenda.running(r.p().getUUID()) && r.c().hasActiveWorkOrder()) {
            jumped[0] = true;
            CompanionAgendaData.get(h.getLevel().getServer()).active(r.p().getUUID()).spendHandOverTime(HAND_OVER_TIME);
        }
    }

    /** A save and a load of the goals keep the done goal as it was: how the diamonds were delivered, and that the home was tried (after a reload the bag is not sent there again). */
    private static void survivesASave(GameTestHelper h, Rig r, String delivery, int homeTries) {
        var access = h.getLevel().registryAccess();
        var loaded = CompanionAgendaData.load(CompanionAgendaData.get(h.getLevel().getServer()).save(new CompoundTag(), access), access).active(r.p().getUUID());
        h.assertTrue(loaded != null && loaded.state() == CompanionAgenda.State.COMPLETED && delivery.equals(loaded.delivery()) && loaded.counter("handover:chest")[0] == homeTries,
                "The goal after a save and a load: " + (loaded == null ? "dropped" : loaded.state() + ", delivery '" + loaded.delivery() + "', home tries " + loaded.counter("handover:chest")[0]));
    }

    private static int diamonds(GameTestHelper h, BlockPos chest) {
        Container container = (Container) h.getLevel().getBlockEntity(h.absolutePos(chest));
        int n = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) if (container.getItem(slot).is(Items.DIAMOND)) n += container.getItem(slot).getCount();
        return n;
    }
}
