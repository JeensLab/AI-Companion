package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import dev.aicompanion.entity.CompanionMilestones;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionPlaybooks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The long goal find_diamonds (count N in the tier slot of the goal) run by the agenda. Arena as in the retreat tests: origin at
 * Y -60, the mountain of 48x48 with the grass at Y 21, Oleg picks NORTH from (24,22,24), the first tunnel runs north at feet level
 * Y 2 and the strip of diamond ore lies under it at z=1, x 22..25.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDiamondGoalTests {
    private static final String GOAL = "find_diamonds", RETREATED = "отступил";
    static final int SIZE = 48, CENTER = 24, GROUND = 21, DEEPSLATE_TOP = 8, DIAMOND_FEET = 2;
    private static final int STRIP_Z = 1, STRIP_X0 = 22, STRIP_X1 = 25;
    private static final int TIMEOUT = 24000, SAVE_TIMEOUT = 100, FIGHT_DEADLINE = 600, RETARGET_EVERY = 20, FORCED_RETREATS = 3, NEW_CELLS = 3;
    private static final int ROOF_HEIGHT = 3, ROOF_REACH = 2;
    private static final float LOW = 7;
    private static final int DEFEND_TICKS = 200;

    @AfterBatch(batch = "diamond_goal_ends") public static void afterEnds(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "diamond_goal_underfoot") public static void afterUnderfoot(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    private static long topUpClock;
    /** The top-up of the kit is a daylight scene: at dusk the night rule sends him down with what he has, and this test is about the full kit. */
    @BeforeBatch(batch = "diamond_goal_top_up") public static void dayForTopUp(ServerLevel level) { topUpClock = level.getDayTime(); level.setDayTime(1000); }
    @AfterBatch(batch = "diamond_goal_top_up") public static void afterTopUp(ServerLevel level) { level.setDayTime(topUpClock); CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "diamond_goal_progress") public static void afterProgress(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "diamond_goal_save") public static void afterSave(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "diamond_goal_switch") public static void afterSwitch(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "diamond_goal_fight") public static void afterFight(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "diamond_goal_sword") public static void afterSword(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    record Rig(CompanionEntity c, ServerPlayer p) { }

    /** Everything the goal needs is in the bag: the goal has nothing to prepare and goes straight down; two diamonds come from the strip. */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_ends", timeoutTicks = TIMEOUT)
    public static void findDiamondsGoalEndsWithTheDiamondsInTheBag(GameTestHelper h) {
        Rig r = rig(h, true, supplies(32, 4));
        start(h, r, 2);
        boolean[] dug = {false};
        h.onEachTick(() -> {
            CompanionEntity c = r.c();
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            dug[0] |= c.mineSite().exists() && advanced(c) >= 1;
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.succeedWhen(() -> {
            CompanionEntity c = CompanionEvents.getOwnedCompanion(r.p());
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) >= 2 && count(c, Items.DIAMOND) == 0, "The goal is done but the player has " + givenToPlayer(h, r) + " of 2 diamonds, the bag " + count(c, Items.DIAMOND) + " | " + report(h, r));
            h.assertTrue(dug[0] && goal(h, r).resultCount() >= 1,
                    "No dig_for_diamonds step behind the goal: dug " + dug[0] + " | " + report(h, r));
        });
    }

    /**
     * The only ore of the arena lies under the tunnel floor at the stand the third advance of the first tunnel ends on, (24,2,1):
     * nothing but the look after that advance can find it, and from there it is under his feet.
     */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_underfoot", timeoutTicks = TIMEOUT)
    public static void takesTheOnlyOreRightUnderHisFeet(GameTestHelper h) {
        Rig r = rig(h, false, supplies(32, 4));
        h.setBlock(new BlockPos(CENTER, DIAMOND_FEET - 1, STRIP_Z), Blocks.DEEPSLATE_DIAMOND_ORE);
        CompanionEntity c = r.c();
        start(h, r, 1);
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) >= 1, "No diamond for the player | " + report(h, r));
        });
    }

    /** Ticket 124: the rest of the bag is bread, nothing in it to throw out or put away for the diamond. The goal stops on the first full trip and says why, not a trip after a trip. */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_ends", timeoutTicks = TIMEOUT)
    public static void aBagFullOfWhatHeKeepsStopsTheGoalAfterOneTrip(GameTestHelper h) {
        Rig r = rig(h, true, supplies(32, 4));
        CompanionEntity c = r.c();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Items.BREAD, 64));
        start(h, r, 1);
        java.util.Set<Long> trips = new java.util.HashSet<>();
        h.onEachTick(() -> { if (c.isWorking()) trips.add(c.activeWorkId()); });
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.BLOCKED && goal(h, r).reason().contains("Сумка полна"), "The goal has not stopped on the full bag | " + report(h, r));
            h.assertTrue(trips.size() == 1, "Trips down with the full bag: " + trips.size() + " | " + report(h, r));
        });
    }

    /**
     * The first diamond's drop is taken away the moment it appears, as a pickup that gave up would leave it: the strip is still
     * ahead of him, and the goal must go on to the next ore and not stop with the tunnels walked.
     */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_underfoot", timeoutTicks = TIMEOUT)
    public static void goesOnToTheStripWhenTheFirstDropIsLost(GameTestHelper h) {
        Rig r = rig(h, true, supplies(32, 4));
        start(h, r, 2);
        boolean[] lost = {false};
        h.onEachTick(() -> {
            if (!lost[0]) {
                for (ItemEntity drop : h.getLevel().getEntities(EntityTypeTest.forClass(ItemEntity.class), h.getBounds(), e -> e.getItem().is(Items.DIAMOND))) {
                    drop.discard();
                    lost[0] = true;
                    break;
                }
            }
            h.assertTrue(r.c().isAlive(), "Died at " + rel(h, r.c().blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(lost[0], "No diamond drop ever appeared | " + report(h, r));
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + report(h, r));
            h.assertTrue(givenToPlayer(h, r) >= 2, "Only " + givenToPlayer(h, r) + " of 2 diamonds reached the player | " + report(h, r));
        });
    }

    /** Two torches, coal and sticks, no sword: the torches (all the coal makes) and a stone sword are made on the surface, and only then does the first step go down. */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_top_up", timeoutTicks = TIMEOUT)
    public static void topsUpTorchesOnTheSurfaceBeforeTheNextStep(GameTestHelper h) {
        ItemStack[] bag = {new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, 2), new ItemStack(Items.COAL, 8), new ItemStack(Items.STICK, 9),
                new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.CRAFTING_TABLE)};
        Rig r = rig(h, true, bag);
        h.setBlock(new BlockPos(CENTER + 3, GROUND + 1, CENTER), Blocks.CRAFTING_TABLE);
        start(h, r, 1);
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Never went down | " + report(h, r)));
        h.onEachTick(() -> {
            CompanionEntity c = r.c();
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (rel(h, c.blockPosition()).getY() >= GROUND) return;
            int torches = count(c, Items.TORCH);
            h.assertTrue(torches >= 16, "Went down with " + torches + " torches, nothing topped up on the surface | " + report(h, r));
            h.assertTrue(swords(c) > 0, "Went down without a sword, he would fight with his pickaxes | " + report(h, r));
            h.assertTrue(c.mineSite().exists(), "Below the surface without a mine | " + report(h, r));
            h.succeed();
        });
    }

    /**
     * Each step is cut short in the tunnel (a mob's blow drops his health to 7, he retreats, rests, says so) after it opened new cells and found no
     * diamonds: three such steps in a row are progress, not three failures, and a fourth step starts.
     */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_progress", timeoutTicks = TIMEOUT)
    public static void aStepWithNewCellsButNoDiamondsIsProgress(GameTestHelper h) {
        ItemStack[] bag = supplies(32, 4);
        // Three forced retreats eat six loaves: with fewer than FOOD_MIN left the next step would hinge on game near the test, which a long run does not have.
        for (ItemStack stack : bag) if (stack.is(Items.BREAD)) stack.setCount(12);
        Rig r = rig(h, false, bag);
        start(h, r, 16);
        long[] step = {0};
        int[] base = {0}, retreats = {0};
        boolean[] hurt = {false};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time: " + retreats[0] + " retreated steps | " + report(h, r)));
        h.onEachTick(() -> {
            CompanionEntity c = r.c();
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "Blocked after " + retreats[0] + " retreated steps with new cells | " + report(h, r));
            long id = c.activeWorkId();
            if (id != 0 && id != step[0]) {
                if (retreats[0] > 0) {
                    var goal = CompanionAgenda.goal(h.getLevel().getServer(), r.p().getUUID());
                    int[] counter = goal.counter(goal.book().milestones().getLast().key());
                    h.assertTrue(counter[1] == 0, "A step with new cells was counted as a failure (" + counter[1] + ") | " + report(h, r));
                    if (retreats[0] >= FORCED_RETREATS) { h.succeed(); return; }
                }
                step[0] = id; base[0] = c.mineSite().opened(); hurt[0] = false;
            }
            if (id == step[0] && !hurt[0] && c.mineSite().exists() && c.mineSite().opened() >= base[0] + NEW_CELLS) { c.setHealth(LOW); c.setLastHurtByMob(EntityType.ZOMBIE.create(h.getLevel())); hurt[0] = true; }
            CompanionActionResult result = hurt[0] ? c.workResult(step[0]) : null;
            if (result != null && !result.message().contains(RETREATED)) h.fail("The cut step did not end as a retreat: " + result.message() + " | " + report(h, r));
            if (result != null && hurt[0]) { retreats[0]++; hurt[0] = false; step[0] = -1; }
        });
    }

    /** The diamond mine switched off in the behaviour settings: the goal is not taken and he says why; switched on, it is. */
    @GameTest(template = "tall_tree", batch = "diamond_goal_switch", timeoutTicks = SAVE_TIMEOUT)
    public static void theDiamondGoalDoesNotStartWhileTheMineIsOff(GameTestHelper h) {
        Rig r = bare(h);
        r.c().setDiamondMine(false);
        var refused = CompanionEvents.executeAction(r.p(), "pursue_goal", GOAL, 3);
        h.assertTrue(refused.status() != CompanionActionResult.Status.ACCEPTED && refused.message().contains("выключена"), "The goal was taken with the mine off: " + refused.status() + " " + refused.message());
        h.assertTrue(goal(h, r) == null, "A goal was recorded with the mine off");
        r.c().setDiamondMine(true);
        start(h, r, 3);
        h.succeed();
    }

    /** A save and a load keep the diamond count; an old record of another playbook loads as before and a count out of range does not. */
    @GameTest(template = "tall_tree", batch = "diamond_goal_save", timeoutTicks = SAVE_TIMEOUT)
    public static void diamondGoalSurvivesSaveAndLoad(GameTestHelper h) {
        Rig r = bare(h);
        start(h, r, 5);
        var access = h.getLevel().registryAccess();
        CompoundTag saved = CompanionAgendaData.get(h.getLevel().getServer()).save(new CompoundTag(), access);
        var loaded = CompanionAgendaData.load(saved, access).active(r.p().getUUID());
        h.assertTrue(loaded != null && loaded.id().equals(goal(h, r).id()) && loaded.playbook().equals(GOAL) && loaded.tier() == 5 && loaded.state() == CompanionAgenda.State.ACTIVE,
                "The goal did not survive a save: " + (loaded == null ? "dropped" : loaded.playbook() + " " + loaded.tier() + " " + loaded.state()));
        h.assertTrue(loaded.book() != null && loaded.book().id().equals(GOAL) && loaded.book().milestones().size() == 2, "The loaded goal lost its book");
        // An old save: the same record under another playbook and its own tier, as the other goals were written before.
        for (int i = 0; i < saved.getList("Active", 10).size(); i++) { saved.getList("Active", 10).getCompound(i).putString("Playbook", "gear_up"); saved.getList("Active", 10).getCompound(i).putInt("Tier", 2); }
        var old = CompanionAgendaData.load(saved, access).active(r.p().getUUID());
        h.assertTrue(old != null && old.playbook().equals("gear_up") && old.tier() == 2, "An old gear_up record changed: " + (old == null ? "dropped" : old.playbook() + " " + old.tier()));
        for (int i = 0; i < saved.getList("Active", 10).size(); i++) { saved.getList("Active", 10).getCompound(i).putString("Playbook", GOAL); saved.getList("Active", 10).getCompound(i).putInt("Tier", 17); }
        h.assertTrue(CompanionAgendaData.load(saved, access).active(r.p().getUUID()) == null, "A diamond count of 17 was loaded");
        h.succeed();
    }

    /** A zombie comes at him in the tunnel far from the player: the agenda does not cancel the step, he fights it off, and the goal goes on to the diamonds. */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_fight", timeoutTicks = TIMEOUT)
    public static void aFightInHisOwnExpeditionDoesNotCancelTheGoalStep(GameTestHelper h) {
        Rig r = rig(h, true, supplies(32, 4));
        start(h, r, 2);
        Zombie[] zombie = {null};
        long[] spawnedAt = {-1}, step = {0};
        int[] hits = {0};
        float[] zombieHp = {0};
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time | zombie " + (zombie[0] == null ? "never spawned" : "hp " + zombie[0].getHealth()) + " | " + report(h, r)));
        h.onEachTick(() -> {
            CompanionEntity c = r.c();
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(h, r));
            if (zombie[0] == null) {
                if (rel(h, c.blockPosition()).getY() != DIAMOND_FEET || advanced(c) < 1) return;
                BlockPos behind = rel(h, c.mineSite().foot());
                zombie[0] = h.spawn(EntityType.ZOMBIE, behind.getX(), DIAMOND_FEET, behind.getZ());
                zombie[0].setPersistenceRequired();
                spawnedAt[0] = h.getTick(); step[0] = c.activeWorkId(); zombieHp[0] = zombie[0].getHealth();
                return;
            }
            if (zombie[0].getHealth() < zombieHp[0]) hits[0]++;
            zombieHp[0] = zombie[0].getHealth();
            if (!zombie[0].isAlive()) return;
            if (zombie[0].getTarget() == null && h.getTick() % RETARGET_EVERY == 0) zombie[0].setTarget(c);
            h.assertTrue(c.workResult(step[0]) == null && c.activeWorkId() == step[0], "The step " + step[0] + " ended during the fight, now work " + c.activeWorkId() + " | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.PAUSED_DANGER, "The agenda paused the goal for the fight | " + report(h, r));
            h.assertTrue(h.getTick() - spawnedAt[0] <= FIGHT_DEADLINE, "The zombie was not dead in " + FIGHT_DEADLINE + " ticks (hp " + zombie[0].getHealth() + ") | " + report(h, r));
        });
        h.succeedWhen(() -> {
            h.assertTrue(zombie[0] != null && !zombie[0].isAlive(), "No fight yet");
            CompanionEntity c = CompanionEvents.getOwnedCompanion(r.p());
            h.assertTrue(hits[0] > 0 && swordWear(c) == hits[0], "The sword struck " + swordWear(c) + " of " + hits[0] + " blows, the rest went with a pickaxe | " + report(h, r));
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED && givenToPlayer(h, r) >= 2, "The goal did not go on after the fight | " + report(h, r));
        });
    }

    /** Without a sword he makes one before the step: iron when two ingots are at hand, else stone; a wooden one does not count. */
    @GameTest(template = "tall_tree", batch = "diamond_goal_sword", timeoutTicks = SAVE_TIMEOUT)
    public static void theMineStepMakesASwordWhenHeHasNone(GameTestHelper h) {
        Rig r = bare(h);
        CompanionEntity c = r.c();
        h.assertTrue("minecraft:stone_sword".equals(swordStep(c)), "Empty bag: " + swordStep(c));
        c.setItem(0, new ItemStack(Items.WOODEN_SWORD));
        h.assertTrue("minecraft:stone_sword".equals(swordStep(c)), "Wooden sword: " + swordStep(c));
        c.setItem(1, new ItemStack(Items.IRON_INGOT, 2));
        h.assertTrue("minecraft:iron_sword".equals(swordStep(c)), "Two iron ingots: " + swordStep(c));
        c.setItem(2, new ItemStack(Items.STONE_SWORD));
        h.assertTrue(swordStep(c) == null, "A stone sword in the bag: " + swordStep(c));
        c.setItem(2, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        h.assertTrue(swordStep(c) == null, "A diamond sword in hand: " + swordStep(c));
        c.mineSite().start(c.blockPosition().above(20), net.minecraft.core.Direction.NORTH);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        h.assertTrue(swordStep(c) == null, "Down in his mine with a diamond sword the mine step still asks for one: " + swordStep(c));
        h.succeed();
    }

    /** The charcoal for the torches took all the wood, and the second pickaxe was one board short: with no coal in the bag the pickaxes come first. */
    @GameTest(template = "tall_tree", batch = "diamond_goal_sword", timeoutTicks = SAVE_TIMEOUT)
    public static void withNoCoalThePickaxesOfTheKitComeBeforeTheTorches(GameTestHelper h) {
        CompanionEntity c = bare(h).c();
        c.setItem(0, new ItemStack(Items.OAK_LOG, 11));
        List<String> kit = mineSteps(c).stream().map(CompanionMilestones.Step::item).toList();
        h.assertTrue(kit.indexOf("minecraft:stone_pickaxe") == 0 && kit.indexOf("minecraft:torch") == 1, "With no coal: " + kit);
        c.setItem(1, new ItemStack(Items.COAL, 8));
        kit = mineSteps(c).stream().map(CompanionMilestones.Step::item).toList();
        h.assertTrue(kit.indexOf("minecraft:torch") == 0 && kit.indexOf("minecraft:stone_pickaxe") == 1, "With coal: " + kit);
        h.succeed();
    }

    /** After a death he comes back to his things down in the mine with nothing in the bag: the mine step makes the sword before the dig, as on the surface. */
    @GameTest(template = "tall_tree", batch = "diamond_goal_sword", timeoutTicks = SAVE_TIMEOUT)
    public static void afterADeathDownInTheMineTheStepMakesTheSwordBeforeTheDig(GameTestHelper h) {
        Rig r = bare(h);
        CompanionEntity c = r.c();
        c.mineSite().start(c.blockPosition().above(20), net.minecraft.core.Direction.NORTH);
        h.assertTrue("minecraft:stone_sword".equals(swordStep(c)), "Down in his mine with an empty bag the plan has no sword: " + mineSteps(c));
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        h.assertTrue("minecraft:iron_sword".equals(swordStep(c)), "Two iron ingots down in the mine: " + mineSteps(c));
        c.setItem(0, ItemStack.EMPTY);
        c.setItem(1, new ItemStack(Items.STONE_SWORD));
        h.assertTrue(swordStep(c) == null, "A stone sword in the bag down in the mine: " + mineSteps(c));
        h.succeed();
    }

    /** The kit of a trip for the first iron pickaxe spends none of its iron on a sword or a shield; with the pickaxe made, it does as before. */
    @GameTest(template = "tall_tree", batch = "diamond_goal_sword", timeoutTicks = SAVE_TIMEOUT)
    public static void theKitOfTheFirstIronTripKeepsThePickaxesIron(GameTestHelper h) {
        CompanionEntity c = bare(h).c();
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        c.setItem(1, new ItemStack(Items.FURNACE));
        c.setItem(2, new ItemStack(Items.OAK_LOG, 8));
        var trip = new CompanionMilestones.Milestone("expedition:iron", CompanionMilestones.Kind.EXPEDITION, null, null, Items.RAW_IRON, 3, "iron", true, false);
        var all = CompanionPlaybooks.of(GOAL, 3).milestones();
        List<String> first = trip.method(CompanionFacts.of(c), false, all).stream().map(CompanionMilestones.Step::item).toList();
        h.assertTrue(first.contains("minecraft:stone_sword") && !first.contains("minecraft:iron_sword") && !first.contains("minecraft:shield"),
                "The kit spends the pickaxe's iron: " + first);
        c.setItem(3, new ItemStack(Items.IRON_PICKAXE));
        List<String> later = trip.method(CompanionFacts.of(c), false, all).stream().map(CompanionMilestones.Step::item).toList();
        h.assertTrue(later.contains("minecraft:iron_sword"), "With the pickaxe made the sword is no longer of iron: " + later);
        h.succeed();
    }

    /** Down in the mine nothing is planned but the dig, so a meal eaten there sends him on, not up; on the surface the kit is topped up in full. */
    @GameTest(template = "tall_tree", batch = "diamond_goal_sword", timeoutTicks = SAVE_TIMEOUT)
    public static void ateFoodUndergroundTheNextStepGoesDown(GameTestHelper h) {
        Rig r = bare(h);
        CompanionEntity c = r.c();
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.BREAD, 3));
        c.setItem(2, new ItemStack(Items.STONE_SWORD));
        underRoof(h, c, () -> {
            c.mineSite().start(c.blockPosition().above(20), net.minecraft.core.Direction.NORTH);
            List<CompanionMilestones.Step> down = mineSteps(c);
            h.assertTrue(down.size() == 1 && down.getFirst().type().equals("dig_for_diamonds"), "Underground with three bread the plan was " + down);
            c.mineSite().clear();
            List<String> kit = mineSteps(c).stream().map(CompanionMilestones.Step::item).toList();
            for (String needed : List.of("minecraft:torch", "minecraft:stone_pickaxe", "minecraft:crafting_table", "minecraft:stick", "minecraft:cobblestone"))
                h.assertTrue(kit.contains(needed), "On the surface the kit lacks " + needed + ": " + kit);
        });
    }

    /** Runs the checks once rock hides the sky from him: height alone is no mine, and the sky light follows a new block a few ticks late. */
    static void underRoof(GameTestHelper h, CompanionEntity c, Runnable checks) {
        BlockPos top = c.blockPosition().above(ROOF_HEIGHT);
        for (BlockPos cell : BlockPos.betweenClosed(top.offset(-ROOF_REACH, 0, -ROOF_REACH), top.offset(ROOF_REACH, 0, ROOF_REACH)))
            c.level().setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
        h.succeedWhen(() -> {
            h.assertTrue(!c.level().canSeeSky(c.blockPosition().above()), "The sky is still open above him");
            checks.run();
        });
    }

    private static List<CompanionMilestones.Step> mineSteps(CompanionEntity c) {
        var book = CompanionPlaybooks.of(GOAL, 3);
        return book.milestones().getLast().method(CompanionFacts.of(c), false, book.milestones());
    }

    private static String swordStep(CompanionEntity c) {
        List<CompanionMilestones.Step> steps = mineSteps(c);
        if (!steps.getLast().type().equals("dig_for_diamonds")) throw new IllegalStateException("The mine step is not last: " + steps);
        return steps.stream().filter(step -> step.item().endsWith("_sword")).map(CompanionMilestones.Step::item).findFirst().orElse(null);
    }

    private static int swords(CompanionEntity c) {
        int n = c.getMainHandItem().is(ItemTags.SWORDS) ? 1 : 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(ItemTags.SWORDS)) n++;
        return n;
    }

    /** Blows the stone sword has struck: its wear, wherever it is now. */
    private static int swordWear(CompanionEntity c) {
        if (c.getMainHandItem().is(Items.STONE_SWORD)) return c.getMainHandItem().getDamageValue();
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.STONE_SWORD)) return c.getItem(i).getDamageValue();
        return -1;
    }

    /**
     * de-flandres on #98: with no sword only the diamond goal keeps him off a monster. On another long goal (gear_up here) a zombie that
     * strikes the player is met with his fists, as in main.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = DEFEND_TICKS)
    public static void unarmedOnAnotherGoalHeStillStandsUpForThePlayer(GameTestHelper h) {
        Rig r = rig(h, false, new ItemStack(Items.BREAD, 8));
        r.c().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        var accepted = CompanionEvents.executeAction(r.p(), "pursue_goal", "gear_up", 1);
        h.assertTrue(accepted.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + accepted.message());
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(CENTER - 4, GROUND + 1, CENTER - 4));
        zombie.setPersistenceRequired();
        zombie.setNoAi(true);
        r.p().setLastHurtByMob(zombie);
        h.succeedWhen(() -> {
            var goal = goal(h, r);
            h.assertTrue(goal != null && goal.playbook().equals("gear_up") && goal.state().outstanding(), "SETUP: the gear_up goal is not running: " + (goal == null ? null : goal.playbook() + " " + goal.state()));
            h.assertTrue(zombie.getLastHurtByMob() == r.c(), "He has not struck the zombie on the player | target " + r.c().getTarget() + ", he at " + r.c().blockPosition().toShortString());
        });
    }

    /** Review of #98: the diamond goal held by «охраняй меня» is not the diamond work. Unarmed, he meets a zombie that strikes the player with his fists. */
    @GameTest(template = "marathon_cave", timeoutTicks = DEFEND_TICKS)
    public static void unarmedWithTheDiamondGoalHeldHeStillStandsUpForThePlayer(GameTestHelper h) {
        Rig r = rig(h, false, new ItemStack(Items.BREAD, 8));
        r.c().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        start(h, r, 1);
        var guard = CompanionEvents.executeAction(r.p(), "protect", "", 1);
        h.assertTrue(guard.success(), "SETUP: «охраняй» refused: " + guard.message());
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(CENTER - 4, GROUND + 1, CENTER - 4));
        zombie.setPersistenceRequired();
        zombie.setNoAi(true);
        r.p().setLastHurtByMob(zombie);
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.HELD, "SETUP: the diamond goal is not held: " + state(h, r));
            h.assertTrue(zombie.getLastHurtByMob() == r.c(), "He has not struck the zombie on the player | target " + r.c().getTarget() + ", he at " + r.c().blockPosition().toShortString());
        });
    }

    static void start(GameTestHelper h, Rig r, int count) {
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", GOAL, count);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
    }

    static CompanionAgendaData.Goal goal(GameTestHelper h, Rig r) { return CompanionAgenda.goal(h.getLevel().getServer(), r.p().getUUID()); }

    static CompanionAgenda.State state(GameTestHelper h, Rig r) {
        var goal = goal(h, r);
        return goal == null ? null : goal.state();
    }

    /** Iron pickaxe, a stone sword, the given torches and stone pickaxes, bread, cobblestone for plugs. */
    static ItemStack[] supplies(int torches, int stonePickaxes) {
        List<ItemStack> bag = new ArrayList<>(List.of(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, torches), new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.STICK, 8), new ItemStack(Items.CRAFTING_TABLE)));
        for (int i = 0; i < stonePickaxes; i++) bag.add(new ItemStack(Items.STONE_PICKAXE));
        return bag.toArray(new ItemStack[0]);
    }

    static Rig rig(GameTestHelper h, boolean strip, ItemStack... bag) {
        mountain(h, strip);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        return bind(h, c, 3);
    }

    /** A flat bedrock floor and a bench, as the other goal tests have. */
    static Rig bare(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        return bind(h, h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16), 5);
    }

    /** A real survival player (the agenda looks its owner up in the player list), off by this many blocks along both axes. */
    static Rig bind(GameTestHelper h, CompanionEntity c, int distance) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setInvulnerable(true);
        p.teleportTo(c.getX() - distance, c.getY(), c.getZ() - distance);
        c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        c.setDiamondMine(true);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        return new Rig(c, p);
    }

    /** Bedrock floor and walls, deepslate up to Y -52, stone, dirt, grass; the strip of deepslate diamond ore under the tunnel when asked. */
    static void mountain(GameTestHelper h, boolean strip) {
        var level = h.getLevel();
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) for (int y = 0; y <= GROUND; y++) {
            boolean edge = x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1;
            boolean ore = strip && y == DIAMOND_FEET - 1 && z == STRIP_Z && x >= STRIP_X0 && x <= STRIP_X1;
            var block = y == 0 || edge ? Blocks.BEDROCK
                    : ore ? Blocks.DEEPSLATE_DIAMOND_ORE
                    : y <= DEEPSLATE_TOP ? Blocks.DEEPSLATE : y < GROUND - 2 ? Blocks.STONE : y < GROUND ? Blocks.DIRT : Blocks.GRASS_BLOCK;
            level.setBlock(h.absolutePos(new BlockPos(x, y, z)), block.defaultBlockState(), 2 | 16);
        }
    }

    static int advanced(CompanionEntity c) { return c.mineSite().tunnels().stream().mapToInt(CompanionMineSite.Tunnel::length).sum(); }

    /** Position relative to the arena corner; GameTestHelper.relativePos mirrors X and Z in a rotated arena, so the frame is read from absolutePos. */
    static BlockPos rel(GameTestHelper h, BlockPos world) {
        BlockPos origin = h.absolutePos(BlockPos.ZERO), dx = h.absolutePos(new BlockPos(1, 0, 0)).subtract(origin), dz = h.absolutePos(new BlockPos(0, 0, 1)).subtract(origin);
        BlockPos d = world.subtract(origin);
        return new BlockPos(d.getX() * dx.getX() + d.getZ() * dx.getZ(), d.getY(), d.getX() * dz.getX() + d.getZ() * dz.getZ());
    }

    static String report(GameTestHelper h, Rig r) {
        var goal = goal(h, r);
        CompanionEntity c = r.c();
        return "goal " + (goal == null ? "none" : goal.state() + " '" + goal.reason() + "' results " + goal.resultCount()) + ", at " + rel(h, c.blockPosition()).toShortString() + ", hp " + c.getHealth()
                + ", mine " + (c.mineSite().exists() ? c.mineSite().opened() + " cells" : "none") + " | " + c.getDeedsForAi() + " | " + c.getLastTaskResult() + " | bag: " + c.getStoredItemsSummary()
                + " | " + clock(h, goal);
    }

    /** The night rule sends him down with what he has (mineAsIs): a test that expects the full kit reads red for the clock it started at, not for the code. */
    private static String clock(GameTestHelper h, CompanionAgendaData.Goal goal) {
        String asIs = "none";
        if (goal != null) {
            try { asIs = String.valueOf(CompanionSingleRouteTests.field(goal, "mineAsIs")); } catch (Exception error) { asIs = error.toString(); }
        }
        return "day=" + h.getLevel().getDayTime() % 24000 + " night=" + h.getLevel().isNight() + " mineAsIs=" + asIs;
    }

    /** Diamonds that reached the player: in his inventory or lying at his feet as Oleg's gift drop (a diamond dropped by the ore does not count). */
    static int givenToPlayer(GameTestHelper h, Rig r) {
        int given = 0;
        for (int i = 0; i < r.p().getInventory().getContainerSize(); i++) if (r.p().getInventory().getItem(i).is(Items.DIAMOND)) given += r.p().getInventory().getItem(i).getCount();
        for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, r.p().getBoundingBox().inflate(8))) if (drop.getItem().is(Items.DIAMOND) && drop.getPersistentData().getBoolean("aicompanion:gift")) given += drop.getItem().getCount();
        return given;
    }

    static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
