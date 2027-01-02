package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.goal;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.report;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.start;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.state;
import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.count;

/**
 * The goal and the food of the mine: hungry in a cave he goes up and hunts there, with no iron in sight and nothing to eat he hunts before he
 * goes down, and «no animals nearby» is said only from the surface. Arena as in the other mine tests; every test has a batch of its own, the hunt looks far.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineFoodTests {
    private static final int HUNT_TIMEOUT = 12000, THRICE_TIMEOUT = 24000, STOP_TIMEOUT = 2400, FOOD = 4, PIGS = 10, SURFACE_MARGIN = 2, DOWN = 5, TRIP_CAP = 50;
    /** The pocket off his stairs: this far to the side (beyond his own way) and this deep under the ground (the hunt looks twelve up). */
    private static final int ASIDE = 10, DEEP = 16;
    private static final float HURT = 5;
    /** His own tunnel, and what the food stage of the dragon goal lacks with two portions in the bag. */
    private static final int TUNNEL = 6, READY = 2;
    private static final String MINE = "expedition:diamond";

    private CompanionMineFoodTests() { }

    /**
     * Run f1f128dd (seed 20261031): out of bread in a cave off his stairs he hunted there, and the goal stopped five times with «no animals
     * nearby» while they grazed above. He comes up and hunts.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_cave", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void comesUpFromACaveToHuntWhenHeHasNothingToEat(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        pigs(h);
        huntsAbove(h, r, inTheCave(h, r), FOOD);
    }

    /**
     * Run r160mD: after a death, hurt and with no iron pickaxe, he was sent on down for iron again and again with nothing to eat, and waited in the
     * cave for a wound that only food heals. He comes up and hunts first.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_hurt", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void comesUpToHuntInsteadOfGoingOnForIronHungryAndHurt(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        pigs(h);
        r.c().setHealth(HURT);
        // Hurt, he eats raw meat off the hunt, and a poor drop leaves three to cook: the mine counts them as fed.
        huntsAbove(h, r, inTheCave(h, r), FOOD - 1);
    }

    /** With no animal above either the goal stops there, after one way up; «стоп» on the way holds it and «продолжай» takes the way up again. */
    @GameTest(template = "marathon_cave", batch = "mine_food_cave_none", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void stopsOnTheSurfaceWhenThereIsNoGameAboveTheCaveEither(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        Runnable started = inTheCave(h, r);
        CompanionEntity c = r.c();
        int surface = c.mineSite().entrance().getY(), floor = h.absolutePos(cave()).getY();
        boolean[] held = {false};
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            if (!held[0]) {
                h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED && c.getY() > floor + 2, "Not on his way up yet | " + report(h, r));
                CompanionEvents.executeAction(r.p(), "stop", "", 1);
                h.assertTrue(state(h, r) == CompanionAgenda.State.HELD && !CompanionAgenda.running(r.p().getUUID()), "«Стоп» did not hold the goal | " + report(h, r));
                CompanionAgenda.resume(r.p(), c);
                held[0] = true;
            }
            h.assertTrue(state(h, r) == CompanionAgenda.State.BLOCKED, "Not stopped yet | " + report(h, r));
            String why = goal(h, r).reason();
            if (c.getY() < surface - SURFACE_MARGIN || !why.contains("животных поблизости нет") || !why.contains("Принеси хотя бы")) h.fail("Stopped otherwise: " + report(h, r));
        });
    }

    /** No way up out of the cave (bedrock round it): the goal says so and asks for food, and does not speak of animals it never looked for. After «продолжай», the rock now cuttable, he comes up. */
    @GameTest(template = "marathon_cave", batch = "mine_food_shut", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void saysThatThereIsNoWayUpToHunt(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        pigs(h);
        Runnable started = inTheCave(h, r);
        shell(h, Blocks.BEDROCK);
        boolean[] told = {false};
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(r.c().isAlive(), "Died | " + report(h, r));
            if (!told[0]) {
                h.assertTrue(state(h, r) == CompanionAgenda.State.BLOCKED, "Not stopped yet | " + report(h, r));
                String why = goal(h, r).reason();
                if (!why.contains("наверх на охоту не выбраться") || !why.contains("Принеси хотя бы 4 порции") || why.contains("поблизости")) h.fail("Stopped otherwise: " + report(h, r));
                h.assertTrue(upForFoodAfterAReload(h, r), "The way up for food is forgotten by a reload | " + report(h, r));
                shell(h, Blocks.STONE);
                CompanionAgenda.resume(r.p(), r.c());
                told[0] = true;
            }
            h.assertTrue(count(r.c(), Items.COOKED_PORKCHOP) >= FOOD, "Not fed after «продолжай» | " + report(h, r));
        });
    }

    /**
     * Runs 8f6339b1 and h2c (seed 20261031): no iron pickaxe and no iron in sight, so the goal went down by the mine alone, with nothing to eat,
     * and was hurt below with no way to mend. He hunts and cooks on the surface first, and only then goes down.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_hunt", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void huntsBeforeGoingDownForIronWithNothingToEat(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        pigs(h);
        start(h, r, 1);
        boolean[] fed = {false};
        h.onEachTick(() -> {
            h.assertTrue(r.c().isAlive(), "Died | " + report(h, r));
            fed[0] |= count(r.c(), Items.COOKED_PORKCHOP) >= FOOD;
            h.assertTrue(fed[0] || !r.c().mineSite().exists(), "Went down with nothing to eat | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
        });
        h.succeedWhen(() -> h.assertTrue(fed[0] && r.c().mineSite().exists(), "Not fed and gone down | " + report(h, r)));
    }

    /** A hunt that leaves him short (a wounded man eats off it; here all but two chops are taken): no dig with that, he waits a minute and hunts once more. */
    @GameTest(template = "marathon_cave", batch = "mine_food_short", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void huntsAgainWhenTheHuntLeftHimShort(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        pigs(h);
        start(h, r, 1);
        // One trip short of the cap: a dig refused for the food is no trip into the mine.
        goal(h, r).counter("mine:steps")[0] = TRIP_CAP - 1;
        goal(h, r).counter("mine:iron")[0] = 4; // the same for a trip for iron, counted apart
        climbs(goal(h, r), 1);
        long[] wait = {0, 0};
        h.onEachTick(() -> {
            keepRaw(r.c(), READY);
            boolean refused = wait[0] > 0;
            waitsAMinute(h, r, wait);
            // Nor is it a way down: forgotten here, hunts and climbs for food would go round without end.
            if (!refused && wait[0] > 0) h.assertTrue(climbs(goal(h, r), -1) == 1, "The climbs for food were forgotten | " + report(h, r));
            h.assertTrue(!r.c().mineSite().exists() || count(r.c(), Items.COOKED_PORKCHOP) >= FOOD - 1, "Went down short of food | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
        });
        h.succeedWhen(() -> h.assertTrue(wait[0] > 0 && r.c().mineSite().exists(), "Not refused, waited and gone down | " + report(h, r)));
    }

    /**
     * Raw meat in the bag (a hunt cut short, or a gift): the plan only cooks and digs. Wounded, he eats of it on the way (here all but two
     * pieces are taken): no dig with what is left, he waits a minute and hunts for the rest.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_raw", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void doesNotGoDownShortAfterCookingTheMeatHeCarried(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        give(r.c(), new ItemStack(Items.PORKCHOP, FOOD));
        r.c().setHealth(r.c().getMaxHealth() - HURT);
        pigs(h);
        start(h, r, 1);
        boolean[] cut = {false}, refused = {false};
        long[] wait = {0, 0};
        h.onEachTick(() -> {
            waitsAMinute(h, r, wait);
            if (!cut[0] && CompanionAgenda.running(r.p().getUUID())) { keepRaw(r.c(), READY); cut[0] = true; }
            h.assertTrue(!r.c().mineSite().exists() || count(r.c(), Items.COOKED_PORKCHOP) >= FOOD - 1, "Went down short of food | " + report(h, r));
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (!refused[0] && goal(h, r).reason().contains("вниз пока не пойду")) {
                h.assertTrue(livePigs(h) == PIGS, "He hunted before the refusal: the scene proves nothing about cooking alone | " + report(h, r));
                refused[0] = true;
            }
        });
        h.succeedWhen(() -> h.assertTrue(refused[0] && livePigs(h) < PIGS && r.c().mineSite().exists(), "Not refused, hunted and gone down | " + report(h, r)));
    }

    /** The last of the waits and failures are spent, and this short catch brought more food than any before: both count anew. */
    @GameTest(template = "marathon_cave", batch = "mine_food_progress", timeoutTicks = STOP_TIMEOUT, skyAccess = true)
    public static void countsTheHuntsAnewWhenTheFoodGrew(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = lastShortDig(h);
        h.succeedWhen(() -> h.assertTrue(goal(h, r).reason().contains("вниз пока не пойду") && state(h, r) != CompanionAgenda.State.BLOCKED
                && goal(h, r).counter(MINE)[1] == 0 && !r.c().mineSite().exists(), "Not counted anew | " + report(h, r)));
    }

    /** The same with no more food than before: the goal gives up and asks for the portion that lacks. */
    @GameTest(template = "marathon_cave", batch = "mine_food_spent", timeoutTicks = STOP_TIMEOUT, skyAccess = true)
    public static void asksForTheMissingPortionWhenItGivesUp(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = lastShortDig(h);
        goal(h, r).counter("food:short")[1] = 3;
        h.succeedWhen(() -> h.assertTrue(state(h, r) == CompanionAgenda.State.BLOCKED && goal(h, r).reason().contains("вниз пока не пойду")
                && goal(h, r).reason().contains("Принеси хотя бы 1 порцию") && !r.c().mineSite().exists(), "Not asked | " + report(h, r)));
    }

    /** Little game about, two pigs and a short catch: he does not go down, asks for the portion that lacks, and goes down when he has it. */
    @GameTest(template = "marathon_cave", batch = "mine_food_two_pigs", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void asksForTheMissingPortionWhenTheGameRunsOut(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        for (int i = 0; i < 2; i++) h.spawn(EntityType.PIG, new BlockPos(CENTER + 6 + i * 2, GROUND + 1, CENTER + 6)).setNoAi(true);
        start(h, r, 1);
        boolean[] fed = {false};
        h.onEachTick(() -> {
            keepRaw(r.c(), READY);
            h.assertTrue(fed[0] || !r.c().mineSite().exists(), "Went down short of food | " + report(h, r));
            if (!fed[0] && state(h, r) == CompanionAgenda.State.BLOCKED) {
                String why = goal(h, r).reason();
                h.assertTrue(why.contains("животных поблизости нет") && why.contains("Принеси хотя бы 1 порцию") && count(r.c(), Items.COOKED_PORKCHOP) == READY,
                        "Stopped otherwise: " + report(h, r));
                give(r.c(), new ItemStack(Items.COOKED_PORKCHOP));
                CompanionAgenda.resume(r.p(), r.c());
                fed[0] = true;
            }
        });
        h.succeedWhen(() -> h.assertTrue(fed[0] && r.c().mineSite().exists(), "Not asked, fed and gone down | " + report(h, r)));
    }

    /** The same with no animal to hunt: the usual stop on the surface, asking for food, and no mine. */
    @GameTest(template = "marathon_cave", batch = "mine_food_none", timeoutTicks = STOP_TIMEOUT, skyAccess = true)
    public static void asksForFoodInsteadOfGoingDownForIronWhenThereIsNoGame(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        start(h, r, 1);
        h.onEachTick(() -> {
            h.assertTrue(!r.c().mineSite().exists(), "Went down with nothing to eat | " + report(h, r));
            if (state(h, r) != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(goal(h, r).reason().contains("Принеси хотя бы"), "Not a hunger reason: " + report(h, r));
            h.succeed();
        });
    }

    /**
     * The hunger stop of a gear goal is no iron trip: the diamonds are its own mine, and after the bread and «продолжай» the whole kit is made
     * before the way down, not the bare dig.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_gear_stop", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void makesTheWholeKitAfterAHungryStopOfAGearGoal(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, gearBag());
        gearUp(h, r);
        boolean[] fed = {false};
        h.onEachTick(() -> {
            if (!fed[0] && state(h, r) == CompanionAgenda.State.BLOCKED) {
                feedWithTheKitSpent(r.c());
                CompanionAgenda.resume(r.p(), r.c());
                fed[0] = true;
            }
            downWithTheKit(h, r);
        });
    }

    /** The same while a hurt goal only waits for food, with no «продолжай» in between. */
    @GameTest(template = "marathon_cave", batch = "mine_food_gear_wait", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void makesTheWholeKitAfterAHungryWaitOfAGearGoal(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, gearBag());
        r.c().setHealth(r.c().getMaxHealth() - 1);
        gearUp(h, r);
        boolean[] fed = {false};
        h.onEachTick(() -> {
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + report(h, r));
            if (!fed[0] && goal(h, r).reason().contains("рана сама не заживает")) { feedWithTheKitSpent(r.c()); fed[0] = true; }
            downWithTheKit(h, r);
        });
    }

    /** Ingots brought with the bread go into the pickaxe: «продолжай» after a hungry iron trip looks again, it does not dig on for iron. */
    @GameTest(template = "marathon_cave", batch = "mine_food_ingots", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void makesThePickaxeOfBroughtIngotsBeforeGoingDown(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        start(h, r, 1);
        boolean[] fed = {false};
        h.onEachTick(() -> {
            if (!fed[0] && state(h, r) == CompanionAgenda.State.BLOCKED) {
                give(r.c(), new ItemStack(Items.BREAD, 16));
                give(r.c(), new ItemStack(Items.IRON_INGOT, 3));
                CompanionAgenda.resume(r.p(), r.c());
                fed[0] = true;
            }
            h.assertTrue(!r.c().mineSite().exists() || count(r.c(), Items.IRON_PICKAXE) > 0, "Went down for iron with ingots in the bag | " + report(h, r));
            if (r.c().mineSite().exists()) h.succeed();
        });
    }

    /** A hunt that ended in the mine closes the hungry spell: the next two get their ways up too, and each is said anew. */
    @GameTest(template = "marathon_cave", batch = "mine_food_thrice", timeoutTicks = THRICE_TIMEOUT, skyAccess = true)
    public static void comesUpAThirdTimeWhenTheHuntsInBetweenWentWell(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        chickens(h);
        Runnable started = inTheCave(h, r);
        CompanionEntity c = r.c();
        int surface = c.mineSite().entrance().getY();
        int[] round = {1}, opened = {-1};
        // Waiting in the cave for food to turn up is what a spent way up leads to.
        h.onEachTick(() -> h.assertTrue(c.isAlive() && state(h, r) != CompanionAgenda.State.BLOCKED && !waitsForFood(h, r),
                "Died, stopped or left waiting below in round " + round[0] + ": " + report(h, r)));
        h.succeedWhen(() -> {
            started.run();
            if (opened[0] < 0) {
                h.assertTrue(c.getY() >= surface - SURFACE_MARGIN, "Not up, round " + round[0] + " | " + report(h, r));
                if (round[0] == 3) return;
                // With two loaves in the bag the hunt is for two chickens, one meat each: they cook without the furnace being left, in the same plan as the dig.
                give(c, new ItemStack(Items.BREAD, 2));
                c.setHealth(c.getMaxHealth());
                opened[0] = c.mineSite().opened();
            }
            // Fed, down his stairs again and digging: the hunt of this round went well.
            h.assertTrue(c.getY() < surface - DOWN && c.mineSite().opened() > opened[0], "Not digging yet, round " + round[0] + " | " + report(h, r));
            h.assertTrue(!goal(h, r).reason().contains("поднимаюсь"), "The way up is over, its words still stand | " + report(h, r));
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD) || c.getItem(slot).is(Items.COOKED_CHICKEN) || c.getItem(slot).is(Items.CHICKEN)) c.setItem(slot, ItemStack.EMPTY);
            c.setHealth(HURT);
            starve(c);
            BlockPos at = h.absolutePos(cave());
            c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
            chickens(h);
            opened[0] = -1;
            round[0]++;
            h.fail("Round " + round[0]);
        });
    }

    /** Diamonds in the bag and no way up: they go to the player, not into the stop with him. */
    @GameTest(template = "marathon_cave", batch = "mine_food_shut_diamond", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void handsOverTheDiamondsWhenThereIsNoWayUp(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        give(r.c(), new ItemStack(Items.DIAMOND));
        Runnable started = inTheCave(h, r, 2);
        shell(h, Blocks.BEDROCK);
        BlockPos beside = h.absolutePos(cave().east());
        r.p().teleportTo(beside.getX() + .5, beside.getY(), beside.getZ() + .5);
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(CompanionDiamondGoalTests.givenToPlayer(h, r) == 1, "Not handed over | " + report(h, r));
        });
    }

    /** In a cave with no mine of his yet there is no way up to take: the dig is what it was, and the goal does not stop for animals he cannot see. */
    @GameTest(template = "marathon_cave", batch = "mine_food_no_mine", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void startsTheMineFromACaveAsBefore(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        pocket(h);
        BlockPos at = h.absolutePos(cave());
        r.c().setFollowing(false);
        r.c().teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        boolean[] started = {false};
        h.onEachTick(() -> {
            if (!started[0]) {
                if (!r.c().onGround() || h.getLevel().canSeeSky(r.c().blockPosition().above())) return;
                start(h, r, 1);
                started[0] = true;
            }
            h.assertTrue(goal(h, r).state() != CompanionAgenda.State.BLOCKED || !goal(h, r).reason().contains("животных"), "Stopped for game from a cave: " + report(h, r));
            var goal = goal(h, r);
            // A dig refused from the pocket is no business of the food: what counts is that the goal did not turn to the hunt.
            if (r.c().mineSite().exists() || goal.state() == CompanionAgenda.State.BLOCKED) h.succeed();
        });
    }

    /**
     * The path of the live game: a goal at its food stage, he in his own tunnel with two ready portions. No mine is being topped up there,
     * yet the stage hunts, and the hunt sees nothing from below: up first.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_stage", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void comesUpFromHisTunnelForTheFoodStageOfTheDragonGoal(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, stageBag());
        pigs(h);
        Runnable started = inTheTunnel(h, r);
        int surface = r.c().mineSite().entrance().getY();
        h.onEachTick(() -> h.assertTrue(r.c().isAlive() && state(h, r) != CompanionAgenda.State.BLOCKED, "Died or stopped: " + report(h, r)));
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(r.c().getY() >= surface - SURFACE_MARGIN && count(r.c(), Items.PORKCHOP) + count(r.c(), Items.COOKED_PORKCHOP) > READY, "Not up and hunting yet | " + report(h, r));
        });
    }

    /** No way out of the cave at the food stage: he asks for all the stage lacks, not for the mine's four, or the goal would stop again at once. */
    @GameTest(template = "marathon_cave", batch = "mine_food_stage_shut", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void asksForAllTheFoodStageLacks(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, stageBag());
        dress(r.c());
        Runnable started = inTheCave(h, r, () -> dragon(h, r));
        shell(h, Blocks.BEDROCK);
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(state(h, r) == CompanionAgenda.State.BLOCKED, "Not stopped yet | " + report(h, r));
            if (!goal(h, r).reason().contains("Принеси хотя бы 14 порций")) h.fail("Asked otherwise: " + report(h, r));
        });
    }

    /**
     * «Стоп» on the way up, after it has reached his stairs, with two loaves in the bag: «продолжай» goes on up. In the tunnels nothing else
     * says he is short, so a way up forgotten there would dig on with them.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_resume", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void keepsTheWayUpOverStopWithAFewPortions(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        give(r.c(), new ItemStack(Items.BREAD, READY));
        pigs(h);
        Runnable started = inTheCave(h, r);
        CompanionEntity c = r.c();
        int surface = c.mineSite().entrance().getY();
        int[] opened = {-1};
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(c.isAlive(), "Died | " + report(h, r));
            if (opened[0] < 0) {
                h.assertTrue(goal(h, r).reason().contains("поднимаюсь") && CompanionAgenda.running(r.p().getUUID()), "Not on his way up yet | " + report(h, r));
                CompanionEvents.executeAction(r.p(), "stop", "", 1);
                BlockPos end = c.mineSite().foot();
                c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
                opened[0] = c.mineSite().opened();
                CompanionAgenda.resume(r.p(), c);
            }
            h.assertTrue(c.mineSite().opened() == opened[0] || c.getY() >= surface - SURFACE_MARGIN, "Dug on instead of going up | " + report(h, r));
            h.assertTrue(c.getY() >= surface - SURFACE_MARGIN, "Not up yet | " + report(h, r));
        });
    }

    /** All the dragon goal asks before its food is on him, and two of the sixteen portions. */
    /**
     * A live run: a mine begun anew under the ground leaves a record «buried», and home under a roof of the village he counted as down in it:
     * «поднимаюсь наверх» from the surface, then «а наверх на охоту не выбраться». Under a roof someone built he is on the surface; under rock not.
     */
    @GameTest(template = "tall_tree", batch = "mine_food_roof", timeoutTicks = 20)
    public static void underAHouseRoofHeIsNotDownInHisMine(GameTestHelper h) {
        h.setBlock(new BlockPos(16, 0, 16), Blocks.STONE);
        var c = h.spawn(dev.aicompanion.AICompanionMod.COMPANION.get(), 16, 1, 16);
        BlockPos here = h.absolutePos(new BlockPos(16, 1, 16));
        c.mineSite().start(here.north(20), Direction.NORTH);
        c.mineSite().restart(here.below(40), Direction.NORTH);
        c.mineSite().buried(true);
        h.setBlock(new BlockPos(16, 4, 16), Blocks.ACACIA_STAIRS);
        h.assertTrue(!CompanionFacts.of(c).belowMine(), "Under the roof of a house he is down in his mine");
        h.setBlock(new BlockPos(16, 4, 16), Blocks.STONE);
        h.assertTrue(CompanionFacts.of(c).belowMine(), "Under rock beside his buried mine he is not down in it");
        h.succeed();
    }

    private static ItemStack[] stageBag() {
        return new ItemStack[]{new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.COOKED_PORKCHOP, READY),
                new ItemStack(Items.FURNACE), new ItemStack(Items.COAL, 8), new ItemStack(Items.COBBLESTONE, 46), new ItemStack(Items.CRAFTING_TABLE)};
    }

    private static void dress(CompanionEntity c) {
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
    }

    private static void dragon(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", "defeat_ender_dragon", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
    }

    /** At the end of his own tunnel; the goal starts once the rock reads as roofing him over. */
    private static Runnable inTheTunnel(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        CompanionEntity c = r.c();
        dress(c);
        c.setFollowing(false);
        carveMine(h, c, TUNNEL);
        BlockPos end = c.mineSite().foot().relative(Direction.WEST, TUNNEL);
        c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
        boolean[] started = {false};
        return () -> {
            if (started[0]) return;
            CompanionFacts facts = CompanionFacts.of(c);
            h.assertTrue(c.onGround() && facts.inMine(), "Not in his tunnel: below " + facts.belowMine() + ", in " + facts.inMine());
            dragon(h, r);
            started[0] = true;
        };
    }

    private static void downWithTheKit(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        CompanionEntity c = r.c();
        if (!c.mineSite().exists() || c.mineSite().opened() == 0) return;
        h.assertTrue(c.getOffhandItem().is(Items.SHIELD) && count(c, Items.TORCH) >= 32 && count(c, Items.STONE_PICKAXE) >= 2, "Went down without the kit | " + report(h, r));
        h.succeed();
    }

    private static void gearUp(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        var result = CompanionEvents.executeAction(r.p(), "pursue_goal", "gear_up", 2);
        h.assertTrue(result.success(), "Goal not accepted: " + result.message());
    }

    private static ItemStack[] gearBag() {
        return new ItemStack[]{new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.SHIELD), new ItemStack(Items.CRAFTING_TABLE),
                new ItemStack(Items.FURNACE), new ItemStack(Items.COAL, 16), new ItemStack(Items.COBBLESTONE, 46), new ItemStack(Items.STICK, 64)};
    }

    /** The torches and pickaxes of the first try are gone by now, what they are made of is brought anew with the bread. */
    private static void feedWithTheKitSpent(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++)
            if (c.getItem(slot).is(Items.TORCH) || c.getItem(slot).is(Items.STONE_PICKAXE) || c.getItem(slot).is(Items.COAL) || c.getItem(slot).is(Items.COBBLESTONE)) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        give(c, new ItemStack(Items.BREAD, 16));
        give(c, new ItemStack(Items.COAL, 16));
        give(c, new ItemStack(Items.COBBLESTONE, 46));
    }

    /** A plan that cooks two chops and has its dig refused, with every wait spent and one failure left before the stop. */
    private static CompanionDiamondGoalTests.Rig lastShortDig(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        give(r.c(), new ItemStack(Items.PORKCHOP, FOOD));
        start(h, r, 1);
        goal(h, r).counter(MINE)[1] = 2;
        try {
            var waits = CompanionAgendaData.Goal.class.getDeclaredField("hungryWaits");
            waits.setAccessible(true);
            waits.setInt(goal(h, r), 4);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
        boolean[] cut = {false};
        h.onEachTick(() -> {
            if (!cut[0] && CompanionAgenda.running(r.p().getUUID())) { keepRaw(r.c(), READY); cut[0] = true; }
        });
        return r;
    }

    /** The climbs made for food, set first when {@code to} is not below 0. */
    private static int climbs(CompanionAgendaData.Goal goal, int to) {
        try {
            var field = CompanionAgendaData.Goal.class.getDeclaredField("foodClimbs");
            field.setAccessible(true);
            if (to >= 0) field.setInt(goal, to);
            return field.getInt(goal);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    /** From the first refusal of the dig a minute passes with no animal hunted; {@code wait}: its end and the pigs then alive. */
    private static void waitsAMinute(GameTestHelper h, CompanionDiamondGoalTests.Rig r, long[] wait) {
        long now = h.getLevel().getGameTime();
        if (wait[0] == 0 && goal(h, r).reason().contains("вниз пока не пойду")) {
            try { wait[0] = (long) CompanionSingleRouteTests.field(goal(h, r), "waitUntil"); }
            catch (Exception error) { throw new IllegalStateException(error); }
            wait[1] = livePigs(h);
            h.assertTrue(wait[0] - now > 1000, "No minute of waiting after the refusal | " + report(h, r));
        }
        h.assertTrue(now >= wait[0] || livePigs(h) == wait[1], "Hunted before the minute was out | " + report(h, r));
    }

    /** Takes the raw pork over {@code most} out of the bag, as if he had eaten it. */
    private static void keepRaw(CompanionEntity c, int most) {
        int raw = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (stack.is(Items.PORKCHOP)) { stack.setCount(Math.min(stack.getCount(), most - raw)); raw += stack.getCount(); }
        }
    }

    private static long livePigs(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Pig.class, new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(CENTER, GROUND, CENTER))).inflate(32)).stream()
                .filter(net.minecraft.world.entity.LivingEntity::isAlive).count();
    }

    private static void give(CompanionEntity c, ItemStack stack) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) { c.setItem(slot, stack); return; }
        throw new IllegalStateException("The bag is full");
    }

    /** An empty stomach, so that the wound does not mend on its own. */
    private static void starve(CompanionEntity c) {
        try {
            var field = CompanionEntity.class.getDeclaredField("satiety");
            field.setAccessible(true);
            field.setInt(c, 0);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static void pocket(GameTestHelper h) {
        BlockPos floor = cave();
        for (int x = -1; x <= 1; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 1; z++) h.setBlock(floor.offset(x, y, z), Blocks.AIR);
    }

    private static boolean upForFoodAfterAReload(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        var registries = h.getLevel().registryAccess();
        CompoundTag saved = CompanionAgendaData.get(h.getLevel().getServer()).save(new CompoundTag(), registries);
        return CompanionAgendaData.load(saved, registries).save(new CompoundTag(), registries).getList("Active", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .anyMatch(goal -> goal.getUUID("Owner").equals(r.p().getUUID()) && goal.getBoolean("FoodClimb"));
    }

    /** From the cave to the surface, and that many cooked portions there; the goal never stops on the way. */
    private static void huntsAbove(GameTestHelper h, CompanionDiamondGoalTests.Rig r, Runnable started, int portions) {
        int surface = r.c().mineSite().entrance().getY();
        h.onEachTick(() -> h.assertTrue(r.c().isAlive() && state(h, r) != CompanionAgenda.State.BLOCKED, "Died or stopped: " + report(h, r)));
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(r.c().getY() >= surface - SURFACE_MARGIN && count(r.c(), Items.COOKED_PORKCHOP) >= portions, "Not up and fed yet | " + report(h, r));
        });
    }

    /** All the mine needs but food. */
    private static ItemStack[] cavesBag() {
        return new ItemStack[]{new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.TORCH, 64), new ItemStack(Items.COBBLESTONE, 46),
                new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.STICK, 32), new ItemStack(Items.FURNACE), new ItemStack(Items.COAL, 8),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE)};
    }

    /** Two stone pickaxes and the kit of a furnace, no iron pickaxe and nothing to eat; no iron is in sight in the arena. */
    private static ItemStack[] withoutIronOrFood() {
        return new ItemStack[]{new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.CRAFTING_TABLE),
                new ItemStack(Items.FURNACE), new ItemStack(Items.COAL, 8), new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.STICK, 16), new ItemStack(Items.TORCH, 32)};
    }

    private static void pigs(GameTestHelper h) {
        for (int i = 0; i < PIGS; i++) h.spawn(EntityType.PIG, new BlockPos(CENTER + 6 + i % 5 * 2, GROUND + 1, CENTER + 6 + i / 5 * 2)).setNoAi(true);
    }

    /** The goal is waiting where he stands for food to turn up: what a spent way up leads to in a cave. */
    private static boolean waitsForFood(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        var goal = goal(h, r);
        try { return goal != null && (int) CompanionSingleRouteTests.field(goal, "hungryWaits") > 0; }
        catch (Exception error) { throw new IllegalStateException(error); }
    }

    private static void chickens(GameTestHelper h) {
        for (int i = 0; i < PIGS; i++) h.spawn(EntityType.CHICKEN, new BlockPos(CENTER + 6 + i % 5 * 2, GROUND + 1, CENTER + 9 + i / 5 * 2)).setNoAi(true);
    }

    private static BlockPos cave() { return new BlockPos(CENTER + ASIDE, GROUND - DEEP, CENTER); }

    /** The rock one block round the pocket. */
    private static void shell(GameTestHelper h, Block block) {
        BlockPos floor = cave();
        for (int x = -2; x <= 2; x++) for (int y = -1; y <= 3; y++) for (int z = -2; z <= 2; z++)
            if (Math.abs(x) == 2 || y == -1 || y == 3 || Math.abs(z) == 2) h.setBlock(floor.offset(x, y, z), block);
    }

    /**
     * His stairs, and a closed pocket far to the side and deep under the ground with him in it: below the mine, and off his own way. What it returns
     * starts the goal once: the light engine runs between ticks, so only when the pocket reads as roofed over, as it does in the world.
     */
    private static Runnable inTheCave(GameTestHelper h, CompanionDiamondGoalTests.Rig r) { return inTheCave(h, r, 1); }

    private static Runnable inTheCave(GameTestHelper h, CompanionDiamondGoalTests.Rig r, int diamonds) {
        return inTheCave(h, r, () -> start(h, r, diamonds));
    }

    private static Runnable inTheCave(GameTestHelper h, CompanionDiamondGoalTests.Rig r, Runnable order) {
        BlockPos floor = cave();
        pocket(h);
        CompanionEntity c = r.c();
        c.setFollowing(false);
        carveMine(h, c, 0);
        BlockPos at = h.absolutePos(floor);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        boolean[] started = {false};
        return () -> {
            if (started[0]) return;
            CompanionFacts facts = CompanionFacts.of(c);
            h.assertTrue(c.onGround() && facts.belowMine() && !facts.inMine(), "Not in a cave of his yet: below " + facts.belowMine() + ", in " + facts.inMine());
            order.run();
            started[0] = true;
        };
    }
}
