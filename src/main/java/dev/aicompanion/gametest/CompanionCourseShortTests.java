package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A short walk order must move him along the heading, not report «walked» from the first tick. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCourseShortTests {
    @GameTest(template = "large_search", timeoutTicks = 600, skyAccess = true)
    public static void threeBlocksAreWalkedNotSkipped(GameTestHelper h) { walks(h, 3); }

    @GameTest(template = "large_search", timeoutTicks = 600, skyAccess = true)
    public static void oneBlockIsWalkedToo(GameTestHelper h) { walks(h, 1); }

    /**
     * The way from the fortress, 01.01: a blaze looked at them from where he had nothing to reach it with, and he stood by it for a minute
     * and a half, till the order was given up. One he does not fight does not hold the walk.
     */
    @GameTest(template = "large_search", timeoutTicks = 900, skyAccess = true)
    public static void aFoeHeCannotReachDoesNotHoldTheWalk(GameTestHelper h) { pastTheBlaze(h, 12, false); }

    /** The same after a shot of its that hit: he strikes back at it, and it stays his target. */
    @GameTest(template = "large_search", timeoutTicks = 1400, skyAccess = true)
    public static void norOneThatHasShotHim(GameTestHelper h) { pastTheBlaze(h, 12, true); }

    /** Low enough to be taken on, a little too high for the blade: he stood under it for good. */
    @GameTest(template = "large_search", timeoutTicks = 1400, skyAccess = true)
    public static void norOneJustOverHisBlade(GameTestHelper h) { pastTheBlaze(h, 7, false); }

    private static void pastTheBlaze(GameTestHelper h, int height, boolean shoots) {
        CompanionEntity[] led = {null};
        var blaze = h.spawn(net.minecraft.world.entity.EntityType.BLAZE, 26, height, 64);
        blaze.setNoAi(true); blaze.setNoGravity(true);
        boolean[] stood = {false};
        h.onEachTick(() -> {
            if (led[0] == null) led[0] = h.getEntities(AICompanionMod.COMPANION.get()).stream().findFirst().orElse(null);
            if (led[0] == null) return;
            blaze.setTarget(led[0]);
            stood[0] |= led[0].fighting();
        });
        if (shoots) h.runAfterDelay(20, () -> h.assertTrue(led[0].hurt(h.getLevel().damageSources().fireball(
                new net.minecraft.world.entity.projectile.SmallFireball(net.minecraft.world.entity.EntityType.SMALL_FIREBALL, h.getLevel()), blaze), 2), "SETUP: not hit"));
        walks(h, 24);
        h.runAfterDelay(100, () -> h.assertTrue(stood[0], "SETUP: the blaze did not hold him"));
    }

    /** He ends on the count along the heading (the old end was three blocks short: at once for 1-3), not aside of the line. */
    private static void walks(GameTestHelper h, int blocks) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 20, 2, 64);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(17, 2, 64));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(60);
        double startX = companion.getX(), startZ = companion.getZ();
        h.assertTrue(CompanionEvents.executeAction(owner, "walk_heading", "east", blocks).success(), "Walk not accepted: " + companion.getLastTaskResult());
        long id = companion.activeWorkId();
        h.onEachTick(() -> owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ()));
        double[] endedAt = {Double.NaN, 0};
        h.onEachTick(() -> { if (Double.isNaN(endedAt[0]) && !companion.isWorking()) { endedAt[0] = companion.getX(); endedAt[1] = companion.getZ(); } });
        h.succeedWhen(() -> {
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !companion.isWorking(), "Still walking");
            double along = endedAt[0] - startX, aside = Math.abs(endedAt[1] - startZ);
            // On a long walk he goes round a block of his own line; on a short one that would be the walk itself.
            h.assertTrue(result.success() && along >= blocks - .5 && along <= blocks + 2 && aside <= (blocks > 3 ? 2 : 1),
                    "Said «" + result.message() + "» after " + along + " blocks along, " + aside + " aside");
        });
    }
}
