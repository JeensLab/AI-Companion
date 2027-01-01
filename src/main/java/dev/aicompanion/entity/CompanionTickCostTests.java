package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionChatRows;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What one tick of his may cost, counted in cells and rebuilds: such a number is the same on a busy machine, milliseconds are not.
 * Each scene is one that held the world's tick (or the chat's frame) many times longer before, with the same answer.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTickCostTests {
    private static final int GROUND = 5;

    /** «16 листвы» in a forest looks at the leaves it needs: every leaf of the search was looked round for a stand (0.7 s for 2300 leaves). */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aLeafOrderInAForestLooksAtTheLeavesItNeeds(GameTestHelper h) {
        CompanionEntity c = inAForest(h, 4, 5, 6, 5);
        h.runAfterDelay(5, () -> { leafOrder(h, c, 0); h.succeed(); });
    }

    /** The same under crowns no stand serves: each cell about them is measured once, not again for every leaf and every pass (2.5 s for 2300 leaves). */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aLeafOrderUnderHighCrownsMeasuresACellOnce(GameTestHelper h) {
        CompanionEntity c = inAForest(h, 9);
        h.runAfterDelay(5, () -> { leafOrder(h, c, 6); h.succeed(); });
    }

    private static void leafOrder(GameTestHelper h, CompanionEntity c, int soil) {
        int before = CompanionMiningNavigation.measured;
        String target = CompanionLeaves.leafTarget(c, h.getLevel(), "minecraft:oak_leaves", 16);
        int dig = CompanionLeaves.soilToDig(c, h.getLevel(), target, 16);
        c.obtainPlan(target, 16);
        int cost = CompanionMiningNavigation.measured - before;
        h.assertTrue("minecraft:oak_leaves".equals(target) && dig == soil, "Another order: " + target + ", soil " + dig + ", expected " + soil);
        h.assertTrue(cost <= 40_000, "The order measured " + cost + " cells in one tick");
    }

    /** Ten stacks at his feet that the full bag has no room for: no summary is built for them (twenty a tick before), and a stack that fits is still told of. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void whatDoesNotFitTheFullBagBuildsNoSummary(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        List<Item> kinds = List.of(Items.SAND, Items.GRAVEL, Items.DIRT, Items.STICK, Items.FLINT, Items.BONE, Items.STRING, Items.FEATHER, Items.CLAY_BALL, Items.COAL);
        List<ItemEntity> drops = new ArrayList<>();
        for (Item kind : kinds) {
            ItemEntity drop = new ItemEntity(h.getLevel(), c.getX(), c.getY(), c.getZ(), new ItemStack(kind, 64), 0, 0, 0);
            drop.setNoPickUpDelay();
            h.getLevel().addFreshEntity(drop);
            drops.add(drop);
        }
        h.runAfterDelay(2, () -> {
            drops.forEach(drop -> drop.setPos(c.position()));
            int before = CompanionBag.summaries;
            for (int tick = 0; tick < 20; tick++) c.loot.tickNearby();
            int cost = CompanionBag.summaries - before;
            h.assertTrue(drops.stream().allMatch(ItemEntity::isAlive), "Setup: a stack went into the full bag");
            h.assertTrue(cost == 0, "Summaries built for nothing in 20 ticks: " + cost);
            c.setItem(0, ItemStack.EMPTY);
            c.loot.tickNearby();
            h.assertTrue(drops.stream().filter(drop -> !drop.isAlive()).count() == 1 && !c.getItem(0).isEmpty(), "The freed cell took no stack");
            String taken = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(c.getItem(0).getItem()).toString();
            h.assertTrue(c.getEntityData().get(CompanionEntity.DATA_INVENTORY_AI).contains("64x " + taken), "The bag's summary does not know of " + taken);
            h.succeed();
        });
    }

    /** A look about a cave goes through the ore alone (36 thousand cells, four times a second), and of two ores equally near takes the one it always took. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aLookAboutACaveGoesThroughTheOreAlone(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        List<BlockPos> ores = new ArrayList<>();
        for (BlockPos at : List.of(new BlockPos(10, GROUND + 2, 18), new BlockPos(18, GROUND + 2, 10))) { h.setBlock(at, Blocks.DIAMOND_ORE); ores.add(h.absolutePos(at)); }
        ores.sort(Comparator.comparingInt((BlockPos at) -> at.getZ()).thenComparingInt(at -> at.getX()));
        h.runAfterDelay(2, () -> {
            var ore = new CompanionExpeditionOre(c.work, new CompanionExpeditionDig(c.work));
            int before = CompanionExpeditionOre.looked;
            BlockPos found = ore.find(h.getLevel(), CompanionExpeditionOre.Mode.SIGHT);
            int cost = CompanionExpeditionOre.looked - before;
            h.assertTrue(ores.getFirst().equals(found), "Took " + found + " of " + ores);
            h.assertTrue(cost < 1000, "One look went through " + cost + " cells");
            h.succeed();
        });
    }

    /** A floor under his tunnel with no way up is walked over once, not once from each of its cells; with a step up it is a place to look from. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aFloorWithNoWayUpIsWalkedOverOnce(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 10; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        // The tunnel at y 8, the floor of the room three below it.
        Set<BlockPos> air = new LinkedHashSet<>();
        for (int x = 8; x < 18; x++) for (int z = 8; z < 18; z++) for (int y = 5; y <= 9; y++) { h.setBlock(new BlockPos(x, y, z), Blocks.AIR); air.add(h.absolutePos(new BlockPos(x, y, z))); }
        for (int x = 4; x < 8; x++) for (int y = 8; y <= 9; y++) h.setBlock(new BlockPos(x, y, 12), Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 6, 8, 12);
        BlockPos breach = h.absolutePos(new BlockPos(8, 8, 12));
        var cave = new CompanionExpeditionCave(c.work, null, null, () -> false, () -> false);
        cave.home = h.absolutePos(new BlockPos(6, 8, 12));
        cave.cave = new CompanionCaveSense.Cave(breach, List.of(breach), air, false, false, false, 3);
        int before = CompanionMiningNavigation.measured;
        BlockPos none = cave.nextWaypoint(h.getLevel());
        int cost = CompanionMiningNavigation.measured - before;
        h.assertTrue(none == null, "A place he could not walk back up from: " + none);
        h.assertTrue(cost <= 10_000, "The floor of 100 cells took " + cost + " measured cells in one tick");
        for (int step = 0; step < 3; step++) for (int y = 5; y < 5 + step; y++) h.setBlock(new BlockPos(10 - step, y, 12), Blocks.STONE);
        var stepped = new CompanionExpeditionCave(c.work, null, null, () -> false, () -> false);
        stepped.home = cave.home;
        stepped.cave = cave.cave;
        h.assertTrue(stepped.nextWaypoint(h.getLevel()) != null, "No place to look from though steps lead up");
        h.succeed();
    }

    /** A walk that ended at its own limit of 24 blocks says nothing of the other cells: one nearer to the steps still gets up. */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void aFloorTooLongForOneWalkIsNoDeadEnd(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 11; z <= 13; z++) for (int y = 0; y <= 11; y++)
            h.setBlock(new BlockPos(x, y, z), z != 12 || x == 0 || x == 31 || y < 5 + Math.max(0, x - 27) || y == 11 ? Blocks.STONE : Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 5, 5, 12);
        Set<BlockPos> dead = new HashSet<>();
        int up = h.absolutePos(new BlockPos(0, 8, 0)).getY();
        h.assertTrue(!CompanionMiningNavigation.walksBackUp(c, h.absolutePos(new BlockPos(1, 5, 12)), up, dead), "Setup: the far end sees the steps");
        h.assertTrue(dead.isEmpty(), "Dead cells of a walk that was cut: " + dead.size());
        h.assertTrue(CompanionMiningNavigation.walksBackUp(c, h.absolutePos(new BlockPos(12, 5, 12)), up, dead), "No way up from a cell near the steps");
        h.succeed();
    }

    /** The open chat wraps a line once, not the whole history every frame: again only for a new line or another width. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theOpenChatWrapsALineOnce(GameTestHelper h) {
        List<Component> history = new ArrayList<>();
        for (int line = 0; line < 200; line++) history.add(Component.literal("Реплика " + line));
        int[] wraps = {0};
        var rows = new CompanionChatRows();
        java.util.function.IntFunction<List<FormattedCharSequence>> frame = width -> rows.of(history, width, (line, across) -> {
            wraps[0]++;
            return List.of(line.getVisualOrderText(), FormattedCharSequence.EMPTY);
        });
        for (int i = 0; i < 100; i++) h.assertTrue(frame.apply(420).size() == 400, "Rows are missing");
        h.assertTrue(wraps[0] == 200, "A hundred frames wrapped " + wraps[0] + " lines");
        history.removeFirst();
        history.add(Component.literal("Новая"));
        h.assertTrue(frame.apply(420).get(398) == history.getLast().getVisualOrderText() && wraps[0] == 400, "The new line is not shown, wrapped " + wraps[0]);
        frame.apply(300);
        h.assertTrue(wraps[0] == 600, "Another width kept the old rows");
        h.succeed();
    }

    /**
     * Ore hanging over a deep gap: no stand can walk to its drop. One tick of that order must not walk the whole reachable region
     * for every stand again (and again while a bridge is laid): the answer is remembered and one failed walk covers its component.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void anOreBehindAGapDoesNotWalkToItsDropEveryTick(GameTestHelper h) {
        ground(h);
        for (int x = 17; x <= 21; x++) for (int z = 12; z <= 18; z++) for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        h.setBlock(new BlockPos(19, 6, 14), Blocks.COAL_ORE);
        CompanionEntity c = spawn(h);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        long[] lastWalk = {0}, maxWalk = {0}, totalWalk = {0}, lastCalls = {0};
        int[] ticks = {0};
        h.runAfterDelay(3, () -> h.assertTrue(c.startWork("mine_ore", "minecraft:coal_ore", 1).success(), "Ore order not accepted: " + c.getLastTaskResult()));
        h.onEachTick(() -> {
            if (h.getTick() <= 3) { lastWalk[0] = CompanionMiningNavigation.walkCells; lastCalls[0] = CompanionMiningNavigation.dropCalls; return; }
            long walked = CompanionMiningNavigation.walkCells - lastWalk[0];
            maxWalk[0] = Math.max(maxWalk[0], walked); totalWalk[0] += walked; lastWalk[0] = CompanionMiningNavigation.walkCells;
            ticks[0]++;
            if (ticks[0] < 60) return;
            long calls = CompanionMiningNavigation.dropCalls - lastCalls[0];
            AICompanionMod.LOGGER.info("ore-gap tick cost: max walk {} cells, total {} in {} ticks, dropTaken calls {}",
                    maxWalk[0], totalWalk[0], ticks[0], calls);
            h.assertTrue(maxWalk[0] <= 4000, "One tick of an ore behind a gap walked " + maxWalk[0] + " cells");
            h.succeed();
        });
    }

    /**
     * The same measure on a platform wider than fifty blocks, where the 24-block boundary of a walk is reached: the failed drop
     * walk is still remembered as dead and one tick does not walk the open ground again for every stand.
     */
    @GameTest(template = "way_high", timeoutTicks = 300)
    public static void anOreBehindAGapOnAWidePlatformDoesNotWalkItsDropEveryTick(GameTestHelper h) {
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) for (int y = 0; y <= 10; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y < GROUND ? Blocks.DIRT : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.AIR);
        for (int x = 17; x <= 21; x++) for (int z = 12; z <= 18; z++) for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        h.setBlock(new BlockPos(19, 6, 14), Blocks.COAL_ORE);
        CompanionEntity c = spawn(h);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        long[] lastWalk = {0}, maxWalk = {0}, totalWalk = {0};
        int[] ticks = {0};
        h.runAfterDelay(3, () -> h.assertTrue(c.startWork("mine_ore", "minecraft:coal_ore", 1).success(), "Ore order not accepted: " + c.getLastTaskResult()));
        h.onEachTick(() -> {
            if (h.getTick() <= 3) { lastWalk[0] = CompanionMiningNavigation.walkCells; return; }
            long walked = CompanionMiningNavigation.walkCells - lastWalk[0];
            maxWalk[0] = Math.max(maxWalk[0], walked); totalWalk[0] += walked; lastWalk[0] = CompanionMiningNavigation.walkCells;
            ticks[0]++;
            if (ticks[0] < 60) return;
            AICompanionMod.LOGGER.info("ore-gap wide tick cost: max walk {} cells, total {} in {} ticks", maxWalk[0], totalWalk[0], ticks[0]);
            h.assertTrue(maxWalk[0] <= 4000, "One tick of an ore behind a gap on a wide platform walked " + maxWalk[0] + " cells");
            h.succeed();
        });
    }

    /** The facts of a diamond goal look for coal no farther than the player's eyes, not over the whole sixty-four block setting. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 100)
    public static void theDiamondGoalFactsLookForCoalOnlyInSight(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        h.setBlock(new BlockPos(22, 2, 64), Blocks.COAL_ORE);
        h.runAfterDelay(2, () -> {
            long before = CompanionOre.sectionsRead, scanned = CompanionOre.sectionsScanned, start = System.nanoTime();
            boolean seen = CompanionFacts.of(c).coalInSight();
            long took = System.nanoTime() - start, read = CompanionOre.sectionsRead - before, checked = CompanionOre.sectionsScanned - scanned;
            AICompanionMod.LOGGER.info("coal-in-sight look: {} sections checked, {} read, {} us, seen {}", checked, read, took / 1_000, seen);
            h.assertTrue(seen, "Coal two blocks off was not seen");
            h.assertTrue(checked <= 80, "A look for coal checked " + checked + " sections in one tick");
            h.succeed();
        });
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 20; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y < GROUND ? Blocks.DIRT : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.AIR);
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 14, GROUND + 1, 14);
        c.setFollowing(false);
        c.setSearchRadius(16);
        return c;
    }

    /** Thirty-six oaks of these heights, each as the game grows it: two wide layers of leaves round the top of the trunk and two narrow ones. */
    private static CompanionEntity inAForest(GameTestHelper h, int... heights) {
        ground(h);
        var leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
        int tree = 0;
        for (int x = 2; x < 30; x += 5) for (int z = 2; z < 30; z += 5) {
            int height = heights[tree++ % heights.length];
            for (int layer = 0; layer < 4; layer++) {
                int wide = layer < 2 ? 2 : 1;
                for (int dx = -wide; dx <= wide; dx++) for (int dz = -wide; dz <= wide; dz++) h.setBlock(new BlockPos(x + dx, GROUND + height - 2 + layer, z + dz), leaf);
            }
            for (int up = 1; up <= height; up++) h.setBlock(new BlockPos(x, GROUND + up, z), Blocks.OAK_LOG);
        }
        return spawn(h);
    }
}
