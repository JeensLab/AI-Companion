package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDeathSpots;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.DeathTestKit.handOut;
import static dev.aicompanion.gametest.DeathTestKit.place;
import static dev.aicompanion.gametest.DeathTestKit.put;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.stack;

/**
 * His things in a flooded cave (ticket 458, the live place of 02.01): they float under a stone roof, the only air is a hole broken
 * in that roof. No walk leads down to them; like a player he dives, grabs and comes back to breathe, and never farther than that.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDeathDiveTests {
    private CompanionDeathDiveTests() { }

    private static void box(GameTestHelper h, int x0, int y0, int z0, int x1, int y1, int z1, net.minecraft.world.level.block.Block block) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++)
            put(h, h.absolutePos(new BlockPos(x, y, z)), block);
    }

    /** Water from x 5 to 40, y 2 to 7, a stone roof flush with it (a lower lip west of x 9), one air hole at x 12. */
    private static void cave(GameTestHelper h) {
        box(h, 4, 1, 11, 41, 9, 21, Blocks.STONE);
        box(h, 5, 2, 12, 40, 7, 20, Blocks.WATER);
        box(h, 5, 7, 12, 8, 7, 20, Blocks.STONE);
        box(h, 12, 8, 16, 12, 8, 16, Blocks.AIR);
    }

    private static CompanionEntity oleg(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        BlockPos hole = h.absolutePos(new BlockPos(12, 7, 16));
        c.teleportTo(hole.getX() + .5, hole.getY(), hole.getZ() + .5);
        c.setLifestyle(false, false);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        owner.teleportTo(hole.getX() + .5, hole.getY() + 4, hole.getZ() + .5);
        owner.setInvulnerable(true);
        owner.setNoGravity(true);
        return c;
    }

    private static ItemEntity drop(GameTestHelper h, int x, int y, int z, Item item, int count) {
        var entity = stack(h, h.absolutePos(new BlockPos(x, y, z)), new ItemStack(item, count));
        // Without the toss of a fresh drop: it floats up where it is put, and the scene is the same every run.
        entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        return entity;
    }

    /** The lowest health and air seen, and every line about his things. */
    private static final class Watch {
        float health = 100; int air = 300;
        final List<String> said = new ArrayList<>();
        private long serial;
        Watch(GameTestHelper h, CompanionEntity c) {
            serial = c.autonomyLineSerial();
            h.onEachTick(() -> {
                health = Math.min(health, c.getHealth()); air = Math.min(air, c.getAirSupply());
                if (c.autonomyLineSerial() != serial) { serial = c.autonomyLineSerial(); if (c.autonomyLine().contains("вещ")) said.add(c.autonomyLine()); }
            });
        }
        String state(GameTestHelper h, CompanionEntity c) {
            var left = h.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(48)).stream().map(i -> i.getItem().getItem() + "@" + h.relativeVec(i.position())).toList();
            return "left " + left + ", said " + said + ", health " + health + ", lowest air " + air + ", at " + h.relativePos(c.blockPosition()).toShortString() + " " + c.deathTrip.describe();
        }
    }

    private static int count(CompanionEntity c, Item item) {
        int n = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) n += c.getItem(slot).getCount();
        for (var worn : c.getArmorSlots()) if (worn.is(item)) n += worn.getCount();
        if (c.getMainHandItem().is(item)) n += c.getMainHandItem().getCount();
        return n;
    }

    /** Stacks under the roof all round the hole, some under the lower lip: dive by dive he has them all, and never a blow of drowning. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void thingsUnderAFloodedRoofAreDivedForFromTheAirHole(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        var eyes = drop(h, 15, 7, 19, Items.ENDER_EYE, 12);
        var rods = drop(h, 8, 6, 15, Items.BLAZE_ROD, 10);
        var coal = drop(h, 8, 5, 18, Items.COAL, 10);
        var iron = drop(h, 12, 6, 13, Items.IRON_INGOT, 1);
        var bow = drop(h, 16, 5, 14, Items.BOW, 1);
        place(h, c, h.absolutePos(new BlockPos(12, 5, 16)), 40, eyes, rods, coal, iron, bow);
        var watch = new Watch(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(watch.said.contains("Забрал свои вещи."), "Not fetched: " + watch.state(h, c));
            h.assertTrue(count(c, Items.ENDER_EYE) == 12 && count(c, Items.BLAZE_ROD) == 10 && count(c, Items.COAL) == 10, "Not in the bag: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 60, "He cut it too fine: " + watch.state(h, c));
        });
    }

    /** One stack is too far under the roof for one breath: the near one he takes, and of the far one says once where it lies and why. */
    @GameTest(template = "large_search", timeoutTicks = 2000)
    public static void aThingTooFarForOneBreathIsLeftAndSaidOnce(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        var near = drop(h, 14, 7, 16, Items.ENDER_EYE, 12);
        var far = drop(h, 30, 7, 16, Items.DIAMOND, 5);
        var spot = place(h, c, h.absolutePos(new BlockPos(12, 5, 16)), 40, near, far);
        var watch = new Watch(h, c);
        h.runAfterDelay(1500, () -> {
            BlockPos lies = far.blockPosition();
            h.assertTrue(far.isAlive() && count(c, Items.ENDER_EYE) == 12, "Wrong stacks taken: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 100, "He risked it: " + watch.state(h, c));
            var told = watch.said.stream().filter(line -> line.contains("под водой")).toList();
            h.assertTrue(told.size() == 1 && told.get(0).contains(lies.toShortString()), "Not said once with the place " + lies.toShortString() + ": " + watch.state(h, c));
            h.assertTrue(watch.said.stream().filter(line -> line.startsWith("Иду за вещами")).count() == 1, "He announced it again: " + watch.said);
            h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spot) != null, "The place is forgotten");
            h.succeed();
        });
    }

    /** «Стой» while he is down: he comes up without harm and stays; «за мной» later and, once the order's hold has passed, he has the rest. */
    @GameTest(template = "large_search", timeoutTicks = 4000)
    public static void stayMidDiveBringsHimUpAndFollowResumes(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        var eyes = drop(h, 15, 7, 19, Items.ENDER_EYE, 12);
        var rods = drop(h, 8, 6, 15, Items.BLAZE_ROD, 10);
        place(h, c, h.absolutePos(new BlockPos(12, 5, 16)), 40, eyes, rods);
        var watch = new Watch(h, c);
        int[] stayed = {0};
        h.onEachTick(() -> {
            var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
            if (stayed[0] == 0 && c.deathTrip.active() && c.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) {
                h.assertTrue(CompanionEvents.executeAction(owner, "wait", "", 1).success(), "Stay not accepted");
                stayed[0] = (int) h.getTick();
            } else if (stayed[0] > 0 && h.getTick() == stayed[0] + 300) {
                h.assertTrue(!c.deathTrip.active() && !c.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) && c.getHealth() >= c.getMaxHealth(), "Not up and waiting: " + watch.state(h, c));
                h.assertTrue(CompanionEvents.executeAction(owner, "follow", "", 1).success(), "Follow not accepted");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stayed[0] > 0 && watch.said.contains("Забрал свои вещи."), "Not fetched after the stay " + stayed[0] + ": " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth(), "Drowned: " + watch.state(h, c));
        });
    }

    /** From the bank: he swims out to the air at the edge of a roof over the water and dives under it, as far as one breath goes. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void fromTheBankHeSwimsOutAndDivesUnderTheRoof(GameTestHelper h) {
        box(h, 4, 1, 11, 31, 7, 21, Blocks.STONE);
        box(h, 5, 2, 12, 22, 7, 20, Blocks.WATER);
        box(h, 5, 8, 11, 31, 10, 21, Blocks.AIR);
        box(h, 5, 8, 12, 12, 8, 20, Blocks.STONE);
        CompanionEntity c = oleg(h);
        BlockPos bank = h.absolutePos(new BlockPos(26, 8, 16));
        c.teleportTo(bank.getX() + .5, bank.getY(), bank.getZ() + .5);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        owner.teleportTo(bank.getX() + .5, bank.getY(), bank.getZ() + .5);
        var eyes = drop(h, 10, 7, 15, Items.ENDER_EYE, 12);
        var bow = drop(h, 9, 5, 17, Items.BOW, 1);
        place(h, c, h.absolutePos(new BlockPos(10, 5, 16)), 40, eyes, bow);
        var watch = new Watch(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(watch.said.contains("Забрал свои вещи."), "Not fetched: " + watch.state(h, c));
            h.assertTrue(count(c, Items.ENDER_EYE) == 12 && count(c, Items.BOW) == 1, "Not in the bag: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 60, "He cut it too fine: " + watch.state(h, c));
        });
    }

    /** A flooded passage one wide that ends at the bank the player stands on: his way out onto it must not pull him off the dive. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void theBankBesideTheAirDoesNotPullHimOffTheDive(GameTestHelper h) {
        box(h, 4, 1, 14, 24, 7, 18, Blocks.STONE);
        box(h, 5, 4, 16, 15, 5, 16, Blocks.AIR);
        box(h, 15, 2, 16, 20, 3, 16, Blocks.WATER);
        CompanionEntity c = oleg(h);
        BlockPos bank = h.absolutePos(new BlockPos(9, 4, 16));
        c.teleportTo(bank.getX() + .5, bank.getY(), bank.getZ() + .5);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        owner.teleportTo(bank.getX() - 3.5, bank.getY(), bank.getZ() + .5);
        // Following, as after a death in the game: the player on the bank is where he would climb out to.
        c.setFollowing(true);
        var eyes = drop(h, 18, 3, 16, Items.ENDER_EYE, 12);
        place(h, c, h.absolutePos(new BlockPos(18, 2, 16)), 40, eyes);
        var watch = new Watch(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(watch.said.contains("Забрал свои вещи."), "Not fetched: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 100, "He cut it too fine: " + watch.state(h, c));
        });
    }

    /** Half dead and with nothing to eat he does not dive, and the wait costs no try: healed, he takes what he left. */
    @GameTest(template = "large_search", timeoutTicks = 6000)
    public static void halfDeadHeWaitsWithThePlaceKeptAndDivesOnceHealed(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        c.setHealth(8);
        var eyes = drop(h, 15, 7, 19, Items.ENDER_EYE, 12);
        var spot = place(h, c, h.absolutePos(new BlockPos(15, 5, 19)), 40, eyes);
        var watch = new Watch(h, c);
        boolean[] healed = {false};
        h.runAfterDelay(4500, () -> {
            var kept = CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spot);
            h.assertTrue(kept != null && kept.attempts() == 0, "The wait spent tries: " + kept + ", " + watch.state(h, c));
            h.assertTrue(watch.said.stream().filter(line -> line.contains("ранен")).count() == 1 && watch.said.size() <= 2, "Not said once: " + watch.state(h, c));
            c.setHealth(c.getMaxHealth());
            healed[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(healed[0] && count(c, Items.ENDER_EYE) == 12, "Not fetched once healed: " + watch.state(h, c)));
    }

    /** As far as one breath is allowed to take him, nine blocks of way: there and back with a third of his air still in him. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void atTheLimitHeComesBackWithAThirdOfHisAir(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        var eyes = drop(h, 21, 7, 16, Items.ENDER_EYE, 12);
        place(h, c, h.absolutePos(new BlockPos(21, 5, 16)), 40, eyes);
        var watch = new Watch(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(watch.said.contains("Забрал свои вещи."), "Not fetched: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 100, "He cut it too fine: " + watch.state(h, c));
        });
    }

    /** A blow in the middle of a dive: back to the air first, then down again. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aBlowMidDiveSendsHimBackToTheAirFirst(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        var eyes = drop(h, 21, 7, 16, Items.ENDER_EYE, 12);
        place(h, c, h.absolutePos(new BlockPos(21, 5, 16)), 40, eyes);
        var watch = new Watch(h, c);
        int hole = h.absolutePos(new BlockPos(12, 7, 16)).getX();
        boolean[] struck = {false}, returned = {false};
        h.onEachTick(() -> {
            if (!struck[0] && c.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) && Math.abs(c.getX() - hole) > 3) {
                c.invulnerableTime = 0;
                struck[0] = c.hurt(h.getLevel().damageSources().generic(), 3);
            } else if (struck[0] && !returned[0]) {
                returned[0] = !c.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
                h.assertTrue(returned[0] || count(c, Items.ENDER_EYE) == 0, "Struck, he went on for the things: " + watch.state(h, c));
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(struck[0] && returned[0] && watch.said.contains("Забрал свои вещи."), "Struck " + struck[0] + ", back " + returned[0] + ": " + watch.state(h, c));
            h.assertTrue(watch.air >= 100, "He cut it too fine: " + watch.state(h, c));
        });
    }

    /** The air nearest the stack is a pocket nothing leads to: the next one, the hole he can get to, is taken. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aShutPocketOverTheStackIsPassedOverForTheHole(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        box(h, 15, 8, 19, 15, 8, 19, Blocks.AIR);
        var eyes = drop(h, 16, 6, 19, Items.ENDER_EYE, 12);
        place(h, c, h.absolutePos(new BlockPos(16, 5, 19)), 40, eyes);
        var watch = new Watch(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(watch.said.contains("Забрал свои вещи."), "Not fetched: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 100, "He cut it too fine: " + watch.state(h, c));
        });
    }

    /** A stack that never comes into his bag: three dives, then he says so once, the walk costs its try and does not start over and over. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void afterThreeEmptyDivesHeSaysSoAndSpendsTheTry(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        var eyes = drop(h, 18, 7, 16, Items.ENDER_EYE, 12);
        eyes.setNeverPickUp();
        var spot = place(h, c, h.absolutePos(new BlockPos(18, 5, 16)), 40, eyes);
        var watch = new Watch(h, c);
        h.runAfterDelay(1800, () -> {
            var kept = CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spot);
            h.assertTrue(kept != null && kept.attempts() == 1, "Not one try: " + kept + ", " + watch.state(h, c));
            h.assertTrue(watch.said.stream().filter(line -> line.contains("возвращался пустым")).count() == 1 && watch.said.size() == 2, "Not said once: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 100, "He risked it: " + watch.state(h, c));
            h.succeed();
        });
    }

    /** One stack walled off on dry land, one under water out of any breath: two reasons, and neither alone nor together costs a try. */
    @GameTest(template = "large_search", timeoutTicks = 3600)
    public static void noWayAndTooDeepTogetherCostNoTry(GameTestHelper h) {
        box(h, 4, 1, 11, 41, 9, 21, Blocks.STONE);
        box(h, 5, 2, 12, 14, 5, 20, Blocks.AIR);
        box(h, 12, 2, 15, 14, 4, 17, Blocks.STONE);
        box(h, 13, 2, 16, 13, 3, 16, Blocks.AIR);
        box(h, 25, 2, 12, 40, 5, 20, Blocks.WATER);
        CompanionEntity c = oleg(h);
        BlockPos outside = h.absolutePos(new BlockPos(8, 2, 16));
        c.teleportTo(outside.getX() + .5, outside.getY(), outside.getZ() + .5);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        owner.teleportTo(outside.getX() - 1.5, outside.getY(), outside.getZ() + .5);
        var near = drop(h, 13, 2, 16, Items.ENDER_EYE, 12);
        var far = drop(h, 33, 4, 16, Items.DIAMOND, 5);
        var spot = place(h, c, h.absolutePos(new BlockPos(13, 2, 16)), 40, near, far);
        var watch = new Watch(h, c);
        h.runAfterDelay(3200, () -> {
            var kept = CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spot);
            h.assertTrue(kept != null && kept.attempts() == 0, "Tries spent: " + kept + ", " + watch.state(h, c));
            h.assertTrue(watch.said.size() == 2, "Not said once: " + watch.state(h, c));
            h.succeed();
        });
    }

    /** A shut pocket three blocks wide near the stack is one air, not nine: the hole beyond it is the next one tried. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aWideShutPocketIsPassedOverWhole(GameTestHelper h) {
        cave(h);
        CompanionEntity c = oleg(h);
        box(h, 15, 8, 17, 17, 8, 19, Blocks.AIR);
        // He comes from the roof, not already in the hole: else the air he is at is taken and the pocket never asked about.
        box(h, 9, 9, 15, 12, 10, 17, Blocks.AIR);
        BlockPos roof = h.absolutePos(new BlockPos(9, 9, 16));
        c.teleportTo(roof.getX() + .5, roof.getY(), roof.getZ() + .5);
        var eyes = drop(h, 16, 6, 14, Items.ENDER_EYE, 12);
        place(h, c, h.absolutePos(new BlockPos(16, 5, 14)), 40, eyes);
        var watch = new Watch(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(watch.said.contains("Забрал свои вещи."), "Not fetched: " + watch.state(h, c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air >= 100, "He cut it too fine: " + watch.state(h, c));
        });
    }

    /** A puddle one block deep walled off is no dive: what keeps him from it is the way, and he says so. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void aWalledPuddleIsNoWayNotADive(GameTestHelper h) {
        box(h, 4, 1, 11, 24, 1, 21, Blocks.STONE);
        box(h, 4, 2, 11, 24, 5, 21, Blocks.AIR);
        box(h, 15, 2, 15, 17, 3, 17, Blocks.STONE);
        box(h, 16, 2, 16, 16, 3, 16, Blocks.AIR);
        box(h, 16, 2, 16, 16, 2, 16, Blocks.WATER);
        box(h, 16, 4, 16, 16, 4, 16, Blocks.STONE);
        CompanionEntity c = oleg(h);
        BlockPos outside = h.absolutePos(new BlockPos(11, 2, 16));
        c.teleportTo(outside.getX() + .5, outside.getY(), outside.getZ() + .5);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        owner.teleportTo(outside.getX() - 3.5, outside.getY(), outside.getZ() + .5);
        var eyes = drop(h, 16, 2, 16, Items.ENDER_EYE, 12);
        place(h, c, h.absolutePos(new BlockPos(16, 2, 16)), 40, eyes);
        var watch = new Watch(h, c);
        h.succeedWhen(() -> h.assertTrue(watch.said.contains("К своим вещам отсюда не пройду. Подведи ближе — заберу."), "Said otherwise: " + watch.state(h, c)));
    }
}
