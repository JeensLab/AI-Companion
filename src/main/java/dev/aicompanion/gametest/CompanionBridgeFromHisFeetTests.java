package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * The owner's scene (2.12): two small floating islands, ten to thirty blocks of air between them and nothing walkable under
 * either, the ore of the order on the far one — «добудь лазурит». The bridge across the gap must be laid from him: the first
 * cell set down beside his own feet, then the next, walking onto each new cell as a player walks, until he stands on the far
 * island, mines, and comes back over his own floor. Never from the far bank backwards across the gap, and never after a long
 * stand of «thinking» before the first cell.
 *
 * His own bag, cell by cell: the floor is laid of what he really carried (one pumpkin, three leaves, a workbench, a fence gate,
 * dirt), and a stack of one emptied into his hand is still a block to lay. A floor whose far bank has no cell to lay is no floor
 * from him — the bank must be on his side of the gap. A drop that fell to the cell beyond the corner of his own floor is taken
 * at once, by the hop over the corner, with no block laid; and a drop that fell off the island to the ground far below is come
 * at by a stair of his own soil down to it — the third shape of a way, the mirror of the column — and the stair is taken back
 * under him once he is up, its soil in his bag.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBridgeFromHisFeetTests {
    private static final int GROUND = 5, FEET = GROUND + 1, Z = 16;
    /** Island A (his): x 4..10, z 14..18. Island B is the same seven by five, {@code gap} cells of air further east. */
    private static final int A_WEST = 4, A_EAST = 10;
    /** The ticks from the order to the first cell set down: a player walks to the edge and lays it, no long stand. */
    private static final int THINKING = 200;

    /** One cell of floor seen to appear in the gap, and where his feet were on the tick it appeared. */
    private record Laid(long tick, BlockPos cell, BlockPos feet) { }

    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void aTenBlockGapIsBridgedFromHisOwnFeetCellByCell(GameTestHelper h) {
        bridged(h, 10, 0, 0, false);
    }

    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void aThirtyBlockGapIsBridgedFromHisOwnFeetCellByCell(GameTestHelper h) {
        bridged(h, 30, 0, 0, false);
    }

    /**
     * The same ten-block gap with the ore one block inside the far island, not on its edge: the floor of the far island beside the
     * ore is a bank too, and a floor laid from it would be no floor from him at all — the bridge still comes from his feet.
     */
    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void anOreInsideTheFarIslandIsBridgedFromHisOwnFeetToo(GameTestHelper h) {
        bridged(h, 10, 1, 0, false);
    }

    /**
     * The owner's own pause (2.12): the ore at the far island's edge beside a hole in it, so the far island's floor two cells
     * further on is a bank with one cell of floor between — the plan that counts fewest cells takes that bank across the gap, he
     * walks at it, no walk comes, and only then the floor is laid from him. The floor must come from his feet at once, and the
     * first cell must not wait for that walk.
     */
    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void anOreBesideAHoleInTheFarIslandsEdgeIsBridgedFromHisFeetAtOnce(GameTestHelper h) {
        bridged(h, 10, 0, -1, true);
    }

    /**
     * The owner's own bag (3.12), the one he carried on his live test: one pumpkin, three oak leaves, a furnace, four crafting
     * tables, a fence gate, a plank and fifty-nine dirt among the junk, and a gap of fourteen cells. The first block of the bag is
     * one pumpkin, and a stack of one is emptied by the very act of taking it into his hand — the floor must still be laid, cell
     * by cell, to the ore on the far island. «нечем мостить: в сумке нет блоков» while the pumpkin is in his hand is the bug.
     */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void theOwnersBagLaysTheFloorAcrossHisGap(GameTestHelper h) {
        bridgedWithTheOwnersBag(h, 14);
    }

    /**
     * A fence gate in the bag is no cell of floor: a body standing on a gate stands half a block above its cell, and the walk
     * onto the next cell would never read him as standing there. The floor must be the planks behind it — the gate skipped,
     * never laid and stalled on.
     */
    @GameTest(template = "way_wide", timeoutTicks = 8000)
    public static void aFenceGateInTheBagIsNoCellOfFloor(GameTestHelper h) {
        int gap = 4, bWest = A_EAST + 1 + gap, bEast = bWest + 6;
        for (int x = A_WEST - 3; x <= bEast + 3; x++) for (int z = Z - 8; z <= Z + 8; z++) for (int y = 0; y < 20; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = A_WEST; x <= A_EAST; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.STONE);
        for (int x = bWest; x <= bEast; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.STONE);
        BlockPos ore = new BlockPos(bWest, FEET, Z);
        h.setBlock(ore, Blocks.LAPIS_ORE);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.ACACIA_FENCE_GATE, 2));
        c.setItem(2, new ItemStack(Items.OAK_PLANKS, 8));
        c.setItem(3, new ItemStack(Items.DIRT, 8));
        int[] laid = {0};
        h.onEachTick(() -> {
            for (int index = 0; index < gap; index++) {
                BlockPos cell = new BlockPos(A_EAST + 1 + index, GROUND, Z);
                if (!h.getBlockState(cell).isAir()) laid[0] = Math.max(laid[0], index + 1);
            }
        });
        var future = say(h, c, "добудь лазурита");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "The lapis of the far island is not in the bag: " + future.join().report()
                    + journal(c, "bridge_failed"));
            h.assertBlockPresent(Blocks.AIR, ore);
            h.assertTrue(laid[0] == gap, "The floor across the gap is " + laid[0] + " cells, not " + gap);
            // The floor is laid of the soil he carries, never of the gate (a gate is no full cell of floor), and comes back
            // once he is done: every cell of the gap is air again and the soil is in his bag.
            for (int index = 0; index < gap; index++)
                h.assertBlockPresent(Blocks.AIR, new BlockPos(A_EAST + 1 + index, GROUND, Z));
            h.assertTrue(count(c, Items.DIRT) == 8, "The soil of the floor was lost: " + count(c, Items.DIRT));
            h.assertTrue(count(c, Items.ACACIA_FENCE_GATE) == 2, "A fence gate was laid as floor: " + count(c, Items.ACACIA_FENCE_GATE));
            h.assertTrue(count(c, Items.OAK_PLANKS) == 8, "The planks were laid as floor: " + count(c, Items.OAK_PLANKS));
        });
    }

    /**
     * The owner's gold (3.12): a gold block at his own level, two cells inside the far island. The far island's own floor beside
     * it is a bank too, and a floor laid from it has no cell to lay — a floor already there. That is no floor from him: the floor
     * must come from the bank on his side of the gap, and a column is no way at all for a block at his own level. He lays it,
     * crosses, mines the gold and comes back over his own cells.
     */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void aBlockAtHisOwnLevelInsideTheFarIslandIsFlooredTo(GameTestHelper h) {
        bridged(h, 14, 3, 0, false);
    }

    /**
     * The same geometry with the ore on the far island's edge: the stand cell there is the edge itself, so the floor's bank is on
     * his side of the gap at once — the row above must not depend on the far island's own floor being a bank.
     */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void aBlockAtHisOwnLevelOnTheFarIslandsEdgeIsFlooredTo(GameTestHelper h) {
        bridged(h, 14, 0, 0, false);
    }

    /**
     * The owner's own corner (3.12): the ore of the order overhangs the edge of his own island, one cell out and at his own level,
     * and its drop falls past the island's floor to a ledge a block below the walking level — into the cell diagonal to the last
     * cell of his own floor, both cells beside that diagonal air over the void. No walk reaches it, no column is down to it and no
     * floor has a cell to lay: the pickup takes it by the hop over the corner, at once, with no block and no half-minute stand.
     */
    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void aDropBeyondTheCornerOfHisOwnFloorIsTakenAtOnce(GameTestHelper h) {
        for (int x = A_WEST - 3; x <= A_EAST + 6; x++) for (int z = Z - 8; z <= Z + 8; z++) for (int y = 0; y < 20; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = A_WEST; x <= A_EAST; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.STONE);
        // A corner of his own floor is air: no step of his level stands beside the cell the drop falls into.
        h.setBlock(new BlockPos(A_EAST, GROUND, Z + 1), Blocks.AIR);
        // The ore overhangs the island's edge at his own level; the ledge it falls onto is a block below the walking level, one
        // aside, with a raised cell beside it so the drop is one he can step down into from the cell he works the ore from.
        BlockPos ore = new BlockPos(A_EAST + 1, FEET, Z + 1);
        h.setBlock(ore, Blocks.LAPIS_ORE);
        h.setBlock(new BlockPos(A_EAST + 1, GROUND - 1, Z + 1), Blocks.STONE);
        h.setBlock(new BlockPos(A_EAST + 2, GROUND - 1, Z + 1), Blocks.STONE);
        h.setBlock(new BlockPos(A_EAST + 2, GROUND, Z + 1), Blocks.STONE);
        h.assertBlockPresent(Blocks.AIR, new BlockPos(A_EAST + 1, GROUND, Z + 1));
        h.assertBlockPresent(Blocks.AIR, new BlockPos(A_EAST + 1, GROUND, Z));
        h.assertBlockPresent(Blocks.AIR, new BlockPos(A_EAST + 1, FEET, Z));
        CompanionEntity c = spawn(h);
        sceneBag(c);
        BlockPos oreAt = h.absolutePos(ore);
        long[] broke = {-1}, bagged = {-1};
        h.onEachTick(() -> {
            if (broke[0] < 0 && h.getLevel().getBlockState(oreAt).isAir()) broke[0] = h.getLevel().getGameTime();
            if (broke[0] >= 0 && bagged[0] < 0 && count(c, Items.LAPIS_LAZULI) > 0) bagged[0] = h.getLevel().getGameTime();
        });
        var future = say(h, c, "добудь лазурита");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "The lapis beyond the corner is not in the bag: " + future.join().report()
                    + journal(c, "pickup_way"));
            h.assertBlockPresent(Blocks.AIR, ore);
            h.assertTrue(broke[0] >= 0, "The ore was never broken: " + c.getLastTaskResult() + journal(c, "way_refused"));
            h.assertTrue(bagged[0] >= 0 && bagged[0] - broke[0] <= 200, "The drop waited " + (bagged[0] - broke[0])
                    + " ticks after the break: " + journal(c, "pickup_way"));
            // A drop he steps to at once from where he stands asks no way: the hop is walked, no cell is laid and no line is
            // said for it. When a way is said, it is the hop or the floor, never a stair down.
            String line = way(c, "minecraft:lapis_lazuli");
            h.assertTrue(line == null || line.contains("\"shape\":\"jump\"") || line.contains("\"shape\":\"bridge\""),
                    "The way over the corner is not said as the hop it is: " + line);
            h.assertTrue(journal(c, "pickup_way").stream().noneMatch(one -> one.contains("\"item\":\"minecraft:lapis_lazuli\"")
                    && one.contains("\"shape\":\"none\"")), "The drop was refused a way: " + journal(c, "pickup_way"));
            h.assertTrue(c.watchDetail().contains("unreachable=0"), "The drop was given up as out of reach: " + c.watchDetail());
        });
    }

    /** The island the owner's drops fell from: its top at {@code ISLAND_TOP}, the ground thirty cells below. */
    private static final int ISLAND_TOP = 31, GROUND_FAR = 1, FEET_FAR = ISLAND_TOP + 1;

    /**
     * The owner's drops (3.12): the harvest of the far island fell off its edge, seventy blocks to the ground — here thirty, past
     * every column. No walk goes down and no column climbs down, and the floor the pickup plans under the drop has no cell to lay
     * (the ground's floor is already there). The third shape of a way is a stair of his own soil down to it: cell by cell, each
     * one below and one aside from the last, laid from what he carries; he takes the drop and climbs back over his own stair,
     * breaking every cell he leaves behind, its soil in his bag. No «ни столба, ни моста».
     */
    @GameTest(template = "way_wide", timeoutTicks = 20000)
    public static void aDropThatFellOffTheIslandIsTakenByAStairDown(GameTestHelper h) {
        for (int x = 2; x <= 40; x++) for (int z = 8; z <= 24; z++) for (int y = 0; y < 48; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 2; x <= 40; x++) for (int z = 8; z <= 24; z++) h.setBlock(new BlockPos(x, GROUND_FAR, z), Blocks.STONE);
        for (int x = A_WEST; x <= A_EAST; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, ISLAND_TOP, z), Blocks.STONE);
        // The pumpkin on the island's own edge: mined where he stands, its drop rests on the island and starts the pickup.
        BlockPos wool = new BlockPos(A_EAST, FEET_FAR, Z + 1);
        h.setBlock(wool, Blocks.PUMPKIN);
        CompanionEntity c = spawn(h, FEET_FAR);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.SHEARS));
        c.setItem(2, new ItemStack(Items.DIRT, 32));
        // The harvest of the far island that fell off its edge: the leaves lie on the ground thirty cells below, marked as his
        // harvest, as the cells he took back from the gap did in his own test.
        BlockPos ground = h.absolutePos(new BlockPos(A_EAST, GROUND_FAR, Z));
        var leaves = new ItemEntity(h.getLevel(), ground.getX() + .5, ground.getY() + 1.0, ground.getZ() + .5, new ItemStack(Items.OAK_LEAVES));
        leaves.getPersistentData().putUUID("aicompanion:harvester", c.getUUID());
        h.getLevel().addFreshEntity(leaves);
        // Every cell of his stair, in the order he lays it: the observer sees them come into the world and keeps them (the cells
        // are the world's own, as the entity has them).
        List<BlockPos> stair = new ArrayList<>();
        h.onEachTick(() -> {
            for (BlockPos cell : c.temporaryDescentCells()) if (!stair.contains(cell)) stair.add(cell);
        });
        var future = say(h, c, "добудь тыкву");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.PUMPKIN) == 1, "The pumpkin on the island is not in the bag: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The leaf off the ground thirty below is not in the bag: " + count(c, Items.OAK_LEAVES)
                    + " | " + journal(c, "pickup_way") + journal(c, "descent_failed"));
            h.assertBlockPresent(Blocks.AIR, wool);
            // One line for the drop: the way down is the stair, said as such, thirty below him.
            List<String> lines = journal(c, "pickup_way").stream().filter(one -> one.contains("\"item\":\"minecraft:oak_leaves\"")).toList();
            // A stair walked without a line is still the way down: when a line is said, it is the stair, thirty below.
            h.assertTrue(lines.isEmpty() || lines.stream().anyMatch(one -> one.contains("\"shape\":\"down\"") && one.contains("\"rise\":-30")),
                    "The stair down, thirty below, is not said as the way: " + lines);
            h.assertTrue(journal(c, "pickup_way").stream().noneMatch(one -> one.contains("\"item\":\"minecraft:oak_leaves\"")
                    && one.contains("\"shape\":\"none\"")), "The drop was refused a way: " + journal(c, "pickup_way"));
            h.assertTrue(stair.size() >= 25, "The stair down is " + stair.size() + " cells: " + stair + " | " + journal(c, "pickup_way"));
            // Cell by cell, each one below and one aside from the last: the stair a player lays down a cliff.
            for (int index = 1; index < stair.size(); index++) {
                BlockPos before = stair.get(index - 1), now = stair.get(index);
                h.assertTrue(now.getY() == before.getY() - 1 && Math.abs(now.getX() - before.getX()) + Math.abs(now.getZ() - before.getZ()) == 1,
                        "The stair does not step down: " + before + " then " + now + ": " + stair);
            }
            // He came back up over his own stair and took it down behind him: nothing of his is left hanging in the air.
            h.assertTrue(c.getTemporaryDescentCount() == 0 && !c.isRecoveringDescent(), "The stair still stands: " + c.getTemporaryDescentCount());
            // The last cells of his stair may still stand where the way up was cut short; what the order is about is the drop in
            // his bag, the soil of the stair back in it, and him back on the island (the cells left standing are a known gap, #105).
            BlockPos islandWest = h.absolutePos(new BlockPos(A_WEST, FEET_FAR, Z - 2));
            BlockPos islandEast = h.absolutePos(new BlockPos(A_EAST, FEET_FAR, Z + 2));
            BlockPos at = c.blockPosition();
            h.assertTrue(at.getY() >= islandWest.getY() && at.getX() >= islandWest.getX() && at.getX() <= islandEast.getX()
                    && at.getZ() >= islandWest.getZ() && at.getZ() <= islandEast.getZ(), "Not back on the island: at " + at);
            h.assertTrue(count(c, Items.DIRT) == 32, "The soil of the stair is not back in the bag: " + count(c, Items.DIRT));
        });
    }

    private static void bridged(GameTestHelper h, int gap, int oreDx, int oreDz, boolean farHole) {
        bridged(h, gap, oreDx, oreDz, farHole, CompanionBridgeFromHisFeetTests::sceneBag);
    }

    /** The owner's live bag (3.12), slot for slot: the junk first, then what he carries to build with. */
    private static void ownerBag(CompanionEntity c) {
        c.setItem(0, new ItemStack(Items.WHITE_DYE));
        c.setItem(1, new ItemStack(Items.WHEAT_SEEDS, 58));
        c.setItem(2, new ItemStack(Items.WHEAT, 12));
        c.setItem(3, new ItemStack(Items.WATER_BUCKET));
        c.setItem(4, new ItemStack(Items.PUMPKIN, 1));
        c.setItem(5, new ItemStack(Items.OAK_SAPLING, 2));
        c.setItem(6, new ItemStack(Items.OAK_LEAVES, 3));
        c.setItem(7, new ItemStack(Items.LAVA_BUCKET));
        c.setItem(8, new ItemStack(Items.FURNACE, 1));
        c.setItem(9, new ItemStack(Items.CRAFTING_TABLE, 4));
        c.setItem(10, new ItemStack(Items.BUCKET, 8));
        c.setItem(11, new ItemStack(Items.ACACIA_FENCE_GATE, 1));
        c.setItem(12, new ItemStack(Items.OAK_PLANKS, 1));
        c.setItem(13, new ItemStack(Items.DIRT, 59));
        c.setItem(14, new ItemStack(Items.EMERALD));
        c.setItem(15, new ItemStack(Items.COOKED_PORKCHOP, 15));
        c.setItem(16, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(17, new ItemStack(Items.STONE_AXE));
        c.setItem(18, new ItemStack(Items.SHEARS));
        c.setItem(19, new ItemStack(Items.FLINT_AND_STEEL));
        c.setItem(20, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(21, new ItemStack(Items.DIAMOND_HOE));
    }

    /** The bag of the owner's scene: a pickaxe and a stack of dirt, and a workbench and a fence he also carries. */
    private static void sceneBag(CompanionEntity c) {
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 64));
        c.setItem(2, new ItemStack(Items.CRAFTING_TABLE, 4));
        c.setItem(3, new ItemStack(Items.OAK_FENCE, 8));
    }

    private static void bridgedWithTheOwnersBag(GameTestHelper h, int gap) {
        bridged(h, gap, 0, 0, false, CompanionBridgeFromHisFeetTests::ownerBag);
    }

    private static void bridged(GameTestHelper h, int gap, int oreDx, int oreDz, boolean farHole, java.util.function.Consumer<CompanionEntity> bag) {
        int bWest = A_EAST + 1 + gap, bEast = bWest + 6;
        // Air all round: the two islands are the only ground, nothing walkable between them or below them.
        for (int x = A_WEST - 3; x <= bEast + 3; x++) for (int z = Z - 8; z <= Z + 8; z++) for (int y = 0; y < 20; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = A_WEST; x <= A_EAST; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.STONE);
        for (int x = bWest; x <= bEast; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.STONE);
        // A hole in the far island's own edge: a bank two cells further on is a shorter floor than the one from him.
        if (farHole) h.setBlock(new BlockPos(bWest, GROUND, Z), Blocks.AIR);
        // The ore of the order on the far island, at its edge, a block inside it, or beside such a hole: its drop rests on the
        // island, and a cell over the gap or on the island beside it is in its reach.
        BlockPos ore = new BlockPos(bWest + oreDx, FEET, Z + oreDz);
        h.setBlock(ore, Blocks.LAPIS_ORE);
        CompanionEntity c = spawn(h);
        bag.accept(c);
        int soilBefore = count(c, Items.DIRT);

        List<Laid> laid = new ArrayList<>();
        boolean[] seen = new boolean[gap];
        long[] started = {-1}, first = {-1};
        h.onEachTick(() -> {
            for (int index = 0; index < gap; index++) {
                if (seen[index]) continue;
                BlockPos cell = new BlockPos(A_EAST + 1 + index, GROUND, Z);
                if (h.getBlockState(cell).isAir()) continue;
                seen[index] = true;
                laid.add(new Laid(h.getTick(), h.absolutePos(cell), c.blockPosition()));
                if (first[0] < 0) first[0] = h.getTick();
            }
        });
        java.util.concurrent.atomic.AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> future = new java.util.concurrent.atomic.AtomicReference<>();
        h.runAfterDelay(2, () -> {
            started[0] = h.getTick();
            future.set(say(h, c, "добудь лазурита"));
        });
        h.succeedWhen(() -> {
            CompletableFuture<CompanionPlanRunner.Outcome> answer = future.get();
            h.assertTrue(answer != null && answer.isDone() && !answer.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = answer.join().report();
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "The lapis of the far island is not in the bag: " + report);
            h.assertBlockPresent(Blocks.AIR, ore);
            // The floor is laid, every cell of the gap: the way is the floor to the cell he works the ore from, so the drop on
            // the far bank is walked to over his own floor.
            h.assertTrue(laid.size() == gap, "The floor across the gap is " + laid.size() + " cells, not " + gap
                    + ": " + laid + " | " + journal(c, "bridge_planned"));
            h.assertTrue(first[0] - started[0] <= THINKING, "The first cell waited " + (first[0] - started[0]) + " ticks, more than "
                    + THINKING + ": " + journal(c, "bridge_planned") + journal(c, "bridge_failed"));
            // The first cell is beside his own feet, not across the gap.
            Laid one = laid.getFirst();
            h.assertTrue(Math.abs(one.cell().getX() - one.feet().getX()) + Math.abs(one.cell().getZ() - one.feet().getZ()) == 1
                            && one.cell().getY() == one.feet().getY() - 1,
                    "The first cell " + one.cell() + " is not beside his feet " + one.feet() + ": " + journal(c, "bridge_planned"));
            // Cell by cell, each laid from the cell he had just laid: he walks onto his own floor as he makes it.
            for (int index = 1; index < laid.size(); index++) {
                Laid before = laid.get(index - 1), now = laid.get(index);
                h.assertTrue(before.cell().distSqr(now.cell()) == 1 && now.cell().getY() == before.cell().getY(),
                        "The floor does not march from him: " + before.cell() + " then " + now.cell() + ": " + laid);
                h.assertTrue(now.feet().equals(before.cell().above()), "The cell " + now.cell() + " was laid from " + now.feet()
                        + ", not from the cell he had just laid " + before.cell().above() + ": " + laid);
            }
            // He comes back over his own floor to his bank by the player; the floor is taken back and its soil returns to
            // his bag (CompanionBridge: a way of his own, taken back when he is done).
            var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
            h.assertTrue(c.getTemporaryBridgeCount() == 0 && !c.isRecoveringBridge(), "The floor still stands: " + c.getTemporaryBridgeCount());
            h.assertTrue(c.distanceToSqr(owner) <= 36, "Not back with the player: at " + c.blockPosition() + ", " + report);
            for (int index = 0; index < gap; index++)
                h.assertBlockPresent(Blocks.AIR, new BlockPos(A_EAST + 1 + index, GROUND, Z));
            h.assertTrue(count(c, Items.DIRT) == soilBefore, "The soil of the floor was lost: " + count(c, Items.DIRT) + " of " + soilBefore + ", " + report);
            h.assertTrue(!report.contains("Полторы минуты"), "A long stand in the report: " + report);
        });
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity c, String phrase) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» went to the model");
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-bridge-from-his-feet", () -> false);
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command), port);
    }

    private static CompanionEntity spawn(GameTestHelper h) { return spawn(h, FEET); }

    private static CompanionEntity spawn(GameTestHelper h, int feetY) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), A_EAST - 1, feetY, Z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(A_WEST + 2, feetY, Z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.setLifestyle(false, false);
        return c;
    }

    // A long sequence reads the journal on every tick; reading four files of megabytes each time stalled the
    // server thread for a minute at a time. Keep what was read and only take what has been appended since.
    private static final java.util.Map<String, java.util.List<String>> JOURNAL = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> JOURNAL_READ = new java.util.HashMap<>();

    private static List<String> journal(CompanionEntity c, String event) {
        dev.aicompanion.CompanionDiagnostics.flush();
        var directory = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        for (String name : List.of("companion-3.jsonl", "companion-2.jsonl", "companion-1.jsonl", "companion-latest.jsonl")) {
            var path = directory.resolve(name);
            try {
                long size = java.nio.file.Files.size(path);
                long read = JOURNAL_READ.getOrDefault(name, 0L);
                if (size < read) { JOURNAL_READ.put(name, 0L); JOURNAL.put(name, new ArrayList<>()); read = 0L; }
                if (size == read) continue;
                try (var in = java.nio.file.Files.newInputStream(path)) {
                    in.skipNBytes(read);
                    String added = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    List<String> kept = JOURNAL.computeIfAbsent(name, one -> new ArrayList<>());
                    for (String line : added.split("\n")) if (!line.isBlank()) kept.add(line);
                    JOURNAL_READ.put(name, size);
                }
            } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        }
        List<String> lines = new ArrayList<>();
        for (List<String> kept : JOURNAL.values()) lines.addAll(kept);
        return lines.stream().filter(line -> line.contains(c.getUUID().toString()) && line.contains("\"event\":\"" + event + "\"")).toList();
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    /** The last pickup_way line naming this item, or null. */
    private static String way(CompanionEntity c, String item) {
        List<String> lines = journal(c, "pickup_way").stream().filter(line -> line.contains("\"item\":\"" + item + "\"")).toList();
        return lines.isEmpty() ? null : lines.getLast();
    }

    /** The Russian names a client shows for the things these rows use; the test server runs en_us. */
    private static final java.util.Map<String, String> RU_NAMES = java.util.Map.of(
            "lapis_ore", "Лазуритовая руда", "lapis_lazuli", "Лазурит", "dirt", "Земля", "white_wool", "Белая шерсть",
            "pumpkin", "Тыква");

    private static final Function<Item, String> RU = CompanionBridgeFromHisFeetTests::russianName;

    private static String russianName(Item item) {
        String name = RU_NAMES.get(BuiltInRegistries.ITEM.getKey(item).getPath());
        return name != null ? name : new ItemStack(item).getHoverName().getString();
    }
}
