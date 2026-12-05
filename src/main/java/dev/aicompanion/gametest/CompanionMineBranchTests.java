package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineBranches;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionOre;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.DIAMOND_FEET;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * The floor of the mine (task 103): a 2x2 corridor off the stairs' foot, 1x2 branches of 16 to both sides at every third corridor cell, and
 * every ore he sees on the way taken, the ordered first. Arena as in the other mine tests, without the diamond ring: stairs of 20 steps run north
 * to the foot in the middle of it at Y -58, so the corridor goes north and its branches west and east.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineBranchTests {
    private static final int STEPS = 20, SPARE_PICKAXES = 4, PAIRS = 2, TIMEOUT = 9000, ORE_AT = 6, ORE_COUNT = 4, DRY_SLOT = 2, DRY_LENGTH = 6,
            SAFE_ORE_AT = 9, VOID_DEPTH = 2, IRON_AT = 14;

    private CompanionMineBranchTests() { }

    /**
     * Plain stone with no ore: the corridor is two wide and two high, the first two pairs of branches off it one wide and two high, with the
     * lengths and the spacing of the plan. With no ore at all the third branch is closed after 100 blocks in a row with no ore (corridor 3
     * by 4 cells, two branches of 16 by 2, corridor 3 by 4: 88 cells, then 6 of the third), and the fourth is dug in full again.
     */
    @GameTest(batch = "mine_branch", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aPlainFloorGetsACorridorWithBranchesEveryThirdBlock(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        BlockPos foot = c.mineSite().foot();
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Mine not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            List<CompanionMineSite.Tunnel> tunnels = c.mineSite().tunnels();
            h.assertTrue(!tunnels.isEmpty() && tunnels.get(0).direction() == Direction.NORTH && tunnels.get(0).branches().size() > 2 * PAIRS, "Branches so far: " + tunnels + " | " + report(c));
            CompanionMineSite.Tunnel corridor = tunnels.get(0);
            for (int slot = 0; slot < 2 * PAIRS; slot++) {
                int want = slot == DRY_SLOT ? DRY_LENGTH + CompanionMineBranches.CLOSED : CompanionShaftPlan.BRANCH_CELLS;
                h.assertTrue(corridor.branches().get(slot) == want, "Branch " + slot + " is not " + want + ": " + corridor);
            }
            int last = CompanionShaftPlan.branchAt(2 * PAIRS - 1);
            for (int k = 1; k <= last; k++) {
                BlockPos cell = foot.relative(Direction.NORTH, k);
                for (BlockPos lane : List.of(cell, cell.east())) h.assertTrue(open(h, lane) && open(h, lane.above()) && !open(h, lane.above(2)), "The corridor is not 2x2 at " + k);
                if (k % CompanionShaftPlan.BRANCH_EVERY == 0) continue;
                // Between two branches, and beside the corridor before the first, the rock stands: two blocks of stone between branches.
                for (Direction side : List.of(Direction.WEST, Direction.EAST)) {
                    for (int j = side == Direction.EAST ? 2 : 1; j <= CompanionShaftPlan.BRANCH_CELLS; j++) h.assertTrue(!open(h, cell.relative(side, j)) && !open(h, cell.relative(side, j).above()), "Open rock " + j + " to the " + side + " of corridor cell " + k);
                }
            }
            for (int slot = 0; slot < 2 * PAIRS; slot++) {
                BlockPos base = foot.relative(Direction.NORTH, CompanionShaftPlan.branchAt(slot));
                Direction side = CompanionShaftPlan.branchSide(Direction.NORTH, slot);
                h.assertTrue(side == (slot % 2 == 0 ? Direction.WEST : Direction.EAST), "Branch " + slot + " goes " + side);
                int length = CompanionMineBranches.length(corridor.branches().get(slot));
                for (int j = 1; j <= length; j++) {
                    BlockPos cell = base.relative(side, j);
                    h.assertTrue(open(h, cell) && open(h, cell.above()) && !open(h, cell.above(2)), "Branch " + slot + " is not 1x2 at " + j);
                }
                h.assertTrue(!open(h, base.relative(side, length + 1)), "Branch " + slot + " is longer than " + length);
            }
        });
    }

    /**
     * Iron ore low in the south wall and coal ore high in the north wall of the first branch, six blocks in: coal is the nearer one to his eyes,
     * but iron is what he was sent for. He takes both, the iron first.
     */
    @GameTest(batch = "mine_branch", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void ironAndCoalInABranchWallAreBothTakenTheOrderedIronFirst(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        BlockPos cell = c.mineSite().foot().relative(Direction.NORTH, CompanionShaftPlan.branchAt(0)).relative(Direction.WEST, ORE_AT);
        BlockPos coal = cell.above().north(), iron = cell.south();
        h.getLevel().setBlock(coal, Blocks.COAL_ORE.defaultBlockState(), 2 | 16);
        h.getLevel().setBlock(iron, Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        h.assertTrue(c.startWork("dig_for_diamonds", "iron", ORE_COUNT).success(), "Mine for iron not accepted: " + c.getLastTaskResult());
        long[] coalGone = {-1}, ironGone = {-1};
        h.onEachTick(() -> {
            if (coalGone[0] < 0 && !h.getLevel().getBlockState(coal).is(Blocks.COAL_ORE)) coalGone[0] = h.getTick();
            if (ironGone[0] < 0 && !h.getLevel().getBlockState(iron).is(Blocks.IRON_ORE)) ironGone[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(coalGone[0] >= 0 && ironGone[0] >= 0, "Ore left: coal " + coalGone[0] + ", iron " + ironGone[0] + " | " + report(c));
            h.assertTrue(count(c, Items.RAW_IRON) >= 1 && count(c, Items.COAL) >= 1, "Not both in the bag | " + report(c));
            h.assertTrue(ironGone[0] < coalGone[0], "Coal (tick " + coalGone[0] + ") before the ordered iron (tick " + ironGone[0] + ")");
        });
    }

    /**
     * Iron in the south wall of the first branch six blocks in hangs over a void with lava at its bottom; iron nine blocks in has rock under it.
     * He takes the second and leaves the first: its drop would fall into the void (CompanionMiningNavigation.dropCollectable), which keeps him
     * off ore over lava as well (spec p. 4), with no lava check of its own.
     */
    @GameTest(batch = "mine_branch", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void oreOverAVoidIsLeftAsItsDropWouldFallIn(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        BlockPos base = c.mineSite().foot().relative(Direction.NORTH, CompanionShaftPlan.branchAt(0));
        BlockPos risky = base.relative(Direction.WEST, ORE_AT).south(), safe = base.relative(Direction.WEST, SAFE_ORE_AT).south();
        for (BlockPos ore : List.of(risky, safe)) h.getLevel().setBlock(ore, Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        for (int down = 1; down < VOID_DEPTH; down++) h.getLevel().setBlock(risky.below(down), Blocks.AIR.defaultBlockState(), 2 | 16);
        h.getLevel().setBlock(risky.below(VOID_DEPTH), Blocks.LAVA.defaultBlockState(), 2 | 16);
        h.assertTrue(c.startWork("dig_for_diamonds", "iron", ORE_COUNT).success(), "Mine for iron not accepted: " + c.getLastTaskResult());
        h.onEachTick(() -> h.assertTrue(h.getLevel().getBlockState(risky).is(Blocks.IRON_ORE), "He took the iron over the lava | " + report(c)));
        h.succeedWhen(() -> {
            List<CompanionMineSite.Tunnel> tunnels = c.mineSite().tunnels();
            h.assertTrue(!tunnels.isEmpty() && tunnels.get(0).branches().size() > 1, "The first branch is not done: " + tunnels + " | " + report(c));
            h.assertTrue(!h.getLevel().getBlockState(safe).is(Blocks.IRON_ORE) && count(c, Items.RAW_IRON) >= 1, "The iron over rock was not taken | " + report(c));
        });
    }

    /** The floor of each ore by feet height: iron, copper and coal at 16, gold and lapis at -16, diamonds and redstone at the bottom (-58). */
    @GameTest(batch = "mine_branch", template = "marathon_cave", timeoutTicks = 40)
    public static void eachOreHasItsFloor(GameTestHelper h) {
        int min = h.getLevel().getMinBuildHeight(), bottom = CompanionShaftPlan.targetFeetY(min);
        for (CompanionOre.Kind kind : List.of(CompanionOre.Kind.IRON, CompanionOre.Kind.COPPER, CompanionOre.Kind.COAL))
            h.assertTrue(CompanionShaftPlan.floorFeetY(kind, min) == 16, kind + " floor " + CompanionShaftPlan.floorFeetY(kind, min));
        for (CompanionOre.Kind kind : List.of(CompanionOre.Kind.GOLD, CompanionOre.Kind.LAPIS))
            h.assertTrue(CompanionShaftPlan.floorFeetY(kind, min) == -16, kind + " floor " + CompanionShaftPlan.floorFeetY(kind, min));
        for (CompanionOre.Kind kind : List.of(CompanionOre.Kind.DIAMOND, CompanionOre.Kind.REDSTONE))
            h.assertTrue(CompanionShaftPlan.floorFeetY(kind, min) == bottom && bottom == -58, kind + " floor " + CompanionShaftPlan.floorFeetY(kind, min));
        h.succeed();
    }

    /**
     * An iron order in ground below its floor (16 is above this arena) works a floor where he stands, with no stairs. A diamond order then takes
     * the stairs down from that foot (spec 2: one staircase, the next floor goes on below the last): the same entrance, the stairs of the iron floor
     * kept, and the iron corridors are left as his own air and no longer hang on the foot of the deeper mine.
     */
    @GameTest(batch = "mine_branch", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT)
    public static void diamondsUnderAnIronFloorLeaveItsCorridorsBehind(GameTestHelper h) {
        mountain(h, true);
        CompanionEntity c = rig(h);
        for (int slot = 6; slot < 6 + SPARE_PICKAXES; slot++) c.setItem(slot, new ItemStack(Items.STONE_PICKAXE));
        BlockPos here = c.blockPosition();
        for (Direction d : Direction.Plane.HORIZONTAL) h.getLevel().setBlock(here.relative(d, CompanionShaftPlan.branchAt(0) + 1).relative(CompanionShaftPlan.branchSide(d, 0), IRON_AT), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        h.assertTrue(c.startWork("dig_for_diamonds", "iron", 1).success(), "Mine for iron not accepted: " + c.getLastTaskResult());
        BlockPos[] ironCell = new BlockPos[1], entrance = new BlockPos[1];
        List<List<BlockPos>> ironStairs = new java.util.ArrayList<>();
        h.onEachTick(() -> {
            if (ironCell[0] != null || c.isWorking()) return;
            List<CompanionMineSite.Tunnel> tunnels = c.mineSite().tunnels();
            h.assertTrue(count(c, Items.RAW_IRON) >= 1 && !tunnels.isEmpty() && c.mineSite().stands().size() <= 1, "The iron floor is not where he stood: " + tunnels + " | " + report(c));
            ironCell[0] = c.mineSite().foot().relative(tunnels.get(0).direction());
            entrance[0] = c.mineSite().entrance();
            ironStairs.add(List.copyOf(c.mineSite().stands()));
            h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Mine for diamonds not accepted: " + c.getLastTaskResult());
        });
        h.succeedWhen(() -> {
            h.assertTrue(ironCell[0] != null && !c.isWorking() && count(c, Items.DIAMOND) >= 1, "No diamond yet | " + report(c));
            BlockPos foot = c.mineSite().foot();
            h.assertTrue(foot.getY() < ironCell[0].getY() && c.mineSite().worked(ironCell[0]), "The iron corridor at " + ironCell[0].toShortString() + " is not left behind | " + report(c));
            List<BlockPos> stands = c.mineSite().stands(), before = ironStairs.getFirst();
            h.assertTrue(c.mineSite().entrance().equals(entrance[0]) && stands.size() > before.size() && stands.subList(0, before.size()).equals(before),
                    "The diamond stairs are not the iron ones gone on: entrance " + c.mineSite().entrance().toShortString() + " (was " + entrance[0].toShortString() + "), stands " + before.size() + " -> " + stands.size());
            for (CompanionMineSite.Tunnel t : c.mineSite().tunnels()) h.assertTrue(!CompanionMineBranches.feet(foot, t).contains(ironCell[0]), "An iron corridor hangs on the deep foot: " + t);
        });
    }

    /** The branches of a corridor are in the save; a save from before them (no key) loads its tunnels as corridors with no branches. */
    @GameTest(batch = "mine_branch", template = "marathon_cave")
    public static void branchesSurviveASaveAndAnOldSaveHasNone(GameTestHelper h) {
        BlockPos entrance = h.absolutePos(new BlockPos(2, 20, 2));
        CompanionMineSite site = new CompanionMineSite();
        site.start(entrance, Direction.EAST);
        site.openTunnel(Direction.EAST);
        for (int k = 0; k < CompanionShaftPlan.BRANCH_EVERY; k++) site.extendTunnel();
        site.openBranch();
        for (int k = 0; k < CompanionShaftPlan.BRANCH_CELLS; k++) site.extendBranch();
        h.assertTrue(!site.extendBranch(), "A branch grew past " + CompanionShaftPlan.BRANCH_CELLS);
        site.openBranch();
        site.extendBranch();
        site.closeBranch();
        h.assertTrue(!site.extendBranch(), "A closed branch grew");
        CompoundTag tag = new CompoundTag();
        site.save(tag);
        CompanionMineSite loaded = new CompanionMineSite();
        loaded.load(tag);
        List<Integer> branches = loaded.tunnels().get(0).branches();
        h.assertTrue(loaded.tunnels().equals(site.tunnels()) && branches.size() == 2 && branches.get(0) == CompanionShaftPlan.BRANCH_CELLS
                && CompanionMineBranches.closed(branches.get(1)) && CompanionMineBranches.length(branches.get(1)) == 1, "Branches differ over a save: " + loaded.tunnels());
        h.assertTrue(loaded.opened() == site.opened() && site.opened() == CompanionShaftPlan.BRANCH_EVERY + CompanionShaftPlan.BRANCH_CELLS + 1, "Opened cells " + site.opened());
        ListTag tunnels = tag.getCompound(CompanionMineSite.KEY).getList("Tunnels", Tag.TAG_COMPOUND);
        tunnels.getCompound(0).remove("Branches");
        CompanionMineSite old = new CompanionMineSite();
        old.load(tag);
        h.assertTrue(old.tunnels().size() == 1 && old.tunnels().get(0).branches().isEmpty() && old.tunnels().get(0).length() == CompanionShaftPlan.BRANCH_EVERY, "An old save loads wrong: " + old.tunnels());
        h.succeed();
    }

    /** Stairs of {@link #STEPS} steps to the north end in the middle of the arena at Y -58; he stands at their foot with spare stone pickaxes. */
    private static CompanionEntity floorMine(GameTestHelper h) {
        mountain(h, false);
        BlockPos foot = h.absolutePos(new BlockPos(CENTER, DIAMOND_FEET, CENTER));
        BlockPos entrance = foot.relative(Direction.SOUTH, STEPS).above(STEPS);
        List<BlockPos> stairs = CompanionShaftPlan.stands(entrance, Direction.NORTH, STEPS);
        for (BlockPos stand : stairs) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        CompanionEntity c = rig(h, CENTER, DIAMOND_FEET, CENTER);
        c.mineSite().start(entrance, Direction.NORTH);
        for (BlockPos stand : stairs.subList(1, stairs.size())) c.mineSite().reached(stand);
        h.assertTrue(c.mineSite().foot().equals(foot), "The foot is at " + c.mineSite().foot().toShortString());
        for (int slot = 6; slot < 6 + SPARE_PICKAXES; slot++) c.setItem(slot, new ItemStack(Items.STONE_PICKAXE));
        return c;
    }

    private static boolean open(GameTestHelper h, BlockPos pos) { return CompanionShaftPlan.open(h.getLevel(), pos); }
}
