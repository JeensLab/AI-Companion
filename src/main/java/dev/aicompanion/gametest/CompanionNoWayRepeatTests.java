package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Skyblock probe 15.11: a falling player moves 3+ blocks every other tick, and every move was a new place to say
 * "no way to you" (24 lines in 3 s). He says it once while the player falls.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNoWayRepeatTests {
    private static final int ISLAND_TOP = 22; // top layer y; the island is three layers of soil in the air

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aFallingPlayerIsToldNoWayOnlyOnce(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 30; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
        for (int x = 12; x <= 18; x++) for (int z = 12; z <= 18; z++) for (int y = ISLAND_TOP - 2; y <= ISLAND_TOP; y++)
            h.setBlock(new BlockPos(x, y, z), y == ISLAND_TOP ? Blocks.GRASS_BLOCK : Blocks.DIRT);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 14, ISLAND_TOP + 1, 15);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(15, ISLAND_TOP + 1, 15));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setFollowing(true);
        BlockPos floor = h.absolutePos(new BlockPos(24, 2, 15));
        // Off the edge and down 20 blocks in a second. A mock player has no physics: onGround is set by hand (false in the air).
        h.runAtTickTime(20, () -> owner.teleportTo(floor.getX() + .5, owner.getY(), floor.getZ() + .5));
        int[] said = {0}, saidFalling = {0};
        int[] serial = {companion.autonomyLineSerial()};
        h.onEachTick(() -> {
            long t = h.getTick();
            if (t > 20 && t <= 40) { owner.teleportTo(owner.getX(), Math.max(floor.getY(), owner.getY() - 1), owner.getZ()); owner.setOnGround(false); owner.fallDistance = t - 20; }
            if (t > 40) { owner.setOnGround(true); owner.fallDistance = 0; } // landed
            if (companion.autonomyLineSerial() != serial[0]) {
                serial[0] = companion.autonomyLineSerial();
                if (companion.autonomyLine().startsWith("Не могу пройти к тебе")) { said[0]++; if (t <= 40) saidFalling[0]++; }
            }
        });
        // Silent while he falls, told once when he has landed, and not again before the 10 s of the repeat could pass.
        h.runAtTickTime(100, () -> {
            h.assertTrue(saidFalling[0] == 0, "No-way lines said during the fall: " + saidFalling[0]);
            h.assertTrue(said[0] == 1, "No-way lines said after the landing: " + said[0]);
            h.succeed();
        });
    }

    /**
     * Issue #263: across the lava from him the player paced about, and the line came every ten seconds, 8+ times in a row.
     * Shut in a bedrock box he cannot reach, every five seconds for 90 s the player steps up to the wall three blocks from him
     * and back eleven blocks away: told once, and once more after a minute at most.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void aPlayerPacingOutOfReachIsToldNoWayOncePerMinute(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 8; y++)
            h.setBlock(new BlockPos(x, y, z), y <= 1 ? Blocks.BEDROCK : Blocks.AIR);
        // The box: inside x 22..30, z 13..17, y 2..3; walls (two thick toward him) and roof of bedrock.
        for (int x = 20; x <= 31; x++) for (int z = 12; z <= 18; z++) for (int y = 2; y <= 4; y++)
            if (x <= 21 || x == 31 || z == 12 || z == 18 || y == 4) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 2, 15);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos far = h.absolutePos(new BlockPos(30, 2, 15)), near = h.absolutePos(new BlockPos(22, 2, 15));
        owner.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setFollowing(true);
        int[] said = {0};
        boolean[] cameNear = {false};
        int[] serial = {companion.autonomyLineSerial()};
        h.onEachTick(() -> {
            long t = h.getTick();
            BlockPos at = (t / 100) % 2 == 0 ? far : near;
            if (!owner.blockPosition().equals(at)) owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
            owner.setOnGround(true); owner.fallDistance = 0;
            // The case of the issue: across the barrier within four blocks of him, where the following counts them together.
            if (companion.distanceToSqr(owner) <= 16) cameNear[0] = true;
            if (companion.autonomyLineSerial() != serial[0]) {
                serial[0] = companion.autonomyLineSerial();
                if (companion.autonomyLine().startsWith("Не могу пройти к тебе")) said[0]++;
            }
        });
        h.runAtTickTime(1800, () -> {
            h.assertTrue(cameNear[0], "He never got within four blocks of the player at the wall");
            h.assertTrue(said[0] >= 1 && said[0] <= 2, "No-way lines in 90 s of pacing: " + said[0]);
            h.succeed();
        });
    }
}
