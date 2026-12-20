package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDanger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Fight or not (ticket 44, CompanionDanger): a back-off that does not get him clear of the foes is no way out. Zombies keep pace with him and strike
 * from a block away, and a walk that still makes headway is no stall (run e44on, seed 20261031: he ran seventeen blocks under blows and died without a stroke).
 * Shots from afar are no better: arrows that keep hitting him after the back-off had its chance corner him, too.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerBlowsTests {
    /** After the first blow on him he has this long to strike back, and this long between two strokes while a zombie is within reach of him: the corner stands for as long as it is. */
    private static final int STRIKE_WITHIN = 2 * 20, WEAK_BLOW = 1;
    private static final double FAST_ZOMBIE = .7;
    private static final float HIGH_HEALTH = 2000, UNKILLABLE = 1_000_000;
    private static final int RENEW_CAP = 15 * 20, FIRST_BLOW_WITHIN = 3 * 20;
    private static final double ON_HIM = 2.5;

    /**
     * Three zombies (18 against a stone sword's 16) in the open, with the player far off: a blow that lands on him once he backs off shows the back-off
     * does not take him clear of them, and he strikes back within three seconds of the first one (which may have landed before the back-off began: the next one is the proof).
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 400)
    public static void aBlowOnHimWhileBackingOffFromZombiesThatKeepPaceMakesHimStrikeBack(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        // Faster than he runs: they keep pace, which is the scene (the stock zombie is slower, and he gets clear of it).
        zombies.forEach(zombie -> zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(FAST_ZOMBIE));
        long[] firstBlow = {-1};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died without a stroke: health " + c.getHealth());
            if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) firstBlow[0] = h.getTick();
            if (firstBlow[0] >= 0) h.assertTrue(CompanionDangerTests.hurt(zombies) || h.getTick() - firstBlow[0] <= FIRST_BLOW_WITHIN,
                    "He ran without a stroke for " + (h.getTick() - firstBlow[0]) + " ticks after the first blow: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back");
        });
    }

    /**
     * The same, and he goes on until they are dead, not back to the back-off when the corner's five seconds are out.
     * The blows are one health, so that the fight is his to win and only his choice is in question.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 600)
    public static void aBlowOnHimWhileBackingOffFromZombiesThatKeepPaceMakesHimFightThemToTheEnd(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        zombies.forEach(zombie -> { zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW); zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(FAST_ZOMBIE); });
        long[] firstBlow = {-1}, lastStroke = {-1};
        float[] zombiesHealth = {Float.MAX_VALUE};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died: health " + c.getHealth());
            // With the player far off nothing sets the crowd on his goals as a target (the guard's range is about the owner): given, as the bow test does.
            if (c.getTarget() == null || !c.getTarget().isAlive()) zombies.stream().filter(Zombie::isAlive).findFirst().ifPresent(c::setTarget);
            float left = 0;
            boolean onHim = false;
            for (Zombie zombie : zombies) if (zombie.isAlive()) { left += zombie.getHealth(); onHim |= c.distanceToSqr(zombie) < ON_HIM * ON_HIM; }
            if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) { firstBlow[0] = h.getTick(); lastStroke[0] = h.getTick(); }
            // With the crowd thinned to what he can take he is in no danger, and a pause in the fight is no business of this test.
            double[] scales = CompanionDanger.scales(c);
            if (left < zombiesHealth[0] || !onHim || scales[1] <= scales[0]) lastStroke[0] = h.getTick();
            zombiesHealth[0] = left;
            if (firstBlow[0] >= 0) h.assertTrue(h.getTick() - lastStroke[0] <= STRIKE_WITHIN,
                    "He ran without a stroke for " + (h.getTick() - lastStroke[0]) + " ticks, " + (h.getTick() - firstBlow[0]) + " after the first blow: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing");
            h.assertTrue(zombies.stream().noneMatch(Zombie::isAlive), "The zombies are not all dead");
        });
    }

    /** The path with no blow: a pit too deep to climb out of, zombies in it that stand and never strike. A back-off that goes nowhere with a foe on him is a corner by itself (the stall), and he fights. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void aBackOffThatGoesNowhereIsACornerEvenWhenNoZombieStrikes(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) if (x < 15 || x > 17 || z < 15 || z > 17) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 5, c.getY() + 3, c.getZ());
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.GOALLESS);
        h.succeedWhen(() -> {
            h.assertTrue(c.getHealth() >= c.getMaxHealth(), "A zombie struck him: the scene proves nothing about the stall");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back from the pit");
            h.assertTrue(!CompanionDanger.dangerous(c), "He holds off in the pit");
        });
    }

    /** The control: zombies on him that do not strike, and room to run: he steps back and does not fight, a foe at his side is no corner by itself. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 200)
    public static void zombiesOnHimThatDoNotStrikeAreNoCornerAndHeStepsBack(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.GOALLESS);
        var centre = zombies.get(1).position();
        h.runAfterDelay(60, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "He stopped holding off: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) > 3.5, "He did not step back");
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck the zombies");
            h.succeed();
        });
    }

    /** A blow from before the back-off began says nothing of it: the same zombies, one of them has struck him a moment ago, and the back-off, which is yet to prove itself, goes on. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 200)
    public static void aBlowFromBeforeTheBackOffBeganIsNoCorner(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.GOALLESS);
        var centre = zombies.get(1).position();
        c.hurt(c.damageSources().mobAttack(zombies.get(0)), WEAK_BLOW);
        h.assertTrue(c.getHealth() < c.getMaxHealth(), "The blow did not land: the scene proves nothing");
        h.runAfterDelay(60, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "A blow from before the back-off made him fight: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) > 3.5, "He did not step back");
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck the zombies");
            h.succeed();
        });
    }

    /**
     * A crowd of twice his reserve and more (six zombies, 36 against 16) is no fight to be cornered into by a blow: he goes on backing off and never strikes,
     * as with a warden, whose weight is a boss's and whom he never strikes at all. His health is high so that the blows of the crowd that keeps pace do not end the scene.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 400)
    public static void aBlowFromACrowdHeCannotTakeIsNoCornerAndHeKeepsBackingOff(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HIGH_HEALTH);
        c.setHealth(HIGH_HEALTH);
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 6, 1, CompanionDangerTests.Mode.CHASING);
        zombies.forEach(zombie -> zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW));
        long[] firstBlow = {-1};
        h.onEachTick(() -> {
            if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) firstBlow[0] = h.getTick();
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck the crowd that outweighs him twice: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing");
            h.assertTrue(h.getTick() - firstBlow[0] >= 100, "Too early to tell");
            h.assertTrue(CompanionDanger.dangerous(c), "He is cornered by a blow from a crowd he cannot take: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /**
     * A corner is renewed while a foe is on him, but not for ever: three zombies he cannot kill (a million health) keep at his side, and after the cap
     * (fifteen seconds from the first blow) the corner lapses and he is sent off again.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 800)
    public static void aCornerRenewedByFoesOnHimLapsesAtTheCap(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HIGH_HEALTH);
        c.setHealth(HIGH_HEALTH);
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        zombies.forEach(zombie -> {
            zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(UNKILLABLE);
            zombie.setHealth(UNKILLABLE);
        });
        long[] firstBlow = {-1};
        h.onEachTick(() -> { if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) firstBlow[0] = h.getTick(); });
        h.succeedWhen(() -> {
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing");
            h.assertTrue(h.getTick() - firstBlow[0] >= RENEW_CAP, "Too early to tell");
            h.assertTrue(CompanionDanger.dangerous(c), "He is cornered still, " + (h.getTick() - firstBlow[0]) + " ticks after the first blow: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /** How long between two arrows of the test's skeletons, and how soon after the first he must strike back (the back-off's grace of three seconds, the walk back to the skeletons from where he backed off to). */
    private static final int ARROW_EVERY = 30, STRUCK_WITHIN = 12 * 20, SHOOTS_FROM = 15;
    private static final float ARROW = 1;

    /** A skeleton's arrow on him as the game deals it, from as far as a skeleton shoots (the shooter is the damage source's causing entity); the arrow itself is not put in the world. */
    private static void shoot(GameTestHelper h, net.minecraft.world.entity.LivingEntity target, Skeleton shooter) {
        if (target.distanceToSqr(shooter) > SHOOTS_FROM * SHOOTS_FROM) return;
        target.hurt(h.getLevel().damageSources().arrow(new Arrow(h.getLevel(), shooter, new ItemStack(Items.ARROW), null), shooter), ARROW);
    }

    private static boolean struck(List<Skeleton> skeletons) { return skeletons.stream().anyMatch(skeleton -> skeleton.getHealth() < skeleton.getMaxHealth()); }

    /**
     * Three skeletons (24 against a stone sword's 16: a crowd above his reserve and below twice it) shoot him from six blocks, the player near: he steps back to the spot behind the player (still in their range) at the first arrow, and arrows that keep hitting him after the back-off had its three seconds are a corner, so he goes at them and strikes,
     * not stands at the spot being shot. A foe within three blocks was the only corner, and only a hand's blow counted.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 500)
    public static void arrowsThatKeepHittingHimAfterTheBackOffMakeHimStrikeBack(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var skeletons = CompanionDangerTests.foes(h, c, EntityType.SKELETON, 3, 6);
        long[] firstArrow = {-1};
        h.onEachTick(() -> {
            // With no order nothing sets a target on his goals: given, as the bow test does.
            if (c.getTarget() == null || !c.getTarget().isAlive()) skeletons.stream().filter(Skeleton::isAlive).findFirst().ifPresent(c::setTarget);
            if (h.getTick() % ARROW_EVERY == 5 && !struck(skeletons)) { shoot(h, c, skeletons.get(0)); if (firstArrow[0] < 0) firstArrow[0] = h.getTick(); }
            h.assertTrue(c.isAlive(), "He died standing under arrows: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            if (!struck(skeletons) && firstArrow[0] >= 0 && h.getTick() - firstArrow[0] > STRUCK_WITHIN) {
                h.fail("He did not strike back, " + (h.getTick() - firstArrow[0]) + " ticks after the first arrow: " + java.util.Arrays.toString(CompanionDanger.scales(c)) + ", health " + c.getHealth()
                        + ", holds off " + CompanionDanger.dangerous(c) + ", " + Math.sqrt(c.distanceToSqr(skeletons.get(1))) + " blocks from the skeleton, target " + c.getTarget());
            }
        });
        h.succeedWhen(() -> h.assertTrue(struck(skeletons), "He did not strike back"));
    }

    /** The control: the same arrows, and a crowd twice his reserve (four skeletons, 32 against 16) is no fight to be cornered into by a shot: he goes on backing off and never strikes. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 400)
    public static void arrowsFromACrowdHeCannotTakeAreNoCornerAndHeKeepsBackingOff(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HIGH_HEALTH);
        c.setHealth(HIGH_HEALTH);
        var skeletons = CompanionDangerTests.foes(h, c, EntityType.SKELETON, 4, 6);
        long[] firstArrow = {-1};
        h.onEachTick(() -> {
            if (h.getTick() % ARROW_EVERY == 5) { shoot(h, c, skeletons.get(0)); if (firstArrow[0] < 0) firstArrow[0] = h.getTick(); }
            h.assertTrue(!struck(skeletons), "He struck the crowd that outweighs him twice: " + java.util.Arrays.toString(CompanionDanger.scales(c)) + ", " + Math.sqrt(c.distanceToSqr(skeletons.get(1))) + " blocks from them");
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstArrow[0] >= 0 && h.getTick() - firstArrow[0] >= STRUCK_WITHIN, "Too early to tell");
            h.assertTrue(c.getHealth() < c.getMaxHealth(), "No arrow hit him: the scene proves nothing");
        });
    }

    /**
     * The pit of {@link #aBackOffThatGoesNowhereIsACornerEvenWhenNoZombieStrikes} with a crowd twice his reserve in it (two vindicators, 48 against 16) that stands and never strikes: a back-off
     * that goes nowhere is no corner to fight such a crowd from (the class's rule: no fight to be cornered into), so he does not strike and holds off all the same.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void aBackOffThatGoesNowhereFromACrowdHeCannotTakeIsNoCorner(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) if (x < 15 || x > 17 || z < 15 || z > 17) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 5, c.getY() + 3, c.getZ());
        var vindicators = CompanionDangerTests.foes(h, c, EntityType.VINDICATOR, 2, 1, vindicator -> { vindicator.setNoAi(false); vindicator.goalSelector.removeAllGoals(goal -> true); vindicator.targetSelector.removeAllGoals(goal -> true); });
        h.runAfterDelay(200, () -> {
            h.assertTrue(c.getHealth() >= c.getMaxHealth(), "A vindicator struck him: the scene proves nothing about the stall");
            h.assertTrue(c.getY() < 3, "He is out of the pit: the scene proves nothing about the stall");
            h.assertTrue(vindicators.stream().noneMatch(vindicator -> vindicator.getHealth() < vindicator.getMaxHealth()), "He struck a crowd he cannot take from a stalled back-off");
            h.assertTrue(CompanionDanger.dangerous(c), "He is cornered by a stall against a crowd he cannot take: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }
}
