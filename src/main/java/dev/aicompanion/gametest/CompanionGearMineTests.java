package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.*;

/** Big goals that need diamonds or iron out of sight go down the mine for them (arenas of CompanionDiamondGoalTests). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGearMineTests {
    private static final String EMPTY = "Пусто. Алмазов 0, нужно 3, копаю дальше.";
    private static final int FEW_CELLS = 6, TIMEOUT = 24000, SHORT = 3000, ROCK_DEPTH = GROUND - 6;

    private CompanionGearMineTests() { }

    @AfterBatch(batch = "gear_mine_empty") public static void afterEmpty(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine") public static void afterMine(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_shut") public static void afterShut(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_death") public static void afterDeath(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_firstkit") public static void afterFirstKit(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_ownsteps") public static void afterOwnSteps(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_treeless") public static void afterTreeless(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_kitless") public static void afterKitless(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_findiron") public static void afterFindIron(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_hint") public static void afterHint(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_hungry") public static void afterHungry(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_hungry_diamond") public static void afterHungryDiamond(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_cap") public static void afterCap(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_paved") public static void afterPaved(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_below") public static void afterBelow(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_bucket") public static void afterBucket(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_wall") public static void afterWall(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_nocoal") public static void afterNoCoal(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_cobble") public static void afterCobble(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_lava") public static void afterLava(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_noiron") public static void afterNoIron(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "gear_mine_iron") public static void afterIron(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * No diamond in sight: the diamond gear goal goes down the mine, and the first three diamonds become the pickaxe before the rest is dug.
     * «Стой» in the mine holds it, «продолжай» takes it on.
     */
    @GameTest(template = "marathon_cave", batch = "gear_mine", timeoutTicks = TIMEOUT)
    public static void diamondGearGoesDownTheMineAndMakesThePickaxeFirst(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_INGOT, 4));
        Rig r = bind(h, c, 3);
        gear(h, r);
        int[] phase = {0};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time in phase " + phase[0] + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            var goal = goal(h, r);
            h.assertTrue(!goal.fallback(), "Fell back to iron | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (phase[0] == 0 && c.mineSite().opened() > 3) {
                CompanionEvents.executeAction(r.p(), "wait", "", 1);
                h.assertTrue(state(h, r) == CompanionAgenda.State.HELD, "«Стой» did not hold it | " + report(h, r));
                CompanionEvents.executeAction(r.p(), "goal_resume", "", 1);
                h.assertTrue(state(h, r) == CompanionAgenda.State.ACTIVE, "«Продолжай» did not take it on | " + report(h, r));
                phase[0] = 1;
            }
            if (phase[0] == 1 && count(c, Items.DIAMOND_PICKAXE) == 1) h.succeed();
        });
    }

    /** The trips for diamonds that dig and bring none are told with the count, once: another one with the same count says nothing new. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_empty", timeoutTicks = TIMEOUT)
    public static void anEmptyTripIsToldOnceWithTheCount(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_INGOT, 4));
        Rig r = bind(h, c, 3);
        gear(h, r);
        // The pickaxes are taken from him a few cells into each of two trips, so the trip ends with nothing, and given back for the next.
        int[] trips = {0}, dug = {0}, told = {0}, serial = {0}, after = {0};
        java.util.List<ItemStack> taken = new java.util.ArrayList<>();
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, trips " + trips[0] + " told " + told[0] + " | " + report(h, r)));
        h.onEachTick(() -> {
            if (c.autonomyLineSerial() != serial[0]) {
                serial[0] = c.autonomyLineSerial();
                if (EMPTY.equals(c.autonomyLine())) told[0]++;
            }
            h.assertTrue(told[0] <= 1, "Told again");
            boolean busy = c.isWorking() || c.isGatheringTask();
            if (taken.isEmpty() && busy && c.mineSite().openedTotal() > dug[0] + FEW_CELLS) {
                for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
                    if (c.getItemBySlot(slot).is(Items.IRON_PICKAXE) || c.getItemBySlot(slot).is(Items.STONE_PICKAXE)) { taken.add(c.getItemBySlot(slot)); c.setItemSlot(slot, ItemStack.EMPTY); }
                for (int i = 0; i < c.getContainerSize(); i++)
                    if (c.getItem(i).is(Items.IRON_PICKAXE) || c.getItem(i).is(Items.STONE_PICKAXE)) { taken.add(c.getItem(i)); c.setItem(i, ItemStack.EMPTY); }
            } else if (!taken.isEmpty() && !busy) {
                for (ItemStack stack : taken)
                    for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, stack); break; }
                taken.clear();
                dug[0] = c.mineSite().openedTotal();
                trips[0]++;
            }
            // The agenda judges a trip within a second of its end.
            if (trips[0] >= 2 && ++after[0] > 100) { h.assertTrue(told[0] == 1, "Not told: " + c.autonomyLine()); h.succeed(); }
        });
    }

    /** Bedrock under the grass: the mine refuses for good, and only then is the gear made of iron. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_shut", timeoutTicks = TIMEOUT)
    public static void ironOnlyAfterTheMineRefusedForGood(GameTestHelper h) {
        mountain(h, false);
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) h.setBlock(new BlockPos(x, GROUND - 1, z), Blocks.BEDROCK);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_INGOT, 32));
        Rig r = bind(h, c, 3);
        gear(h, r);
        // One step short of the most the goal takes: the first refusal of the mine is its last.
        goal(h, r).counter(CompanionAgenda.MINE_STEPS)[0] = CompanionAgenda.MAX_MINE_STEPS - 1;
        boolean[] mined = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            var goal = goal(h, r);
            mined[0] |= c.mineSite().opened() > 0; // the fall back counts the mine steps anew
            if (!goal.fallback()) return;
            h.assertTrue(mined[0], "Fell back to iron without going to the mine | " + report(h, r));
            if (state(h, r) != CompanionAgenda.State.COMPLETED) return;
            h.assertTrue(c.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "No iron set | " + report(h, r));
            h.succeed();
        });
    }

    /** He dies on the way down: the goal is kept, and the one who comes back takes it to the pickaxe. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_death", timeoutTicks = TIMEOUT)
    public static void aDeathInTheMineKeepsTheGearGoal(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_INGOT, 4));
        Rig r = bind(h, c, 3);
        gear(h, r);
        boolean[] died = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time, died=" + died[0] + " | " + report(h, r)));
        h.onEachTick(() -> {
            var goal = goal(h, r);
            h.assertTrue(goal.state().outstanding() && goal.state() != CompanionAgenda.State.BLOCKED && !goal.fallback(), "The goal was lost: " + report(h, r));
            CompanionEntity now = CompanionEvents.getOwnedCompanion(r.p());
            if (now == null || !now.isAlive()) return;
            if (!died[0] && c.mineSite().opened() > 3) { died[0] = true; c.kill(); return; }
            if (died[0] && count(now, Items.DIAMOND_PICKAXE) == 1) h.succeed();
        });
    }

    /** No food and no game: the gear goal stops and asks for food. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_hungry", timeoutTicks = SHORT + 100)
    public static void noFoodStopsTheGearGoalAndAsks(GameTestHelper h) { hungry(h, 0); }

    /** A diamond in the bag is no reason to hand anything over: a gear goal has nobody to give it to and stops the same way. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_hungry_diamond", timeoutTicks = SHORT + 100)
    public static void noFoodWithADiamondStopsTheGearGoalToo(GameTestHelper h) { hungry(h, 1); }

    /** The step that would be the last allowed brings diamonds: the trips without any are counted anew. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_cap", timeoutTicks = TIMEOUT)
    public static void aStepThatBringsDiamondsIsNotTheLast(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = miner(h, new ItemStack(Items.DIAMOND_PICKAXE));
        Rig r = bind(h, c, 3);
        gear(h, r);
        int[] seen = {0};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            var goal = goal(h, r);
            int[] steps = goal.counter(CompanionAgenda.MINE_STEPS);
            if (count(c, Items.DIAMOND) > 0) seen[0]++;
            if (seen[0] < 2) steps[0] = CompanionAgenda.MAX_MINE_STEPS - 1;
            h.assertTrue(!goal.fallback(), "Iron with diamonds coming | " + report(h, r));
            if (seen[0] > 0 && steps[0] < CompanionAgenda.MAX_MINE_STEPS - 1) h.succeed();
        });
    }

    /** A paved yard has no place for an entrance: the goal stops and says so, and keeps to its diamonds. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_paved", timeoutTicks = SHORT + 100)
    public static void noPlaceForTheEntranceStopsTheGoalAndKeepsTheDiamonds(GameTestHelper h) {
        mountain(h, false);
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.OAK_PLANKS);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE));
        Rig r = bind(h, c, 3);
        gear(h, r);
        h.runAtTickTime(SHORT, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(!goal(h, r).fallback(), "Iron for good after a passing refusal | " + report(h, r));
            if (state(h, r) == CompanionAgenda.State.BLOCKED) h.succeed();
        });
    }

    /** The mine gives up deep down: the iron is looked for on the surface, not from the tunnel. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_below", timeoutTicks = TIMEOUT)
    public static void aMineGivenUpDeepDownIsLeftForTheIron(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER + 4; x < CENTER + 8; x++) for (int z = CENTER - 6; z < CENTER + 6; z++) h.setBlock(new BlockPos(x, GROUND + 1, z), Blocks.IRON_ORE);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.COAL, 32));
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        Rig r = bind(h, c, 3);
        gear(h, r);
        goal(h, r).counter(CompanionAgenda.MINE_STEPS)[0] = CompanionAgenda.MAX_MINE_STEPS - 1;
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "Blocked at y=" + rel(h, c.blockPosition()).getY() + " | " + report(h, r));
            if (goal(h, r).fallback() && rel(h, c.blockPosition()).getY() > GROUND || state(h, r) == CompanionAgenda.State.COMPLETED) h.succeed();
        });
    }

    private static void hungry(GameTestHelper h, int diamonds) {
        mountain(h, false);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE));
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.BREAD)) c.setItem(i, diamonds == 0 ? ItemStack.EMPTY : new ItemStack(Items.DIAMOND, diamonds));
        Rig r = bind(h, c, 3);
        gear(h, r);
        h.runAtTickTime(SHORT, () -> h.fail("The goal goes round without food | " + report(h, r)));
        h.onEachTick(() -> {
            if (state(h, r) == CompanionAgenda.State.BLOCKED) h.succeed();
        });
    }

    /** No iron in sight at the pickaxe the diamonds need: the way to it is down the same mine. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_iron", timeoutTicks = TIMEOUT)
    public static void ironForThePickaxeIsDugWhenNoneIsInSight(GameTestHelper h) {
        mountain(h, false);
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) h.setBlock(new BlockPos(x, ROCK_DEPTH, z), Blocks.IRON_ORE);
        CompanionEntity c = miner(h, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.COAL, 16));
        Rig r = bind(h, c, 3);
        gear(h, r);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No iron pickaxe | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (count(c, Items.IRON_PICKAXE) == 1) h.succeed();
        });
    }

    /** The first way down for iron, from a bag with none of the kit: it is made up before the first cell is opened. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_firstkit", timeoutTicks = TIMEOUT)
    public static void theFirstTripForIronHasItsKit(GameTestHelper h) {
        mountain(h, false);
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) h.setBlock(new BlockPos(x, ROCK_DEPTH, z), Blocks.IRON_ORE);
        h.setDayTime(1000);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack[] bag = {new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.BREAD, 16), new ItemStack(Items.OAK_LOG, 16), new ItemStack(Items.COAL, 16),
                new ItemStack(Items.COBBLESTONE, 40), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.FURNACE)};
        for (int i = 0; i < bag.length; i++) c.setItem(i, bag[i]);
        Rig r = bind(h, c, 3);
        gear(h, r);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Never went down | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (c.mineSite().opened() == 0) return;
            h.assertTrue(count(c, Items.STONE_SWORD) > 0 && count(c, Items.STONE_PICKAXE) >= 2 && count(c, Items.TORCH) > 0, "Went down without the kit | " + report(h, r));
            h.succeed();
        });
    }

    /** «Добудь алмазы» with no iron pickaxe and no iron in sight: down for iron first, not to the diamonds past it. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_findiron", timeoutTicks = TIMEOUT)
    public static void diamondsWaitForTheirPickaxesIron(GameTestHelper h) {
        mountain(h, false);
        ironBesideTheStairs(h);
        CompanionEntity c = miner(h, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.COAL, 16));
        Rig r = bind(h, c, 3);
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", "find_diamonds", 3);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No iron pickaxe | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (count(c, Items.IRON_PICKAXE) == 1) { h.succeed(); return; }
            // The ore beside the stairs ends well above this height; far below it he is after the diamonds.
            h.assertTrue(rel(h, c.blockPosition()).getY() > 7 || count(c, Items.RAW_IRON) + count(c, Items.IRON_INGOT) >= 3,
                    "Gone past the iron | " + mine(h, c) + " | " + report(h, r));
        });
    }

    /** Diamond trips already made are not counted against the trips for iron: an empty first one stops nothing. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_ownsteps", timeoutTicks = TIMEOUT)
    public static void diamondTripsAreNotCountedAgainstTheIron(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = miner(h, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.COAL, 16));
        Rig r = bind(h, c, 3);
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", "find_diamonds", 3);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        goal(h, r).counter(CompanionAgenda.MINE_STEPS)[0] = 4;
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No trip for iron ended | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (goal(h, r).counter(CompanionAgenda.MINE_IRON)[0] == 0) return;
            var registries = h.getLevel().registryAccess();
            var saved = CompanionAgendaData.load(CompanionAgendaData.get(h.getLevel().getServer()).save(new net.minecraft.nbt.CompoundTag(), registries), registries);
            h.assertTrue(saved.active(r.p().getUUID()).counter(CompanionAgenda.MINE_IRON)[0] > 0, "The count of iron trips is not saved");
            h.succeed();
        });
    }

    /** Fed, with no tree and two made pickaxes, the least of the kit: he goes down for the iron with what he has. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_treeless", timeoutTicks = TIMEOUT)
    public static void aFedManWithNoTreeStillGoesDownForIron(GameTestHelper h) {
        Rig r = noTree(h, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE));
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Never went down | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (r.c().mineSite().opened() > 0) h.succeed();
        });
    }

    /** Short of the least of the kit he does not: he stops at the top, says that it is the tree, and counts no empty trip. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_kitless", timeoutTicks = TIMEOUT)
    public static void withNoTreeAndOnePickaxeHeStaysUpAndNamesTheTree(GameTestHelper h) {
        Rig r = noTree(h, new ItemStack(Items.STONE_PICKAXE));
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Neither down nor stopped | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(r.c().mineSite().opened() == 0, "Down without the kit | " + mine(h, r.c()) + " | " + report(h, r));
            if (state(h, r) != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(report(h, r).contains("дерева"), "The tree is not named: " + report(h, r));
            h.assertTrue(goal(h, r).counter(CompanionAgenda.MINE_IRON)[0] == 0, "A trip never made is counted");
            h.succeed();
        });
    }

    /** Fed, by day, iron beside the stairs to come, no tree and no sticks in the bag. */
    private static Rig noTree(GameTestHelper h, ItemStack... pickaxes) {
        mountain(h, false);
        ironBesideTheStairs(h);
        h.setDayTime(1000);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack[] bag = {new ItemStack(Items.BREAD, 16), new ItemStack(Items.COAL, 16), new ItemStack(Items.COBBLESTONE, 40), new ItemStack(Items.CRAFTING_TABLE)};
        for (int i = 0; i < bag.length; i++) c.setItem(i, bag[i]);
        for (int i = 0; i < pickaxes.length; i++) c.setItem(bag.length + i, pickaxes[i]);
        Rig r = bind(h, c, 3);
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", "find_diamonds", 3);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        return r;
    }

    /** An ordinary order for diamonds with none in sight names the words that send him down for them, and not with the mine off. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_hint", timeoutTicks = 2400)
    public static void noDiamondInSightNamesTheWayToTheMine(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE));
        Rig r = bind(h, c, 3);
        var order = CompanionEvents.executeAction(r.p(), "mine_ore", "diamond", 3);
        h.assertTrue(order.success(), "Refused: " + order.message());
        boolean[] shut = {false};
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder(), "Still looking");
            String said = c.getLastTaskResult();
            if (!shut[0]) {
                h.assertTrue(said.contains("«добудь 3 алмаза»"), "No way named: " + said);
                shut[0] = true;
                c.setDiamondMine(false);
                CompanionEvents.executeAction(r.p(), "mine_ore", "diamond", 3);
                h.fail("Looking again with the mine off");
            }
            h.assertTrue(!said.contains("шахту"), "The shut mine is offered: " + said);
        });
    }

    /**
     * The diamonds of the dragon goal are in, the bucket is next and no iron is in sight from the grass: he goes down his mine for it,
     * takes the ore he sees in the walls of the stairs and makes the bucket.
     */
    @GameTest(template = "marathon_cave", batch = "gear_mine_bucket", timeoutTicks = TIMEOUT)
    public static void ironForTheBucketIsGotFromTheMineAfterTheDiamonds(GameTestHelper h) {
        mountain(h, false);
        ironBesideTheStairs(h);
        CompanionEntity c = beforeTheBucket(h);
        Rig r = bind(h, c, 3);
        dragon(h, r);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No bucket | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + mine(h, c) + " | " + report(h, r));
            if (count(c, Items.BUCKET) + count(c, Items.WATER_BUCKET) == 0) return;
            // The iron cooking in his furnace is waited for, not dug a second time: most of the eight ores still stand.
            int left = 0;
            for (int i = 4; i < 12; i++) if (h.getBlockState(new BlockPos(CENTER + 1, GROUND + 1 - i, CENTER - i)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(left >= 4, "Dug for iron again while it cooked, ores left " + left + " | " + report(h, r));
            h.succeed();
        });
    }

    /** A trip whose kit cannot be made up (no coal for the torches) still goes down, instead of asking for the bucket again for ever. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_nocoal", timeoutTicks = TIMEOUT)
    public static void aKitThatFailsDoesNotKeepHimOffTheIron(GameTestHelper h) {
        mountain(h, false);
        // A sheet of ore across the mountain: the search for coal leaves him elsewhere, so the stairs may start anywhere.
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) h.setBlock(new BlockPos(x, ROCK_DEPTH, z), Blocks.IRON_ORE);
        CompanionEntity c = beforeTheBucket(h);
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).is(Items.COAL)) c.setItem(i, ItemStack.EMPTY);
            if (c.getItem(i).is(Items.TORCH)) c.setItem(i, new ItemStack(Items.TORCH, 16));
        }
        Rig r = bind(h, c, 3);
        dragon(h, r);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No iron | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (count(c, Items.RAW_IRON) >= 3) h.succeed();
        });
    }

    /** The cobblestone spent below on the way for the iron is topped up on the surface, not in the deepslate where the trip ended. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_cobble", timeoutTicks = TIMEOUT)
    public static void cobblestoneSpentBelowIsGotUpTop(GameTestHelper h) {
        mountain(h, false);
        for (int i = 15; i < 21; i++) h.setBlock(new BlockPos(CENTER + 1, GROUND + 1 - i, CENTER - i), Blocks.IRON_ORE);
        CompanionEntity c = beforeTheBucket(h);
        Rig r = bind(h, c, 3);
        dragon(h, r);
        boolean[] spent = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No bucket, spent=" + spent[0] + " | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (!spent[0] && c.mineSite().opened() > 10) {
                spent[0] = true;
                for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.COBBLESTONE)) c.setItem(i, ItemStack.EMPTY);
                for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, new ItemStack(Items.COBBLESTONE, 40)); break; }
            }
            if (count(c, Items.BUCKET) + count(c, Items.WATER_BUCKET) > 0 && count(c, Items.COBBLESTONE) >= 64) h.succeed();
        });
    }

    /** Iron in sight that he will not take (over lava) is no iron: the way to it is down the mine all the same. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_lava", timeoutTicks = TIMEOUT)
    public static void ironOverLavaSendsHimDownToo(GameTestHelper h) {
        mountain(h, false);
        ironBesideTheStairs(h);
        h.setBlock(new BlockPos(CENTER + 8, GROUND, CENTER), Blocks.LAVA);
        h.setBlock(new BlockPos(CENTER + 8, GROUND + 1, CENTER), Blocks.IRON_ORE);
        CompanionEntity c = beforeTheBucket(h);
        Rig r = bind(h, c, 3);
        dragon(h, r);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No bucket | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (count(c, Items.BUCKET) + count(c, Items.WATER_BUCKET) > 0) h.succeed();
        });
    }

    /** No iron anywhere: after a few empty trips the goal stops and says that it found none. */
    @GameTest(template = "marathon_cave", batch = "gear_mine_noiron", timeoutTicks = TIMEOUT)
    public static void noIronBelowStopsTheGoalAndSaysSo(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = beforeTheBucket(h);
        // The bow is made already: nothing is left that does not wait for the iron (#274: else the goal goes round to it).
        c.setItem(25, new ItemStack(Items.BOW)); c.setItem(26, new ItemStack(Items.ARROW, 64)); c.setItem(24, new ItemStack(Items.ARROW, 32));
        Rig r = bind(h, c, 3);
        dragon(h, r);
        // Some of the empty trips are spent already: a whole set of them is longer than a test may run.
        goal(h, r).counter(CompanionAgenda.MINE_IRON)[0] = 3;
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Still going round | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            if (state(h, r) != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(goal(h, r).reason().contains("Принеси"), "Stopped with no plain word: " + report(h, r));
            h.succeed();
        });
    }

    /** The dragon goal with everything up to the bucket in hand. */
    private static CompanionEntity beforeTheBucket(GameTestHelper h) {
        CompanionEntity c = miner(h, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.COOKED_BEEF, 16),
                new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.COAL, 16));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        return c;
    }

    /** On the way down for diamonds the iron in the walls is taken too, for the stages still ahead (flint and steel, the bucket). */
    @GameTest(template = "marathon_cave", batch = "gear_mine_wall", timeoutTicks = TIMEOUT)
    public static void ironInTheWallsIsTakenForTheStagesAhead(GameTestHelper h) {
        mountain(h, true);
        ironBesideTheStairs(h);
        CompanionEntity c = miner(h, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.COAL, 16));
        Rig r = bind(h, c, 3);
        dragon(h, r);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("No diamonds | " + mine(h, c) + " | " + report(h, r)));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (count(c, Items.DIAMOND) < 3 && count(c, Items.DIAMOND_PICKAXE) == 0) return;
            h.assertTrue(count(c, Items.RAW_IRON) >= 4, "Passed the iron by: " + count(c, Items.RAW_IRON) + " | " + mine(h, c) + " | " + report(h, r));
            h.succeed();
        });
    }

    /** Ore in the side wall of the stairs that go north from the middle: seen once the step beside it is open, never from the grass. */
    private static void ironBesideTheStairs(GameTestHelper h) {
        for (int i = 4; i < 12; i++) h.setBlock(new BlockPos(CENTER + 1, GROUND + 1 - i, CENTER - i), Blocks.IRON_ORE);
    }

    private static String mine(GameTestHelper h, CompanionEntity c) {
        var site = c.mineSite();
        return !site.exists() ? "no mine" : "entrance " + rel(h, site.entrance()).toShortString() + " " + site.stairDirection()
                + " stands " + site.stands().stream().limit(14).map(pos -> rel(h, pos).toShortString()).toList();
    }

    private static void dragon(GameTestHelper h, Rig r) {
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", "defeat_ender_dragon", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
    }

    /** A miner with the kit of a trip in the bag, on the grass. */
    private static CompanionEntity miner(GameTestHelper h, ItemStack... first) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack[] kit = {new ItemStack(Items.BREAD, 16), new ItemStack(Items.TORCH, 64), new ItemStack(Items.STONE_PICKAXE, 1), new ItemStack(Items.STONE_PICKAXE),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE),
                new ItemStack(Items.STONE_SWORD), new ItemStack(Items.STICK, 32), new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.CRAFTING_TABLE),
                new ItemStack(Items.FURNACE)};
        int slot = 0;
        for (ItemStack stack : first) c.setItem(slot++, stack);
        for (ItemStack stack : kit) c.setItem(slot++, stack);
        return c;
    }

    private static void gear(GameTestHelper h, Rig r) {
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", "gear_up", 2);
        h.assertTrue(result.success(), "Goal not accepted: " + result.message());
    }

    private static CompanionAgendaData.Goal goal(GameTestHelper h, Rig r) {
        return CompanionAgendaData.get(h.getLevel().getServer()).active(r.p().getUUID());
    }
}
