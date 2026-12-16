package dev.aicompanion.gametest;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * A lit fuse where there is no way out of its blast, with no order: under rock he walls it out with blocks from his bag, in
 * water he swims off it. The wall is not set under the open sky nor by his house, and never where a run would do.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCreeperGuardTests {
    private static final int TUNNEL_Y = 10, BEND_LEG = 3, BEND_LENGTH = 12, DEAD_END_LENGTH = 8, DEAD_END_CREEPER = 3, BLAST_TICKS = 200;
    private static final int TRENCH_LENGTH = 8, FUSE_SETTLED = 100, BAG_OF_COBBLESTONE = 128, ROOM = 6, ROOM_HEIGHT = 4, LIGHT_WAIT = 400, TAKEN_DOWN = 300, SWUM_OFF = 3, HELD_FOR = 150, AFTER_DOWN = 600;
    /** A speed at which a run gains less than a block in twelve ticks, and how far he may drift from where the wall went up. */
    private static final double SLOW = .08, STAYED = .4;
    private static final float UNHURT = 10, WALLED = 4, SWUM_THROUGH = 4;

    private CompanionCreeperGuardTests() { }

    /** Stone all round him: a tunnel one block wide with a bend two blocks off and a lit fuse at his back. Round the corner the blast cannot reach: he runs, and sets no block. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseAtHisBackInATunnelWithABendIsLeftAroundTheCorner(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= BEND_LEG; x++) bore(h, x, 0);
        for (int z = 1; z <= BEND_LENGTH; z++) bore(h, BEND_LEG, -z);
        place(c, cell(h, 1, 0));
        Creeper creeper = creeper(h, cell(h, 0, 0));
        creeper.ignite();
        survivesTheBlast(h, c, creeper, () -> {
            h.assertTrue(!creeper.isAlive() || count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE, "He set a wall where a run would do | " + report(c));
            return true;
        });
    }

    /**
     * A dead end: nowhere to go and the creeper three blocks off with its fuse lit. He shuts the way with blocks from the bag, and the blast
     * does not reach him. The blocks are his own (the bag is that much lighter).
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseInADeadEndIsShutOutWithBlocks(GameTestHelper h) { deadEnd(h, false); }

    /**
     * The same dead end, the player on the roof above and behind him (twelve blocks off: on the surface, not in the tunnel), and a building
     * of the player's fourteen blocks off, in whose zone of sixteen the dead end lies (in a live world the player has built somewhere nearby): the
     * building is not by the wall, and he sets it all the same.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseInADeadEndWithTheZoneOfAFarBuildingIsShutOutWithBlocks(GameTestHelper h) { deadEnd(h, true); }

    /** The same dead end with the switch «Стенка от крипера» off: no block leaves his bag, he strikes as before. Without the check of the switch the wall goes up. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void switchedOffNoWallIsSetInADeadEnd(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        c.setCreeperWall(false);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        place(c, cell(h, 0, 0));
        Creeper creeper = creeper(h, cell(h, DEAD_END_CREEPER, 0));
        creeper.ignite();
        long begun = h.getTick();
        h.onEachTick(() -> {
            h.assertTrue(setInTheTunnel(h) == 0 && count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE,
                    "A wall went up with the switch off: " + count(c, Items.COBBLESTONE) + " cobblestone left of " + BAG_OF_COBBLESTONE + " | " + report(c));
            if (!creeper.isAlive() || h.getTick() - begun >= FUSE_SETTLED) h.succeed();
        });
    }

    /**
     * The wall is up in the dead end and a blast knocks both its blocks out, each dropping its cobblestone two blocks down the tunnel, out of
     * his touch (a creeper blast drops a block now and then): the drops are his and come back to the bag, the cells are forgotten, and his
     * wall is kept in his save while it stands. Without the pick-up the cobblestone lies there and the bag stays two short.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallKnockedOutByABlastIsPickedUpFromTheFloor(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        place(c, cell(h, 0, 0));
        Creeper creeper = creeper(h, cell(h, DEAD_END_CREEPER, 0));
        creeper.ignite();
        long begun = h.getTick();
        long[] blasted = {-1};
        h.onEachTick(() -> {
            String trace = " | walls " + setInTheTunnel(h) + ", cobblestone " + count(c, Items.COBBLESTONE) + " of " + BAG_OF_COBBLESTONE + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            long now = h.getTick() - begun;
            if (blasted[0] < 0) {
                h.assertTrue(now < BLAST_TICKS, "No wall was set" + trace);
                if (setInTheTunnel(h) < 2) return;
                net.minecraft.nbt.CompoundTag save = c.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                h.assertTrue(save.getLongArray("CreeperWall").length == 2, "The standing wall is not in his save" + trace);
                creeper.discard();
                for (int x = 0; x <= DEAD_END_LENGTH; x++) for (int up = 0; up < 2; up++)
                    if (h.getLevel().getBlockState(cell(h, x, up, 0)).is(Blocks.COBBLESTONE)) h.getLevel().destroyBlock(cell(h, x, up, 0), true);
                BlockPos down = cell(h, 3, 0);
                for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(cell(h, 1, 0)).inflate(2)))
                    drop.teleportTo(down.getX() + .5, down.getY(), down.getZ() + .5);
                blasted[0] = now;
                return;
            }
            h.assertTrue(now - blasted[0] < TAKEN_DOWN, "The knocked-out blocks are not back in the bag " + (now - blasted[0]) + " ticks after the blast" + trace);
            if (count(c, Items.COBBLESTONE) < BAG_OF_COBBLESTONE) return;
            h.assertTrue(!c.saveWithoutId(new net.minecraft.nbt.CompoundTag()).contains("CreeperWall"), "The wall is gone but still in his save" + trace);
            h.succeed();
        });
    }

    private static void deadEnd(GameTestHelper h, boolean farBuilding) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        if (farBuilding) {
            // Forty-five blocks of cobblestone set down by the player, as the game tells it, with the middle fourteen blocks off.
            for (int x = 0; x <= DEAD_END_LENGTH; x++) for (int z = 12; z <= 16; z++) placedByPlayer(h, c, cell(h, x, 0, z), Blocks.COBBLESTONE);
            ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
            BlockPos roof = cell(h, 6, 11, 0);
            player.teleportTo(roof.getX() + .5, roof.getY(), roof.getZ() + .5);
        }
        place(c, cell(h, 0, 0));
        Creeper creeper = creeper(h, cell(h, DEAD_END_CREEPER, 0));
        creeper.ignite();
        int[] set = {0};
        survivesTheBlast(h, c, creeper, () -> {
            if (!creeper.isAlive()) return set[0] > 0;
            set[0] = setInTheTunnel(h);
            h.assertTrue(count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE - set[0], "The wall did not come out of his bag: " + set[0] + " set, " + count(c, Items.COBBLESTONE) + " left");
            return set[0] > 0;
        });
    }

    /**
     * Run r314159-d3/retreat (and q314159-d3 at the same spot): in an underground lake a creeper came up beside him. The way out goes over
     * floor, and water has none, so there was no way and no wall; three blows were struck, a fourth was too late, dead at sixteen health.
     * In water up to the knee, a lit fuse a block off at the dead end: he wades off, and the blast does not reach him.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseBesideHimInWaterIsWadedOffFrom(GameTestHelper h) { inWater(h, 1, 0); }

    /** The same water with his back to the dead end and the creeper on the way out: no swim into the rock (the old blow saves him: no wall is set in water). */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseInWaterWithHisBackToRockIsNotSwumInto(GameTestHelper h) { inWater(h, 0, 1); }

    private static void inWater(GameTestHelper h, int his, int its) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) {
            bore(h, x, 0);
            h.getLevel().setBlock(cell(h, x, 0), Blocks.WATER.defaultBlockState(), 2 | 16);
        }
        place(c, cell(h, his, 0));
        Creeper creeper = creeper(h, cell(h, its, 0));
        creeper.ignite();
        // Alive is the measure of the swim: a blast a block off kills (the blow or the wall is what the old order had), four blocks off it leaves him half.
        survivesTheBlast(h, c, creeper, SWUM_THROUGH, () -> {
            h.assertTrue(count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE, "He set a wall in the water | " + report(c));
            return his == 0 || rel(h, c.blockPosition()).getX() >= CENTER + his + SWUM_OFF;
        });
    }

    /**
     * A dead end of the open ground, a creeper with a lit fuse three blocks off: a wall of blocks there would stay in the world for good,
     * nobody takes it out. He has the sword to strike with; the cobblestone stays in his bag.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void setsNoWallOnTheOpenGroundWhenAFuseIsLit(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= TRENCH_LENGTH; x++) for (int y = GROUND - 2; y <= GROUND; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(CENTER + x, y, CENTER)), Blocks.AIR.defaultBlockState(), 2 | 16);
        BlockPos stand = h.absolutePos(new BlockPos(CENTER, GROUND - 2, CENTER));
        ownerAway(h, c);
        place(c, stand);
        // The light thread is waited for at the end of a tick (CompanionTestLight): asked at once, it may have darkened the rock and not yet lit the trench.
        h.runAfterDelay(1, () -> h.assertTrue(h.getLevel().canSeeSky(stand), "SETUP: the trench is roofed"));
        creeper(h, h.absolutePos(new BlockPos(CENTER + DEAD_END_CREEPER, GROUND - 2, CENTER))).ignite();
        setsNoBlock(h, c);
    }

    /** The same dead end under rock as the one he walls out, but it is his home (the player named it): no wall of cobblestone is left standing in the house. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void setsNoWallByHisHouseWhenAFuseIsLit(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        BlockPos home = cell(h, 0, 0), above = player.blockPosition();
        player.teleportTo(home.getX() + .5, home.getY(), home.getZ() + .5);
        CompanionActionResult named = CompanionEvents.executeAction(player, "set_home", "", 1);
        h.assertTrue(named.status() != CompanionActionResult.Status.FAILED, "SETUP: home not named: " + named.message());
        player.teleportTo(above.getX() + .5, above.getY(), above.getZ() + .5);
        place(c, home);
        creeper(h, cell(h, DEAD_END_CREEPER, 0)).ignite();
        setsNoBlock(h, c);
    }

    /**
     * Stuck where he stands (two zombies' blows in turn kept him in the air in run ct52 20261031 void-4, and the creeper blew two and a half
     * blocks off), a lit creeper with its full health two blocks off in a room under rock: there is a way out, but the run gains nothing on
     * the creeper, so a wall goes up between them, and the blast costs him little.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseWithTheRunGoingNowhereIsWalledOut(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -ROOM; x <= ROOM; x++) for (int z = -ROOM; z <= ROOM; z++) for (int up = 0; up < ROOM_HEIGHT; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        // A wall at the creeper's back, so that no blow throws it off.
        for (int up = 0; up < 2; up++) h.getLevel().setBlock(cell(h, 3, up, 0), Blocks.STONE.defaultBlockState(), 2 | 16);
        place(c, cell(h, 0, 0));
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Creeper creeper = creeper(h, cell(h, 2, 0));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        float[] before = {c.getHealth()};
        long begun = h.getTick();
        h.onEachTick(() -> {
            String trace = " | creeper " + (creeper.isAlive() ? "fuse " + String.format("%.2f", creeper.getSwelling(0)) : "gone") + "; he: health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (creeper.isAlive()) {
                h.assertTrue(h.getTick() - begun < BLAST_TICKS, "The lit creeper never blew" + trace);
                before[0] = c.getHealth();
                return;
            }
            h.assertTrue(before[0] - c.getHealth() < WALLED, "The blast cost him " + (before[0] - c.getHealth()) + trace);
            h.assertTrue(journal(c, "retreat_path") && journal(c, "retreat_wall"), "The wall was not the answer to a run that went nowhere (a way was not found, or no wall came) | " + trace);
            h.succeed();
        });
    }

    /** A pond two deep under the open sky: the water takes the light down a step, so "no sky above" held there. A wall in it would stay for good; he swims off. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseInAPondUnderTheOpenSkyIsSwumOffNotWalled(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        trench(h);
        for (int x = 0; x <= TRENCH_LENGTH; x++) for (int y = GROUND - 2; y <= GROUND - 1; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(CENTER + x, y, CENTER)), Blocks.WATER.defaultBlockState(), 2 | 16);
        BlockPos stand = h.absolutePos(new BlockPos(CENTER + 3, GROUND - 2, CENTER));
        litAfterTheLightSettles(h, c, stand, h.absolutePos(new BlockPos(CENTER + 1, GROUND - 2, CENTER)), "the water does not dim the sky");
    }

    /** A dry trench of the open ground with one block of leaves three blocks over him: the leaves dim the sky by a step, and no one calls that a roof. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitFuseUnderALeafInTheOpenIsNotWalledOut(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        trench(h);
        h.getLevel().setBlock(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true), 2 | 16);
        BlockPos stand = h.absolutePos(new BlockPos(CENTER, GROUND - 2, CENTER));
        ownerAway(h, c);
        litAfterTheLightSettles(h, c, stand, h.absolutePos(new BlockPos(CENTER + DEAD_END_CREEPER, GROUND - 2, CENTER)), "the leaf does not dim the sky");
    }

    /** A waterlogged candle on the cell of the wall: a block of the player's that holds water is no air. It stays, and the cobblestone stays in the bag. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallDoesNotReplaceABlockHoldingWater(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        BlockPos candle = cell(h, 1, 0);
        h.getLevel().setBlock(candle, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true), 2 | 16);
        place(c, cell(h, 0, 0));
        Creeper creeper = creeper(h, cell(h, DEAD_END_CREEPER, 0));
        creeper.ignite();
        h.onEachTick(() -> {
            if (!creeper.isAlive()) h.succeed();
            h.assertTrue(h.getLevel().getBlockState(candle).is(Blocks.CANDLE) && count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE, "The wall took the candle's cell | " + report(c));
        });
    }

    /** The same dead end in a house of planks, with no home named: a building of the player's, and a wall of his in it would stay for good. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void setsNoWallInABuildingOfThePlayer(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -2; x <= DEAD_END_LENGTH + 2; x++) for (int z = -2; z <= 2; z++) for (int up = -2; up <= 3; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.OAK_PLANKS.defaultBlockState(), 2 | 16);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        place(c, cell(h, 0, 0));
        creeper(h, cell(h, DEAD_END_CREEPER, 0)).ignite();
        setsNoBlock(h, c);
    }

    /**
     * A tunnel, the exit behind him, he is stuck, the player stands in it two blocks on and the creeper lit beside the player: a wall between him
     * and the player would shut the player off from the exit while the fuse burns on him.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void setsNoWallBetweenThePlayerAndTheWayOut(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -ROOM + 1; x <= 0; x++) for (int z = -2; z <= 2; z++) for (int up = 0; up < ROOM_HEIGHT; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int x = 1; x <= DEAD_END_LENGTH + 4; x++) bore(h, x, 0);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        BlockPos at = cell(h, 5, 0);
        place(c, cell(h, 3, 0));
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        Creeper creeper = creeper(h, cell(h, 6, 0));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        setsNoBlock(h, c);
    }

    /**
     * A room under rock with rock at his back, the lit creeper three blocks off: the way out goes sideways, and a run along a wall gains under a
     * block on the creeper in six ticks, but it is a run all the same. He runs, sets no block, and is not hurt.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aRunAlongAWallIsNotTakenForOneGoingNowhere(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_CREEPER; x++) for (int z = -2 * ROOM; z <= 2 * ROOM; z++) for (int up = 0; up < ROOM_HEIGHT; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        place(c, cell(h, 0, 0));
        Creeper creeper = creeper(h, cell(h, 3, 0));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        survivesTheBlast(h, c, creeper, () -> {
            h.assertTrue(count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE, "He walled a run that was going somewhere | " + report(c));
            return true;
        });
    }

    /**
     * A normal hiss goes out when the creeper loses its sight of him, and the wall cuts exactly that: no blast, the wall stands, the creeper
     * outside. The fuse is out and the creeper stays outside with its AI off, so it cannot light and does not hold the wall (one with its AI on does, see
     * {@link #aWallIsHeldWhileALiveUnlitCreeperStandsBehindIt}): the wall comes down after the quiet time and its blocks are back in the bag.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallThatPutOutTheFuseIsTakenDownAndPickedUp(GameTestHelper h) { takenDown(h, false); }

    /** The same with the creeper gone (killed, or wandered off) behind the wall. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallWithTheCreeperGoneIsTakenDownAndPickedUp(GameTestHelper h) { takenDown(h, true); }

    private static void takenDown(GameTestHelper h, boolean gone) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        place(c, cell(h, 0, 0));
        Creeper creeper = creeper(h, cell(h, 2, 0));
        creeper.setTarget(c);
        long begun = h.getTick();
        long[] raised = {-1};
        h.onEachTick(() -> {
            String trace = " | " + (creeper.isAlive() ? "creeper alive, fuse " + creeper.getSwellDir() : "creeper gone") + ", walls " + setInTheTunnel(h) + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            long now = h.getTick() - begun;
            if (raised[0] < 0) {
                h.assertTrue(now < BLAST_TICKS, "No wall was set" + trace);
                if (setInTheTunnel(h) < 2 || !creeper.isAlive()) return;
                // Still standing before the fuse has gone out: the wall is held, not taken down under a burning fuse.
                if (creeper.getSwellDir() > 0) return;
                raised[0] = now;
                if (gone) creeper.discard(); else creeper.setNoAi(true);
            }
            boolean standing = setInTheTunnel(h) > 0 || count(c, Items.COBBLESTONE) < BAG_OF_COBBLESTONE;
            h.assertTrue(!standing || now - raised[0] < TAKEN_DOWN, "The wall still stands, or its blocks are not back in the bag, " + (now - raised[0]) + " ticks after the fuse went out: "
                    + count(c, Items.COBBLESTONE) + " of " + BAG_OF_COBBLESTONE + trace);
            if (standing) return;
            h.succeed();
        });
    }

    /**
     * Series t123c-1 08.12: the fuse went out behind the wall, the creeper stood two or three blocks off it, unlit, and after the quiet time the
     * wall came down; the creeper lit at once. A dead end, a creeper that lights at him by itself: once the wall has put the fuse out, it is
     * not taken down while the creeper is alive behind it, long past the quiet time.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallIsHeldWhileALiveUnlitCreeperStandsBehindIt(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        Creeper creeper = deadEndWithACreeperOnHim(h, c);
        long[] out = {-1};
        h.onEachTick(() -> {
            String trace = " | creeper " + (creeper.isAlive() ? "alive, fuse " + creeper.getSwellDir() + ", " + String.format("%.1f", creeper.distanceTo(c)) + " blocks" : "gone") + ", walls " + setInTheTunnel(h) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(creeper.isAlive(), "The creeper died or blew" + trace);
            if (out[0] < 0) {
                if (setInTheTunnel(h) >= 2 && creeper.getSwellDir() <= 0) out[0] = h.getTick();
                return;
            }
            h.assertTrue(setInTheTunnel(h) >= 2, "The wall was taken down " + (h.getTick() - out[0]) + " ticks after the fuse went out, with the creeper alive behind it" + trace);
            if (h.getTick() - out[0] >= HELD_FOR) h.succeed();
        });
    }

    /** The same with the creeper there for ever: a wall is no home, it is taken down at last, after the ceiling of the hold (the creeper lights at him again then, which is not the test's concern). */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallWithAnUnlitCreeperStillBehindItIsTakenDownAtLast(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        Creeper creeper = deadEndWithACreeperOnHim(h, c);
        long[] out = {-1};
        h.onEachTick(() -> {
            String trace = " | creeper " + (creeper.isAlive() ? "alive, fuse " + creeper.getSwellDir() : "gone") + ", walls " + setInTheTunnel(h) + ", bag " + count(c, Items.COBBLESTONE) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (out[0] < 0) {
                if (setInTheTunnel(h) >= 2 && creeper.getSwellDir() <= 0) out[0] = h.getTick();
                return;
            }
            h.assertTrue(creeper.isAlive(), "The creeper is gone, not what the test is about" + trace);
            if (setInTheTunnel(h) == 0) h.succeed();
            h.assertTrue(h.getTick() - out[0] < TAKEN_DOWN * 2, "The wall still stands " + (h.getTick() - out[0]) + " ticks after the fuse went out" + trace);
        });
    }

    /**
     * Run full130 mobs 786023: a creeper lit right at him in a dead end stood in the cell of the wall, which went pending with no block set, and
     * he stood there "walled" until the blast. Now that is no wall: he strikes, and the wall goes up as the blow throws the creeper off the cell.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCreeperStandingInTheCellOfTheWallIsNoWall(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        place(c, cell(h, 0, 0));
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Creeper creeper = creeper(h, cell(h, 1, 0));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        long begun = h.getTick();
        boolean[] set = {false};
        h.onEachTick(() -> {
            String trace = " | creeper " + (creeper.isAlive() ? "alive, fuse " + String.format("%.2f", creeper.getSwelling(0)) : "gone") + ", walls " + setInTheTunnel(h) + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (setInTheTunnel(h) > 0) set[0] = true;
            if (!creeper.isAlive()) {
                h.assertTrue(set[0], "No block of the wall was set before the blast" + trace);
                h.succeed();
                return;
            }
            h.assertTrue(h.getTick() - begun < BLAST_TICKS, "The creeper never blew" + trace);
        });
    }

    /**
     * The wall stands, nothing is behind it, and an unlit creeper stands on his own side in plain sight (its speed nought, so that it never
     * lights): the wall is not held for that one, it is taken down after the quiet time, not after the ceiling.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallIsNotHeldForAnUnlitCreeperInHisSight(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -ROOM; x <= ROOM; x++) for (int z = -ROOM; z <= ROOM; z++) for (int up = 0; up < ROOM_HEIGHT; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int up = 0; up < 2; up++) h.getLevel().setBlock(cell(h, 3, up, 0), Blocks.STONE.defaultBlockState(), 2 | 16);
        place(c, cell(h, 0, 0));
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW);
        Creeper first = creeper(h, cell(h, 2, 0));
        first.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        first.ignite();
        long[] raised = {-1};
        h.onEachTick(() -> {
            String trace = " | walls " + setInTheTunnel(h) + ", he at " + c.position() + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (raised[0] < 0) {
                if (setInTheTunnel(h) < 2) return;
                raised[0] = h.getTick();
                first.discard();
                Creeper second = creeper(h, cell(h, -4, 0));
                second.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                return;
            }
            if (setInTheTunnel(h) == 0) h.succeed();
            h.assertTrue(h.getTick() - raised[0] < HELD_FOR, "The wall still stands " + (h.getTick() - raised[0]) + " ticks after it was set, held for a creeper on his own side" + trace);
        });
    }

    /**
     * What follows the ceiling: the wall is taken down with the creeper still behind it, and the creeper, which has not given up the chase,
     * lights at him again: the wall goes up again at once (the fuse is lit for a tick or two), and the cycle repeats once per ceiling. He is alive
     * for a long while after.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterTheCeilingWithTheCreeperStillThereHeIsAlive(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        Creeper creeper = deadEndWithACreeperOnHim(h, c);
        long[] out = {-1}, down = {-1};
        h.onEachTick(() -> {
            String trace = " | creeper " + (creeper.isAlive() ? "alive, fuse " + creeper.getSwellDir() + ", " + String.format("%.1f", creeper.distanceTo(c)) + " blocks" : "gone") + ", walls " + setInTheTunnel(h) + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died " + (down[0] < 0 ? "before" : (h.getTick() - down[0]) + " ticks after") + " the wall was taken down" + trace);
            if (out[0] < 0) {
                if (setInTheTunnel(h) >= 2 && creeper.getSwellDir() <= 0) out[0] = h.getTick();
                return;
            }
            if (down[0] < 0) {
                if (setInTheTunnel(h) == 0) down[0] = h.getTick();
                return;
            }
            // A creeper that does not give up the chase (a vanilla one drops a target it has not seen for some sixty ticks).
            if (creeper.isAlive()) creeper.setTarget(c);
            if (!creeper.isAlive() || h.getTick() - down[0] >= AFTER_DOWN) h.succeed();
        });
    }

    /** A dead end of the tunnel, the creeper two blocks off it lights its fuse by itself: with no way out the wall goes up and puts the fuse out. */
    private static Creeper deadEndWithACreeperOnHim(GameTestHelper h, CompanionEntity c) {
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        place(c, cell(h, 0, 0));
        Creeper creeper = creeper(h, cell(h, 2, 0));
        creeper.setTarget(c);
        return creeper;
    }

    /**
     * Stuck where he stands, the creeper lit three blocks off, and a slow run (it gains nothing): the wall goes up and he stays behind it. He does
     * not take the next step of the run out from behind it, and no second pair is set at the next stand.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aWallRaisedForAStalledRunIsHeldBehind(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -ROOM; x <= ROOM; x++) for (int z = -ROOM; z <= ROOM; z++) for (int up = 0; up < ROOM_HEIGHT; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int up = 0; up < 2; up++) h.getLevel().setBlock(cell(h, 3, up, 0), Blocks.STONE.defaultBlockState(), 2 | 16);
        place(c, cell(h, 0, 0));
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW);
        Creeper creeper = creeper(h, cell(h, 2, 0));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        long begun = h.getTick();
        net.minecraft.world.phys.Vec3[] behind = {null};
        h.onEachTick(() -> {
            String trace = " | creeper " + (creeper.isAlive() ? "alive" : "gone") + ", he at " + c.position() + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(count(c, Items.COBBLESTONE) >= BAG_OF_COBBLESTONE - 2, "More than the one pair was set: " + (BAG_OF_COBBLESTONE - count(c, Items.COBBLESTONE)) + " blocks" + trace);
            if (behind[0] == null && count(c, Items.COBBLESTONE) < BAG_OF_COBBLESTONE) behind[0] = c.position();
            if (behind[0] != null) h.assertTrue(c.position().distanceTo(behind[0]) < STAYED, "He left the cover of the wall for the next step of the run: " + c.position().distanceTo(behind[0]) + " blocks" + trace);
            if (creeper.isAlive()) { h.assertTrue(h.getTick() - begun < BLAST_TICKS, "The creeper never blew" + trace); return; }
            h.assertTrue(count(c, Items.COBBLESTONE) < BAG_OF_COBBLESTONE, "No wall was set" + trace);
            h.succeed();
        });
    }

    /**
     * Run b2f-s1031b/descent: a cave of seven creepers at y 46. A wall went up against one, he held behind it, and two more lit their fuses
     * on his own side of it while he stood: dead at full health. The same room, the wall up against the first one (his legs free again), and a
     * second creeper lit two blocks off on the open side: the wall is no cover from that one, and he does not stand there for its blast.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aFuseLitOnHisOwnSideOfTheWallIsNotHeldThrough(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -ROOM; x <= ROOM; x++) for (int z = -ROOM; z <= ROOM; z++) for (int up = 0; up < ROOM_HEIGHT; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int up = 0; up < 2; up++) h.getLevel().setBlock(cell(h, 3, up, 0), Blocks.STONE.defaultBlockState(), 2 | 16);
        place(c, cell(h, 0, 0));
        double speed = c.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue();
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW);
        Creeper first = creeper(h, cell(h, 2, 0));
        first.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        first.ignite();
        long begun = h.getTick();
        Creeper[] second = {null};
        h.onEachTick(() -> {
            String trace = " | second " + (second[0] == null ? "not yet" : second[0].isAlive() ? "fuse " + String.format("%.2f", second[0].getSwelling(0)) : "gone")
                    + ", he at " + c.position() + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(h.getTick() - begun < 2 * BLAST_TICKS, "Neither creeper blew" + trace);
            if (second[0] == null) {
                if (count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE) return;
                // The first one stays behind the wall and does not blow it down: only the fuse on his own side burns.
                first.discard();
                c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
                second[0] = creeper(h, cell(h, -2, 0));
                second[0].getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                second[0].ignite();
                return;
            }
            if (second[0].isAlive()) return;
            h.assertTrue(c.getHealth() > UNHURT, "The blast on his own side of the wall cost him " + (c.getMaxHealth() - c.getHealth()) + trace);
            h.succeed();
        });
    }

    /**
     * Series r4 20261031 lava (74cac3f6): five creepers in an open cave, a wall of his against one, held behind it «retreat_held» at full
     * health, and a creeper two and a half blocks off on his side blew: dead. A wall of one pillar is no cover from a creeper that walks round
     * it. The same room, the wall up against the first one, and that same creeper then two blocks off on the open side with its fuse lit
     * afresh: he does not stand behind the wall for its blast.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theWalledOutCreeperComeRoundTheWallIsNotHeldThrough(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -ROOM; x <= ROOM; x++) for (int z = -ROOM; z <= ROOM; z++) for (int up = 0; up < ROOM_HEIGHT; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int up = 0; up < 2; up++) h.getLevel().setBlock(cell(h, 3, up, 0), Blocks.STONE.defaultBlockState(), 2 | 16);
        place(c, cell(h, 0, 0));
        double speed = c.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue();
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW);
        Creeper creeper = creeper(h, cell(h, 2, 0));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        long begun = h.getTick();
        boolean[] round = {false};
        h.onEachTick(() -> {
            String trace = " | creeper " + (creeper.isAlive() ? "fuse " + String.format("%.2f", creeper.getSwelling(0)) + (round[0] ? " round the wall" : "") : "gone")
                    + ", he at " + c.position() + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(h.getTick() - begun < 2 * BLAST_TICKS, "The creeper never blew" + trace);
            if (!round[0]) {
                if (count(c, Items.COBBLESTONE) == BAG_OF_COBBLESTONE) return;
                // The wall stands: the creeper is round it on the open side, its fuse burning from the start again.
                c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
                BlockPos open = cell(h, -2, 0);
                creeper.teleportTo(open.getX() + .5, open.getY(), open.getZ() + .5);
                try { CompanionMineFightTests.SWELL.setInt(creeper, 0); } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
                round[0] = true;
                return;
            }
            if (creeper.isAlive()) return;
            h.assertTrue(c.getHealth() > UNHURT, "The blast of the creeper round his wall cost him " + (c.getMaxHealth() - c.getHealth()) + trace);
            h.succeed();
        });
    }

    /** The tunnel goes on behind him and the player stands twelve blocks deeper in it: a wall would shut him in. He is stuck, the creeper lit. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void setsNoWallWithThePlayerDeeperInTheTunnelBehindHim(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = -2 * ROOM; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        BlockPos at = cell(h, -2 * ROOM, 0);
        place(c, cell(h, 0, 0));
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        Creeper creeper = creeper(h, cell(h, DEAD_END_CREEPER, 0));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        setsNoBlock(h, c);
    }

    /** A few blocks of stone the player set down by the dead end (no building, no home: the game only knows the blocks): a wall of his there would stay. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void setsNoWallByAFewStonesThePlayerSetDown(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        for (int x = 0; x <= DEAD_END_LENGTH; x++) bore(h, x, 0);
        for (int x = 1; x <= 2; x++) for (int z = -1; z <= 1; z += 2) placedByPlayer(h, c, cell(h, x, 0, z), Blocks.ANDESITE);
        place(c, cell(h, 0, 0));
        creeper(h, cell(h, DEAD_END_CREEPER, 0)).ignite();
        setsNoBlock(h, c);
    }

    /** A block set down by the player, as the game tells it (CompanionPlayerBuilds learns his buildings and his stones so). */
    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos world, net.minecraft.world.level.block.Block block) {
        h.getLevel().setBlock(world, block.defaultBlockState(), 2 | 16);
        var player = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), world), Blocks.GRASS_BLOCK.defaultBlockState(), player));
    }

    /** Whether the journal holds a line of the creeper guard with this action for him. */
    private static boolean journal(CompanionEntity c, String action) {
        CompanionDiagnostics.flush();
        var directory = FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        List<String> lines = new ArrayList<>();
        for (String name : List.of("companion-1.jsonl", "companion-latest.jsonl")) {
            try { lines.addAll(Files.readAllLines(directory.resolve(name))); } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        }
        return lines.stream().anyMatch(line -> line.contains(c.getUUID().toString()) && line.contains("\"action\":\"" + action + "\""));
    }

    /**
     * The light of the changed blocks is worked out on a thread of its own and may be late, so he is set down and the creeper lit only once the sky
     * is seen to be dimmed (a bound, then SETUP fails); then no block of his is set for a while.
     */
    private static void litAfterTheLightSettles(GameTestHelper h, CompanionEntity c, BlockPos stand, BlockPos creeperAt, String dimmed) {
        long begun = h.getTick();
        long[] lit = {-1};
        h.onEachTick(() -> {
            long t = h.getTick() - begun;
            if (lit[0] < 0) {
                if (h.getLevel().canSeeSky(stand)) { h.assertTrue(t < LIGHT_WAIT, "SETUP: " + dimmed); return; }
                lit[0] = t;
                place(c, stand);
                creeper(h, creeperAt).ignite();
            }
            h.assertTrue(count(c, Items.COBBLESTONE) >= BAG_OF_COBBLESTONE, "He set a wall: " + count(c, Items.COBBLESTONE) + " cobblestone left of " + BAG_OF_COBBLESTONE + " | " + report(c));
            if (t >= lit[0] + FUSE_SETTLED) h.succeed();
        });
    }

    /** The dead end of the open ground: air from the stand up to the sky. */
    private static void trench(GameTestHelper h) {
        for (int x = 0; x <= TRENCH_LENGTH; x++) for (int y = GROUND - 2; y <= GROUND; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(CENTER + x, y, CENTER)), Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    /** While the fuse burns and after it, no cobblestone of his stands anywhere and none has left the bag. */
    private static void setsNoBlock(GameTestHelper h, CompanionEntity c) {
        h.onEachTick(() -> h.assertTrue(count(c, Items.COBBLESTONE) >= BAG_OF_COBBLESTONE, "He set a wall: " + count(c, Items.COBBLESTONE) + " cobblestone left of " + BAG_OF_COBBLESTONE + " | " + report(c)));
        h.runAfterDelay(FUSE_SETTLED, h::succeed);
    }

    private static int setInTheTunnel(GameTestHelper h) {
        int set = 0;
        for (int x = 0; x <= DEAD_END_LENGTH; x++) for (int up = 0; up < 2; up++) if (h.getLevel().getBlockState(cell(h, x, up, 0)).is(Blocks.COBBLESTONE)) set++;
        return set;
    }

    private static CompanionEntity armed(GameTestHelper h) {
        CompanionEntity c = rig(h);
        c.setItem(6, new ItemStack(Items.STONE_SWORD));
        return c;
    }

    private static void place(CompanionEntity c, BlockPos stand) {
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
    }

    private static Creeper creeper(GameTestHelper h, BlockPos at) {
        Creeper creeper = h.spawn(EntityType.CREEPER, rel(h, at));
        creeper.setPersistenceRequired();
        return creeper;
    }

    /** Position relative to the arena corner; GameTestHelper.relativePos mirrors X and Z in a rotated arena, so the frame is read from absolutePos. */
    private static BlockPos rel(GameTestHelper h, BlockPos world) {
        BlockPos origin = h.absolutePos(BlockPos.ZERO), dx = h.absolutePos(new BlockPos(1, 0, 0)).subtract(origin), dz = h.absolutePos(new BlockPos(0, 0, 1)).subtract(origin);
        BlockPos d = world.subtract(origin);
        return new BlockPos(d.getX() * dx.getX() + d.getZ() * dx.getZ(), d.getY(), d.getX() * dz.getX() + d.getZ() * dz.getZ());
    }

    /** The owner far from the trench, so that the player by him is not what keeps the wall from going up. */
    private static void ownerAway(GameTestHelper h, CompanionEntity c) {
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        BlockPos far = h.absolutePos(new BlockPos(2, GROUND + 1, CENTER));
        player.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
    }

    private static BlockPos cell(GameTestHelper h, int x, int z) { return cell(h, x, 0, z); }

    private static BlockPos cell(GameTestHelper h, int x, int up, int z) { return h.absolutePos(new BlockPos(CENTER + x, TUNNEL_Y + up, CENTER + z)); }

    private static void bore(GameTestHelper h, int x, int z) {
        for (int up = 0; up < 2; up++) h.getLevel().setBlock(cell(h, x, up, z), Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    /** Alive and not much hurt all along; once the creeper is gone (it blew or was killed) and {@code when} has held, the test is over. */
    private static void survivesTheBlast(GameTestHelper h, CompanionEntity c, Creeper creeper, BooleanSupplier when) { survivesTheBlast(h, c, creeper, UNHURT, when); }

    private static void survivesTheBlast(GameTestHelper h, CompanionEntity c, Creeper creeper, float least, BooleanSupplier when) {
        long begun = h.getTick();
        boolean[] held = {false};
        h.onEachTick(() -> {
            held[0] |= when.getAsBoolean();
            String trace = " | creeper " + (creeper.isAlive() ? "alive, fuse " + creeper.getSwellDir() : "gone") + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + ", health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(c.getHealth() >= least, "Hurt by the blast" + trace);
            if (creeper.isAlive()) { h.assertTrue(h.getTick() - begun < BLAST_TICKS, "The creeper never blew" + trace); return; }
            h.assertTrue(held[0], "The way was not shut" + trace);
            h.succeed();
        });
    }
}
