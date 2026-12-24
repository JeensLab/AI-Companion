package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What stopped him on the way to the player though the way was there, or let him walk where he should not (ticket 226): rails, an open trapdoor
 * standing across his way, fire, an empty minecart. The rock is bedrock, so no way of his is dug; the lane runs east, his feet at y 2.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWalkJamTests {
    private static final int FEET = 2, MIDDLE = 15;

    /**
     * Rails from wall to wall: on the level, on a bank a block high, powered and detector ones, up and down a slope. To the player beyond them, and
     * back to him from a floor of rails.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void stepsOverRails(GameTestHelper h) {
        lane(h, 1);
        for (int z = MIDDLE - 1; z <= MIDDLE + 1; z++) {
            h.setBlock(new BlockPos(8, FEET, z), Blocks.RAIL);
            for (int x : new int[] {12, 20}) {
                h.setBlock(new BlockPos(x, FEET, z), Blocks.BEDROCK);
                h.setBlock(new BlockPos(x, FEET + 1, z), Blocks.RAIL);
            }
            h.setBlock(new BlockPos(15, FEET, z), Blocks.POWERED_RAIL);
            h.setBlock(new BlockPos(17, FEET, z), Blocks.DETECTOR_RAIL);
            for (int x : new int[] {19, 21, 22, 23, 24, 25, 26}) h.setBlock(new BlockPos(x, FEET, z), Blocks.RAIL);
        }
        CompanionEntity c = spawn(h, 4);
        ServerPlayer player = stands(h, c, 28);
        c.setFollowing(true);
        boolean[] there = {false};
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceToSqr(player) <= 20, (there[0] ? "Not back over the rails, at " : "Stands before the rails, at ") + at(h, c));
            if (!there[0]) stands(h, c, 3);
            there[0] = true;
            h.assertTrue(at(h, c).getX() < 10, "Not back over the rails, at " + at(h, c));
        });
    }

    /** Bedrock with a lane from x 2 to x 28 cut in it, four high and so many blocks to each side of the middle. */
    private static void lane(GameTestHelper h, int side) {
        box(h, 0, 0, 0, 31, FEET + 5, 31, Blocks.BEDROCK);
        box(h, 2, FEET, MIDDLE - side, 28, FEET + 3, MIDDLE + side, Blocks.AIR);
    }

    private static CompanionEntity spawn(GameTestHelper h, int x) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new BlockPos(x, FEET, MIDDLE));
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        put(h, owner, new Vec3(x + .5, FEET, MIDDLE + .5));
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        return c;
    }

    private static ServerPlayer stands(GameTestHelper h, CompanionEntity c, int x) {
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        put(h, player, new Vec3(x + .5, FEET, MIDDLE + .5));
        return player;
    }

    private static void put(GameTestHelper h, ServerPlayer player, Vec3 at) {
        Vec3 stand = h.absoluteVec(at);
        player.teleportTo(stand.x, stand.y, stand.z);
    }

    private static BlockPos at(GameTestHelper h, CompanionEntity c) { return c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)); }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
