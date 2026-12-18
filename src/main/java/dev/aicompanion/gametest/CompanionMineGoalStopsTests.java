package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * The goal's steps that stop in the mine: a pit with no pickaxe and no wood near, the wood fetched from the surface, a drop that never settles
 * and a creeper that will not leave one. The stops of the order itself are in {@link CompanionMineStopsTests}. Arena as in the other mine tests.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineGoalStopsTests {
    private static final int FAR_TREE_AT = 3, PIT_STEP = 8, POCKET_TIMEOUT = 24000, GOAL_TIMEOUT = 24000, DROP_AT = 8, DROP_Y = 5, STARTED_BY = 1200, SURFACE_MARGIN = 2,
            CREEPER_AT = 8, CANOPY_AT = 12, CANOPY_REACH = 2;
    /** Below the health at which he fights a creeper (CompanionCreeperGuard.FIGHT_HEALTH). */
    private static final float TOO_HURT_TO_FIGHT = 10;
    /** Cells a step opens before it is cut short, and the health that sends him back up. */
    private static final int MINE_STEP_CELLS = 3;
    private static final float CUT_SHORT_HEALTH = 7;
    /** Wear left of an iron pickaxe that is kept for ore (CompanionExpeditionDig.SPARE_DURABILITY is more). */
    static final int WORN_LEFT = 20;
    /** Torches of the trip with no tree: enough for it, and too few (CompanionMilestones.TORCHES_WOODLESS is between). */
    private static final int TORCHES_LEFT = 30, TORCHES_TOO_FEW = 12;

    private CompanionMineGoalStopsTests() { }

    /**
     * The mine was started again in a pit on his own stairs (the record's entrance is the pit), and there is no stone pickaxe and no iron one
     * with wear to spare; wood and stone lie on the surface by the first entrance. The pit is no place to make a pickaxe, so he goes up to the
     * first entrance, makes it from real logs and stone, and the goal goes on to the diamond instead of stopping for want of a pickaxe.
     */
    @GameTest(template = "marathon_cave", batch = "mine_stops_pit", timeoutTicks = POCKET_TIMEOUT, skyAccess = true)
    public static void goesUpFromAPitForWoodWhenThereIsNoPickaxe(GameTestHelper h) {
        pitWithoutPickaxe(h, new int[][]{{CENTER - 6, CENTER + 6}, {CENTER - 4, CENTER + 8}, {CENTER - 8, CENTER + 4}}, 1, false, false);
    }

    /**
     * Runs m10b/mobs and m10b/void-4 (seed 20261102): a jungle, where the leaves of the trees roof the whole surface. The climb for supplies ends at the
     * entrance on the surface, but with leaves overhead he read as still down in the mine, and the next step of the goal was the mine alone,
     * without the pickaxe to make: «Каменной кирки у меня нет» five times at height 65. The leaves are no roof: he makes the pickaxe on the surface.
     */
    @GameTest(template = "marathon_cave", batch = "mine_stops_pit", timeoutTicks = POCKET_TIMEOUT, skyAccess = true)
    public static void makesHisPickaxeOnTheSurfaceUnderALeafCanopy(GameTestHelper h) {
        pitWithoutPickaxe(h, new int[][]{{CENTER - 6, CENTER + 6}, {CENTER - 4, CENTER + 8}, {CENTER - 8, CENTER + 4}}, 1, false, true);
    }

    /**
     * The same, but the only trees are a long walk from the entrance, beyond the search range of sixteen blocks (run f10e, seed 7741901: no
     * wood in range, the goal stopped five times with «копать нечем»). A goal's wood for a pickaxe is looked for farther; he walks there,
     * chops a real trunk, makes the pickaxe and the goal goes on to the diamond. No sticks in the bag either.
     */
    @GameTest(template = "marathon_cave", batch = "mine_stops_pit", timeoutTicks = POCKET_TIMEOUT, skyAccess = true)
    public static void walksFarForWoodWhenNoTreeIsNearAndThereIsNoPickaxe(GameTestHelper h) {
        pitWithoutPickaxe(h, new int[][]{{FAR_TREE_AT, FAR_TREE_AT}, {FAR_TREE_AT + 2, FAR_TREE_AT}, {FAR_TREE_AT, FAR_TREE_AT + 2}}, 0, true, false);
    }

    private static void pitWithoutPickaxe(GameTestHelper h, int[][] trunks, int sticks, boolean chopped, boolean canopy) {
        mountain(h, true);
        if (canopy) leafCanopy(h);
        List<BlockPos> cut = new java.util.ArrayList<>();
        for (int[] trunk : trunks) for (int y = GROUND + 1; y <= GROUND + 5; y++) h.setBlock(new BlockPos(trunk[0], y, trunk[1]), Blocks.OAK_LOG);
        for (int[] trunk : trunks) cut.add(h.absolutePos(new BlockPos(trunk[0], GROUND + 1, trunk[1])));
        CompanionEntity c = h.spawn(dev.aicompanion.AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 4);
        ItemStack[] bag = {worn, new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, 32), new ItemStack(Items.COBBLESTONE, 46),
                new ItemStack(Items.STICK, sticks), new ItemStack(Items.CRAFTING_TABLE)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.bind(h, c, 3);
        // The goal starts once the light is worked out; until then he must not follow his owner up the stairs, or the start is a race.
        c.setFollowing(false);
        BlockPos pit = carveMine(h, c, 0).get(PIT_STEP);
        c.teleportTo(pit.getX() + .5, pit.getY(), pit.getZ() + .5);
        c.mineSite().restart(pit, Direction.WEST);
        c.mineSite().buried(true);
        boolean[] started = {false};
        h.onEachTick(() -> {
            if (!started[0]) return;
            h.assertTrue(c.isAlive(), "Died | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + CompanionDiamondGoalTests.report(h, r));
        });
        h.succeedWhen(() -> {
            // The light engine runs between ticks: the goal starts once the pit reads as roofed over, as it does in the world.
            if (!started[0]) {
                h.assertTrue(!h.getLevel().canSeeSky(pit.above()), "The light in the pit is not worked out yet");
                if (canopy) h.assertTrue(!h.getLevel().canSeeSky(h.absolutePos(new BlockPos(CENTER, GROUND + 2, CENTER))), "The light under the leaves is not worked out yet");
                CompanionDiamondGoalTests.start(h, r, 1);
                started[0] = true;
            }
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) == CompanionAgenda.State.COMPLETED && CompanionDiamondGoalTests.givenToPlayer(h, r) >= 1,
                    "No diamond from the pit for the player: " + CompanionDiamondGoalTests.report(h, r));
            if (chopped) h.assertTrue(cut.stream().anyMatch(log -> !h.getLevel().getBlockState(log).is(Blocks.OAK_LOG)),
                    "No trunk of the far trees was chopped: " + CompanionDiamondGoalTests.report(h, r));
        });
    }

    /** A patch of leaves high over the entrance, above the trunks: the sky light does not reach the entrance, and the rest of the arena stays open. */
    private static void leafCanopy(GameTestHelper h) {
        for (int x = CENTER - CANOPY_REACH; x <= CENTER + CANOPY_REACH; x++) for (int z = CENTER - CANOPY_REACH; z <= CENTER + CANOPY_REACH; z++)
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, GROUND + CANOPY_AT, z)), Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 2 | 16);
    }

    @AfterBatch(batch = "mine_stops_pit") public static void afterPit(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @AfterBatch(batch = "mine_stops_frozen_drop") public static void afterFrozenDrop(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * Run m4b/lava (seed 20261102): held drops of the tunnels were flushed into chunks nobody ticks, and hung in the air with the pickup
     * delay not running down. The drop is his harvest and he cannot take it, so the pickup waited for it for ever: the step of the goal ended
     * «стоял без продвижения» and the goal waited for ever «занят другим делом». The pickup lets such a drop go after a while and the goal
     * goes on to the diamond.
     */
    @GameTest(template = "marathon_cave", batch = "mine_stops_frozen_drop", timeoutTicks = GOAL_TIMEOUT, skyAccess = true)
    public static void goesOnToTheDiamondWhenADropOfHisNeverSettles(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        // While the drop hangs he wanders off the spot he began on: the ring of ore is within the reach of a mine from anywhere.
        mountain(h);
        BlockPos cell = new BlockPos(CENTER + DROP_AT, DROP_Y, CENTER + DROP_AT);
        h.setBlock(cell, Blocks.AIR);
        ItemEntity drop = new ItemEntity(h.getLevel(), h.absolutePos(cell).getX() + .5, h.absolutePos(cell).getY() + .35, h.absolutePos(cell).getZ() + .5, new ItemStack(Items.COBBLED_DEEPSLATE));
        drop.setNoGravity(true);
        drop.setDeltaMovement(0, 0, 0);
        drop.setNeverPickUp();
        drop.setUnlimitedLifetime();
        h.getLevel().addFreshEntity(drop);
        r.c().claimDrops(List.of(drop));
        CompanionDiamondGoalTests.start(h, r, 1);
        h.onEachTick(() -> {
            h.assertTrue(r.c().isAlive(), "Died | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + CompanionDiamondGoalTests.report(h, r));
        });
        h.runAtTickTime(STARTED_BY, () -> {
            if (!r.c().mineSite().exists() || !drop.isAlive()) h.fail("The goal never began its step while the drop hangs: " + CompanionDiamondGoalTests.report(h, r));
        });
        h.succeedWhen(() -> {
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) == CompanionAgenda.State.COMPLETED, "Goal incomplete | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(CompanionDiamondGoalTests.givenToPlayer(h, r) >= 1, "No diamond for the player | " + CompanionDiamondGoalTests.report(h, r));
        });
    }

    /**
     * Run m12a/void (seed 20261031): he died with everything on him and came back to the surface with empty hands, and a creeper stood by
     * the things he went for. Without a sword he cannot meet it, so he stepped away, the pickup brought him back, and so on, 979 times in
     * 57 000 ticks, with the goal waiting for the pickup. The creeper does not leave: after a few steps away he lets the things lie
     * and the goal goes on.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = GOAL_TIMEOUT)
    public static void letsADropLieWhenACreeperWillNotLeaveItAndTheGoalGoesOn(GameTestHelper h) {
        // Held at ten health he eats loaf after loaf (CompanionEating.needsMealNow): eight were gone in some 260 ticks, and with none left the
        // goal went hunting in an arena with no animals. A stack lasts some 2000 ticks, well past the drop let lie.
        ItemStack[] bag = {new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.BREAD, 64), new ItemStack(Items.TORCH, 32), new ItemStack(Items.COBBLESTONE, 32),
                new ItemStack(Items.STICK, 8), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE)};
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, bag);
        r.c().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        // Fit, he would fight the creeper even with his fists; the drop is let lie only by one who may not. The bread he eats on the way
        // does not mend him past that while the creeper stands.
        r.c().setHealth(TOO_HURT_TO_FIGHT);
        BlockPos dropAt = h.absolutePos(new BlockPos(CENTER - CREEPER_AT - 2, GROUND + 1, CENTER));
        Creeper creeper = h.spawn(EntityType.CREEPER, new BlockPos(CENTER - CREEPER_AT, GROUND + 1, CENTER));
        creeper.setPersistenceRequired();
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ItemEntity drop = new ItemEntity(h.getLevel(), dropAt.getX() + .5, dropAt.getY(), dropAt.getZ() + .5, new ItemStack(Items.COBBLESTONE));
        drop.setDeltaMovement(0, 0, 0);
        drop.setNoPickUpDelay();
        drop.setUnlimitedLifetime();
        h.getLevel().addFreshEntity(drop);
        r.c().claimDrops(List.of(drop));
        CompanionDiamondGoalTests.start(h, r, 1);
        h.onEachTick(() -> {
            h.assertTrue(r.c().isAlive(), "Died | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(creeper.isAlive() && drop.isAlive(), "SETUP: the creeper or the drop is gone | " + CompanionDiamondGoalTests.report(h, r));
            if (r.c().getHealth() > TOO_HURT_TO_FIGHT) r.c().setHealth(TOO_HURT_TO_FIGHT);
        });
        h.succeedWhen(() -> h.assertTrue(!r.c().expeditionStage().isEmpty() || r.c().mineSite().exists(),
                "The goal still waits for the drop beside the creeper | " + CompanionDiamondGoalTests.report(h, r)));
    }

    /**
     * Run m12b/void-4 (seed 20261031): he came back to his things deep in the mine after a death, and the goal's next milestone was the iron
     * pickaxe, which wants boards and sticks: «Не нашёл доступного дерева для подготовки», over and over, as the search for logs does not
     * reach the surface from down there. A tree is on the surface: he goes up his own stairs first, makes the pickaxe there, and the goal
     * goes on. (The search window of the arena is too small to lose the trees from the bottom of the stairs, so this one guards the way up.)
     */
    @GameTest(template = "marathon_cave", timeoutTicks = GOAL_TIMEOUT)
    public static void makesThePickaxeOnTheSurfaceWhenHeIsDeepInTheMineAndNeedsWood(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = deepWithoutWood(h, true);
        h.onEachTick(() -> {
            h.assertTrue(r.c().isAlive(), "Died | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + CompanionDiamondGoalTests.report(h, r));
        });
        h.succeedWhen(() -> h.assertTrue(count(r.c(), Items.IRON_PICKAXE) >= 1, "No iron pickaxe | " + CompanionDiamondGoalTests.report(h, r)));
    }

    /**
     * The same with no tree anywhere: the goal has to stop, but not at the bottom of the mine with «Не нашёл доступного дерева» said five
     * times over: he goes up first, looks on the surface, and stops there once.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = GOAL_TIMEOUT)
    public static void stopsForWantOfWoodOnTheSurfaceNotAtTheBottomOfTheMine(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = deepWithoutWood(h, false);
        BlockPos entrance = r.c().mineSite().entrance();
        h.onEachTick(() -> {
            h.assertTrue(r.c().isAlive(), "Died | " + CompanionDiamondGoalTests.report(h, r));
            if (CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(r.c().getY() >= entrance.getY() - SURFACE_MARGIN, "The goal stopped under the ground: " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(CompanionDiamondGoalTests.goal(h, r).reason().contains("дерева"), "Stopped for another reason: " + CompanionDiamondGoalTests.report(h, r));
            h.succeed();
        });
    }

    /** Three iron ingots, a bench and no wood in the bag, deep down his own stairs; the logs, if any, stand on the surface by the entrance. The goal is taken up. */
    private static CompanionDiamondGoalTests.Rig deepWithoutWood(GameTestHelper h, boolean trees) {
        ItemStack[] bag = {new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, 32),
                new ItemStack(Items.COBBLESTONE, 46), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE)};
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, true, bag);
        CompanionEntity c = r.c();
        c.setFollowing(false);
        if (trees) for (int[] trunk : new int[][]{{CENTER - 6, CENTER + 6}, {CENTER - 4, CENTER + 8}, {CENTER - 8, CENTER + 4}})
            for (int y = GROUND + 1; y <= GROUND + 5; y++) h.setBlock(new BlockPos(trunk[0], y, trunk[1]), Blocks.OAK_LOG);
        BlockPos deep = carveMine(h, c, 0).get(PIT_STEP);
        c.teleportTo(deep.getX() + .5, deep.getY(), deep.getZ() + .5);
        CompanionDiamondGoalTests.start(h, r, 1);
        return r;
    }

    /**
     * Run full135-s7/retreat and its like: up on the surface by his dug mine after a retreat, no stone pickaxe and no stick left, the only tree
     * within reach long felled. The goal stopped for want of wood with a good iron pickaxe, torches and bread in the bag, and «продолжай» only
     * looked for the same tree again. The iron pickaxe digs the rock as well: he goes down with what he has and brings the diamond.
     */
    @GameTest(template = "marathon_cave", batch = "mine_stops_woodless", timeoutTicks = GOAL_TIMEOUT)
    public static void goesDownWithHisIronPickaxeWhenThereIsNoTreeForStoneOnes(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = onTheSurfaceWithoutWood(h, 0, TORCHES_LEFT);
        h.onEachTick(() -> {
            h.assertTrue(r.c().isAlive(), "Died | " + CompanionDiamondGoalTests.report(h, r));
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + CompanionDiamondGoalTests.report(h, r));
        });
        h.succeedWhen(() -> h.assertTrue(CompanionDiamondGoalTests.state(h, r) == CompanionAgenda.State.COMPLETED && CompanionDiamondGoalTests.givenToPlayer(h, r) >= 1,
                "No diamond for the player: " + CompanionDiamondGoalTests.report(h, r)));
    }

    /** The same with an iron pickaxe all but worn out: it is kept for ore and digs no rock, so he does not go down with it; the goal stops and says it wants wood. */
    @GameTest(template = "marathon_cave", batch = "mine_stops_woodless", timeoutTicks = GOAL_TIMEOUT)
    public static void staysUpWithAWornIronPickaxeWhenThereIsNoTree(GameTestHelper h) {
        staysUp(h, onTheSurfaceWithoutWood(h, new ItemStack(Items.IRON_PICKAXE).getMaxDamage() - WORN_LEFT, TORCHES_LEFT));
    }

    /** The same with a good iron pickaxe and a handful of torches: none are made below without sticks, so he would dig on in the dark; the goal stops as well. */
    @GameTest(template = "marathon_cave", batch = "mine_stops_woodless", timeoutTicks = GOAL_TIMEOUT)
    public static void staysUpWithAHandfulOfTorchesWhenThereIsNoTree(GameTestHelper h) {
        staysUp(h, onTheSurfaceWithoutWood(h, 0, TORCHES_TOO_FEW));
    }

    private static void staysUp(GameTestHelper h, CompanionDiamondGoalTests.Rig r) {
        int surface = r.c().mineSite().entrance().getY();
        h.onEachTick(() -> {
            h.assertTrue(r.c().getY() >= surface - SURFACE_MARGIN, "He went down: " + CompanionDiamondGoalTests.report(h, r));
            if (CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED) return;
            h.assertTrue(CompanionDiamondGoalTests.goal(h, r).reason().contains("дерева"), "Stopped for another reason: " + CompanionDiamondGoalTests.report(h, r));
            h.succeed();
        });
    }

    /** By the entrance of his dug mine, no tree anywhere, no stone pickaxe, stick or board in the bag; the iron pickaxe has this much damage. The goal is taken up. */
    private static CompanionDiamondGoalTests.Rig onTheSurfaceWithoutWood(GameTestHelper h, int damage, int torches) {
        ItemStack iron = new ItemStack(Items.IRON_PICKAXE);
        iron.setDamageValue(damage);
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, true, iron, new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 13), new ItemStack(Items.TORCH, torches),
                new ItemStack(Items.COBBLESTONE, 46), new ItemStack(Items.CRAFTING_TABLE));
        r.c().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        carveMine(h, r.c(), 0);
        CompanionDiamondGoalTests.start(h, r, 1);
        return r;
    }

    /**
     * A world with no diamonds: every mine step opens a few cells and is cut short, which counts as progress and spends no attempt, so without a
     * cap on the goal the mine would be started again for ever. With the steps all but spent, the next one that opens cells and finds nothing
     * stops the goal, and the player is told why.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = GOAL_TIMEOUT)
    public static void stopsAfterTooManyMineStepsThatFindNoDiamond(GameTestHelper h) {
        ItemStack[] bag = CompanionDiamondGoalTests.supplies(32, 4);
        for (ItemStack stack : bag) if (stack.is(Items.BREAD)) stack.setCount(12);
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, bag);
        CompanionDiamondGoalTests.start(h, r, 16);
        CompanionDiamondGoalTests.goal(h, r).counter(CompanionAgenda.MINE_STEPS)[0] = CompanionAgenda.MAX_MINE_STEPS - 1;
        long[] step = {0};
        boolean[] hurt = {false};
        h.onEachTick(() -> {
            CompanionEntity c = r.c();
            h.assertTrue(c.isAlive(), "Died | " + CompanionDiamondGoalTests.report(h, r));
            if (CompanionDiamondGoalTests.state(h, r) == CompanionAgenda.State.BLOCKED) {
                h.assertTrue(hurt[0], "The goal stopped before the last step of the cap ended | " + CompanionDiamondGoalTests.report(h, r));
                h.assertTrue(CompanionDiamondGoalTests.goal(h, r).reason().contains("заход"), "Stopped for another reason: " + CompanionDiamondGoalTests.report(h, r));
                h.succeed();
                return;
            }
            long id = c.activeWorkId();
            if (id != 0 && id != step[0]) { step[0] = id; hurt[0] = false; }
            if (id == step[0] && !hurt[0] && c.mineSite().exists() && c.mineSite().opened() >= MINE_STEP_CELLS) {
                c.setHealth(CUT_SHORT_HEALTH); c.setLastHurtByMob(EntityType.ZOMBIE.create(h.getLevel())); hurt[0] = true;
            }
        });
    }
}
