package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A lit TNT near him: he walks (no teleport) beyond its blast and goes back to his work; a placed block or a far fuse means nothing to him. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTntFleeTests {
    private static final int FUSE = 80, WATCH = 60;
    private static final double BEYOND_BLAST = 9, ONE_TICK = 1.0;

    private CompanionTntFleeTests() { }

    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void aLitTntThreeBlocksOffSendsHimBeyondItsBlastOnFoot(GameTestHelper h) {
        CompanionEntity c = rig(h, 16);
        PrimedTnt tnt = fuse(h, 19.5, 1, 16.5);
        float health = c.getHealth();
        watch(h, c, tnt, health, () -> h.assertTrue(c.distanceTo(tnt) >= BEYOND_BLAST, "Only " + String.format("%.1f", c.distanceTo(tnt)) + " blocks from the TNT"));
    }

    /** A corridor shut at the TNT's end: the only way out is the way back, step by step. */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void inACorridorHeWalksOutOfItsLength(GameTestHelper h) {
        for (int x = 13; x <= 25; x++) for (int y = 1; y <= 3; y++) for (int z = 15; z <= 17; z++)
            h.setBlock(new BlockPos(x, y, z), y == 3 || z != 16 || x == 25 ? Blocks.STONE : Blocks.AIR);
        CompanionEntity c = rig(h, 21);
        PrimedTnt tnt = fuse(h, 24.5, 1, 16.5);
        watch(h, c, tnt, c.getHealth(), () -> h.assertTrue(c.distanceTo(tnt) >= BEYOND_BLAST, "Only " + String.format("%.1f", c.distanceTo(tnt)) + " blocks down the corridor"));
    }

    /** No way out of a cell: he goes as far from it as the cell lets him and does not hang (the goal lets go of him with the fuse). */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void inASealedCellHeKeepsAsFarAsItAllowsAndDoesNotHang(GameTestHelper h) {
        for (int x = 12; x <= 20; x++) for (int y = 1; y <= 3; y++) for (int z = 15; z <= 17; z++)
            h.setBlock(new BlockPos(x, y, z), y == 3 || z != 16 || x == 12 || x == 20 ? Blocks.STONE : Blocks.AIR);
        CompanionEntity c = rig(h, 17);
        PrimedTnt tnt = fuse(h, 18.5, 1, 16.5);
        h.runAfterDelay(WATCH, () -> {
            h.assertTrue(c.isAlive() && c.distanceTo(tnt) >= 3.5, "Not as far as the cell lets him: " + c.distanceTo(tnt));
            tnt.discard();
            h.succeed();
        });
    }

    /** The order is the same one over the blast, and it goes on: he is on his way to the player again, not stopped (the player is east, the TNT between). */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 400)
    public static void afterTheBlastTheSameWorkGoesOn(GameTestHelper h) {
        CompanionEntity c = rig(h, 16);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        player.teleportTo(c.getX() + 15, c.getY(), c.getZ());
        h.assertTrue(c.startWork("come", "", 1).success(), "Come order refused");
        long id = c.activeWorkId();
        h.runAfterDelay(2, () -> {
            PrimedTnt tnt = fuse(h, 19.5, 1, 16.5);
            h.runAfterDelay(FUSE + 10, () -> {
                h.assertTrue(!tnt.isAlive(), "The TNT is still there");
                h.assertTrue(c.isAlive() && id != 0 && c.activeWorkId() == id, "The work was lost: " + c.activeWorkId() + " instead of " + id + ", " + c.getLastTaskResult());
                h.succeed();
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void aPlacedTntBlockAndAFuseFarAwayMeanNothingToHim(GameTestHelper h) {
        CompanionEntity c = rig(h, 16);
        h.setBlock(new BlockPos(19, 1, 16), Blocks.TNT);
        PrimedTnt far = fuse(h, 16.5 + 30, 1, 16.5);
        Vec3 start = c.position();
        h.runAfterDelay(WATCH, () -> {
            far.discard();
            h.assertTrue(c.position().distanceTo(start) < .5, "He moved " + c.position().distanceTo(start) + " blocks for nothing");
            h.succeed();
        });
    }

    /** Walks for sixty ticks: never a jump of more than a step in a tick, not hurt, and the check once they are over. */
    private static void watch(GameTestHelper h, CompanionEntity c, PrimedTnt tnt, float health, Runnable end) {
        Vec3[] last = {c.position()};
        long begun = h.getTick();
        h.onEachTick(() -> {
            h.assertTrue(c.position().distanceTo(last[0]) <= ONE_TICK, "Jumped " + c.position().distanceTo(last[0]) + " blocks in a tick");
            last[0] = c.position();
            if (h.getTick() - begun < WATCH) return;
            h.assertTrue(c.getHealth() >= health, "Hurt: " + c.getHealth());
            end.run();
            tnt.discard();
            h.succeed();
        });
    }

    private static PrimedTnt fuse(GameTestHelper h, double x, double y, double z) {
        PrimedTnt tnt = h.spawn(EntityType.TNT, new Vec3(x, y, z));
        tnt.setFuse(FUSE);
        return tnt;
    }

    private static CompanionEntity rig(GameTestHelper h, int x) {
        for (int bx = 0; bx < 32; bx++) for (int bz = 0; bz < 32; bz++) h.setBlock(new BlockPos(bx, 0, bz), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(c.getX() - 1, c.getY(), c.getZ() + 8);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setFollowing(false);
        c.setLifestyle(false, true);
        c.tickCount = 300;
        return c;
    }
}
