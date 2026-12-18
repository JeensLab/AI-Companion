package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The dragon at the exit portal: its wings hurt and throw whoever is near as it lands and takes off, its head hurts whoever is by it as it
 * sits (EnderDragon.knockBack, hurt). Oleg keeps clear of it while his player fights there. The portal is a corner of the arena.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonRamTests {
    private static final int PORTAL = 4;
    /** Its wings get so far from the portal's middle (17.6 in the live End). */
    private static final double WINGS = 17.6;

    /** Chunks outside the arena the dragon flies over, kept ticking for its flight. */
    private static final java.util.List<ChunkPos> FLIGHT = new java.util.ArrayList<>();

    // He looks for a dragon far round him: each test runs alone, and leaves no dragon to the next.
    private static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
    }
    @AfterBatch(batch = "ram_lands") public static void afterLands(ServerLevel level) { afterFlight(level); }
    @AfterBatch(batch = "ram_steps") public static void afterSteps(ServerLevel level) { afterFlight(level); }
    private static void afterFlight(ServerLevel level) {
        clean(level);
        FLIGHT.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        FLIGHT.clear();
    }
    @AfterBatch(batch = "ram_sits") public static void afterSits(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "ram_round") public static void afterRound(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "ram_order") public static void afterOrder(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "ram_wait") public static void afterWait(ServerLevel level) { clean(level); }

    /** A real landing, from where it begins one in the End: he is out from under the wings before it is down, unhurt, and says why once. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "ram_lands")
    public static void heIsOutFromUnderTheWingsBeforeTheDragonIsDown(GameTestHelper h) {
        arena(h);
        landing(h);
    }

    /** The same with the ground clear of it four steps up from the portal: he climbs them. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "ram_steps")
    public static void heClimbsOutFromUnderTheWingsUpFourSteps(GameTestHelper h) {
        arena(h);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++)
            for (int y = 1; y <= Math.min(4, Math.max(x, z) - PORTAL - 10); y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        landing(h);
    }

    private static void landing(GameTestHelper h) {
        CompanionEntity c = byThePortal(h);
        BlockPos corner = h.absolutePos(BlockPos.ZERO);
        for (int x = -32; x <= 80; x += 16) for (int z = -32; z <= 48; z += 16) FLIGHT.add(new ChunkPos(corner.offset(x, 0, z)));
        FLIGHT.forEach(chunk -> h.getLevel().setChunkForced(chunk.x, chunk.z, true));
        EnderDragon dragon = dragon(h, new Vec3(PORTAL + 45.5, 60, PORTAL + .5), EnderDragonPhase.LANDING, false);
        int[] told = {0}, serial = {c.autonomyLineSerial()};
        h.onEachTick(() -> {
            if (c.autonomyLineSerial() != serial[0]) { serial[0] = c.autonomyLineSerial(); if (c.autonomyLine().contains("Дракон садится")) told[0]++; }
            if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt " + away(h, c) + " blocks from the portal, the dragon at " + dragon.position());
        });
        h.succeedWhen(() -> {
            h.assertTrue(dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.SITTING_SCANNING, "Not down yet: " + dragon.position());
            h.assertTrue(away(h, c) > WINGS, "Only " + away(h, c) + " blocks from the portal");
            h.assertTrue(told[0] == 1, "Said why " + told[0] + " times");
        });
    }

    /** It sits with its head toward him: he goes round behind it, where it does not take off to, waits there, and is back with the player once it is gone. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "ram_sits")
    public static void heWaitsBehindTheSittingDragonAndComesBackOnceItIsGone(GameTestHelper h) {
        arena(h);
        CompanionEntity c = byThePortal(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        EnderDragon dragon = dragon(h, new Vec3(PORTAL + .5, 2, PORTAL + .5), EnderDragonPhase.SITTING_SCANNING, true);
        // Its head to -x, +z: the arena along +x is behind it.
        dragon.setYRot(225);
        h.runAtTickTime(300, () -> {
            Vec3 from = c.position().subtract(portal(h));
            h.assertTrue(away(h, c) > WINGS, "Only " + away(h, c) + " blocks from the portal");
            h.assertTrue(from.z < from.x, "Before its head: " + from);
        });
        Vec3[] waits = {null};
        h.runAtTickTime(320, () -> waits[0] = c.position());
        h.runAtTickTime(420, () -> {
            h.assertTrue(c.position().distanceTo(waits[0]) < 1.5, "Pacing instead of waiting: " + waits[0] + " to " + c.position());
            dragon.discard();
        });
        h.succeedWhen(() -> h.assertTrue(dragon.isRemoved() && c.distanceTo(player) < 6, "Not back with the player: " + c.distanceTo(player)));
    }

    /** The player on the far side: he goes round the dragon to them and does not stop at its edge time and again to step out. */
    @GameTest(template = "tall_tree", timeoutTicks = 700, batch = "ram_round")
    public static void heGoesRoundTheSittingDragonWithoutTurningBack(GameTestHelper h) {
        arena(h);
        CompanionEntity c = byThePortal(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        Vec3 here = h.absoluteVec(new Vec3(PORTAL + 22.5, 1, PORTAL - 3.5)), there = h.absoluteVec(new Vec3(PORTAL + .5, 1, PORTAL + 25.5));
        c.moveTo(here.x, here.y, here.z);
        player.teleportTo(there.x, there.y, there.z);
        // Its head to -x, -z: the arena is behind it.
        dragon(h, new Vec3(PORTAL + .5, 2, PORTAL + .5), EnderDragonPhase.SITTING_SCANNING, true).setYRot(315);
        double[] nearest = {Double.MAX_VALUE};
        h.onEachTick(() -> nearest[0] = Math.min(nearest[0], away(h, c)));
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceTo(player) < 6, "Not with the player: " + c.distanceTo(player));
            h.assertTrue(nearest[0] > 18, "Came within " + nearest[0] + " blocks of the portal");
        });
    }

    /** The player by the sitting dragon, the place to wait at nearest to him on a pillar he cannot get up: he waits at another, on the ground. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "ram_wait")
    public static void heWaitsForThePlayerWhereHeCanGetTo(GameTestHelper h) {
        arena(h);
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(PORTAL + 21, y, PORTAL), Blocks.BEDROCK);
        CompanionEntity c = byThePortal(h);
        Vec3 start = h.absoluteVec(new Vec3(PORTAL + 26.5, 1, PORTAL + .5));
        c.moveTo(start.x, start.y, start.z);
        // Its head to -x, +z: the arena along +x is behind it.
        dragon(h, new Vec3(PORTAL + .5, 2, PORTAL + .5), EnderDragonPhase.SITTING_SCANNING, true).setYRot(225);
        h.onEachTick(() -> {
            if (c.getY() > start.y + 1.5) h.fail("Up at " + c.position() + ", " + c.getLastTaskResult());
            if (c.taskActivity().startsWith("Выбирается")) h.fail("Self-rescue at " + c.position() + ", as if stuck on the way to wait");
        });
        // Long enough for the self-rescue, which would build him up to the place he cannot get to.
        h.runAtTickTime(300, () -> {
            h.assertTrue(c.position().distanceTo(start) > 3 && c.onGround(), "Not gone to wait: " + c.position());
            h.assertTrue(away(h, c) > WINGS && c.getNavigation().isDone(), "Still on the way, " + away(h, c) + " from the portal");
            h.succeed();
        });
    }

    /** The player's order comes first: called to the portal, he comes. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "ram_order")
    public static void calledByThePlayerAtThePortalHeComes(GameTestHelper h) {
        arena(h);
        CompanionEntity c = byThePortal(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        dragon(h, new Vec3(PORTAL + .5, 2, PORTAL + .5), EnderDragonPhase.SITTING_SCANNING, true).setYRot(225);
        boolean[] came = {false};
        h.runAtTickTime(300, () -> {
            h.assertTrue(away(h, c) > WINGS, "Only " + away(h, c) + " blocks from the portal");
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
        });
        h.onEachTick(() -> came[0] |= h.getTick() > 300 && c.distanceTo(player) <= 4);
        h.succeedWhen(() -> h.assertTrue(came[0], "Has not come: " + c.distanceTo(player) + ", " + c.getLastTaskResult()));
    }

    private static Vec3 portal(GameTestHelper h) { return h.absoluteVec(new Vec3(PORTAL + .5, 1, PORTAL + .5)); }

    private static double away(GameTestHelper h, CompanionEntity c) { return c.position().subtract(portal(h)).horizontalDistance(); }

    private static EnderDragon dragon(GameTestHelper h, Vec3 from, EnderDragonPhase<?> phase, boolean still) {
        Vec3 at = h.absoluteVec(from);
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.setNoAi(still);
        dragon.setFightOrigin(h.absolutePos(new BlockPos(PORTAL, 0, PORTAL)));
        // Its head toward -x, where the portal is for one that comes down.
        dragon.moveTo(at.x, at.y, at.z, 270, 0);
        dragon.getPhaseManager().setPhase(phase);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    /** Oleg with nothing on, following his player, both a few blocks from the portal. */
    private static CompanionEntity byThePortal(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), PORTAL + 3, 1, PORTAL + 5);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(PORTAL + 5, 1, PORTAL + 3));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setFollowing(true);
        return c;
    }

    /** Bedrock, which the dragon does not break, and air over it. */
    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 48; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
    }
}
