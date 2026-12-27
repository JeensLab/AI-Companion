package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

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
import static dev.aicompanion.gametest.CompanionMineFightTests.zombie;

/**
 * A zombie behind rock, chosen as his target and neither seen nor walked to, does not hold his legs on a mine stairway or anywhere (ticket 213):
 * the melee goal ranks over the work and held him for good, neither striking nor going on. The zombies stand still (speed nought), so the layout
 * stays; «Оценивать опасность» is on, as in the game, save in the one scene that says otherwise.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionUnseenFoeTests {
    private static final int WINDOW = 200, HELD = 40, STARTS = 3, DOWN_STEP = 6, FROM_FOOT = 6, TUNNEL = 3, ON = 3, FAR = 8;

    private enum Scene { DOWN, DOWN_BLOW, DOWN_NO_DANGER, DOWN_DIAGONAL, RETREAT, RETREAT_DIAGONAL, DIGGING, GALLERY }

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

    /** Off any trip: the zombie that struck him is shut in a stone box, the player walks off, and a second zombie in the open is still fought. */
    @GameTest(batch = "unseen_foe", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void offATripAZombieBehindRockDoesNotKeepHimFromThePlayerNorFromTheOneInTheOpen(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = armed(h);
        CompanionDanger.configure(c, true);
        BlockPos here = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), box = here.east(2);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 2; dy++)
            if (dx != 0 || dz != 0 || dy == 2) h.getLevel().setBlock(box.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), 3);
        place(c, here);
        Zombie hidden = still(h, box);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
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

    private static Zombie still(GameTestHelper h, BlockPos at) {
        Zombie zombie = zombie(h, at);
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1);
        return zombie;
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
        boolean retreat = scene == Scene.RETREAT || scene == Scene.RETREAT_DIAGONAL, diagonal = scene == Scene.DOWN_DIAGONAL || scene == Scene.RETREAT_DIAGONAL;
        List<BlockPos> stairs = carveMine(h, c, scene == Scene.DIGGING ? TUNNEL : 0);
        int foot = stairs.size() - 1;
        BlockPos s = stairs.get(scene == Scene.DIGGING ? foot : retreat ? foot - FROM_FOOT : DOWN_STEP);
        // Two cells off behind one of rock; across a corner; off the tunnel; or at the end of a passage that bends, which a walk leads to.
        BlockPos pocket = diagonal ? s.offset(1, 0, 1) : scene == Scene.DIGGING ? s.offset(-2, 0, -2) : scene == Scene.GALLERY ? s.offset(3, 0, 2) : s.offset(2, 0, 0);
        air(h, pocket);
        if (scene == Scene.GALLERY) for (BlockPos cell : new BlockPos[] {s.east(), s.east(2), s.east(3), s.offset(3, 0, 1)}) air(h, cell);
        if (retreat) {
            place(c, stairs.get(foot - 2));
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
            c.setHealth(5);
        }
        Zombie zombie = still(h, pocket);
        if (diagonal) zombie.teleportTo(pocket.getX() + .65, pocket.getY(), pocket.getZ() + .65);
        start(h, c, 1);
        int[] tick = {0}, seen = {-1}, streak = {0}, longest = {0}, starts = {0};
        boolean[] ran = {false}, on = {false};
        h.onEachTick(() -> {
            tick[0]++;
            // Sound again once on the way up: a man at a few hearts leaves the foe by the wound's own rule, and the retreat for another reason does not.
            if (retreat && "RETREAT".equals(c.expeditionStage()) && c.getHealth() < 18) c.setHealth(20);
            boolean near = diagonal ? c.isWithinMeleeAttackRange(zombie) : c.blockPosition().distManhattan(s) <= 1;
            if (seen[0] < 0 && near && tick[0] > 2) {
                seen[0] = tick[0];
                if (scene == Scene.DOWN_BLOW) c.hurt(h.getLevel().damageSources().mobAttack(zombie), 1);
                else c.setTarget(zombie);
            }
            boolean melee = meleeRuns(c);
            streak[0] = melee && !c.getSensing().hasLineOfSight(zombie) ? streak[0] + 1 : 0;
            longest[0] = Math.max(longest[0], streak[0]);
            if (melee && !ran[0]) starts[0]++;
            ran[0] = melee;
            if (seen[0] < 0) return;
            // On his way: down or up his stairs by so many steps; at the foot, up and away from the tunnel once the ore is had.
            on[0] |= retreat || scene == Scene.DIGGING ? c.getBlockY() >= s.getY() + ON : c.getBlockY() <= s.getY() - ON;
            String trace = " | held unseen " + longest[0] + ", starts " + starts[0] + ", at " + rel(h, c.blockPosition()).toShortString() + ", stage " + c.expeditionStage() + " | " + report(c);
            if (scene == Scene.GALLERY) {
                h.assertTrue(tick[0] - seen[0] < WINDOW, "The zombie round the corner was not killed" + trace);
                if (!zombie.isAlive()) { System.out.println("MEASURE213 " + scene + " killed in " + (tick[0] - seen[0]) + trace); h.succeed(); }
                return;
            }
            if (tick[0] - seen[0] < WINDOW) return;
            System.out.println("MEASURE213 " + scene + " went on " + on[0] + trace);
            h.assertTrue(zombie.isAlive(), "He got at the zombie: the layout is not the one of the ticket" + trace);
            h.assertTrue(longest[0] <= HELD, "A zombie he does not see held his legs" + trace);
            h.assertTrue(starts[0] <= STARTS, "He went back and forth between the fight and the walk" + trace);
            h.assertTrue(on[0], "He did not go on" + trace);
            h.succeed();
        });
    }
}
