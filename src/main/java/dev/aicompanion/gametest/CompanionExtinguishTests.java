package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * On fire, he puts himself out as a player would (decided 02.12): a water bucket of his poured about his body and scooped back before
 * it runs; with none, into water or out under the rain, if he gets there before the fire is out of itself.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionExtinguishTests {
    /** Lava's fire: fifteen seconds. */
    private static final int LAVA_FIRE = 300;

    /** With a water bucket he is out in a tick or two; the water is back in the bucket and none is left. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 100, skyAccess = true)
    public static void onFireWithABucketHePutsHimselfOutAndTakesTheWaterBack(GameTestHelper h) {
        floor(h);
        CompanionEntity c = spawn(h, 6, 1, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        long[] out = {-1};
        h.runAfterDelay(5, () -> c.setRemainingFireTicks(LAVA_FIRE - 5));
        h.onEachTick(() -> { if (out[0] < 0 && h.getTick() > 5 && !c.isOnFire()) out[0] = h.getTick(); });
        h.succeedWhen(() -> {
            h.assertTrue(out[0] >= 0 && out[0] <= 8, "Out of the fire at tick " + out[0]);
            dry(h, c);
            h.assertTrue(c.getHealth() >= c.getMaxHealth() - 1, "Burned: health " + c.getHealth());
        });
    }

    /** At work he puts himself out without dropping it: the order goes on to its end. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 1200, skyAccess = true)
    public static void onFireAtWorkHePutsHimselfOutAndTheWorkGoesOn(GameTestHelper h) {
        floor(h);
        for (int x = 9; x < 12; x++) for (int z = 4; z < 7; z++) h.setBlock(x, 1, z, Blocks.STONE);
        CompanionEntity c = spawn(h, 6, 1, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(c.startWork("gather_stone", "", 3).success(), "Order not accepted");
        h.runAfterDelay(10, () -> c.setRemainingFireTicks(LAVA_FIRE));
        boolean[] burnedLong = {false};
        h.onEachTick(() -> burnedLong[0] |= h.getTick() > 30 && h.getTick() < 200 && c.isOnFire());
        h.succeedWhen(() -> {
            h.assertTrue(!burnedLong[0], "Still burning 20 ticks after the fire");
            h.assertTrue(count(c, Items.COBBLESTONE) >= 3, "Bag: " + c.getStoredItemsSummary());
            dry(h, c);
        });
    }

    /**
     * Beside lava the water would touch it and make obsidian of the player's lava: he steps off the lava's bank before he pours, and
     * the lava stays as it was.
     */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 200, skyAccess = true)
    public static void onFireBesideLavaHeTurnsNoneOfItToStone(GameTestHelper h) {
        floor(h);
        // A source of lava in a nook of stone open on his side only: the cell he burns in touches it.
        for (BlockPos wall : new BlockPos[] {new BlockPos(5, 1, 5), new BlockPos(5, 1, 7), new BlockPos(4, 1, 6)}) h.setBlock(wall, Blocks.STONE);
        h.setBlock(5, 1, 6, Blocks.LAVA);
        CompanionEntity c = spawn(h, 6, 1, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(LAVA_FIRE));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 2 && !c.isOnFire(), "Still on fire");
            h.assertTrue(h.getLevel().getFluidState(h.absolutePos(new BlockPos(5, 1, 6))).isSourceOfType(net.minecraft.world.level.material.Fluids.LAVA), "The lava turned");
            for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 31, 2, 31)) {
                var state = h.getBlockState(pos);
                h.assertTrue(!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.COBBLESTONE), "Made " + state.getBlock() + " at " + pos.toShortString());
            }
            dry(h, c);
        });
    }

    /** A second of fire left is not worth the bucket. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 100, skyAccess = true)
    public static void aSecondOfFireLeftKeepsTheBucket(GameTestHelper h) {
        floor(h);
        CompanionEntity c = spawn(h, 6, 1, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        boolean[] poured = {false};
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(19));
        h.onEachTick(() -> poured[0] |= count(c, Items.BUCKET) > 0 || water(h) != null);
        h.runAfterDelay(40, () -> {
            h.assertTrue(!poured[0], "Poured the bucket for a second of fire");
            h.succeed();
        });
    }

    /**
     * The switch «Тушится сам» off: a bucket in his bag and water a few blocks off, and he burns as before the feature: no bucket
     * poured, no run into the water. Without the check of the switch he is out within a few ticks.
     */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 100, skyAccess = true)
    public static void switchedOffHeNeitherPoursNorRunsToWater(GameTestHelper h) {
        floor(h);
        for (int x = 11; x < 13; x++) for (int z = 5; z < 8; z++) h.setBlock(x, 0, z, Blocks.WATER);
        CompanionEntity c = spawn(h, 6, 1, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        c.setExtinguish(false);
        boolean[] poured = {false};
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(LAVA_FIRE));
        h.onEachTick(() -> poured[0] |= count(c, Items.BUCKET) > 0 || water(h) != null || c.isInWater());
        h.runAfterDelay(60, () -> {
            h.assertTrue(!poured[0] && c.isOnFire(), "Put himself out with the switch off: poured or in water " + poured[0] + ", on fire " + c.isOnFire());
            h.succeed();
        });
    }

    /** No bucket, water a few blocks off: he goes into it. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 200, skyAccess = true)
    public static void onFireWithoutABucketHeGoesIntoTheWaterNearby(GameTestHelper h) {
        floor(h);
        for (int x = 11; x < 13; x++) for (int z = 5; z < 8; z++) h.setBlock(x, 0, z, Blocks.WATER);
        CompanionEntity c = spawn(h, 6, 1, 6);
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(LAVA_FIRE));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 2 && !c.isOnFire(), "Still on fire at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(c.getHealth() >= c.getMaxHealth() - 5, "Burned too long: health " + c.getHealth());
        });
    }

    /** Water he cannot reach before the fire is out of itself is not worth the run: he stays by the player. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 100, skyAccess = true)
    public static void waterTooFarForTheFireLeftIsNotRunTo(GameTestHelper h) {
        floor(h);
        // Seven blocks: within his look about, beyond a second and a half of fire.
        for (int x = 11; x < 13; x++) for (int z = 5; z < 8; z++) h.setBlock(x, 0, z, Blocks.WATER);
        CompanionEntity c = spawn(h, 4, 1, 6);
        // No stroll by the player: one that happens to head for the water (2 copies of 128) is no run from the fire.
        c.goalSelector.removeAllGoals(goal -> goal instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal);
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(30));
        double[] farthest = {0};
        h.onEachTick(() -> farthest[0] = Math.max(farthest[0], h.relativeVec(c.position()).x));
        h.runAfterDelay(60, () -> {
            // He starts at 4.5; on a run he is past 5 before the fire is out, and stops short of the water.
            h.assertTrue(farthest[0] < 5, "Ran for the far water: x " + farthest[0]);
            h.succeed();
        });
    }

    /** Burning as he falls, the bucket is the landing's: it catches the fall, and the landing's water puts the fire out. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 200, skyAccess = true)
    public static void onFireFallingHeKeepsTheBucketForTheLanding(GameTestHelper h) {
        floor(h);
        CompanionEntity c = spawn(h, 6, 16, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        c.setRemainingFireTicks(LAVA_FIRE);
        // Water poured into the air, with no block to pour it on as a player's bucket needs: high up, he is not yet at the landing.
        double[] pouredAt = {-1};
        h.onEachTick(() -> { if (pouredAt[0] < 0 && count(c, Items.BUCKET) > 0) pouredAt[0] = h.relativeVec(c.position()).y; });
        h.succeedWhen(() -> {
            h.assertTrue(pouredAt[0] < 3, "Poured in the air at height " + pouredAt[0]);
            h.assertTrue(c.onGround() && !c.isOnFire(), "Not down or still on fire");
            h.assertTrue(c.getHealth() >= c.getMaxHealth() - 2, "The fall hurt: health " + c.getHealth());
            dry(h, c);
        });
    }

    /** Standing in a fire, the water goes into the fire's cell and puts it out too: else it would light him again at once. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 100, skyAccess = true)
    public static void inAFireTheWaterPutsTheFireOutToo(GameTestHelper h) {
        floor(h);
        // On netherrack the fire burns for good, as it would not on stone.
        h.setBlock(6, 0, 6, Blocks.NETHERRACK);
        h.setBlock(6, 1, 6, Blocks.FIRE);
        CompanionEntity c = spawn(h, 6, 1, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 2 && !c.isOnFire(), "Still on fire");
            h.assertTrue(!h.getBlockState(new BlockPos(6, 1, 6)).is(Blocks.FIRE), "The fire burns on");
            dry(h, c);
        });
    }

    /** On a lit campfire the water goes over it, not into it: a campfire with water in it goes out for good. */
    @GameTest(template = "empty", batch = "extinguish", timeoutTicks = 100, skyAccess = true)
    public static void onACampfireHeLeavesItLit(GameTestHelper h) {
        floor(h);
        h.setBlock(6, 1, 6, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 6, 1, 6);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(LAVA_FIRE));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 2 && !c.isOnFire(), "Still on fire");
            var fire = h.getBlockState(new BlockPos(6, 1, 6));
            h.assertTrue(fire.is(Blocks.CAMPFIRE) && fire.getValue(net.minecraft.world.level.block.CampfireBlock.LIT), "The campfire is out: " + fire);
            dry(h, c);
        });
    }

    private static boolean rainBefore;

    /**
     * The weather is the level's, so these tests have batches of their own: the rest under a dry sky (the rain puts him out by
     * itself), the one in the rain. The game fades rain in and out over seconds; its level is set at once, both ways.
     */
    @BeforeBatch(batch = "extinguish")
    public static void dry(ServerLevel level) { rainBefore = level.isRaining(); weather(level, false); }

    @AfterBatch(batch = "extinguish")
    public static void endDry(ServerLevel level) { weather(level, rainBefore); CompanionFixtureCleanup.afterAtomicTests(level); }

    @BeforeBatch(batch = "extinguish_rain")
    public static void rain(ServerLevel level) { rainBefore = level.isRaining(); weather(level, true); }

    @AfterBatch(batch = "extinguish_rain")
    public static void endRain(ServerLevel level) { weather(level, rainBefore); CompanionFixtureCleanup.afterAtomicTests(level); }

    private static void weather(ServerLevel level, boolean rain) {
        level.setWeatherParameters(rain ? 0 : 6000, rain ? 6000 : 0, rain, false);
        level.setRainLevel(rain ? 1 : 0);
        level.setThunderLevel(0);
    }

    /** No bucket, under a roof in the rain: he steps out under the sky and the rain puts him out. */
    @GameTest(template = "empty", batch = "extinguish_rain", timeoutTicks = 200, skyAccess = true)
    public static void onFireUnderARoofInTheRainHeStepsOutIntoIt(GameTestHelper h) {
        floor(h);
        for (int x = 3; x < 10; x++) for (int z = 3; z < 10; z++) h.setBlock(x, 3, z, Blocks.STONE);
        CompanionEntity c = spawn(h, 6, 1, 6);
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(LAVA_FIRE));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 2 && !c.isOnFire(), "Still on fire at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(h.getLevel().isRainingAt(c.blockPosition()), "Put out, but not by the rain");
        });
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(x, 0, z, Blocks.STONE);
    }

    /** The water back in his bucket and none left about. */
    private static void dry(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(count(c, Items.WATER_BUCKET) == 1 && count(c, Items.BUCKET) == 0, "Bag: " + c.getStoredItemsSummary());
        h.assertTrue(water(h) == null, "Water left at " + water(h));
    }

    private static BlockPos water(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 31, 4, 31))
            if (h.getLevel().getFluidState(h.absolutePos(pos)).is(FluidTags.WATER)) return pos.immutable();
        return null;
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int y, int z) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), new Vec3(x + .5, y, z + .5));
        var owner = h.makeMockServerPlayerInLevel();
        var at = h.absoluteVec(new Vec3(x - 2.5, 1, z + .5));
        owner.teleportTo(at.x, at.y, at.z);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        return companion;
    }
}
