package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * What stopped him on the way to the player though the way was there, or let him walk where he should not (ticket 226): rails, an open trapdoor
 * standing across his way, fire, an empty minecart. The rock is bedrock, so no way of his is dug; the lane runs east, his feet at y 2.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWalkJamTests {
    private static final int FEET = 2, MIDDLE = 15;
    private static final String NO_WAY = "Не могу пройти к тебе. Подожду, пока ты сдвинешься.";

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

    /** A gate in a wall, in it an open trapdoor with its plate on his side: he takes the gap at the side of the wall. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void goesRoundAnOpenTrapdoorAcrossHisWay(GameTestHelper h) {
        lane(h, 4);
        wall(h, 14, MIDDLE - 4);
        h.setBlock(new BlockPos(14, FEET, MIDDLE), plate(Direction.EAST));
        comes(h, 4, 24);
    }

    /**
     * With no gap: shut by a plate he meets as he comes in or has at his head, open past one at his side and over one on the far edge of its cell. Over a
     * pit a block deep he neither jumps nor climbs past one on either edge.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void knowsWhichEdgeAnOpenTrapdoorShuts(GameTestHelper h) {
        lane(h, 4);
        wall(h, 14, -1);
        record Gate(String name, BlockState feet, BlockState head, boolean way) { }
        BlockState air = Blocks.AIR.defaultBlockState();
        int pits = 5;
        Gate[] gates = {
            new Gate("across, on his side", plate(Direction.EAST), air, false),
            new Gate("across at his head, on his side", air, plate(Direction.EAST), false),
            new Gate("two high on the far edge", plate(Direction.WEST), plate(Direction.WEST), false),
            new Gate("two high along his way", plate(Direction.NORTH), plate(Direction.NORTH), true),
            new Gate("on the far edge", plate(Direction.WEST), air, true),
            new Gate("over a pit, on his side", plate(Direction.EAST), air, false),
            new Gate("over a pit, on the far edge", plate(Direction.WEST), air, false),
            new Gate("over a pit, along his way", plate(Direction.NORTH), air, true)};
        CompanionEntity c = spawn(h, 10);
        BlockPos goal = h.absolutePos(new BlockPos(18, FEET, MIDDLE));
        List<String> wrong = new ArrayList<>();
        int[] at = {-1};
        h.onEachTick(() -> {
            // The search answers null while it is still going on: asked again every tick until it has an answer.
            Path path = at[0] < 0 ? null : c.getNavigation().createPath(goal, 1);
            if (at[0] >= 0 && path == null) return;
            if (at[0] >= 0 && path.canReach() != gates[at[0]].way) wrong.add(gates[at[0]].name);
            if (++at[0] == gates.length) {
                h.assertTrue(wrong.isEmpty(), "Judged wrong, a plate " + wrong);
                h.succeed();
                return;
            }
            if (at[0] == pits) h.setBlock(new BlockPos(14, FEET - 1, MIDDLE), Blocks.AIR);
            h.setBlock(new BlockPos(14, FEET, MIDDLE), gates[at[0]].feet);
            h.setBlock(new BlockPos(14, FEET + 1, MIDDLE), gates[at[0]].head);
        });
    }

    /** Between plates two high at his side and over one on the far edge of its cell: he walks it, not only finds it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void walksPastAnOpenTrapdoorThatDoesNotStandAcross(GameTestHelper h) {
        lane(h, 0);
        for (int y = FEET; y <= FEET + 1; y++) for (int x : new int[] {9, 10}) h.setBlock(new BlockPos(x, y, MIDDLE), plate(x == 9 ? Direction.NORTH : Direction.SOUTH));
        h.setBlock(new BlockPos(16, FEET, MIDDLE), plate(Direction.WEST));
        comes(h, 4, 24);
    }

    /** Into the cell of an open trapdoor from the corner by its plate: he goes round by its open side, not over the corner into the plate. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void doesNotCutTheCornerByAPlate(GameTestHelper h) {
        lane(h, 4);
        h.setBlock(new BlockPos(14, FEET, MIDDLE), plate(Direction.EAST));
        CompanionEntity c = spawn(h, 13);
        // Nearer the corner than the middle of his cell, as a walk leaves him: from the middle he slides along the plate's end and in.
        Vec3 corner = h.absoluteVec(new Vec3(13.5, FEET, MIDDLE - .15));
        c.moveTo(corner.x, corner.y, corner.z);
        BlockPos goal = h.absolutePos(new BlockPos(14, FEET, MIDDLE));
        h.onEachTick(() -> {
            if (!c.getNavigation().isDone() && !c.getNavigation().isStuck()) return;
            Path path = c.getNavigation().createPath(goal, 0);
            if (path != null) c.getNavigation().moveTo(path, 1);
        });
        h.succeedWhen(() -> h.assertTrue(c.blockPosition().equals(goal), "Not in the cell of the trapdoor, at " + c.position().subtract(h.absoluteVec(Vec3.ZERO))));
    }

    /** A shut gate in a fence, behind it a path between rows of berry bushes, and a campfire by the gate: he opens it and comes. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void comesThroughAGateWithBushesBehindIt(GameTestHelper h) {
        lane(h, 4);
        for (int z = MIDDLE - 4; z <= MIDDLE + 4; z++) h.setBlock(new BlockPos(14, FEET, z), Blocks.OAK_FENCE);
        h.setBlock(new BlockPos(14, FEET, MIDDLE), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.EAST));
        h.setBlock(new BlockPos(13, FEET, MIDDLE + 1), Blocks.CAMPFIRE);
        for (int x = 15; x <= 19; x++) for (int z : new int[] {MIDDLE - 1, MIDDLE + 1}) {
            h.setBlock(new BlockPos(x, FEET - 1, z), Blocks.GRASS_BLOCK);
            h.setBlock(new BlockPos(x, FEET, z), Blocks.SWEET_BERRY_BUSH);
        }
        comes(h, 6, 24);
    }

    /** Fire from wall to wall between him and the player: he says there is no way and waits unhurt, and goes on by himself once it is out. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void waitsBeforeAFireAndGoesOnWhenItIsOut(GameTestHelper h) {
        lane(h, 1);
        for (int z = MIDDLE - 1; z <= MIDDLE + 1; z++) fire(h, 12, z);
        CompanionEntity c = spawn(h, 4);
        ServerPlayer player = stands(h, c, 24);
        c.setHealth(8);
        c.setFollowing(true);
        h.onEachTick(() -> h.assertTrue(!c.isOnFire(), "Burns, at " + at(h, c)));
        h.runAtTickTime(200, () -> {
            h.assertTrue(NO_WAY.equals(c.autonomyLine()), "Not told there is no way: " + c.autonomyLine());
            for (int z = MIDDLE - 1; z <= MIDDLE + 1; z++) h.setBlock(new BlockPos(12, FEET, z), Blocks.AIR);
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 200, "The fire is still on");
            h.assertTrue(c.distanceToSqr(player) <= 20, "The fire is out, not come: at " + at(h, c) + ", " + c.autonomyLine());
        });
    }

    /** A way round the fire twenty-four blocks longer: he takes it and never burns. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void goesTheLongWayRoundAFire(GameTestHelper h) {
        lane(h, 0);
        box(h, 7, FEET, MIDDLE, 7, FEET + 2, MIDDLE + 12, Blocks.AIR);
        box(h, 7, FEET, MIDDLE + 12, 19, FEET + 2, MIDDLE + 12, Blocks.AIR);
        box(h, 19, FEET, MIDDLE, 19, FEET + 2, MIDDLE + 12, Blocks.AIR);
        fire(h, 13, MIDDLE);
        CompanionEntity c = comes(h, 4, 26);
        h.onEachTick(() -> h.assertTrue(!c.isOnFire(), "Burns, at " + at(h, c)));
    }

    /** Magma and a campfire scorch, they do not set him alight: with no other way he goes over them, as before, and past a fire in a niche at his side. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void stillCrossesMagmaAndACampfire(GameTestHelper h) {
        lane(h, 0);
        box(h, 10, FEET - 1, MIDDLE, 11, FEET - 1, MIDDLE, Blocks.MAGMA_BLOCK);
        h.setBlock(new BlockPos(16, FEET, MIDDLE), Blocks.CAMPFIRE);
        fire(h, 20, MIDDLE + 1);
        CompanionEntity c = comes(h, 4, 26);
        h.onEachTick(() -> h.assertTrue(!c.isOnFire(), "Burns, at " + at(h, c)));
    }

    /** In the middle of a fire five blocks across he is not shut in by it: out through the flames and on to the player. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void walksOutOfAFireHeStandsIn(GameTestHelper h) {
        lane(h, 4);
        for (int x = 8; x <= 12; x++) for (int z = MIDDLE - 2; z <= MIDDLE + 2; z++) fire(h, x, z);
        CompanionEntity c = comes(h, 10, 24);
        h.runAtTickTime(60, () -> h.assertTrue(!c.getInBlockState().is(Blocks.FIRE), "Still in the fire, at " + at(h, c)));
    }

    /** An empty cart still rolling picks him up beside the player: when the player walks off, he gets out and follows on foot. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void leavesAnEmptyCartThatPickedHimUp(GameTestHelper h) {
        lane(h, 13);
        AbstractMinecart cart = cart(h, 6);
        CompanionEntity c = spawn(h, 8);
        ServerPlayer player = stands(h, c, 10);
        c.setFollowing(true);
        cart.setDeltaMovement(.3, 0, 0);
        boolean[] seated = {false};
        h.onEachTick(() -> {
            if (seated[0] || c.getVehicle() != cart) return;
            seated[0] = true;
            put(h, player, new Vec3(6.5, FEET, 2.5));
        });
        h.succeedWhen(() -> {
            h.assertTrue(seated[0], "The cart did not pick him up");
            h.assertTrue(!c.isPassenger() && c.distanceToSqr(player) <= 20, "Sits in the cart or did not come: " + c.getVehicle() + ", at " + at(h, c));
        });
    }

    /** The player rides a cart of his own ahead of him on the same line: he keeps his seat, however far that is. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void keepsHisSeatInACartWhileThePlayerRidesOne(GameTestHelper h) {
        lane(h, 1);
        CompanionEntity c = spawn(h, 6);
        ServerPlayer player = stands(h, c, 24);
        c.setFollowing(true);
        player.startRiding(cart(h, 24));
        h.assertTrue(c.startRiding(cart(h, 6)), "Not seated in the cart");
        h.onEachTick(() -> {
            h.assertTrue(c.isPassenger(), "Got out of the cart, the player riding his own, at " + at(h, c));
            if (h.getTick() >= 100) h.succeed();
        });
    }

    /** A cart at rest on a line of rails along the lane. */
    private static AbstractMinecart cart(GameTestHelper h, int x) {
        for (int i = 2; i <= 28; i++) h.setBlock(new BlockPos(i, FEET, MIDDLE), Blocks.RAIL);
        return h.spawn(EntityType.MINECART, new BlockPos(x, FEET, MIDDLE));
    }

    /** Bedrock with a lane from x 2 to x 28 cut in it, four high and so many blocks to each side of the middle. */
    private static void lane(GameTestHelper h, int side) {
        box(h, 0, 0, 0, 31, FEET + 5, 31, Blocks.BEDROCK);
        box(h, 2, FEET, MIDDLE - side, 28, FEET + 3, MIDDLE + side, Blocks.AIR);
    }

    /** Across the lane at x with a gate two high in the middle, over it open to the ceiling, and a gap at z (none: -1). */
    private static void wall(GameTestHelper h, int x, int gap) {
        for (int z = MIDDLE - 4; z <= MIDDLE + 4; z++) if (z != MIDDLE && z != gap) box(h, x, FEET, z, x, FEET + 3, z, Blocks.BEDROCK);
    }

    /** An open trapdoor: its plate, a block high, stands on the edge of its cell opposite the side it faces. */
    private static BlockState plate(Direction facing) {
        return Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.FACING, facing);
    }

    private static void fire(GameTestHelper h, int x, int z) {
        h.setBlock(new BlockPos(x, FEET - 1, z), Blocks.NETHERRACK);
        h.setBlock(new BlockPos(x, FEET, z), Blocks.FIRE);
    }

    /** Along the lane to the player by «ко мне». */
    private static CompanionEntity comes(GameTestHelper h, int from, int to) {
        CompanionEntity c = spawn(h, from);
        ServerPlayer player = stands(h, c, to);
        h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
        h.succeedWhen(() -> h.assertTrue(!c.isWorking() && c.didLastTaskSucceed() && c.distanceToSqr(player) <= 25, "Not come: " + c.getLastTaskResult() + ", at " + at(h, c)));
        return c;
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
