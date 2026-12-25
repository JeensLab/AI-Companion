package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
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
    private static final int HUNT_TIMEOUT = 12000, STOP_TIMEOUT = 2400, FOOD = 4, PIGS = 10, SURFACE_MARGIN = 2;
    /** The pocket off his stairs: this far to the side (beyond his own way) and this deep under the ground (the hunt looks twelve up). */
    private static final int ASIDE = 10, DEEP = 16;
    private static final float HURT = 5;

    private CompanionMineFoodTests() { }

    /**
     * Run f1f128dd (seed 20261031): out of bread in a cave off his stairs he hunted there, and the goal stopped five times with «no animals
     * nearby» while they grazed above. He comes up and hunts.
     */
    @GameTest(template = "marathon_cave", batch = "mine_food_cave", timeoutTicks = HUNT_TIMEOUT, skyAccess = true)
    public static void comesUpFromACaveToHuntWhenHeHasNothingToEat(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, cavesBag());
        pigs(h);
        huntsAbove(h, r, inTheCave(h, r));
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
        huntsAbove(h, r, inTheCave(h, r));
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
            if (c.getY() < surface - SURFACE_MARGIN || !why.contains("животных поблизости нет") || !why.contains("Принеси еды")) h.fail("Stopped otherwise: " + report(h, r));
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
                if (!why.contains("наверх на охоту не выбраться") || !why.contains("Принеси еды") || why.contains("поблизости")) h.fail("Stopped otherwise: " + report(h, r));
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

    /** The same with no animal to hunt: the usual stop on the surface, asking for food, and no mine. */
    @GameTest(template = "marathon_cave", batch = "mine_food_none", timeoutTicks = STOP_TIMEOUT, skyAccess = true)
    public static void asksForFoodInsteadOfGoingDownForIronWhenThereIsNoGame(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, withoutIronOrFood());
        start(h, r, 1);
        h.onEachTick(() -> {
            h.assertTrue(!r.c().mineSite().exists(), "Went down with nothing to eat | " + report(h, r));
            if (state(h, r) != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(goal(h, r).reason().contains("Принеси еды"), "Not a hunger reason: " + report(h, r));
            h.succeed();
        });
    }

    private static boolean upForFoodAfterAReload(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        var registries = h.getLevel().registryAccess();
        CompoundTag saved = CompanionAgendaData.get(h.getLevel().getServer()).save(new CompoundTag(), registries);
        return CompanionAgendaData.load(saved, registries).save(new CompoundTag(), registries).getList("Active", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .anyMatch(goal -> goal.getUUID("Owner").equals(r.p().getUUID()) && goal.getBoolean("FoodClimb"));
    }

    /** From the cave to the surface, and four cooked portions there; the goal never stops on the way. */
    private static void huntsAbove(GameTestHelper h, CompanionDiamondGoalTests.Rig r, Runnable started) {
        int surface = r.c().mineSite().entrance().getY();
        h.onEachTick(() -> h.assertTrue(r.c().isAlive() && state(h, r) != CompanionAgenda.State.BLOCKED, "Died or stopped: " + report(h, r)));
        h.succeedWhen(() -> {
            started.run();
            h.assertTrue(r.c().getY() >= surface - SURFACE_MARGIN && count(r.c(), Items.COOKED_PORKCHOP) >= FOOD, "Not up and fed yet | " + report(h, r));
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
    private static Runnable inTheCave(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        BlockPos floor = cave();
        for (int x = -1; x <= 1; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 1; z++) h.setBlock(floor.offset(x, y, z), Blocks.AIR);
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
            start(h, r, 1);
            started[0] = true;
        };
    }
}
