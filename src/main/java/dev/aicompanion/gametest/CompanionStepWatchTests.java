package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Pushed off the way he walks, he does not stand at a wall (CompanionStepWatch, ticket 81). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStepWatchTests {
    private static final int FEET = 2, MIDDLE = 15;

    /**
     * The door of a house cut from a live game (26.12): water flows along the wall, away from the door. Coming along the wall against it,
     * he passed the cell before the door at its edge and was swept into the wall beside the door, where he stood for 65 s.
     */
    @GameTest(template = "house_door_current", timeoutTicks = 400)
    public static void entersADoorBesideACurrent(GameTestHelper h) {
        CompanionEntity c = spawn(h, new Vec3(10.5, 3, 7.5));
        BlockPos goal = h.absolutePos(new BlockPos(6, 3, 4));
        h.onEachTick(() -> walk(c, goal));
        h.succeedWhen(() -> h.assertTrue(c.blockPosition().equals(goal), "Not in the house, at " + c.position().subtract(h.absoluteVec(Vec3.ZERO))));
    }

    /**
     * A flooded passage one wide (live game 31.12): the current comes down it at him and turns off beside the corner he goes round. It pressed
     * him out of the middle of his cell, his side met the corner's block, and he pushed into it for sixteen minutes. Both sides, four ways.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void goesUpAFloodedPassageNorth(GameTestHelper h) { passage(h, Direction.NORTH, false); }
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void goesUpAFloodedPassageEast(GameTestHelper h) { passage(h, Direction.EAST, false); }
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void goesUpAFloodedPassageSouth(GameTestHelper h) { passage(h, Direction.SOUTH, false); }
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void goesUpAFloodedPassageWest(GameTestHelper h) { passage(h, Direction.WEST, false); }

    /** The current runs straight across the passage, the way on begins between two corners. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void crossesACurrentIntoAPassageNorth(GameTestHelper h) { passage(h, Direction.NORTH, true); }
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void crossesACurrentIntoAPassageEast(GameTestHelper h) { passage(h, Direction.EAST, true); }
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void crossesACurrentIntoAPassageSouth(GameTestHelper h) { passage(h, Direction.SOUTH, true); }
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void crossesACurrentIntoAPassageWest(GameTestHelper h) { passage(h, Direction.WEST, true); }

    /** Two of them side by side, one the mirror of the other. Cells are counted along the way and to the side the current runs off to; 0, 0 is the one before the corner. */
    private static void passage(GameTestHelper h, Direction way, boolean across) {
        box(h, 0, 0, 0, 31, FEET + 4, 31, Blocks.BEDROCK);
        int[][] cells = across ? new int[][]{{-3, 0}, {-2, 0}, {-1, 0}, {0, -2}, {0, -1}, {0, 0}, {0, 1}, {0, 2}, {0, 3}, {1, 0}, {2, 0}, {3, 0}, {4, 0}, {5, 0}}
                : new int[][]{{-2, 1}, {-1, -1}, {-1, 0}, {-1, 1}, {-1, 2}, {0, 0}, {0, 1}, {1, 0}, {2, 0}, {3, 0}, {4, 0}, {5, 0}, {6, 0}, {7, 0}};
        int[] source = across ? new int[]{0, -2} : new int[]{4, 0}, from = across ? new int[]{-3, 0} : new int[]{-1, 2}, to = {across ? 5 : 7, 0};
        List<CompanionEntity> walkers = new ArrayList<>();
        List<BlockPos> goals = new ArrayList<>();
        for (int side : new int[]{1, -1}) {
            Direction off = side > 0 ? way.getClockWise() : way.getCounterClockWise();
            java.util.function.Function<int[], BlockPos> at = cell -> new BlockPos(MIDDLE, FEET, MIDDLE).relative(off, 8 + cell[1]).relative(way, cell[0] - 2);
            for (int[] cell : cells) for (int up = 0; up < 2; up++) h.setBlock(at.apply(cell).above(up), Blocks.AIR);
            h.setBlock(at.apply(source), Blocks.WATER);
            walkers.add(spawn(h, at.apply(from).getBottomCenter()));
            goals.add(h.absolutePos(at.apply(to)));
        }
        h.onEachTick(() -> {
            // The water has run its way by then.
            if (h.getTick() >= 80) for (int i = 0; i < 2; i++) walk(walkers.get(i), goals.get(i));
        });
        h.succeedWhen(() -> { for (int i = 0; i < 2; i++) h.assertTrue(walkers.get(i).blockPosition().equals(goals.get(i)),
                (i == 0 ? "Right" : "Left") + " one not there, at " + at(h, walkers.get(i))); });
    }

    /** Something no search sees stops him in the short lane (as the current did in the live game): half a minute of it, and he goes round by the long one. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void goesAnotherWayAfterHalfAMinuteOfTheSameJam(GameTestHelper h) {
        lane(h, 0);
        box(h, 5, FEET, MIDDLE - 6, 5, FEET + 3, MIDDLE, Blocks.AIR);
        box(h, 5, FEET, MIDDLE - 6, 20, FEET + 3, MIDDLE - 6, Blocks.AIR);
        box(h, 20, FEET, MIDDLE - 6, 20, FEET + 3, MIDDLE, Blocks.AIR);
        CompanionEntity c = spawn(h, new Vec3(3.5, FEET, MIDDLE + .5));
        c.setFollowing(false);
        BlockPos goal = h.absolutePos(new BlockPos(24, FEET, MIDDLE));
        h.onEachTick(() -> { stopAt(h, c, 12.7); walk(c, goal); });
        h.succeedWhen(() -> {
            h.assertTrue(c.blockPosition().equals(goal), "Not there, at " + at(h, c));
            h.assertTrue(!c.autonomyLine().startsWith("Застрял"), "Called for help though there was a way");
        });
    }

    /** The same with no other way, the player waiting beyond it: after a minute, and not much later, he says so, and once. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void saysHeIsStuckAfterAMinute(GameTestHelper h) {
        lane(h, 0);
        CompanionEntity c = spawn(h, new Vec3(3.5, FEET, MIDDLE + .5));
        var player = h.getLevel().getPlayerByUUID(c.getOwnerId());
        Vec3 there = h.absoluteVec(new Vec3(26.5, FEET, MIDDLE + .5));
        player.teleportTo(there.x, there.y, there.z);
        c.setFollowing(true);
        long[] stopped = {0}, said = {0, 0};
        h.onEachTick(() -> {
            if (stopAt(h, c, 12.7) && stopped[0] == 0) stopped[0] = h.getTick();
            if (c.autonomyLine().startsWith("Застрял") && c.autonomyLineSerial() != said[1]) {
                h.assertTrue(said[0] == 0, "Said it again after " + (h.getTick() - said[0]) + " ticks");
                said[0] = h.getTick(); said[1] = c.autonomyLineSerial();
            }
            if (stopped[0] == 0 || h.getTick() < stopped[0] + 2000) return;
            h.assertTrue(said[0] > 0 && said[0] - stopped[0] >= 1100 && said[0] - stopped[0] <= 1400, "Stopped at " + stopped[0] + ", said at " + said[0] + ", at " + at(h, c) + ", " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** The same in rock he can dig: he does not stand there, he cuts his way out past it and comes to the player. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void digsRoundWhatJamsHim(GameTestHelper h) {
        lane(h, 0);
        box(h, 9, FEET, MIDDLE - 3, 17, FEET + 3, MIDDLE - 1, Blocks.STONE);
        box(h, 9, FEET, MIDDLE + 1, 17, FEET + 3, MIDDLE + 3, Blocks.STONE);
        CompanionEntity c = spawn(h, new Vec3(3.5, FEET, MIDDLE + .5));
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE));
        var player = h.getLevel().getPlayerByUUID(c.getOwnerId());
        Vec3 there = h.absoluteVec(new Vec3(26.5, FEET, MIDDLE + .5));
        player.teleportTo(there.x, there.y, there.z);
        c.setFollowing(true);
        h.onEachTick(() -> stopAt(h, c, 12.7));
        h.succeedWhen(() -> h.assertTrue(c.distanceTo(player) < 5, "Not by the player, at " + at(h, c) + ", " + c.getLastTaskResult()));
    }

    /** No farther than this along the lane in the middle, as by a block in the next cell. */
    private static boolean stopAt(GameTestHelper h, CompanionEntity c, double x) {
        Vec3 at = c.position().subtract(h.absoluteVec(Vec3.ZERO));
        if (at.x <= x || at.x > x + 1 || Math.abs(at.z - MIDDLE - .5) > .5) return false;
        c.setPos(h.absoluteVec(new Vec3(x, at.y, at.z)));
        return true;
    }

    /** Put behind a wall in the middle of a walk, as by a blow: the next node is straight through it. He still gets there. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void getsThereFromBehindAWall(GameTestHelper h) {
        lane(h, 2);
        box(h, 6, FEET, MIDDLE, 22, FEET + 3, MIDDLE, Blocks.BEDROCK);
        CompanionEntity c = spawn(h, new Vec3(4.5, FEET, MIDDLE - .5));
        BlockPos goal = h.absolutePos(new BlockPos(24, FEET, MIDDLE - 1));
        boolean[] pushed = {false};
        h.onEachTick(() -> {
            if (!pushed[0] && c.position().x - h.absoluteVec(Vec3.ZERO).x > 14) {
                pushed[0] = true;
                Vec3 behind = h.absoluteVec(new Vec3(14.3, FEET, MIDDLE + 1.5));
                c.setPos(behind.x, behind.y, behind.z);
            }
            walk(c, goal);
        });
        h.succeedWhen(() -> h.assertTrue(pushed[0] && c.blockPosition().equals(goal), "Not there, at " + at(h, c)));
    }

    /**
     * Put behind the end of a wall with a pit eight deep between him and the node he passed: walked straight back to it, he fell in.
     * The way is searched from where he stands, and he goes round unhurt.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void goesRoundAPitHeWasPushedBehind(GameTestHelper h) {
        int feet = 10;
        box(h, 0, 0, 0, 31, feet + 4, 31, Blocks.BEDROCK);
        box(h, 2, feet, 13, 28, feet + 3, 19, Blocks.AIR);
        box(h, 16, feet, 14, 22, feet + 3, 15, Blocks.BEDROCK);
        box(h, 13, feet - 8, 14, 15, feet - 1, 15, Blocks.AIR);
        CompanionEntity c = spawn(h, new Vec3(4.5, feet, 13.5));
        BlockPos goal = h.absolutePos(new BlockPos(26, feet, 13));
        boolean[] pushed = {false};
        h.onEachTick(() -> {
            Path path = c.getNavigation().getPath();
            if (!pushed[0] && path != null && !path.isDone() && path.getNextNodePos().getX() - h.absolutePos(BlockPos.ZERO).getX() == 16) {
                pushed[0] = true;
                Vec3 to = h.absoluteVec(new Vec3(16.5, feet, 16.5));
                c.setPos(to.x, to.y, to.z);
            }
            h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt, at " + at(h, c));
            walk(c, goal);
        });
        h.succeedWhen(() -> h.assertTrue(pushed[0] && c.blockPosition().equals(goal), "Not there, at " + at(h, c)));
    }

    /** Upstream in a lane one wide, water flowing against him from two springs, the second stretch over his head at first. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void getsUpAStreamInANarrowLane(GameTestHelper h) {
        lane(h, 0);
        h.setBlock(new BlockPos(13, FEET, MIDDLE), Blocks.WATER);
        h.setBlock(new BlockPos(24, FEET + 2, MIDDLE), Blocks.WATER);
        CompanionEntity c = spawn(h, new Vec3(3.5, FEET, MIDDLE + .5));
        BlockPos goal = h.absolutePos(new BlockPos(27, FEET, MIDDLE));
        h.onEachTick(() -> walk(c, goal));
        h.succeedWhen(() -> h.assertTrue(c.blockPosition().equals(goal), "Not there, at " + at(h, c)));
    }

    /**
     * Held where he is, as by what no search helps with, a parrot on his shoulder and a cow at his back: neither is in his way, and the
     * way is searched again ever more rarely, ten seconds apart at the last.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1300)
    public static void searchesEverMoreRarelyWhileHeld(GameTestHelper h) {
        lane(h, 0);
        CompanionEntity c = spawn(h, new Vec3(6.5, FEET, MIDDLE + .5));
        var parrot = h.spawn(EntityType.PARROT, new BlockPos(6, FEET, MIDDLE));
        parrot.setTame(true, false);
        Cow cow = h.spawn(EntityType.COW, new BlockPos(5, FEET, MIDDLE));
        cow.setNoAi(true);
        BlockPos goal = h.absolutePos(new BlockPos(20, FEET, MIDDLE));
        Vec3 held = h.absoluteVec(new Vec3(6.5, FEET, MIDDLE + .5));
        List<Long> searched = new ArrayList<>();
        // The player waits back at the lane's end: overlapping him where he is held, the player would be someone in the way.
        h.getLevel().players().stream().filter(p -> p.getUUID().equals(c.getOwnerId())).forEach(p -> {
            Vec3 back = h.absoluteVec(new Vec3(4.5, FEET, MIDDLE + .5));
            p.teleportTo(back.x, back.y, back.z);
        });
        h.onEachTick(() -> {
            if (!parrot.isPassenger()) parrot.startRiding(c, true);
            c.setPos(held.x, held.y, held.z);
            c.setDeltaMovement(0, -.0784, 0); // pushes of the cow forgotten, gravity kept: onGround stays
            cow.setPos(held.x - .7, held.y, held.z);
            walk(c, goal);
            if (jammed(c).size() > searched.size()) searched.add(h.getTick());
            if (h.getTick() < 1200) return;
            AICompanionMod.LOGGER.info("Searched while held at ticks {}", searched);
            h.assertTrue(parrot.isPassenger(), "The parrot fell off");
            h.assertTrue(searched.size() >= 4 && searched.size() <= 9, "Searched at " + searched);
            // The second search two seconds after the first, the third four after it, the fourth eight: never again within two.
            // Later ones may be rarer still, when the caller's own new way begins the count anew.
            for (int i = 1; i < searched.size(); i++)
                h.assertTrue(searched.get(i) - searched.get(i - 1) >= (i < 4 ? 20L << i : 40), "Searched at " + searched);
            h.succeed();
        });
    }

    /** Someone alive and solid stands in the lane: he waits behind them, the way is not at fault. (Past a cow he squeezes: nothing to wait for.) */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void waitsBehindSomeoneHeCannotPass(GameTestHelper h) {
        lane(h, 0);
        var other = h.spawn(EntityType.SHULKER, new BlockPos(12, FEET, MIDDLE));
        other.setNoAi(true);
        CompanionEntity c = spawn(h, new Vec3(4.5, FEET, MIDDLE + .5));
        BlockPos goal = h.absolutePos(new BlockPos(20, FEET, MIDDLE));
        h.onEachTick(() -> {
            walk(c, goal);
            if (h.getTick() < 200) return;
            h.assertTrue(c.position().x - h.absoluteVec(Vec3.ZERO).x > 10, "Did not come up to them, at " + at(h, c));
            h.assertTrue(c.position().x < other.position().x, "Got past, nothing was proved, at " + at(h, c));
            h.assertTrue(jammed(c).isEmpty(), "Counted as jammed behind someone: " + jammed(c));
            h.succeed();
        });
    }

    /** A door, a gate, shallow water, a jump over a pit and a ladder: an ordinary walk is never counted as jammed. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void neverCountsAnOrdinaryWalkAsJammed(GameTestHelper h) {
        int feet = 6;
        box(h, 0, 0, MIDDLE - 2, 31, feet + 8, MIDDLE + 2, Blocks.BEDROCK);
        box(h, 2, feet, MIDDLE, 28, feet + 6, MIDDLE, Blocks.AIR);
        box(h, 6, feet + 2, MIDDLE, 6, feet + 6, MIDDLE, Blocks.BEDROCK);
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        h.setBlock(new BlockPos(6, feet, MIDDLE), door);
        h.setBlock(new BlockPos(6, feet + 1, MIDDLE), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(new BlockPos(9, feet, MIDDLE), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.EAST));
        box(h, 12, feet - 1, MIDDLE, 14, feet - 1, MIDDLE, Blocks.WATER);
        box(h, 17, feet - 2, MIDDLE, 17, feet - 1, MIDDLE, Blocks.AIR);
        box(h, 22, feet, MIDDLE, 28, feet + 2, MIDDLE, Blocks.BEDROCK);
        for (int y = feet; y <= feet + 2; y++) h.setBlock(new BlockPos(21, y, MIDDLE), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        CompanionEntity c = spawn(h, new Vec3(3.5, feet, MIDDLE + .5));
        BlockPos goal = h.absolutePos(new BlockPos(26, feet + 3, MIDDLE));
        h.onEachTick(() -> walk(c, goal));
        h.succeedWhen(() -> {
            h.assertTrue(c.blockPosition().equals(goal), "Not there, at " + at(h, c));
            h.assertTrue(jammed(c).isEmpty(), "Counted as jammed: " + jammed(c));
        });
    }

    /** The journal's step_jammed lines of this companion. */
    private static List<String> jammed(CompanionEntity c) {
        CompanionDiagnostics.flush();
        var directory = FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        List<String> lines = new ArrayList<>();
        for (String name : List.of("companion-1.jsonl", "companion-latest.jsonl")) {
            try { lines.addAll(Files.readAllLines(directory.resolve(name))); } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        }
        return lines.stream().filter(line -> line.contains("\"step_jammed\"") && line.contains(c.getUUID().toString())).toList();
    }

    private static String at(GameTestHelper h, CompanionEntity c) { return c.position().subtract(h.absoluteVec(Vec3.ZERO)).toString(); }

    /** Bedrock with a lane from x 2 to x 28 cut in it, so many blocks to each side of the middle. */
    private static void lane(GameTestHelper h, int side) {
        box(h, 0, 0, 0, 31, FEET + 5, 31, Blocks.BEDROCK);
        box(h, 2, FEET, MIDDLE - side, 28, FEET + 3, MIDDLE + side, Blocks.AIR);
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }

    /** As the work does: the same way is given to him again while it lasts, a new one once it is over. */
    private static void walk(CompanionEntity c, BlockPos goal) {
        if (c.blockPosition().equals(goal)) return;
        Path path = c.getNavigation().createPath(goal, 0);
        if (path != null) c.getNavigation().moveTo(path, 1);
    }

    private static CompanionEntity spawn(GameTestHelper h, Vec3 at) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), BlockPos.containing(at));
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        Vec3 stand = h.absoluteVec(at);
        owner.teleportTo(stand.x, stand.y, stand.z);
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.moveTo(stand.x, stand.y, stand.z);
        return c;
    }
}
