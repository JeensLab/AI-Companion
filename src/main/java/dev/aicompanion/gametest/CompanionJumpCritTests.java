package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * The jump before a blow (CompanionCrit): against one foe on open ground he jumps and strikes in the fall, a player's critical hit — the iron
 * sword's 6 becomes 9; against a crowd of three he stays on his feet and strikes for 6.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionJumpCritTests {
    private static final int SIZE = 16, MIDDLE = 8, TICKS = 100, SETTLE = 5;
    private static final float SWORD = 6, CRIT = 9;

    private CompanionJumpCritTests() { }

    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void aLoneZombieTakesACritFromHisJump(GameTestHelper h) {
        CompanionEntity c = armed(h);
        Zombie zombie = dummy(h, MIDDLE + 2, MIDDLE);
        firstBlow(h, c, zombie, CRIT, "the blow in the fall of his jump");
    }

    /** A zombie that comes at him: the step back between blows (CompanionFootwork) gives way to the jump in time, and the blows are crits. */
    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void aZombieThatComesAtHimTakesCrits(GameTestHelper h) {
        CompanionEntity c = armed(h);
        Zombie zombie = dummy(h, MIDDLE + 3, MIDDLE);
        zombie.setNoAi(false);
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        // Three blows must not kill it: a killing blow takes only what health is left, a crit of 9 counted as less.
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        zombie.setHealth(40);
        // Awake so the step back sees a foe, held still so the coming on is scripted: the crit is judged by the blows alone.
        c.getRandom().setSeed(0);
        zombie.getRandom().setSeed(0);
        long begun = h.getTick();
        float[] last = {zombie.getHealth()};
        List<Float> blows = new ArrayList<>();
        h.onEachTick(() -> {
            if (h.getTick() == begun + SETTLE) { c.setTarget(zombie); zombie.setTarget(c); }
            double dx = c.getX() - zombie.getX(), dz = c.getZ() - zombie.getZ(), gap = Math.hypot(dx, dz);
            if (h.getTick() >= begun + SETTLE && gap > 2.0) zombie.setPos(zombie.getX() + dx / gap * .05, zombie.getY(), zombie.getZ() + dz / gap * .05);
            if (zombie.getHealth() < last[0]) blows.add(last[0] - zombie.getHealth());
            last[0] = zombie.getHealth();
            String trace = " | blows " + blows + ", his health " + c.getHealth();
            if (blows.size() >= 3) {
                h.assertTrue(blows.stream().filter(b -> Math.abs(b - CRIT) < .01).count() >= 2, "Fewer than two of three blows were crits" + trace);
                h.succeed();
                return;
            }
            h.assertTrue(h.getTick() - begun < TICKS, "Three blows were not dealt" + trace);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void aCrowdOfThreeIsStruckFromTheGround(GameTestHelper h) {
        CompanionEntity c = armed(h);
        Zombie zombie = dummy(h, MIDDLE + 2, MIDDLE);
        dummy(h, MIDDLE - 2, MIDDLE);
        dummy(h, MIDDLE, MIDDLE + 2);
        firstBlow(h, c, zombie, SWORD, "a blow from the ground");
    }

    /** The first blow on the zombie takes exactly this much from it, and he never left the ground when it should be dealt from it. */
    private static void firstBlow(GameTestHelper h, CompanionEntity c, Zombie zombie, float damage, String what) {
        long begun = h.getTick();
        List<String> airborne = new ArrayList<>();
        h.onEachTick(() -> {
            if (h.getTick() == begun + SETTLE) c.setTarget(zombie);
            if (h.getTick() > begun + SETTLE && !c.onGround()) airborne.add(String.valueOf(h.getTick() - begun));
            float taken = zombie.getMaxHealth() - zombie.getHealth();
            String trace = " | taken " + taken + ", airborne at " + airborne + ", target " + c.getTarget();
            if (taken > 0) {
                h.assertTrue(Math.abs(taken - damage) < .01, "Expected " + what + " of " + damage + trace);
                h.assertTrue(damage == CRIT || airborne.isEmpty(), "He jumped at a crowd" + trace);
                h.succeed();
                return;
            }
            h.assertTrue(h.getTick() - begun < TICKS, "No blow on the zombie" + trace);
        });
    }

    /** A stone floor round him, the iron sword (6) in his hand. */
    private static CompanionEntity armed(GameTestHelper h) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), MIDDLE, 1, MIDDLE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        return c;
    }

    /** A zombie that stands still, does not burn and has no armour: what it loses is the blow as dealt. */
    private static Zombie dummy(GameTestHelper h, int x, int z) {
        Zombie zombie = h.spawn(EntityType.ZOMBIE, x, 1, z);
        zombie.setPersistenceRequired();
        zombie.setNoAi(true);
        zombie.getAttribute(Attributes.ARMOR).setBaseValue(0);
        zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        return zombie;
    }
}
