package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.DEEPSLATE_TOP;
import static dev.aicompanion.gametest.CompanionMineArena.DIAMOND_FEET;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * The way up out of the stops of the stairs: the restarts spent, the plugs, the gaps in the record and the iron pickaxe kept for ore.
 * Arena as in the other mine tests; the stops themselves are in {@link CompanionMineStopsTests}.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineClimbStopsTests {
    /** Wear left of the iron pickaxe (the reserve kept for ore is just above it), the stands the record still knows, the stand he is in, and the one his plug closes. */
    private static final int IRON_LEFT = 60, KNOWN_STANDS = 3, GAP_AT = 12, FAR_PLUG_AT = 4, WALL_AT = 5, DIAMOND_AT = 2, PIT_STEP = 8, SURFACE_MARGIN = 2, TUNNEL_START = 2;
    private static final int CAGE_AT = 8, CAGE_PAD = 7, CAGE_NEAR = 5;
    private static final int CRATER = 4, CRATER_TIMEOUT = 2400;
    private static final int HALL_FROM = 6, HALL_TO = 18, HALL_TOP = 19, HALL_MID = 12, SHELF_AT = 8, SHELF_Y = 17, GAP = 4, LEDGE_DROP = 2, LEDGE_WATCH = 160;
    private static final int OLD_TUNNEL = 7, PLUG_AT = 3, DEAD_END = 14;
    private static final int ROUND_FAR = 10, ROUND_NEAR = 6, SHORT_OF_ROUND = 7, ROUND_ASIDE = 3, OLD_PLUG_AT = 8, FAR_BASE = 18, PUDDLE_FROM = 2;

    private CompanionMineClimbStopsTests() { }

    /**
     * Run m8a/void-4 (seed 20261031): three restarts spent and carried, every side of his cell refused, cobblestone under him and nothing
     * left of his stairs in the record: five steps in a row ended «Я под землёй, а своей лестницы рядом нет» at the same spot. He goes
     * up the way he came, begins stairs again on the surface, and the order reaches the ore.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void climbsOutWhenTheRestartsAreSpentAndEverySideIsRefused(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos here = carveMine(h, c, 0).get(PIT_STEP);
        h.getLevel().setBlock(here.below(), Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        spendRestartsOnTheStairs(h, c, here);
        for (Direction d : Direction.Plane.HORIZONTAL) c.mineSite().refuse(here, d);
        long[] id = {0};
        h.succeedWhen(() -> {
            if (id[0] == 0) {
                h.assertTrue(!h.getLevel().canSeeSky(here.above()), "The light on the stairs is not worked out yet");
                id[0] = start(h, c, 1);
            }
            CompanionActionResult result = ended(h, c, id[0]);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) >= 1, "He stood with the restarts spent: " + result.message() + " | " + report(c));
        });
    }

    /**
     * Run m8b/mobs (seed 20261102): the bottom of a deep shaft, no stone pickaxe, no wood to make one, the iron one worn to its reserve, the
     * restarts spent. «Копать нечем, поднялся за припасами» was said five times by a man who never left the bottom. He really goes up his
     * old way to the surface; given a pickaxe there, the next order reaches the ore.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void climbsToTheSurfaceForSuppliesWhenThereIsNoPickaxe(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItem(0, ItemStack.EMPTY);
        c.setItem(1, wornIron(4));
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos here = stairs.get(PIT_STEP);
        // The stairs below the spot he restarted at are rock again: it is the end of the shaft he can walk.
        for (BlockPos stand : stairs.subList(PIT_STEP + 1, stairs.size())) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.STONE.defaultBlockState(), 2 | 16);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        spendRestartsOnTheStairs(h, c, here);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY() - SURFACE_MARGIN;
        long[] id = {0, 0};
        int[] heightWhenFirstEnded = {Integer.MIN_VALUE};
        h.onEachTick(() -> {
            if (id[0] != 0 && id[1] == 0 && heightWhenFirstEnded[0] == Integer.MIN_VALUE && c.workResult(id[0]) != null) heightWhenFirstEnded[0] = c.getBlockY();
        });
        h.succeedWhen(() -> {
            if (id[0] == 0) {
                h.assertTrue(!h.getLevel().canSeeSky(here.above()), "The light on the stairs is not worked out yet");
                id[0] = start(h, c, 1);
            }
            if (id[1] == 0) {
                CompanionActionResult first = ended(h, c, id[0]);
                h.assertTrue(heightWhenFirstEnded[0] >= surface, "He said «" + first.message() + "» at height " + heightWhenFirstEnded[0] + ", below the surface at " + surface + " | " + report(c));
                c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
                id[1] = start(h, c, 1);
            }
            CompanionActionResult second = ended(h, c, id[1]);
            h.assertTrue(second.success() && count(c, Items.DIAMOND) >= 1, "No diamond with a pickaxe from the surface: " + second.message() + " | " + report(c));
        });
    }

    /**
     * Runs m9a/mobs (seed 20261031), m12b/void-2 and void-3 (seed 20261102): the pit at the bottom of the stairs, no stone pickaxe, the iron one at its
     * reserve, the record lost and a plug of his own on the stairs far above the pit. He pushed at the cell beyond the plug in a straight line and said
     * «застрял на ходу» five times. The plug is looked for when the push stalls, he walks the stairs up to it cell by cell, takes it out with the iron
     * pickaxe and goes on to the surface.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void climbsUpTheStairsToAPlugOfHisOwnThatIsFarFromHim(GameTestHelper h) {
        BlockPos[] plug = {null};
        climbAboveAGap(h, (c, stairs) -> {
            plug[0] = stairs.get(FAR_PLUG_AT);
            for (BlockPos cell : List.of(plug[0], plug[0].above())) {
                h.getLevel().setBlock(cell, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
                c.mineSite().sealed(cell);
            }
        }, true, true, c -> h.assertTrue(!h.getLevel().getBlockState(plug[0]).is(Blocks.COBBLESTONE), "His plug on the stairs is still there | " + report(c)));
    }

    /**
     * Run p1d/lava and p1d/void-2 (seed 20261031/20261102): a wall of his own blocks on the stairs at feet and head, set while a creeper stood near and
     * forgotten by the record since (it keeps sixteen). The walk pushed at the wall and said «застрял на ходу» five times. With no pickaxe at all the
     * cobblestone comes out by hand, slowly, as a real block, and he goes up.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void climbsThroughAWallOfHisOwnBlocksByHandWhenHeHasNoPickaxe(GameTestHelper h) {
        BlockPos[] wall = {null};
        climbAboveAGap(h, (c, stairs) -> {
            c.setItem(1, ItemStack.EMPTY);
            wall[0] = stairs.get(WALL_AT);
            for (int up = 0; up <= 1; up++) h.getLevel().setBlock(wall[0].above(up), Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
        }, true, false, c -> {
            for (int up = 0; up <= 1; up++) h.assertTrue(!h.getLevel().getBlockState(wall[0].above(up)).is(Blocks.COBBLESTONE), "His wall on the stairs is still there | " + report(c));
        });
    }

    /**
     * Run m13a/void-4 (seed 20261031): he stood in the bottom of his stairs flooded one block deep and every walk out of it, to the shore and then up
     * the stairs, was counted lost: in water he bobs and is never on the ground, and a cell is entered only on the ground. The cell he stands in,
     * with a block of water at its feet, counts as reached, and the climb goes on from it.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void climbsOutOfOneBlockOfWaterAtTheBottomOfHisStairs(GameTestHelper h) {
        climbAboveAGap(h, (c, stairs) -> h.getLevel().setBlock(stairs.get(GAP_AT), Blocks.WATER.defaultBlockState(), 2 | 16), true, false, c -> { });
    }

    /**
     * Run m13b/void (seed 20261102): the record has a gap, and in it the floor under the cells he would step on is air (a pit, a shaft of
     * his own): no walk over firm floor joins the two ends, and «Подняться не вышло: путь наверх закрыт» was said every twenty ticks to the end of
     * the clock. With blocks in the bag he lays the floor under the cells of the gap as he goes and reaches the surface.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void laysAFloorAcrossAGapOfAirInTheWayUp(GameTestHelper h) {
        climbAboveAGap(h, (c, stairs) -> airUnder(h, stairs), true, true, c -> { });
    }

    /** The same gap with no block to lay and no pickaxe to cut a way round it: the climb ends once, said as it is, and he stays where he is. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void endsTheClimbOnceWhenAGapOfAirHasNoBlockToBridgeIt(GameTestHelper h) {
        climbAboveAGap(h, (c, stairs) -> {
            c.setItem(1, ItemStack.EMPTY);
            airUnder(h, stairs);
        }, false, false, true, c -> h.assertTrue(c.getLastTaskResult().contains("в пути наверх нет пола"), "He does not say what the way up wants | " + report(c)));
    }

    /** With the iron pickaxe in the bag the want of blocks is no end (ticket 187): he cuts his way round the gap through the rock beside it. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void cutsHisWayRoundAGapOfAirWithNoBlockToBridgeIt(GameTestHelper h) {
        climbAboveAGap(h, (c, stairs) -> airUnder(h, stairs), false, true, true, c -> { });
    }

    /**
     * Run t7-d3/come (seed 7, 24.11): a creeper blew up on his stairs near the surface. The floors of four steps were gone, and the blocks he had set
     * against it at head height hung over the crater. The walk took the first step with a floor for its target and the cell he stood in the tick after,
     * in turn, for 6000 ticks, with «Убираю свой блок с лестницы» as the last thing said. With three floors or more gone he lays them again, as with
     * fewer, and reaches the surface.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = CRATER_TIMEOUT, skyAccess = true)
    public static void climbsAcrossACraterWithHisOwnBlocksHangingOverIt(GameTestHelper h) {
        climbAboveAGap(h, (c, stairs) -> {
            int floor = stairs.get(GAP_AT).getY() - 1;
            for (int k = GAP_AT - CRATER; k < GAP_AT; k++) {
                for (BlockPos cell = stairs.get(k).below(); cell.getY() > floor; cell = cell.below()) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
                BlockPos block = stairs.get(k - 1).above();
                h.getLevel().setBlock(block, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
                c.mineSite().temporary(block);
            }
        }, true, false, c -> { });
    }

    /**
     * Live run of 26.12: below a plug of his own, away from every cell of the record, he went up stairs that lead nowhere but nearer the entrance, walked
     * back for one block of the plug, went up them again for the next one, four times over, and the climb ran out of time halfway. The walk through his
     * plugs is taken from the start and on past each block he takes out: the dead end is never climbed.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void climbsOutThroughHisPlugWithoutGoingUpADeadEndAndBack(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos foot = carveMine(h, c, 0).get(GROUND + 1 - DIAMOND_FEET);
        // His old tunnel, west of the foot, dropped from the record, and his seal across it.
        for (int k = 1; k <= OLD_TUNNEL; k++) for (BlockPos cell : List.of(foot.west(k), foot.west(k).above())) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        BlockPos here = foot.west(OLD_TUNNEL), plug = foot.west(PLUG_AT);
        for (BlockPos cell : List.of(plug, plug.above())) {
            h.getLevel().setBlock(cell, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
            c.mineSite().sealed(cell);
        }
        // Stairs from where he stands up towards the entrance, ending in rock.
        h.getLevel().setBlock(here.above(2), Blocks.AIR.defaultBlockState(), 2 | 16);
        Set<BlockPos> deadEnd = new HashSet<>();
        for (int k = 1; k <= DEAD_END; k++) {
            BlockPos step = here.south(k).above(k);
            for (BlockPos cell : List.of(step, step.above(), step.above(2))) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            if (k > DEAD_END / 3) deadEnd.add(step);
        }
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        int[] wrongWay = {0};
        h.onEachTick(() -> { if (deadEnd.contains(c.blockPosition())) wrongWay[0]++; });
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1 - SURFACE_MARGIN, 0)).getY();
        CompanionMineClimbOutTests.climb(h, c, here, result -> {
            h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + " | " + report(c));
            h.assertTrue(wrongWay[0] == 0, "He went up the dead end for " + wrongWay[0] + " ticks | " + report(c));
        });
    }

    /** A seal of his under lava across his old tunnel and an open way he dug round it: he goes round, and the seal stays. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void goesRoundHisSealUnderLavaByTheOpenWay(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos foot = carveMine(h, c, 0).get(GROUND + 1 - DIAMOND_FEET);
        oldTunnelAndWayRound(h, foot, ROUND_FAR);
        BlockPos plug = foot.west(PLUG_AT), here = foot.west(SHORT_OF_ROUND);
        for (BlockPos cell : List.of(plug, plug.above())) {
            h.getLevel().setBlock(cell, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
            c.mineSite().sealed(cell);
        }
        h.getLevel().setBlock(plug.above(2), Blocks.LAVA.defaultBlockState(), 2 | 16);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        CompanionMineClimbOutTests.climb(h, c, here, result -> {
            h.assertTrue(c.isAlive() && result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(h.getLevel().getBlockState(plug).is(Blocks.COBBLESTONE) && h.getLevel().getBlockState(plug.above()).is(Blocks.COBBLESTONE),
                    "He opened the seal with lava over it though there was a way round | " + report(c));
        });
    }

    /**
     * The mine begun again under the ground, a plug of his on the only way, and after it is out the short way on shuts: the walk over his
     * cells sticks, and the route search takes the way round. No new staircase is cut for it.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void goesRoundWhenTheWayShutsPastHisPlug(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos foot = carveMine(h, c, 0).get(GROUND + 1 - DIAMOND_FEET);
        oldTunnelAndWayRound(h, foot, ROUND_NEAR);
        c.mineSite().clear();
        c.mineSite().start(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), Direction.NORTH);
        c.mineSite().restart(foot.west(FAR_BASE), Direction.NORTH);
        c.mineSite().buried(true);
        BlockPos plug = foot.west(OLD_PLUG_AT), shut = foot.west(PLUG_AT), here = foot.west(ROUND_FAR);
        for (BlockPos cell : List.of(plug, plug.above())) {
            h.getLevel().setBlock(cell, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
            c.mineSite().sealed(cell);
        }
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        boolean[] shutNow = {false};
        StringBuilder said = new StringBuilder();
        h.onEachTick(() -> {
            said.append(c.getLastTaskResult()).append('\n').append(c.getDeedsForAi());
            if (shutNow[0] || !c.blockPosition().equals(foot.west(OLD_PLUG_AT - 1)) || !h.getLevel().getBlockState(plug).isAir()) return;
            for (BlockPos cell : List.of(shut, shut.above())) h.getLevel().setBlock(cell, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            shutNow[0] = true;
        });
        CompanionMineClimbOutTests.climb(h, c, here, result -> {
            h.assertTrue(shutNow[0], "The way was never shut behind the plug | " + report(c));
            h.assertTrue(result.success() && said.indexOf("прокапываю новую") < 0, "He said «" + result.message() + "» | " + report(c));
        });
    }

    /**
     * Past a dry plug of his, a seal under lava on the short way and a way round with water in its floor, which the walk over firm cells does not
     * see: the route search takes it, and the seal stays.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void leavesASealUnderLavaWhenTheWayRoundIsWet(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos foot = carveMine(h, c, 0).get(GROUND + 1 - DIAMOND_FEET);
        oldTunnelAndWayRound(h, foot, ROUND_NEAR);
        for (int k = PUDDLE_FROM; k <= PLUG_AT; k++) h.getLevel().setBlock(foot.west(k).north(ROUND_ASIDE).below(), Blocks.WATER.defaultBlockState(), 2 | 16);
        BlockPos plug = foot.west(OLD_PLUG_AT), seal = foot.west(PLUG_AT), here = foot.west(ROUND_FAR);
        for (BlockPos cell : List.of(plug, plug.above(), seal, seal.above())) {
            h.getLevel().setBlock(cell, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
            c.mineSite().sealed(cell);
        }
        h.getLevel().setBlock(seal.above(2), Blocks.LAVA.defaultBlockState(), 2 | 16);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        CompanionMineClimbOutTests.climb(h, c, here, result -> {
            h.assertTrue(c.isAlive() && result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(h.getLevel().getBlockState(seal).is(Blocks.COBBLESTONE) && h.getLevel().getBlockState(seal.above()).is(Blocks.COBBLESTONE),
                    "He opened the seal with lava over it though there was a wet way round | " + report(c));
        });
    }

    /** The old tunnel west of the foot, {@link #ROUND_FAR} long, and an open way three blocks north of it from {@code turn} cells west back to the foot. */
    private static void oldTunnelAndWayRound(GameTestHelper h, BlockPos foot, int turn) {
        List<BlockPos> cells = new ArrayList<>();
        for (int k = 1; k <= ROUND_FAR; k++) cells.add(foot.west(k));
        for (int k = 1; k <= ROUND_ASIDE; k++) { cells.add(foot.west(turn).north(k)); cells.add(foot.north(k)); }
        for (int k = 0; k <= turn; k++) cells.add(foot.west(k).north(ROUND_ASIDE));
        for (BlockPos cell : cells) for (BlockPos at : List.of(cell, cell.above())) h.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    private static void airUnder(GameTestHelper h, List<BlockPos> stairs) {
        for (int k = GAP_AT - 6; k <= GAP_AT - 4; k++) h.getLevel().setBlock(stairs.get(k).below(), Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    /**
     * He stands deep on his stairs with no stone pickaxe and the iron one at its reserve, the record lost below the first stands if asked; {@code twist}
     * changes the stairs and the bag between. With blocks he ends on the surface and {@code check} holds; with none the climb ends where he stands.
     */
    private static void climbAboveAGap(GameTestHelper h, BiConsumer<CompanionEntity, List<BlockPos>> twist, boolean hasBlocks, boolean cutRecord, java.util.function.Consumer<CompanionEntity> check) {
        climbAboveAGap(h, twist, hasBlocks, hasBlocks, cutRecord, check);
    }

    /** As above; {@code out}: he gets out, blocks or not. */
    private static void climbAboveAGap(GameTestHelper h, BiConsumer<CompanionEntity, List<BlockPos>> twist, boolean hasBlocks, boolean out, boolean cutRecord, java.util.function.Consumer<CompanionEntity> check) {
        mountain(h, true);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItem(0, ItemStack.EMPTY);
        c.setItem(1, wornIron(IRON_LEFT));
        if (!hasBlocks) { c.setItem(4, ItemStack.EMPTY); c.setItem(5, ItemStack.EMPTY); }
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos here = stairs.get(GAP_AT);
        for (BlockPos stand : stairs.subList(GAP_AT + 1, stairs.size())) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.STONE.defaultBlockState(), 2 | 16);
        if (cutRecord) c.mineSite().truncate(KNOWN_STANDS);
        twist.accept(c, stairs);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        spendRestartsOnTheStairs(h, c, here);
        int surface = h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY() - SURFACE_MARGIN;
        long[] id = {0};
        int[] heightWhenEnded = {Integer.MIN_VALUE};
        h.onEachTick(() -> {
            if (id[0] != 0 && heightWhenEnded[0] == Integer.MIN_VALUE && c.workResult(id[0]) != null) heightWhenEnded[0] = c.getBlockY();
        });
        h.succeedWhen(() -> {
            if (id[0] == 0) {
                h.assertTrue(!h.getLevel().canSeeSky(here.above()), "The light on the stairs is not worked out yet");
                id[0] = start(h, c, 1);
            }
            CompanionActionResult result = ended(h, c, id[0]);
            if (out) h.assertTrue(heightWhenEnded[0] >= surface, "He said «" + result.message() + "» at height " + heightWhenEnded[0] + ", below the surface at " + surface + " | " + report(c));
            else h.assertTrue(!result.success() && heightWhenEnded[0] < surface, "He did not end the climb at the gap: " + result.message() + " at height " + heightWhenEnded[0] + " | " + report(c));
            check.accept(c);
        });
    }

    /**
     * Run m13b/void (seed 20261102): the mine was started again under the ground, so its way to the surface was a record of cells above the pit, and with the
     * stone pickaxes broke in the step he dug tunnels with the iron one, down to its reserve, and had nothing left for the gap on the way up. With the way up
     * in the record the iron pickaxe is kept for ore and he goes up for supplies.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void keepsTheIronPickaxeForOreWhenTheRecordHasAWayUp(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        ItemStack last = new ItemStack(Items.STONE_PICKAXE);
        last.setDamageValue(last.getMaxDamage() - 1);
        c.setItem(0, last);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos here = stairs.get(PIT_STEP);
        for (BlockPos stand : stairs.subList(PIT_STEP + 1, stairs.size())) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.STONE.defaultBlockState(), 2 | 16);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        spendRestartsOnTheStairs(h, c, here);
        long[] id = {0};
        h.succeedWhen(() -> {
            if (id[0] == 0) {
                h.assertTrue(!h.getLevel().canSeeSky(here.above()), "The light on the stairs is not worked out yet");
                id[0] = start(h, c, 1);
            }
            ended(h, c, id[0]);
            int worn = c.getMainHandItem().is(Items.IRON_PICKAXE) ? c.getMainHandItem().getDamageValue() : 0;
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.IRON_PICKAXE)) worn += c.getItem(slot).getDamageValue();
            h.assertTrue(worn == 0, "The iron pickaxe was spent on rock with the way up in the record: wear " + worn + " | " + report(c));
        });
    }

    /**
     * Run m10b/void-4 (seed 20261102): on the surface at the entrance, his plug of the last retreat on the first step of the stairs, no stone
     * pickaxe and no wood to make one, the iron pickaxe whole. The plug is rock: «Свою пробку на лестнице убрать не смог (нет подходящей кирки)»
     * ended the order five times. He takes it out with the iron pickaxe, as he does any rock in his way, and goes on to the ore.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void takesOutHisPlugAtTheEntranceWithTheIronPickaxeWhenNoStonePickaxeIsLeft(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItem(0, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        // The retreat closes the second stand of the record behind him.
        BlockPos plug = carveMine(h, c, 0).get(2);
        h.getLevel().setBlock(plug, Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
        c.mineSite().plugged(plug);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) >= 1, "The plug stopped the order: " + result.message() + " | " + report(c));
            h.assertTrue(!h.getLevel().getBlockState(plug).is(Blocks.COBBLESTONE), "His plug on the stairs is still there | " + report(c));
        });
    }

    /**
     * Run m8b/mobs (seed 20261102): the iron pickaxe worn to its reserve of sixty, no stone pickaxe and no sticks, and a diamond lying open a few
     * blocks off behind the rock. The reserve is for ore, and this is the ore: he digs the rock with the last wear instead of going up.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void spendsTheIronPickaxeOnRockForADiamondInSight(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setItem(0, ItemStack.EMPTY);
        c.setItem(1, wornIron(IRON_LEFT));
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        carveMine(h, c, TUNNEL_START);
        BlockPos end = c.mineSite().foot().relative(Direction.WEST, TUNNEL_START);
        // The diamond sits at head height on the line of his tunnel, two cells on, at the end of a slit: a slit cell beside the diamond would be a separate pocket he plugs as a cave. The wear the iron pickaxe may spend lasts about two cells of rock, so it must be close.
        BlockPos diamond = end.relative(Direction.WEST, DIAMOND_AT).above();
        h.getLevel().setBlock(diamond, Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), 2 | 16);
        for (int k = 1; k < DIAMOND_AT; k++) h.getLevel().setBlock(end.relative(Direction.WEST, k).above(), Blocks.AIR.defaultBlockState(), 2 | 16);
        c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) >= 1, "He went up from a diamond in sight with the iron pickaxe in the bag: " + result.message() + " | " + report(c));
        });
    }

    private static ItemStack wornIron(int left) {
        ItemStack iron = new ItemStack(Items.IRON_PICKAXE);
        iron.setDamageValue(iron.getMaxDamage() - left);
        return iron;
    }

    /**
     * Run m8b/retreat (seed 20261102): on the surface after the preparation, the entrance four blocks away cannot be walked to (the jungle),
     * and every side of his own cell is shut: the step ended «Не смог дойти до входа в шахту» twice, and the goal with it. He begins the
     * mine at another spot of the surface instead.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void startsElsewhereWhenTheEntranceCannotBeWalkedTo(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos entrance = new BlockPos(CENTER + CAGE_AT, GROUND + 1, CENTER);
        // Planks over the ground round the entrance: crafted blocks are never dug, so no side of any cell there is free to begin stairs to.
        for (int dx = -CAGE_PAD; dx <= CAGE_PAD; dx++) for (int dz = -CAGE_PAD; dz <= CAGE_PAD; dz++) h.setBlock(new BlockPos(entrance.getX() + dx, GROUND, entrance.getZ() + dz), Blocks.OAK_PLANKS);
        // The entrance itself is walled in with bedrock: the search finds no way to it and he does not move.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 3; dy++) {
            if (dx != 0 || dz != 0 || dy == 3) h.setBlock(entrance.offset(dx, dy, dz), Blocks.BEDROCK);
        }
        BlockPos stand = h.absolutePos(new BlockPos(CENTER + CAGE_AT - CAGE_NEAR, GROUND + 1, CENTER));
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.mineSite().start(h.absolutePos(entrance), Direction.NORTH);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) >= 1, "The unreachable entrance stopped the order: " + result.message() + " | " + report(c));
        });
    }

    /**
     * Run m9b/void-2 (seed 20261102): the cell the walk to the stairs pushes him to lies across ground that gives way (the corner of a shelf in
     * a cave, 38 blocks above its floor) and the straight push walked him off it: dead of the fall at the start of the order. Here the cell is four
     * blocks across a gap in a hall; he stays on his shelf.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = LEDGE_WATCH + 40)
    public static void doesNotPushOffHisShelfTowardsAStairsCellAcrossAGap(GameTestHelper h) {
        openHall(h);
        BlockPos shelf = h.absolutePos(new BlockPos(SHELF_AT, SHELF_Y, HALL_MID)), pillar = h.absolutePos(new BlockPos(SHELF_AT + GAP, SHELF_Y, HALL_MID));
        h.getLevel().setBlock(shelf, Blocks.STONE.defaultBlockState(), 2 | 16);
        h.getLevel().setBlock(pillar, Blocks.STONE.defaultBlockState(), 2 | 16);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.teleportTo(shelf.getX() + .5, shelf.getY() + 1, shelf.getZ() + .5);
        c.mineSite().start(pillar.above(), Direction.NORTH);
        long[] id = {0};
        boolean[] over = {false};
        h.onEachTick(() -> {
            if (over[0]) return;
            h.assertTrue(c.isAlive() && (id[0] == 0 || c.getY() > shelf.getY() + 1 - LEDGE_DROP), "He walked off the shelf into the gap or died: " + c.position() + " | " + report(c));
        });
        h.runAfterDelay(1, () -> id[0] = start(h, c, 1));
        h.runAfterDelay(LEDGE_WATCH, () -> h.assertTrue(c.getY() > shelf.getY() + 1 - LEDGE_DROP, "He is below the shelf: " + c.position()));
        h.runAfterDelay(LEDGE_WATCH + 1, () -> { over[0] = true; h.succeed(); });
    }

    /**
     * The hall of run h2d-s314159/void-4: the cell he is pushed to is two steps up and two blocks aside, its floor and the block before it higher
     * than his feet. That is no ground on the way but a wall: the straight push slid him along it off the side of his step. He goes round, up the steps.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = LEDGE_WATCH + 40)
    public static void goesRoundUpTheStepsAndIsNotPushedAlongTheWallOffTheSideOfHisStep(GameTestHelper h) {
        openHall(h);
        BlockPos step = h.absolutePos(new BlockPos(HALL_MID, SHELF_Y - 3, HALL_MID)), up = step.offset(-2, 3, -2);
        for (BlockPos floor : new BlockPos[]{step, step.offset(0, 1, -1), step.offset(0, 2, -2), step.offset(-1, 2, -2), up.below(), step.offset(-1, 2, -1)}) {
            h.getLevel().setBlock(floor, Blocks.STONE.defaultBlockState(), 2 | 16);
        }
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.teleportTo(step.getX() + .5, step.getY() + 1, step.getZ() + .5);
        c.mineSite().start(up, Direction.NORTH);
        boolean[] begun = {false};
        h.onEachTick(() -> {
            if (!begun[0]) { begun[0] = true; start(h, c, 1); return; }
            h.assertTrue(c.isAlive() && c.getY() > step.getY() + 1 - LEDGE_DROP, "He was pushed off the side of his step: " + rel(h, c.blockPosition()).toShortString() + " | " + report(c));
            if (c.blockPosition().equals(up)) h.succeed();
        });
    }

    private static void openHall(GameTestHelper h) {
        mountain(h, true);
        for (BlockPos cell : BlockPos.betweenClosed(h.absolutePos(new BlockPos(HALL_FROM, DEEPSLATE_TOP + 1, HALL_FROM)), h.absolutePos(new BlockPos(HALL_TO, HALL_TOP, HALL_TO)))) {
            h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }

    /** Three restarts spent and carried to the next step, the mine buried at {@code at}: its stairs stay in the record as the way up. */
    private static void spendRestartsOnTheStairs(GameTestHelper h, CompanionEntity c, BlockPos at) {
        c.mineSite().newStep(h.getLevel().getGameTime());
        for (int i = 0; i < 3; i++) {
            c.mineSite().restart(at, Direction.NORTH);
            c.mineSite().buried(true);
        }
    }
}
