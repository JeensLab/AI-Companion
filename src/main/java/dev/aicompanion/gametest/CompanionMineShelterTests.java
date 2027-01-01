package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionSeal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.start;
import static dev.aicompanion.gametest.CompanionMineFightTests.armed;
import static dev.aicompanion.gametest.CompanionMineFightTests.place;
import static dev.aicompanion.gametest.CompanionMineRetreatFightTests.caveMine;
import static dev.aicompanion.gametest.CompanionMineRetreatFightTests.chasers;
import static dev.aicompanion.gametest.CompanionMineRetreatFightTests.newStairs;
import static dev.aicompanion.gametest.CompanionMineRetreatFightTests.wounded;

/**
 * The shelter of a wounded man in his new stairs ({@code CompanionExpeditionShelter}, the first test of it is in {@link CompanionMineRetreatFightTests}): only where the
 * niche under the plug is shut in rock on every side and clear of mobs, and only near the top of a short mine; the plug is a block of his own that the climb and the
 * way down take out; where there is no such place the retreat is the plain one.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineShelterTests {
    /** The cavern's height over the old stairs (the arena is 21 high: five stairs fit under the pit), the health, the window and the wait after it. */
    private static final int FALL = 4, TICKS = 120, AFTER_TICKS = 900, PINNED = 80;
    private static final float HEALTH = 7, LOW = 4;
    private static final double SPEED = .2, SLOW = .05, BLOW = .5;
    private static final String SHELTERED = "укрылся";
    /** How far off a zombie is in his sight, the ticks he has to come up the way to the surface and how near its end (squared) is there. */
    private static final int SEEN = 8, UP_TICKS = 300, ARRIVED = 9;

    private CompanionMineShelterTests() { }

    /**
     * Run of ticket 136, finding 1: the cavern's roof lets down a pocket over the first three stairs, so the third one is no niche (a zombie that drops into the pocket
     * walks down it past the plug of the step before). He goes on down to the fourth, the first stair that is shut in rock, and plugs the step over the third.
     * (Red on f7e0bc6d: it shut the step over the second and the zombies were in his stairs below it.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aPocketOverTheThirdStairSendsHimDownToAStairThatIsShutInRock(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 5);
        open(h, pit, 3, 0, 1);
        wounded(c, pit);
        c.setHealth(HEALTH);
        BlockPos plug = stairs.get(3).above();
        List<Zombie> zombies = chasers(h, SPEED, pit.east(5), pit.east(6).north(), pit.east(6).south());
        start(h, c, 1);
        long begun = h.getTick();
        h.onEachTick(() -> {
            hunt(zombies, c);
            String trace = trace(h, c, site, plug, zombies);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(zombies.stream().noneMatch(z -> z.isAlive() && z.getBlockY() < plug.getY()), "A zombie got in below the plug" + trace);
            if (h.getTick() - begun < TICKS) return;
            h.assertTrue(plugged(h, site, plug), "The step over the third stair is not plugged" + trace);
            h.assertTrue(report(c).contains(SHELTERED), "The retreat did not shelter" + trace);
            h.succeed();
        });
    }

    /**
     * As above, with the pocket over every one of the four stairs: no stair is shut in rock, and he does not shut himself in at all (the retreat is the plain
     * one: after the window he is alive, nothing is plugged in the record and the report does not say that he sheltered; the blows are weak so that he is there to be asked).
     * (Red on f7e0bc6d: it shut the step over the second stair.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aPocketOverEveryStairLeavesNoShelterAndTheRetreatIsThePlainOne(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 4);
        open(h, pit, 4, -1, 1);
        wounded(c, pit);
        c.setHealth(HEALTH);
        List<Zombie> zombies = chasers(h, SPEED, pit.east(5), pit.east(6).north(), pit.east(6).south());
        weaken(zombies);
        start(h, c, 1);
        long begun = h.getTick();
        h.onEachTick(() -> {
            hunt(zombies, c);
            String trace = trace(h, c, site, stairs.get(2).above(), zombies);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(!report(c).contains(SHELTERED), "He shut himself in a stair that is open above" + trace);
            if (h.getTick() - begun < TICKS) return;
            h.assertTrue(site.temporary().isEmpty(), "A plug of a shelter stands in the record" + trace);
            h.succeed();
        });
    }

    /**
     * Finding 2: wounded in the tunnel at the foot of the new stairs, with a zombie farther along it, he is not shut in (the plug over the stairs would leave the tunnel
     * inside, with the zombie in it): the retreat is the plain one. (Red on f7e0bc6d: the check of the mobs looked at the stairs only, and he shut himself in.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void woundedInTheTunnelOfAMineBegunAgainInACaveHeIsNotShutInWithWhatIsInIt(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 3);
        BlockPos foot = stairs.get(3);
        site.openTunnel(Direction.WEST);
        for (int k = 1; k <= 4; k++) {
            h.getLevel().setBlock(foot.west(k), Blocks.AIR.defaultBlockState(), 2 | 16);
            h.getLevel().setBlock(foot.west(k).above(), Blocks.AIR.defaultBlockState(), 2 | 16);
            site.extendTunnel();
        }
        wounded(c, foot.west());
        c.setHealth(HEALTH);
        // A slow one, that is in the tunnel still when the retreat begins and does not come to the stairs in its time.
        List<Zombie> zombies = chasers(h, SLOW, foot.west(4));
        weaken(zombies);
        start(h, c, 1);
        long begun = h.getTick();
        h.onEachTick(() -> {
            hunt(zombies, c);
            String trace = trace(h, c, site, stairs.get(2).above(), zombies);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(!report(c).contains(SHELTERED), "He shut himself in with a zombie in the tunnel" + trace);
            h.assertTrue(site.temporary().isEmpty(), "A shelter's plug stands in the record" + trace);
            if (h.getTick() - begun >= TICKS) h.succeed();
        });
    }

    /**
     * Finding 5: two zombies that come down his stairs as he is about to shut the step over his head (one stands in the very cell of the plug, one on the stand under it, and they
     * stay there for longer than a plug is tried) are no reason to stand sixty ticks with a block in his hand: the shelter is given up, and he strikes them. The report says that
     * he sheltered only when a block of his is in the cell. (Red on f7e0bc6d: sixty ticks of «Пробку поставить не вышло» under their blows, and the report said «укрылся» all the same.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aZombieInTheCellOfThePlugIsStruckNotShutInWithAndTheReportIsTrue(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 3);
        wounded(c, pit);
        c.setHealth(HEALTH);
        BlockPos plug = stairs.get(2).above();
        List<Zombie> zombies = chasers(h, SPEED, pit.east(9), pit.east(9).north());
        weaken(zombies);
        start(h, c, 1);
        long begun = h.getTick();
        long[] sprung = {-1};
        h.onEachTick(() -> {
            hunt(zombies, c);
            String trace = trace(h, c, site, plug, zombies) + ", sprung " + sprung[0];
            h.assertTrue(c.isAlive(), "Died" + trace);
            // As he gets to the stand, a zombie is in the cell that he is to plug, and stays there for longer than the plug is tried (a crowd behind it keeps it there).
            if (sprung[0] < 0 && "RETREAT".equals(c.expeditionStage()) && c.position().distanceTo(Vec3.atBottomCenterOf(stairs.get(3))) < .6 && !CompanionSeal.kind(h.getLevel().getBlockState(plug))) sprung[0] = h.getTick();
            if (sprung[0] >= 0 && h.getTick() - sprung[0] < PINNED) {
                // One in the cell of the plug, one on the stand under it: the two of them are on him, with no room to strike back by the rule of a crowd.
                for (int k = 0; k < 2; k++) {
                    zombies.get(k).teleportTo(plug.getX() + .5, plug.getY() - k, plug.getZ() + .5);
                    zombies.get(k).setDeltaMovement(Vec3.ZERO);
                }
            }
            // Whatever the report says, it is true: «укрылся» with a block of his in the cell of the plug.
            h.assertTrue(!report(c).contains(SHELTERED) || CompanionSeal.kind(h.getLevel().getBlockState(plug)), "The report says he sheltered, the step is not plugged" + trace);
            if (h.getTick() - begun < 2 * TICKS) return;
            h.assertTrue(sprung[0] >= 0, "The zombie was never put in the cell" + trace);
            h.assertTrue(zombies.stream().anyMatch(z -> !z.isAlive() || z.getHealth() < z.getMaxHealth()), "He did not strike the zombies in his stairs" + trace);
            h.succeed();
        });
    }

    /**
     * Finding 7: shut in already, wounded still, he begins an order and the retreat that follows takes his own plug in the step for the plug it wants: the report says «Поставил
     * пробку» and not «Пробку поставить не вышло» (a block cannot be set in the cell of a block). One plug in the record, the same one.
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void shutInAlreadyHeTakesHisOwnPlugForTheOneTheNextRetreatWants(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 3);
        wounded(c, pit);
        c.setHealth(HEALTH);
        BlockPos plug = stairs.get(2).above();
        List<Zombie> zombies = chasers(h, SPEED, pit.east(5), pit.east(6).north(), pit.east(6).south());
        start(h, c, 1);
        long[] second = {-1, 0};
        h.onEachTick(() -> {
            hunt(zombies, c);
            String trace = trace(h, c, site, plug, zombies) + ", second order at " + second[0];
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (second[0] < 0) {
                if (!(report(c).contains(SHELTERED) && CompanionSeal.kind(h.getLevel().getBlockState(plug)) && c.expeditionStage().isEmpty())) return;
                second[0] = h.getTick();
                for (Zombie zombie : zombies) zombie.discard();
                zombies.clear();
                c.setHealth(HEALTH);
                second[1] = start(h, c, 1);
                return;
            }
            h.assertTrue(h.getTick() - second[0] < AFTER_TICKS, "The second retreat did not end" + trace);
            if (c.workResult(second[1]) == null) return;
            String report = c.workResult(second[1]).message();
            h.assertTrue(report.contains("Поставил пробку на лестнице") && !report.contains("поставить не вышло"), "His own plug was not taken for the plug: " + report + trace);
            h.assertTrue(CompanionSeal.kind(h.getLevel().getBlockState(plug)) && site.temporary().size() == 1, "The plug is gone or doubled" + trace);
            h.succeed();
        });
    }

    /** Finding 3: after a shelter the climb to the surface, with the pickaxe he has, takes the plug out of the step. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theClimbWithAPickaxeTakesTheShelterPlugOut(GameTestHelper h) { afterAShelter(h, 0); }

    /** As above with no pickaxe at all: the plug comes out by hand. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theClimbWithNoPickaxeTakesTheShelterPlugOutByHand(GameTestHelper h) { afterAShelter(h, 1); }

    /** The next order, begun at the entrance, goes down through the plug and takes it out. */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theNextDescentTakesTheShelterPlugOut(GameTestHelper h) { afterAShelter(h, 2); }

    /**
     * The shelter of the test of {@link CompanionMineRetreatFightTests} (three stairs, the plug over the second), then, with the zombies gone, {@code mode} 0: an order that
     * climbs to the surface with the pickaxes he has, 1: the same with no pickaxe, 2: an order from the entrance, down. In all of them the plug comes out of its cell,
     * the order alive, within {@link #AFTER_TICKS} ticks.
     */
    private static void afterAShelter(GameTestHelper h, int mode) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 3);
        wounded(c, pit);
        c.setHealth(HEALTH);
        BlockPos plug = stairs.get(2).above();
        List<Zombie> zombies = chasers(h, SPEED, pit.east(5), pit.east(6).north(), pit.east(6).south());
        start(h, c, 1);
        long[] second = {-1};
        h.onEachTick(() -> {
            hunt(zombies, c);
            String trace = trace(h, c, site, plug, zombies) + ", second order at " + second[0];
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (second[0] < 0) {
                if (!(report(c).contains(SHELTERED) && CompanionSeal.kind(h.getLevel().getBlockState(plug)) && c.expeditionStage().isEmpty())) return;
                second[0] = h.getTick();
                for (Zombie zombie : zombies) zombie.discard();
                zombies.clear();
                if (mode == 1) {
                    for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.STONE_PICKAXE) || c.getItem(slot).is(Items.IRON_PICKAXE)) c.setItem(slot, ItemStack.EMPTY);
                    c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                }
                if (mode == 2) place(c, pit);
                h.assertTrue(mode == 2 ? start(h, c, 1) != 0 : c.startWork("dig_for_diamonds", "surface", 1).success(), "The second order was not accepted" + trace);
                return;
            }
            h.assertTrue(h.getTick() - second[0] < AFTER_TICKS, "The plug of the shelter is still in its cell or in the record" + trace);
            // Out of its cell, and out of the record too (a plug the record still has is one that the stairs are cut at, the next time round).
            if (h.getLevel().getBlockState(plug).canBeReplaced() && site.temporary().isEmpty() && site.plug() == null) h.succeed();
        });
    }

    /**
     * Review of 6d59663c, finding 1: on the climb to the surface (an order for the surface, begun at the entrance of a mine begun again in a cave) no retreat is begun from a
     * fight, so the way down his stairs is no way to leave a foe: wounded, with a zombie that stands still in his reach, he strikes it. (Red on 6d59663c: the shelter counted as
     * a way out in the climb too, the melee goal let the zombie go and he stood with his sword down.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void woundedOnTheClimbAtTheEntranceOfAMineBegunAgainHeStrikesAZombieNotLetsItGo(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, FALL);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 5);
        wounded(c, pit);
        // Wounded for a lone zombie's blow of three (the limit is five), and the zombie stands still with no target: nothing but his own sword can hurt it.
        c.setHealth(LOW);
        List<Zombie> zombies = chasers(h, 0, pit.east(2));
        boolean[] climbed = {false};
        float full = zombies.get(0).getHealth();
        h.assertTrue(c.startWork("dig_for_diamonds", "surface", 1).success(), "The order was not accepted");
        long begun = h.getTick();
        h.onEachTick(() -> {
            String trace = trace(h, c, site, stairs.get(2).above(), zombies);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if ("CLIMB".equals(c.expeditionStage())) climbed[0] = true;
            if (zombies.get(0).isAlive() && zombies.get(0).getHealth() >= full) {
                h.assertTrue(h.getTick() - begun < TICKS, "He did not strike the zombie in his reach (was on the climb: " + climbed[0] + ")" + trace);
                return;
            }
            h.assertTrue(climbed[0], "SETUP: he was never on the climb" + trace);
            h.succeed();
        });
    }

    /**
     * Task 155 (red run of 885eb905f in the CI of #407): two new stairs in the floor of the cave are no shelter, and the retreat is the plain one, up the old stairs. The
     * zombies at the entrance threw him off it, a block toward the old stairs, before he had stood on it; the walk up still wanted the entrance first, and he stepped back
     * to it under their blows until he died (3 runs in 96 with nine health and the zombies two blocks from the entrance). Here he is on the first new stair, the second
     * is plugged behind him, and as the walk up begins he stands a block past the entrance: he goes on up the old stairs, never back to the entrance or the new stairs
     * (their column). (Red on 885eb905f: back at the entrance in 13 ticks, 4 runs in 4.)
     */
    @GameTest(batch = "mine_fight", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void thrownPastTheEntranceOnHisRetreatHeGoesOnUpTheWayNotBackToIt(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        BlockPos pit = caveMine(h, c, 0);
        CompanionMineSite site = c.mineSite();
        List<BlockPos> stairs = newStairs(h, site, pit, 2);
        wounded(c, stairs.get(1));
        c.setHealth(HEALTH);
        List<Zombie> zombies = chasers(h, SLOW, pit.east(4), pit.east(5).north(), pit.east(5).south());
        long[] begun = {-1}, thrown = {-1};
        h.onEachTick(() -> {
            hunt(zombies, c);
            // The order once a zombie is in his sight: the retreat begins from the stair, with its plug (CompanionMineRetreatFightTests.buriedRetreat).
            if (begun[0] < 0) {
                if (zombies.stream().noneMatch(z -> z.isAlive() && z.distanceTo(c) <= SEEN && c.hasLineOfSight(z))) return;
                start(h, c, 1);
                begun[0] = h.getTick();
            }
            String trace = trace(h, c, site, stairs.get(2), zombies);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (thrown[0] < 0) {
                if (!stairs.get(2).equals(site.plug())) {
                    h.assertTrue(h.getTick() - begun[0] < UP_TICKS, "SETUP: the second new stair was not plugged" + trace);
                    return;
                }
                // The blow that throws him a block past the entrance, toward the old stairs, as the walk up begins.
                BlockPos past = pit.west();
                c.teleportTo(past.getX() + .5, past.getY(), past.getZ() + .5);
                thrown[0] = h.getTick();
                return;
            }
            h.assertTrue(c.getBlockX() < pit.getX(), "He went back to the entrance after he was thrown past it" + trace);
            h.assertTrue(h.getTick() - thrown[0] < UP_TICKS, "He has not come to the surface end of the way up in " + UP_TICKS + " ticks" + trace);
            if (c.blockPosition().distSqr(site.origin()) <= ARRIVED) h.succeed();
        });
    }

    /** Air over the first {@code stairs} new stairs, from {@code low} to {@code high} blocks above the pit's level: a pocket the cavern's roof lets down onto them. */
    private static void open(GameTestHelper h, BlockPos pit, int stairs, int low, int high) {
        for (int k = 1; k <= stairs; k++) for (int dy = low; dy <= high; dy++) h.getLevel().setBlock(pit.above(dy).north(k), Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    private static void weaken(List<Zombie> zombies) {
        for (Zombie zombie : zombies) zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(BLOW);
    }

    private static void hunt(List<Zombie> zombies, CompanionEntity c) {
        for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
    }

    /** A block of his kind stands in the cell and the record has it as a temporary one. */
    private static boolean plugged(GameTestHelper h, CompanionMineSite site, BlockPos plug) {
        return site.temporary().contains(plug) && CompanionSeal.kind(h.getLevel().getBlockState(plug));
    }

    private static String trace(GameTestHelper h, CompanionEntity c, CompanionMineSite site, BlockPos plug, List<Zombie> zombies) {
        return " | zombies " + zombies.stream().filter(Zombie::isAlive).map(z -> rel(h, z.blockPosition()).toShortString()).toList() + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth()
                + ", stage " + c.expeditionStage() + ", plug cell " + rel(h, plug).toShortString() + " " + h.getLevel().getBlockState(plug).getBlock().getName().getString() + (site.temporary().contains(plug) ? " (in the record)" : "") + " | " + report(c);
    }
}
