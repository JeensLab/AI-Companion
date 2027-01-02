package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Air like a player's: in a flooded tunnel with a ceiling the game never floats him up, and with less than a third of his air
 * left he must leave what he is doing, swim to air, breathe and go back. Work here is «come»: mining at water is still
 * refused, the tunnel is where the water is.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBreathTests {
    /** Drowning a blow or two (two health each) is the price of a ceiling broken under water. */
    private static final float DROWNED_AT_MOST = 4;

    private CompanionBreathTests() { }

    /** A one-block-wide tunnel along x at z 16, flooded from x 7 to 55; an air chamber at each end (on the tunnel's floor, higher up). */
    private static void tunnel(GameTestHelper h, int waterTo) {
        box(h, 0, 0, 14, 63, 0, 18, Blocks.BEDROCK);
        box(h, 0, 1, 14, 63, 7, 18, Blocks.STONE);
        box(h, 1, 2, 16, 6, 5, 16, Blocks.AIR);
        box(h, 57, 2, 16, 62, 5, 16, Blocks.AIR);
        box(h, 7, 2, 16, waterTo, 3, 16, Blocks.WATER);
        box(h, waterTo + 1, 2, 16, 56, 3, 16, Blocks.AIR);
    }

    private static CompanionEntity oleg(GameTestHelper h, int x, int playerX) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, 2, 16);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(playerX, 2, 16));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16); c.setLifestyle(false, false);
        return c;
    }

    /** What the tick-by-tick watch saw: the lowest health, the lowest air, and whether the air was filled again after being low. */
    private static final class Watch {
        float health = 100; int air = 300; boolean refilled;
        Watch(GameTestHelper h, CompanionEntity c) {
            h.onEachTick(() -> {
                health = Math.min(health, c.getHealth()); air = Math.min(air, c.getAirSupply());
                if (air < 100 && c.getAirSupply() >= c.getMaxAirSupply()) refilled = true;
            });
        }
    }

    /**
     * He is sent to the player, who stands in the air chamber at the end of the flooded tunnel, and his air is low a few blocks in.
     * The search for a route cannot start from under the tunnel's ceiling, so it is the trip to the air that gets him out: then
     * he breathes, and the order, only paused, is finished without a point of drowning damage.
     */
    @GameTest(template = "large_search", timeoutTicks = 1500)
    public static void heSurfacesForAirInTheMiddleOfWorkAndFinishesIt(GameTestHelper h) {
        tunnel(h, 55);
        CompanionEntity c = oleg(h, 14, 2);
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> {
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
            c.setAirSupply(80);
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 10 && !c.isWorking() && c.didLastTaskSucceed() && c.distanceToSqr(h.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 2, 16.5))) <= 25,
                    "Not at the player yet: " + c.getLastTaskResult() + " alive " + c.isAlive() + " at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(watch.health >= c.getMaxHealth(), "Drowned: health down to " + watch.health + ", air down to " + watch.air);
            h.assertTrue(watch.refilled, "Never filled his lungs again, lowest air " + watch.air);
        });
    }

    /** No work at all, standing in the flooded tunnel with a ceiling over him: he does not stand there and drown. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void idleUnderWaterHeSwimsToAirAndBreathes(GameTestHelper h) {
        tunnel(h, 55);
        // Three blocks of ceiling to the chamber, not eight: from x 14 the swim took ~92 of the 100 ticks his air lasts.
        CompanionEntity c = oleg(h, 9, 60);
        c.setFollowing(false);
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> c.setAirSupply(80));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 10 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing in the air: alive " + c.isAlive() + " air " + c.getAirSupply() + " at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(watch.health >= c.getMaxHealth(), "Drowned: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    /** «Стоп» on the way to the air stops the work, not his breath: he still swims to the air and does not drown. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void stopOnTheWayToAirStopsTheWorkNotTheBreath(GameTestHelper h) {
        tunnel(h, 55);
        CompanionEntity c = oleg(h, 14, 60);
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> {
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
            c.setAirSupply(80);
        });
        h.runAfterDelay(20, () -> {
            h.assertTrue(CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "stop", "", 1).success(), "Stop not accepted");
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 20 && !c.isWorking() && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing in the air after the stop: working " + c.isWorking() + " alive " + c.isAlive() + " air " + c.getAirSupply());
            h.assertTrue(watch.health >= c.getMaxHealth(), "Drowned after the stop: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    /**
     * Sealed in a flooded box, the air a stone block away behind a wall and bedrock over the water: no way to it and no ceiling to break.
     * The work stops and tells why, he does not stand still but swims for the air he can see (to the wall).
     */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void withNoWayToAirTheWorkStopsAndTellsWhy(GameTestHelper h) {
        noWayToAir(h, Blocks.BEDROCK);
    }

    /** The same under a ceiling of planks (they give to a bare hand too): a player's block is not broken for air (only soil, rock, leaves), the planks stay and the work stops as under bedrock. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aPlayersPlanksOverTheWaterAreNotBrokenForAir(GameTestHelper h) {
        noWayToAir(h, Blocks.OAK_PLANKS);
    }

    /** The same under leaves a player set (persistent): his block stays, the work stops as under bedrock. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aPlayersLeavesOverTheWaterAreNotBrokenForAir(GameTestHelper h) {
        noWayToAir(h, Blocks.OAK_LEAVES, () -> {
            var leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
            for (int x = 7; x <= 25; x++) h.setBlock(new BlockPos(x, 4, 16), leaves);
        });
    }

    /** The same under soul soil a player laid: it is ground of the Nether he digs his way through, but not where it was set down. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aPlayersSoulSoilOverTheWaterIsNotBrokenForAir(GameTestHelper h) {
        noWayToAir(h, Blocks.SOUL_SOIL, () -> { }, c -> {
            var builds = dev.aicompanion.entity.CompanionPlayerBuilds.get(h.getLevel().getServer());
            for (int x = 7; x <= 25; x++) builds.record(c.getOwnerId(), h.getLevel(), h.absolutePos(new BlockPos(x, 4, 16)), Blocks.SOUL_SOIL.defaultBlockState());
        });
    }

    /** A torch stands on the stone over the water: breaking its block would pop the torch off, so the stone stays and the work stops. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aBlockWithATorchOnItIsNotBrokenForAir(GameTestHelper h) {
        noWayToAir(h, Blocks.STONE, () -> { for (int x = 7; x <= 25; x++) h.setBlock(new BlockPos(x, 5, 16), Blocks.TORCH); });
    }

    private static void noWayToAir(GameTestHelper h, Block ceiling) { noWayToAir(h, ceiling, () -> { }); }

    private static void noWayToAir(GameTestHelper h, Block ceiling, Runnable setup) { noWayToAir(h, ceiling, setup, c -> { }); }

    private static void noWayToAir(GameTestHelper h, Block ceiling, Runnable setup, java.util.function.Consumer<CompanionEntity> his) {
        sealedTunnel(h, ceiling);
        setup.run();
        CompanionEntity c = oleg(h, 14, 24);
        his.accept(c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
            c.setAirSupply(80);
        });
        double[] nearest = {1e9};
        h.onEachTick(() -> nearest[0] = Math.min(nearest[0], c.position().distanceTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(7.5, 2, 16.5)))));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && !c.isWorking() && !c.didLastTaskSucceed() && c.getLastTaskResult().contains("воздух"),
                    "The work did not stop with the reason: " + c.getLastTaskResult() + " working " + c.isWorking() + " alive " + c.isAlive());
            h.assertTrue(nearest[0] <= 3, "Did not swim for the air: nearest to the wall " + nearest[0] + ", at " + h.relativePos(c.blockPosition()).toShortString());
            for (int x = 7; x <= 25; x++) h.assertTrue(h.getBlockState(new BlockPos(x, 4, 16)).is(ceiling), "The ceiling over the water was broken at x " + x);
        });
    }

    /**
     * Sealed the same way under a stone ceiling, a pickaxe in the bag (a pocket of water by his stairs: runs m20261031 void-4 and m7 descent
     * drowned where they stood, «Выныриваю подышать» for six hundred ticks with no way to air): he breaks the ceiling over the water, his head
     * comes out in the cell he opened, and he breathes before the water has cost him more than a blow or two of drowning.
     */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void sealedUnderAStoneCeilingHeBreaksItAndBreathes(GameTestHelper h) {
        sealedTunnel(h, Blocks.STONE);
        CompanionEntity c = oleg(h, 14, 24);
        c.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE));
        var watch = new Watch(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
            c.setAirSupply(80);
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing: alive " + c.isAlive() + " air " + c.getAirSupply() + " health " + c.getHealth() + " at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(watch.health >= c.getMaxHealth() - DROWNED_AT_MOST, "Drowned: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    /**
     * Series t120l 314159 void (ac263b2a): the water under his stairs, drowned there in 1000 ticks of «Выныриваю подышать». The cells
     * round it as the world had them after (drown_314159, from x 127, y 52, z -3): a flooded cave under a stone ceiling, his stairs a step
     * off it with the plugs he set between, the open lake six blocks west. He breathes before the water has cost him more than a blow or two.
     */
    @GameTest(template = "drown_314159", timeoutTicks = 600)
    public static void underTheCeilingByHisPluggedStairsHeFindsAir(GameTestHelper h) {
        CompanionEntity c = oleg(h, 10, 10);
        BlockPos at = h.absolutePos(new BlockPos(10, 6, 8));
        c.teleportTo(at.getX() + .3, at.getY() + .2, at.getZ() + .65);
        c.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE));
        c.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 14));
        var watch = new Watch(h, c);
        h.runAfterDelay(5, () -> c.setAirSupply(80));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing: alive " + c.isAlive() + " air " + c.getAirSupply() + " health " + c.getHealth() + " at " + c.position());
            h.assertTrue(watch.health >= c.getMaxHealth() - DROWNED_AT_MOST, "Drowned: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    /**
     * A flooded hall five deep under a flat ceiling, the way up to air twelve blocks off: he swims along under the ceiling in time, not sinking
     * from the top row on each level step and climbing back (the review of ticket 121: the float held off for level steps too).
     */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void underAFlatCeilingOverDeepWaterHeSwimsTheTopRowToAir(GameTestHelper h) {
        box(h, 0, 0, 12, 24, 0, 20, Blocks.BEDROCK);
        box(h, 0, 1, 12, 24, 11, 20, Blocks.STONE);
        box(h, 3, 2, 14, 18, 6, 18, Blocks.WATER);
        box(h, 18, 7, 16, 18, 7, 16, Blocks.WATER);
        box(h, 17, 8, 15, 19, 9, 17, Blocks.AIR);
        CompanionEntity c = oleg(h, 6, 18);
        c.setFollowing(false);
        var watch = new Watch(h, c);
        h.runAfterDelay(5, () -> c.setAirSupply(140));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing: alive " + c.isAlive() + " air " + c.getAirSupply() + " at " + c.position());
            h.assertTrue(watch.health >= c.getMaxHealth() - DROWNED_AT_MOST, "Drowned: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    /** Eighteen blocks of open water over him and air still to spare: he goes straight up and no one says the way is shut. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void underEighteenBlocksOfOpenWaterHeSurfaces(GameTestHelper h) { openWater(h, 300, 0); }

    /** The same with most of his air already spent: he cannot make it without a few blows of drowning, but he still goes straight up. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void underEighteenBlocksWithSpentAirHeStillSurfaces(GameTestHelper h) { openWater(h, 90, 8); }

    /** A shaft of water 3 by 3 with its bed at y 1 and {@code DEEP} blocks of water over it, open sky; the player on the rim. */
    private static void openWater(GameTestHelper h, int air, float drowned) {
        int DEEP = 18;
        box(h, 8, 1, 8, 14, DEEP + 1, 14, Blocks.STONE);
        box(h, 10, 2, 10, 12, DEEP + 1, 12, Blocks.WATER);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 11, 2, 11);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(9, DEEP + 2, 9));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16); c.setLifestyle(false, false);
        var watch = new Watch(h, c);
        long[] out = {0};
        boolean[] shut = {false};
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
            c.setAirSupply(air);
        });
        h.onEachTick(() -> {
            if (h.getTick() > 5 && c.getLastTaskResult().contains("воздух")) shut[0] = true;
            if (h.getTick() > 5 && out[0] == 0 && !c.isEyeInFluid(FluidTags.WATER)) {
                out[0] = h.getTick();
                AICompanionMod.LOGGER.info("SURFACED from {} blocks in {} ticks, air {}", DEEP, out[0] - 5, c.getAirSupply());
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(!shut[0], "Said the way up is shut: " + c.getLastTaskResult());
            h.assertTrue(out[0] > 0, "Not up: alive " + c.isAlive() + " air " + c.getAirSupply() + " at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(watch.health >= c.getMaxHealth() - drowned, "Drowned: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    /**
     * Playthrough 02.01 (ticket 456), the cells as the world had them: his stairs broke into a flooded cave under the sea, the float took
     * him up under a rock overhang, and the only air he could still reach was the way he had come, eight blocks down and ten across. He
     * swims down to it; the sea's surface is sixty-five cells away.
     */
    @GameTest(template = "drown_under_overhang", timeoutTicks = 600)
    public static void underARockOverhangHeSwimsBackDownToAir(GameTestHelper h) { underTheOverhang(h, 100, 15, 15); }

    /** The same spot with two thirds of his air still there: he turns back at once, not at a third, and hardly drowns at all. */
    @GameTest(template = "drown_under_overhang", timeoutTicks = 600)
    public static void underARockOverhangWithAirToSpareHeTurnsBackInTime(GameTestHelper h) { underTheOverhang(h, 199, 20, DROWNED_AT_MOST); }

    private static void underTheOverhang(GameTestHelper h, int air, float health, float drowned) {
        seaWalls(h);
        CompanionEntity c = oleg(h, 8, 8);
        c.setFollowing(false);
        BlockPos at = h.absolutePos(new BlockPos(8, 12, 6));
        c.teleportTo(at.getX() + .5, at.getY() + .2, at.getZ() + .2);
        var watch = new Watch(h, c);
        boolean[] shut = {false};
        // The player waits in the air of the cave the stairs broke into.
        BlockPos waits = h.absolutePos(new BlockPos(10, 5, 16));
        ((ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId())).teleportTo(waits.getX() + .5, waits.getY(), waits.getZ() + .5);
        h.runAfterDelay(5, () -> { c.setAirSupply(air); c.setHealth(health); });
        h.onEachTick(() -> { if (h.getTick() > 5 && c.getLastTaskResult().contains("воздух")) shut[0] = true; });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing: alive " + c.isAlive() + " air " + c.getAirSupply() + " health " + c.getHealth() + " at " + h.relativePos(c.blockPosition()).toShortString());
            AICompanionMod.LOGGER.info("OVERHANG from air {}: health {} lowest air {} tick {}", air, watch.health, watch.air, h.getTick());
            h.assertTrue(health - watch.health <= drowned, "Drowned: health down to " + watch.health + ", air down to " + watch.air);
            h.assertTrue(!shut[0], "Said the way up is shut: " + c.getLastTaskResult());
        });
    }

    /**
     * Playthrough 02.01: after his death he came back beside the player, who stood on the bed of the sea, and drowned again twice in
     * twenty seconds. He comes back where he can breathe: over eighteen blocks of open water, that is its top.
     */
    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void heComesBackOnTheWaterOverADivingPlayer(GameTestHelper h) {
        box(h, 8, 1, 8, 14, 19, 14, Blocks.STONE);
        box(h, 10, 2, 10, 12, 19, 12, Blocks.WATER);
        CompanionEntity c = oleg(h, 11, 11);
        diesAndComesBack(h, c, new BlockPos(11, 2, 11));
    }

    /** The same under the rock overhang of that death: the sea is far, the air he comes back in is the cave his stairs broke into. */
    @GameTest(template = "drown_under_overhang", timeoutTicks = 900)
    public static void heComesBackInTheAirNearAPlayerUnderAnOverhang(GameTestHelper h) {
        seaWalls(h);
        CompanionEntity c = oleg(h, 8, 8);
        diesAndComesBack(h, c, new BlockPos(8, 12, 6));
    }

    /** The player under water at {@code dives}, he dies and comes back: on his first tick his head is out, and he takes no harm after. */
    private static void diesAndComesBack(GameTestHelper h, CompanionEntity c, BlockPos dives) {
        ServerPlayer owner = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        BlockPos at = h.absolutePos(dives);
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        h.runAfterDelay(5, c::kill);
        CompanionEntity[] back = {null};
        h.startSequence().thenWaitUntil(() -> {
            back[0] = CompanionEvents.getOwnedCompanion(owner);
            h.assertTrue(back[0] != null && back[0] != c && back[0].isAlive(), "Not back yet");
        }).thenExecute(() -> h.assertTrue(!back[0].isEyeInFluid(FluidTags.WATER), "Came back under water at " + h.relativePos(back[0].blockPosition()).toShortString()))
                .thenExecuteAfter(200, () -> h.assertTrue(back[0].isAlive() && back[0].getHealth() >= back[0].getMaxHealth(),
                        "Drowning after the return: health " + back[0].getHealth() + " air " + back[0].getAirSupply()))
                .thenSucceed();
    }

    /** The sea round the cut-out cells of drown_under_overhang is held in: its sides were open water in the world. */
    private static void seaWalls(GameTestHelper h) {
        box(h, -1, 0, -1, -1, 17, 22, Blocks.BARRIER); box(h, 18, 0, -1, 18, 17, 22, Blocks.BARRIER);
        box(h, -1, 0, -1, 18, 17, -1, Blocks.BARRIER); box(h, -1, 0, 22, 18, 17, 22, Blocks.BARRIER);
        box(h, -1, 0, -1, 18, 0, 22, Blocks.BARRIER);
    }

    /** The companion of {@link #oleg} moved to his place in the scene. */
    private static CompanionEntity olegAt(GameTestHelper h, BlockPos pos, int playerX) {
        CompanionEntity c = oleg(h, pos.getX(), playerX);
        BlockPos at = h.absolutePos(pos);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        return c;
    }

    /** How far along x he is in the scene: relativePos turns x and z round. */
    private static double along(GameTestHelper h, CompanionEntity c) { return c.getX() - h.absolutePos(BlockPos.ZERO).getX(); }

    /** From tick 5 with this much air: he ends up breathing, having lost no more than a blow or two. */
    private static void breathes(GameTestHelper h, CompanionEntity c, int air) {
        var watch = new Watch(h, c);
        h.runAfterDelay(5, () -> c.setAirSupply(air));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing: alive " + c.isAlive() + " air " + c.getAirSupply() + " at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(watch.health >= c.getMaxHealth() - DROWNED_AT_MOST, "Hurt: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    /**
     * The way out goes three down under a lip and then eleven up. Looked for again from the bottom of the lip, the surface was above
     * the look, the way was gone and he swung under the rock (review of ticket 456).
     */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void heHoldsTheWayDownUnderALipAndUp(GameTestHelper h) {
        box(h, 3, 1, 14, 16, 22, 18, Blocks.STONE);
        box(h, 5, 6, 16, 9, 10, 16, Blocks.WATER);
        box(h, 10, 6, 16, 10, 7, 16, Blocks.WATER);
        box(h, 11, 6, 16, 13, 17, 16, Blocks.WATER);
        box(h, 11, 18, 16, 13, 20, 16, Blocks.AIR);
        breathes(h, olegAt(h, new BlockPos(7, 9, 16), 7), 199);
    }

    /** Under a ledge in the sea: open water three blocks aside and the surface sixteen up, higher than the look round him. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void underALedgeInTheSeaHeGoesOutAndUp(GameTestHelper h) {
        box(h, 3, 1, 12, 18, 22, 20, Blocks.BEDROCK);
        box(h, 6, 2, 16, 11, 3, 16, Blocks.WATER);
        box(h, 12, 2, 15, 14, 18, 17, Blocks.WATER);
        box(h, 12, 19, 15, 14, 21, 17, Blocks.AIR);
        CompanionEntity c = olegAt(h, new BlockPos(8, 2, 16), 6);
        c.setFollowing(false);
        breathes(h, c, 199);
    }

    /** The air is twelve blocks along a flooded tunnel and his will not last: the stone over him is sooner broken than the swim made. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void aLongWayDoesNotPutOffTheQuickBreakOut(GameTestHelper h) {
        tunnel(h, 26);
        box(h, 6, 2, 16, 6, 3, 16, Blocks.STONE);
        box(h, 27, 2, 16, 27, 3, 16, Blocks.STONE);
        box(h, 26, 4, 16, 26, 5, 16, Blocks.AIR);
        CompanionEntity c = oleg(h, 15, 15);
        c.setFollowing(false);
        c.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE));
        h.runAfterDelay(5, () -> c.setAirSupply(40));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing: air " + c.getAirSupply() + " at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(java.util.stream.IntStream.rangeClosed(13, 17).anyMatch(x -> h.getBlockState(new BlockPos(x, 4, 16)).isAir()),
                    "Swam the long way, the stone over him whole: at " + h.relativePos(c.blockPosition()).toShortString() + " health " + c.getHealth());
        });
    }

    /** In a rising column of bubbles a player does not drown: under a roof with no other air he is not sent looking for it. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void inARisingColumnOfBubblesHeBreathes(GameTestHelper h) {
        box(h, 8, 1, 14, 12, 7, 18, Blocks.STONE);
        h.setBlock(new BlockPos(10, 1, 16), Blocks.SOUL_SAND);
        box(h, 10, 2, 16, 10, 6, 16, Blocks.WATER);
        CompanionEntity c = olegAt(h, new BlockPos(10, 3, 16), 2);
        var watch = new Watch(h, c);
        h.runAfterDelay(40, () -> {
            h.assertTrue(h.getBlockState(new BlockPos(10, 3, 16)).is(Blocks.BUBBLE_COLUMN), "No column in the scene");
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
            c.setAirSupply(80);
        });
        h.runAfterDelay(140, () -> {
            h.assertTrue(!c.getLastTaskResult().contains("воздух"), "Said the way up is shut: " + c.getLastTaskResult());
            h.assertTrue(watch.health >= c.getMaxHealth(), "Drowned in the column: " + watch.health);
            h.succeed();
        });
    }

    /** The nearer air is up a column of bubbles that drags down onto magma: he takes the other way. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void heKeepsOutOfAColumnThatDragsDown(GameTestHelper h) {
        tunnel(h, 23);
        // Shut at x 24 with a chimney of air over its end: the water stays where it is put.
        box(h, 24, 2, 16, 24, 3, 16, Blocks.STONE);
        box(h, 23, 4, 16, 23, 5, 16, Blocks.AIR);
        h.setBlock(new BlockPos(12, 1, 16), Blocks.MAGMA_BLOCK);
        box(h, 12, 4, 16, 12, 7, 16, Blocks.WATER);
        CompanionEntity c = oleg(h, 14, 14);
        c.setFollowing(false);
        var watch = new Watch(h, c);
        h.runAfterDelay(40, () -> c.setAirSupply(90));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 40 && !c.isEyeInFluid(FluidTags.WATER) && c.getAirSupply() >= c.getMaxAirSupply(),
                    "Not breathing: air " + c.getAirSupply() + " at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(along(h, c) >= 20 && watch.health >= c.getMaxHealth(),
                    "Went by the magma: at " + h.relativePos(c.blockPosition()).toShortString() + " health down to " + watch.health);
        });
    }

    /** Under a water breathing potion there is nothing to surface for. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void withWaterBreathingHeDoesNotSurface(GameTestHelper h) {
        sealedTunnel(h, Blocks.BEDROCK);
        CompanionEntity c = oleg(h, 14, 24);
        c.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WATER_BREATHING, 1200));
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
            c.setAirSupply(40);
        });
        h.runAfterDelay(120, () -> {
            h.assertTrue(!c.getLastTaskResult().contains("воздух"), "Surfaced under the potion: " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /**
     * The player swims flat under a roof in deep water. Beside him the water is open, but the companion comes upright and would be
     * well under it there: he waits till the player is up.
     */
    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void beSideASwimmerUnderARoofHeDoesNotComeBackUnderWater(GameTestHelper h) {
        box(h, 10, 1, 10, 22, 7, 22, Blocks.GLASS);
        box(h, 11, 1, 11, 21, 7, 21, Blocks.WATER);
        box(h, 11, 5, 11, 17, 6, 21, Blocks.STONE);
        CompanionEntity c = oleg(h, 2, 2);
        ServerPlayer owner = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        var under = h.absoluteVec(new net.minecraft.world.phys.Vec3(17.5, 4.3, 16.5));
        owner.teleportTo(under.x, under.y, under.z);
        owner.setPose(net.minecraft.world.entity.Pose.SWIMMING);
        owner.setSwimming(true);
        h.runAfterDelay(5, c::kill);
        CompanionEntity[] back = {null};
        h.onEachTick(() -> {
            var now = CompanionEvents.getOwnedCompanion(owner);
            if (back[0] == null && now != null && now != c) {
                back[0] = now;
                h.assertTrue(!now.isEyeInFluid(FluidTags.WATER), "Came back under water at " + h.relativePos(now.blockPosition()).toShortString());
            }
        });
        h.runAfterDelay(CompanionEvents.RETURN_TICKS + 60, () -> {
            var up = h.absoluteVec(new net.minecraft.world.phys.Vec3(20.5, 7.3, 16.5));
            owner.teleportTo(up.x, up.y, up.z);
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > CompanionEvents.RETURN_TICKS + 60 && back[0] != null, "Never came back"));
    }

    /** The flooded tunnel from x 7 to 25 shut at both ends, stone all round (the nearest air he sees is the chamber behind the wall), this over the water. */
    private static void sealedTunnel(GameTestHelper h, Block ceiling) {
        box(h, 0, 1, 3, 30, 13, 29, Blocks.STONE);
        tunnel(h, 25);
        box(h, 6, 2, 16, 6, 3, 16, Blocks.STONE);
        box(h, 26, 2, 16, 26, 3, 16, Blocks.STONE);
        box(h, 7, 4, 16, 25, 4, 16, ceiling);
    }

    /**
     * Iron beyond a flooded passage (chamber A, eight blocks of water two high under a ceiling, chamber B with the ore): the
     * order ends without drowning him: the ore is mined, or refused with a reason (not a standing «ищу»). Today he refuses from
     * the dry chamber, so nothing here lowers his air: the breath trip itself is the other tests' subject.
     */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void oreBeyondAFloodedPassageEndsInTheOreOrAReason(GameTestHelper h) {
        box(h, 0, 0, 14, 40, 0, 18, Blocks.BEDROCK);
        box(h, 0, 1, 14, 40, 7, 18, Blocks.STONE);
        // The ore is within sight (16 blocks) over the water: the passage is shorter than it was when the whole rock was searched.
        // He looks from the far end of chamber A, where the water running in from the passage stays shallow and he stands: at its
        // mouth he floats, his eyes bob up to the passage ceiling, and its first block hides the ore at the top of a bob.
        box(h, 1, 2, 16, 6, 5, 16, Blocks.AIR);
        box(h, 7, 2, 16, 14, 3, 16, Blocks.WATER);
        box(h, 15, 2, 16, 16, 5, 16, Blocks.AIR);
        h.setBlock(new BlockPos(17, 2, 16), Blocks.IRON_ORE);
        CompanionEntity c = oleg(h, 2, 1);
        c.setSearchRadius(32);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE));
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 10 && !c.isWorking() && !c.isGatheringTask(), "Still working: " + c.getLastTaskResult() + " at " + h.relativePos(c.blockPosition()).toShortString());
            boolean mined = !h.getBlockState(new BlockPos(17, 2, 16)).is(Blocks.IRON_ORE);
            h.assertTrue(mined && c.didLastTaskSucceed() || !mined && !c.didLastTaskSucceed() && c.getLastTaskResult().contains("безопасного хода"), "Neither the ore nor an honest refusal: " + c.getLastTaskResult());
            h.assertTrue(watch.health >= c.getMaxHealth(), "Drowned: health down to " + watch.health + ", air down to " + watch.air);
        });
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
