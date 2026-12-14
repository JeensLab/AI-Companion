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
    private static final int FUSE = 80, WATCH = 60, EPISODE = 160, SEARCH_BUDGET = 2048 * 3;
    private static final double BEYOND_BLAST = 9, ONE_TICK = 1.0;

    private CompanionTntFleeTests() { }

    /** The TNT is let blow: he is beyond it after sixty ticks, on foot (no jump of more than a step in a tick), and the blast does not touch him. */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void aLitTntThreeBlocksOffSendsHimBeyondItsBlastOnFoot(GameTestHelper h) {
        CompanionEntity c = rig(h, 16);
        PrimedTnt tnt = fuse(h, 19.5, 1, 16.5);
        float health = c.getHealth();
        noJumps(h, c);
        h.runAfterDelay(WATCH, () -> h.assertTrue(c.distanceTo(tnt) >= BEYOND_BLAST, "Only " + String.format("%.1f", c.distanceTo(tnt)) + " blocks from the TNT"));
        h.runAfterDelay(FUSE + 10, () -> {
            h.assertTrue(!tnt.isAlive() && c.isAlive() && c.getHealth() >= health, "Hurt by the blast: " + c.getHealth() + " of " + health);
            h.succeed();
        });
    }

    /** A corridor shut at the TNT's end: the only way out is the way back, step by step. */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void inACorridorHeWalksOutOfItsLength(GameTestHelper h) {
        for (int x = 13; x <= 25; x++) for (int y = 1; y <= 3; y++) for (int z = 15; z <= 17; z++)
            h.setBlock(new BlockPos(x, y, z), y == 3 || z != 16 || x == 25 ? Blocks.STONE : Blocks.AIR);
        CompanionEntity c = rig(h, 21);
        PrimedTnt tnt = fuse(h, 24.5, 1, 16.5);
        noJumps(h, c);
        h.runAfterDelay(WATCH, () -> {
            h.assertTrue(c.distanceTo(tnt) >= BEYOND_BLAST, "Only " + String.format("%.1f", c.distanceTo(tnt)) + " blocks down the corridor");
            tnt.discard();
            h.succeed();
        });
    }

    /** A shut room with no way out of the blast: he goes as far as it lets him and, the fuse long, lets go of the turn at the cap and is not hurt. */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 400)
    public static void inASealedRoomHeKeepsAsFarAsItAllowsAndDoesNotHang(GameTestHelper h) {
        for (int x = 12; x <= 20; x++) for (int y = 1; y <= 3; y++) for (int z = 15; z <= 17; z++)
            h.setBlock(new BlockPos(x, y, z), y == 3 || z != 16 || x == 12 || x == 20 ? Blocks.STONE : Blocks.AIR);
        CompanionEntity c = rig(h, 17);
        PrimedTnt tnt = fuse(h, 18.5, 1, 16.5);
        tnt.setFuse(300);
        float health = c.getHealth();
        h.runAfterDelay(WATCH, () -> h.assertTrue(c.isAlive() && c.distanceTo(tnt) >= 3.5, "Not as far as the room lets him: " + c.distanceTo(tnt)));
        h.runAfterDelay(EPISODE + 20, () -> {
            h.assertTrue(c.isAlive() && c.getHealth() >= health && c.distanceTo(tnt) >= 3.5, "After the cap: " + c.distanceTo(tnt) + ", health " + c.getHealth());
            tnt.discard();
            h.succeed();
        });
    }

    /**
     * The player stands five blocks from the TNT and the order is to come to him: he flees once, stays beyond the blast till it blows (the
     * work does not walk him back, nor flee start again), and then goes on to the player: the same order, and nearer to him.
     */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 400)
    public static void afterTheBlastTheSameWorkGoesOnAndHeStaysBeyondItTillThen(GameTestHelper h) {
        CompanionEntity c = rig(h, 16);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        player.teleportTo(c.getX() + 12, c.getY(), c.getZ());
        h.assertTrue(c.startWork("come", "", 1).success(), "Come order refused");
        long id = c.activeWorkId();
        PrimedTnt[] tnt = new PrimedTnt[1];
        double[] before = {0};
        long[] begun = {0};
        h.runAfterDelay(2, () -> {
            tnt[0] = fuse(h, 23.5, 1, 16.5);
            begun[0] = h.getTick();
        });
        h.onEachTick(() -> {
            if (tnt[0] == null || !tnt[0].isAlive()) return;
            long since = h.getTick() - begun[0];
            if (since >= 40) h.assertTrue(c.distanceTo(tnt[0]) >= BEYOND_BLAST - .5, "Walked back to " + String.format("%.1f", c.distanceTo(tnt[0])) + " blocks from the TNT at " + since);
            if (since == FUSE - 2) before[0] = c.distanceTo(player);
        });
        h.runAfterDelay(FUSE + 40, () -> {
            h.assertTrue(c.isAlive() && id != 0 && c.activeWorkId() == id, "The work was lost: " + c.activeWorkId() + " instead of " + id + ", " + c.getLastTaskResult());
            h.assertTrue(c.distanceTo(player) < before[0] - 4, "The work did not go on: " + c.distanceTo(player) + " from the player, " + before[0] + " at the blast");
            h.succeed();
        });
    }

    /** A cave of his own, stone all round: a choice is a couple of searches (the cells are counted), the same on every replan. */
    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void inAClosedStoneCaveEachReplanCostsAtMostTwoSearches(GameTestHelper h) {
        for (int x = 4; x <= 28; x++) for (int y = 1; y <= 8; y++) for (int z = 4; z <= 28; z++)
            h.setBlock(new BlockPos(x, y, z), Math.abs(x - 16) <= 3 && Math.abs(z - 16) <= 3 && y <= 2 ? Blocks.AIR : Blocks.STONE);
        CompanionEntity c = rig(h, 16);
        PrimedTnt tnt = fuse(h, 18.5, 1, 16.5);
        var nav = (dev.aicompanion.entity.CompanionNavigation) c.getNavigation();
        long[] most = {0}, last = {nav.meter().nodes()}, total = {0};
        h.onEachTick(() -> {
            long now = nav.meter().nodes();
            most[0] = Math.max(most[0], now - last[0]);
            total[0] += now - last[0];
            last[0] = now;
        });
        h.runAfterDelay(WATCH, () -> {
            tnt.discard();
            System.out.println("TNT_FLEE_COST cave: most " + most[0] + " cells in a tick, " + total[0] + " in " + WATCH + " ticks");
            h.assertTrue(most[0] <= 2 * SEARCH_BUDGET, "A tick searched " + most[0] + " cells");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "tnt_flee", timeoutTicks = 200)
    public static void aPlacedTntBlockAndAFuseFarAwayMeanNothingToHim(GameTestHelper h) {
        CompanionEntity c = rig(h, 1);
        h.setBlock(new BlockPos(4, 1, 16), Blocks.TNT);
        PrimedTnt far = fuse(h, 31.5, 1, 16.5);
        Vec3 start = c.position();
        h.runAfterDelay(WATCH, () -> {
            far.discard();
            h.assertTrue(c.position().distanceTo(start) < .5, "He moved " + c.position().distanceTo(start) + " blocks for nothing");
            h.succeed();
        });
    }

    /** Never a jump of more than a step in a tick: on foot, not teleported or thrown. */
    private static void noJumps(GameTestHelper h, CompanionEntity c) {
        Vec3[] last = {c.position()};
        h.onEachTick(() -> {
            h.assertTrue(c.position().distanceTo(last[0]) <= ONE_TICK, "Jumped " + c.position().distanceTo(last[0]) + " blocks in a tick");
            last[0] = c.position();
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
