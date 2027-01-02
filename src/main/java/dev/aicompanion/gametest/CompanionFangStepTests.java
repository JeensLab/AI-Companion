package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** An evoker's fangs (spawned just as its spell does it): he steps out of the row or the ring and goes on with the fight, never off a ledge. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFangStepTests {
    private static final int CASTS = 4, INTERVAL = 100;

    private CompanionFangStepTests() { }

    /** Four spells as the vanilla evoker casts them at him (a row from afar, rings up close) while he fights it. */
    @GameTest(template = "tall_tree", batch = "fang_step", timeoutTicks = 600)
    public static void heStepsOutOfTheFangsAndGoesOnFighting(GameTestHelper h) {
        floor(h);
        CompanionEntity c = rig(h, 8, 16);
        // No jumps for a crit: a spell that catches him mid-jump cannot be stepped out of, and when one does is chance.
        c.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(0);
        Evoker evoker = evoker(h, c, 20, 16);
        float[] lost = {0}, health = {c.getHealth()};
        int[] rings = {0};
        h.onEachTick(() -> {
            if (c.getHealth() < health[0]) lost[0] += health[0] - c.getHealth();
            c.setHealth(c.getMaxHealth());
            health[0] = c.getHealth();
        });
        for (int i = 0; i < CASTS; i++) h.runAfterDelay(10 + (long) i * INTERVAL, () -> { if (cast(evoker, c)) rings[0]++; });
        h.runAfterDelay(10 + (long) CASTS * INTERVAL, () -> {
            float struck = evoker.getMaxHealth() - evoker.getHealth();
            h.assertTrue(struck >= 60, "The fight did not go on: " + struck + " dealt");
            h.assertTrue(lost[0] == 0, "Bitten too often: " + lost[0] + " lost in " + CASTS + " spells, rings " + rings[0]);
            h.succeed();
        });
    }

    /** A plank one block wide over a drop: a row along it leaves no side to step to, so he takes the bite and does not step off. */
    @GameTest(template = "tall_tree", batch = "fang_step", timeoutTicks = 200)
    public static void onAPlankOverADropHeDoesNotStepOff(GameTestHelper h) {
        aloft(h, 0, false);
    }

    /** A bridge three blocks wide: the side rows are out of the fangs' reach, so he steps onto one and no farther. */
    @GameTest(template = "tall_tree", batch = "fang_step", timeoutTicks = 200)
    public static void onANarrowBridgeHeStepsAsideAndNotOff(GameTestHelper h) {
        aloft(h, 1, true);
    }

    private static void aloft(GameTestHelper h, int side, boolean spared) {
        floor(h);
        for (int x = 2; x <= 29; x++) for (int z = 16 - side; z <= 16 + side; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new Vec3(10.5, 6, 16.5));
        own(h, c);
        Evoker evoker = h.spawn(EntityType.EVOKER, new Vec3(18.5, 6, 16.5));
        evoker.setNoAi(true);
        float[] least = {c.getHealth()};
        h.onEachTick(() -> {
            least[0] = Math.min(least[0], c.getHealth());
            h.assertTrue(c.getY() > h.absolutePos(new BlockPos(0, 5, 0)).getY() + .5, "He stepped off");
        });
        h.runAfterDelay(10, () -> cast(evoker, c));
        h.runAfterDelay(40, () -> {
            h.assertTrue(spared == least[0] >= c.getMaxHealth(), "Health fell to " + least[0]);
            h.succeed();
        });
    }

    /** A village street: rows the whole width of a dirt path, the grass beside it a sixteenth higher. He steps up onto it. */
    @GameTest(template = "tall_tree", batch = "fang_step", timeoutTicks = 200)
    public static void offADirtPathHeStepsUpOntoTheGrass(GameTestHelper h) {
        floor(h);
        for (int x = 2; x <= 29; x++) for (int z = 12; z <= 20; z++) h.setBlock(new BlockPos(x, 1, z), z >= 15 && z <= 17 ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new Vec3(10.5, 1.9375, 16.5));
        own(h, c);
        Evoker evoker = h.spawn(EntityType.EVOKER, new Vec3(24.5, 1.9375, 16.5));
        evoker.setNoAi(true);
        h.runAfterDelay(10, () -> {
            for (int z = -1; z <= 1; z++) for (int l = 0; l < 16; l++)
                evoker.level().addFreshEntity(new EvokerFangs(evoker.level(), evoker.getX() - 1.25 * (l + 1), evoker.getY(), evoker.getZ() + z, Mth.PI, l, evoker));
        });
        h.runAfterDelay(60, () -> {
            h.assertTrue(c.getHealth() >= c.getMaxHealth(), "Bitten on the street: " + c.getHealth());
            h.succeed();
        });
    }

    /** A foe at his side while he waits for the fangs about him: it is struck then, not only when the last one is gone. */
    @GameTest(template = "tall_tree", batch = "fang_step", timeoutTicks = 200)
    public static void whileHeWaitsHeStrikesTheFoeInReach(GameTestHelper h) { foeAtHisSide(h, false); }

    /** The bow out for the evoker far off, the sword in the bag: the foe at his side is struck with the sword, and the bow is in hand again. */
    @GameTest(template = "tall_tree", batch = "fang_step", timeoutTicks = 200)
    public static void withTheBowOutHeStrikesTheFoeInReachWithTheSword(GameTestHelper h) { foeAtHisSide(h, true); }

    private static void foeAtHisSide(GameTestHelper h, boolean bow) {
        floor(h);
        CompanionEntity c = rig(h, 10, 16);
        if (bow) {
            c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            c.setItem(0, new ItemStack(Items.IRON_SWORD));
            c.setItem(1, new ItemStack(Items.ARROW, 64));
            // Neither the hit-back nor the guard turns him on the foe at his side and draws the sword ahead of the blow.
            c.targetSelector.removeAllGoals(goal -> true);
        }
        Evoker evoker = evoker(h, c, 24, 16);
        Vindicator foe = h.spawn(EntityType.VINDICATOR, new Vec3(10.5, 1, 17.8));
        foe.setNoAi(true);
        foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        foe.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(0);
        float[] struck = {0}, atStart = {-1}, before = {foe.getMaxHealth()}, blow = {0};
        boolean[] cast = {false}, bowBack = {false};
        h.onEachTick(() -> {
            if (bow && cast[0]) {
                // The evoker is the far business; the foe beside him has just struck him.
                c.setTarget(evoker);
                c.setLastHurtByMob(foe);
                var source = foe.getLastDamageSource();
                float lost = before[0] - foe.getHealth();
                if (source != null && source.getDirectEntity() == c && lost > blow[0]) {
                    blow[0] = lost;
                    bowBack[0] = c.getMainHandItem().is(Items.BOW);
                }
            }
            before[0] = foe.getHealth();
            if (c.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.isRunning() && g.getGoal().getClass().getSimpleName().equals("StepGoal"))) {
                if (!bow) c.setTarget(foe);
                if (atStart[0] < 0) atStart[0] = foe.getHealth();
                struck[0] = Math.max(struck[0], atStart[0] - foe.getHealth());
            }
        });
        // One fang under him, and one beside that rises late: he steps aside and waits for it.
        h.runAfterDelay(10, () -> {
            atStart[0] = -1;
            struck[0] = 0;
            foe.invulnerableTime = 0;
            foe.setHealth(foe.getMaxHealth());
            before[0] = foe.getHealth();
            cast[0] = true;
            evoker.level().addFreshEntity(new EvokerFangs(evoker.level(), c.getX(), c.getY(), c.getZ(), 0, 6, evoker));
            evoker.level().addFreshEntity(new EvokerFangs(evoker.level(), c.getX() - 1.8, c.getY(), c.getZ(), 0, 30, evoker));
        });
        h.runAfterDelay(45, () -> {
            h.assertTrue(bow || struck[0] > 0, "The foe in reach was not struck while he waited");
            h.assertTrue(!bow || blow[0] >= 5, "No blow of the sword on the foe at his side, the most in one: " + blow[0]);
            h.assertTrue(!bow || bowBack[0], "The bow was not back in his hand after the blow: " + c.getMainHandItem());
            h.succeed();
        });
    }

    /** The vanilla attack spell (Evoker.EvokerAttackSpellGoal) on flat ground; true for the close ring. */
    private static boolean cast(Evoker evoker, CompanionEntity c) {
        float f = (float) Mth.atan2(c.getZ() - evoker.getZ(), c.getX() - evoker.getX());
        if (evoker.distanceToSqr(c) < 9) {
            for (int i = 0; i < 5; i++) fang(evoker, f + i * Mth.PI * .4F, 1.5, 0);
            for (int k = 0; k < 8; k++) fang(evoker, f + k * Mth.PI * 2 / 8 + Mth.PI * 2 / 5, 2.5, 3);
            return true;
        }
        for (int l = 0; l < 16; l++) fang(evoker, f, 1.25 * (l + 1), l);
        return false;
    }

    private static void fang(Evoker evoker, float angle, double radius, int warmup) {
        float yaw = angle;
        evoker.level().addFreshEntity(new EvokerFangs(evoker.level(), evoker.getX() + Mth.cos(angle) * radius, evoker.getY(),
                evoker.getZ() + Mth.sin(angle) * radius, yaw, warmup, evoker));
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
    }

    /** It stands where it is put and lasts the whole test. */
    private static Evoker evoker(GameTestHelper h, CompanionEntity c, int x, int z) {
        Evoker evoker = h.spawn(EntityType.EVOKER, x, 1, z);
        evoker.setNoAi(true);
        evoker.setTarget(c);
        evoker.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        evoker.setHealth(1000);
        evoker.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        return evoker;
    }

    private static CompanionEntity rig(GameTestHelper h, int x, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, 1, z);
        own(h, c);
        return c;
    }

    private static void own(GameTestHelper h, CompanionEntity c) {
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(c.getX() + 8, c.getY(), c.getZ() + 8);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setFollowing(false);
        c.setLifestyle(false, true);
        c.tickCount = 300;
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
    }
}
