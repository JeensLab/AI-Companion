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
        DreamWorkshop.begin(player, ROOM, base);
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
