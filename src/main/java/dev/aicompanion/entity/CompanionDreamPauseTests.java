package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamPauseTests {
    private static final DreamProject ROOM = DreamProject.LIBRARY;

    private record Site(ServerPlayer player, CompanionEntity oleg, BlockPos base) {
        BlockPos shelf(int index) { return base.offset(DreamWorkshop.plan(ROOM).pieces().get(index).offset()); }
        int shelves() { return oleg.countItem(Items.CHISELED_BOOKSHELF); }
        void resume(GameTestHelper h) {
            var result = CompanionEvents.executeAction(player, "autonomy", "on", 1);
            h.assertTrue(result.success() && oleg.autonomy().staysAtWork(), "Failed to resume work: " + result.message());
        }
    }

    private static Site ready(GameTestHelper h, int seconds) {
        return ready(h, seconds, true);
    }

    private static Site ready(GameTestHelper h, int seconds, boolean saved) {
        for (var p : BlockPos.betweenClosed(5, 3, 5, 23, 12, 23))
            h.setBlock(p, p.getY() == 3 ? Blocks.DIRT : Blocks.AIR);
        var player = h.makeMockServerPlayerInLevel();
        var base = h.absolutePos(new BlockPos(14, 4, 14));
        player.teleportTo(base.getX() + 2.5, base.getY(), base.getZ() + 4.5);
        var oleg = CompanionEvents.getOwnedCompanion(player);
        if (oleg == null) {
            oleg = h.spawn(AICompanionMod.COMPANION.get(), 14, 4, 14);
            oleg.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        }
        oleg.moveTo(base.getX() + .5, base.getY(), base.getZ() + .5);
        oleg.clearContent();
        oleg.setItem(0, new ItemStack(Items.OAK_LOG));
        oleg.setItem(1, new ItemStack(Items.OAK_PLANKS, 46));
        oleg.setItem(2, new ItemStack(Items.CHISELED_BOOKSHELF, 12));
        Dreams.configure(player, true, seconds);
        if (saved) DreamWorkshop.begin(player, ROOM, base);
        var site = new Site(player, oleg, base);
        site.resume(h);
        return site;
    }

    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void pauseAndStopLeaveTheProjectAndBagIntact(GameTestHelper h) {
        var site = ready(h, 45);
        var player = site.player();
        var autonomy = site.oleg().autonomy();
        Dreams.configure(player, false);
        h.startSequence().thenExecuteAfter(45, () -> {
            h.assertTrue(!autonomy.buildingDream() && site.shelves() == 12, "Started a disabled dream");
            Dreams.configure(player, true);
            h.assertTrue(Dreams.interval(player) == 900, "Lost custom interval");
        }).thenWaitUntil(() -> h.assertTrue(site.shelves() == 11, "Did not place the first shelf"))
                .thenExecute(() -> {
                    h.assertTrue(autonomy.buildingDream(), "No active construction shift");
                    Dreams.configure(player, false);
                }).thenExecuteAfter(45, () -> {
                    h.assertTrue(!autonomy.buildingDream() && site.shelves() == 11, "Kept building while disabled");
                    Dreams.configure(player, true);
                }).thenWaitUntil(() -> h.assertTrue(site.shelves() == 10, "Did not resume after enabling dreams"))
                .thenExecute(() -> {
                    CompanionEvents.executeAction(player, "stop", "", 1);
                    h.assertTrue(autonomy.halted(), "Stop did not hold the companion");
                }).thenExecuteAfter(45, () -> {
                    h.assertTrue(!autonomy.buildingDream() && site.shelves() == 10, "Spent supplies after stop");
                    h.assertTrue(site.base().equals(DreamWorkshop.base(player, ROOM)), "Abandoned the site");
                    site.resume(h);
                }).thenWaitUntil(() -> h.assertTrue(site.shelves() == 9, "Did not resume after stop"))
                .thenExecute(() -> {
                    h.assertTrue(!DreamWorkshop.finish(player, ROOM), "Finished after only three shelves");
                    for (int i = 0; i < 3; i++)
                        h.assertTrue(h.getLevel().getBlockState(site.shelf(i)).is(Blocks.CHISELED_BOOKSHELF), "Missing shelf " + i);
                    autonomy.setEnabled(false);
                }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void thePlayerCanStepAwayFromTheNextShelf(GameTestHelper h) {
        var site = ready(h, 10);
        var pos = site.shelf(0);
        site.player().teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                Dreams.answer(site.player(), Dreams.QUESTION).contains("Отойди"), "Did not notice the player"))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().isEmptyBlock(pos) && site.shelves() == 12, "Built through the player");
                    site.player().teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + 5.5);
                }).thenWaitUntil(() -> h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.CHISELED_BOOKSHELF),
                        "Did not place the shelf after the player moved"))
                .thenExecute(() -> site.oleg().autonomy().setEnabled(false)).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anObstacleDelaysTheNextAttemptTenSeconds(GameTestHelper h) {
        retryAfter(h, 10);
    }

    @GameTest(template = "tall_tree", batch = "dream_long_pause", timeoutTicks = 12400)
    public static void anObstacleDelaysTheNextAttemptTenMinutes(GameTestHelper h) {
        retryAfter(h, 600);
    }

    @GameTest(template = "tall_tree", batch = "dream_no_trees", timeoutTicks = 1600)
    public static void failedDreamLoggingLeavesTimeToMine(GameTestHelper h) {
        var site = ready(h, 60, false);
        var oleg = site.oleg();
        oleg.clearContent();
        oleg.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        oleg.setSearchRadius(12);
        for (var p : BlockPos.betweenClosed(5, 2, 5, 23, 3, 23)) h.setBlock(p, Blocks.STONE);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(oleg.autonomy().buildingDream(), "Skipped the dream"))
                .thenWaitUntil(() -> h.assertTrue(oleg.countItem(Items.COBBLESTONE) > 0, "No stone during the wood shortage"))
                .thenExecute(() -> {
                    h.assertTrue(DreamWorkshop.base(site.player(), ROOM) == null, "Reserved an unsupplied room");
                    oleg.autonomy().setEnabled(false);
                }).thenSucceed();
    }

    private static ChestBlockEntity fillBagNearChest(GameTestHelper h, CompanionEntity oleg) {
        var pos = new BlockPos(14, 4, 19);
        h.setBlock(pos, Blocks.CHEST);
        oleg.rememberPlaced(h.absolutePos(pos));
        for (int i = 3; i < oleg.getContainerSize(); i++) oleg.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        return (ChestBlockEntity) h.getBlockEntity(pos);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void storeOnlySurplusWhileTheRoomIsBlocked(GameTestHelper h) {
        var site = ready(h, 600);
        var chest = fillBagNearChest(h, site.oleg());
        h.getLevel().setBlockAndUpdate(site.shelf(0), Blocks.CHEST.defaultBlockState());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(chest.countItem(Items.COBBLESTONE) > 0, "No surplus delivery"))
                .thenWaitUntil(() -> h.assertTrue(!site.oleg().autonomy().running(), "Delivery did not finish"))
                .thenExecute(() -> {
                    h.assertTrue(site.shelves() == 12 && site.oleg().countItem(Items.OAK_PLANKS) == 46,
                            "Put away materials for the room");
                    site.oleg().autonomy().setEnabled(false);
                }).thenSucceed();
    }

    @GameTest(template = "large_search", batch = "dream_distant_gift", timeoutTicks = 600)
    public static void aDistantGiftDoesNotPreventStorage(GameTestHelper h) {
        var site = ready(h, 10);
        var player = site.player();
        var oleg = site.oleg();
        for (var piece : DreamWorkshop.plan(ROOM).pieces())
            h.getLevel().setBlockAndUpdate(site.base().offset(piece.offset()), piece.state());
        h.assertTrue(DreamWorkshop.finish(player, ROOM), "The room is not complete");
        var far = site.base().offset(40, 0, 0);
        h.getLevel().setBlockAndUpdate(far.below(), Blocks.DIRT.defaultBlockState());
        player.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        oleg.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
        var chest = fillBagNearChest(h, oleg);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(chest.countItem(Items.COBBLESTONE) > 0, "Did not store surplus"))
                .thenWaitUntil(() -> h.assertTrue(!oleg.autonomy().running(), "Delivery did not finish"))
                .thenExecute(() -> {
                    h.assertTrue(oleg.countItem(Items.OAK_PLANKS) == 1 && oleg.countItem(Items.OAK_LOG) == 1,
                            "Failed to reserve just the gift materials");
                    h.assertTrue(oleg.distanceToSqr(player) > 24 * 24 && Dreams.read(player).gift() == null,
                            "Tried to give the book across the field");
                    oleg.autonomy().setEnabled(false);
                }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 160)
    public static void aRepeatedOrderRetriesTheBlockedRoom(GameTestHelper h) {
        var site = ready(h, 600);
        var obstacle = site.shelf(0);
        h.getLevel().setBlockAndUpdate(obstacle, Blocks.CHEST.defaultBlockState());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                Dreams.answer(site.player(), Dreams.QUESTION).contains("препятствие"), "Did not notice the chest"))
                .thenExecute(() -> {
                    h.getLevel().removeBlock(obstacle, false);
                    site.resume(h);
                }).thenWaitUntil(() -> h.assertTrue(site.shelves() == 11, "The repeated order did not restart work"))
                .thenExecute(() -> site.oleg().autonomy().setEnabled(false)).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 160)
    public static void avoidAChestInsideTheRoom(GameTestHelper h) {
        avoidObstacle(h, 0);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 160)
    public static void avoidABlockedEntrance(GameTestHelper h) {
        avoidObstacle(h, 3);
    }

    private static void avoidObstacle(GameTestHelper h, int z) {
        var site = ready(h, 10, false);
        var first = site.base().offset(-4, 0, -4);
        var obstacle = first.offset(1, 0, z);
        h.getLevel().setBlockAndUpdate(obstacle, Blocks.CHEST.defaultBlockState());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(DreamWorkshop.base(site.player(), ROOM) != null, "No site"))
                .thenExecute(() -> {
                    h.assertTrue(!first.equals(DreamWorkshop.base(site.player(), ROOM))
                            && h.getLevel().getBlockState(obstacle).is(Blocks.CHEST), "Chose the obstructed room");
                    site.oleg().autonomy().setEnabled(false);
                }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 350)
    public static void keepTheBenchOffTheFutureShelves(GameTestHelper h) {
        var site = ready(h, 10);
        var oleg = site.oleg();
        oleg.moveTo(site.base().getX() - 1.5, site.base().getY(), site.base().getZ() + .5);
        oleg.clearContent();
        oleg.setItem(0, new ItemStack(Items.OAK_LOG, 40));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(oleg.hasCraftingTableNearby(), "Missing workbench"))
                .thenWaitUntil(() -> h.assertTrue(h.getLevel().getBlockState(site.shelf(0)).is(Blocks.CHISELED_BOOKSHELF),
                        "Workbench blocked the first shelf"))
                .thenExecute(() -> oleg.autonomy().setEnabled(false)).thenSucceed();
    }

    private static void retryAfter(GameTestHelper h, int seconds) {
        var site = ready(h, seconds);
        var level = h.getLevel();
        var obstacle = site.shelf(0);
        level.setBlockAndUpdate(obstacle, Blocks.CHEST.defaultBlockState());
        h.onEachTick(new Runnable() {
            long deadline = -1;
            public void run() {
                long now = level.getGameTime();
                if (deadline < 0) {
                    if (!Dreams.answer(site.player(), Dreams.QUESTION).contains("препятствие")) return;
                    h.assertTrue(level.getBlockState(obstacle).is(Blocks.CHEST) && site.shelves() == 12,
                            "Replaced the obstacle or paid for a failed placement");
                    level.removeBlock(obstacle, false);
                    deadline = now + seconds * 20L;
                } else if (now < deadline) {
                    h.assertTrue(site.shelves() == 12 && !site.oleg().autonomy().buildingDream(), "Retried before " + seconds + " seconds");
                } else if (site.shelves() == 11) {
                    h.assertTrue(now <= deadline + 30 && level.getBlockState(obstacle).is(Blocks.CHISELED_BOOKSHELF),
                            "Missed the first opportunity to resume after " + seconds + " seconds");
                    site.oleg().autonomy().setEnabled(false);
                    h.succeed();
                }
            }
        });
    }
}
