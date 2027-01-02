package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDragonArrows;
import dev.aicompanion.entity.CompanionDragonBlade;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * His blade at the dragon sitting on the portal, on the real podium (EndPodiumFeature: the bedrock pillar four high, the dragon sitting on top
 * of it, its head out over the ground). The dragon is the game's, with its parts, its bite, its wings and its breath; it sits as long as the
 * test holds it. Each test in a batch of its own, the dragon gone after it (he looks for one 192 blocks round him).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonBladeTests {
    /** The podium's middle in the arena and the floor's top; its head looks toward the arena's far corner (+x, +z). */
    static final int PORTAL = 20, FLOOR = 1;
    /** Its wings get so far from the portal's middle (17.6 in the live End). */
    private static final double WINGS = 17.6;
    private static final String GOING_IN = "Сел — бью сбоку!";

    private CompanionDragonBladeTests() { }

    static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
    }
    @AfterBatch(batch = "blade_both") public static void afterBoth(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_sword_only") public static void afterSwordOnly(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_arrows_only") public static void afterArrowsOnly(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_neither") public static void afterNeither(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_hits") public static void afterHits(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_step") public static void afterStep(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_wall") public static void afterWall(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_askew") public static void afterAskew(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_behind") public static void afterBehind(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_shut") public static void afterShut(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_takeoff") public static void afterTakeoff(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_flames") public static void afterFlames(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_gear") public static void afterGear(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_turns") public static void afterTurns(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_spare") public static void afterSpare(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_stay") public static void afterStay(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_stay_in") public static void afterStayIn(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_far") public static void afterFar(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_gone") public static void afterGone(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_cloud") public static void afterCloud(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_landings") public static void afterLandings(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_landings_near") public static void afterLandingsNear(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_landings_short") public static void afterLandingsShort(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_across") public static void afterAcross(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_side") public static void afterSide(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_last_near") public static void afterLastNear(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_last_past") public static void afterLastPast(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_last_dead") public static void afterLastDead(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_last_creative") public static void afterLastCreative(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blade_last_nether") public static void afterLastNether(ServerLevel level) { clean(level); }

    /**
     * On the ground beside it: its health drops, he is never in reach of its bite, never hurt, and says so once. One blow of an iron sword (6)
     * takes off what the part it reaches is to take (EnderDragon.hurt): 6 at the head, 2.5 at the neck or the body; and the count of what it took
     * sitting goes up by the same.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_hits")
    public static void heHitsTheSittingDragonFromTheSideForWhatThePartTakes(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        float[] was = {dragon.getHealth(), dragon.sittingDamageReceived};
        h.onEachTick(() -> {
            float drop = was[0] - dragon.getHealth();
            if (drop > 0 && Math.abs(drop - 6) > .01 && Math.abs(drop - 2.5) > .01) h.fail("A blow took off " + drop + ": neither the head's 6 nor another part's 2.5, at tick " + h.getTick());
            if (drop > 0 && Math.abs(dragon.sittingDamageReceived - was[1] - drop) > .01) h.fail("The count went from " + was[1] + " to " + dragon.sittingDamageReceived + " for a blow of " + drop);
            was[0] = dragon.getHealth();
            was[1] = dragon.sittingDamageReceived;
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at tick " + h.getTick() + ", " + c.getHealth() + " of " + c.getMaxHealth() + " at " + c.position() + ", the dragon's head at " + dragon.head.position());
            bitten(h, dragon, c);
        });
        h.succeedWhen(() -> {
            h.assertTrue(dragon.getHealth() <= dragon.getMaxHealth() - 12, "The dragon has " + dragon.getHealth() + "; he is " + c.distanceTo(dragon) + " from it, said " + CompanionEndCrystals.said(c));
            h.assertTrue(CompanionEndCrystals.said(c).equals(java.util.List.of(GOING_IN)), "Said " + CompanionEndCrystals.said(c));
        });
    }

    /** Live, 01.01: the End's ground is uneven, he stood against a step one block high till the dragon left, three landings on end. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_step")
    public static void aStepInTheGroundDoesNotKeepHimFromIt(GameTestHelper h) {
        arena(h);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            double away = Math.hypot(x - PORTAL, z - PORTAL);
            if (away >= 11 && away < 13) h.setBlock(new BlockPos(x, FLOOR, z), Blocks.END_STONE);
        }
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        h.onEachTick(() -> bitten(h, dragon, c));
        h.succeedWhen(() -> h.assertTrue(dragon.getHealth() <= dragon.getMaxHealth() - 12, "The dragon has " + dragon.getHealth() + "; he is " + away(h, c) + " from the portal at " + h.relativeVec(c.position())));
    }

    /**
     * A player's wall across the straight way to its head, which looks west here: he goes round its end by the circle, not into it. Open
     * ground and a step one block high he walks as before (the tests above).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "blade_wall")
    public static void aWallOnTheStraightWayHeGoesRoundIt(GameTestHelper h) {
        arena(h);
        for (int x = 9; x < 20; x++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, 13), Blocks.OBSIDIAN);
        CompanionEntity c = oleg(h, true);
        Vec3 start = h.absoluteVec(new Vec3(8.5, FLOOR, 9.5));
        c.moveTo(start.x, start.y, start.z);
        EnderDragon dragon = sitting(h);
        dragon.moveTo(dragon.getX(), dragon.getY(), dragon.getZ(), -90, 0);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        h.onEachTick(() -> bitten(h, dragon, c));
        h.succeedWhen(() -> h.assertTrue(dragon.getHealth() <= dragon.getMaxHealth() - 6, "The dragon has " + dragon.getHealth() + "; he is " + away(h, c) + " from the portal at " + h.relativeVec(c.position())));
    }

    /** It sits askew to the blocks, the ground a block over the portal's: no cell's middle by its head is out of the bite, the wings and the lane, but a place off the middle is. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_askew")
    public static void askewToTheBlocksHeFindsAPlaceOffTheMiddleOfACell(GameTestHelper h) {
        arena(h);
        raise(h);
        CompanionEntity c = oleg(h, true);
        c.moveTo(c.getX(), c.getY() + 1, c.getZ());
        EnderDragon dragon = sitting(h);
        dragon.moveTo(dragon.getX(), dragon.getY(), dragon.getZ(), 138, 0);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        unhurt(h, dragon, c);
        h.succeedWhen(() -> h.assertTrue(dragon.getHealth() <= dragon.getMaxHealth() - 12, "The dragon has " + dragon.getHealth() + "; he is " + away(h, c) + " from the portal at " + h.relativeVec(c.position())));
    }

    /**
     * Live, 01.01: it lands with its head away from him and sits by the game's own times (some three seconds between the breaths, ten a breath).
     * The way round its wings is longer than the three seconds: he walks it while it breathes, and waits by its head, not where the breath found him.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1000, batch = "blade_behind")
    public static void behindItAsItLandsHeComesRoundWhileItBreathes(GameTestHelper h) {
        arena(h);
        raise(h);
        CompanionEntity c = oleg(h, true);
        Vec3 behind = h.absoluteVec(new Vec3(PORTAL + .5, FLOOR + 1, 1.5));
        c.moveTo(behind.x, behind.y, behind.z);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> {
            long t = h.getTick() % 265;
            return t < 25 ? EnderDragonPhase.SITTING_SCANNING : t < 65 ? EnderDragonPhase.SITTING_ATTACKING : EnderDragonPhase.SITTING_FLAMING;
        });
        unhurt(h, dragon, c);
        // The third breath began at 595: the landing is over for him.
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 760, "Not yet");
            h.assertTrue(dragon.getHealth() <= dragon.getMaxHealth() - 12, "The dragon has " + dragon.getHealth() + " after the third breath; he is " + away(h, c) + " from the portal at " + h.relativeVec(c.position()));
        });
    }

    /** Both ways round it are shut by clouds that lie, and it breathes: he stays where he is safe, and does not go straight under its wings. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "blade_shut")
    public static void bothWaysRoundShutHeWaitsOutTheBreathWhereHeIs(GameTestHelper h) {
        arena(h);
        raise(h);
        CompanionEntity c = oleg(h, true);
        Vec3 behind = h.absoluteVec(new Vec3(20.5, FLOOR + 1, 1.5));
        c.moveTo(behind.x, behind.y, behind.z);
        EnderDragon dragon = sitting(h);
        for (double x : new double[]{9, 31}) {
            Vec3 at = h.absoluteVec(new Vec3(x, FLOOR + 1, 9));
            AreaEffectCloud cloud = new AreaEffectCloud(h.getLevel(), at.x, at.y, at.z);
            cloud.setParticle(ParticleTypes.DRAGON_BREATH);
            cloud.setRadius(4);
            cloud.setDuration(600);
            cloud.setRadiusPerTick(3F / 600);
            cloud.addEffect(new MobEffectInstance(MobEffects.HARM, 1, 1));
            h.getLevel().addFreshEntity(cloud);
        }
        keepSitting(h, dragon, () -> h.getTick() % 265 < 200 ? EnderDragonPhase.SITTING_FLAMING : h.getTick() % 265 < 225 ? EnderDragonPhase.SITTING_SCANNING : EnderDragonPhase.SITTING_ATTACKING);
        unhurt(h, dragon, c);
        h.runAtTickTime(200, h::succeed);
    }

    private static void unhurt(GameTestHelper h, EnderDragon dragon, CompanionEntity c) {
        h.onEachTick(() -> {
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at tick " + h.getTick() + " at " + h.relativeVec(c.position()));
            bitten(h, dragon, c);
        });
    }

    /** The ground about the podium a block higher than it stands on, as in the live End. */
    private static void raise(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) if (Math.hypot(x - PORTAL, z - PORTAL) >= 4.5) h.setBlock(new BlockPos(x, FLOOR, z), Blocks.END_STONE);
    }

    /** It takes off while he is at it, really (its wings, its head, its flight): he is out of it, unhurt, and hits it no more while it goes. */
    @GameTest(template = "tall_tree", timeoutTicks = 1100, batch = "blade_takeoff")
    public static void itTakingOffHeLeavesUnhurt(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        boolean[] off = {false};
        keepSitting(h, dragon, () -> off[0] ? null : EnderDragonPhase.SITTING_SCANNING);
        float[] left = {-1};
        int[] began = {-1};
        h.onEachTick(() -> {
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at " + c.position() + ", the dragon at " + dragon.position() + " in " + dragon.getPhaseManager().getCurrentPhase().getPhase());
            if (left[0] < 0 && dragon.getHealth() <= dragon.getMaxHealth() - 12) {
                left[0] = dragon.getHealth();
                off[0] = true;
                began[0] = (int) h.getTick();
                dragon.getPhaseManager().setPhase(EnderDragonPhase.TAKEOFF);
            }
            // A second on, it is no longer sitting, and he is no longer hitting it.
            if (began[0] >= 0 && h.getTick() == began[0] + 60) {
                if (dragon.getPhaseManager().getCurrentPhase().isSitting()) h.fail("Still sitting a second after take-off began");
                if (dragon.getHealth() < left[0] - 8) h.fail("Still hitting it after take-off: " + left[0] + " to " + dragon.getHealth());
            }
        });
        h.runAtTickTime(1000, () -> h.assertTrue(left[0] > 0, "SETUP: he never hit it, the dragon has " + dragon.getHealth()));
        h.succeedWhen(() -> h.assertTrue(began[0] >= 0 && h.getTick() > began[0] + 120, "Not yet"));
    }

    /** A breath: he is out at once and unhurt; it over, he is back at it; at the third he stays out. */
    @GameTest(template = "tall_tree", timeoutTicks = 2200, batch = "blade_flames")
    public static void atEachBreathHeStepsOutAndAtTheThirdHeStays(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        EnderDragonPhase<?>[] phase = {EnderDragonPhase.SITTING_SCANNING};
        keepSitting(h, dragon, () -> phase[0]);
        int[] began = {-1};
        float[] health = new float[4];
        // How near the first breath's edge he gets while it burns, once he has had time to walk to his place: not into the breath's own margin (2), which would walk him out of it.
        double[] edge = {1000};
        h.onEachTick(() -> {
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at tick " + h.getTick() + ", " + c.getHealth() + " at " + c.position() + ", the dragon in " + dragon.getPhaseManager().getCurrentPhase().getPhase());
            if (began[0] < 0 && dragon.getHealth() <= dragon.getMaxHealth() - 6) began[0] = (int) h.getTick();
            if (began[0] < 0) return;
            int t = (int) h.getTick() - began[0];
            if (t >= 60 && t < 90) edge[0] = Math.min(edge[0], breathEdge(h, c));
            // Breaths of 70 ticks (the cloud comes at ten, and goes with the breath), 250 ticks between.
            phase[0] = t >= 20 && t < 90 || t >= 340 && t < 410 || t >= 660 ? EnderDragonPhase.SITTING_FLAMING : EnderDragonPhase.SITTING_SCANNING;
            if (t == 90) health[0] = dragon.getHealth();
            if (t == 330) health[1] = dragon.getHealth();
            if (t == 662) health[2] = dragon.getHealth();
            if (t == 760) health[3] = dragon.getHealth();
        });
        h.succeedWhen(() -> {
            h.assertTrue(began[0] >= 0 && h.getTick() > began[0] + 1000, "Not yet");
            h.assertTrue(health[1] <= health[0] - 5, "Not back at it after the first breath: " + health[0] + " to " + health[1]);
            h.assertTrue(health[3] >= health[2] - 3, "Still at it after the third breath began: " + health[2] + " to " + health[3]);
            h.assertTrue(dragon.getHealth() >= health[3] - 1, "Hit it again after the third breath: " + health[3] + " to " + dragon.getHealth());
            h.assertTrue(away(h, c) >= 18, "Not walked out after the third breath: " + away(h, c) + " from the portal");
            h.assertTrue(edge[0] >= 2, "Waited " + edge[0] + " from the first breath's edge");
        });
    }

    /** No blade, then a blade and too few hearts, then a blade, hearts and the sword's switch off: he stays where he is. Then all is as it should be, and he goes. */
    @GameTest(template = "tall_tree", timeoutTicks = 1300, batch = "blade_gear")
    public static void withoutABladeHealthOrTheSwitchHeKeepsAway(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, false);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        Runnable[] steps = {
                () -> { c.setItem(0, new ItemStack(Items.IRON_SWORD)); c.setHealth(8); },
                () -> { c.setHealth(c.getMaxHealth()); CompanionDragonBlade.setOn(c, false); },
                () -> CompanionDragonBlade.setOn(c, true)};
        for (int i = 0; i < steps.length; i++) {
            int one = i;
            h.runAtTickTime(200 * (i + 1), () -> {
                h.assertTrue(dragon.getHealth() == dragon.getMaxHealth() && away(h, c) > 12, "Went in while stage " + one + " was not met: " + away(h, c) + " from the portal, the dragon has " + dragon.getHealth());
                steps[one].run();
            });
        }
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 600 && dragon.getHealth() < dragon.getMaxHealth(), "Not at it with all in order: " + away(h, c) + " from the portal, said " + CompanionEndCrystals.said(c)));
    }

    /** Another player is by the dragon, on the side away from him; once he is at it, that player goes to his side: it turns his way (scanning, the game's own), and he takes no bite and no wing. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, batch = "blade_turns")
    public static void theDragonTurningHisWayHeTakesNoBiteNorWing(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        ServerPlayer bait = h.makeMockServerPlayerInLevel();
        bait.setGameMode(GameType.SURVIVAL);
        bait.teleportTo(h.absoluteVec(new Vec3(PORTAL + 10.5, FLOOR, PORTAL + .5)).x, h.absoluteVec(new Vec3(0, FLOOR, 0)).y, h.absoluteVec(new Vec3(0, 0, PORTAL + .5)).z);
        int[] moved = {-1};
        double[] turned = {0};
        h.onEachTick(() -> {
            if (moved[0] < 0 && dragon.getHealth() < dragon.getMaxHealth() - 6) {
                moved[0] = (int) h.getTick();
                bait.teleportTo(h.absoluteVec(new Vec3(PORTAL - 10.5, FLOOR, PORTAL + .5)).x, h.absoluteVec(new Vec3(0, FLOOR, 0)).y, h.absoluteVec(new Vec3(0, 0, PORTAL + .5)).z);
            }
            if (moved[0] >= 0) turned[0] = Math.max(turned[0], Math.abs(Mth.wrapDegrees(dragon.getYRot() - 90)));
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at " + c.position() + ", the dragon facing " + dragon.getYRot() + " (head at " + dragon.head.position() + ")");
            bitten(h, dragon, c);
        });
        h.runAtTickTime(1200, () -> h.assertTrue(moved[0] >= 0, "SETUP: he never hit it, the dragon has " + dragon.getHealth()));
        h.succeedWhen(() -> h.assertTrue(moved[0] >= 0 && h.getTick() > moved[0] + 200 && turned[0] > 40, "Not yet: it turned " + turned[0] + " degrees his way"));
    }

    /**
     * The quarter of its health is 50, and a netherite axe (10) takes off 10 at the head, 3.5 at any other part. At 41.5 a blow at the head
     * would send it off, one at the neck would not: what he deals is counted of the part he reaches, and the count never passes 49 (a block
     * of spare), at 41.5 or at 30, however many blows he deals.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 700, batch = "blade_spare")
    public static void aBlowThatWouldSendItOffHeDoesNotDeal(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, false);
        c.setItem(0, new ItemStack(Items.NETHERITE_AXE));
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        dragon.sittingDamageReceived = 41.5F;
        float[] was = {41.5F, dragon.getHealth()};
        float[] dealt = {0};
        h.onEachTick(() -> {
            if (h.getTick() == 300) { dragon.sittingDamageReceived = 30; was[0] = 30; }
            if (dragon.sittingDamageReceived > 49.01F || dragon.sittingDamageReceived < was[0] - .01F) h.fail("The count went from " + was[0] + " to " + dragon.sittingDamageReceived + " at tick " + h.getTick() + ": it was sent off");
            float drop = was[1] - dragon.getHealth();
            if (drop > 0 && Math.abs(drop - 10) > .01 && Math.abs(drop - 3.5) > .01) h.fail("A blow took off " + drop + ": neither the head's 10 nor another part's 3.5");
            if (h.getTick() > 300) dealt[0] += Math.max(0, drop);
            was[0] = dragon.sittingDamageReceived;
            was[1] = dragon.getHealth();
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 600, "Not yet");
            h.assertTrue(dealt[0] >= 3.4F, "From 30 he was to deal a blow: it has " + dragon.getHealth() + " of " + dragon.getMaxHealth());
        });
    }

    /**
     * Three landings in a row, the player away. At the first he deals up to the quarter and holds back. The game keeps that count, with no
     * room in it for a blow of his at the second: he strikes all the same, it takes off as at any player's blow, and the count starts anew. At
     * the third he deals up to the quarter again, and holds back.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2800, batch = "blade_landings")
    public static void atEachLandingHeHitsItAgain(GameTestHelper h) { landings(h, false, 0); }

    /**
     * The same with the player by the portal: a blow that only sends it off is not the last one, he strikes it all the same and does not
     * call on the player to finish a dragon that has most of its health.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2800, batch = "blade_landings_near")
    public static void atAFullLandingWithThePlayerByHeStrikesToo(GameTestHelper h) { landings(h, true, 0); }

    /**
     * Live, 02.01: the count was left at 46, with room for a blow at the neck (2.75) and none for one at the head (7), where he stood at it:
     * «enough» at every landing for the rest of the fight. Here the second landing begins at 45, room for the neck (2.5) and none for the head (6),
     * where he reaches the head.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2800, batch = "blade_landings_short")
    public static void withRoomForTheNeckOnlyHeStillStrikesAtTheHead(GameTestHelper h) { landings(h, false, 45); }

    /** Three landings; with {@code left} over 0 the first is not played: the second begins with the count at that. */
    private static void landings(GameTestHelper h, boolean near, float left) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        owner(h, c, near ? 10 : 22);
        EnderDragon dragon = sitting(h);
        Vec3 seat = dragon.position();
        // Where he stood at it as the count filled: he starts the next landings there.
        Vec3[] stood = {null};
        // The landing, the tick it left the seat at (-1: it sits) and the tick the count filled at (-1: it has not).
        int[] landing = {1}, off = {-1}, full = {-1};
        boolean[] done = {false};
        float[] from = {dragon.getHealth()};
        if (left > 0) {
            // The first landing is taken as over: off its seat, with the count left so (the game changes it only while it sits). He starts with its head in reach.
            dragon.sittingDamageReceived = left;
            dragon.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
            dragon.moveTo(seat.x, seat.y + 30, seat.z, 180, 0);
            stood[0] = seat.add(-3, -4, 7);
            off[0] = 0;
        }
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at tick " + t + ", landing " + landing[0] + ", at " + c.position() + ", the dragon at " + dragon.position());
            if (off[0] < 0 && !dragon.getPhaseManager().getCurrentPhase().isSitting()) {
                if (landing[0] != 2) h.fail("His blow sent it off at landing " + landing[0] + ", tick " + t + ": it has " + dragon.getHealth() + ", was " + from[0]);
                // Sent off by his blow, not by itself: health taken off, and the count started anew.
                if (dragon.getHealth() >= from[0] || dragon.sittingDamageReceived != 0) h.fail("Left the seat at landing 2 not by his blow: it has " + dragon.getHealth() + ", was " + from[0] + ", the count " + dragon.sittingDamageReceived);
                off[0] = t;
            } else if (off[0] < 0) {
                // The game's own scanning would take off after a hundred ticks with nobody near (keepSitting).
                if (t % 60 == 0) {
                    dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_ATTACKING);
                    dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
                }
                // Full: no room for another blow at the head (6); at the neck he deals on up to 47.5.
                if (landing[0] != 2 && dragon.sittingDamageReceived > 43F) {
                    if (full[0] < 0) {
                        full[0] = t;
                        stood[0] = c.position();
                    }
                    else if (t > full[0] + 100 && landing[0] == 3) done[0] = true;
                    else if (t > full[0] + 100) {
                        off[0] = t;
                        dragon.getPhaseManager().setPhase(EnderDragonPhase.TAKEOFF);
                    }
                }
            } else if (t == off[0] + 100) {
                // Up out of the way, and down on its seat again a while later.
                dragon.moveTo(seat.x, seat.y + 30, seat.z, 180, 0);
                dragon.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
            } else if (t == off[0] + 200) {
                // Back to his place: the take-off may leave him off the arena, and the walk back is not what is looked at.
                c.getNavigation().stop();
                c.moveTo(stood[0].x, stood[0].y, stood[0].z);
                dragon.moveTo(seat.x, seat.y, seat.z, 180, 0);
                // The turn rate of its flight here is noise (it hovered in place); he reads it as the head turning.
                dragon.yRotA = 0;
                dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
                landing[0]++;
                off[0] = full[0] = -1;
                from[0] = dragon.getHealth();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(done[0], "Landing " + landing[0] + ": the dragon has " + dragon.getHealth() + " (" + from[0] + " as it sat down), the count " + dragon.sittingDamageReceived + ", " + away(h, c) + " from the portal");
            h.assertTrue(CompanionEndCrystals.said(c).stream().noneMatch(line -> line.contains("Добивай")), "Left a dragon with much health to the player");
            h.assertTrue(dragon.getHealth() <= from[0] - 40, "Little taken at the third landing: " + from[0] + " to " + dragon.getHealth());
        });
    }

    /** One blow from death and the player by the portal: he comes, leaves it to them, and walks out. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_last_near")
    public static void theLastBlowIsThePlayersWhileThePlayerIsNear(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        owner(h, c, 15.5);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        dragon.setHealth(1);
        double[] nearest = {1000};
        h.onEachTick(() -> {
            nearest[0] = Math.min(nearest[0], away(h, c));
            if (dragon.getHealth() < 1) h.fail("Took the last blow with the player by, at tick " + h.getTick());
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at tick " + h.getTick());
            bitten(h, dragon, c);
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 800 && nearest[0] < 10 && away(h, c) >= 17, "Came within " + nearest[0] + ", now " + away(h, c) + " from the portal"));
    }

    /** A block past the distance the player is not counted: he kills it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_last_past")
    public static void theLastBlowIsHisWithThePlayerPastTheDistance(GameTestHelper h) { lastBlowIsHis(h, 16.5, player -> { }); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_last_dead")
    public static void theLastBlowIsHisWithThePlayerDead(GameTestHelper h) { lastBlowIsHis(h, 10, player -> player.setHealth(0)); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_last_creative")
    public static void theLastBlowIsHisWithThePlayerInCreative(GameTestHelper h) { lastBlowIsHis(h, 10, player -> player.setGameMode(GameType.CREATIVE)); }

    private static void lastBlowIsHis(GameTestHelper h, double from, java.util.function.Consumer<ServerPlayer> then) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        then.accept(owner(h, c, from));
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        dragon.setHealth(1);
        // And full by the game's count: a blow that kills sends it nowhere.
        dragon.sittingDamageReceived = 47.5F;
        h.succeedWhen(() -> h.assertTrue(dragon.getHealth() <= 0, "The dragon has " + dragon.getHealth() + "; he is " + away(h, c) + " from the portal"));
    }

    /** The player goes to the Nether while he is at it, told to stay: he strikes on from his place, the last blow too. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_last_nether")
    public static void theLastBlowIsHisWithThePlayerInAnotherDimension(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        ServerPlayer player = owner(h, c, 10);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        boolean[] gone = {false};
        h.onEachTick(() -> {
            if (gone[0] || dragon.getHealth() >= dragon.getMaxHealth()) return;
            gone[0] = true;
            c.setFollowing(false);
            player.teleportTo(h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER), 0, 100, 0, 0, 0);
            dragon.setHealth(1);
        });
        h.succeedWhen(() -> h.assertTrue(gone[0] && dragon.getHealth() <= 0, "The dragon has " + dragon.getHealth()));
    }

    /**
     * Live, 02.01: the head stood a little askew of the way the dragon looked (the turn its landing left in it), the only stand in reach was
     * across the lane before it, and he went straight at it: the ring walked him back out every few ticks of the whole sitting. He does not go in there.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "blade_across")
    public static void theStandAcrossTheLaneHeDoesNotGoStraightToIt(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        owner(h, c, 22);
        EnderDragon dragon = sitting(h);
        Vec3 seat = dragon.position(), start = seat.add(3.5, -4, 7.5);
        c.moveTo(start.x, start.y, start.z);
        dragon.yRotA = -25;
        h.onEachTick(() -> {
            Vec3 at = c.position().subtract(seat);
            if (at.z > 0 && Math.abs(at.x) < 2.4) h.fail("Before its head at tick " + h.getTick() + ": " + at);
        });
        h.runAtTickTime(95, () -> {
            h.assertTrue(CompanionEndCrystals.said(c).contains("Встань ближе к порталу — дольше просидит."), "The player is past twenty from it: said " + CompanionEndCrystals.said(c));
            h.succeed();
        });
    }

    /** At its side, nobody by it: it sits five seconds, and walking he did not get to its head in them. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "blade_side")
    public static void fromItsSideHeRunsToStrikeWhileItSits(GameTestHelper h) {
        arena(h);
        // The way round its wings leaves the arena: its barriers are taken down and the floor goes on.
        for (int x = -2; x < 40; x++) for (int z = -2; z < 40; z++) for (int y = 0; y < 12; y++)
            if (x <= 0 || x >= 31 || z <= 0 || z >= 31) h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.END_STONE : Blocks.AIR);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        dragon.moveTo(dragon.getX(), dragon.getY(), dragon.getZ(), 90, 0);
        Vec3 start = h.absoluteVec(new Vec3(PORTAL + .5, FLOOR, PORTAL - 18.5));
        c.moveTo(start.x, start.y, start.z);
        h.onEachTick(() -> {
            bitten(h, dragon, c);
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at tick " + h.getTick());
        });
        // The game's own sitting: a hundred ticks with nobody near, then it takes off.
        h.runAtTickTime(99, () -> {
            h.assertTrue(dragon.getHealth() < dragon.getMaxHealth(), "No blow in the sitting; he is " + h.relativeVec(c.position()));
            h.succeed();
        });
    }

    /** His player, in survival and out of harm, {@code away} blocks from the portal's middle, behind the dragon. */
    static ServerPlayer owner(GameTestHelper h, CompanionEntity c, double away) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-mock-player"), false);
        ServerPlayer player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        Vec3 at = h.absoluteVec(new Vec3(PORTAL + .5, FLOOR, PORTAL + .5 - away));
        player.teleportTo(at.x, at.y, at.z);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return player;
    }

    /** A player who is not in the world (the owner is set, nobody by it is there) is as far as can be: he does not go to the dragon alone. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "blade_gone")
    public static void anOwnerNotInTheWorldHeDoesNotGoToTheDragonAlone(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        c.setOwnerId(java.util.UUID.randomUUID());
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        double from = away(h, c);
        h.onEachTick(() -> {
            if (dragon.getHealth() < dragon.getMaxHealth() || away(h, c) < from - 2) h.fail("Went to the dragon at tick " + h.getTick() + ": " + away(h, c) + " from the portal, was " + from);
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 400, "Not yet"));
    }

    /**
     * The breath's cloud (a fireball's, 30 seconds, growing) comes down on the stand he is at: he walks out of it, takes another stand, and
     * does not go back to that one, nor into the margin of the cloud's edge (the breath's reflex would walk him out), while it lies.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, batch = "blade_cloud")
    public static void aCloudOnHisStandHeStandsElsewhereAndDoesNotGoBack(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        int[] cloudAt = {-1};
        float[] then = {0};
        double[] edge = {1000};
        h.onEachTick(() -> {
            if (cloudAt[0] < 0 && dragon.getHealth() <= dragon.getMaxHealth() - 6) {
                cloudAt[0] = (int) h.getTick();
                then[0] = dragon.getHealth();
                // What a dragon's fireball leaves (DragonFireball.onHit): 3 blocks growing to 7 over 30 seconds. No harm in it: it is where he walks that is looked at.
                AreaEffectCloud cloud = new AreaEffectCloud(h.getLevel(), c.getX(), c.getY(), c.getZ());
                cloud.setParticle(ParticleTypes.DRAGON_BREATH);
                cloud.setRadius(3.0F);
                cloud.setDuration(600);
                cloud.setRadiusPerTick((7.0F - cloud.getRadius()) / cloud.getDuration());
                h.getLevel().addFreshEntity(cloud);
            }
            if (cloudAt[0] >= 0 && h.getTick() > cloudAt[0] + 80) edge[0] = Math.min(edge[0], breathEdge(h, c));
            if (cloudAt[0] >= 0 && h.getTick() > cloudAt[0] + 80 && edge[0] < 2) h.fail("Back in the cloud's margin at tick " + h.getTick() + ": " + edge[0] + " from its edge, at " + c.position());
            bitten(h, dragon, c);
        });
        h.runAtTickTime(1100, () -> h.assertTrue(cloudAt[0] >= 0, "SETUP: he never hit it, the dragon has " + dragon.getHealth()));
        h.succeedWhen(() -> h.assertTrue(cloudAt[0] >= 0 && h.getTick() > cloudAt[0] + 300 && dragon.getHealth() <= then[0] - 6, "Not yet: the dragon has " + dragon.getHealth() + ", was " + then[0]));
    }

    /** Told to stay, and then to guard, he does not go to its head from where he was set. */
    @GameTest(template = "tall_tree", timeoutTicks = 450, batch = "blade_stay")
    public static void toldToStayOrGuardHeDoesNotGoToItsHead(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        Vec3 set = c.position();
        c.setFollowing(false);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        h.onEachTick(() -> {
            if (h.getTick() == 200) c.setProtecting(true);
            if (dragon.getHealth() < dragon.getMaxHealth() || c.position().distanceTo(set) > 2) h.fail("Went at it at tick " + h.getTick() + ": " + c.position() + " from " + set + ", it has " + dragon.getHealth());
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 400, "Not yet"));
    }

    /** Where he was set, with its head in reach, he still strikes: he goes in first, is told to stay, and keeps at it from the same place. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_stay_in")
    public static void toldToStayInReachHeKeepsHitting(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        Vec3[] set = {null};
        float[] then = {0};
        h.onEachTick(() -> {
            if (set[0] == null && dragon.getHealth() <= dragon.getMaxHealth() - 6) { set[0] = c.position(); then[0] = dragon.getHealth(); c.setFollowing(false); }
            if (set[0] != null && c.position().distanceTo(set[0]) > 2) h.fail("Left his place: " + c.position() + " from " + set[0]);
        });
        h.succeedWhen(() -> h.assertTrue(set[0] != null && dragon.getHealth() <= then[0] - 12, "Not at it from his place: it has " + dragon.getHealth() + ", was " + then[0]));
    }

    /** The player far from the dragon (past thirty), the lead to him not yet gone (past twenty from him): he does not go to the dragon and back. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "blade_far")
    public static void aPlayerFarFromTheDragonHeStaysWithThem(GameTestHelper h) {
        arena(h);
        CompanionEntity c = oleg(h, true);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(new Vec3(-10.5, FLOOR, 8.5));
        owner.teleportTo(at.x, at.y, at.z);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        // Not a step toward it: a walk in and out again (the arrows' lead, twenty from the player) stops short of the bite, but is the to and fro.
        double from = away(h, c);
        h.onEachTick(() -> {
            if (dragon.getHealth() < dragon.getMaxHealth() || away(h, c) < from - 2) h.fail("Went to the dragon at tick " + h.getTick() + ": " + away(h, c) + " from the portal, was " + from + ", the player " + owner.position().subtract(h.absoluteVec(new Vec3(PORTAL + .5, FLOOR, PORTAL + .5))).horizontalDistance() + " from it");
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 400, "Not yet"));
    }

    /** Both switches on, bow, arrows and sword with him: at the sitting dragon it is the sword, and no arrow is spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_both")
    public static void withBothSwitchesOnTheSittingDragonGetsTheSword(GameTestHelper h) { swordAtIt(h, true); }

    /** The arrows' switch off, the sword's on: he still comes to the sitting dragon. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blade_sword_only")
    public static void withTheArrowsOffHeStillComesWithTheSword(GameTestHelper h) { swordAtIt(h, false); }

    /** The sword's switch off, the arrows' on: he does not leave for the portal, the sitting dragon is the player's to finish. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "blade_arrows_only")
    public static void withTheSwordOffHeDoesNotGoToThePortal(GameTestHelper h) { keepsOff(h, true); }

    /** Both off: the sitting dragon is left alone. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "blade_neither")
    public static void withBothSwitchesOffHeDoesNotGoToThePortal(GameTestHelper h) { keepsOff(h, false); }

    private static void swordAtIt(GameTestHelper h, boolean arrows) {
        arena(h);
        CompanionEntity c = archer(h, arrows, true);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        h.succeedWhen(() -> {
            h.assertTrue(dragon.getHealth() <= dragon.getMaxHealth() - 6, "The dragon has " + dragon.getHealth() + "; he is " + away(h, c) + " from the portal, said " + CompanionEndCrystals.said(c));
            h.assertTrue(arrowsLeft(c) == 16, "Arrows at a sitting dragon: " + (16 - arrowsLeft(c)));
        });
    }

    private static void keepsOff(GameTestHelper h, boolean arrows) {
        arena(h);
        CompanionEntity c = archer(h, arrows, false);
        EnderDragon dragon = sitting(h);
        keepSitting(h, dragon, () -> EnderDragonPhase.SITTING_SCANNING);
        double from = away(h, c);
        h.onEachTick(() -> {
            if (dragon.getHealth() < dragon.getMaxHealth() || away(h, c) < from - 2)
                h.fail("Went to the dragon at tick " + h.getTick() + ": " + away(h, c) + " from the portal, was " + from + ", it has " + dragon.getHealth());
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 400, "Not yet");
            h.assertTrue(arrowsLeft(c) == 16 && !CompanionEndCrystals.said(c).contains(GOING_IN), "Arrows left " + arrowsLeft(c) + ", said " + CompanionEndCrystals.said(c));
        });
    }

    /** Oleg with a sword, a bow and 16 arrows, the two switches set. */
    private static CompanionEntity archer(GameTestHelper h, boolean arrows, boolean sword) {
        CompanionEntity c = oleg(h, true);
        c.setItem(1, new ItemStack(Items.BOW));
        c.setItem(2, new ItemStack(Items.ARROW, 16));
        CompanionDragonArrows.setOn(c, arrows);
        CompanionDragonBlade.setOn(c, sword);
        return c;
    }

    static int arrowsLeft(CompanionEntity c) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.ARROW)) count += c.getItem(slot).getCount();
        return count;
    }

    /** How far he is from the nearest dragon's breath's edge (negative: in it); a thousand with none about. */
    private static double breathEdge(GameTestHelper h, CompanionEntity c) {
        double edge = 1000;
        for (AreaEffectCloud cloud : h.getLevel().getEntitiesOfClass(AreaEffectCloud.class, c.getBoundingBox().inflate(30), one -> one.getParticle().getType() == ParticleTypes.DRAGON_BREATH))
            edge = Math.min(edge, Math.hypot(c.getX() - cloud.getX(), c.getZ() - cloud.getZ()) - cloud.getRadius());
        return edge;
    }

    /** Whether the head or neck bites him (the part's box a block larger, EnderDragon.aiStep). */
    static void bitten(GameTestHelper h, EnderDragon dragon, CompanionEntity c) {
        for (EnderDragonPart part : dragon.getSubEntities())
            if ((part == dragon.head || part.name.equals("neck")) && part.getBoundingBox().inflate(1).intersects(c.getBoundingBox()))
                h.fail("In the bite of its " + part.name + " at " + c.position() + ", the part at " + part.getBoundingBox());
    }

    static double away(GameTestHelper h, CompanionEntity c) {
        return c.position().subtract(h.absoluteVec(new Vec3(PORTAL + .5, FLOOR, PORTAL + .5))).horizontalDistance();
    }

    /** On top of the pillar of the real podium, its head toward the arena's far corner. */
    static EnderDragon sitting(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(new BlockPos(PORTAL, FLOOR, PORTAL));
        new EndPodiumFeature(false).place(new FeaturePlaceContext<>(Optional.empty(), level, level.getChunkSource().getGenerator(), level.random, origin, NoneFeatureConfiguration.INSTANCE));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(level);
        dragon.setFightOrigin(origin);
        dragon.moveTo(origin.getX() + .5, origin.getY() + 4, origin.getZ() + .5, 180, 0);
        dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
        level.addFreshEntity(dragon);
        return dragon;
    }

    /**
     * The game's own sitting phase would take off after a hundred ticks with nobody near, so the test starts it over now and then, and holds
     * whatever phase it asks for (null: lets the game have it).
     */
    static void keepSitting(GameTestHelper h, EnderDragon dragon, Supplier<EnderDragonPhase<?>> phase) {
        h.onEachTick(() -> {
            EnderDragonPhase<?> want = phase.get();
            if (want == null) return;
            if (dragon.getPhaseManager().getCurrentPhase().getPhase() != want) dragon.getPhaseManager().setPhase(want);
            else if (want == EnderDragonPhase.SITTING_SCANNING && h.getTick() % 60 == 0) {
                dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_ATTACKING);
                dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
            }
        });
    }

    /** The end stone floor, and air over it. */
    static void arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 48; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.END_STONE : Blocks.AIR);
    }

    /** On his own at the arena's edge, outside the ring: no player to follow or to turn the dragon his way. */
    static CompanionEntity oleg(GameTestHelper h, boolean sword) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 2, FLOOR, 8);
        if (sword) c.setItem(0, new ItemStack(Items.IRON_SWORD));
        return c;
    }
}
