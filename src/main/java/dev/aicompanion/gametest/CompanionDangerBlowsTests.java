package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDanger;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fight or not (ticket 44, CompanionDanger): a back-off that does not get him clear of the foes is no way out. Zombies keep pace with him and strike
 * from a block away, and a walk that still makes headway is no stall (run e44on, seed 20261031: he ran seventeen blocks under blows and died without a stroke).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerBlowsTests {
    /** After the first blow on him he has this long to strike back, and this long between two strokes while a zombie is within reach of him: the corner stands for as long as it is. */
    private static final int STRIKE_WITHIN = 2 * 20, WEAK_BLOW = 1;
    private static final double ON_HIM = 2.5;

    /**
     * Three zombies (18 against a stone sword's 16) in the open, with the player far off: the first blow that lands on him while he backs off shows the back-off
     * does not take him clear of them, and he strikes back within two seconds.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 400)
    public static void aBlowOnHimWhileBackingOffFromZombiesThatKeepPaceMakesHimStrikeBack(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        long[] firstBlow = {-1};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died without a stroke: health " + c.getHealth());
            if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) firstBlow[0] = h.getTick();
            if (firstBlow[0] >= 0) h.assertTrue(CompanionDangerTests.hurt(zombies) || h.getTick() - firstBlow[0] <= STRIKE_WITHIN,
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
        zombies.forEach(zombie -> zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW));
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
}
