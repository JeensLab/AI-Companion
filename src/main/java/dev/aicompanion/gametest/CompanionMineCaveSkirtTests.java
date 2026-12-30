package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.DIAMOND_FEET;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * Stairs that meet a hall with a floor sloping down as they do: with its plugs counted as his own rock, he cut through them step after
 * step and opened the same hall again each time (ticket 126). The stairs go north from (24,22,24), stand k at (24,22-k,24-k). A hall
 * begins at column {@code z0}: in each column its floor lies right under the step of that column, so no step of it lacks a floor. Lava shut
 * in the rock a few blocks off makes it dangerous: it is plugged and never looked over.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineCaveSkirtTests {
    private static final int HALL_Z = 16, HALL_FEET = 14, HALL_LENGTH = 5, HEADROOM = 4, BELOW_THE_HALL = 9, POCKET_Y = 15;

    /** A hall east of the line of the stairs, rock to the west: he goes one step in, sees it lies to the east and turns off into the rock. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void turnsOffFromThePlugOfABigCave(GameTestHelper h) {
        mountain(h, false);
        Plugs plugs = hall(h, CENTER, CENTER + 4, HALL_Z, HALL_FEET);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        h.onEachTick(() -> {
            plugs.watch(h, c);
            onceThrough(h, c, plugs);
        });
        h.succeedWhen(() -> {
            BlockPos feet = rel(h, c.blockPosition());
            h.assertTrue(feet.getY() <= BELOW_THE_HALL, "Not below the hall yet: " + feet.toShortString() + " | " + report(c));
            h.assertTrue(plugs.any(), "SETUP: the hall was never plugged | " + report(c));
            h.assertTrue(plugs.steps() <= 1 && feet.getX() < CENTER, "He has not turned off into the rock: " + feet.toShortString() + " | " + report(c));
        });
    }

    /** The stairs turned away from the hall stay away from it, down to the diamonds in the tunnel. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterTheTurnHeDoesNotComeBackToTheHall(GameTestHelper h) {
        mountain(h);
        Plugs plugs = hall(h, CENTER, CENTER + 4, HALL_Z, HALL_FEET);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.onEachTick(() -> {
            plugs.watch(h, c);
            BlockPos feet = rel(h, c.blockPosition());
            onceThrough(h, c, plugs);
            if (feet.getY() < BELOW_THE_HALL && feet.getX() >= CENTER && feet.getZ() < HALL_Z) h.fail("Back under the hall at " + feet.toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> {
            h.assertTrue(ended(h, c, id).success(), "No diamond: " + report(c));
            h.assertTrue(plugs.any(), "SETUP: the hall was never plugged | " + report(c));
        });
    }

    /** A pocket of four cells is no reason to turn: the stairs go straight on through its plug. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void goesStraightThroughASmallPocket(GameTestHelper h) {
        mountain(h, false);
        Plugs plugs = new Plugs();
        for (int x = CENTER; x <= CENTER + 1; x++) for (int z = HALL_Z - 1; z <= HALL_Z; z++) plugs.carve(h, new BlockPos(x, POCKET_Y, z));
        CompanionEntity c = rig(h);
        start(h, c, 1);
        h.onEachTick(() -> plugs.watch(h, c));
        h.succeedWhen(() -> {
            BlockPos feet = rel(h, c.blockPosition());
            h.assertTrue(feet.getY() <= BELOW_THE_HALL, "Not below the pocket yet: " + feet.toShortString() + " | " + report(c));
            h.assertTrue(plugs.any() && plugs.steps() > 0, "SETUP: the pocket was not plugged in the way of the stairs | " + report(c));
            if (feet.getX() != CENTER) h.fail("He turned off from a pocket: " + feet.toShortString() + " | " + report(c));
        });
    }

    /** The hall on both sides and ahead: no side is clean, he goes on through as before and does not stop. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void goesOnWithTheCaveOnThreeSides(GameTestHelper h) {
        mountain(h, false);
        Plugs plugs = hall(h, CENTER - 3, CENTER + 3, HALL_Z, HALL_FEET);
        // One row further round the stand before the hall, so that no side is clear of its plugs there either.
        for (int x = CENTER - 3; x <= CENTER + 3; x++) for (int y = HALL_FEET + 1; y <= HALL_FEET + HEADROOM; y++) if (x != CENTER) plugs.carve(h, new BlockPos(x, y, HALL_Z + 1));
        CompanionEntity c = rig(h);
        start(h, c, 1);
        h.onEachTick(() -> {
            plugs.watch(h, c);
            BlockPos feet = rel(h, c.blockPosition());
            if (feet.getY() > BELOW_THE_HALL && feet.getY() <= GROUND - 2 && feet.getX() != CENTER) h.fail("He did not pass the hall straight: " + feet.toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> {
            BlockPos feet = rel(h, c.blockPosition());
            h.assertTrue(plugs.any(), "SETUP: the hall was never plugged | " + report(c));
            h.assertTrue(feet.getY() <= DIAMOND_FEET + 3 && c.isGatheringTask(), "Stopped or not down yet: " + feet.toShortString() + " | " + report(c));
        });
    }

    /**
     * The hall to one side: two sealings and the turn saves time. Main takes 6 to 10 sealings and 1247 to 1846 ticks here: the order the
     * plugs go in follows the place of the arena in the world.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aHallToOneSideIsSealedOnce(GameTestHelper h) {
        measured(h, "side", CENTER, CENTER + 4, false);
    }

    /** A hall across the way, plugs on both sides of the step: straight through it as before, not along its face. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void goesStraightThroughANarrowHallAcrossTheWay(GameTestHelper h) {
        measured(h, "across7", CENTER - 3, CENTER + 3, true);
    }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void goesStraightThroughAWideHallAcrossTheWay(GameTestHelper h) {
        measured(h, "across23", CENTER - 11, CENTER + 11, true);
    }

    /**
     * Down to three blocks over the diamonds, with the sealings and ticks written to the log. A hall {@code across} the way takes no turn:
     * he keeps the column of the stairs, and so goes as without this rule. A hall to one side is held to its sealings and ticks.
     */
    private static void measured(GameTestHelper h, String name, int x0, int x1, boolean across) {
        mountain(h, false);
        Plugs plugs = hall(h, x0, x1, HALL_Z, HALL_FEET);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        int[] seen = {0, 0};
        boolean[] sealing = {false}, done = {false};
        h.onEachTick(() -> {
            if (done[0]) return;
            plugs.watch(h, c);
            BlockPos feet = rel(h, c.blockPosition());
            if (across && feet.getY() > DIAMOND_FEET + 3 && feet.getY() <= GROUND && feet.getX() != CENTER) h.fail("He turned from a hall across the way: " + feet.toShortString() + " | " + report(c));
            seen[1]++;
            boolean now = c.expeditionCavePhase().equals("SEAL");
            if (now && !sealing[0]) seen[0]++;
            sealing[0] = now;
        });
        h.succeedWhen(() -> {
            BlockPos feet = rel(h, c.blockPosition());
            h.assertTrue(feet.getY() <= DIAMOND_FEET + 3, "Not down yet: " + feet.toShortString() + " | " + report(c));
            if (!done[0]) dev.aicompanion.AICompanionMod.LOGGER.info("SKIRT {} sealings={} ticks={}", name, seen[0], seen[1]);
            done[0] = true;
            h.assertTrue(plugs.any() && (across || seen[0] <= 2 && seen[1] <= 1150), name + ": " + seen[0] + " sealings, " + seen[1] + " ticks | " + report(c));
        });
    }

    /** The turn away from the hall opens a room with a zombie and fails: straight on is still open, so the stairs are not given up. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aFailedTurnFromTheCaveDoesNotCostTheStairs(GameTestHelper h) {
        mountain(h, false);
        Plugs plugs = hall(h, CENTER, CENTER + 4, HALL_Z, HALL_FEET);
        h.setBlock(new BlockPos(CENTER + 1, HALL_FEET, HALL_Z), Blocks.BEDROCK);
        for (int x = CENTER - 5; x <= CENTER - 2; x++) for (int y = HALL_FEET; y <= HALL_FEET + 2; y++) for (int z = HALL_Z - 1; z <= HALL_Z + 1; z++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(CENTER - 4, HALL_FEET, HALL_Z));
        CompanionEntity c = rig(h);
        start(h, c, 1);
        h.onEachTick(() -> {
            plugs.watch(h, c);
            h.assertTrue(c.mineSite().backtracks() == 0 && !c.expeditionStage().equals("BACKTRACK"), "He backed up his stairs at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> {
            BlockPos feet = rel(h, c.blockPosition());
            h.assertTrue(plugs.any() && feet.getY() <= BELOW_THE_HALL, "Not below the hall yet: " + feet.toShortString() + " | " + report(c));
        });
    }

    /**
     * Four walls of bedrock turn him four times before the hall: the hall takes no fifth turn, the turns left are for what cannot be cut,
     * and the bedrock past the hall is still got round.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCaveTakesNoTurnAfterFourSoThatRockStillCan(GameTestHelper h) {
        mountain(h, false);
        int hallZ = 20;
        Plugs plugs = hall(h, CENTER, CENTER + 4, hallZ, 10);
        BlockPos past = new BlockPos(CENTER, 5, hallZ - HALL_LENGTH - 1);
        for (BlockPos wall : new BlockPos[]{new BlockPos(24, 20, 21), new BlockPos(20, 18, 22), new BlockPos(21, 16, 26), new BlockPos(25, 14, 25), past}) h.setBlock(wall, Blocks.BEDROCK);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        boolean[] through = {false};
        h.onEachTick(() -> {
            plugs.watch(h, c);
            BlockPos feet = rel(h, c.blockPosition());
            through[0] |= feet.getX() == CENTER && feet.getY() <= past.getY() && feet.getZ() == past.getZ() + 1;
        });
        h.succeedWhen(() -> {
            BlockPos feet = rel(h, c.blockPosition());
            h.assertTrue(through[0], "He has not gone straight through the hall to the wall past it: " + feet.toShortString() + " | " + report(c));
            h.assertTrue(plugs.any() && feet.getX() < CENTER && feet.getY() <= DIAMOND_FEET + 1 && c.isGatheringTask(), "Not round the last wall: " + feet.toShortString() + " | " + report(c));
        });
    }

    /** «Стоп» once the hall is plugged, then the order again: the plugs are forgotten with the order, and he still cuts one of them only. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void stoppedAfterTheSealAndSentOnHeStillTurnsOff(GameTestHelper h) {
        mountain(h, false);
        Plugs plugs = hall(h, CENTER, CENTER + 4, HALL_Z, HALL_FEET);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            plugs.watch(h, c);
            if (!stopped[0] && plugs.any() && c.expeditionCavePhase().equals("IDLE")) {
                stopped[0] = true;
                c.stopGatheringForPlayer();
                start(h, c, 1);
            }
            onceThrough(h, c, plugs);
        });
        h.succeedWhen(() -> {
            BlockPos feet = rel(h, c.blockPosition());
            h.assertTrue(stopped[0], "SETUP: never stopped | " + report(c));
            h.assertTrue(feet.getY() <= BELOW_THE_HALL, "Not below the hall yet: " + feet.toShortString() + " | " + report(c));
            h.assertTrue(plugs.steps() <= 1 && feet.getX() < CENTER, "He has not turned off into the rock: " + feet.toShortString() + " | " + report(c));
        });
    }

    /** Below the hall the count of the steps through his own plugs is final. */
    private static void onceThrough(GameTestHelper h, CompanionEntity c, Plugs plugs) {
        if (rel(h, c.blockPosition()).getY() <= BELOW_THE_HALL && plugs.steps() > 1) h.fail("He cut through his own plugs in " + plugs.steps() + " steps | " + report(c));
    }

    /** Columns {@code x0..x1} of {@code HALL_LENGTH} rows from {@code z0} north; {@code feet}: the height of the step in row {@code z0}. */
    private static Plugs hall(GameTestHelper h, int x0, int x1, int z0, int feet) {
        Plugs plugs = new Plugs();
        for (int i = 0; i < HALL_LENGTH; i++) for (int x = x0; x <= x1; x++) for (int y = feet - i; y <= feet + HEADROOM; y++) plugs.carve(h, new BlockPos(x, y, z0 - i));
        h.setBlock(new BlockPos(CENTER + 7, feet - 3, z0), Blocks.LAVA);
        return plugs;
    }

    /** The carved cells: which of them a block was put into, and in which columns such a block was cut out again. */
    private static final class Plugs {
        private final Set<BlockPos> cells = new HashSet<>(), plugged = new HashSet<>();
        private final Set<Integer> cut = new HashSet<>();

        void carve(GameTestHelper h, BlockPos cell) {
            h.setBlock(cell, Blocks.AIR);
            cells.add(cell);
        }

        void watch(GameTestHelper h, CompanionEntity c) {
            h.assertTrue(c.isAlive(), "Died at " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
            for (BlockPos cell : cells) {
                var state = h.getBlockState(cell);
                if (state.is(Blocks.COBBLESTONE) || state.is(Blocks.STONE) || state.is(Blocks.DIRT) || state.is(Blocks.COBBLED_DEEPSLATE)) plugged.add(cell);
                else if (state.isAir() && plugged.contains(cell)) cut.add(cell.getZ());
            }
        }

        boolean any() { return !plugged.isEmpty(); }

        int steps() { return cut.size(); }
    }
}
