package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.gametest.CompanionFixtureCleanup;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/** One confirmed order per house. The companion walks, takes ordinary stacks and builds on an empty lot. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHomeSeriesTests {
    private static final String BATCH = "home_series";
    // Open cells of an almost-complete chalet, including the holes around both cross-gables and the ridge.
    private static final Set<BlockPos> OPEN_RIDGE = Set.of(
            new BlockPos(6, 12, 4), new BlockPos(6, 12, 5), new BlockPos(7, 12, 4), new BlockPos(7, 12, 5),
            new BlockPos(15, 16, 13), new BlockPos(16, 17, 13), new BlockPos(16, 17, 20),
            new BlockPos(17, 17, 9), new BlockPos(17, 17, 21), new BlockPos(19, 16, 5),
            new BlockPos(19, 16, 13), new BlockPos(20, 16, 4), new BlockPos(20, 16, 5),
            new BlockPos(20, 16, 6), new BlockPos(20, 16, 13), new BlockPos(24, 14, 5),
            new BlockPos(27, 12, 4), new BlockPos(28, 12, 4), new BlockPos(28, 12, 5));

    @BeforeBatch(batch = BATCH)
    public static void sprint(ServerLevel level) { level.getServer().tickRateManager().requestGameToSprint(200000); }

    @AfterBatch(batch = BATCH)
    public static void stop(ServerLevel level) {
        level.getServer().tickRateManager().stopSprinting();
        CompanionFixtureCleanup.afterAtomicTests(level);
    }

    @GameTest(template = "house_lot", batch = BATCH, timeoutTicks = 24000)
    public static void buildsHomeLevel1(GameTestHelper h) { build(h, 1); }

    @GameTest(template = "house_lot", batch = BATCH, timeoutTicks = 18000)
    public static void buildsHomeLevel2(GameTestHelper h) { build(h, 2); }

    @GameTest(template = "house_lot", batch = BATCH, timeoutTicks = 22000)
    public static void buildsHomeLevel3(GameTestHelper h) { build(h, 3); }

    @GameTest(template = "house_lot", batch = BATCH, timeoutTicks = 90000)
    public static void buildsHomeLevel4(GameTestHelper h) { build(h, 4); }

    @GameTest(template = "house_lot", batch = BATCH, timeoutTicks = 180000)
    public static void buildsHomeLevel5(GameTestHelper h) { build(h, 5); }

    @GameTest(template = "house_lot", batch = BATCH, timeoutTicks = 180000)
    public static void buildsGrandOnSoil(GameTestHelper h) { build(h, 5, false); }

    @GameTest(template = "house_lot", batch = BATCH, timeoutTicks = 48000)
    public static void finishesInterruptedRidgeWithoutAColumnForEveryTile(GameTestHelper h) {
        build(h, 5, true, OPEN_RIDGE);
    }

    private static void build(GameTestHelper h, int tier) { build(h, tier, tier >= 4); }

    private static void build(GameTestHelper h, int tier, boolean raised) { build(h, tier, raised, Set.of()); }

    private static void build(GameTestHelper h, int tier, boolean raised, Set<BlockPos> gaps) {
        var home = CompanionVillageBuildings.HOMES.get(tier - 1);
        var corner = new BlockPos(9, raised ? 2 : 1, 10);
        var site = new CompanionBuildPlacement.Site(home.name(), h.absolutePos(corner), 0);
        int yard = gaps.isEmpty() ? 2 : 1;
        for (int x = 1; x < 53; x++) for (int z = 1; z < 47; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean foundation = x >= corner.getX() && x < corner.getX() + home.width()
                    && z >= corner.getZ() && z < corner.getZ() + home.depth();
            if (yard == 2 || foundation) h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
        }
        int center = corner.getX() + home.width() / 2;
        var c = h.spawn(AICompanionMod.COMPANION.get(), center, yard, 7);
        var player = h.makeMockServerPlayerInLevel();
        var view = h.absolutePos(new BlockPos(center - 4, yard, 6));
        player.teleportTo(view.getX() + .5, view.getY(), view.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setFollowing(false);
        c.setSearchRadius(64);
        CompanionBuildPlacement.clientReady(player);
        CompanionBuildPlans.siteChests(c, true, 32);
        c.setItem(0, new ItemStack(Items.DIAMOND_SHOVEL));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        var preview = CompanionBuildPlacement.preview(h.getLevel(), home.name(), 0);
        var remaining = new java.util.HashMap<net.minecraft.world.item.Item, Integer>();
        for (var cell : preview.blocks())
            if (gaps.contains(cell.rel())) remaining.merge(cell.state().getBlock().asItem(), 1, Integer::sum);
        h.assertTrue(remaining.values().stream().mapToInt(Integer::intValue).sum() == gaps.size(), "A ridge fixture cell is missing");
        var stock = new ArrayList<Container>();
        int slot = 0;
        for (var row : CompanionBuildPlacement.summary(player, home.name()).rows()) {
            int left = gaps.isEmpty() ? row.need() : remaining.getOrDefault(row.item(), 0);
            while (left > 0) {
                if (slot % 27 == 0) {
                    var pos = new BlockPos(center - 5 + stock.size() * 2, yard, 4);
                    h.setBlock(pos, Blocks.CHEST);
                    stock.add((Container) h.getLevel().getBlockEntity(h.absolutePos(pos)));
                }
                var stack = new ItemStack(row.item());
                stack.setCount(Math.min(left, stack.getMaxStackSize()));
                left -= stack.getCount();
                stock.getLast().setItem(slot++ % 27, stack);
            }
        }
        if (raised) {
            var plan = new CompanionFoundation.Plan(site.corner().below(), home.width(), home.depth(), CompanionFoundation.Material.DIRT);
            var order = CompanionBuildPlacement.startFoundation(player, plan, site);
            h.assertTrue(order.workId() != 0, "Foundation refused: " + order.refusal());
        }
        var result = new AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>>();
        var columns = new java.util.concurrent.atomic.AtomicInteger();
        var standing = new java.util.concurrent.atomic.AtomicBoolean();
        h.runAfterDelay(5, () -> {
            if (raised) h.assertTrue(c.didLastTaskSucceed() && !c.hasActiveWorkOrder(), c.getLastTaskResult());
            var setup = CompanionBuildPlacement.settle(player, site.name(), 0, site.corner());
            h.assertTrue(setup.why() == null, home.name() + " refused: " + setup.why());
            if (!gaps.isEmpty()) {
                for (var block : preview.blocks())
                    if (!gaps.contains(block.rel()))
                        h.getLevel().setBlock(site.corner().offset(block.rel()), block.state(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                restoreRoofCheckpoint(h, c, site, home, gaps);
            }
            var port = new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), player.getUUID(), "home-series", () -> false);
            result.set(CompanionPlanRunner.run(List.of(new PlannedAction("build_house", 0, 1, site.item())), port));
        });
        h.onEachTick(() -> {
            boolean onColumn = c.work.templateHouse.scaffold.hasBlocks();
            if (onColumn && !standing.getAndSet(true)) columns.incrementAndGet();
            if (!onColumn) standing.set(false);
            var order = result.get();
            if (order == null || !order.isDone()) return;
            var outcome = order.join();
            h.assertTrue(!outcome.cancelled() && c.didLastTaskSucceed(), home.name() + " " + outcome.report());
            h.assertTrue(!c.work.templateHouse.scaffold.hasBlocks(), "Left temporary scaffolding behind");
            if (!gaps.isEmpty())
                h.assertTrue(columns.get() <= 1, "Used " + columns.get() + " columns for " + gaps.size() + " roof tiles");
            for (var b : preview.blocks()) {
                var actual = h.getLevel().getBlockState(site.corner().offset(b.rel()));
                h.assertTrue(actual.is(b.state().getBlock()), home.name() + " " + b.rel() + " expected " + b.state() + " got " + actual);
                if (actual.is(Blocks.CHEST))
                    h.assertTrue(actual.getValue(ChestBlock.TYPE) == b.state().getValue(ChestBlock.TYPE), "Broken chest at " + b.rel());
            }
            h.assertTrue(stock.stream().allMatch(Container::isEmpty), "Did not consume the supplied stock");
            h.assertTrue(CompanionBuildPlans.read(player, Set.of()).isEmpty(), "Site not released");
            h.succeed();
        });
    }

    private static void restoreRoofCheckpoint(GameTestHelper h, CompanionEntity c, CompanionBuildPlacement.Site site,
                                               CompanionVillageBuildings.Building home, Set<BlockPos> gaps) {
        var cells = CompanionTemplates.load(h.getLevel(), home, Rotation.NONE).cells();
        var placed = new BitSet();
        for (int i = 0; i < cells.size(); i++) if (!gaps.contains(cells.get(i).rel())) placed.set(i);
        var build = new CompoundTag();
        build.putString("Building", home.name());
        build.putString("Dimension", h.getLevel().dimension().location().toString());
        build.putLong("Base", site.corner().asLong());
        build.putInt("Total", cells.size());
        build.putLongArray("Placed", placed.toLongArray());
        build.put("Woods", new CompoundTag());
        var entity = new CompoundTag();
        entity.put(CompanionHouse.TEMPLATE_KEY, build);
        c.work.templateHouse.load(entity);
    }
}
