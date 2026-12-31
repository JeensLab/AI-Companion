package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Oleg, 30.12: in a fight beside lava he is not knocked into it: a player turns round the foe instead of standing with his back to the lake. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBrinkFightTests {
    private static final int SIZE = 32, MIDDLE = 16, SHORE = MIDDLE - 2, FIGHT_TICKS = 300, SETTLED = 60;

    private CompanionBrinkFightTests() { }

    /** Two husks come at him with a lake of lava two blocks behind him; they are too tough to be cut down at once. */
    @GameTest(template = "empty", timeoutTicks = FIGHT_TICKS + 40)
    public static void twoHusksDoNotKnockHimIntoTheLavaBehindHim(GameTestHelper h) {
        CompanionEntity c = onTheShore(h);
        stay(h, c, List.of(foe(h, EntityType.HUSK, 3, MIDDLE - 1), foe(h, EntityType.HUSK, 3, MIDDLE + 1)));
    }

    /** A husk that stands and takes it: between his blows he goes round it, and the lava is behind him no more. */
    @GameTest(template = "empty", timeoutTicks = FIGHT_TICKS + 40)
    public static void heGoesRoundAHuskWithTheLavaBehindHim(GameTestHelper h) {
        goesRound(h, foe(h, EntityType.HUSK, 2, MIDDLE), 3);
    }

    /** A hoglin tosses him eight blocks: the lava is to be farther behind him than that. */
    @GameTest(template = "empty", timeoutTicks = FIGHT_TICKS + 40)
    public static void heGoesRoundAHoglinWithTheLavaBehindHim(GameTestHelper h) {
        goesRound(h, foe(h, EntityType.HOGLIN, 2, MIDDLE), 8);
    }

    /** Lava spilled over the floor lies level with his feet, with a solid floor under it: going round, his side does not touch it. */
    @GameTest(template = "empty", timeoutTicks = FIGHT_TICKS + 140)
    public static void goingRoundHeDoesNotTouchLavaSpilledOnTheFloor(GameTestHelper h) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            int from = SHORE - 3 - x;
            if (x > 2 && z > 2 && z < SIZE - 3) h.setBlock(new BlockPos(x, 1, z), from >= 0 ? Blocks.LAVA.defaultBlockState() : x <= SHORE
                    ? Blocks.LAVA.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, -from * 2) : Blocks.AIR.defaultBlockState());
        }
        goesRound(h, foe(h, EntityType.HUSK, 2, MIDDLE), 3, companion(h));
    }

    private static void goesRound(GameTestHelper h, Mob foe, int thrown) { goesRound(h, foe, thrown, onTheShore(h)); }

    private static void goesRound(GameTestHelper h, Mob foe, int thrown, CompanionEntity c) {
        foe.setNoAi(true);
        int[] behind = {0};
        h.onEachTick(() -> {
            if (h.getTick() >= FIGHT_TICKS) return;
            c.setTarget(foe);
            h.assertTrue(!c.isInLava(), "He stepped into the lava himself, at tick " + h.getTick());
            if (h.getTick() >= SETTLED && lavaBehind(h, c, foe, thrown)) behind[0]++;
        });
        h.runAtTickTime(FIGHT_TICKS, () -> {
            h.assertTrue(foe.getHealth() < foe.getMaxHealth(), "He did not fight");
            h.assertTrue(behind[0] <= (FIGHT_TICKS - SETTLED) / 10, "The lava was behind him for " + behind[0] + " ticks of " + (FIGHT_TICKS - SETTLED) + ", he is at " + h.relativePos(c.blockPosition()));
            h.succeed();
        });
    }

    private static boolean lavaBehind(GameTestHelper h, CompanionEntity c, Mob foe, int thrown) {
        var away = c.position().subtract(foe.position()).multiply(1, 0, 1).normalize();
        for (double far = 0; far <= thrown; far += .5)
            for (double y = -.5; y <= .5; y++) if (h.getLevel().getFluidState(BlockPos.containing(c.position().add(away.scale(far)).add(0, y, 0))).is(FluidTags.LAVA)) return true;
        return false;
    }

    private static CompanionEntity onTheShore(GameTestHelper h) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) h.setBlock(new BlockPos(x, 0, z), x <= SHORE && x > 2 && z > 2 && z < SIZE - 3 ? Blocks.LAVA : Blocks.STONE);
        return companion(h);
    }

    private static CompanionEntity companion(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), MIDDLE, 1, MIDDLE);
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(c.getX() + 10, c.getY(), c.getZ() - 6);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        // The blows are what matters, not the wounds: he fights the whole while.
        c.addEffect(new MobEffectInstance(MobEffects.REGENERATION, MobEffectInstance.INFINITE_DURATION, 4));
        return c;
    }

    private static <T extends Mob> T foe(GameTestHelper h, EntityType<T> kind, int off, int z) {
        T foe = h.spawn(kind, MIDDLE + off, 1, z);
        foe.setPersistenceRequired();
        foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        foe.setHealth(200);
        return foe;
    }

    private static void stay(GameTestHelper h, CompanionEntity c, List<Mob> foes) {
        int[] blows = {0};
        float[] last = {c.getHealth()};
        double[] from = new double[2];
        h.onEachTick(() -> {
            for (Mob foe : foes) foe.setTarget(c);
            if (c.getHealth() < last[0]) { blows[0]++; from[0] = c.getX(); from[1] = c.getZ(); }
            last[0] = c.getHealth();
            if (h.getTick() < FIGHT_TICKS) {
                h.assertTrue(!c.isInLava() && c.isAlive(), "In the lava at tick " + h.getTick() + " after " + blows[0] + " blows, " + h.relativePos(c.blockPosition()) + ", thrown " + String.format("%.1f", Math.hypot(c.getX() - from[0], c.getZ() - from[1])) + " from " + h.relativePos(BlockPos.containing(from[0], c.getY(), from[1])));
                return;
            }
            h.assertTrue(foes.stream().anyMatch(foe -> foe.getHealth() < foe.getMaxHealth()), "He did not fight");
            h.succeed();
        });
    }
}
