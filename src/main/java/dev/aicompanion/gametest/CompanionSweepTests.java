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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The sweep of his sword (CompanionSweep), by a player's rules: a blow from the ground also takes 1 + ratio × the weapon's damage from the
 * foes beside its target — the iron sword's sweep is 1 — and spares a sheep there; an axe has no sweep, and neither has a crit.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSweepTests {
    private static final int SIZE = 16, MIDDLE = 8, TICKS = 100, SETTLE = 5;

    private CompanionSweepTests() { }

    /** Three zombies make a crowd, so he strikes from the ground: the one beside the target takes the sweep, the sheep beside it nothing. */
    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void theSwordSweepsTheFoeBesideTheTargetAndSparesTheSheep(GameTestHelper h) {
        CompanionEntity c = armed(h, Items.IRON_SWORD);
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        LivingEntity sheep = dummy(h, EntityType.SHEEP, MIDDLE + 2, MIDDLE - 1);
        dummy(h, EntityType.ZOMBIE, MIDDLE - 2, MIDDLE);
        firstBlow(h, c, target, 6, beside, 1, sheep);
    }

    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void anAxeHasNoSweep(GameTestHelper h) {
        CompanionEntity c = armed(h, Items.IRON_AXE);
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        dummy(h, EntityType.ZOMBIE, MIDDLE - 2, MIDDLE);
        firstBlow(h, c, target, 9, beside, 0, null);
    }

    /** Two zombies: he jumps for a crit (CompanionCrit), and a crit has no sweep. */
    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void aCritHasNoSweep(GameTestHelper h) {
        CompanionEntity c = armed(h, Items.IRON_SWORD);
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        firstBlow(h, c, target, 9, beside, 0, null);
    }

    /** At the first blow on the target: it lost {@code damage}, the zombie beside it {@code swept}, the bystander nothing. */
    private static void firstBlow(GameTestHelper h, CompanionEntity c, Zombie target, float damage, Zombie beside, float swept, LivingEntity bystander) {
        long begun = h.getTick();
        h.onEachTick(() -> {
            if (h.getTick() == begun + SETTLE) c.setTarget(target);
            float taken = target.getMaxHealth() - target.getHealth(), besideTaken = beside.getMaxHealth() - beside.getHealth();
            String trace = " | target took " + taken + ", beside " + besideTaken + (bystander == null ? "" : ", sheep " + (bystander.getMaxHealth() - bystander.getHealth()));
            if (taken > 0) {
                h.assertTrue(Math.abs(taken - damage) < .01, "The target did not take " + damage + trace);
                h.assertTrue(Math.abs(besideTaken - swept) < .01, "The zombie beside it did not take " + swept + trace);
                h.assertTrue(bystander == null || bystander.getHealth() == bystander.getMaxHealth(), "The sheep was struck" + trace);
                h.succeed();
                return;
            }
            h.assertTrue(h.getTick() - begun < TICKS, "No blow on the target" + trace);
        });
    }

    /** A stone floor round him, the weapon in his hand. */
    private static CompanionEntity armed(GameTestHelper h, Item weapon) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), MIDDLE, 1, MIDDLE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
        return c;
    }

    /** A mob that stands still, does not burn and has no armour: what it loses is the blow as dealt. */
    private static <T extends Mob> T dummy(GameTestHelper h, EntityType<T> type, int x, int z) {
        T mob = h.spawn(type, x, 1, z);
        mob.setPersistenceRequired();
        mob.setNoAi(true);
        mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        return mob;
    }
}
