package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDragonArrows;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Supplier;

/**
 * His blade at the dragon sitting on the portal (a corner of the arena, its head out of the arena's corner, the arena behind it). The dragon
 * is the game's, with its parts: it sits as long as the test holds it, and bites whoever stands by its head. Each test in a batch of its own,
 * the dragon gone after it (he looks for one 192 blocks round him).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonBladeTests {
    private static final int PORTAL = 4;
    /** Its wings get so far from the portal's middle (17.6 in the live End). */
    private static final double WINGS = 17.6;
    private static final String GOING_IN = "Сел — бью сзади!";

    private CompanionDragonBladeTests() { }

    private static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
    }
    @AfterBatch(batch = "blade_hits") public static void afterHits(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_takeoff") public static void afterTakeoff(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_flames") public static void afterFlames(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_gear") public static void afterGear(ServerLevel level) { clean(level); }

    /** From behind or the side, on its body: its health drops, he is never before its head, never bitten, and says so once. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_hits")
    public static void hesHitsTheSittingDragonFromBehindAndKeepsOutOfItsHeadsReach(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        Supplier<EnderDragonPhase<?>> hold = () -> EnderDragonPhase.SITTING_SCANNING;
        keepSitting(h, dragon, hold);
        h.onEachTick(() -> {
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt, " + c.getHealth() + " of " + c.getMaxHealth() + " at " + c.position() + ", the dragon's head to " + dragon.getYRot());
            if (c.distanceTo(dragon) < 14 && offFront(dragon, c) < 100) h.fail("Before its head: " + offFront(dragon, c) + " degrees off the way it looks, at " + c.position());
        });
        h.succeedWhen(() -> {
            h.assertTrue(dragon.getHealth() <= dragon.getMaxHealth() - 8, "The dragon has " + dragon.getHealth() + "; he is " + c.distanceTo(dragon) + " from it, said " + CompanionEndCrystals.said(c));
            h.assertTrue(CompanionEndCrystals.said(c).equals(java.util.List.of(GOING_IN)), "Said " + CompanionEndCrystals.said(c));
        });
    }

    /** It takes off while he is at it: he lets go at once, goes out of its ring and does not hit it more. */
    @GameTest(template = "tall_tree", timeoutTicks = 1100, batch = "blade_takeoff")
    public static void itTakingOffHeLeavesAtOnce(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        float[] left = {-1};
        h.onEachTick(() -> {
            if (left[0] < 0 && dragon.getHealth() <= dragon.getMaxHealth() - 6) {
                left[0] = dragon.getHealth();
                // Held where it is: the arena is too small for a flight, and what counts is that he is out of its wings' reach.
                dragon.setNoAi(true);
                dragon.getPhaseManager().setPhase(EnderDragonPhase.TAKEOFF);
            }
        });
        h.runAtTickTime(1000, () -> h.assertTrue(left[0] > 0, "SETUP: he never hit it, the dragon has " + dragon.getHealth()));
        h.succeedWhen(() -> {
            h.assertTrue(left[0] > 0, "Not hit yet");
            h.assertTrue(dragon.getHealth() >= left[0] - 3, "Still hitting it after take-off: " + left[0] + " to " + dragon.getHealth());
            h.assertTrue(away(h, c) > WINGS, "Only " + away(h, c) + " blocks from the portal");
            h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt: " + c.getHealth());
        });
    }

    /** Its first two breaths he stays; at the third he is out of its ring, though it sits on. */
    @GameTest(template = "tall_tree", timeoutTicks = 1400, batch = "blade_flames")
    public static void atTheThirdBreathHeLeaves(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        EnderDragonPhase<?>[] phase = {EnderDragonPhase.SITTING_SCANNING};
        keepSitting(h, dragon, () -> phase[0]);
        int[] began = {-1}, nearAfterTwo = {0};
        float[] health = {0};
        h.onEachTick(() -> {
            if (began[0] < 0 && dragon.getHealth() <= dragon.getMaxHealth() - 6) began[0] = (int) h.getTick();
            if (began[0] < 0) return;
            int t = (int) h.getTick() - began[0];
            // A breath is six ticks of the phase, three of them with a pause of twenty between.
            phase[0] = t >= 100 && t < 106 || t >= 130 && t < 136 || t >= 230 ? EnderDragonPhase.SITTING_FLAMING : EnderDragonPhase.SITTING_SCANNING;
            if (t == 200) nearAfterTwo[0] = away(h, c) < WINGS ? 1 : -1;
            if (t == 229) health[0] = dragon.getHealth();
        });
        h.succeedWhen(() -> {
            h.assertTrue(began[0] >= 0 && h.getTick() > began[0] + 300, "Not yet");
            h.assertTrue(nearAfterTwo[0] == 1, "After two breaths he was not at it any more (" + nearAfterTwo[0] + ")");
            h.assertTrue(dragon.getHealth() >= health[0] - 3, "Still hitting it after the third breath began: " + health[0] + " to " + dragon.getHealth());
            h.assertTrue(away(h, c) > WINGS, "Only " + away(h, c) + " blocks from the portal");
        });
    }

    /** No blade, then a blade and too few hearts, then a blade, hearts and the switch off: he stays where he is. Then all is as it should be, and he goes. */
    @GameTest(template = "tall_tree", timeoutTicks = 1300, batch = "blade_gear")
    public static void withoutABladeHealthOrTheSwitchHeKeepsAway(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, false);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        CompanionDragonArrows.setOn(c, true);
        Runnable[] steps = {
                () -> { c.setItem(0, new ItemStack(Items.IRON_SWORD)); c.setHealth(8); },
                () -> { c.setHealth(c.getMaxHealth()); CompanionDragonArrows.setOn(c, false); },
                () -> CompanionDragonArrows.setOn(c, true)};
        for (int i = 0; i < steps.length; i++) {
            int one = i;
            h.runAtTickTime(200 * (i + 1), () -> {
                h.assertTrue(dragon.getHealth() == dragon.getMaxHealth() && away(h, c) > WINGS, "Went in while stage " + one + " was not met: " + away(h, c) + " from the portal, the dragon has " + dragon.getHealth());
                steps[one].run();
            });
        }
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 600 && dragon.getHealth() < dragon.getMaxHealth(), "Not at it with all in order: " + away(h, c) + " from the portal, said " + CompanionEndCrystals.said(c)));
    }

    /** How far round from the way the dragon's head looks the entity is, 0 to 180 degrees. */
    private static double offFront(EnderDragon dragon, CompanionEntity c) {
        double yaw = Math.toRadians(dragon.getYRot());
        double look = Math.atan2(-Math.cos(yaw), Math.sin(yaw)), there = Math.atan2(c.getZ() - dragon.getZ(), c.getX() - dragon.getX());
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(Math.toDegrees(there - look)));
    }

    private static double away(GameTestHelper h, CompanionEntity c) {
        return c.position().subtract(h.absoluteVec(new Vec3(PORTAL + .5, 1, PORTAL + .5))).horizontalDistance();
    }

    /**
     * On the portal, its head toward the arena's corner (-x, -z), the arena behind it. The game's own sitting phase would take off after a
     * hundred ticks with nobody near, so the test starts it over now and then, and holds whatever phase it asks for.
     */
    private static EnderDragon sitting(GameTestHelper h) {
        Vec3 at = h.absoluteVec(new Vec3(PORTAL + .5, 1, PORTAL + .5));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.setFightOrigin(h.absolutePos(new BlockPos(PORTAL, 0, PORTAL)));
        dragon.moveTo(at.x, at.y, at.z, 315, 0);
        dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static void keepSitting(GameTestHelper h, EnderDragon dragon, Supplier<EnderDragonPhase<?>> phase) {
        h.onEachTick(() -> {
            if (dragon.isNoAi()) return;
            EnderDragonPhase<?> want = phase.get();
            if (dragon.getPhaseManager().getCurrentPhase().getPhase() != want) dragon.getPhaseManager().setPhase(want);
            else if (want == EnderDragonPhase.SITTING_SCANNING && h.getTick() % 60 == 0) {
                dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_ATTACKING);
                dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
            }
        });
    }

    /** Bedrock, which the dragon does not break, and air over it. */
    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 48; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
    }

    /** At the arena's far corner, following a player who stands out of the dragon's notice (it looks 20 blocks round) and within the 20 blocks he lets his player go. */
    private static CompanionEntity oleg(GameTestHelper h, boolean sword) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 26, 1, 26);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(25, 1, 6));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        if (sword) c.setItem(0, new ItemStack(Items.IRON_SWORD));
        return c;
    }
}
