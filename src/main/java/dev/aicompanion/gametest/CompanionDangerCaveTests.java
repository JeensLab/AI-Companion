package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * Fight or not on a mine trip (ticket 44, CompanionDanger), in the middle of a cave episode: the crowd at a breach being sealed is the cave's to judge, not the trip's alarm.
 * An alarm there left the breach open and shunned the cave, which cut the mine back above it (run d44on7/descent seed 7: the way down was lost, the goal blocked five times).
 * The same holds for the whole trip: a crowd above his reserve but below twice it is fought, not retreated from.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerCaveTests {
    private static final int PASSAGE_LENGTH = 4, PASSAGE_OFFSET = 2, PASSAGE_HEIGHT = 2, CROWD = 3, FIGHT_CROWD = 4, STRIKE_TICKS = 100, OVERWHELMING_CROWD = 6, RETREAT_TICKS = 60, OFF_HIS_STAIRS = 7, CLIMB_TICKS = 240, UP = 3, STEPS_CUT = 5, WALL_AT = 3, WALL_TO = 4, CROWD_BEHIND = 9, CROWD_AHEAD = 2, SKELETON_AT = 13, ANSWER_TICKS = 400, HIDE_AT = 20, HIDDEN = 140, ALARM_TICKS = 100, LEDGE_OFF = 4, BACK_TICKS = 900;
    private static final double WEAK_BLOW = 1, SLOW_ZOMBIE = .2, UNKILLABLE = 1024;

    /**
     * The breach of a cave is being sealed and three zombies (18 against his reserve of 16: a stone sword) wake in the passage he stands in: no climb up the stairs, no standing off,
     * a zombie is struck with the sword, and when the plugs are in the stairs are all still his (no stand of them shunned).
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCrowdAtABreachBeingSealedIsFoughtNotRetreatedFrom(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        for (int dx = -PASSAGE_LENGTH; dx <= 1; dx++) for (int dy = 0; dy < PASSAGE_HEIGHT; dy++) {
            h.getLevel().setBlock(foot.offset(dx, dy, -PASSAGE_OFFSET), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        CompanionMineFightTests.place(c, stairs.get(stairs.size() - 3));
        CompanionDanger.configure(c, true);
        List<Zombie> zombies = new ArrayList<>();
        for (int k = 0; k < CROWD; k++) {
            Zombie zombie = CompanionMineFightTests.zombie(h, foot.offset(-3 - k % 2, 0, -PASSAGE_OFFSET));
            // A wound sends him up whatever the alarm does (the retreat of the health limit): the blows are one health, so only the crowd is in question.
            zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
            zombie.setNoAi(true);
            zombies.add(zombie);
        }
        long[] sealing = {-1};
        boolean[] struck = {false}, hot = {false};
        start(h, c, 1);
        h.onEachTick(() -> {
            String phase = c.expeditionCavePhase();
            if (sealing[0] < 0 && phase.equals("SEAL")) {
                sealing[0] = h.getTick();
                CompanionMineFightTests.place(c, foot.offset(0, 0, -PASSAGE_OFFSET));
                for (Zombie zombie : zombies) zombie.setNoAi(false);
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null && h.getTick() % 20 == 0) zombie.setTarget(c);
            String trace = " | stage " + c.expeditionStage() + ", cave phase " + phase + ", first shunned stand " + c.mineSite().firstShunned() + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + ", health " + c.getHealth() + ", hand " + c.getMainHandItem().getItem() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (sealing[0] < 0) return;
            h.assertTrue(!"RETREAT".equals(c.expeditionStage()) && !"CLIMB".equals(c.expeditionStage()), "The crowd at the breach sent him up the stairs" + trace);
            for (Zombie zombie : zombies) struck[0] |= zombie.getHealth() < zombie.getMaxHealth();
            double[] scales = CompanionDanger.scales(c);
            hot[0] |= scales[1] > scales[0];
            h.assertTrue(struck[0] || h.getTick() - sealing[0] < STRIKE_TICKS, "No zombie was struck while the cave was being sealed" + trace);
            // The episode is over, the breach plugged on his side: the stairs are whole.
            if (phase.equals("IDLE") && struck[0]) {
                h.assertTrue(c.mineSite().firstShunned() == -1, "The cave was shunned and the stairs cut back" + trace);
                h.assertTrue(hot[0], "The crowd never outweighed him: the scene proves nothing" + trace);
                h.succeed();
            }
        });
    }

    /**
     * On a mine trip, once the mine is located, four zombies (24 against his reserve of 16: a stone sword, a crowd above it but below twice it) wake close to him in the chamber at the foot of the
     * stairs: no trip retreat and no standing off, a zombie is struck by him. Their blows are one health, so only the crowd is in question (a wound sends him up whatever the alarm does).
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCrowdAboveHisReserveButBelowTwiceItOnATripIsFoughtNotRetreatedFrom(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = CompanionMineFightTests.chamber(h, stairs);
        CompanionMineFightTests.place(c, foot);
        CompanionDanger.configure(c, true);
        List<Zombie> zombies = new ArrayList<>();
        boolean[] hot = {false};
        start(h, c, 1);
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            // The locating of the mine has no alarm at all: the crowd wakes once the trip is under way.
            if (zombies.isEmpty() && !stage.isEmpty() && !stage.equals("LOCATE")) {
                for (int k = 0; k < FIGHT_CROWD; k++) {
                    Zombie zombie = CompanionMineFightTests.zombie(h, foot.offset(3, 0, k - 2));
                    zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
                    zombies.add(zombie);
                }
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null && h.getTick() % 20 == 0) zombie.setTarget(c);
            // The look is made this tick; with the crowd above his reserve it is a danger, and on a trip he holds off only from an overwhelming one.
            boolean holds = !zombies.isEmpty() && CompanionDanger.dangerous(c);
            double[] scales = CompanionDanger.scales(c);
            hot[0] |= scales[1] > scales[0];
            String trace = " | stage " + stage + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", scales " + java.util.Arrays.toString(scales) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(!"RETREAT".equals(stage) && !"CLIMB".equals(stage), "A crowd he can take sent him up the stairs" + trace);
            h.assertTrue(!holds, "He held off from a crowd he can take on a trip" + trace);
            boolean struck = false;
            for (Zombie zombie : zombies) struck |= zombie.getLastHurtByMob() == c;
            if (struck) {
                h.assertTrue(hot[0], "The crowd never outweighed him: the scene proves nothing" + trace);
                h.succeed();
            }
        });
    }

    /**
     * On a trip, six zombies (36 against his reserve of 16: twice it and more) with AI come at him in the chamber, his bag with the blocks of a column in it: the column
     * (CompanionHighGround, a goal above the work's) must not take the turn with the trip's alarm raised, as it did on a wound (ticket 137): the retreat begins within {@link #RETREAT_TICKS}.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void anOverwhelmingCrowdOnATripSendsHimUpAndNoColumnHoldsTheTurn(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = CompanionMineFightTests.chamber(h, stairs);
        CompanionMineFightTests.place(c, foot.east(3));
        CompanionDanger.configure(c, true);
        List<Zombie> zombies = new ArrayList<>();
        long begun = h.getTick();
        long[] woke = {-1};
        start(h, c, 1);
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            // They come once the trip is under way: the locating of the mine has no alarm. Slower than he is, and with AI, set on him.
            if (woke[0] < 0) {
                h.assertTrue(h.getTick() - begun < TIMEOUT / 2, "SETUP: the descent never began, stage " + stage + " | " + report(c));
                if (stage.isEmpty() || stage.equals("LOCATE")) return;
                woke[0] = h.getTick();
                for (int k = 0; k < OVERWHELMING_CROWD; k++) {
                    Zombie zombie = CompanionMineFightTests.zombie(h, foot.offset(8, 0, k - 3));
                    zombie.getAttribute(Attributes.MOVEMENT_SPEED).removeModifiers();
                    zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW_ZOMBIE);
                    zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
                    zombies.add(zombie);
                }
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            String trace = " | stage " + stage + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", task " + c.getLastTaskResult() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if ("RETREAT".equals(stage) || "CLIMB".equals(stage)) { h.succeed(); return; }
            h.assertTrue(h.getTick() - woke[0] <= RETREAT_TICKS, "The retreat did not begin in " + RETREAT_TICKS + " ticks of the crowd's waking" + trace);
        });
    }

    /**
     * At full health a fight has taken him seven blocks off the foot of his stairs when a crowd twice his gear comes (runs zcd/void and zcd/void-4 on 1107da5e2, seed 20261031): the alarm
     * sends him back to his stairs and up them. It ended the trip where he stood, in the midst of the crowd: an unhurt man looked for his way within three and a half blocks only.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void offHisStairsAtFullHealthAnOverwhelmingCrowdSendsHimBackToThemAndUp(GameTestHelper h) { crowdOffHisStairs(h, false, CROWD_BEHIND); }

    /** The same with a wall across the chamber between him and the stairs, open at one end: round it on foot, not straight at it (a review of the first fix, 22.12). */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void offHisStairsBehindAWallAnOverwhelmingCrowdSendsHimRoundItAndUp(GameTestHelper h) { crowdOffHisStairs(h, true, CROWD_BEHIND); }

    /**
     * The crowd stands between him and his stairs: with no way back through its midst there is no retreat at all. Ending the trip there left him to step off deeper into
     * the cave (mine run mobs, seed 20261031, dead there): the trip goes on and he fights as on any trip.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void anOverwhelmingCrowdBetweenHimAndHisStairsIsFoughtAsOnAnyTrip(GameTestHelper h) { crowdOffHisStairs(h, false, CROWD_AHEAD); }

    private static void crowdOffHisStairs(GameTestHelper h, boolean wall, int crowdAt) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = CompanionMineFightTests.chamber(h, stairs);
        // The chamber takes the last steps with it: they stand again, of solid rock, for there to be stairs to go back to.
        for (BlockPos stand : stairs) for (BlockPos cell = stand.below(); cell.getY() >= foot.getY() && cell.getY() < foot.getY() + STEPS_CUT; cell = cell.below()) {
            h.getLevel().setBlock(cell, Blocks.STONE.defaultBlockState(), 2 | 16);
        }
        // No blocks for a column (CompanionHighGround), which once begun is finished and holds the turn: here the way back alone is asked.
        if (wall || crowdAt == CROWD_AHEAD) for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).getItem() instanceof net.minecraft.world.item.BlockItem) c.setItem(slot, net.minecraft.world.item.ItemStack.EMPTY);
        if (wall) for (int dz = -OFF_HIS_STAIRS; dz <= WALL_TO; dz++) for (int dy = 0; dy < STEPS_CUT; dy++) h.getLevel().setBlock(foot.offset(WALL_AT, dy, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
        CompanionMineFightTests.place(c, foot);
        CompanionDanger.configure(c, true);
        List<Zombie> zombies = new ArrayList<>();
        long begun = h.getTick();
        long[] woke = {-1};
        start(h, c, 1);
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            if (woke[0] < 0) {
                h.assertTrue(h.getTick() - begun < TIMEOUT / 2, "SETUP: the descent never began, stage " + stage + " | " + report(c));
                if (stage.isEmpty() || stage.equals("LOCATE")) return;
                woke[0] = h.getTick();
                CompanionMineFightTests.place(c, foot.east(OFF_HIS_STAIRS));
                for (int k = 0; k < OVERWHELMING_CROWD; k++) {
                    Zombie zombie = CompanionMineFightTests.zombie(h, foot.offset(crowdAt, 0, k - 3));
                    zombie.getAttribute(Attributes.MOVEMENT_SPEED).removeModifiers();
                    zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW_ZOMBIE);
                    zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
                    zombies.add(zombie);
                }
                // He looks at them now: in the second before his own look the fight would take him into their midst, one time in ten past the first of them.
                if (wall || crowdAt == CROWD_AHEAD) CompanionDanger.dangerous(c);
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            String trace = " | stage " + stage + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", task " + c.getLastTaskResult() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (crowdAt == CROWD_AHEAD) {
                // Round the end of the row there may be a way after all: up his stairs is as good.
                if (zombies.stream().noneMatch(Zombie::isAlive) || c.getY() >= foot.getY() + UP) { h.succeed(); return; }
                h.assertTrue(!stage.isEmpty(), "The trip ended in the midst of the crowd" + trace);
                return;
            }
            // On a step of his, not on a column of his own blocks.
            if ("RETREAT".equals(stage) && c.getY() >= foot.getY() + UP && stairs.contains(c.blockPosition())) { h.succeed(); return; }
            h.assertTrue(!stage.isEmpty(), "The trip ended in the midst of the crowd" + trace);
            h.assertTrue(h.getTick() - woke[0] <= CLIMB_TICKS, "He is not up his stairs in " + CLIMB_TICKS + " ticks" + trace);
        });
    }

    /**
     * The second trip after a crowd sent him up, the crowd still where he saw it: he does not go down to it again, the stairs are cut back and led aside
     * (review of PR #457: the goal ran the step again half a minute later, down the same stairs, his plug taken out, to the same alarm).
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theSecondTripDoesNotGoDownToTheCrowdThatSentHimUp(GameTestHelper h) { secondTrip(h, true, false); }

    /** The same with the crowd gone by the second trip: from the top he cannot know it, so he is led aside all the same. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theSecondTripDoesNotKnowFromTheTopThatTheCrowdIsGone(GameTestHelper h) { secondTrip(h, false, false); }

    /** Armed since so that such a crowd is no longer twice his gear: down his old stairs to their foot. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theSecondTripTakesTheOldStairsOnceHeIsBetterArmed(GameTestHelper h) { secondTrip(h, false, true); }

    private static void secondTrip(GameTestHelper h, boolean stays, boolean armed) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = CompanionMineFightTests.chamber(h, stairs);
        // The chamber takes the last steps with it: they stand again, of solid rock, for there to be stairs to go up by.
        for (BlockPos stand : stairs) for (BlockPos cell = stand.below(); cell.getY() >= foot.getY() && cell.getY() < foot.getY() + STEPS_CUT; cell = cell.below()) {
            h.getLevel().setBlock(cell, Blocks.STONE.defaultBlockState(), 2 | 16);
        }
        // One block, for the plug of the retreat, and none for a column (CompanionHighGround): the trip goes up.
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).getItem() instanceof net.minecraft.world.item.BlockItem && !c.getItem(slot).is(net.minecraft.world.item.Items.TORCH)) c.setItem(slot, net.minecraft.world.item.ItemStack.EMPTY);
        c.setItem(c.getContainerSize() - 1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
        BlockPos entrance = stairs.get(0);
        CompanionMineFightTests.place(c, foot);
        CompanionDanger.configure(c, true);
        List<Zombie> zombies = new ArrayList<>();
        boolean[] retreated = {false}, second = {false};
        start(h, c, 1);
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            String trace = " | second " + second[0] + ", stage " + stage + ", he at " + rel(h, c.blockPosition()).toShortString() + ", foot " + rel(h, c.mineSite().foot()).toShortString() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (zombies.isEmpty() && !stage.isEmpty() && !stage.equals("LOCATE")) {
                for (int k = 0; k < OVERWHELMING_CROWD; k++) {
                    Zombie zombie = CompanionMineFightTests.zombie(h, foot.offset(6, 0, k - 3));
                    zombie.goalSelector.removeAllGoals(goal -> true);
                    zombie.targetSelector.removeAllGoals(goal -> true);
                    zombies.add(zombie);
                }
            }
            // Set on him while the first trip is under way; after it they stand where they were and go for nobody.
            if (!second[0]) zombies.forEach(zombie -> zombie.setTarget(retreated[0] ? null : c));
            retreated[0] |= "RETREAT".equals(stage);
            if (!second[0]) {
                if (!retreated[0] || !stage.isEmpty()) return;
                h.assertTrue(c.getY() >= entrance.getY() - 2, "SETUP: the first retreat did not take him up" + trace);
                if (!stays) zombies.forEach(Zombie::discard);
                if (armed) c.setItem(6, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                second[0] = true;
                start(h, c, 1);
                return;
            }
            h.assertTrue(!"RETREAT".equals(stage), "Down to the same crowd and up again" + trace);
            if (armed) {
                h.assertTrue(c.mineSite().firstShunned() == -1, "The stairs were cut back though he out-gears that crowd" + trace);
                if (c.blockPosition().distManhattan(foot) <= 1) h.succeed();
                return;
            }
            // Led aside: digging again, off the old way, well clear of the alarm.
            if (("DESCEND".equals(stage) || "BRANCH".equals(stage)) && !stairs.contains(c.mineSite().foot())) h.succeed();
        });
    }

    /** A wall across the whole chamber between him, seven blocks off the foot, and his stairs: no way up on foot. */
    private record Walled(CompanionEntity c, BlockPos foot, long[] woke) { }

    private static Walled walled(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = CompanionMineFightTests.chamber(h, stairs);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).getItem() instanceof net.minecraft.world.item.BlockItem) c.setItem(slot, net.minecraft.world.item.ItemStack.EMPTY);
        for (int dz = -OFF_HIS_STAIRS; dz <= OFF_HIS_STAIRS; dz++) for (int dy = 0; dy < STEPS_CUT; dy++) h.getLevel().setBlock(foot.offset(WALL_AT, dy, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
        CompanionMineFightTests.place(c, foot);
        CompanionDanger.configure(c, true);
        start(h, c, 1);
        return new Walled(c, foot, new long[] {-1});
    }

    /** True on the tick the trip is under way, where he is put beyond the wall; the foes are the caller's to set there. */
    private static boolean wakes(GameTestHelper h, Walled w) {
        String stage = w.c.expeditionStage();
        if (w.woke[0] >= 0 || stage.isEmpty() || stage.equals("LOCATE")) return false;
        w.woke[0] = h.getTick();
        CompanionMineFightTests.place(w.c, w.foot.east(OFF_HIS_STAIRS));
        return true;
    }

    private static Zombie weakZombie(GameTestHelper h, BlockPos at) {
        Zombie zombie = CompanionMineFightTests.zombie(h, at);
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
        return zombie;
    }

    private static String where(GameTestHelper h, CompanionEntity c) {
        return " | stage " + c.expeditionStage() + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", scales " + java.util.Arrays.toString(CompanionDanger.scales(c)) + " | " + report(c);
    }

    /**
     * With no way up, a skeleton out of his reach and zombies of ordinary strength (a crowd twice his gear): he goes for the skeleton as on any trip and lives.
     * Standing in the retreat he struck only what stood by him, under its arrows (review of the first fix, 23.12).
     * Not required, nor is its control: with twenty health the wound rule or the trip's own digging takes him off the skeleton in some runs, setting on or off.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT, required = false)
    public static void withNoWayUpHeGoesForASkeletonOutOfHisReach(GameTestHelper h) { skeletonBehindZombies(h, true); }

    /** The control: the same with the setting off, so that what the scene asks is what any trip does. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT, required = false)
    public static void withTheSettingOffHeGoesForTheSameSkeleton(GameTestHelper h) { skeletonBehindZombies(h, false); }

    private static void skeletonBehindZombies(GameTestHelper h, boolean sense) {
        Walled w = walled(h);
        CompanionEntity c = w.c;
        CompanionDanger.configure(c, sense);
        List<net.minecraft.world.entity.Mob> foes = new ArrayList<>();
        h.onEachTick(() -> {
            if (wakes(h, w)) {
                var skeleton = h.spawn(net.minecraft.world.entity.EntityType.SKELETON, rel(h, w.foot.offset(SKELETON_AT, 0, 0)));
                skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
                skeleton.setPersistenceRequired();
                foes.add(skeleton);
                for (int k = 0; k < FIGHT_CROWD; k++) foes.add(CompanionMineFightTests.zombie(h, w.foot.offset(OFF_HIS_STAIRS + 3, 0, k - 2)));
                if (sense) CompanionDanger.dangerous(c);
            }
            if (w.woke[0] < 0) return;
            for (var foe : foes) if (foe.isAlive() && foe.getTarget() == null) foe.setTarget(c);
            h.assertTrue(c.isAlive(), "Died" + where(h, c));
            h.assertTrue(!fromTheCrowd(w), "A retreat with no way up" + where(h, c));
            if (foes.get(0).getLastHurtByMob() == c) { h.succeed(); return; }
            h.assertTrue(h.getTick() - w.woke[0] <= ANSWER_TICKS, "The skeleton was not struck" + where(h, c));
        });
    }

    /** With no way up, the crowd goes behind the wall for longer than the calm and comes back: the trip is still on, no retreat, and he does not hold off from them. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCrowdGoneRoundACornerAndBackDoesNotEndTheTrip(GameTestHelper h) {
        Walled w = walled(h);
        CompanionEntity c = w.c;
        List<Zombie> zombies = new ArrayList<>();
        h.onEachTick(() -> {
            if (wakes(h, w)) {
                for (int k = 0; k < OVERWHELMING_CROWD; k++) {
                    Zombie zombie = weakZombie(h, w.foot.offset(OFF_HIS_STAIRS + 3, 0, k - 3));
                    zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(UNKILLABLE);
                    zombie.setHealth((float) UNKILLABLE);
                    stand(zombie);
                    zombies.add(zombie);
                }
                CompanionDanger.dangerous(c);
            }
            if (w.woke[0] < 0) return;
            long since = h.getTick() - w.woke[0];
            if (since == HIDE_AT || since == HIDE_AT + HIDDEN) {
                boolean back = since > HIDE_AT;
                if (back) CompanionMineFightTests.place(c, w.foot.east(OFF_HIS_STAIRS));
                for (int k = 0; k < zombies.size(); k++) {
                    BlockPos at = w.foot.offset(back ? OFF_HIS_STAIRS + 3 : 1, 0, k - 3);
                    zombies.get(k).teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
                    if (back) zombies.get(k).setLastHurtByMob(null);
                }
            }
            for (Zombie zombie : zombies) if (zombie.getTarget() == null) zombie.setTarget(c);
            h.assertTrue(c.isAlive(), "Died" + where(h, c));
            h.assertTrue(!c.expeditionStage().isEmpty(), "The trip ended" + where(h, c));
            h.assertTrue(!fromTheCrowd(w), "A retreat with no way up" + where(h, c));
            if (since < HIDE_AT + HIDDEN + ALARM_TICKS) return;
            h.assertTrue(!CompanionDanger.dangerous(c), "He holds off again" + where(h, c));
            h.succeed();
        });
    }

    /** With no way up, a crowd six blocks off that nobody can reach (on a ledge under the roof): the trip goes on with its work, long before the order's watchdog. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCrowdOutOfReachDoesNotHoldHimWhereHeStands(GameTestHelper h) {
        Walled w = walled(h);
        CompanionEntity c = w.c;
        List<Zombie> zombies = new ArrayList<>();
        h.onEachTick(() -> {
            if (wakes(h, w)) {
                for (int k = 0; k < OVERWHELMING_CROWD; k++) {
                    BlockPos ledge = w.foot.offset(OFF_HIS_STAIRS + LEDGE_OFF, 1, k - 3);
                    h.getLevel().setBlock(ledge, Blocks.BEDROCK.defaultBlockState(), 2 | 16);
                    Zombie zombie = weakZombie(h, ledge.above());
                    stand(zombie);
                    zombies.add(zombie);
                }
                CompanionDanger.dangerous(c);
            }
            if (w.woke[0] < 0) return;
            for (Zombie zombie : zombies) if (zombie.getTarget() == null) zombie.setTarget(c);
            h.assertTrue(c.isAlive(), "Died" + where(h, c));
            h.assertTrue(!c.expeditionStage().isEmpty(), "The trip ended" + where(h, c));
            h.assertTrue(!fromTheCrowd(w), "A retreat with no way up" + where(h, c));
            // Back to his stairs, through the wall: the work of the trip.
            if (c.getX() < w.foot.getX() + WALL_AT + 1) { h.succeed(); return; }
            h.assertTrue(h.getTick() - w.woke[0] <= BACK_TICKS, "He stands where he was" + where(h, c));
        });
    }

    /** A zombie with its mind (the fight passes over one without) that does not walk. */
    private static void stand(Zombie zombie) {
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).removeModifiers();
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
    }

    /** A retreat from a crowd twice his gear while the wall still shuts him off; a cave or a wound sends him up by its own rule. */
    private static boolean fromTheCrowd(Walled w) {
        double[] scales = CompanionDanger.scales(w.c);
        return "RETREAT".equals(w.c.expeditionStage()) && w.c.getX() > w.foot.getX() + WALL_AT + 2 && scales[1] > 0 && scales[1] >= 2 * scales[0] && w.c.getHealth() >= w.c.getMaxHealth();
    }

    /**
     * A crowd with no way up from it is over and done with; the next one, when his stairs are open to him, raises the alarm again. The silence never ran out
     * while the danger of the first died before it, and passed on to every crowd after (second review, 23.12).
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theNextCrowdAfterOneWithNoWayUpSendsHimUp(GameTestHelper h) {
        Walled w = walled(h);
        CompanionEntity c = w.c;
        List<Zombie> zombies = new ArrayList<>();
        long[] next = {-1};
        h.onEachTick(() -> {
            if (wakes(h, w)) {
                for (int k = 0; k < OVERWHELMING_CROWD; k++) {
                    Zombie zombie = weakZombie(h, w.foot.offset(OFF_HIS_STAIRS + 3, 0, k - 3));
                    zombie.setNoAi(true);
                    zombies.add(zombie);
                }
                CompanionDanger.dangerous(c);
            }
            if (w.woke[0] < 0) return;
            long since = h.getTick() - w.woke[0];
            h.assertTrue(c.isAlive(), "Died" + where(h, c));
            if (since == HIDE_AT) {
                h.assertTrue(!CompanionDanger.dangerous(c), "SETUP: the first crowd was not stood up to" + where(h, c));
                zombies.forEach(Zombie::discard);
                zombies.clear();
            }
            if (since == HIDE_AT + HIDDEN) {
                h.assertTrue(!c.expeditionStage().isEmpty() && !"RETREAT".equals(c.expeditionStage()) && !"CLIMB".equals(c.expeditionStage()), "SETUP: the trip cannot raise an alarm from here" + where(h, c));
                for (int dz = -OFF_HIS_STAIRS; dz <= OFF_HIS_STAIRS; dz++) for (int dy = 0; dy < STEPS_CUT; dy++) h.getLevel().setBlock(w.foot.offset(WALL_AT, dy, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
                CompanionMineFightTests.place(c, w.foot.east(OFF_HIS_STAIRS - 2));
                for (int k = 0; k < OVERWHELMING_CROWD + 2; k++) {
                    Zombie zombie = weakZombie(h, w.foot.offset(OFF_HIS_STAIRS + 3, 0, k - 4));
                    zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(UNKILLABLE);
                    zombie.setHealth((float) UNKILLABLE);
                    zombie.setNoAi(true);
                    zombies.add(zombie);
                }
                next[0] = h.getTick();
            }
            for (Zombie zombie : zombies) if (zombie.getTarget() == null) zombie.setTarget(c);
            if (next[0] < 0) return;
            if ("RETREAT".equals(c.expeditionStage())) { h.succeed(); return; }
            h.assertTrue(h.getTick() - next[0] <= ALARM_TICKS, "No alarm from the next crowd" + where(h, c));
        });
    }
}
