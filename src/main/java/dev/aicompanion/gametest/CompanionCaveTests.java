package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionSeal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * Caves met by the diamond mine. Arena as in the expedition tests: origin at Y -60, Oleg picks NORTH at (24,22,24), stand k is
 * (24,22-k,24-k), the tunnel feet at relative height 2, the first tunnel runs north on lanes x=24 and x=25 (feet y 2, head y 3).
 * <p>
 * The chamber is carved at x 26..30, y 2..4, z 3..7: its west wall is the plane x=25.5, so the first advance of the north tunnel
 * (z=3) opens lane 1 straight into it. The breach is the two cells (25,2,3) and (25,3,3) and happens at diamond depth. The chamber
 * touches neither the staircase (x=24) nor later advances of the tunnel (z=2 and 1 lie north of it). A long passage leaves its south
 * wall (z=7, x 31..44) clear of the east tunnel (z 4..5). Where a test needs a diamond
 * in the tunnel it is a strip at z=1, y=1, x 22..25, which becomes visible only after the breach is behind him.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCaveTests {
    private static final int SIZE = 48, CENTER = 24, GROUND = 21, DEEPSLATE_TOP = 8, DIAMOND_FEET = 2, TIMEOUT = 12000, EXPIRE_AFTER_BREACH = 1;
    private static final int CHAMBER_X0 = 26, CHAMBER_X1 = 30, CHAMBER_Z0 = 3, CHAMBER_Z1 = 7, CORRIDOR_END = 44, CORRIDOR_Z = 7;
    private static final int STRIP_Z = 1, STRIP_X0 = 22, STRIP_X1 = 25, EXPLORE_RANGE = 16;
    /** A hall east of the chamber: some 1700 cells within twenty blocks of the breach, more than the 1500 a cave's walk takes in. */
    private static final int HALL_X1 = 44, HALL_Z1 = 14, HALL_TOP = 9;
    private static final BlockPos BREACH_FEET = new BlockPos(25, DIAMOND_FEET, 3), BREACH_HEAD = BREACH_FEET.above();
    private static final String LEFT_OPEN_SAID = "до конца не вышло";
    private static final BlockPos CAVE_DIAMOND = new BlockPos(29, DIAMOND_FEET - 1, 6);

    private static final class Watch {
        boolean breached, settled, expired; // settled: the verdict is in; succeed() has cleared the arena, so per-tick checks stop
        long breachTick = -1;
        int insideTicks;
        BlockPos farthest = BREACH_FEET;
        BlockPos firstInside;
    }

    /**
     * A lit cave without mobs, one diamond in its floor and none in the tunnel: he walks in, takes it, and leaves the wall between
     * the cave and his mine closed again. He does not wander further than 16 blocks from the breach down a long passage.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void exploresASafeLitCaveTakesTheDiamondAndSealsTheBreach(GameTestHelper h) {
        Set<BlockPos> cave = build(h, false, true, true);
        CompanionEntity c = rig(h);
        h.setBlock(CAVE_DIAMOND, Blocks.DEEPSLATE_DIAMOND_ORE);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
            BlockPos feet = rel(h, c.blockPosition());
            if (cave.contains(feet) && feet.distSqr(BREACH_FEET) > EXPLORE_RANGE * EXPLORE_RANGE) w.farthest = feet;
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (count(c, Items.DIAMOND) < 1) problems.add("the diamond in the cave was not taken");
            if (w.farthest != BREACH_FEET) problems.add("walked " + w.farthest.toShortString() + " in the cave, farther than " + EXPLORE_RANGE + " from the breach");
        }));
    }

    /**
     * A lit cave with no mob in it, but bigger than the walk that judges a cave: what is past the walked part (mobs, drops, water) is not
     * in the facts, so it is no safe cave to look over (runs tbr4, tbr5 of 314159/void-4: dead in such a cave). He seals the breach without
     * setting foot in it and digs on to the diamond in the tunnel.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCaveTooBigToJudgeIsSealedNotLookedOver(GameTestHelper h) {
        Set<BlockPos> cave = build(h, true, false, true);
        for (int x = CHAMBER_X0; x <= HALL_X1; x++) for (int z = CHAMBER_Z0; z <= HALL_Z1; z++) for (int y = DIAMOND_FEET; y <= HALL_TOP; y++) {
            BlockPos cell = new BlockPos(x, y, z);
            if (cave.add(cell)) h.setBlock(cell, Blocks.AIR);
        }
        for (int x = CHAMBER_X0 + 2; x <= HALL_X1; x += 6) for (int z = CHAMBER_Z0 + 2; z <= HALL_Z1; z += 6) h.setBlock(new BlockPos(x, HALL_TOP + 1, z), Blocks.GLOWSTONE);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
            enteredThe(h, c, cave, w);
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (count(c, Items.DIAMOND) < 1) problems.add("no diamond: he did not dig on");
            if (w.insideTicks > 0) problems.add("stood in the cave for " + w.insideTicks + " ticks, first at " + w.firstInside.toShortString());
        }));
    }

    /**
     * A dark chamber with a shaft up to the sky, a ravine deep under his entrance: the air open above is no outside there but a cave
     * (Oleg 05.12; seed 20261031 died in such a ravine, left open). He plugs the breach without setting foot in it and digs on to the diamond.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aRavineOpenToTheSkyIsSealedLikeACave(GameTestHelper h) {
        Set<BlockPos> cave = build(h, true, false, false);
        for (int y = DIAMOND_FEET + 3; y <= GROUND; y++) for (int x = CHAMBER_X0; x <= CHAMBER_X0 + 1; x++) for (int z = CHAMBER_Z0; z <= CHAMBER_Z0 + 1; z++) {
            BlockPos cell = new BlockPos(x, y, z);
            cave.add(cell);
            h.setBlock(cell, Blocks.AIR);
        }
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
            enteredThe(h, c, cave, w);
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (count(c, Items.DIAMOND) < 1) problems.add("no diamond: he did not dig on");
            if (w.insideTicks > 0) problems.add("stood in the cave for " + w.insideTicks + " ticks, first at " + w.firstInside.toShortString());
        }));
    }

    /** Coal taken in the cave for torches is not told as diamonds: what he says he took there counts the diamond ore only. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void coalTakenInTheCaveIsNotToldAsDiamonds(GameTestHelper h) {
        Set<BlockPos> cave = build(h, false, true, true);
        CompanionEntity c = rig(h);
        h.setBlock(CAVE_DIAMOND, Blocks.DEEPSLATE_COAL_ORE);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> {
            if (w.settled || c.isGatheringTask() || c.isWorking() || c.workResult(id) == null) return;
            w.settled = true;
            String said = String.valueOf(c.workResult(id));
            h.assertTrue(said.contains("Наткнулся на пещеру") && !h.getBlockState(CAVE_DIAMOND).is(Blocks.DEEPSLATE_COAL_ORE), "SETUP: the cave or its coal was not reached, the test proves nothing: " + said);
            h.assertTrue(!said.contains("Взял в пещере алмазов"), "The coal was told as diamonds: " + said);
            h.succeed();
        });
    }

    /**
     * A dark cave with two zombies that come for him, no diamond in it, diamonds ahead in the tunnel: the breach is closed, he
     * never sets foot in the cave, digs on and ends with the diamond.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void sealsACaveWithTwoZombiesAndKeepsDigging(GameTestHelper h) {
        Set<BlockPos> cave = build(h, true, false, false);
        CompanionEntity c = rig(h);
        List<Zombie> zombies = List.of(hostile(h, EntityType.ZOMBIE, 28, 5), hostile(h, EntityType.ZOMBIE, 29, 6));
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null && h.getTick() % 20 == 0) zombie.setTarget(c);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
            enteredThe(h, c, cave, w);
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (count(c, Items.DIAMOND) < 1) problems.add("no diamond: he did not dig on");
            if (w.insideTicks > 0) problems.add("stood in the cave for " + w.insideTicks + " ticks, first at " + w.firstInside.toShortString());
        }));
    }

    /**
     * The bag holds no block to plug with when the tunnel breaks into a dark cave (seed 7741901, lava: the blocks went into the
     * stairs and the plugs above): he cuts stone from the wall beside him with his own pickaxe, closes the breach and digs on to the
     * diamond, instead of judging the cave very dangerous for want of blocks and standing down with the breach open.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void cutsStoneFromTheWallWhenTheBagHasNoBlocksToSealABreach(GameTestHelper h) {
        Set<BlockPos> cave = build(h, true, false, false);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            if (!w.breached && rel(h, c.blockPosition()).getY() <= DIAMOND_FEET) emptyOfBlocks(c);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (count(c, Items.DIAMOND) < 1) problems.add("no diamond: he did not dig on");
            String said = String.valueOf(c.workResult(id));
            if (said.contains("заделать нечем") || said.contains("заделывать нечем")) problems.add("stood down for want of blocks: " + said);
        }));
    }

    /**
     * The step's time runs out a tick after the breach is opened, with two zombies in the dark cave: the step waits for the
     * cave episode and does not end with the breach open.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void closesTheBreachWhenTheStepTimeRunsOutInTheCave(GameTestHelper h) {
        Set<BlockPos> cave = build(h, true, false, false);
        CompanionEntity c = rig(h);
        List<Zombie> zombies = List.of(hostile(h, EntityType.ZOMBIE, 28, 5), hostile(h, EntityType.ZOMBIE, 29, 6));
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            if (w.breached && !w.expired && h.getTick() >= w.breachTick + EXPIRE_AFTER_BREACH) {
                w.expired = true;
                c.expireExpeditionStep();
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null && h.getTick() % 20 == 0) zombie.setTarget(c);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (!w.expired) problems.add("SETUP: the step time never ran out in the cave");
            if (String.valueOf(c.workResult(id)).contains(LEFT_OPEN_SAID)) problems.add("he told of a breach left open, and it is closed");
        }));
    }

    /**
     * The step's time runs out a tick after the tunnel opens a safe lit cave, the advance still under way: there is no look about
     * the cave, the breach is closed at once and the step does not end with it open.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void closesTheBreachOfASafeCaveWhenTheStepTimeRunsOut(GameTestHelper h) {
        Set<BlockPos> cave = build(h, false, false, true);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            if (w.breached && !w.expired && h.getTick() >= w.breachTick + EXPIRE_AFTER_BREACH) {
                w.expired = true;
                c.expireExpeditionStep();
            }
            enteredThe(h, c, cave, w);
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (!w.expired) problems.add("SETUP: the step time never ran out at the cave");
            if (String.valueOf(c.workResult(id)).contains(LEFT_OPEN_SAID)) problems.add("he told of a breach left open, and it is closed");
            if (w.insideTicks > 0) problems.add("went into the cave with the step's time out, for " + w.insideTicks + " ticks");
        }));
    }

    /**
     * A creeper stands in a dark cave a few blocks from the breach. It is switched off (NoAI), so it can neither swell nor walk:
     * a live one would explode at the breach and kill or maim him before any judgement could be made, which tests luck, not
     * the decision. What is checked is what he does about it: he never touches it, never enters, and closes the breach.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void backsOffFromACreeperAndSealsWithoutHittingIt(GameTestHelper h) {
        Set<BlockPos> cave = build(h, true, false, false);
        CompanionEntity c = rig(h);
        Creeper creeper = hostile(h, EntityType.CREEPER, 28, 5);
        creeper.setNoAi(true);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            h.assertTrue(creeper.isAlive() && creeper.getHealth() >= creeper.getMaxHealth(), "He hurt the creeper: health " + creeper.getHealth() + "/" + creeper.getMaxHealth()
                    + ", alive " + creeper.isAlive() + " | " + summary(h, c, w, cave) + " | " + report(c));
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
            enteredThe(h, c, cave, w);
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> {
            if (w.insideTicks > 0) problems.add("stood in the cave for " + w.insideTicks + " ticks, first at " + w.firstInside.toShortString());
        }));
    }

    /**
     * The same cave with a live creeper that cannot walk (speed 0) but swells when he comes within three blocks: whatever he does about
     * it (the sword, the dance, a block between them) he lives, the breach is closed in the end and the order has ended.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLiveCreeperAtTheBreachCostsHimNothingAndTheBreachIsClosed(GameTestHelper h) {
        Set<BlockPos> cave = build(h, true, false, false);
        CompanionEntity c = rig(h);
        Creeper creeper = hostile(h, EntityType.CREEPER, 28, 5);
        creeper.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        long id = start(h, c, 1);
        Watch w = new Watch();
        h.onEachTick(() -> {
            if (w.settled) return;
            watch(h, c, w);
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + ", creeper " + creeper.isAlive() + " | " + report(c));
        });
        h.runAtTickTime(TIMEOUT - 5, () -> h.fail("Out of time. " + summary(h, c, w, cave) + " | " + report(c)));
        h.onEachTick(() -> settle(h, c, id, w, cave, problems -> { }));
    }

    /** Once the order has ended: the breach was reached at all (otherwise the test proves nothing), no air path joins the cave and his mine, plus the test's own checks. */
    private static void settle(GameTestHelper h, CompanionEntity c, long id, Watch w, Set<BlockPos> cave, Consumer<List<String>> own) {
        if (c.isGatheringTask() || c.isWorking() || c.workResult(id) == null) return;
        w.settled = true;
        List<String> problems = new ArrayList<>();
        if (!w.breached) problems.add("SETUP: the tunnel never broke into the cave");
        BlockPos leak = leak(h, cave);
        if (leak != null) problems.add("the breach is open: air runs from the cave into " + leak.toShortString());
        if (!c.isAlive()) problems.add("dead");
        own.accept(problems);
        String state = summary(h, c, w, cave) + " | result: " + c.workResult(id) + " | " + report(c);
        if (problems.isEmpty()) h.succeed();
        else h.fail("Cave not handled: " + problems + " | " + state);
    }

    private static String summary(GameTestHelper h, CompanionEntity c, Watch w, Set<BlockPos> cave) {
        BlockPos leak = leak(h, cave);
        return "at " + rel(h, c.blockPosition()).toShortString() + ", hp " + c.getHealth() + ", breach opened at tick " + w.breachTick
                + ", breach cells " + h.getBlockState(BREACH_FEET).getBlock() + "/" + h.getBlockState(BREACH_HEAD).getBlock()
                + ", leak " + (leak == null ? "none" : leak.toShortString()) + ", ticks in cave " + w.insideTicks;
    }

    private static void watch(GameTestHelper h, CompanionEntity c, Watch w) {
        if (w.breached || !isOpen(h, BREACH_FEET) && !isOpen(h, BREACH_HEAD)) return;
        w.breached = true;
        w.breachTick = h.getTick();
        AICompanionMod.LOGGER.info("Cave test: breach {} / {} opened at tick {}, he stands at {}", BREACH_FEET.toShortString(), BREACH_HEAD.toShortString(), w.breachTick, rel(h, c.blockPosition()).toShortString());
    }

    private static void enteredThe(GameTestHelper h, CompanionEntity c, Set<BlockPos> cave, Watch w) {
        BlockPos feet = rel(h, c.blockPosition());
        if (!cave.contains(feet)) return;
        if (w.firstInside == null) w.firstInside = feet;
        w.insideTicks++;
    }

    /** The first open cell outside the cave reachable from the cave through open cells, or null when the cave is closed off. */
    static BlockPos leak(GameTestHelper h, Set<BlockPos> cave) {
        Deque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos cell : cave) if (isOpen(h, cell) && seen.add(cell)) queue.add(cell);
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                // Over the ground is the open sky a ravine's cave reaches, not his mine.
                if (next.getY() > GROUND || !isOpen(h, next) || !seen.add(next)) continue;
                if (!cave.contains(next)) return next;
                queue.add(next);
            }
        }
        return null;
    }

    /** No collision shape and no fluid: what a zombie walks through. A torch counts as open. */
    static boolean isOpen(GameTestHelper h, BlockPos rel) {
        var state = h.getBlockState(rel);
        var abs = h.absolutePos(rel);
        return state.getCollisionShape(h.getLevel(), abs).isEmpty() && state.getFluidState().isEmpty();
    }

    /** The chamber (and, when asked, a long passage east of it), lit or dark, and the diamond strip in the tunnel when asked. */
    private static Set<BlockPos> build(GameTestHelper h, boolean strip, boolean corridor, boolean lit) {
        mountain(h, strip);
        Set<BlockPos> cells = new HashSet<>();
        for (int x = CHAMBER_X0; x <= CHAMBER_X1; x++) for (int z = CHAMBER_Z0; z <= CHAMBER_Z1; z++) for (int y = DIAMOND_FEET; y <= DIAMOND_FEET + 2; y++) cells.add(new BlockPos(x, y, z));
        if (corridor) for (int x = CHAMBER_X1 + 1; x <= CORRIDOR_END; x++) for (int y = DIAMOND_FEET; y <= DIAMOND_FEET + 1; y++) cells.add(new BlockPos(x, y, CORRIDOR_Z));
        for (BlockPos cell : cells) h.setBlock(cell, Blocks.AIR);
        if (lit) {
            h.setBlock(new BlockPos(27, DIAMOND_FEET, CHAMBER_Z1), Blocks.TORCH);
            h.setBlock(new BlockPos(29, DIAMOND_FEET, CHAMBER_Z1), Blocks.TORCH);
            h.setBlock(new BlockPos(28, DIAMOND_FEET + 3, 5), Blocks.GLOWSTONE);
            if (corridor) for (int x : new int[]{33, 39, CORRIDOR_END}) h.setBlock(new BlockPos(x, DIAMOND_FEET + 2, CORRIDOR_Z), Blocks.GLOWSTONE);
        }
        return cells;
    }

    private static <T extends Mob> T hostile(GameTestHelper h, EntityType<T> type, int x, int z) {
        T mob = h.spawn(type, x, DIAMOND_FEET, z);
        mob.setPersistenceRequired();
        // The sky light of a freshly built mountain lags behind it: by day a mob in the chamber can burn before the cave opens.
        mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        return mob;
    }

    /** Bedrock floor and walls, deepslate up to Y -52, stone, dirt, grass; the strip of deepslate diamond ore under the tunnel when asked. */
    private static void mountain(GameTestHelper h, boolean strip) {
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

    private static CompanionEntity rig(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        ItemStack[] bag = {new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, 16)};
        for (int slot = 0; slot < bag.length; slot++) companion.setItem(slot, bag[slot]);
        return companion;
    }

    /** Every block he could plug with leaves the bag: what the stairs and the plugs above have used up. */
    private static void emptyOfBlocks(CompanionEntity companion) {
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (CompanionSeal.seals(companion.getItem(slot))) companion.setItem(slot, ItemStack.EMPTY);
    }
}
