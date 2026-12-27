package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The potion in a live fight (issue 312): the drink gives way to the flight from a blast, and costs him what it costs a player. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDrinkFightTests {
    /** Eight health, a creeper's fuse lit on one side, a zombie on the other: he gets out of the blast, the bottle does not hold him. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aLitFuseComesBeforeTheBottle(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setHealth(8);
        Creeper creeper = h.spawn(EntityType.CREEPER, new BlockPos(18, 1, 16));
        zombie(h, 13).setTarget(c);
        creeper.setTarget(c);
        creeper.ignite();
        h.runAfterDelay(60, () -> {
            h.assertTrue(creeper.isRemoved(), "The creeper has not blown");
            h.assertTrue(c.isAlive(), "He died in the blast");
            h.succeed();
        });
    }

    /** The same with a shield and the creeper two blocks off: it goes up, and the potion is not started. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aLitFuseRaisesTheShieldNotTheBottle(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        c.setHealth(8);
        Creeper creeper = h.spawn(EntityType.CREEPER, new BlockPos(18, 1, 16));
        creeper.setTarget(c);
        creeper.ignite();
        // A foe that is no creeper: the fight that sends him to his potion.
        zombie(h, 13).setTarget(c);
        int[] shielded = {0};
        h.onEachTick(() -> { if (!creeper.isRemoved() && c.isUsingItem() && c.getUseItem().is(Items.SHIELD)) shielded[0]++; });
        h.runAfterDelay(10, () -> h.assertTrue(!CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()),
                "drink_potion", "potion:healing", 1).success(), "A drink on a word in the middle of the flight"));
        h.runAfterDelay(45, () -> {
            h.assertTrue(creeper.isRemoved(), "The creeper has not blown");
            h.assertTrue(shielded[0] >= 15, "The shield was up for " + shielded[0] + " ticks");
            h.assertTrue(c.isAlive() && potions(c) == 1, "Potions " + potions(c) + ", alive " + c.isAlive());
            h.succeed();
        });
    }

    /** «Стоп» in the middle of a drink of his own: he does not reach for it again at once, the zombie still at him. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void afterStopHeDoesNotReachForItAgain(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setHealth(6);
        Zombie zombie = zombie(h, 18);
        zombie.setTarget(c);
        long[] stopped = {-1};
        h.onEachTick(() -> {
            if (!c.isAlive()) return;
            c.setHealth(6);
            zombie.setHealth(20);
            if (stopped[0] < 0 && c.actionItem().is(Items.POTION)) {
                stopped[0] = h.getTick();
                h.assertTrue(CompanionEvents.executeAction(player, "stop", "", 1).success(), "No stop");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] >= 0 && h.getTick() - stopped[0] >= 100, "Waiting after the stop");
            h.assertTrue(potions(c) == 1, "Drunk after «стоп»");
        });
    }

    /** While he drinks by a foe: no blow, no shield, a step back at a player's pace with an item in use (some 0.04 blocks a tick). */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void drinkingHeStepsBackSlowlyAndStrikesNobody(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        c.setHealth(6);
        Zombie zombie = zombie(h, 18);
        // It stands, but is awake: the step back is from a foe with its wits (CompanionFootwork), and no blow of it throws him.
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.setTarget(zombie);
        var from = new net.minecraft.world.phys.Vec3[1];
        int[] ticks = {0};
        float[] health = {0};
        double[] walked = {0}, longest = {0};
        h.onEachTick(() -> {
            if (!c.actionItem().is(Items.POTION)) return;
            if (from[0] != null) {
                double step = c.position().subtract(from[0]).horizontalDistance();
                walked[0] += step;
                longest[0] = Math.max(longest[0], step);
            }
            from[0] = c.position();
            if (ticks[0] == 0) health[0] = zombie.getHealth();
            h.assertTrue(++ticks[0] > 25 || zombie.getHealth() >= health[0], "He struck while drinking, tick " + ticks[0]);
            h.assertTrue(!c.isUsingItem() || ticks[0] < 2, "The shield is up while he drinks");
        });
        h.succeedWhen(() -> {
            h.assertTrue(potions(c) == 0, "Not drunk yet");
            h.assertTrue(ticks[0] >= 20 && walked[0] > .3 && longest[0] < .08, "Walked " + walked[0] + " in " + ticks[0] + " ticks, longest step " + longest[0]);
        });
    }

    /** Evoker fangs come up under him with the bottle at his mouth: it is put away, he steps out of them at full pace, and drinks after. */
    @GameTest(template = "tall_tree", batch = "drink_fangs", timeoutTicks = 300)
    public static void fangsUnderHimComeBeforeTheBottle(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setHealth(6);
        Zombie zombie = zombie(h, 18);
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.setTarget(zombie);
        long[] cast = {-1};
        h.onEachTick(() -> {
            zombie.setHealth(20);
            if (cast[0] >= 0 || !c.actionItem().is(Items.POTION)) return;
            cast[0] = h.getTick();
            // A row across him, as long as the walk from the foe: only a step aside clears it.
            for (int i = -3; i <= 3; i++) h.getLevel().addFreshEntity(new net.minecraft.world.entity.projectile.EvokerFangs(h.getLevel(),
                    c.getX() + i, c.getY(), c.getZ(), 0, 4, null));
        });
        h.succeedWhen(() -> {
            h.assertTrue(cast[0] >= 0 && h.getTick() - cast[0] > 30, "The fangs are not over");
            h.assertTrue(c.isAlive() && c.getHealth() >= 6, "Bitten with the bottle at his mouth: " + c.getHealth());
            h.assertTrue(potions(c) == 0, "Not drunk after the fangs");
        });
    }

    /** One the noon sun does not burn: a burn would read as a blow of his, and set him alight. */
    private static Zombie zombie(GameTestHelper h, int x) {
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(x, 1, 16));
        zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        return zombie;
    }

    private static int potions(CompanionEntity c) {
        int total = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.POTION)) total += c.getItem(slot).getCount();
        return total;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(2, 1, 2));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setFollowing(false);
        c.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
        return c;
    }
}
