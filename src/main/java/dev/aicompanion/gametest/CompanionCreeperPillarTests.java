package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionPillar;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * A creeper below his own column (ticket 171). With a column of three, no fuse lit and nowhere to walk to, the flight does not hold
 * his legs and the descent he was asked for goes on; a lit fuse, a way out, a lower column or a creeper up at his level are as before.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCreeperPillarTests {
    private static final int SETTLE = 60, BEGUN_BY = 300, LIVES_FOR = 600, HELD_FOR = 400, ACTS_BY = 200, BLOWN_BY = 300;
    private static final int CAVE_Y = 8, CAVE_HEIGHT = 6, LEDGE_X = 4;
    private static final double WALKS = .25;
    private static final float UNHURT = 10, HURT = 10;

    private enum Place { OPEN, CORRIDOR, MOAT, ROOM }

    private CompanionCreeperPillarTests() { }

    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperBelowInADeadEndDoesNotKeepHimOnHisColumn(GameTestHelper h) { comesDown(h, Place.CORRIDOR); }

    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperBelowInASmallCaveDoesNotKeepHimOnHisColumn(GameTestHelper h) { comesDown(h, Place.ROOM); }

    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperBelowAColumnInAPitDoesNotKeepHimOnIt(GameTestHelper h) { comesDown(h, Place.MOAT); }

    /** With a way off the column the flight is as before: he leaves it for the creeper's sake with no descent asked for. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperBelowWithAWayOutIsStillWalkedAwayFrom(GameTestHelper h) {
        onColumn(h, Place.OPEN, 3, 2, (c, creeper, t) -> {
            h.assertTrue(c.isAlive(), "Died | " + report(c));
            if (c.getY() < creeper.getY() + 1) h.succeed();
            h.assertTrue(t < ACTS_BY, "He stays on the column with a way off it | " + report(c));
        });
    }

    /** A lit fuse below, column of three, nowhere to go: the guard still takes the turn, and the blast does not kill him. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseBelowHisColumnIsStillActedOn(GameTestHelper h) {
        onColumn(h, Place.CORRIDOR, 3, 2, (c, creeper, t) -> {
            if (t == SETTLE) creeper.ignite();
            h.assertTrue(c.isAlive() && c.getHealth() >= UNHURT, "Hurt by the blast: " + c.getHealth() + " | " + report(c));
            if (!creeper.isAlive() && (CompanionCreeperGuardTests.journal(c, "dash") || CompanionCreeperGuardTests.journal(c, "retreat_wall"))) h.succeed();
            h.assertTrue(t < SETTLE + BLOWN_BY, "The fuse was not acted on | " + report(c));
        });
    }

    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperThatLeavesLetsTheColumnComeDown(GameTestHelper h) {
        onColumn(h, Place.ROOM, 3, 2, (c, creeper, t) -> {
            if (t == SETTLE) { creeper.discard(); c.temporaryPillar().requestCleanup(); }
            if (t > SETTLE && !c.temporaryPillar().isActive()) h.succeed();
            h.assertTrue(t < SETTLE + BEGUN_BY, "The column is not taken down | " + report(c));
        });
    }

    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperBelowAColumnOfOneIsStillActedOn(GameTestHelper h) { lowColumn(h, 1); }

    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperBelowAColumnOfTwoIsStillActedOn(GameTestHelper h) { lowColumn(h, 2); }

    /** A creeper up on a ledge at the level of his feet could come at him: the flight holds him as before, though there is no way either. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperAtHisLevelStillHasTheFlight(GameTestHelper h) {
        onColumn(h, Place.CORRIDOR, 3, LEDGE_X, (c, creeper, t) -> {
            if (t == 0) {
                BlockPos ledge = new BlockPos(CENTER + LEDGE_X, CAVE_Y, CENTER);
                for (int up = 0; up < 3; up++) h.setBlock(ledge.above(up), Blocks.STONE);
                BlockPos top = h.absolutePos(ledge.above(3));
                creeper.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
            }
            // Hurt, so the creeper is not his to fight: the walk away, which holds his legs, is what he does about it.
            c.setHealth(HURT);
            if (t == SETTLE) c.temporaryPillar().requestCleanup();
            if (t < HELD_FOR) return;
            h.assertTrue(c.getTemporarySupportCount() == 3, "He came down with a creeper at his level | " + report(c));
            h.assertTrue(CompanionCreeperGuardTests.journal(c, "flee"), "The guard did not take the turn | " + report(c));
            h.succeed();
        });
    }

    private static void lowColumn(GameTestHelper h, int height) {
        onColumn(h, Place.ROOM, height, 2, (c, creeper, t) -> {
            if (t == 0) creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(WALKS);
            h.assertTrue(c.isAlive(), "Died | " + report(c));
            if (CompanionCreeperGuardTests.journal(c, "dash") || CompanionCreeperGuardTests.journal(c, "flee") || CompanionCreeperGuardTests.journal(c, "strike_first")) h.succeed();
            h.assertTrue(t < ACTS_BY, "The guard did not take the turn | " + report(c));
        });
    }

    /**
     * The descent asked for with the creeper below: it starts, and he stays alive for a while after or until the column is down or the
     * creeper gone. The creeper stands where he sees it from the top until he is off the top, then walks as any creeper: at two blocks it
     * lights, and that is the flight's as before (in a dead end it may hold him behind a wall for long).
     */
    private static void comesDown(GameTestHelper h, Place place) {
        long[] off = {-1};
        onColumn(h, place, 3, 2, (c, creeper, t) -> {
            if (t == SETTLE) c.temporaryPillar().requestCleanup();
            if (off[0] < 0 && c.getTemporarySupportCount() < 3) off[0] = t;
            if (off[0] >= 0) creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(WALKS);
            h.assertTrue(c.isAlive() && c.getHealth() >= UNHURT, "Hurt: " + c.getHealth() + " | " + report(c));
            h.assertTrue(off[0] >= 0 || t < BEGUN_BY, "He stands on the column | " + report(c));
            if (off[0] >= 0 && (t - off[0] >= LIVES_FOR || !c.temporaryPillar().isActive() || !creeper.isAlive())) h.succeed();
        });
    }

    private interface Each { void tick(CompanionEntity c, Creeper creeper, long since); }

    /**
     * He raises a column of this height with his own blocks; then a creeper that does not walk yet stands this many cells east of its foot,
     * and {@code each} is run every tick from then on.
     */
    private static void onColumn(GameTestHelper h, Place place, int height, int east, Each each) {
        mountain(h, false);
        int floor = place == Place.OPEN || place == Place.MOAT ? GROUND + 1 : CAVE_Y;
        int below = place == Place.MOAT ? GROUND - 2 : floor;
        if (place == Place.CORRIDOR) carve(h, 0, 8, 0, floor, CAVE_HEIGHT);
        if (place == Place.ROOM) carve(h, -1, 2, 1, floor, CAVE_HEIGHT);
        CompanionEntity c = rig(h, CENTER, floor, CENTER);
        c.setItem(6, new ItemStack(Items.STONE_SWORD));
        c.setFollowing(false);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        BlockPos far = h.absolutePos(new BlockPos(CENTER - 10, GROUND + 1, CENTER));
        player.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        Creeper[] creeper = {null};
        long[] up = {0};
        h.onEachTick(() -> {
            if (creeper[0] != null) { each.tick(c, creeper[0], h.getTick() - up[0]); return; }
            if (h.getTick() < 5) return;
            var outcome = c.temporaryPillar().tickUp(height);
            h.assertTrue(outcome != CompanionPillar.Outcome.FAILED, "SETUP: " + c.temporaryPillar().failureReason());
            if (outcome != CompanionPillar.Outcome.READY) return;
            // A pit three deeper than the floor he built from, round the column: too far down to drop.
            if (place == Place.MOAT) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = below; y <= GROUND; y++)
                if (x != 0 || z != 0) h.setBlock(new BlockPos(CENTER + x, y, CENTER + z), Blocks.AIR);
            up[0] = h.getTick();
            creeper[0] = h.spawn(EntityType.CREEPER, new BlockPos(CENTER + east, below, CENTER));
            creeper[0].setPersistenceRequired();
            creeper[0].getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            creeper[0].setTarget(c);
            each.tick(c, creeper[0], 0);
        });
    }

    private static void carve(GameTestHelper h, int west, int east, int side, int floor, int height) {
        for (int x = west; x <= east; x++) for (int z = -side; z <= side; z++) for (int y = 0; y < height; y++) h.setBlock(new BlockPos(CENTER + x, floor + y, CENTER + z), Blocks.AIR);
    }
}
