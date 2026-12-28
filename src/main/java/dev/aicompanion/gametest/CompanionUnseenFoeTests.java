package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.start;
import static dev.aicompanion.gametest.CompanionMineFightTests.armed;
import static dev.aicompanion.gametest.CompanionMineFightTests.place;
import static dev.aicompanion.gametest.CompanionMineFightTests.skeleton;
import static dev.aicompanion.gametest.CompanionMineFightTests.zombie;

/**
 * A zombie behind rock, chosen as his target and neither seen nor walked to, does not hold his legs on a mine stairway or anywhere (ticket 213):
 * the melee goal ranks over the work and held him for good, neither striking nor going on. The zombies stand still (speed nought), so the layout
 * stays; «Оценивать опасность» is on, as in the game, save in the one scene that says otherwise.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionUnseenFoeTests {
    private static final int WINDOW = 200, HELD = 40, STARTS = 3, DOWN_STEP = 6, FROM_FOOT = 6, TUNNEL = 3, ON = 3, FAR = 8, BUSY_TICKS = 80, FAR_BEND = 5;

    private enum Scene { DOWN, DOWN_BLOW, DOWN_NO_DANGER, DOWN_DIAGONAL, RETREAT, RETREAT_DIAGONAL, DIGGING, GALLERY, RETREAT_SKELETON }

    private CompanionUnseenFoeTests() { }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void onTheWayDownAZombieBehindRockDoesNotHoldHisLegs(GameTestHelper h) { mine(h, Scene.DOWN); }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aZombieBehindRockThatStruckHimDoesNotHoldHisLegs(GameTestHelper h) { mine(h, Scene.DOWN_BLOW); }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void withTheDangerSwitchOffAZombieBehindRockDoesNotHoldHisLegs(GameTestHelper h) { mine(h, Scene.DOWN_NO_DANGER); }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aZombieRoundTheCornerOfAStepDoesNotHoldHisLegs(GameTestHelper h) { mine(h, Scene.DOWN_DIAGONAL); }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void onHisRetreatAZombieBehindRockDoesNotHoldHisLegs(GameTestHelper h) { mine(h, Scene.RETREAT); }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void onHisRetreatAZombieRoundTheCornerOfAStepDoesNotHoldHisLegs(GameTestHelper h) { mine(h, Scene.RETREAT_DIAGONAL); }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void atHisDiggingAZombieBehindRockDoesNotHoldHisLegs(GameTestHelper h) { mine(h, Scene.DIGGING); }

    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aZombieRoundTheCornerThatAWalkLeadsToIsStillFought(GameTestHelper h) { mine(h, Scene.GALLERY); }

    /** A skeleton strikes him on his way up and stays round the bend of an open passage: he does not walk back down to the bow he flees. */
    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void onHisRetreatHeDoesNotWalkBackDownToASkeletonRoundTheBend(GameTestHelper h) { mine(h, Scene.RETREAT_SKELETON); }

    /** Off any trip: the zombie that struck him is shut in a bedrock box, the player walks off, and a second zombie in the open is still fought. */
    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void offATripAZombieBehindRockDoesNotKeepHimFromThePlayerNorFromTheOneInTheOpen(GameTestHelper h) {
        CompanionEntity c = surface(h);
        BlockPos here = c.blockPosition(), cell = here.east(2);
        box(h, cell, 2, true);
        Zombie hidden = still(h, cell);
        var owner = owner(h, c);
        int[] tick = {0};
        Zombie[] open = {null};
        h.onEachTick(() -> {
            tick[0]++;
            if (tick[0] == 5) {
                h.assertTrue(c.hurt(h.getLevel().damageSources().mobAttack(hidden), 1), "The blow did not land");
                owner.teleportTo(here.getX() + .5 - FAR - ON, here.getY(), here.getZ() + .5);
            }
            if (open[0] == null && tick[0] > 10 && c.getX() < here.getX() - ON) {
                open[0] = still(h, c.blockPosition().south());
                open[0].setHealth(1);
                c.hurt(h.getLevel().damageSources().mobAttack(open[0]), 1);
            }
            h.assertTrue(tick[0] < WINDOW, "He did not go after the player and strike the one in the open: at " + rel(h, c.blockPosition()).toShortString()
                    + ", target " + c.getTarget() + ", open zombie " + (open[0] == null ? "not met" : open[0].getHealth()) + " | " + report(c));
            if (open[0] != null && !open[0].isAlive()) h.succeed();
        });
    }

    /** Two zombies only the player sees, down in their pens, nearer to him than the one in the open: the guard order leaves both and goes for that one. */
    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void guardingHimHeLeavesTheOnesOnlyThePlayerSeesAndStrikesTheOneInTheOpen(GameTestHelper h) {
        CompanionEntity c = surface(h);
        BlockPos here = c.blockPosition(), pen = here.east(3), other = pen.south(3);
        box(h, pen, 3, false);
        box(h, other, 3, false);
        var owner = owner(h, c);
        owner.teleportTo(pen.getX() + .5, pen.getY() + 10, pen.getZ() + 1.5);
        Zombie first = still(h, pen), second = still(h, other), open = still(h, here.west(8));
        open.setHealth(4);
        c.setProtecting(true);
        int[] tick = {0};
        h.onEachTick(() -> {
            // As the fight begins: a man led to a pen may climb up to look into it later.
            h.assertTrue(tick[0] > 5 || owner.hasLineOfSight(first) && owner.hasLineOfSight(second) && !c.hasLineOfSight(first), "SETUP: the pens are not seen by the player alone");
            h.assertTrue(++tick[0] < WINDOW, "He did not get to the one in the open: at " + rel(h, c.blockPosition()).toShortString() + ", target " + c.getTarget() + " | " + report(c));
            if (!open.isAlive()) h.succeed();
        });
    }

    /** The same zombie, given up behind a wall, shows itself out of his reach and strikes him: it is gone for and fought as ever. */
    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void theSameZombieThatComesOutAgainIsFought(GameTestHelper h) {
        CompanionEntity c = surface(h);
        BlockPos here = c.blockPosition(), cell = here.east(2);
        box(h, cell, 2, true);
        Zombie zombie = still(h, cell);
        zombie.setHealth(4);
        int[] tick = {0}, gone = {-1};
        h.onEachTick(() -> {
            tick[0]++;
            if (tick[0] == 5) c.setTarget(zombie);
            if (gone[0] < 0 && tick[0] > 5 && c.getTarget() == null) {
                gone[0] = tick[0];
                open(h, cell, 2);
                // Out of his reach: what stands in it is struck whatever was given up.
                zombie.teleportTo(here.getX() - 5.5, here.getY(), here.getZ() + .5);
            }
            if (gone[0] > 0 && tick[0] == gone[0] + 1) c.hurt(h.getLevel().damageSources().mobAttack(zombie), 1);
            h.assertTrue(tick[0] < WINDOW, "The zombie that came out was not struck down: given up at " + gone[0] + ", target " + c.getTarget() + ", its health " + zombie.getHealth() + " | " + report(c));
            if (gone[0] > 0 && !zombie.isAlive()) h.succeed();
        });
    }

    /** A skeleton given up behind rock shows itself far off and hits him: the bow takes it and the draw is not thrown away at each hit. */
    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aSkeletonThatShowsItselfAgainIsShotWithTheBow(GameTestHelper h) {
        CompanionEntity c = surface(h);
        BlockPos here = c.blockPosition(), cell = here.east(2);
        c.setItem(7, new ItemStack(Items.BOW));
        c.setItem(8, new ItemStack(Items.ARROW, 32));
        box(h, cell, 2, true);
        Skeleton skeleton = skeleton(h, cell);
        skeleton.setNoAi(true);
        int[] tick = {0}, gone = {-1};
        h.onEachTick(() -> {
            tick[0]++;
            if (tick[0] == 5) c.setTarget(skeleton);
            if (gone[0] < 0 && tick[0] > 5 && c.getTarget() == null) {
                gone[0] = tick[0];
                h.assertTrue(tick[0] > 20, "SETUP: something else dropped the skeleton at " + tick[0]);
                // Far off, or the guard of the player's side would take the skeleton up as well.
                owner(h, c).teleportTo(here.getX() + 20.5, here.getY(), here.getZ() + .5);
                skeleton.teleportTo(here.getX() - 11.5, here.getY(), here.getZ() + .5);
            }
            if (gone[0] > 0 && (tick[0] - gone[0]) % 15 == 2) c.hurt(h.getLevel().damageSources().mobAttack(skeleton), 1);
            c.setHealth(20);
            h.assertTrue(tick[0] < WINDOW, "No arrow of his reached the skeleton: given up at " + gone[0] + ", target " + c.getTarget() + " | " + report(c));
            if (gone[0] > 0 && skeleton.getHealth() < skeleton.getMaxHealth()) h.succeed();
        });
    }

    /**
     * A zombie on the move behind a wall a walk leads round, and every tick's cells spent on other searches: no answer to the search is no proof
     * of no way, and it stays his target till the walk can be found.
     */
    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aZombieWhoseWayIsStillBeingSearchedForIsKept(GameTestHelper h) {
        CompanionEntity c = surface(h);
        BlockPos here = c.blockPosition(), behind = here.east(5);
        for (int z = -3; z <= 3; z++) for (int y = 0; y <= 2; y++) h.getLevel().setBlock(here.offset(3, y, z), Blocks.BEDROCK.defaultBlockState(), 3);
        Zombie zombie = still(h, behind);
        zombie.setHealth(4);
        int[] tick = {0};
        // The target goals tick before the others: what they spend of the tick's cells is gone when the melee goal asks.
        var nav = (CompanionNavigation) c.getNavigation();
        c.targetSelector.addGoal(0, new Goal() {
            @Override public boolean canUse() {
                if (tick[0] < BUSY_TICKS) nav.search(Set.of(c.blockPosition().above(30)), 0, 40 + c.tickCount * .001F);
                return false;
            }
        });
        h.onEachTick(() -> {
            tick[0]++;
            if (tick[0] < BUSY_TICKS && tick[0] % 4 == 0 && zombie.isAlive()) zombie.teleportTo(behind.getX() + .5, behind.getY(), behind.getZ() + (tick[0] % 8 == 0 ? .5 : 1.5));
            if (tick[0] == 5) c.setTarget(zombie);
            h.assertTrue(tick[0] <= 5 || !zombie.isAlive() || c.getTarget() == zombie, "Given up with no answer yet, at " + tick[0] + " | " + report(c));
            h.assertTrue(tick[0] < WINDOW, "The zombie behind the wall was not struck down | " + report(c));
            if (!zombie.isAlive()) h.succeed();
        });
    }

    /** Oleg on the turf on top of the mountain, sword in his bag, «Оценивать опасность» on. */
    private static CompanionEntity surface(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = armed(h);
        CompanionDanger.configure(c, true);
        place(c, h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)));
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    /** Bedrock round the cell (his walk digs through stone), {@code height} cells high, with a lid or open to the sky. */
    private static void box(GameTestHelper h, BlockPos cell, int height, boolean lid) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy < height + (lid ? 1 : 0); dy++)
            if (dx != 0 || dz != 0 || dy == height) h.getLevel().setBlock(cell.offset(dx, dy, dz), Blocks.BEDROCK.defaultBlockState(), 3);
    }

    private static void open(GameTestHelper h, BlockPos cell, int height) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= height; dy++) h.getLevel().setBlock(cell.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
    }

    private static Zombie still(GameTestHelper h, BlockPos at) {
        Zombie zombie = zombie(h, at);
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1);
        return zombie;
    }

    private static Skeleton bowman(GameTestHelper h, BlockPos at) {
        Skeleton skeleton = skeleton(h, at);
        skeleton.setNoAi(true);
        skeleton.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1);
        return skeleton;
    }

    private static void air(GameTestHelper h, BlockPos at) {
        for (BlockPos cell : new BlockPos[] {at, at.above()}) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    private static boolean meleeRuns(CompanionEntity c) {
        return c.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.isRunning() && goal.getGoal().getClass().getSimpleName().equals("PlayerPaceAttackGoal"));
    }

    /** The zombie beside the stand {@code s} of his stairs; the target is set as a glimpse of it would set it, or by its blow. */
    private static void mine(GameTestHelper h, Scene scene) {
        mountain(h);
        CompanionEntity c = armed(h);
        CompanionDanger.configure(c, scene != Scene.DOWN_NO_DANGER);
        boolean skeleton = scene == Scene.RETREAT_SKELETON, passage = scene == Scene.GALLERY || skeleton;
        boolean retreat = scene == Scene.RETREAT || scene == Scene.RETREAT_DIAGONAL || skeleton, diagonal = scene == Scene.DOWN_DIAGONAL || scene == Scene.RETREAT_DIAGONAL;
        List<BlockPos> stairs = carveMine(h, c, scene == Scene.DIGGING ? TUNNEL : 0);
        int foot = stairs.size() - 1;
        BlockPos s = stairs.get(scene == Scene.DIGGING ? foot : retreat ? foot - FROM_FOOT : DOWN_STEP);
        // Two cells off behind one of rock; across a corner; off the tunnel; or at the end of a passage that bends, which a walk leads to.
        BlockPos pocket = diagonal ? s.offset(1, 0, 1) : scene == Scene.DIGGING ? s.offset(-2, 0, -2) : skeleton ? s.offset(FAR_BEND, 0, 2) : passage ? s.offset(3, 0, 2) : s.offset(2, 0, 0);
        air(h, pocket);
        if (passage) {
            // For the skeleton the bend is farther off: at three blocks it is within his reach through the corner, which is another rule's business.
            int bend = skeleton ? FAR_BEND : 3;
            for (int x = 1; x <= bend; x++) air(h, s.east(x));
            air(h, s.offset(bend, 0, 1));
        }
        if (retreat) {
            place(c, stairs.get(foot - 2));
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
            c.setHealth(5);
        }
        Mob foe = skeleton ? bowman(h, pocket) : still(h, pocket);
        if (diagonal) foe.teleportTo(pocket.getX() + .65, pocket.getY(), pocket.getZ() + .65);
        start(h, c, 1);
        int[] tick = {0}, seen = {-1}, streak = {0}, longest = {0}, starts = {0};
        boolean[] ran = {false}, on = {false};
        double[] left = {0};
        h.onEachTick(() -> {
            tick[0]++;
            // Sound again once on the way up: a man at a few hearts leaves the foe by the wound's own rule, and the retreat for another reason does not.
            if (retreat && !skeleton && "RETREAT".equals(c.expeditionStage()) && c.getHealth() < 18) c.setHealth(20);
            boolean near = diagonal ? c.isWithinMeleeAttackRange(foe) : c.blockPosition().distManhattan(s) <= 1;
            if (seen[0] < 0 && near && tick[0] > 2) {
                seen[0] = tick[0];
                if (scene == Scene.DOWN_BLOW || skeleton) c.hurt(h.getLevel().damageSources().mobAttack(foe), 1);
                else c.setTarget(foe);
            }
            boolean melee = meleeRuns(c);
            streak[0] = melee && !c.getSensing().hasLineOfSight(foe) ? streak[0] + 1 : 0;
            longest[0] = Math.max(longest[0], streak[0]);
            if (melee && !ran[0]) starts[0]++;
            ran[0] = melee;
            if (seen[0] < 0) return;
            // On his way: down or up his stairs by so many steps; at the foot, up and away from the tunnel once the ore is had.
            on[0] |= retreat || scene == Scene.DIGGING ? c.getBlockY() >= s.getY() + ON : c.getBlockY() <= s.getY() - ON;
            if (skeleton) {
                // Past the second without sight nothing is to bring him nearer to the bow.
                if (tick[0] - seen[0] == 20) left[0] = c.distanceTo(foe);
                h.assertTrue(tick[0] - seen[0] <= 20 || foe.isAlive() && c.distanceTo(foe) > left[0] - 1, "He walked back to the foe he flees: " + left[0] + " -> " + c.distanceTo(foe)
                        + " at " + (tick[0] - seen[0]) + " ticks after its blow, at " + rel(h, c.blockPosition()).toShortString() + ", alive " + foe.isAlive() + " | " + report(c));
            }
            String trace = " | held unseen " + longest[0] + ", starts " + starts[0] + ", at " + rel(h, c.blockPosition()).toShortString() + ", stage " + c.expeditionStage() + " | " + report(c);
            if (scene == Scene.GALLERY) {
                h.assertTrue(tick[0] - seen[0] < WINDOW, "The zombie round the corner was not killed" + trace);
                if (!foe.isAlive()) { System.out.println("MEASURE213 " + scene + " killed in " + (tick[0] - seen[0]) + trace); h.succeed(); }
                return;
            }
            if (tick[0] - seen[0] < WINDOW) return;
            System.out.println("MEASURE213 " + scene + " went on " + on[0] + trace);
            h.assertTrue(foe.isAlive(), "He got at the zombie: the layout is not the one of the ticket" + trace);
            h.assertTrue(longest[0] <= HELD, "A zombie he does not see held his legs" + trace);
            h.assertTrue(starts[0] <= STARTS, "He went back and forth between the fight and the walk" + trace);
            h.assertTrue(on[0], "He did not go on" + trace);
            h.succeed();
        });
    }
}
