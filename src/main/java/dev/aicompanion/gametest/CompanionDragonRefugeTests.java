package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The dragon's breath over all of a 5 by 5 of obsidian with the void round it (the End's entry platform, 02.01): no way out, and a
 * blow at the edge throws him off. With blocks he stands up over the cloud and takes them back; without, he keeps off the edge.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonRefugeTests {
    private static final int BLOCKS = 55;

    /** At the corner with blocks, following his player who stands in the breath: up before the first blow, then down with all of them. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 500)
    public static void heStandsUpOverTheBreathFromTheCorner(GameTestHelper h) { standsUp(h, 17, 17, 10, 20, false, true); }

    /** The same from the middle of a side. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 500)
    public static void heStandsUpOverTheBreathFromTheEdge(GameTestHelper h) { standsUp(h, 15, 17, 16, 20, false, false); }

    /** The same from the middle, under the cloud's own middle: its blow there throws him any way. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 500)
    public static void heStandsUpOverTheBreathFromTheMiddle(GameTestHelper h) { standsUp(h, 15, 15, 16, 20, false, false); }

    /** The first blow half a second after he is caught, as in the live game at its soonest. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 500)
    public static void heIsUpBeforeAnEarlyBlowAtTheCorner(GameTestHelper h) { standsUp(h, 17, 17, 16, 10, false, false); }

    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 500)
    public static void heIsUpBeforeAnEarlyBlowAtTheEdge(GameTestHelper h) { standsUp(h, 13, 15, 10, 10, false, false); }

    /** «Стой» as the column goes up and again on it: he does not come down into the cloud. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 500)
    public static void toldToStopOnHisColumnHeWaitsForTheBreathToGo(GameTestHelper h) { standsUp(h, 17, 17, 10, 20, true, false); }

    private static void standsUp(GameTestHelper h, int x, int z, int health, int firstBlow, boolean stop, boolean follow) {
        platform(h);
        CompanionEntity c = onPlatform(h, x, z);
        give(c);
        c.setHealth(health);
        if (follow) c.setFollowing(true);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        AreaEffectCloud[] cloud = new AreaEffectCloud[1];
        float[] lowest = {health};
        int[] low = {Integer.MAX_VALUE}, most = {0}, stops = {0};
        h.onEachTick(() -> {
            lowest[0] = Math.min(lowest[0], c.getHealth());
            low[0] = Math.min(low[0], rel(h, c).getY());
            most[0] = Math.max(most[0], c.getTemporarySupportCount());
            if (stop && cloud[0] != null && (stops[0] == 0 && cloud[0].tickCount >= 3 || stops[0] == 1 && cloud[0].tickCount >= 100)) {
                stops[0]++;
                CompanionEvents.executeAction(player, "stop", "", 1);
            }
        });
        h.runAfterDelay(20, () -> { cloud[0] = fireball(h, 200); cloud[0].setWaitTime(firstBlow); });
        h.runAfterDelay(20 + 190, () -> h.assertTrue(c.getTemporarySupportCount() == 1 && rel(h, c).getY() == 10,
                "Not waiting over the breath: " + where(h, c)));
        h.runAfterDelay(20 + 320, () -> {
            h.assertTrue(c.isAlive() && lowest[0] >= health && low[0] >= 9, "Hurt or fell: lowest health " + lowest[0] + ", lowest y " + low[0]);
            h.assertTrue(most[0] == 1 && c.getTemporarySupportCount() == 0 && rel(h, c).getY() == 9, "Not down again: " + most[0] + " at most, " + where(h, c));
            h.assertTrue(c.countItem(Items.COBBLESTONE) == BLOCKS, "Blocks not back: " + c.countItem(Items.COBBLESTONE));
            h.assertTrue(!stop || stops[0] == 2, "Never told to stop");
            for (int bx = 13; bx <= 17; bx++) for (int bz = 13; bz <= 17; bz++) h.assertBlockPresent(Blocks.AIR, new BlockPos(bx, 9, bz));
            h.succeed();
        });
    }

    /** With no blocks: two blows fit in his health, and neither throws him off; he gets back to the middle between them. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 300)
    public static void withNoBlocksTwoBlowsAtTheCornerDoNotThrowHimOff(GameTestHelper h) { keepsOff(h, 17, 17, 16, 35, false, true); }

    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 300)
    public static void withNoBlocksTwoBlowsAtTheEdgeDoNotThrowHimOff(GameTestHelper h) { keepsOff(h, 15, 17, 16, 35, false, true); }

    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 300)
    public static void withNoBlocksTwoBlowsInTheMiddleDoNotThrowHimOff(GameTestHelper h) { keepsOff(h, 15, 15, 16, 35, false, true); }

    /** At health 10 one blow is all he has. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 300)
    public static void withNoBlocksABlowAtTheCornerDoesNotThrowHimOff(GameTestHelper h) { keepsOff(h, 17, 17, 10, 15, false, true); }

    /** «Строить себе путь» off: his blocks stay in the bag, and he keeps off the edge the same. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 300)
    public static void toldNotToBuildHeKeepsOffTheEdge(GameTestHelper h) { keepsOff(h, 17, 17, 16, 35, true, false); }

    /** The cloud lasts {@code ticks} past its first blow's wait: 15 for one blow, 35 for two. */
    private static void keepsOff(GameTestHelper h, int x, int z, int health, int ticks, boolean blocks, boolean build) {
        platform(h);
        CompanionEntity c = onPlatform(h, x, z);
        if (blocks) give(c);
        c.setBuildWay(build);
        c.setHealth(health);
        int[] low = {Integer.MAX_VALUE}, most = {0};
        h.onEachTick(() -> {
            low[0] = Math.min(low[0], rel(h, c).getY());
            most[0] = Math.max(most[0], c.getTemporarySupportCount());
        });
        h.runAfterDelay(20, () -> fireball(h, ticks));
        h.runAfterDelay(20 + 120, () -> {
            h.assertTrue(c.isAlive() && low[0] >= 9, "Thrown off, down to y " + low[0] + ", " + where(h, c));
            h.assertTrue(most[0] == 0, "Built: " + most[0]);
            BlockPos at = rel(h, c);
            h.assertTrue(at.getX() >= 14 && at.getX() <= 16 && at.getZ() >= 14 && at.getZ() <= 16, "Left at the edge: " + where(h, c));
            h.succeed();
        });
    }

    /** With a way out he walks it and builds nothing. */
    @GameTest(template = "tall_tree", batch = "breath", timeoutTicks = 300)
    public static void withAWayOutHeBuildsNothing(GameTestHelper h) {
        platform(h);
        box(h, 13, 8, 18, 17, 8, 30, Blocks.OBSIDIAN);
        CompanionEntity c = onPlatform(h, 15, 15);
        give(c);
        int[] most = {0};
        AreaEffectCloud[] cloud = new AreaEffectCloud[1];
        h.onEachTick(() -> most[0] = Math.max(most[0], c.getTemporarySupportCount()));
        h.runAfterDelay(20, () -> cloud[0] = fireball(h, 100));
        h.runAfterDelay(20 + 80, () -> {
            h.assertTrue(most[0] == 0 && c.countItem(Items.COBBLESTONE) == BLOCKS, "Built with a way out: " + most[0]);
            h.assertTrue(c.isAlive() && rel(h, c).getZ() > 18, "Did not walk out: " + where(h, c));
            h.succeed();
        });
    }

    // ---- Fixture ----

    private static void platform(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 16, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 13, 8, 13, 17, 8, 17, Blocks.OBSIDIAN);
    }

    /** Oleg on the platform at x, z, his player at its corner; told to stay, so that only the breath moves him. */
    private static CompanionEntity onPlatform(GameTestHelper h, int x, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, 9, z);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        BlockPos stand = h.absolutePos(new BlockPos(13, 9, 13));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setSearchRadius(16);
        c.setFollowing(false);
        return c;
    }

    private static void give(CompanionEntity c) {
        c.setItem(0, new ItemStack(Items.COBBLESTONE, BLOCKS));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
    }

    /** A fireball's cloud over the middle of the platform: 3 blocks growing to 7, its first blow after a second. */
    private static AreaEffectCloud fireball(GameTestHelper h, int ticks) {
        var at = h.absolutePos(new BlockPos(15, 9, 15)).getBottomCenter();
        AreaEffectCloud cloud = new AreaEffectCloud(h.getLevel(), at.x, at.y, at.z);
        cloud.setParticle(ParticleTypes.DRAGON_BREATH);
        cloud.setRadius(3.0F);
        cloud.setDuration(ticks);
        cloud.setRadiusPerTick(4.0F / 600);
        cloud.addEffect(new MobEffectInstance(MobEffects.HARM, 1, 1));
        h.getLevel().addFreshEntity(cloud);
        return cloud;
    }

    /** His cell in the arena (relativePos of the helper turns x and z round). */
    private static BlockPos rel(GameTestHelper h, CompanionEntity c) { return c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)); }

    private static String where(GameTestHelper h, CompanionEntity c) {
        return "at " + rel(h, c).toShortString() + ", columns of " + c.getTemporarySupportCount() + ", health " + c.getHealth();
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
