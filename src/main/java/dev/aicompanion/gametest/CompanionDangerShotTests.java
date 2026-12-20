package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;

/**
 * Fight or not (ticket 44, CompanionDanger): shots from afar. Arrows that keep hitting him while he backs off show that the back-off does not take him out of the fire:
 * the second hit of a series, a second or more after its first, corners him and he goes at the shooters; the first arrow never does.
 * A crowd twice his gear is no fight to be cornered into, wounded or not. The arrows hit as a skeleton's do (four health), a stone sword and twenty health are the man.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerShotTests {
    /** A skeleton's own pace of shooting, the strength of its arrow, and from how far it shoots; how soon after the arrow that corners him he must have struck. */
    private static final int ARROW_EVERY = 40, STRIKE_WITHIN = 80, SHOOTS_FROM = 15;
    private static final float ARROW = 4;

    /** A skeleton's arrow on him as the game deals it, from as far as a skeleton shoots (the shooter is the damage source's causing entity); the arrow itself is not put in the world. */
    private static void shoot(GameTestHelper h, LivingEntity target, Skeleton shooter) {
        if (target.distanceToSqr(shooter) > SHOOTS_FROM * SHOOTS_FROM) return;
        target.hurt(h.getLevel().damageSources().arrow(new Arrow(h.getLevel(), shooter, new ItemStack(Items.ARROW), null), shooter), ARROW);
    }

    /** Skeletons as they spawn in the world, with a bow in hand: bowless they are no shooters to him (CompanionCombat.shooter) and a wounded man leaves a foe like that to come to him. */
    private static List<Skeleton> skeletons(GameTestHelper h, CompanionEntity c, int n, double dx) {
        return CompanionDangerTests.foes(h, c, EntityType.SKELETON, n, dx, skeleton -> skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW)));
    }

    private static boolean struck(List<Skeleton> skeletons) { return skeletons.stream().anyMatch(skeleton -> skeleton.getHealth() < skeleton.getMaxHealth()); }

    /** With no order and the player near nothing may set a target on his goals: given, in every test alike, as the bow test does. */
    private static void aim(CompanionEntity c, List<? extends net.minecraft.world.entity.Mob> foes) {
        if (c.getTarget() == null || !c.getTarget().isAlive()) foes.stream().filter(net.minecraft.world.entity.Mob::isAlive).findFirst().ifPresent(c::setTarget);
    }

    private static CompanionEntity man(GameTestHelper h) {
        var c = CompanionDangerTests.rig(h, true).companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        return c;
    }

    /**
     * Three skeletons (24 against a stone sword's 16: a crowd above his reserve and below twice it, so with every arrow it comes nearer to «twice» by the wound alone) shoot him, one arrow in forty ticks: the first sets him backing off,
     * the player near; the second, the second since the back-off began, is the corner, and he goes at them and strikes before the arrows that follow kill him. Before it he does not strike. The scene of the wounds that left him standing under fire.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void arrowsThatKeepHittingHimAfterTheBackOffBeganMakeHimStrikeBack(GameTestHelper h) { strikesBackAtTheSecondArrow(h, ARROW_EVERY); }

    /**
     * The same with an arrow in eighty ticks: the back-off ends in the pause (the foes are past nine blocks and the arrow's sixty ticks are over) and starts again with the second arrow, which is a corner all the same:
     * the count of shots is not the back-off's, a back-off that starts again does not begin it anew.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void aBackOffThatStartsAgainAfterAPauseKeepsTheCountOfShots(GameTestHelper h) { strikesBackAtTheSecondArrow(h, 2 * ARROW_EVERY); }

    private static void strikesBackAtTheSecondArrow(GameTestHelper h, int every) {
        var c = man(h);
        var skeletons = skeletons(h, c, 3, 6);
        int[] fired = {0};
        long[] corner = {-1};
        h.onEachTick(() -> {
            aim(c, skeletons);
            String trace = ", " + fired[0] + " arrows, " + Arrays.toString(CompanionDanger.scales(c)) + ", health " + c.getHealth();
            h.assertTrue(c.isAlive(), "He died under arrows without a stroke" + trace);
            if (struck(skeletons)) { h.assertTrue(fired[0] >= 2, "He struck before the second arrow of his back-off" + trace); return; }
            if (corner[0] >= 0) h.assertTrue(h.getTick() - corner[0] <= STRIKE_WITHIN, "He did not strike, " + (h.getTick() - corner[0]) + " ticks after the arrow that corners him" + trace);
            if (h.getTick() % every != 5) return;
            if (fired[0] == 1) h.assertTrue(CompanionDanger.dangerous(c), "He holds no danger: the scene proves nothing" + trace);
            shoot(h, c, skeletons.get(0));
            if (++fired[0] == 2) corner[0] = h.getTick();
        });
        h.succeedWhen(() -> h.assertTrue(struck(skeletons), "He did not strike back"));
    }

    /**
     * The control: the same arrows from six skeletons (48 against 16: three times his gear) are no fight to be cornered into: he goes on backing off, away from them, and never strikes, to four health.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 260)
    public static void arrowsFromACrowdHeCannotTakeAreNoCornerAndHeKeepsBackingOff(GameTestHelper h) {
        var c = man(h);
        var skeletons = skeletons(h, c, 6, 6);
        int[] fired = {0};
        h.onEachTick(() -> {
            aim(c, skeletons);
            String trace = ", " + fired[0] + " arrows, " + Arrays.toString(CompanionDanger.scales(c)) + ", health " + c.getHealth() + ", " + Math.sqrt(c.distanceToSqr(skeletons.get(2))) + " blocks from them";
            h.assertTrue(c.isAlive(), "He died" + trace);
            h.assertTrue(!struck(skeletons), "He struck the crowd that outweighs him three times over" + trace);
            if (h.getTick() % ARROW_EVERY == 5 && fired[0] < 4) { shoot(h, c, skeletons.get(0)); fired[0]++; }
        });
        h.succeedWhen(() -> {
            h.assertTrue(fired[0] == 4 && h.getTick() >= 4 * ARROW_EVERY + 60, "Too early to tell");
            h.assertTrue(c.getHealth() < c.getMaxHealth(), "No arrow hit him: the scene proves nothing");
            h.assertTrue(CompanionDanger.dangerous(c), "He is cornered by a crowd he cannot take: " + Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(Math.sqrt(c.distanceToSqr(skeletons.get(2))) > 8, "He does not back off from the crowd: " + Math.sqrt(c.distanceToSqr(skeletons.get(2))) + " blocks");
        });
    }

    /**
     * An arrow and, thirty ticks after it, a blow the shield takes whole are one hit, not two: the game moves its hurt-by stamp for the blocked blow, and the arrow is still the last damage source, so the two together
     * once made a series of hits and cornered him. The shield is raised by his own defence (CompanionShieldDefense), a wooden sword and the shield are a gear of 19 against three skeletons' 24, and a hit that never landed is no hit.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 200)
    public static void anArrowAndABlowTheShieldTookAreNoSeriesOfHitsAndNoCorner(GameTestHelper h) {
        var c = man(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        var skeletons = skeletons(h, c, 3, 6);
        boolean[] blocked = {false};
        h.onEachTick(() -> {
            aim(c, skeletons);
            String trace = ", " + Arrays.toString(CompanionDanger.scales(c)) + ", health " + c.getHealth() + ", tick " + h.getTick();
            h.assertTrue(c.isAlive(), "He died" + trace);
            h.assertTrue(!struck(skeletons), "He struck the skeletons for an arrow and a blow the shield took" + trace);
            // The arrow lands before his shield is up (it takes five ticks); the blow comes in the window of 20 to 40 ticks after it, once the shield is up, from the skeleton his head is turned to.
            if (h.getTick() == 3) shoot(h, c, skeletons.get(0));
            if (!blocked[0] && h.getTick() >= 3 + 25 && c.isBlocking()) {
                float health = c.getHealth();
                var blow = skeletons.get(1);
                c.setYHeadRot((float) Math.toDegrees(Math.atan2(c.getX() - blow.getX(), blow.getZ() - c.getZ())));
                h.assertTrue(!c.hurt(c.damageSources().mobAttack(blow), 3) && c.getHealth() == health, "The shield did not take the blow: the scene proves nothing" + trace);
                blocked[0] = true;
            }
            h.assertTrue(blocked[0] || h.getTick() < 3 + 40, "The shield never came up in time: the scene proves nothing" + trace);
        });
        h.succeedWhen(() -> {
            h.assertTrue(blocked[0] && h.getTick() >= 3 + 40 + 100, "Too early to tell");
            h.assertTrue(c.getHealth() < c.getMaxHealth(), "No arrow hit him: the scene proves nothing");
            h.assertTrue(CompanionDanger.dangerous(c), "He holds no danger: the scene proves nothing" + Arrays.toString(CompanionDanger.scales(c)));
        });
    }
}
