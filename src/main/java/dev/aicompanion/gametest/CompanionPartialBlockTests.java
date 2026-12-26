package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Blocks of partial shape on his way. The lava run of seed 20261102 (m8b): in a lush cave the route out of a pit led over a moss block under an azalea. The game calls the azalea's
 * cell open (it is no full block), but its leaves are a solid plate over a stem, so he jammed against it and jumped on the spot, the route
 * never advancing, until the watchdog stopped the order, five times in the same place.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPartialBlockTests {
    private static final int SIZE = 13, WALL_Z = 6, GATE_X = 6, SIDE_GAP_X = 1, FLOOR = 1, FEET = 2, TIMEOUT = 900;

    private CompanionPartialBlockTests() { }

    @AfterBatch(batch = "partial_block")
    public static void afterGate(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** A wall across the room with an azalea on a moss block in the middle and a gap at the side: the way through the azalea is shorter and shut. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void walksRoundAnAzaleaHeCannotStandIn(GameTestHelper h) {
        room(h, true);
        CompanionEntity c = rig(h);
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, WALL_Z + 2));
        h.onEachTick(() -> {
            if (!c.getNavigation().isDone() && !c.getNavigation().isStuck()) return;
            Path path = c.getNavigation().createPath(goal, 1);
            if (path != null) c.getNavigation().moveTo(path, 1);
        });
        h.succeedWhen(() -> h.assertTrue(c.blockPosition().distManhattan(goal) <= 1,
                "He did not get round the azalea, at " + h.relativePos(c.blockPosition()).toShortString() + ", y " + c.getY()));
    }

    /** The same wall with the gap shut: the only way on is through the azalea, and the search must not call it a way. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void doesNotCountAnAzaleaAsAWay(GameTestHelper h) {
        room(h, false);
        CompanionEntity c = rig(h);
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, WALL_Z + 2));
        // The search answers null while it is still going on: asked again every tick until it has an answer.
        h.succeedWhen(() -> {
            Path path = c.getNavigation().createPath(goal, 1);
            h.assertTrue(path != null, "The search has not answered yet");
            h.assertTrue(!path.canReach(), "The search found a way through the azalea: " + path.getNodeCount() + " nodes");
        });
    }

    /** Not every block of partial shape shuts a cell: a bottom slab is a sill he steps over, and the search still finds the way through it. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void countsABottomSlabSillAsAWay(GameTestHelper h) {
        room(h, false);
        h.setBlock(new BlockPos(GATE_X, FLOOR, WALL_Z), Blocks.STONE_SLAB);
        for (int y = FEET; y <= FEET + 3; y++) h.setBlock(new BlockPos(GATE_X, y, WALL_Z), Blocks.AIR);
        CompanionEntity c = rig(h);
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, WALL_Z + 2));
        h.succeedWhen(() -> {
            Path path = c.getNavigation().createPath(goal, 1);
            h.assertTrue(path != null, "The search has not answered yet");
            h.assertTrue(path.canReach(), "No way over the slab: " + path.getNodeCount() + " nodes");
        });
    }

    /** A stalagmite three high in the same gate: round it by the gap at the side (ticket 226: he pushed against it in silence). */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void walksRoundAStalagmite(GameTestHelper h) {
        room(h, true);
        dripstone(h, Direction.UP, FEET, DripstoneThickness.BASE, DripstoneThickness.FRUSTUM, DripstoneThickness.TIP);
        walksToTheFarSide(h);
    }

    /** An azalea on the floor with water under the wall beside it: water near made its cell one of a shore, not looked at for what stands in it. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void walksRoundAnAzaleaByWater(GameTestHelper h) {
        room(h, true);
        gate(h, Blocks.AZALEA.defaultBlockState(), true);
        walksToTheFarSide(h);
    }

    /** A gate two high, no gap: nothing his body does not fit under, over or past is a way through it. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void whatFillsTheGateIsNoWay(GameTestHelper h) {
        BlockState upper = Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP), lower = Blocks.OAK_TRAPDOOR.defaultBlockState();
        judged(h, false, List.of(
            new Gate("azalea by water", () -> gate(h, Blocks.AZALEA.defaultBlockState(), true)),
            new Gate("stalagmite", () -> { gate(h, AIR, false); dripstone(h, Direction.UP, FEET, DripstoneThickness.FRUSTUM, DripstoneThickness.TIP); }),
            new Gate("stalactite at his head", () -> { gate(h, AIR, false); dripstone(h, Direction.DOWN, FEET + 1, DripstoneThickness.TIP); }),
            new Gate("shut trapdoor in the upper half", () -> gate(h, upper, false)),
            new Gate("shut trapdoor at his head", () -> { gate(h, AIR, false); put(h, FEET + 1, lower); }),
            new Gate("big dripleaf at his head", () -> { gate(h, Blocks.BIG_DRIPLEAF_STEM.defaultBlockState(), false); put(h, FEET + 1, Blocks.BIG_DRIPLEAF.defaultBlockState()); }),
            new Gate("cocoa", () -> { gate(h, AIR, false); h.setBlock(new BlockPos(GATE_X + 1, FEET, WALL_Z), Blocks.JUNGLE_LOG);
                put(h, FEET, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.AGE, 2).setValue(CocoaBlock.FACING, Direction.EAST)); }),
            // The last: it hangs outside the gate and is not cleared.
            new Gate("stalagmite's tip, a stalactite over the jump onto it", () -> { gate(h, AIR, false); put(h, FEET + 2, AIR); dripstone(h, Direction.UP, FEET, DripstoneThickness.TIP);
                h.getLevel().setBlock(h.absolutePos(new BlockPos(GATE_X, FEET + 2, WALL_Z - 1)), TIP.setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); })));
    }

    /** The same gate with what he steps over, stands on or opens: a way, by water too. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void whatHeStepsOverOrOpensStaysAWay(GameTestHelper h) {
        List<Gate> gates = new ArrayList<>();
        for (BlockState low : new BlockState[] {Blocks.WHITE_CARPET.defaultBlockState(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4),
                Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 4), Blocks.STONE_PRESSURE_PLATE.defaultBlockState(),
                Blocks.OAK_TRAPDOOR.defaultBlockState(), Blocks.WITHER_ROSE.defaultBlockState()})
            for (boolean water : new boolean[] {false, true}) gates.add(new Gate(low.getBlock() + (water ? " by water" : ""), () -> gate(h, low, water)));
        for (Block floor : new Block[] {Blocks.STONE_SLAB, Blocks.FARMLAND, Blocks.SOUL_SAND, Blocks.DIRT_PATH, Blocks.HONEY_BLOCK})
            gates.add(new Gate("a floor of " + floor + " by water", () -> { gate(h, AIR, true); put(h, FLOOR, floor.defaultBlockState()); }));
        // No cell of its own to the game but a block to climb: a head higher over it.
        gates.add(new Gate("sea pickles by water", () -> { gate(h, Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 4).setValue(SeaPickleBlock.WATERLOGGED, false), true); put(h, FEET + 2, AIR); }));
        gates.add(new Gate("lily pad", () -> { gate(h, AIR, false); put(h, FLOOR, Blocks.WATER.defaultBlockState()); put(h, FEET, Blocks.LILY_PAD.defaultBlockState()); }));
        gates.add(new Gate("shut trapdoor over a hole", () -> { gate(h, AIR, false); put(h, FLOOR, AIR); put(h, FEET, Blocks.OAK_TRAPDOOR.defaultBlockState()); }));
        gates.add(new Gate("shut gate", () -> gate(h, Blocks.OAK_FENCE_GATE.defaultBlockState(), true)));
        // The air over the gate is named after what stands beside it at the height of his feet.
        for (Block beside : new Block[] {Blocks.WATER, Blocks.SWEET_BERRY_BUSH, Blocks.CACTUS, Blocks.CAMPFIRE, Blocks.MAGMA_BLOCK, Blocks.POINTED_DRIPSTONE, Blocks.FIRE})
            gates.add(new Gate("shut gate, beside it " + beside, () -> {
                gate(h, Blocks.OAK_FENCE_GATE.defaultBlockState(), false);
                h.getLevel().setBlock(h.absolutePos(new BlockPos(GATE_X + 1, FEET, WALL_Z)), beside.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }));
        for (boolean open : new boolean[] {false, true}) gates.add(new Gate("door, open " + open, () -> {
            BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.OPEN, open);
            gate(h, door, true);
            put(h, FEET + 1, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }));
        judged(h, true, gates);
    }

    /** Single tips 11/16 high in a lane one block wide, each set off its middle in its own way: he gets over every one. */
    @GameTest(template = "tall_tree", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void getsOverSingleStalagmiteTips(GameTestHelper h) {
        ledge(h, 0);
        for (int z = 5; z <= 23; z += 3) h.setBlock(new BlockPos(GATE_X, FEET, z), TIP);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, 26));
        walks(h, c, goal);
        h.succeedWhen(() -> {
            h.assertTrue(c.blockPosition().distManhattan(goal) <= 1, "Did not get over the tips, at " + c.position().subtract(h.absoluteVec(Vec3.ZERO)));
            h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt by the tips: " + c.getHealth());
        });
    }

    /** A tip at the foot of a ledge: a step down onto it is a way, a drop onto it, which hurts, is none. */
    @GameTest(template = "tall_tree", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void noRouteDropsOntoAStalagmite(GameTestHelper h) {
        CompanionEntity[] c = {null};
        List<String> wrong = new ArrayList<>();
        int[] high = {0};
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, 12));
        h.onEachTick(() -> {
            Path path = c[0] == null ? null : c[0].getNavigation().createPath(goal, 1);
            if (c[0] != null && path == null) return;
            if (c[0] != null) {
                if (path.canReach() != (high[0] == 1)) wrong.add("from " + high[0] + " blocks up: way " + path.canReach());
                c[0].discard();
            }
            if (++high[0] > 4) {
                h.assertTrue(wrong.isEmpty(), "A tip at the foot of the ledge judged wrong " + wrong);
                h.succeed();
                return;
            }
            ledge(h, high[0]);
            h.setBlock(new BlockPos(GATE_X, FEET, 7), TIP);
            c[0] = rig(h, FEET + high[0]);
        });
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState TIP = Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.UP);

    private record Gate(String name, Runnable build) { }

    /** Each gate in turn: is there a way through it. */
    private static void judged(GameTestHelper h, boolean way, List<Gate> gates) {
        room(h, false);
        CompanionEntity c = rig(h);
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, WALL_Z + 2));
        List<String> wrong = new ArrayList<>();
        int[] at = {-1};
        h.onEachTick(() -> {
            // The search answers null while it is still going on: asked again every tick until it has an answer.
            Path path = at[0] < 0 ? null : c.getNavigation().createPath(goal, 1);
            if (at[0] >= 0 && path == null) return;
            if (at[0] >= 0 && path.canReach() != way) wrong.add(gates.get(at[0]).name);
            if (++at[0] == gates.size()) {
                h.assertTrue(wrong.isEmpty(), (way ? "No way: " : "Counted as a way: ") + wrong);
                h.succeed();
                return;
            }
            gates.get(at[0]).build.run();
        });
    }

    /** The gate two high with this at his feet; {@code water}: a block of it in the floor under the wall beside. Filled first, so that what was searched before is old. */
    private static void gate(GameTestHelper h, BlockState feet, boolean water) {
        for (int y = FLOOR; y <= FEET + 3; y++) put(h, y, Blocks.STONE.defaultBlockState());
        for (int y = FLOOR; y <= FEET; y++) h.setBlock(new BlockPos(GATE_X + 1, y, WALL_Z), Blocks.STONE);
        put(h, FLOOR, Blocks.MOSS_BLOCK.defaultBlockState());
        put(h, FEET, AIR);
        put(h, FEET + 1, AIR);
        if (water) h.setBlock(new BlockPos(GATE_X + 1, FLOOR, WALL_Z), Blocks.WATER);
        put(h, FEET, feet);
    }

    /** As it is, whatever holds it or stands beside it. */
    private static void put(GameTestHelper h, int y, BlockState state) {
        h.getLevel().setBlock(h.absolutePos(new BlockPos(GATE_X, y, WALL_Z)), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** A dripstone in the gate from {@code y} up. */
    private static void dripstone(GameTestHelper h, Direction tip, int y, DripstoneThickness... parts) {
        for (DripstoneThickness part : parts)
            put(h, y++, Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(PointedDripstoneBlock.TIP_DIRECTION, tip).setValue(PointedDripstoneBlock.THICKNESS, part));
    }

    /** A lane one block wide along z between walls, its floor up to z 6 so many blocks higher. */
    private static void ledge(GameTestHelper h, int high) {
        for (int x = GATE_X - 1; x <= GATE_X + 1; x++) for (int z = 0; z < 28; z++) for (int y = 0; y <= FEET + 8; y++) {
            boolean floor = y <= FLOOR || z <= 6 && y < FEET + high;
            h.setBlock(new BlockPos(x, y, z), floor || x != GATE_X || z == 0 || z == 27 ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    private static void walksToTheFarSide(GameTestHelper h) {
        CompanionEntity c = rig(h);
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, WALL_Z + 2));
        walks(h, c, goal);
        h.succeedWhen(() -> h.assertTrue(c.blockPosition().distManhattan(goal) <= 1, "Did not get to the far side, at " + c.position().subtract(h.absoluteVec(Vec3.ZERO))));
    }

    private static void walks(GameTestHelper h, CompanionEntity c, BlockPos goal) {
        h.onEachTick(() -> {
            if (!c.getNavigation().isDone() && !c.getNavigation().isStuck()) return;
            Path path = c.getNavigation().createPath(goal, 1);
            if (path != null) c.getNavigation().moveTo(path, 1);
        });
    }

    /**
     * The same wall with the gap shut, and a stair where the slab was: a stair's full-height half is a top he steps onto, as the
     * slab's half is — the way over it is found. What a sill is, then, is a shape a body steps onto; an azalea's plate (its full
     * cell, a stem under it) is not, and both files' rows say so.
     */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "partial_block")
    public static void countsAStairTopSillAsAWay(GameTestHelper h) {
        room(h, false);
        h.setBlock(new BlockPos(GATE_X, FLOOR, WALL_Z), Blocks.OAK_STAIRS);
        for (int y = FEET; y <= FEET + 3; y++) h.setBlock(new BlockPos(GATE_X, y, WALL_Z), Blocks.AIR);
        CompanionEntity c = rig(h);
        BlockPos goal = h.absolutePos(new BlockPos(GATE_X, FEET, WALL_Z + 2));
        h.succeedWhen(() -> {
            Path path = c.getNavigation().createPath(goal, 1);
            h.assertTrue(path != null, "The search has not answered yet");
            h.assertTrue(path.canReach(), "No way over the stair's top: " + path.getNodeCount() + " nodes");
        });
    }

    private static void room(GameTestHelper h, boolean sideGap) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) for (int y = 0; y <= FEET + 4; y++) {
            boolean shell = x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1 || y == 0 || y == FEET + 4;
            boolean wall = z == WALL_Z && y >= FLOOR && !(sideGap && x == SIDE_GAP_X);
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : shell || wall || y <= FLOOR ? Blocks.STONE : Blocks.AIR);
        }
        h.setBlock(new BlockPos(GATE_X, FEET, WALL_Z), Blocks.MOSS_BLOCK);
        h.setBlock(new BlockPos(GATE_X, FEET + 1, WALL_Z), Blocks.AZALEA);
        h.setBlock(new BlockPos(GATE_X, FEET + 2, WALL_Z), Blocks.AIR);
        h.setBlock(new BlockPos(GATE_X, FEET + 3, WALL_Z), Blocks.AIR);
    }

    private static CompanionEntity rig(GameTestHelper h) { return rig(h, FEET); }

    private static CompanionEntity rig(GameTestHelper h, int feet) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), GATE_X, feet, WALL_Z - 2);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(GATE_X, feet, 1));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        return c;
    }
}
