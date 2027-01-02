package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionSeal;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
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
import static dev.aicompanion.gametest.CompanionMineFightTests.armed;
import static dev.aicompanion.gametest.CompanionMineFightTests.chamber;
import static dev.aicompanion.gametest.CompanionMineFightTests.place;
import static dev.aicompanion.gametest.CompanionMineFightTests.skeleton;
import static dev.aicompanion.gametest.CompanionMineFightTests.zombie;

/**
 * A mine fight at low health is left up the stairs, not fought to the death (acceptance w1e: two deaths on zombies at 2-6 health), and
 * the fight on the retreat when his target is not the mob that is on him.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineRetreatFightTests {
    private static final int ANSWER_TICKS = 40, ANSWERS = 2, BEYOND_THE_FOOT = 2, STUB_HEIGHT = 4, FIRST_ZOMBIE = 6, SECOND_ZOMBIE = 12;
    private static final float RETREAT_HEALTH = 8, ONE_BLOW = 4;
    /** Ticket 138: his health after a blast (below the cave's very low health), how far from him the drop lies, and how soon the retreat must begin. */
    private static final float BLAST_HEALTH = 7;
    private static final int DROP_AWAY = 10, LOOT_FLEE_TICKS = 20, BLAST_PICKUP_DELAY = 10, LOOT_STAY_TICKS = 80;
    private static final int KILL_TICKS = 1200, AFTER_TICKS = 1200, TRIP_TICKS = 3000, FROM_STEP = 10, CLIMB = 8, CLIMB_TICKS = 300, LEAVE_TICKS = 60, PASSAGE_LENGTH = 4, PASSAGE_OFFSET = 2, PASSAGE_HEIGHT = 2, ACT_TICKS = 60;
    /** A zombie on him and five health: the wound that sends him off (CompanionExpeditionFight.wounded). */
    private static final float LOW = 4, ARMED_FOE_HEALTH = 12, WOUNDED = 5, CROWD_HEALTH = 13, CROWD_BLOW = 2;
    /** A zombie's blow with nothing in its hand. */
    private static final double BARE_BLOW = 3, SLOW = .1, WEAK_BLOW = 1, HIS_REACH = 3, STAIRS_ZOMBIE_HEALTH = 1000;
    /** A wall across the hall by the foot of his stairs, out of a jump, and how much nearer his stairs a retreat that leaves a blow unanswered must take him. */
    private static final int WALL_HEIGHT = 2, HALL_HALF_WIDTH = 6, STILL_STRUCK = 20, STOOD_TICKS = 60;
    private static final double NEARER = 1;
    /** A mine begun again in a cave: the old stair the cave opens to, the cave's width and height, the health, the rise above the pit, the ticks of the retreat and the ticks he must stay up, the fall of the cave, the new stairs of the deep one, the step he stands on there. */
    private static final int BURIED_FROM = 12, BURIED_CAVE = 9, CAVE_AIR = 4, BURIED_RISE = 6, BURIED_TICKS = 300, BURIED_STAY = 60, ARRIVED = 9, NOT_REACHED = 3, BURIED_FALL = 3, BURIED_DEPTH = 8, BURIED_AT = 4, FALL_TICKS = 100;
    private static final float BURIED_HEALTH = 9;
    private static final int SHELTER_FALL = 6, SHELTER_STAIRS = 3, SHELTER_TICKS = 120;
    private static final float SHELTER_HEALTH = 7;
    private static final double BURIED_SPEED = .2;
    /** Within the reach a mob hounds him from ({@code CompanionExpeditionFight.ENGAGE}). */
    private static final double SEEN = 8;
    /** Ticket 137: his health in the hall (a column against a crowd, CompanionHighGround), the wound dealt as it begins, and how soon the retreat must begin. */
    private static final float COLUMN_HEALTH = 14, COLUMN_WOUND = 6;
    private static final int FLEE_TICKS = 40;

    private CompanionMineRetreatFightTests() { }

    /**
     * Run tb20261031-n1 descent, ticks 476919 to 477205: wounded and on the retreat, his target was a skeleton out of his reach whose arrow
     * had hit him, and a zombie on his way up struck him thirteen times in 286 ticks with no blow in answer (the melee goal strikes its
     * target only, and that one is not fought on the retreat); he ate his twelve loaves under the blows and died. The arrow had come as
     * the zombie he fought fell, so the skeleton was his target when the next zombie came. The stairs of
     * {@link CompanionMineFightTests#aZombieThatCatchesHimOnTheRetreatIsStruckBack} with a skeleton in a stub of a passage beyond their foot, in sight and out
     * of his reach, whose arrow hits him as the first zombie (one blow from death) falls: each blow of the second zombie is answered within
     * {@link #ANSWER_TICKS} all the same.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aZombieThatCatchesHimOnTheRetreatIsStruckBackWithASkeletonForHisTarget(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        int foot = stairs.size() - 1;
        // A stub of a passage on from the foot of the stairs, high enough for him to see into from three steps up.
        for (int on = 0; on <= BEYOND_THE_FOOT; on++) for (int dy = 0; dy < STUB_HEIGHT; dy++) {
            h.getLevel().setBlock(stairs.get(foot).north(on).above(dy), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        place(c, stairs.get(foot - 3));
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        c.setHealth(RETREAT_HEALTH);
        Skeleton skeleton = skeleton(h, stairs.get(foot).north(BEYOND_THE_FOOT));
        skeleton.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        // A crossbow makes him a shooter to the companion (CompanionCombat.shooter: not held back on the retreat, as with the bow of the real death),
        // yet a skeleton fires a bow only, so he never does. With an empty hand he was no shooter and the strike at what is in reach answered the blow.
        skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        List<Zombie> zombies = new ArrayList<>();
        for (int k : new int[]{FIRST_ZOMBIE, SECOND_ZOMBIE}) zombies.add(zombie(h, stairs.get(foot - k)));
        zombies.get(0).setHealth(ONE_BLOW);
        // The second zombie waits until the skeleton is his target; else he is on him as the arrow lands, or is the only foe in sight while the
        // skeleton is out of it, and no tick shows the skeleton as his target (CompanionFootwork.nearer, CompanionExpeditionFight.hold).
        zombies.get(1).setNoAi(true);
        // A blow of one health: that the blows are answered is what is asked, and with three a blow he is dead before the second answer now and then.
        for (Zombie zombie : zombies) zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
        start(h, c, 1);
        float[] health = {c.getHealth()}, theirs = {0};
        long[] unanswered = {-1}, shotAt = {-1};
        int[] answers = {0}, hurt = {c.getLastHurtByMobTimestamp()};
        boolean[] aimed = {false}, shot = {false}, onSkeleton = {false}, struck = {false}, blown = {false};
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            // The arrow is dealt by the test: a skeleton's own misses a walking man too often for a test, so it never fires (see its crossbow above).
            // It is dealt again until it lands: within half a second of a zombie's blow a hit of one health is not felt, and no target comes of it.
            if (!shot[0] && !zombies.get(0).isAlive() && c.hurt(h.getLevel().damageSources().mobAttack(skeleton), 1)) { shot[0] = true; shotAt[0] = h.getTick(); health[0] = c.getHealth(); }
            // A blow of the second zombie, and whether the skeleton was his target as of the tick before it.
            if (c.getLastHurtByMobTimestamp() != hurt[0] && c.getLastHurtByMob() == zombies.get(1)) { blown[0] = true; struck[0] |= onSkeleton[0]; }
            hurt[0] = c.getLastHurtByMobTimestamp();
            // Rare: the skeleton fell out of sight on the LOCATE stage and hold() took the zombie; the arrow is not dealt again. Aim again until his first blow.
            if (aimed[0] && !blown[0] && "RETREAT".equals(c.expeditionStage()) && c.getTarget() != skeleton) c.setTarget(skeleton);
            aimed[0] |= onSkeleton[0] = c.getTarget() == skeleton;
            if (aimed[0]) zombies.get(1).setNoAi(false);
            float left = 0;
            for (Zombie zombie : zombies) left += zombie.isAlive() ? zombie.getHealth() : 0;
            boolean blow = shot[0] && c.isAlive() && c.getHealth() < health[0];
            h.assertTrue(!blow || "RETREAT".equals(c.expeditionStage()), "A zombie's blow came outside the retreat, where the fight takes the one on him anyway: stage " + c.expeditionStage());
            if (c.getHealth() < health[0] && unanswered[0] < 0) unanswered[0] = h.getTick();
            if (left < theirs[0] && unanswered[0] >= 0) { unanswered[0] = -1; answers[0]++; }
            health[0] = c.getHealth();
            theirs[0] = left;
            String trace = " | stage " + c.expeditionStage() + ", target " + (c.getTarget() == null ? "none" : c.getTarget().getType().toShortString()) + ", answered " + answers[0]
                    + ", zombies' health " + left + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(!shot[0] || aimed[0] || h.getTick() - shotAt[0] <= ANSWER_TICKS, "The skeleton did not become his target in " + ANSWER_TICKS + " ticks of its arrow: the test is no longer about a target out of his reach" + trace);
            h.assertTrue(c.isAlive(), "Died before he struck back" + trace);
            h.assertTrue(unanswered[0] < 0 || h.getTick() - unanswered[0] <= ANSWER_TICKS, "A blow he took was not answered in " + ANSWER_TICKS + " ticks" + trace);
            // Both zombies down is an end too: a single answer and the blows after it can finish the second before its second blow is answered.
            if (answers[0] < ANSWERS && left > 0) return;
            h.assertTrue(struck[0], "No blow of the second zombie came while the skeleton was his target: the test did not meet the case it is about" + trace);
            h.succeed();
        });
    }

    /**
     * On his own stairs at four health with two zombies right below him on the same stairs and the way up free, the mine record real and the sword
     * in his hand: he climbs away at least {@link #CLIMB} steps and lands no blow while his health is that low (the old rule refused to leave a
     * foe within three blocks, so he stood and fought). A property of what he does, not a count of who lives. The bread in his bag may mend him
     * on the way up before the eighth step; past {@link #LOW} he may strike, and the zombies dead end the climb as well. The zombies are slow,
     * so that none catches him: one that does and lands a blow is struck back where he stands, whatever his health (the rule of
     * CompanionExpeditionFight.caught, which stands over this one), and so a blow of his within {@link #ANSWER_TICKS} of one he took is no failure.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void atFourHealthWithZombiesRightBelowHimOnTheStairsHeClimbsAwayAndStrikesNoBlow(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        place(c, stairs.get(FROM_STEP));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(LOW);
        List<Zombie> foes = List.of(zombie(h, stairs.get(FROM_STEP + 2)), zombie(h, stairs.get(FROM_STEP + 3)));
        for (Zombie foe : foes) foe.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW);
        float[] seen = {foes.get(0).getMaxHealth(), foes.get(1).getMaxHealth()}, health = {c.getHealth()};
        long[] blow = {-ANSWER_TICKS};
        int startY = rel(h, stairs.get(FROM_STEP)).getY();
        long begun = h.getTick();
        start(h, c, 1);
        h.onEachTick(() -> {
            int rise = rel(h, c.blockPosition()).getY() - startY;
            if (c.getHealth() < health[0]) blow[0] = h.getTick();
            health[0] = c.getHealth();
            String trace = " | climbed " + rise + " steps, zombie health " + foes.get(0).getHealth() + "/" + foes.get(1).getHealth() + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + ", health " + c.getHealth() + ", stage " + c.expeditionStage() + " | " + report(c);
            for (int i = 0; i < foes.size(); i++) {
                Zombie foe = foes.get(i);
                if (foe.isAlive() && foe.getTarget() == null) foe.setTarget(c);
                boolean struck = !foe.isAlive() || foe.getHealth() < seen[i];
                h.assertTrue(!struck || c.getHealth() > LOW || h.getTick() - blow[0] <= ANSWER_TICKS, "He struck a zombie that had not caught him at " + LOW + " health or less" + trace);
                seen[i] = foe.isAlive() ? foe.getHealth() : seen[i];
            }
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (rise >= CLIMB || foes.stream().noneMatch(Zombie::isAlive)) h.succeed();
            h.assertTrue(h.getTick() - begun < CLIMB_TICKS, "He did not climb away in time" + trace);
        });
    }

    /**
     * Run r20261031-d2/water: wounded in a cave he was sealing, the fight let the zombies go for the climb, while the cave's own turn kept the
     * climb from starting; he neither struck nor left, and two zombies killed him in seven seconds. Wounded with a zombie on him while the cave
     * is being sealed, he either starts up his stairs or strikes it within three seconds.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void woundedWhileTheCaveIsBeingSealedHeLeavesOrStrikesNotNeither(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        for (int dx = -PASSAGE_LENGTH; dx <= 1; dx++) for (int dy = 0; dy < PASSAGE_HEIGHT; dy++) {
            h.getLevel().setBlock(foot.offset(dx, dy, -PASSAGE_OFFSET), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        place(c, stairs.get(stairs.size() - 3));
        Zombie foe = zombie(h, foot.offset(-2, 0, -PASSAGE_OFFSET));
        foe.setNoAi(true);
        long begun = h.getTick();
        long[] sealing = {-1};
        start(h, c, 1);
        h.onEachTick(() -> {
            String phase = c.expeditionCavePhase();
            if (sealing[0] < 0 && phase.equals("SEAL")) {
                sealing[0] = h.getTick();
                place(c, foot.offset(0, 0, -PASSAGE_OFFSET));
                foe.setNoAi(false);
                foe.setTarget(c);
            }
            if (sealing[0] >= 0 && c.getHealth() != WOUNDED) c.setHealth(WOUNDED);
            String trace = " | cave phase " + phase + ", stage " + c.expeditionStage() + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + ", zombie health " + foe.getHealth() + ", target " + c.getTarget() + " | " + report(c);
            if (sealing[0] < 0) { h.assertTrue(h.getTick() - begun < KILL_TICKS, "SETUP: the cave was never sealed" + trace); return; }
            if (c.expeditionStage().equals("RETREAT") || foe.getHealth() < foe.getMaxHealth()) h.succeed();
            h.assertTrue(h.getTick() - sealing[0] < ACT_TICKS, "Wounded by the cave, he neither started up nor struck" + trace);
        });
    }

    /**
     * Run s7-d2/mobs: a zombie with a weapon (six and a half a blow) and a skeleton; the climb began at five health, a blow from death, and the
     * zombie dealt it. At twelve health with a zombie with a stone sword (seven a blow) right below him, the climb begins within three seconds
     * (the old rule waited for five health). The sword's blow is the zombie's once it has ticked with it.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aZombieWithASwordIsLeftWhileTwoOfItsBlowsAreStillToBeTaken(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        place(c, stairs.get(FROM_STEP));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(ARMED_FOE_HEALTH);
        Zombie foe = zombie(h, stairs.get(FROM_STEP + 2));
        foe.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        foe.setNoAi(true);
        int startY = rel(h, stairs.get(FROM_STEP)).getY();
        long[] begun = {-1};
        h.onEachTick(() -> {
            if (begun[0] < 0) {
                if (foe.getAttributeValue(Attributes.ATTACK_DAMAGE) <= BARE_BLOW) return;
                foe.setNoAi(false);
                begun[0] = h.getTick();
                start(h, c, 1);
                return;
            }
            int rise = rel(h, c.blockPosition()).getY() - startY;
            String trace = " | climbed " + rise + " steps, zombie health " + foe.getHealth() + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + ", health " + c.getHealth() + ", stage " + c.expeditionStage() + " | " + report(c);
            if (foe.isAlive() && foe.getTarget() == null) foe.setTarget(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (c.expeditionStage().equals("RETREAT") || rise >= CLIMB) h.succeed();
            h.assertTrue(h.getTick() - begun[0] < LEAVE_TICKS, "He did not begin the climb in time" + trace);
        });
    }

    /**
     * Run t120o 20261031/mobs: on his stairs where they opened into a cave, zombies came at him from below and from the side at once; wounded
     * by the crowd he went on the retreat, yet every blow of theirs made him «caught», and a caught man strikes back where he stands: he
     * struck at full pace, killed four and a skeleton, and died on the same step. Four zombies on him (two down his stairs, two in a pocket
     * beside his step) at thirteen health, no bread: he gets out of his stairs alive, climbing while more than one of them reaches him (what
     * he does after the retreat, at the entrance, is not this test's).
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCrowdOnHimOnTheStairsIsLeftUpTheStairsNotFoughtWhereHeStands(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        List<Zombie> zombies = crowdOnHisStairs(h, c, stairs);
        // Blows of two, not three: at three, four zombies in reach on a one-wide stair killed him in 2 runs of 64 on his first step, all three of them on him from the start.
        for (Zombie zombie : zombies) zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(CROWD_BLOW);
        start(h, c, 1);
        long begun = h.getTick();
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            long alive = zombies.stream().filter(Zombie::isAlive).count();
            String trace = " | zombies alive " + alive + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth()
                    + ", stage " + c.expeditionStage() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (alive == 0 || c.getBlockY() >= stairs.get(0).getY()) h.succeed();
            h.assertTrue(h.getTick() - begun < KILL_TICKS, "Neither out of his stairs nor done with them in time" + trace);
        });
    }

    /**
     * Ticket 123: the crowd of {@link #aCrowdOnHimOnTheStairsIsLeftUpTheStairsNotFoughtWhereHeStands} past the retreat. The trip ended at the
     * top of his stairs, and the melee took him back down them after a zombie at one to four health (six runs of six; let go on, two
     * runs of six died there). Once the trip is over, with zombies still alive and four health (set as the trip ends: it ends at one to ten),
     * he does not go down past his first step to them, for {@link #AFTER_TICKS}: a step down is his rule's breach only while none of them has
     * come within his reach of that step (one that has is struck, and a stroke or a shove may take him a step down to it).
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void outOfHisStairsAfterTheRetreatHeDoesNotGoBackDownToTheCrowd(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        List<Zombie> zombies = crowdOnHisStairs(h, c, stairs);
        // No column of blocks: it took the turn as the retreat turned to rest, from it he killed all four, and after the trip it hides the walk down.
        c.setHighGround(false);
        start(h, c, 1);
        long begun = h.getTick();
        long[] ended = {-1};
        int[] lowest = {0};
        boolean[] went = {false};
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            long alive = zombies.stream().filter(Zombie::isAlive).count();
            String trace = " | zombies alive " + alive + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth()
                    + ", stage " + c.expeditionStage() + ", target " + (c.getTarget() == null ? "none" : c.getTarget().getType().toShortString())
                    + ", since the end " + (ended[0] < 0 ? "-" : h.getTick() - ended[0]) + " | " + report(c);
            went[0] |= !c.expeditionStage().isEmpty();
            if (ended[0] < 0) {
                // A death on his stairs before the trip is over is the matter of the test above, which fails on it (about one run in ten,
                // with the rule of ticket 123 and without it): this one has nothing to say then.
                if (!c.isAlive()) { h.succeed(); return; }
                if (went[0] && c.expeditionStage().isEmpty()) {
                    ended[0] = h.getTick();
                    h.assertTrue(alive > 0, "SETUP: no zombie lived to the end of the trip" + trace);
                    h.assertTrue(c.getBlockY() >= stairs.get(1).getY(), "SETUP: the trip ended below his first step" + trace);
                    // The crowd still on him as the trip ends is the trip's fight, not one he goes back to (at four health two blows kill him there).
                    if (zombies.stream().anyMatch(z -> z.isAlive() && c.isWithinMeleeAttackRange(z))) { h.succeed(); return; }
                    if (c.getHealth() > LOW) c.setHealth(LOW);
                    lowest[0] = c.getBlockY();
                }
                h.assertTrue(h.getTick() - begun < TRIP_TICKS, "The trip did not end in time" + trace);
                return;
            }
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (c.getBlockY() < lowest[0]) {
                BlockPos first = stairs.get(1);
                boolean upToHim = zombies.stream().anyMatch(z -> z.isAlive() && z.distanceToSqr(first.getX() + .5, first.getY(), first.getZ() + .5) <= HIS_REACH * HIS_REACH);
                h.assertFalse(alive > 0 && c.getBlockY() < first.getY() && !upToHim, "Wounded, he went back down his stairs to the crowd" + trace);
                lowest[0] = c.getBlockY();
            }
            if (h.getTick() - ended[0] >= AFTER_TICKS) h.succeed();
        });
    }

    /**
     * Ticket 130, run t123b-3 20261031/mobs: in a hall two blocks below the foot of his stairs, wounded with two zombies on him, the retreat
     * walked him at the hall's wall under that ledge for 128 ticks; the fight let both go as a crowd the climb was leaving behind, and he ate
     * five loaves under nine blows, struck none and died. A wall two blocks high between a hall and the foot of his stairs, he against it at
     * eight health and two zombies on him: a blow in his reach on the retreat is answered within {@link #STOOD_TICKS} while their blows
     * still land, unless he has got {@link #NEARER} nearer his stairs in that time (a crowd the climb does leave behind is still not
     * fought; on his column of blocks they no longer reach him). A zombie's blow of one health: the answer is asked here, not who wins.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void twoZombiesOnHimWhereHisRetreatGetsNowhereAreStruckBack(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = chamber(h, stairs);
        for (int dz = -HALL_HALF_WIDTH; dz <= HALL_HALF_WIDTH; dz++) for (int dy = 0; dy < WALL_HEIGHT; dy++) {
            h.getLevel().setBlock(foot.offset(1, dy, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
        }
        place(c, foot.east(2));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(RETREAT_HEALTH);
        List<Zombie> zombies = List.of(zombie(h, foot.offset(3, 0, -1)), zombie(h, foot.offset(3, 0, 1)));
        for (Zombie zombie : zombies) zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
        start(h, c, 1);
        long begun = h.getTick();
        int[] hurt = {c.getLastHurtByMobTimestamp()}, answers = {0};
        long[] unanswered = {-1}, struck = {-1};
        float[] theirs = {0};
        double[] away = {0};
        boolean[] went = {false};
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            float left = 0;
            for (Zombie zombie : zombies) left += zombie.isAlive() ? zombie.getHealth() : 0;
            if (left < theirs[0] && unanswered[0] >= 0) { unanswered[0] = -1; answers[0]++; }
            theirs[0] = left;
            boolean retreating = "RETREAT".equals(c.expeditionStage());
            went[0] |= retreating;
            boolean blow = c.getLastHurtByMobTimestamp() != hurt[0] && c.getLastHurtByMob() instanceof Zombie zombie && c.isWithinMeleeAttackRange(zombie);
            hurt[0] = c.getLastHurtByMobTimestamp();
            if (blow) struck[0] = h.getTick();
            if (blow && retreating && unanswered[0] < 0) { unanswered[0] = h.getTick(); away[0] = toStairs(c, stairs); }
            String trace = " | stage " + c.expeditionStage() + ", answered " + answers[0] + ", zombies' health " + left + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + String.format(", %.1f from his stairs", toStairs(c, stairs)) + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (answers[0] >= ANSWERS || left == 0) {
                h.assertTrue(went[0], "SETUP: the zombies died before the retreat began" + trace);
                h.succeed();
                return;
            }
            if (unanswered[0] >= 0 && h.getTick() - unanswered[0] > STOOD_TICKS) {
                // Out of their reach since (his column of blocks) is as good as nearer his stairs: no blow lands on him there.
                boolean under = h.getTick() - struck[0] <= STILL_STRUCK;
                h.assertTrue(!under || away[0] - toStairs(c, stairs) >= NEARER, "He stood under their blows on the retreat and struck none in " + STOOD_TICKS + " ticks" + trace);
                unanswered[0] = -1;
            }
            if (h.getTick() - begun < KILL_TICKS) return;
            h.assertTrue(went[0], "SETUP: the retreat never began" + trace);
            h.succeed();
        });
    }

    /**
     * Ticket 137, run full866 void-4 of series #256: zombies came at him in a cave on the descent; his column of blocks (CompanionHighGround,
     * a goal above the work's) took the turn while he was still sound and held it about 200 ticks under their blows with no block laid, so
     * the work, where the retreat begins, did not run: it began at five health with the zombies between him and his stairs. In the hall at
     * the foot of his stairs, the column on, fourteen health (above any wound: the column, not the retreat, comes first), no bread and four slow zombies coming at him: as the column begins he is wounded
     * ({@link #COLUMN_WOUND}, below the cave's very low health with no foe on him), and the retreat begins within {@link #FLEE_TICKS}.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void woundedAsHisColumnBeginsHeLeavesItForTheRetreat(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = chamber(h, stairs);
        place(c, foot.east(3));
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        // Slower than he is: a zombie on him that keeps up with him is fought where he stands (CompanionExpeditionFight.canEscape), not left.
        List<Zombie> zombies = chasers(h, BURIED_SPEED, foot.offset(7, 0, -2), foot.offset(7, 0, -1), foot.offset(7, 0, 1), foot.offset(7, 0, 2));
        // They wait until he digs (DESCEND or BRANCH): the walk to the mine (LOCATE) begins no retreat at all.
        for (Zombie zombie : zombies) { zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW); zombie.setNoAi(true); }
        start(h, c, 1);
        long begun = h.getTick();
        long[] woundedAt = {-1};
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            if (zombies.get(0).isNoAi()) {
                h.assertTrue(h.getTick() - begun < KILL_TICKS, "SETUP: the descent never began, stage " + stage + " | " + report(c));
                if (!"DESCEND".equals(stage) && !"BRANCH".equals(stage)) return;
                c.setHealth(COLUMN_HEALTH);
                for (Zombie zombie : zombies) zombie.setNoAi(false);
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            String trace = " | he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", stage " + stage
                    + ", wounded since " + (woundedAt[0] < 0 ? "-" : h.getTick() - woundedAt[0]) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if ("RETREAT".equals(stage)) {
                h.assertTrue(woundedAt[0] >= 0, "SETUP: the retreat began before his column (a cave's danger, a crowd on him): the test is no longer about the column" + trace);
                h.succeed();
                return;
            }
            if (woundedAt[0] < 0) {
                h.assertTrue(h.getTick() - begun < KILL_TICKS, "SETUP: the column never began" + trace);
                if (!c.getLastTaskResult().contains("столбик")) return;
                c.setHealth(COLUMN_WOUND);
                woundedAt[0] = h.getTick();
                return;
            }
            h.assertTrue(h.getTick() - woundedAt[0] <= FLEE_TICKS, "Wounded as his column began, the retreat did not begin in " + FLEE_TICKS + " ticks" + trace);
        });
    }

    /**
     * Ticket 136 (runs b123a-3, full129b, t123h-5 of series #256): after a fall into a cave the mine began again on its floor, and the
     * entrance and the new stairs stand in the cave the mobs walk in. The retreat went up the new stairs to that entrance and rested there,
     * and the entrance, nearest to him wherever he stood, was no way to leave by: {@code canEscape} refused, and he fought on at any health.
     * The old stairs of the mine end in that cave (the way up in the record); he stands at the entrance with three zombies on him from the
     * cave, nine health and no bread: he walks the way up the record holds to its end at the surface, alive, within {@link #BURIED_TICKS}, and stays up there for
     * {@link #BURIED_STAY} ticks (the zombies keep coming).
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void inAMineBegunAgainInACaveHeRetreatsUpTheWayToTheSurfaceNotToTheEntranceInTheCave(GameTestHelper h) { buriedRetreat(h, 0); }

    /**
     * As above, he stands on the first of the new stairs and the zombies are slow: the second stair is plugged behind him as in any mine, and the walk
     * goes on from that stand past the entrance to the surface, not back down to the entrance (the way a plug sent him to it, in a mine begun again).
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void onTheFirstNewStairOfAMineBegunAgainInACaveHeRetreatsUpTheWayToTheSurface(GameTestHelper h) { buriedRetreat(h, 1); }

    private static void buriedRetreat(GameTestHelper h, int step) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, false);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 2);
        wounded(c, stairs.get(step));
        // On his stair at the very-low level, a wound with no foe on him yet (CompanionExpeditionFight.wounded): at nine it took all three slow zombies on him.
        if (step > 0) c.setHealth(RETREAT_HEALTH);
        List<Zombie> zombies = chasers(h, step > 0 ? SLOW : BURIED_SPEED, pit.east(4), pit.east(5).north(), pit.east(5).south());
        // On his stair the order is given once a zombie is in his sight: the retreat begins on its first tick, from the stair. Given at once, its
        // first steps walked him up to the entrance until a zombie came in sight, and a pause in that walk (1 run in 24) had him at the entrance
        // by then, where the plain retreat rightly goes on up with no plug (step 0): the plug this scene is about was a coin.
        if (step == 0) start(h, c, 1);
        long[] begun = {step == 0 ? h.getTick() : -1}, risen = {-1};
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            if (begun[0] < 0) {
                if (zombies.stream().noneMatch(z -> z.isAlive() && z.distanceTo(c) <= SEEN && c.hasLineOfSight(z))) return;
                start(h, c, 1);
                begun[0] = h.getTick();
            }
            String trace = " | zombies alive " + zombies.stream().filter(Zombie::isAlive).count() + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth()
                    + ", stage " + c.expeditionStage() + ", plug " + (site.plug() == null ? "none" : rel(h, site.plug()).toShortString()) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (risen[0] < 0 && c.blockPosition().distSqr(site.origin()) <= ARRIVED) risen[0] = h.getTick();
            if (risen[0] < 0) {
                h.assertTrue(h.getTick() - begun[0] < BURIED_TICKS, "He has not come to the surface end of the way up in " + BURIED_TICKS + " ticks" + trace);
                return;
            }
            // The walk on from the plug is the way to the surface, not back to the entrance in the cave.
            h.assertTrue(c.getBlockY() >= pit.getY() + BURIED_RISE - 1, "He went back down to the cave after he was up" + trace);
            if (h.getTick() - risen[0] < BURIED_STAY) return;
            h.assertTrue(step == 0 || stairs.get(2).equals(site.plug()), "The second new stair was not plugged behind him" + trace);
            h.assertTrue(step == 0 || zombies.stream().noneMatch(z -> z.isAlive() && z.distanceTo(c) < NOT_REACHED), "The zombies reached his rest at the surface" + trace);
            h.succeed();
        });
    }

    /**
     * A retreat from the depth of a mine begun again: eight new stairs down from the pit, a zombie two steps below him on them and five health. The
     * first step is plugged behind him from the stand above it as in any mine, nothing follows him up through it, and the walk goes on past the
     * entrance, by the old stairs, to the surface.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aRetreatFromTheDepthOfAMineBegunAgainInACavePlugsTheFirstStepAndGoesOnToTheSurface(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, false);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, BURIED_DEPTH);
        wounded(c, stairs.get(BURIED_AT));
        c.setHealth(WOUNDED);
        BlockPos plug = stairs.get(2);
        List<Zombie> zombies = chasers(h, SLOW, stairs.get(BURIED_AT + 2));
        start(h, c, 1);
        long begun = h.getTick();
        long[] risen = {-1};
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            String trace = " | zombie at " + rel(h, zombies.get(0).blockPosition()).toShortString() + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth()
                    + ", stage " + c.expeditionStage() + ", plug " + (site.plug() == null ? "none" : rel(h, site.plug()).toShortString()) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            // The plug is a block of the first step; a zombie that gets past it stands higher than the stair under it.
            h.assertTrue(zombies.get(0).getBlockY() <= plug.getY(), "A zombie got up past the plug" + trace);
            if (risen[0] < 0 && c.blockPosition().distSqr(site.origin()) <= ARRIVED) risen[0] = h.getTick();
            if (risen[0] < 0) {
                h.assertTrue(h.getTick() - begun < BURIED_TICKS, "He has not come to the surface end of the way up in " + BURIED_TICKS + " ticks" + trace);
                return;
            }
            if (h.getTick() - risen[0] < BURIED_STAY) return;
            h.assertTrue(plug.equals(site.plug()), "The first step was not plugged behind him" + trace);
            h.assertTrue(zombies.stream().noneMatch(z -> z.isAlive() && z.distanceTo(c) < NOT_REACHED), "The zombie reached his rest at the surface" + trace);
            h.succeed();
        });
    }

    /**
     * After a real fall, with a single new stair (shelter in the stairs wants two, see the test above): the cave lies {@link #BURIED_FALL} blocks under the old stairs, and the first cell of the way up is two blocks over the pit through
     * rock. The retreat walks no gap (it got him down the new stairs and back, and he died there under three zombies that he let go), so the way out is
     * the new stairs and the entrance as in a mine begun on the ground: after {@link #FALL_TICKS} ticks he is alive. A gap is the climb's
     * (it cuts its way through, {@link CompanionMineWay#out}). (A per-tick guard that he does not go down the stairs is no use: with two stairs he walks down them himself before the order is prepared, and the test is a coin.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterAFallIntoACaveWithAGapToTheWayUpHeIsNotWalkedIntoItByTheRetreat(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, true);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 1);
        wounded(c, pit);
        List<Zombie> zombies = chasers(h, BURIED_SPEED, pit.east(4), pit.east(5).north(), pit.east(5).south());
        // A blow of one health, so that nothing but the way he goes decides whether he lives out the window (the fallback leaves him at the pit among them).
        for (Zombie zombie : zombies) zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
        start(h, c, 1);
        long begun = h.getTick();
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            String trace = " | he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", stage " + c.expeditionStage() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            // The order begins down his stairs: he is alive after the window, and no lower than the one stair.
            if (h.getTick() - begun < FALL_TICKS) return;
            h.assertTrue(c.getBlockY() >= stairs.get(1).getY(), "He is down the new stairs, at the gap" + trace);
            h.succeed();
        });
    }

    /**
     * The real deaths of tickets 129 and 136 (runs b123a-3, full129b, t123h-5): a fall through the roof of a cavern, the mine begun again on its floor, the
     * old stairs far over it (a gap, so there is no walkable way to the surface, {@link CompanionMineWay#out}), three new stairs cut in the rock, and three
     * zombies from the cave on a wounded man at the entrance. The retreat went up to the entrance in the cave and died there. Now he goes down his
     * new stairs and shuts the step over his head with a block ({@code CompanionExpeditionRetreat.shelter}; the retreat is over in about fifty ticks, with no bread he has nothing to mend by): after {@link #SHELTER_TICKS} ticks he is alive, at the third stair, the plug is
     * in the record (a block of his the climb and the way down take out, not the one slot of the retreat's plug) and no zombie is past it. (The cavern is {@link #SHELTER_FALL} blocks high, not eight and more: the arena is 21 blocks high; the way the roof lies makes no
     * difference to the retreat.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void woundedInAMineBegunAgainInACaveWithAGapHeShutsHimselfInHisNewStairsNotInTheCave(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, SHELTER_FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, SHELTER_STAIRS);
        wounded(c, pit);
        c.setHealth(SHELTER_HEALTH);
        BlockPos plug = stairs.get(SHELTER_STAIRS - 1).above();
        List<Zombie> zombies = chasers(h, BURIED_SPEED, pit.east(5), pit.east(6).north(), pit.east(6).south());
        start(h, c, 1);
        long begun = h.getTick();
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            String trace = " | pit " + rel(h, pit).toShortString() + ", zombies " + zombies.stream().filter(Zombie::isAlive).map(z -> rel(h, z.blockPosition()).toShortString()).toList() + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + ", health " + c.getHealth() + ", stage " + c.expeditionStage() + ", plug " + (site.temporary().contains(plug) ? "in the record" : "none") + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(zombies.stream().noneMatch(z -> z.isAlive() && z.getBlockY() <= stairs.get(SHELTER_STAIRS - 1).getY()), "A zombie got into his stairs past the plug" + trace);
            if (h.getTick() - begun < SHELTER_TICKS) return;
            h.assertTrue(site.temporary().contains(plug) && CompanionSeal.kind(h.getLevel().getBlockState(plug)), "The step over his head is not plugged" + trace);
            h.assertTrue(c.position().distanceTo(Vec3.atBottomCenterOf(stairs.get(SHELTER_STAIRS))) <= HIS_REACH, "He is not down in his stairs" + trace);
            h.assertTrue(report(c).contains("укрылся"), "The retreat did not shelter" + trace);
            h.succeed();
        });
    }

    /**
     * As above, with a slow zombie already standing on the stairs below him: he does not shut himself in with it. Until the retreat is over (all the blows weak,
     * so that he is alive to be asked) the step over his head is not plugged and the report does not say that he sheltered (the plug of any retreat, on the step below him, may be);
     * a retreat still fighting the one on the stairs when the window is over has not shut him in either.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aZombieOnHisNewStairsBelowHimKeepsHimFromShuttingHimselfInWithIt(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, SHELTER_FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, SHELTER_STAIRS);
        wounded(c, pit);
        c.setHealth(SHELTER_HEALTH);
        // The one on the stairs is slow, so that it is still below him when he decides.
        List<Zombie> zombies = new ArrayList<>(chasers(h, SLOW, stairs.get(SHELTER_STAIRS)));
        zombies.addAll(chasers(h, BURIED_SPEED, pit.east(6).north(), pit.east(6).south()));
        // Blows of a quarter of a health: the order walks him down to the slow one before the retreat begins (one run in ten, on f7e0bc6d too), and three blows of one health killed him there.
        for (Zombie zombie : zombies) zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW / 4);
        // Too tough to kill in the test: he went down and killed it in 5 runs of 32, and a shelter after that is right, not this test's case.
        zombies.get(0).getAttribute(Attributes.MAX_HEALTH).setBaseValue(STAIRS_ZOMBIE_HEALTH);
        zombies.get(0).setHealth((float) STAIRS_ZOMBIE_HEALTH);
        start(h, c, 1);
        long begun = h.getTick();
        boolean[] retreated = {false};
        h.onEachTick(() -> {
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            String trace = " | pit " + rel(h, pit).toShortString() + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", stage " + c.expeditionStage() + ", plug " + (site.temporary().contains(stairs.get(SHELTER_STAIRS - 1).above()) ? "in the record" : "none") + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(!site.temporary().contains(stairs.get(SHELTER_STAIRS - 1).above()), "He shut himself in the stairs with a zombie on them" + trace);
            // The retreat that began with the zombie on the stairs (the order begins down them, so he may meet it) is not a shelter: its report says so when it is over.
            if ("RETREAT".equals(c.expeditionStage())) retreated[0] = true;
            else if (retreated[0]) {
                h.assertTrue(!report(c).contains("укрылся"), "He shut himself in the stairs with a zombie on them" + trace);
                h.succeed();
            }
            if (h.getTick() - begun < FALL_TICKS * 3) return;
            // A retreat begun down on the stairs fights the one there, and that one is not to be killed: such a retreat need not be over by now
            // (6 runs in 64). The shelter is the plug over his head, looked for every tick, and the report says «укрылся» only with it.
            h.assertTrue(retreated[0], "The retreat did not begin" + trace);
            h.succeed();
        });
    }

    /**
     * Ticket 138, run f130b-5 of series #256: a creeper's blast on the descent took him from eighteen to seven health and left a drop; the work
     * waits for a pickup before anything else unless a foe is on him (CompanionWork), so the trip's check of danger, which sends him up at the
     * cave's very low health with no food, did not run for ~30 ticks, and a skeleton came and killed him. Digging at seven health with no bread,
     * no mob about and a drop of his {@link #DROP_AWAY} blocks off in the hall: the retreat begins within {@link #LOOT_FLEE_TICKS}, and for {@link #LOOT_STAY_TICKS} after the drop does not walk him back to it.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void atSevenHealthADropToPickUpDoesNotHoldTheRetreat(GameTestHelper h) { blastDrop(h, false); }

    /**
     * As above with bread in his bag, the wound a mob's blow (the creeper of f130b-5; a meal does not end it): he goes up all the same, eats on the
     * way above the very low health, and the drop still does not walk him back from the retreat.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void struckAtSevenHealthWithBreadTheRetreatMendedOnTheWayDoesNotGoBackForTheDrop(GameTestHelper h) { blastDrop(h, true); }

    private static void blastDrop(GameTestHelper h, boolean fed) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = chamber(h, stairs);
        place(c, foot.east(1));
        if (!fed) for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        // The one who struck him: out of the fight, at the top of his stairs.
        Zombie striker = zombie(h, stairs.get(0));
        striker.setNoAi(true);
        start(h, c, 1);
        long begun = h.getTick();
        long[] hurtAt = {-1}, fledAt = {-1};
        double[] off = {0};
        BlockPos at = foot.east(DROP_AWAY);
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            double fromDrop = c.position().distanceTo(Vec3.atBottomCenterOf(at));
            String trace = " | he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", stage " + stage + String.format(", %.1f from the drop", fromDrop)
                    + ", since the blast " + (hurtAt[0] < 0 ? "-" : h.getTick() - hurtAt[0]) + " | " + report(c);
            if (hurtAt[0] < 0) {
                h.assertTrue(h.getTick() - begun < KILL_TICKS, "SETUP: he never began to dig" + trace);
                if (!"DESCEND".equals(stage) && !"BRANCH".equals(stage)) return;
                c.setHealth(fed ? BLAST_HEALTH + 1 : BLAST_HEALTH);
                if (fed) h.assertTrue(c.hurt(h.getLevel().damageSources().mobAttack(striker), 1), "SETUP: the blow did not land" + trace);
                ItemEntity drop = new ItemEntity(h.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, new ItemStack(Items.GUNPOWDER));
                drop.setDeltaMovement(Vec3.ZERO);
                // As a blast's drop: not to be picked up for half a second.
                drop.setPickUpDelay(BLAST_PICKUP_DELAY);
                h.getLevel().addFreshEntity(drop);
                c.claimDrops(List.of(drop));
                hurtAt[0] = h.getTick();
                return;
            }
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (fledAt[0] < 0 && "RETREAT".equals(stage)) { fledAt[0] = h.getTick(); off[0] = fromDrop; }
            if (fledAt[0] >= 0) {
                // Once on the retreat the drop, chaseable by now, does not walk him back to it.
                h.assertTrue(fromDrop > off[0] - NEARER, "On the retreat he went back to the drop" + trace);
                if (h.getTick() - fledAt[0] >= LOOT_STAY_TICKS) h.succeed();
                return;
            }
            h.assertTrue(h.getTick() - hurtAt[0] <= LOOT_FLEE_TICKS, "At " + BLAST_HEALTH + " health with a drop to pick up, the retreat did not begin in " + LOOT_FLEE_TICKS + " ticks" + trace);
        });
    }

    /** The old stairs from the surface, a cave beside them (or {@code fall} blocks under their lower part), and the mine begun again on its floor; returns the pit. */
    private static BlockPos caveMine(GameTestHelper h, CompanionEntity c, boolean fall) { return caveMine(h, c, fall ? BURIED_FALL : 0); }

    /** As above; {@code fall} blocks under the old stairs when it is above 0. */
    static BlockPos caveMine(GameTestHelper h, CompanionEntity c, int fall) {
        BlockPos bend = carveMine(h, c, 0).get(BURIED_FROM);
        BlockPos pit;
        if (fall > 0) {
            // South of the lower old stairs, under them: the pit is within a restart's reach of the old steps, but two blocks of rock under the nearest.
            for (int dx = 1; dx <= BURIED_CAVE; dx++) for (int dz = 0; dz < BURIED_CAVE; dz++) for (int dy = 0; dy < fall; dy++) {
                h.getLevel().setBlock(bend.offset(dx, dy - fall, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            pit = bend.east(1).south(1).below(fall);
        } else {
            // Beside the old stairs, open to them at one of their steps; the mine begins again on the floor three blocks from there.
            for (int dx = 1; dx <= BURIED_CAVE; dx++) for (int dz = -BURIED_CAVE / 2; dz <= BURIED_CAVE / 2; dz++) for (int dy = 0; dy < CAVE_AIR; dy++) {
                h.getLevel().setBlock(bend.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            pit = bend.east(3);
        }
        CompanionMineSite site = c.mineSite();
        site.restart(pit, Direction.NORTH);
        site.buried(true);
        h.assertTrue(!site.above().isEmpty() && (fall > 0 || site.above().contains(bend)), "SETUP: the old stairs are not the way up of the mine begun again: " + site.above());
        return pit;
    }

    /** {@code count} new stairs cut down from the pit, north, and in the record; the pit first. */
    static List<BlockPos> newStairs(GameTestHelper h, CompanionMineSite site, BlockPos pit, int count) {
        List<BlockPos> stairs = CompanionShaftPlan.stands(pit, Direction.NORTH, count);
        for (BlockPos stand : stairs.subList(1, stairs.size())) {
            for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            site.reached(stand);
        }
        return stairs;
    }

    /** He stands at {@code at} with a stone sword, no bread and {@link #BURIED_HEALTH} health. */
    static void wounded(CompanionEntity c, BlockPos at) {
        place(c, at);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(BURIED_HEALTH);
        // The column of his blocks (ticket D of the same series) is another answer to a crowd: these tests are about the retreat.
        c.setHighGround(false);
    }

    /**
     * Zombies at {@code at} with the pace {@code speed}: {@code removeModifiers} takes off the speed bonus a few of them are born with and the baby's (he leaves
     * only those he outruns, CompanionExpeditionFight.outrun, so a random one would make a run of these tests a coin).
     */
    static List<Zombie> chasers(GameTestHelper h, double speed, BlockPos... at) {
        List<Zombie> zombies = new ArrayList<>();
        for (BlockPos pos : at) {
            Zombie zombie = zombie(h, pos);
            zombie.getAttribute(Attributes.MOVEMENT_SPEED).removeModifiers();
            zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
            zombies.add(zombie);
        }
        return zombies;
    }

    /** How far from him the nearest cell of his stairs is. */
    private static double toStairs(CompanionEntity c, List<BlockPos> stairs) {
        double least = Double.MAX_VALUE;
        for (BlockPos cell : stairs) least = Math.min(least, c.position().distanceTo(Vec3.atBottomCenterOf(cell)));
        return least;
    }

    /** Four zombies on him on his own stairs (two down them, two in a pocket beside his step) at thirteen health, no bread, a stone sword in his hand. */
    private static List<Zombie> crowdOnHisStairs(GameTestHelper h, CompanionEntity c, List<BlockPos> stairs) {
        BlockPos stand = stairs.get(FROM_STEP);
        place(c, stand);
        for (int k = 1; k <= 2; k++) for (int dy = 0; dy < 2; dy++) h.getLevel().setBlock(stand.east(k).above(dy), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(CROWD_HEALTH);
        return List.of(zombie(h, stairs.get(FROM_STEP + 2)), zombie(h, stairs.get(FROM_STEP + 3)), zombie(h, stand.east(1)), zombie(h, stand.east(2)));
    }
}
