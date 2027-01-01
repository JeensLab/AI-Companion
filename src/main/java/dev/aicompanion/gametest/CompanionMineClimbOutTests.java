package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.SIZE;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * Run p1a/void (seed 20261031): the record of a mine started again under the ground held a pit, and above it only the entrance on the surface
 * nine blocks up, with nothing of the way between; the pit is roofed, no walk or floor reaches that cell, and the climb ended «путь наверх закрыт»
 * with an iron pickaxe and shovels in the bag. Arena as in the other mine tests; the pit is a small copy of the shape of the record.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineClimbOutTests {
    private static final String SURFACE = "surface";
    /** Where the record's entrance lies from the one on the surface, as in the run. */
    private static final int EAST = 7, SOUTH = 2, BELOW = 9;
    /** The pit reaches up to the soil under the turf, which is its roof. */
    private static final int PIT_TOP = GROUND - 2, SOIL = 31, SURFACE_MARGIN = 2;
    /** The deep pit: its feet in the deepslate over the diamond ring, east of the surface entrance, and the old stand further east through the rock. */
    private static final int DEEP_EAST = 6, DEEP_FEET = 3, OLD_STAND_EAST = 8, LAKE = 1;
    /** The ground taken down east of the entrance: five layers, below the entrance's two of margin; the terrace from four blocks east, the trench round twelve east. */
    private static final int TERRACE_DEPTH = 5, TERRACE_FROM = 4, TRENCH_EAST = 12;
    /** The same terrace taken down past the slope a climb may come out on. */
    private static final int DEEP_TERRACE_DEPTH = 9;
    /** The cave with a hole in its roof: his feet eight under the turf, the cave nine across, three high. */
    private static final int CAVE_BELOW = 8, CAVE_HALF = 4;
    /** A corridor of his own off the stairs, the ramp from its far end up to the turf, and the chasm in its floor. */
    private static final int TOP_STEPS = 10, CORRIDOR_Y = 12, CORRIDOR_Z = 14, RAMP_X = 3, START_X = 18, BACK_DOWN_FEET = 14, ENTRANCE_X = 5, CHASM_FROM = 9, CHASM_TO = 11, CHASM_DEPTH = 3;
    /** Wear of the iron pickaxe past what is kept for ore. */
    private static final int IRON_WORN = 191;
    /**
     * The cave of the empty bag: his old stairs come down ten stands, a passage two high leads off their foot into the cave, and he stands in the middle of its
     * floor four under that foot, air for four cells on every side. The passage is three cells, or so long that the foot is farther than a short staircase reaches.
     */
    private static final int OLD_STEPS = 10, UNDER_FOOT = 4, NEAR_PASSAGE = 3, FAR_STAIRS_X = 12, FAR_PASSAGE = 25;
    /** What the staircases of a climb are said with: the short one to his old stairs, the one to the surface. */
    private static final String TO_WAY = "прокапываю к ней ступени", NEW_STAIRS = "прокапываю новую";
    /** The slots of the two pickaxes and the torches of {@link #roofedPit}; restarts that leave no rescue to dig him out; how far up a step out of the pit's floor is no climb. */
    private static final int STONE_SLOT = 0, IRON_SLOT = 1, TORCH_SLOT = 3, SPENT_RESTARTS = 4, NO_CLIMB = 1;

    /** The lowest layer of what lines caves, over the deepslate. */
    private static final int LINING_FROM = 11;
    /** The fifth stand of the staircase out of the deep pit, come to from the east. */
    private static final BlockPos DEAD_END = new BlockPos(-3, 5, 2);

    private CompanionMineClimbOutTests() { }

    /** The pit, the record and a bag of a pickaxe with wear to spare: he cuts his way through the rock and the roof, and walks to the surface. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsHisWayOutOfARoofedPitWhenTheRecordHasNoWayUp(GameTestHelper h) {
        CompanionEntity c = roofedPit(h, false);
        BlockPos stand = c.mineSite().stands().get(0);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        climb(h, c, stand, result -> {
            h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c));
            h.assertTrue(count(c, Items.COBBLESTONE) > 0, "No stone of the way he cut came into the bag | " + report(c));
        });
    }

    /**
     * Runs void-5 (seed 20261031), void-2 (seed 7), restart (seed 314159) of 06.11: the record of a mine started again at the bottom holds a pit, and
     * above it a cell of the old record eight blocks off through solid rock and the entrance on the surface far up; no walk, no plug and no rescue
     * opens that, and the diamonds stayed down there with «путь наверх закрыт». He cuts a staircase of his own up to the surface instead.
     * Run descent of seed 7 (21.11): the step two under the entrance takes the turf off over it, and the climb ended there under the sky, at the
     * bottom of the slot of his own stairs, with no walk out of it; the stairs end at the first step he walks out of onto the land, a block
     * under it, not in the slot and not on at the entrance.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void cutsAStaircaseToTheSurfaceWhenTheWayAboveIsShutByRock(GameTestHelper h) {
        CompanionEntity c = deepPit(h);
        BlockPos stand = c.mineSite().stands().get(0);
        int surface = h.absolutePos(new BlockPos(0, GROUND, 0)).getY();
        List<BlockPos> recorded = List.copyOf(c.mineSite().above());
        climb(h, c, stand, result -> {
            h.assertTrue(result.success() && c.getBlockY() == surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", not on the step out of his stairs at " + surface + " | " + report(c));
            h.assertTrue(!recorded.containsAll(c.mineSite().above()), "The staircase he cut is not in the record of the way up | " + report(c));
        });
    }

    /** Game of 30.12, on the way to the dragon: a moss block over his head at the wall of a lush cave, and the climb and the whole goal ended there. What lines caves is cut like rock. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void cutsUpThroughWhatLinesTheCaves(GameTestHelper h) {
        CompanionEntity c = deepPit(h);
        var lining = List.of(Blocks.MOSS_BLOCK, Blocks.CLAY, Blocks.DRIPSTONE_BLOCK, Blocks.CALCITE, Blocks.SMOOTH_BASALT);
        for (int layer = 0; layer < lining.size(); layer++) for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++)
            h.setBlock(new BlockPos(x, LINING_FROM + layer, z), lining.get(layer));
        climbsOut(h, c, null);
    }

    /** The first staircase runs into a pocket of bedrock, shut over his head and on three sides: he goes back a step and cuts another way. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void goesBackAStepOutOfADeadEnd(GameTestHelper h) {
        CompanionEntity c = deepPit(h);
        BlockPos end = rel(h, c.mineSite().stands().get(0)).offset(DEAD_END);
        for (int y = 0; y <= 2; y++) for (int dx = -1; dx <= 0; dx++) for (int dz = -1; dz <= 1; dz++)
            if (y == 2 || dx < 0 || dz != 0) h.setBlock(end.offset(dx, y, dz), Blocks.BEDROCK);
        climbsOut(h, c, h.absolutePos(end));
    }

    /** {@code through}: a cell his staircase must have led to, or the scene shows nothing; null when any will do. */
    private static void climbsOut(GameTestHelper h, CompanionEntity c, BlockPos through) {
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        climb(h, c, c.mineSite().stands().get(0), result -> {
            var way = c.mineSite().above();
            h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at " + rel(h, c.blockPosition()) + ", the surface is at " + (GROUND + 1) + " | " + report(c));
            h.assertTrue(through == null || way.contains(through), "His stairs went by the dead end: " + way.stream().map(cell -> rel(h, cell).toShortString()).toList());
        });
    }

    /**
     * Runs descent and void of seed 7 (07.11): a pocket of an aquifer, water over the rock of every column round him, so no step up may be
     * cut, and «путь наверх закрыт» with the diamonds in his bag. The way is level first, out from under the water, and up from there.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void tunnelsLevelOutFromUnderALakeBeforeCuttingUp(GameTestHelper h) {
        CompanionEntity c = underLake(h);
        BlockPos stand = c.mineSite().stands().get(0);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        climb(h, c, stand, result -> h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c)));
    }

    /** The same pit in bedrock: no cut gets anywhere, the climb ends once, said as it is, and he is still down there. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void endsTheClimbOnceWhenThePitCannotBeCutOutOf(GameTestHelper h) {
        CompanionEntity c = roofedPit(h, true);
        BlockPos stand = c.mineSite().stands().get(0);
        climb(h, c, stand, result -> {
            h.assertTrue(!result.success() && result.message().contains("путь наверх закрыт"), "The climb out of bedrock ended: " + result.message() + " | " + report(c));
            h.assertTrue(!result.message().contains("дерева"), "Sent up for diamonds or wood, he speaks of wood only: " + result.message());
            h.assertTrue(c.getBlockY() < h.absolutePos(new BlockPos(0, PIT_TOP + 1, 0)).getY(), "He left a pit of bedrock | " + report(c));
        });
    }

    /**
     * Run water of seed 7 (20.11): sent up for wood, he came out under the open sky on a slope five blocks below the entrance of his mine, and the climb
     * went on to a cell of his old stairs below him; the self-rescue dug him down into a pit of his own, and from there no tree was in reach. Open
     * ground under the sky is the surface whatever the height of the entrance: the climb ends where he stands.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void endsTheClimbOnOpenGroundBelowTheEntrance(GameTestHelper h) {
        BlockPos stand = lowered(h, CENTER + TERRACE_FROM, SIZE - 2);
        CompanionEntity c = lost(h, stand);
        climb(h, c, h.absolutePos(stand), true, result -> h.assertTrue(result.success() && c.getBlockY() == h.absolutePos(stand).getY() && c.blockPosition().distManhattan(h.absolutePos(stand)) <= 2,
                "He said «" + result.message() + "» at " + c.blockPosition() + ", not on the open ground at " + h.absolutePos(stand) + " | " + report(c)));
    }

    /**
     * Seed 20261031, runs descent and lava of the mine world: the climb for the diamonds' hand-over came out on the slope of a canyon seven to nineteen blocks
     * below the entrance, open ground to its eye, and ended there; the walk to the player went on through the caves under him and ended «Не могу к тебе пройти»
     * five times over. Open ground that deep is no surface: the climb goes on out of it, up to the height of the entrance.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void goesOnUpFromOpenGroundFarBelowTheEntrance(GameTestHelper h) {
        BlockPos stand = lowered(h, CENTER + TERRACE_FROM, SIZE - 2, DEEP_TERRACE_DEPTH);
        CompanionEntity c = lost(h, stand);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        climb(h, c, h.absolutePos(stand), true, result -> h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c)));
    }

    /** The floor of a trench three wide is under the sky too, but walled on both sides: no surface to fetch wood on, so the climb goes on out of it. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void goesOnOutOfATrenchUnderTheSky(GameTestHelper h) {
        BlockPos stand = lowered(h, CENTER + TRENCH_EAST - 1, CENTER + TRENCH_EAST + 1);
        CompanionEntity c = lost(h, stand);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        climb(h, c, h.absolutePos(stand), true, result -> h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c)));
    }

    /**
     * Review of 21.11: a cave under the rock with one hole in its roof right over him. He is under the sky, and the air of the cave round him is no
     * ground under it: no surface to fetch wood on, so the climb goes on out.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void goesOnOutOfACaveUnderAHoleInItsRoof(GameTestHelper h) {
        mountain(h, false);
        BlockPos stand = new BlockPos(CENTER + TRENCH_EAST, GROUND - CAVE_BELOW, CENTER);
        for (int x = -CAVE_HALF; x <= CAVE_HALF; x++) for (int z = -CAVE_HALF; z <= CAVE_HALF; z++) for (int y = 0; y <= 2; y++) h.setBlock(stand.offset(x, y, z), Blocks.AIR);
        for (int y = 3; stand.getY() + y <= GROUND; y++) h.setBlock(stand.above(y), Blocks.AIR);
        CompanionEntity c = lost(h, stand);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        climb(h, c, h.absolutePos(stand), true, result -> h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c)));
    }

    /**
     * Run s1a/void-2: the record has a gap below the upper stairs. The only walk across it is a corridor and a ramp to the surface, over the ground and down
     * the stairs. Once out on the surface the climb has done its work: he must not go back down the stairs for the cell beyond the gap, to walk up them again.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aClimbAcrossAGapEndsOnTheSurfaceItReaches(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        for (int slot = 0; slot < 6; slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        CompanionMineSite site = c.mineSite();
        site.start(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), Direction.NORTH);
        for (int k = 1; k <= TOP_STEPS; k++) {
            BlockPos stand = new BlockPos(CENTER, GROUND + 1 - k, CENTER - k);
            for (int y = 0; y <= 2; y++) h.setBlock(stand.above(y), Blocks.AIR);
            site.reached(h.absolutePos(stand));
        }
        for (int x = RAMP_X; x <= START_X; x++) for (int y = 0; y <= 2; y++) h.setBlock(new BlockPos(x, CORRIDOR_Y + y, CORRIDOR_Z), Blocks.AIR);
        for (int rise = 1; rise <= GROUND - CORRIDOR_Y; rise++) for (int y = CORRIDOR_Y + rise; y <= Math.min(GROUND, CORRIDOR_Y + rise + 2); y++) h.setBlock(new BlockPos(RAMP_X, y, CORRIDOR_Z + rise), Blocks.AIR);
        BlockPos at = h.absolutePos(new BlockPos(START_X, CORRIDOR_Y, CORRIDOR_Z));
        site.reached(at);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        boolean[] up = {false};
        h.onEachTick(() -> {
            int feet = rel(h, c.blockPosition()).getY();
            up[0] |= feet >= GROUND - 1;
            h.assertTrue(!up[0] || feet > BACK_DOWN_FEET, "Out on the surface he went back down to height " + feet + " | " + report(c));
        });
        climb(h, c, at, result -> h.assertTrue(result.success() && up[0], "The climb did not end on the surface: " + result.message() + " | " + report(c)));
    }

    /**
     * Run w1b/void-3: a corridor of his own with a chasm in its floor, three cells long and three deep, between where he stands and the stairs he came down. No walk
     * crosses it, and the bag has a pickaxe and no block: he stood on «в пути наверх нет пола, а блоков, чтобы его настелить, нет». A player cuts stone from the wall
     * of the corridor and lays the floor with it.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsStoneFromTheWallToLayTheFloorOfTheWayUp(GameTestHelper h) {
        mountain(h, false);
        for (int x = ENTRANCE_X; x <= START_X; x++) for (int y = CORRIDOR_Y; y <= CORRIDOR_Y + 2; y++) h.setBlock(new BlockPos(x, y, CORRIDOR_Z), Blocks.AIR);
        for (int x = CHASM_FROM; x <= CHASM_TO; x++) for (int y = CORRIDOR_Y - CHASM_DEPTH; y < CORRIDOR_Y; y++) h.setBlock(new BlockPos(x, y, CORRIDOR_Z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        CompanionMineSite site = c.mineSite();
        site.start(h.absolutePos(new BlockPos(ENTRANCE_X, CORRIDOR_Y, CORRIDOR_Z)), Direction.WEST);
        site.reached(h.absolutePos(new BlockPos(ENTRANCE_X + 1, CORRIDOR_Y, CORRIDOR_Z)));
        BlockPos start = h.absolutePos(new BlockPos(START_X, CORRIDOR_Y, CORRIDOR_Z));
        site.reached(start);
        c.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        climb(h, c, start, result -> {
            int x = rel(h, c.blockPosition()).getX();
            h.assertTrue(result.success() && x <= ENTRANCE_X + 2, "He said «" + result.message() + "» at x " + x + ", short of the stairs at x " + (ENTRANCE_X + 1) + " | " + report(c));
        });
    }

    /**
     * Ticket 187, runs p161rb/restart (seed 7) and h2b/void-4 (seed 20261031): a cave under his old stairs, their foot four blocks up across the air, and a stone and
     * an iron pickaxe in the bag but not one block. The floors to the foot had nothing to be laid of, no stone was to be cut where he stood (air round him, a crack
     * behind the wall, feet and head), and every order ended at once: «в пути наверх нет пола, а блоков, чтобы его настелить, нет». The wall is rock: he cuts a few steps up to the foot.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsStepsToHisOldStairsOutOfACaveWithNoBlockInTheBag(GameTestHelper h) { outOfTheCave(h, CENTER, NEAR_PASSAGE, TO_WAY, NEW_STAIRS); }

    /** As above, his old stairs at the far end of a long passage, no short staircase in reach of them: he cuts one up to the surface. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsAStaircaseToTheSurfaceOutOfACaveWithNoBlockInTheBag(GameTestHelper h) { outOfTheCave(h, FAR_STAIRS_X, FAR_PASSAGE, NEW_STAIRS, TO_WAY); }

    /** The climb out of the cave with no block in the bag: on the surface, by the staircase said as {@code way} and not by the one said as {@code other}. */
    private static void outOfTheCave(GameTestHelper h, int stairsX, int passage, String way, String other) {
        mountain(h, false);
        List<BlockPos> stairs = CompanionShaftPlan.stands(new BlockPos(stairsX, GROUND + 1, CENTER), Direction.NORTH, OLD_STEPS);
        for (BlockPos step : stairs) for (BlockPos cell : CompanionShaftPlan.column(step)) h.setBlock(cell, Blocks.AIR);
        BlockPos foot = stairs.get(OLD_STEPS), stand = foot.east(passage + 1 + CAVE_HALF).below(UNDER_FOOT);
        for (int k = 1; k <= passage; k++) for (int y = 0; y <= 1; y++) h.setBlock(foot.east(k).above(y), Blocks.AIR);
        for (int x = -CAVE_HALF; x <= CAVE_HALF; x++) for (int z = -CAVE_HALF; z <= CAVE_HALF; z++) for (int y = 0; y <= UNDER_FOOT + 2; y++) h.setBlock(stand.offset(x, y, z), Blocks.AIR);
        for (int z = -CAVE_HALF; z <= CAVE_HALF; z++) for (int y = 0; y <= 1; y++) h.setBlock(stand.offset(-CAVE_HALF - 2, y, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItem(STONE_SLOT, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(IRON_SLOT, new ItemStack(Items.IRON_PICKAXE));
        CompanionMineSite site = c.mineSite();
        site.start(h.absolutePos(stairs.get(0)), Direction.NORTH);
        for (BlockPos step : stairs.subList(1, stairs.size())) site.reached(h.absolutePos(step));
        BlockPos at = h.absolutePos(stand);
        site.restart(at, Direction.NORTH);
        site.buried(true);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        StringBuilder said = new StringBuilder();
        h.onEachTick(() -> said.append(c.getLastTaskResult()).append('\n'));
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        climb(h, c, at, result -> {
            h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c));
            h.assertTrue(said.toString().contains(way) && !said.toString().contains(other), "Not by the staircase «" + way + "» | " + report(c));
        });
    }

    /**
     * Ticket 187, runs full136/void-4 (seed 20261031), p161ra/restart and full866/water (seed 7) and eight more: one climb ended «путь наверх закрыт», the mine was
     * remembered as one with no way up, and at the second repeat of a stop the way due, up whatever it takes, was refused by that alone, in every place of the mine,
     * order after order. Here the climb was closed for want of a pickaxe, and he has been given one since: he climbs and gets out.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void theSecondRepeatOfAStopClimbsThoughAClimbBeforeItEndedClosed(GameTestHelper h) {
        CompanionEntity c = roofedPit(h, false);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        afterAClosedClimb(h, c, () -> {
            for (int stop = 0; stop <= CompanionMineSite.STOP_WAYS; stop++) c.mineSite().stopped(c.blockPosition(), 1);
            h.assertTrue(c.mineSite().stopRepeats() == CompanionMineSite.STOP_WAYS, "The stop is not at its second repeat: " + c.mineSite().stopRepeats());
        }, said -> {
            h.assertTrue(!said.contains("Спускаюсь по лестнице"), "At the second repeat of the stop he goes on down, not up | " + report(c));
            h.assertTrue(c.isWorking() || c.isGatheringTask() || c.getBlockY() >= surface, "The order ended under the ground | " + report(c));
            if (c.getBlockY() >= surface) h.succeed();
        });
    }

    /** The guard beside it: after the same closed climb want of light is no reason to walk up into the same trap again, he digs on in the dark. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void wantOfLightDoesNotClimbAfterAClimbThatEndedClosed(GameTestHelper h) {
        CompanionEntity c = roofedPit(h, false);
        int up = c.getBlockY() + NO_CLIMB;
        afterAClosedClimb(h, c, () -> c.setItem(TORCH_SLOT, ItemStack.EMPTY), said -> {
            h.assertTrue(c.getBlockY() <= up, "Out of torches he climbs where a climb has just ended closed | " + report(c));
            if (said.contains("пути наверх нет: копаю дальше в темноте")) h.succeed();
        });
    }

    /** Nor is a stop that came for the first time: with every side refused and the restarts spent the order ends where he stands. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aFirstStopDoesNotClimbAfterAClimbThatEndedClosed(GameTestHelper h) {
        CompanionEntity c = roofedPit(h, false);
        int up = c.getBlockY() + NO_CLIMB;
        afterAClosedClimb(h, c, () -> {
            CompanionMineSite site = c.mineSite();
            BlockPos entrance = site.entrance(), foot = c.blockPosition();
            // An order gives the restarts back unless a step before it has just opened nothing.
            site.newStep(h.getLevel().getGameTime());
            for (int i = 0; i < SPENT_RESTARTS; i++) {
                site.restart(entrance, Direction.NORTH);
                site.buried(true);
            }
            site.reached(foot);
            for (Direction d : Direction.Plane.HORIZONTAL) for (BlockPos stand : List.of(entrance, foot)) site.refuse(stand, d);
        }, said -> {
            h.assertTrue(c.getBlockY() <= up, "The first stop leaves for the surface where a climb has just ended closed | " + report(c));
            if (!c.isWorking() && !c.isGatheringTask()) h.succeed();
        });
    }

    /**
     * Sent up out of the pit with no pickaxe he ends the climb «путь наверх закрыт», and the mine is remembered as one with no way up. Then he is given his
     * pickaxes back, {@code twist} sets the stop or the bag, and the order for a diamond is given; {@code watch} sees every tick of it, with all he has said since.
     */
    private static void afterAClosedClimb(GameTestHelper h, CompanionEntity c, Runnable twist, java.util.function.Consumer<String> watch) {
        c.setItem(IRON_SLOT, ItemStack.EMPTY);
        BlockPos stand = c.mineSite().stands().get(0);
        long[] id = {0};
        boolean[] ordered = {false};
        StringBuilder said = new StringBuilder();
        h.onEachTick(() -> {
            if (ordered[0]) {
                watch.accept(said.append(c.getLastTaskResult()).append('\n').toString());
                return;
            }
            if (id[0] == 0) {
                // The sky light of a freshly built mountain lags behind it.
                if (h.getLevel().canSeeSky(stand.above())) return;
                h.assertTrue(c.startWork("dig_for_diamonds", SURFACE, 1).success(), "The climb was not accepted: " + c.getLastTaskResult());
                id[0] = c.activeWorkId();
                return;
            }
            if (c.isWorking() || c.isGatheringTask()) return;
            CompanionActionResult result = c.workResult(id[0]);
            h.assertTrue(result != null && result.message().contains("путь наверх закрыт"), "The climb without a pickaxe did not end closed: " + result + " | " + report(c));
            c.setItem(STONE_SLOT, new ItemStack(Items.STONE_PICKAXE));
            c.setItem(IRON_SLOT, new ItemStack(Items.IRON_PICKAXE));
            twist.run();
            h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "The order was not accepted: " + c.getLastTaskResult());
            ordered[0] = true;
        });
    }

    /** Run u1a/void-4: the only pickaxe left is the iron one, its wear below what is kept for ore: the way out is worth more than the ore, and rock is cut with it. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsHisWayOutWithTheWornIronPickaxeWhenItIsTheLastHeHas(GameTestHelper h) {
        CompanionEntity c = roofedPit(h, false);
        c.getItem(1).setDamageValue(IRON_WORN);
        BlockPos stand = c.mineSite().stands().get(0);
        int surface = h.absolutePos(new BlockPos(0, GROUND - 1, 0)).getY();
        climb(h, c, stand, result -> h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c)));
    }

    /** The mountain with its top {@code TERRACE_DEPTH} layers taken off from x0 to x1 the whole length of the arena; his feet on the ground there, east of the entrance. */
    private static BlockPos lowered(GameTestHelper h, int x0, int x1) { return lowered(h, x0, x1, TERRACE_DEPTH); }

    private static BlockPos lowered(GameTestHelper h, int x0, int x1, int depth) {
        mountain(h, false);
        for (int x = x0; x <= x1; x++) for (int z = 1; z < SIZE - 1; z++) {
            for (int y = GROUND - depth + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            h.setBlock(new BlockPos(x, GROUND - depth, z), Blocks.GRASS_BLOCK);
        }
        return new BlockPos(Math.min(x1, CENTER + TRENCH_EAST), GROUND - depth + 1, CENTER);
    }

    /** The record of a mine started again deep under the ground with only the entrance on the surface above it, and he stands at {@code stand}, far from both. */
    private static CompanionEntity lost(GameTestHelper h, BlockPos stand) {
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        CompanionMineSite site = c.mineSite();
        site.start(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), Direction.NORTH);
        site.restart(h.absolutePos(new BlockPos(stand.getX(), DEEP_FEET, stand.getZ())), Direction.NORTH);
        site.buried(true);
        BlockPos at = h.absolutePos(stand);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        return c;
    }

    /** A pocket of two cells deep in the deepslate, a spring beside it flooding his feet, water in the layer over its ceiling three blocks each way; the record as in {@link #deepPit}. */
    private static CompanionEntity underLake(GameTestHelper h) {
        mountain(h, false);
        BlockPos entrance = new BlockPos(CENTER + DEEP_EAST, DEEP_FEET + 1, CENTER + SOUTH), stand = entrance.north().below();
        for (BlockPos cell : List.of(stand, stand.above(), entrance)) h.setBlock(cell, Blocks.AIR);
        h.setBlock(stand.north(), Blocks.WATER);
        for (int x = -LAKE; x <= LAKE; x++) for (int z = -LAKE; z <= LAKE; z++) h.setBlock(stand.offset(x, 3, z), Blocks.WATER);
        BlockPos oldStand = stand.east(OLD_STAND_EAST);
        for (BlockPos cell : CompanionShaftPlan.column(oldStand)) h.setBlock(cell, Blocks.AIR);
        return recorded(h, entrance, stand, oldStand);
    }

    /** A chamber of three by three deep in the deepslate; the old record had a stand eight blocks east of it through the rock, and its entrance on the surface. */
    private static CompanionEntity deepPit(GameTestHelper h) {
        mountain(h, true);
        BlockPos entrance = new BlockPos(CENTER + DEEP_EAST, DEEP_FEET + 1, CENTER + SOUTH), stand = entrance.north().below();
        for (int x = entrance.getX() - 1; x <= entrance.getX() + 1; x++) for (int z = stand.getZ() - 1; z <= stand.getZ() + 1; z++) for (int y = stand.getY(); y <= stand.getY() + 2; y++) {
            h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        BlockPos oldStand = stand.east(OLD_STAND_EAST);
        for (BlockPos cell : CompanionShaftPlan.column(oldStand)) h.setBlock(cell, Blocks.AIR);
        return recorded(h, entrance, stand, oldStand);
    }

    private static CompanionEntity recorded(GameTestHelper h, BlockPos entrance, BlockPos stand, BlockPos oldStand) {
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        BlockPos from = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), standAt = h.absolutePos(stand);
        CompanionMineSite site = c.mineSite();
        site.start(from, Direction.NORTH);
        site.reached(h.absolutePos(oldStand));
        site.restart(h.absolutePos(entrance), Direction.NORTH);
        site.reached(standAt);
        site.buried(true);
        c.teleportTo(standAt.getX() + .5, standAt.getY(), standAt.getZ() + .5);
        return c;
    }

    static void climb(GameTestHelper h, CompanionEntity c, BlockPos stand, java.util.function.Consumer<CompanionActionResult> check) { climb(h, c, stand, false, check); }

    /** As above; {@code sky}: he stands under the open sky, and the climb waits for the sky light to reach him instead of to leave. */
    static void climb(GameTestHelper h, CompanionEntity c, BlockPos stand, boolean sky, java.util.function.Consumer<CompanionActionResult> check) {
        long[] id = {0};
        h.onEachTick(() -> {
            if (id[0] == 0) {
                // The sky light of a freshly built mountain lags behind it.
                if (h.getLevel().canSeeSky(stand.above()) != sky) return;
                h.assertTrue(c.startWork("dig_for_diamonds", SURFACE, 1).success(), "The climb was not accepted: " + c.getLastTaskResult());
                id[0] = c.activeWorkId();
                return;
            }
            if (c.isWorking() || c.isGatheringTask()) return;
            CompanionActionResult result = c.workResult(id[0]);
            h.assertTrue(result != null, "No result for the order: " + report(c));
            check.accept(result);
            h.succeed();
        });
    }

    /** A pit of three by three under the soil of the surface, shut in {@code bedrock} on every side if asked; he stands in it with the record of the run. */
    static CompanionEntity roofedPit(GameTestHelper h, boolean bedrock) {
        mountain(h, true);
        BlockPos entrance = new BlockPos(CENTER + EAST, GROUND + 1 - BELOW, CENTER + SOUTH), stand = entrance.north().below();
        for (int x = entrance.getX() - 2; x <= entrance.getX() + 2; x++) for (int z = stand.getZ() - 2; z <= stand.getZ() + 2; z++) for (int y = stand.getY() - 1; y <= PIT_TOP + 1; y++) {
            boolean inside = Math.abs(x - entrance.getX()) <= 1 && Math.abs(z - stand.getZ()) <= 1 && y >= stand.getY() && y <= PIT_TOP;
            if (inside) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            else if (bedrock) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        h.setBlock(entrance.below(), Blocks.STONE);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItem(0, ItemStack.EMPTY);
        c.setItem(4, new ItemStack(Items.DIRT, SOIL));
        c.setItem(5, new ItemStack(Items.IRON_SHOVEL));
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        BlockPos from = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), standAt = h.absolutePos(stand);
        CompanionMineSite site = c.mineSite();
        site.start(from, Direction.NORTH);
        site.restart(h.absolutePos(entrance), Direction.NORTH);
        site.reached(standAt);
        site.buried(true);
        c.teleportTo(standAt.getX() + .5, standAt.getY(), standAt.getZ() + .5);
        return c;
    }
}
