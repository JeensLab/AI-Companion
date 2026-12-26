package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.inventory.CompanionMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.*;

/**
 * The flow of the long goal find_diamonds around the mine step: the kit made before the first stair, a second step after the
 * supplies ran out, a step without new cells, a hand-over mid-tunnel and a death in the mine. Arenas as in CompanionDiamondGoalTests.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDiamondGoalFlowTests {
    private static final int TIMEOUT = 24000, EMPTY_BAG_TIMEOUT = 36000, WORN_USES_LEFT = 4, BREAD_GIVEN = 3, BENCH_DX = 3, STILL_TICKS = 2400, DARK_TICKS = 14000, ABSENT_TICKS = 400;
    private static final int TORCHES = 16, COAL = 16, STICKS = 48, TORCHES_TOPPED = 32, STONE_PICKAXES = 2, FAILURES = 3, DIAMONDS = 2;
    private static final int SPARE_PICKAXES = 6, PICKAXE_STICKS = 2, PICKAXE_STONE = 3, PICKAXES_MADE = 5, SPARE_DURABILITY = 60;

    @AfterBatch(batch = "flow_empty_bag") public static void afterEmptyBag(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "flow_second_step") public static void afterSecondStep(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "flow_failed_step") public static void afterFailedStep(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "flow_bread") public static void afterBread(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "flow_pickaxe") public static void afterPickaxe(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "flow_dark") public static void afterDark(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "flow_hand_over") public static void afterHandOver(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "flow_death") public static void afterDeath(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Bare hands and bread only; wood, coal and iron stand on the grass: the kit is made first, and only then is the first cell opened. */
    @GameTest(template = "marathon_cave", batch = "flow_empty_bag", timeoutTicks = EMPTY_BAG_TIMEOUT)
    public static void emptyBagGetsPickaxeTorchesAndStonePicksBeforeTheFirstStair(GameTestHelper h) {
        mountain(h, false);
        resources(h);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        c.setItem(0, new ItemStack(Items.BREAD, 8));
        Rig r = bind(h, c, 3);
        start(h, r, 1);
        long[] ready = {-1, -1, -1};
        boolean[] kitBench = {false};
        h.runAtTickTime(EMPTY_BAG_TIMEOUT - 5, () -> h.fail("Out of time, kit at " + Arrays.toString(ready) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            kitBench[0] |= !c.mineSite().kitBenches().isEmpty();
            if (ready[0] < 0 && count(c, Items.IRON_PICKAXE) >= 1) ready[0] = h.getTick();
            if (ready[1] < 0 && count(c, Items.TORCH) >= TORCHES) ready[1] = h.getTick();
            if (ready[2] < 0 && count(c, Items.STONE_PICKAXE) >= STONE_PICKAXES) ready[2] = h.getTick();
            if (c.mineSite().opened() == 0) return;
            h.assertTrue(ready[0] >= 0 && ready[1] >= 0 && ready[2] >= 0, "The first mine cell opened before the kit: iron pickaxe at " + ready[0]
                    + ", torches at " + ready[1] + ", stone pickaxes at " + ready[2] + " | " + report(h, r));
            h.assertTrue(kitBench[0], "The bench the goal set down for the kit was never recorded as the kit's | " + report(h, r));
            h.succeed();
        });
    }

    /**
     * Two worn stone pickaxes break on the first stairs: the supplies are topped up — the bench the goal takes from the world lets
     * the mine make its stone pickaxe on the spot, and the torches are made from the coal — and the step goes on down the same
     * staircase: the stands of the first step stay the prefix of the mine and the goal is never blocked.
     */
    @GameTest(template = "marathon_cave", batch = "flow_second_step", timeoutTicks = TIMEOUT)
    public static void aSecondStepAfterTheSuppliesRanOutTopsUpAndGoesDown(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack[] bag = {new ItemStack(Items.IRON_PICKAXE), worn(), worn(), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, TORCHES),
                new ItemStack(Items.COAL, COAL), new ItemStack(Items.STICK, STICKS), new ItemStack(Items.COBBLESTONE, 16)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        h.setBlock(new BlockPos(CENTER + BENCH_DX, GROUND + 1, CENTER), Blocks.CRAFTING_TABLE);
        Rig r = bind(h, c, 3);
        start(h, r, 1);
        int[] phase = {0}, deepest = {GROUND}, openedAfterFirst = {0};
        List<BlockPos> firstStands = new ArrayList<>();
        BlockPos[] entrance = {null};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time in phase " + phase[0] + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped in phase " + phase[0] + ": " + report(h, r));
            int y = rel(h, c.blockPosition()).getY();
            if (phase[0] == 0) {
                deepest[0] = Math.min(deepest[0], y);
                if (c.mineSite().opened() > 0 && count(c, Items.STONE_PICKAXE) == 0) {
                    entrance[0] = c.mineSite().entrance(); firstStands.addAll(c.mineSite().stands()); openedAfterFirst[0] = c.mineSite().opened(); phase[0] = 1;
                }
                return;
            }
            if (phase[0] == 1) {
                // PATH7: the bench the goal takes from the world lets the mine make its stone pickaxe on the spot, so the
                // top-up happens where he stands, not only on the surface; the step goes on with the new pickaxe and torches.
                if (count(c, Items.STONE_PICKAXE) < 1) return;
                h.assertTrue(count(c, Items.TORCH) >= TORCHES_TOPPED, "The torches were not topped up from the coal: " + count(c, Items.TORCH) + " | " + report(h, r));
                phase[0] = 2;
            }
            var stands = c.mineSite().stands();
            h.assertTrue(entrance[0].equals(c.mineSite().entrance()) && stands.size() >= firstStands.size() && stands.subList(0, firstStands.size()).equals(firstStands),
                    "A new staircase instead of the old one | " + report(h, r));
            if (y < GROUND) h.assertTrue(count(c, Items.TORCH) >= TORCHES && count(c, Items.STONE_PICKAXE) >= 1,
                    "Went down again with " + count(c, Items.TORCH) + " torches and " + count(c, Items.STONE_PICKAXE) + " stone pickaxes | " + report(h, r));
            if (y <= deepest[0] && c.mineSite().opened() > openedAfterFirst[0]) h.succeed();
        });
    }

    /** The stone pickaxes wear out down the stairs: with a bench, sticks and the stone he has dug he makes another one there and does not climb. */
    @GameTest(template = "marathon_cave", batch = "flow_pickaxe", timeoutTicks = TIMEOUT)
    public static void ranOutOfPickaxesCraftedOneOnTheSpot(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack[] bag = {new ItemStack(Items.IRON_PICKAXE), worn(), worn(), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, TORCHES),
                new ItemStack(Items.STONE_SWORD), new ItemStack(Items.STICK, 24), new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.CRAFTING_TABLE)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        Rig r = bind(h, c, 3);
        start(h, r, 1);
        boolean[] worked = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            int y = rel(h, c.blockPosition()).getY();
            if (c.mineSite().opened() > 0 && count(c, Items.STONE_PICKAXE) == 0) worked[0] = true;
            if (!worked[0]) return;
            h.assertTrue(y < GROUND, "Climbed to the surface for a stone pickaxe | " + report(h, r));
            if (count(c, Items.STONE_PICKAXE) > 0) h.succeed();
        });
    }

    /**
     * Four worn stone pickaxes do not last the wall, but the bag holds stone and sticks for six more: he makes them on the spot, never climbs
     * and never wears the iron pickaxe (kept for ore) beyond its spare durability.
     */
    @GameTest(template = "marathon_cave", batch = "flow_pickaxe", timeoutTicks = TIMEOUT)
    public static void aWallLongerThanTheStonePickaxesIsDugWithNewOnesAndTheIronOneStaysWhole(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack[] bag = {new ItemStack(Items.IRON_PICKAXE), worn(), worn(), worn(), worn(), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, 32),
                new ItemStack(Items.STONE_SWORD), new ItemStack(Items.STICK, SPARE_PICKAXES * PICKAXE_STICKS), new ItemStack(Items.COBBLESTONE, SPARE_PICKAXES * PICKAXE_STONE),
                new ItemStack(Items.CRAFTING_TABLE)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        Rig r = bind(h, c, 3);
        start(h, r, 1);
        int[] stone = {count(c, Items.STONE_PICKAXE)}, made = {0};
        boolean[] down = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, " + made[0] + " pickaxes made | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            int now = count(c, Items.STONE_PICKAXE);
            if (now > stone[0]) made[0] += now - stone[0];
            stone[0] = now;
            wearDown(c);
            if (c.mineSite().opened() == 0) return;
            int y = rel(h, c.blockPosition()).getY();
            // The first cell is dug from the surface: only a return to it after he went below is a climb.
            if (y < GROUND) down[0] = true;
            h.assertTrue(!down[0] || y < GROUND, "Climbed to the surface for pickaxes | " + report(h, r));
            for (int slot = 0; slot < c.getContainerSize(); slot++) {
                ItemStack iron = c.getItem(slot);
                if (iron.is(Items.IRON_PICKAXE)) h.assertTrue(iron.getDamageValue() <= SPARE_DURABILITY, "The iron pickaxe wore down to " + iron.getDamageValue() + " | " + report(h, r));
            }
            if (made[0] >= PICKAXES_MADE) h.succeed();
        });
    }

    /** Down the stairs with no torch and no coal to make one: he goes on in the dark or climbs, but never stands for minutes. */
    @GameTest(template = "marathon_cave", batch = "flow_dark", timeoutTicks = TIMEOUT)
    public static void outOfTorchesAtDepthHeKeepsWorkingOrLeaves(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack[] bag = {new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_PICKAXE, 4), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.TORCH, 32),
                new ItemStack(Items.BREAD, 16), new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.STICK, 8), new ItemStack(Items.CRAFTING_TABLE)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        Rig r = bind(h, c, 3);
        start(h, r, 1);
        int[] dark = {-1}, still = {0}, opened = {0};
        BlockPos[] at = {null};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            int y = rel(h, c.blockPosition()).getY();
            if (dark[0] < 0) {
                if (y > GROUND - 8) return;
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.TORCH)) c.setItem(slot, ItemStack.EMPTY);
                dark[0] = 0;
                return;
            }
            dark[0]++;
            BlockPos here = c.blockPosition();
            still[0] = here.equals(at[0]) && c.mineSite().opened() == opened[0] ? still[0] + 1 : 0;
            at[0] = here; opened[0] = c.mineSite().opened();
            h.assertTrue(still[0] < STILL_TICKS, "Stood for " + STILL_TICKS + " ticks at " + rel(h, here).toShortString() + " without torches | " + report(h, r));
            if (y >= GROUND || dark[0] > DARK_TICKS) h.succeed();
        });
    }

    /** Bedrock where the staircase would go: every step opens nothing, each one is a failure, and the third blocks the goal with a reason. */
    @GameTest(template = "tall_tree", batch = "flow_failed_step", timeoutTicks = TIMEOUT)
    public static void aStepWithoutNewCellsIsAFailure(GameTestHelper h) {
        Rig r = bare(h);
        CompanionEntity c = r.c();
        ItemStack[] kit = supplies(32, 4);
        for (int slot = 0; slot < kit.length; slot++) c.setItem(slot, kit[slot]);
        start(h, r, 1);
        boolean[] seen = new boolean[FAILURES + 1];
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, failures seen " + Arrays.toString(seen) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            var goal = goal(h, r);
            h.assertTrue(goal != null, "The goal is gone");
            int failures = goal.counter(goal.book().milestones().getLast().key())[1];
            if (failures >= 0 && failures < seen.length) seen[failures] = true;
            h.assertTrue(c.mineSite().opened() == 0 || goal.state() == CompanionAgenda.State.BLOCKED, "Cells opened in bedrock: " + c.mineSite().opened() + " | " + report(h, r));
            if (goal.state() != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(failures == FAILURES, "Blocked with " + failures + " failures counted, not " + FAILURES + " | " + report(h, r));
            h.assertTrue(seen[1] && seen[2], "The failures did not rise one step at a time: " + Arrays.toString(seen) + " | " + report(h, r));
            h.assertTrue(!goal.reason().isBlank(), "Blocked without a reason | " + report(h, r));
            h.succeed();
        });
    }

    /** The player asks for bread in the tunnel: he climbs, tosses it to the player's feet, goes back into the same tunnel and finishes the goal. */
    @GameTest(template = "marathon_cave", batch = "flow_bread", timeoutTicks = TIMEOUT)
    public static void handsOverBreadMidTunnelAndGoesBack(GameTestHelper h) {
        Rig r = rig(h, true, supplies(32, 4));
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS);
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), r.p().getUUID(), "diamond-bread", () -> false);
        CompletableFuture<?>[] order = {null};
        int[] tunnelBefore = {0}, highest = {0};
        BlockPos[] entrance = {null};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, order " + (order[0] == null ? "never given" : order[0].isDone() ? "done" : "running") + ", tossed " + tossed(h, r) + ", highest " + highest[0]
                + ", tunnels " + c.mineSite().tunnels().size() + ", advanced " + advanced(c) + " (before " + tunnelBefore[0] + "), same entrance " + (entrance[0] != null && entrance[0].equals(c.mineSite().entrance())) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            if (order[0] == null) {
                if (rel(h, c.blockPosition()).getY() != DIAMOND_FEET || advanced(c) < 1) return;
                tunnelBefore[0] = advanced(c); entrance[0] = c.mineSite().entrance();
                order[0] = CompanionPlanRunner.run(List.of(new PlannedAction("give_items", 0, BREAD_GIVEN, "minecraft:bread")), port);
                return;
            }
            if (!order[0].isDone()) highest[0] = Math.max(highest[0], rel(h, c.blockPosition()).getY());
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
        });
        h.succeedWhen(() -> {
            h.assertTrue(order[0] != null && order[0].isDone(), "The bread order is not finished");
            h.assertTrue(highest[0] >= GROUND, "He gave the bread without climbing, highest point " + highest[0] + " | " + report(h, r));
            int tossed = tossed(h, r);
            h.assertTrue(tossed == BREAD_GIVEN, "The bread that reached the player: " + tossed + " | " + report(h, r));
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED && givenToPlayer(h, r) >= DIAMONDS, "The goal did not go on after the hand-over | " + report(h, r));
            h.assertTrue(entrance[0].equals(c.mineSite().entrance()) && c.mineSite().tunnels().size() == 1 && advanced(c) >= tunnelBefore[0], "Not the same tunnel | " + report(h, r));
        });
    }

    /** The diamonds are already in his bag when the goal starts: he throws them to the player's feet, the goal ends only after that, and the kit stays with him. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void minedDiamondsAreHandedToThePlayerAndTheKitStays(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, with the player " + givenToPlayer(h, r) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            h.assertTrue(!c.mineSite().exists(), "He went to mine with the diamonds already in the bag | " + report(h, r));
            if (state(h, r) == CompanionAgenda.State.COMPLETED)
                h.assertTrue(count(c, Items.DIAMOND) == 0 && givenToPlayer(h, r) == DIAMONDS, "The goal ended with " + count(c, Items.DIAMOND) + " diamonds in his bag and "
                        + givenToPlayer(h, r) + " with the player | " + report(h, r));
        });
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
            h.assertTrue(count(c, Items.IRON_PICKAXE) >= 1 && count(c, Items.STONE_SWORD) >= 1 && count(c, Items.TORCH) >= TORCHES, "The kit went with the diamonds | bag: " + c.getStoredItemsSummary());
        });
    }

    /** The diamonds are in his bag but the iron pickaxe is gone: the mine is done, so he hands them over and makes no pickaxe for it. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void aBrokenPickaxeDoesNotReopenTheSupplyChainOnceTheDiamondsAreInTheBag(GameTestHelper h) {
        ItemStack[] bag = Arrays.stream(bagWithDiamonds()).filter(stack -> !stack.is(Items.IRON_PICKAXE)).toArray(ItemStack[]::new);
        Rig r = rig(h, false, bag);
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, with the player " + givenToPlayer(h, r) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(count(c, Items.IRON_PICKAXE) == 0 && !c.mineSite().exists(), "He went for a pickaxe or the mine again | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped | " + report(h, r));
        });
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
        });
    }

    /** The step ends neutrally right after the throw (the player's order holds the goal): the diamonds are gone from the bag, yet on «продолжай» the goal ends without a new mine. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void aNeutralFinishAfterTheThrowDoesNotSendHimToMineAgain(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS);
        long[] held = {-1};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, held at " + held[0] + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(!c.mineSite().exists(), "He went to mine after the throw | " + report(h, r));
            if (held[0] < 0 && givenToPlayer(h, r) > 0) {
                held[0] = h.getTick();
                CompanionEvents.executeAction(r.p(), "wait", "", 1);
            }
            if (held[0] >= 0 && h.getTick() == held[0] + 100) CompanionEvents.executeAction(r.p(), "goal_resume", "", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(held[0] >= 0 && state(h, r) == CompanionAgenda.State.COMPLETED, "Goal not completed after the hold | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && count(c, Items.DIAMOND) == 0 && !c.mineSite().exists(), "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND) + " | " + report(h, r));
        });
    }

    /** The player is dead and not back yet: nothing is thrown to the body, the goal is neither done nor blocked, and the hand-over comes once he is alive. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void aDeadPlayerIsWaitedForWithTheDiamonds(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS);
        r.p().setHealth(0);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            if (h.getTick() > ABSENT_TICKS) return;
            h.assertTrue(count(c, Items.DIAMOND) == DIAMONDS, "The diamonds left the bag with the player dead, state " + state(h, r) + " | " + report(h, r));
            h.assertTrue(state(h, r).outstanding() && state(h, r) != CompanionAgenda.State.BLOCKED, "The goal ended for a dead player | " + report(h, r));
            if (h.getTick() == ABSENT_TICKS) r.p().setHealth(r.p().getMaxHealth());
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > ABSENT_TICKS && state(h, r) == CompanionAgenda.State.COMPLETED, "Goal not completed after the player came back | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
        });
    }

    /** The player is in another dimension: the diamonds wait in the bag, the goal is not blocked, and the hand-over comes when he is back. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void anAbsentPlayerDoesNotBlockTheHandOver(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        var home = r.p().serverLevel();
        var away = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        h.assertTrue(away != null, "No second dimension to test with");
        start(h, r, DIAMONDS);
        r.p().teleportTo(away, c.getX(), 70, c.getZ(), 0, 0);
        boolean[] back = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            if (!back[0]) {
                h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped for an absent player | " + report(h, r));
                h.assertTrue(count(c, Items.DIAMOND) == DIAMONDS, "The diamonds left the bag with the player away | " + report(h, r));
                if (h.getTick() >= ABSENT_TICKS) { back[0] = true; r.p().teleportTo(home, c.getX() - 3, c.getY(), c.getZ() - 3, 0, 0); }
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(back[0] && state(h, r) == CompanionAgenda.State.COMPLETED, "Goal not completed after the player came back | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
        });
    }

    /** The player does not wait for the hand-over and takes the diamonds out of his bag himself: that is the delivery, the goal is done and no other mine is dug. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void theDiamondsThePlayerTakesFromTheBagHimselfEndTheGoal(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS);
        boolean[] taken = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, taken " + taken[0] + " | " + report(h, r)));
        h.onEachTick(() -> {
            if (!taken[0] && CompanionAgenda.running(r.p().getUUID())) { taken[0] = true; inBagWindow(r, menu -> click(menu, r, 0, DIAMONDS, ClickType.QUICK_MOVE)); }
            h.assertTrue(!c.mineSite().exists(), "He went to mine for diamonds the player already has | " + report(h, r));
        });
        h.succeedWhen(() -> {
            h.assertTrue(taken[0] && state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
        });
    }

    /**
     * Two of three taken from the bag on the way: the goal asks for one more, not for three, and a reload does not forget it. One put back is not with the
     * player any more. The rest is handed over as ever, and that ends the goal.
     */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void aPartTakenFromTheBagIsNotMinedAgain(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS + 1);
        inBagWindow(r, menu -> click(menu, r, 0, DIAMONDS, ClickType.QUICK_MOVE));
        h.assertTrue(stillWanted(h, r) == 1, "With " + DIAMONDS + " taken the goal still wants " + stillWanted(h, r));
        inBagWindow(r, menu -> {
            click(menu, r, CompanionMenu.PLAYER_START, DIAMONDS, ClickType.PICKUP);
            // The right button puts one of the two into his last slot, the other goes back to the player with the window.
            menu.clicked(CompanionMenu.PLAYER_START - 1, 1, ClickType.PICKUP, r.p());
        });
        h.assertTrue(stillWanted(h, r) == 2 && count(c, Items.DIAMOND) == 1, "With one put back the goal wants " + stillWanted(h, r) + ", in the bag " + count(c, Items.DIAMOND));
        // The third one, as if mined meanwhile.
        c.getItem(c.getContainerSize() - 1).grow(1);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> h.assertTrue(!c.mineSite().exists(), "He went to mine for diamonds the player already has | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS + 1 && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
        });
    }

    /** The two he has are thrown to the player at his word, not taken from the bag: the goal asks for one more all the same, and each diamond is counted once. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = TIMEOUT)
    public static void aPartGivenAtThePlayersWordIsNotMinedAgain(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS + 1);
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), r.p().getUUID(), "diamonds-by-word", () -> false);
        var order = CompanionPlanRunner.run(List.of(new PlannedAction("give_items", 0, 64, "minecraft:diamond")), port);
        boolean[] third = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, order done " + order.isDone() + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(!c.mineSite().exists(), "He went to mine for diamonds the player already has | " + report(h, r));
            if (third[0] || !order.isDone()) return;
            third[0] = true;
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS && stillWanted(h, r) == 1, "With " + givenToPlayer(h, r) + " given at his word the goal still wants " + stillWanted(h, r));
            // The third one, as if mined meanwhile.
            c.setItem(c.getContainerSize() - 1, new ItemStack(Items.DIAMOND));
        });
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS + 1 && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
        });
    }

    /** Two taken while he already digs for the third: the step under way counts what it dug, so the third one ends it and he digs for no more. */
    @GameTest(template = "marathon_cave", batch = "flow_hand_over", timeoutTicks = 3000)
    public static void whatIsTakenWhileHeDigsDoesNotLengthenTheDig(GameTestHelper h) {
        Rig r = rig(h, false, bagWithDiamonds());
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS + 1);
        boolean[] taken = {false};
        h.runAtTickTime(2995, () -> h.fail("Out of time, taken " + taken[0] + " | " + report(h, r)));
        h.onEachTick(() -> {
            if (taken[0] || c.mineSite().opened() == 0) return;
            taken[0] = true;
            inBagWindow(r, menu -> click(menu, r, 0, DIAMONDS, ClickType.QUICK_MOVE));
            // The third one, as if he had just dug it.
            c.setItem(c.getContainerSize() - 1, new ItemStack(Items.DIAMOND));
        });
        h.succeedWhen(() -> {
            h.assertTrue(taken[0] && state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) == DIAMONDS + 1 && count(c, Items.DIAMOND) == 0, "Diamonds: player " + givenToPlayer(h, r) + ", bag " + count(c, Items.DIAMOND));
        });
    }

    /** The player opens his bag, does this in it and closes it. */
    private static void inBagWindow(Rig r, Consumer<CompanionMenu> what) {
        CompanionMenu menu = new CompanionMenu(1, r.p().getInventory(), r.c());
        what.accept(menu);
        menu.removed(r.p());
    }

    /** A left click on the first slot from {@code from} on that holds this many diamonds. */
    private static void click(CompanionMenu menu, Rig r, int from, int diamonds, ClickType type) {
        for (int slot = from; slot < menu.slots.size(); slot++) {
            ItemStack stack = menu.getSlot(slot).getItem();
            if (stack.is(Items.DIAMOND) && stack.getCount() == diamonds) { menu.clicked(slot, 0, type, r.p()); return; }
        }
        throw new IllegalStateException("No " + diamonds + " diamonds in the window from slot " + from);
    }

    /** What the goal, saved and read again, asks the mine for. */
    private static int stillWanted(GameTestHelper h, Rig r) {
        var registries = h.getLevel().registryAccess();
        var saved = CompanionAgendaData.get(h.getLevel().getServer()).save(new CompoundTag(), registries);
        return CompanionAgendaData.load(saved, registries).active(r.p().getUUID()).book().milestones().getLast().count();
    }

    private static ItemStack[] bagWithDiamonds() {
        ItemStack[] kit = supplies(32, 4);
        ItemStack[] bag = Arrays.copyOf(kit, kit.length + 1);
        bag[kit.length] = new ItemStack(Items.DIAMOND, DIAMONDS);
        return bag;
    }

    /** The bread that lies near the player or is in his bag. */
    private static int tossed(GameTestHelper h, Rig r) {
        int tossed = 0;
        for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, r.p().getBoundingBox().inflate(8))) if (item.getItem().is(Items.BREAD)) tossed += item.getItem().getCount();
        for (int i = 0; i < r.p().getInventory().getContainerSize(); i++) if (r.p().getInventory().getItem(i).is(Items.BREAD)) tossed += r.p().getInventory().getItem(i).getCount();
        return tossed;
    }

    /** He dies in the tunnel: his things fall tagged as the owner's, another Oleg comes back and picks them up, and the goal is neither lost nor blocked. */
    @GameTest(template = "marathon_cave", batch = "flow_death", timeoutTicks = TIMEOUT)
    public static void deathInTheMineKeepsTheGoal(GameTestHelper h) {
        Rig r = rig(h, true, supplies(32, 4));
        CompanionEntity c = r.c();
        start(h, r, DIAMONDS);
        UUID[] oldId = {null};
        int[] fallen = {0};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, died " + (oldId[0] != null) + " | " + report(h, r)));
        h.onEachTick(() -> {
            if (oldId[0] != null || rel(h, c.blockPosition()).getY() != DIAMOND_FEET || advanced(c) < 1) return;
            oldId[0] = c.getUUID();
            c.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
            fallen[0] = belongings(h, r);
        });
        h.succeedWhen(() -> {
            h.assertTrue(oldId[0] != null && !c.isAlive(), "No death in the tunnel");
            h.assertTrue(fallen[0] > 0, "His things did not fall tagged as the owner's: " + fallen[0]);
            CompanionEntity back = CompanionEvents.getOwnedCompanion(r.p());
            h.assertTrue(back != null && !back.getUUID().equals(oldId[0]), "He did not come back");
            var goal = goal(h, r);
            h.assertTrue(goal != null && goal.deaths() == 1 && goal.state().outstanding() && goal.state() != CompanionAgenda.State.BLOCKED,
                    "The goal after the death: " + (goal == null ? "gone" : goal.state() + " deaths " + goal.deaths() + " '" + goal.reason() + "'"));
            h.assertTrue(goal.counter(goal.book().milestones().getLast().key())[1] == 0, "The death was counted as a failure of the mine");
            h.assertTrue(belongings(h, r) == 0 && count(back, Items.IRON_PICKAXE) >= 1, "His things are not picked up: " + belongings(h, r) + " | bag: " + back.getStoredItemsSummary());
        });
    }

    private static int belongings(GameTestHelper h, Rig r) {
        AABB arena = new AABB(h.absolutePos(BlockPos.ZERO).getCenter(), h.absolutePos(new BlockPos(SIZE, SIZE, SIZE)).getCenter()).inflate(SIZE);
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, arena,
                item -> item.getPersistentData().hasUUID("aicompanion:belongings") && item.getPersistentData().getUUID("aicompanion:belongings").equals(r.p().getUUID())).size();
    }

    /** Every stone pickaxe he holds, made on the spot too, is down to a few uses, so the wall outlasts any number of them made in one step. */
    private static void wearDown(CompanionEntity c) {
        for (ItemStack stack : c.getAllSlots()) {
            if (stack.is(Items.STONE_PICKAXE)) stack.setDamageValue(Math.max(stack.getDamageValue(), stack.getMaxDamage() - WORN_USES_LEFT));
        }
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (stack.is(Items.STONE_PICKAXE)) stack.setDamageValue(Math.max(stack.getDamageValue(), stack.getMaxDamage() - WORN_USES_LEFT));
        }
    }

    private static ItemStack worn() {
        ItemStack pickaxe = new ItemStack(Items.STONE_PICKAXE);
        pickaxe.setDamageValue(pickaxe.getMaxDamage() - WORN_USES_LEFT);
        return pickaxe;
    }

    /** South of the start, off the way north where the stairs go: three trunks, a stone outcrop with coal on its north face and iron on its west face. */
    private static void resources(GameTestHelper h) {
        for (int[] trunk : new int[][]{{18, 30}, {20, 34}, {16, 26}}) for (int y = GROUND + 1; y <= GROUND + 5; y++) h.setBlock(new BlockPos(trunk[0], y, trunk[1]), Blocks.OAK_LOG);
        for (int x = 30; x <= 35; x++) for (int z = 28; z <= 31; z++) for (int y = GROUND + 1; y <= GROUND + 4; y++) {
            boolean coal = z == 28 && x <= 35 && y <= GROUND + 3, iron = x == 30 && z >= 29 && z <= 30 && y <= GROUND + 2;
            h.setBlock(new BlockPos(x, y, z), coal ? Blocks.COAL_ORE : iron ? Blocks.IRON_ORE : Blocks.STONE);
        }
    }
}
