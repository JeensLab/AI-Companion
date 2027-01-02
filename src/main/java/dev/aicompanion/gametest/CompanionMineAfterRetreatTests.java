package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.start;
import static dev.aicompanion.gametest.CompanionMineFightTests.armed;
import static dev.aicompanion.gametest.CompanionMineFightTests.skeleton;
import static dev.aicompanion.gametest.CompanionMineFightTests.zombie;

/**
 * Ticket 159, run h2b-s7/descent (tick 466622): a trip ended by a retreat, he rested up to eighteen health at the entrance behind the plug,
 * and then walked back down his own stairs for his drops lying in the mine, to the zombies that had followed him, and died there.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineAfterRetreatTests {
    private static final float HURT = 7, FIT = 18;
    /** The wound comes this many steps down; for the {@link #STAY_TICKS} after the trip he stays on the plug's level. */
    private static final int WOUND_DEPTH = 8, STAY_TICKS = 600, TRIP_TICKS = 3000, FIRST_ZOMBIE = 3, ZOMBIES = 3, DROPS = 3, DROPS_AT = 12, DROP_TARGET_BY = 200, FLIP_TICKS = 20;
    /**
     * The pit away from the mine (the arena's diagonal corner, off every axis the stairs may run along): a ramp of {@link #RAMP} steps down from the
     * ground to a floor three blocks below it, still under the plug's height. {@link #HIT_EVERY}: ticks between the zombie's blows at the player.
     */
    private static final int PIT_X = 40, PIT_Z = 40, RAMP = 3, PIT_FEET = GROUND + 1 - RAMP, PIT_HALF = 2, HIT_EVERY = 40;
    /** The pit by the mine's entrance (a wall of rock between it and the stairs): within the mine's column, below the plug, a few blocks from the player on its ramp. */
    private static final int NEAR_PIT_X = 29, NEAR_PIT_Z = 24;

    private CompanionMineAfterRetreatTests() { }

    /** The trip over by a retreat, healthy again, his own drops lying on the stairs far below the plug, no mob about: he does not go down for them. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterARetreatHealthyAgainHeDoesNotGoDownTheMineForHisDrops(GameTestHelper h) { afterRetreat(h, Scene.STAIRS_DROPS); }

    /** Zombies on the steps right below the plug, no drops: they do not bring him down either. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterARetreatHealthyAgainHeDoesNotGoDownTheMineToZombiesOnTheSteps(GameTestHelper h) { afterRetreat(h, Scene.STAIRS_ZOMBIES); }

    /** A bow skeleton among the zombies below the plug does not draw him down into the crowd either. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterARetreatHealthyAgainHeDoesNotGoDownTheMineToASkeletonAndZombiesOnTheSteps(GameTestHelper h) { afterRetreat(h, Scene.STAIRS_BOW); }

    /**
     * A skeleton with its AI on below the plug, in his sight, he with the sword only: the target goals do not give him the skeleton again and again
     * (the hurt-by goal kept it every other tick, ticket 159 review), and he does not walk down to it.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterARetreatHealthyAgainHeDoesNotGoDownTheMineToASkeletonThatSeesHim(GameTestHelper h) { afterRetreat(h, Scene.STAIRS_SKELETON); }

    /**
     * What the plug does not touch: a drop of his lying below the plug's height but off the mine, in a pit on lower ground (the plug stays in the
     * record until the next trip, wherever he goes), is fetched all the same.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void withARetreatPlugStandingHeStillFetchesHisDropFromAPitAwayFromTheMine(GameTestHelper h) { afterRetreat(h, Scene.PIT_DROP); }

    /** And a zombie in that pit that attacks the player is walked down to and struck, as always. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void withARetreatPlugStandingHeStillGoesDownToAZombieInAPitThatAttacksThePlayer(GameTestHelper h) { afterRetreat(h, Scene.PIT_FOE); }

    /**
     * Ticket 159, review of #452: a zombie in an open pit next to the entrance, lower than the plug and inside the mine's column, attacks the player
     * standing two or three blocks from it on the pit's ramp: reachable from the surface, not down the closed stairway, so he strikes it.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void withARetreatPlugStandingHeStrikesAZombieInAPitByTheEntranceThatAttacksThePlayerNearby(GameTestHelper h) { afterRetreat(h, Scene.PIT_FOE_BY_THE_MINE); }

    /** The control of that scene: the plug broken before the zombie comes. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void withTheRetreatPlugBrokenHeStrikesAZombieInAPitByTheEntranceThatAttacksThePlayerNearby(GameTestHelper h) { afterRetreat(h, Scene.PIT_FOE_BY_THE_MINE_OPEN); }

    /** What the second half of the trip leaves below the plug and what lies in the pit (away from the mine, or by its entrance). */
    private enum Scene { STAIRS_DROPS, STAIRS_ZOMBIES, STAIRS_BOW, STAIRS_SKELETON, PIT_DROP, PIT_FOE, PIT_FOE_BY_THE_MINE, PIT_FOE_BY_THE_MINE_OPEN }

    private static void afterRetreat(GameTestHelper h, Scene scene) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos entrance = stairs.get(0);
        boolean byTheMine = scene == Scene.PIT_FOE_BY_THE_MINE || scene == Scene.PIT_FOE_BY_THE_MINE_OPEN;
        boolean pit = scene == Scene.PIT_DROP || scene == Scene.PIT_FOE || byTheMine;
        int pitX = byTheMine ? NEAR_PIT_X : PIT_X, pitZ = byTheMine ? NEAR_PIT_Z : PIT_Z;
        if (pit) carvePit(h, pitX, pitZ);
        BlockPos pitFloor = h.absolutePos(new BlockPos(pitX, PIT_FEET, pitZ));
        // No bread: a meal would mend the wound where he stands (CompanionMineRetreatFightTests.blastDrop).
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        start(h, c, 1);
        long begun = h.getTick();
        long[] over = {-1};
        boolean[] hurt = {false}, retreated = {false}, saw = {false};
        long[] hitAt = {-1};
        int[] targetTicks = {0};
        Zombie[] foe = {null};
        List<Zombie> zombies = new ArrayList<>();
        List<net.minecraft.world.entity.Mob> crowd = new ArrayList<>();
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            String trace = " | he at " + rel(h, c.blockPosition()).toShortString() + ", entrance " + rel(h, entrance).toShortString() + ", health " + c.getHealth()
                    + ", stage " + stage + ", since the end " + (over[0] < 0 ? "-" : h.getTick() - over[0]) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (over[0] < 0) {
                h.assertTrue(h.getTick() - begun < TRIP_TICKS, "SETUP: the trip did not end by a retreat in time" + trace);
                if (!hurt[0]) {
                    // Some steps down: the wound that sends him up (below the cave's very low health, as ticket 138's blast).
                    if (("DESCEND".equals(stage) || "BRANCH".equals(stage)) && entrance.getY() - c.getBlockY() >= WOUND_DEPTH) { c.setHealth(HURT); hurt[0] = true; }
                    return;
                }
                if ("RETREAT".equals(stage)) {
                    retreated[0] = true;
                    // At the top of his stairs the rest is cut short: he is fit as the real rest ends.
                    if (c.getBlockY() >= entrance.getY() && c.getHealth() < FIT) c.setHealth(FIT);
                    return;
                }
                if (!retreated[0] || !stage.isEmpty()) return;
                over[0] = h.getTick();
                h.assertTrue(c.getBlockY() >= stairs.get(1).getY(), "SETUP: the trip ended below its own plug" + trace);
                h.assertTrue(c.mineSite().plug() != null, "SETUP: no plug of the retreat stands" + trace);
                if (scene == Scene.STAIRS_SKELETON) {
                    // His arrows may land: the health is topped up each tick below, so that a wound is not what holds him.
                    crowd.add(skeleton(h, stairs.get(FIRST_ZOMBIE)));
                }
                else if (scene == Scene.STAIRS_ZOMBIES || scene == Scene.STAIRS_BOW) for (int k = 0; k < ZOMBIES; k++) {
                    // Stuck below the plug as the crowd of the real run was; standing, they are in sight and out of his reach. The first of the bow crowd is a skeleton.
                    boolean bow = scene == Scene.STAIRS_BOW && k == 0;
                    net.minecraft.world.entity.Mob mob = bow ? skeleton(h, stairs.get(FIRST_ZOMBIE + k)) : zombie(h, stairs.get(FIRST_ZOMBIE + k));
                    mob.setNoAi(true);
                    crowd.add(mob);
                    if (mob instanceof Zombie zombie) zombies.add(zombie);
                }
                else if (scene == Scene.PIT_FOE || byTheMine) {
                    // In the pit, a zombie at the player, who waits at the top of the ramp (by the mine: on its second step, a few blocks from the zombie):
                    // the guard's target, below the plug's height. The control has the plug broken before the zombie comes.
                    if (scene == Scene.PIT_FOE_BY_THE_MINE_OPEN) h.getLevel().setBlock(c.mineSite().plug(), Blocks.AIR.defaultBlockState(), 2 | 16);
                    foe[0] = zombie(h, pitFloor);
                    foe[0].setNoAi(true);
                    var player = h.getLevel().getPlayerByUUID(c.getOwnerId());
                    BlockPos top = h.absolutePos(new BlockPos(byTheMine ? pitX - RAMP + 1 : pitX - RAMP, GROUND + 1, pitZ));
                    player.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
                }
                else {
                    // His own drops: on the stairs well below the plug, or on the floor of the pit; tagged as his harvest, not rubble (diorite).
                    List<ItemEntity> drops = new ArrayList<>();
                    for (int k = 0; k < DROPS; k++) {
                        BlockPos at = pit ? h.absolutePos(new BlockPos(pitX + k, PIT_FEET, pitZ)) : stairs.get(DROPS_AT + k);
                        ItemEntity drop = new ItemEntity(h.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, new ItemStack(Items.DIORITE, 4));
                        h.getLevel().addFreshEntity(drop);
                        drops.add(drop);
                    }
                    c.claimDrops(drops);
                }
                c.setHealth(FIT);
                return;
            }
            for (Zombie zombie : zombies) {
                if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            }
            for (net.minecraft.world.entity.Mob mob : crowd) saw[0] |= c.hasLineOfSight(mob);
            if (pit) {
                // The plug stands all the while; what lies in the pit is none of its business.
                h.assertTrue(c.mineSite().plug() != null, "SETUP: the plug is gone" + trace);
                if (scene == Scene.PIT_DROP) {
                    if (count(c, Items.DIORITE) > 0) h.succeed();
                } else {
                    // The zombie hits the player now and then (a noAi one cannot); the guard goal answers a fresh blow.
                    var player = h.getLevel().getPlayerByUUID(c.getOwnerId());
                    if (foe[0].isAlive() && h.getTick() - hitAt[0] >= HIT_EVERY) {
                        player.setHealth(player.getMaxHealth());
                        player.hurt(h.getLevel().damageSources().mobAttack(foe[0]), 1);
                        hitAt[0] = h.getTick();
                    }
                    if (!foe[0].isAlive()) h.succeed();
                }
                h.assertTrue(h.getTick() - over[0] < STAY_TICKS, "He did not " + (scene == Scene.PIT_DROP ? "fetch his drop from" : "strike the zombie in") + " the pit in " + STAY_TICKS + " ticks" + trace);
                return;
            }
            if (scene == Scene.STAIRS_SKELETON && c.getHealth() < FIT) c.setHealth(FIT);
            if (h.getTick() - over[0] >= DROP_TARGET_BY && crowd.contains(c.getTarget())) targetTicks[0]++;
            // A noAi crowd is no target at all; a skeleton that sees him may be one for the odd tick (a hit of its arrow) but not tick after tick.
            h.assertTrue(targetTicks[0] <= (scene == Scene.STAIRS_SKELETON ? FLIP_TICKS : 0), "A foe below the plug is his target again and again: " + targetTicks[0] + " ticks" + trace);
            // The plug is the top of his stairs: off it and down the steps below is the walk to the drops or to the zombies (the rest of the mine is far below).
            h.assertTrue(c.getBlockY() >= stairs.get(1).getY(), "He went down the steps below the plug" + trace);
            if (h.getTick() - over[0] < STAY_TICKS) return;
            // Not that he never saw them: a noAi zombie out of his sight would pass this test for nothing.
            // He may notice them, but he lets them go: a target kept counts as a fight (no sleep, no deeds) until the next trip.
            h.assertTrue(crowd.isEmpty() || saw[0], "He never saw the crowd below the plug: the test did not meet the case it is about" + trace);
            h.succeed();
        });
    }

    /** The ramp west of the pit and its floor, open to the sky, dug into the mountain; the cells are free of rock up to the sky. */
    private static void carvePit(GameTestHelper h, int pitX, int pitZ) {
        for (int x = pitX - RAMP; x <= pitX + PIT_HALF; x++) for (int z = pitZ - PIT_HALF; z <= pitZ + PIT_HALF; z++) {
            int feet = Math.max(PIT_FEET, GROUND + 1 - (x - (pitX - RAMP)));
            for (int y = feet; y <= GROUND + 4; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }
}
