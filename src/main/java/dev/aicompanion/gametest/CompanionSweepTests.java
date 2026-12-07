package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The sweep of his sword (CompanionSweep), by a player's rules: a blow from the ground also takes 1 + ratio × the weapon's damage from the
 * foes beside its target — the iron sword's sweep is 1 — and spares the rest there; an axe has no sweep, and neither has a crit.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSweepTests {
    private static final int SIZE = 16, MIDDLE = 8, TICKS = 100, SETTLE = 5;

    private CompanionSweepTests() { }

    /**
     * Three zombies make a crowd, so he strikes from the ground: the one beside the target takes the sweep; the sheep, the zombified piglin
     * that is after nobody and the creeper beside it take nothing.
     */
    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void theSwordSweepsTheFoeBesideTheTargetAndSparesTheRest(GameTestHelper h) {
        CompanionEntity c = armed(h, new ItemStack(Items.IRON_SWORD));
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        List<LivingEntity> spared = List.of(dummy(h, EntityType.SHEEP, MIDDLE + 2, MIDDLE - 1), dummy(h, EntityType.ZOMBIFIED_PIGLIN, MIDDLE + 1, MIDDLE + 1),
                dummy(h, EntityType.CREEPER, MIDDLE + 1, MIDDLE - 1));
        dummy(h, EntityType.ZOMBIE, MIDDLE - 2, MIDDLE);
        firstBlow(h, c, target, 6, beside, 1, spared);
    }

    /** «Олег бьёт мечом с размахом» off: the same crowd, and the zombie beside the target takes nothing. */
    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void switchedOffTheSwordStrikesTheTargetAlone(GameTestHelper h) {
        CompanionEntity c = armed(h, new ItemStack(Items.IRON_SWORD));
        c.setSwordSweep(false);
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        dummy(h, EntityType.ZOMBIE, MIDDLE - 2, MIDDLE);
        firstBlow(h, c, target, 6, beside, 0, List.of());
    }

    /** Sweeping Edge I on his sword: the sweep is 1 + 0.5 × 6 = 4, as a player's. */
    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void sweepingEdgeAddsToTheSweep(GameTestHelper h) {
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SWEEPING_EDGE), 1);
        CompanionEntity c = armed(h, sword);
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        dummy(h, EntityType.ZOMBIE, MIDDLE - 2, MIDDLE);
        firstBlow(h, c, target, 6, beside, 4, List.of());
    }

    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void anAxeHasNoSweep(GameTestHelper h) {
        CompanionEntity c = armed(h, new ItemStack(Items.IRON_AXE));
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        dummy(h, EntityType.ZOMBIE, MIDDLE - 2, MIDDLE);
        firstBlow(h, c, target, 9, beside, 0, List.of());
    }

    /** Two zombies: he jumps for a crit (CompanionCrit), and a crit has no sweep. */
    @GameTest(template = "empty", timeoutTicks = TICKS + 20)
    public static void aCritHasNoSweep(GameTestHelper h) {
        CompanionEntity c = armed(h, new ItemStack(Items.IRON_SWORD));
        Zombie target = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE);
        Zombie beside = dummy(h, EntityType.ZOMBIE, MIDDLE + 2, MIDDLE + 1);
        firstBlow(h, c, target, 9, beside, 0, List.of());
    }

    /** At the first blow on the target: it lost {@code damage}, the zombie beside it {@code swept}, the bystanders nothing. */
    private static void firstBlow(GameTestHelper h, CompanionEntity c, Zombie target, float damage, Zombie beside, float swept, List<LivingEntity> spared) {
        long begun = h.getTick();
        h.onEachTick(() -> {
            if (h.getTick() == begun + SETTLE) c.setTarget(target);
            float taken = target.getMaxHealth() - target.getHealth(), besideTaken = beside.getMaxHealth() - beside.getHealth();
            String trace = " | target took " + taken + ", beside " + besideTaken + ", spared " + spared.stream().map(m -> m.getType().toShortString() + " " + m.getHealth() + "/" + m.getMaxHealth()).toList();
            if (taken > 0) {
                h.assertTrue(Math.abs(taken - damage) < .01, "The target did not take " + damage + trace);
                h.assertTrue(Math.abs(besideTaken - swept) < .01, "The zombie beside it did not take " + swept + trace);
                h.assertTrue(spared.stream().allMatch(m -> m.getHealth() == m.getMaxHealth()), "A bystander was struck" + trace);
                h.succeed();
                return;
            }
            h.assertTrue(h.getTick() - begun < TICKS, "No blow on the target" + trace);
        });
    }

    /** A stone floor round him, the weapon in his hand. */
    private static CompanionEntity armed(GameTestHelper h, ItemStack weapon) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), MIDDLE, 1, MIDDLE);
        c.setItemSlot(EquipmentSlot.MAINHAND, weapon);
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
