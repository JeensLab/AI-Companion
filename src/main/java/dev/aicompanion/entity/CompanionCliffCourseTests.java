package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ticket 454 (game 02.01): «веди к крепости» stood in a river under a forty-block wall, every point of the line on top of it,
 * and gave the walk up. The template is that piece of the world as it is (x 600..668, y 52..108, z 496..576; water at the cut
 * faces walled in, ore turned to stone, rock nobody sees thinned out, no trees on the top). No way up on foot within a hundred and fifty blocks: the way is stairs of his own.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCliffCourseTests {
    /** A plane inside the cliff south of the compass spot. */
    private static final int WALL = 40;
    private static final int WIDE = 69, DEEP = 81, HEIGHT = 57;
    /** This far on along the way after he is out: the walk went on. */
    private static final int ON = 5;

    /** The way of the game: to the stronghold far south-east. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 6000)
    public static void theEyeLeadsUpTheCliffOverTheWater(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(25, 11, 17));
        c.work.course.under.place = h.absolutePos(new BlockPos(625, 0, 800));
        c.setItem(2, new ItemStack(Items.ENDER_EYE, 3));
        order(h, c, "stronghold", 0);
        climbsOut(h, c);
    }

    /** A neighbouring spot and another heading, by the compass. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 6000)
    public static void theCompassLeadsUpTheCliffOverTheWater(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(46, 11, 14));
        order(h, c, "south", 120);
        climbsOut(h, c);
    }

    /** «Стой» on the stairs past the tenth step, under rock, and «продолжай» after a save: back onto the stairs and out. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 8000)
    public static void stoppedOnTheStairsHeGoesOnWithThem(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(46, 11, 14));
        ServerPlayer player = order(h, c, "south", 120);
        boolean[] resumed = {false};
        int[] stopped = {0}, height = {0};
        h.onEachTick(() -> {
            // From where he stood, not down to the river and up again.
            if (resumed[0]) h.assertTrue(c.getBlockY() >= height[0] - 3, "Back down after «продолжай»: " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
            // Ten steps up and rock over his head: the hard place to go on from.
            if (resumed[0] || stopped[0] == 0 && (c.work.course.hill.steps() < 10 || CompanionExpeditionRecord.underSky(h.getLevel(), c.blockPosition().above()))) return;
            if (stopped[0] == 0) { height[0] = c.getBlockY(); CompanionEvents.executeAction(player, "stop", "", 1); }
            // The player waits right by him, so that he stands where he was stopped, not walking back down after them.
            player.teleportTo(c.getX(), c.getY(), c.getZ());
            if (++stopped[0] < 5) return;
            CompoundTag saved = new CompoundTag();
            c.work.course.memory.save(saved);
            c.work.course.memory.load(saved);
            var on = c.work.course.memory.resume();
            h.assertTrue(on != null && on.success(), "No «продолжай»: " + on);
            resumed[0] = true;
        });
        climbsOut(h, c, () -> resumed[0]);
    }

    /** With no pickaxe the rock is not cut: one answer that says what to do, and the same order again is taken, not refused. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 6000)
    public static void withNoPickaxeHeSaysWhatToDo(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(46, 11, 14));
        c.setItem(0, ItemStack.EMPTY);
        ServerPlayer player = order(h, c, "south", 120);
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(!result.success() && result.message().contains("нечем: дай кирку и повтори"), result.message());
            var again = CompanionEvents.executeAction(player, "walk_heading", "south", 120);
            h.assertTrue(again.success(), "The same order again refused: " + again.message());
        });
    }

    /** «Пробивать проход» off: the walk is closed as it was before, and nothing is cut. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 6000)
    public static void withDiggingThroughOffTheWalkIsClosedAsBefore(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(46, 11, 14));
        c.setDigThrough(false);
        order(h, c, "south", 120);
        long id = c.activeWorkId();
        var before = blocks(h, 0, HEIGHT);
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(!result.success() && result.message().contains("обойти не вышло"), result.message());
            h.assertTrue(before.equals(blocks(h, 0, HEIGHT)), "Blocks changed");
        });
    }

    /** Stone a player has set inside the cliff across the way: no step is cut through it. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 6000)
    public static void thePlayersStoneIsNotCutThrough(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(46, 11, 14));
        var builds = CompanionPlayerBuilds.get(h.getLevel().getServer());
        var wall = new java.util.ArrayList<BlockPos>();
        for (int x = 20; x < WIDE; x++) for (int y = 12; y < HEIGHT; y++) {
            BlockPos at = h.absolutePos(new BlockPos(x, y, WALL));
            if (h.getLevel().getBlockState(at).isAir()) continue;
            h.getLevel().setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            builds.record(c.getOwnerId(), h.getLevel(), at, Blocks.STONE.defaultBlockState());
            wall.add(at);
        }
        order(h, c, "south", 120);
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult() + " steps " + c.work.course.hill.steps());
            long cut = wall.stream().filter(at -> !h.getLevel().getBlockState(at).is(Blocks.STONE)).count();
            h.assertTrue(cut == 0, "Cut through the player's stone: " + cut);
        });
    }

    /** Flat ground, a chasm across the way and a tall tree beyond it: no wall to climb, so not a block is touched. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000)
    public static void aTallTreeBeyondAChasmIsNoCliff(GameTestHelper h) {
        for (int x = 0; x < 64; x++) for (int z = 40; z < 88; z++)
            if (x < 24 || x >= 32) h.setBlock(new BlockPos(x, 10, z), Blocks.STONE);
        for (int y = 11; y <= 24; y++) h.setBlock(new BlockPos(36, y, 64), Blocks.OAK_LOG);
        CompanionEntity c = spawn(h, new BlockPos(12, 11, 64));
        order(h, c, "east", 60);
        long id = c.activeWorkId();
        var before = blocks(h, 8, 26);
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(before.equals(blocks(h, 8, 26)), "Blocks changed at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(!result.success() && result.message().contains("обойти не вышло"), result.message());
        });
    }

    private static java.util.List<net.minecraft.world.level.block.state.BlockState> blocks(GameTestHelper h, int from, int to) {
        var states = new java.util.ArrayList<net.minecraft.world.level.block.state.BlockState>();
        for (BlockPos pos : BlockPos.betweenClosed(h.absolutePos(new BlockPos(0, from, 0)), h.absolutePos(new BlockPos(63, to - 1, 63))))
            states.add(h.getLevel().getBlockState(pos));
        return states;
    }

    private static void climbsOut(GameTestHelper h, CompanionEntity c) { climbsOut(h, c, () -> true); }

    /**
     * Passed only out on the top: the climb begun and over, open sky above him, the walk gone on along the ground, and none of his
     * blocks piled up over the ground as it was.
     */
    private static void climbsOut(GameTestHelper h, CompanionEntity c, java.util.function.BooleanSupplier ready) {
        var level = h.getLevel();
        int[] ground = new int[WIDE * DEEP];
        for (int x = 0; x < WIDE; x++) for (int z = 0; z < DEEP; z++)
            ground[x * DEEP + z] = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, h.absolutePos(new BlockPos(x, 0, z))).getY();
        BlockPos[] out = {null};
        boolean[] climbed = {false};
        h.onEachTick(() -> {
            if (c.work.course.hill.on()) { climbed[0] = true; out[0] = null; }
            else if (climbed[0] && out[0] == null && c.isWorking()) out[0] = c.blockPosition();
        });
        h.succeedWhen(() -> {
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            h.assertTrue(ready.getAsBoolean(), "Not there yet: " + at.toShortString());
            h.assertTrue(c.isWorking(), "Gave up: " + c.getLastTaskResult() + " at " + at.toShortString());
            h.assertTrue(out[0] != null, "No climb over yet: " + at.toShortString() + " climbing " + c.work.course.hill.on() + " step " + c.work.course.hill.steps());
            h.assertTrue(c.onGround() && CompanionExpeditionRecord.underSky(level, c.blockPosition()), "Not in the open: " + at.toShortString());
            h.assertTrue(Math.sqrt(c.blockPosition().atY(0).distSqr(out[0].atY(0))) >= ON, "Out at " + out[0].subtract(h.absolutePos(BlockPos.ZERO)).toShortString() + ", not on: " + at.toShortString());
            for (int x = 0; x < WIDE; x++) for (int z = 0; z < DEEP; z++)
                for (int y = ground[x * DEEP + z]; y < h.absolutePos(new BlockPos(0, HEIGHT + 3, 0)).getY(); y++)
                    h.assertTrue(!level.getBlockState(h.absolutePos(new BlockPos(x, 0, z)).atY(y)).is(Blocks.COBBLESTONE), "Piled up at " + x + " " + z + " y " + y);
        });
    }

    /** The order, with the player where he went two seconds before: on his stairs behind him, not in the cell he cuts from. */
    private static ServerPlayer order(GameTestHelper h, CompanionEntity c, String item, int blocks) {
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var trail = new java.util.ArrayDeque<net.minecraft.world.phys.Vec3>();
        h.onEachTick(() -> {
            if (c.onGround() || c.isInWater()) trail.addLast(c.position());
            if (trail.size() > 40) { var at = trail.removeFirst(); player.teleportTo(at.x, at.y, at.z); }
        });
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", item, blocks).success(), "Walk not accepted: " + c.getLastTaskResult());
        return player;
    }

    private static CompanionEntity spawn(GameTestHelper h, BlockPos at) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at.getX(), at.getY(), at.getZ());
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(at);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        // Wider than the scene: the top lies some sixty blocks from where he starts.
        c.setSearchRadius(128);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        return c;
    }
}
