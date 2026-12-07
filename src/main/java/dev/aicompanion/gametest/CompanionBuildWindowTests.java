package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildPlans;
import dev.aicompanion.entity.CompanionBuildSummary;
import dev.aicompanion.entity.CompanionBuildSummary.Row;
import dev.aicompanion.entity.CompanionBuildSummary.Who;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionVillageBuildings;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The window of buildings and the short line he says: what the window shows is the server's structured summary (the same numbers the line is
 * made of), and the order its «Строить» starts is the order the phrase starts. The window itself is client code and has no test here.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildWindowTests {
    private static final String NAME = "пустынный дом", OTHER_NAME = "бревенчатый дом";
    private static final int GROUND = 1;

    private record Setup(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "empty")
    public static void theSummaryGroupsWhatTheBagCoversWhatHeGetsAndWhatThePlayerBrings(GameTestHelper h) {
        Setup s = setup(h);
        // A building that takes both things he gets himself and things only the player has (the catalogue holds one: the smithies, the temple).
        String name = null;
        CompanionBuildSummary.Summary empty = null;
        for (var building : CompanionVillageBuildings.all()) {
            var summary = CompanionBuildPlacement.summary(s.player, building.name());
            h.assertTrue(summary != null, "No summary for «" + building.name() + "»");
            h.assertTrue(summary.width() == building.width() && summary.depth() == building.depth() && summary.height() == building.height(), "Size of «" + building.name() + "»: " + summary);
            h.assertTrue(summary.rows().stream().allMatch(row -> row.have() == 0 && row.who() != Who.COVERED), "Something is covered by an empty bag in «" + building.name() + "»");
            if (name == null && summary.playerBrings() && summary.companionGets()) { name = building.name(); empty = summary; }
        }
        h.assertTrue(name != null, "No building of the catalogue takes both what he gets and what the player brings");
        Row gets = empty.rows().stream().filter(row -> row.who() == Who.COMPANION && row.have() == 0 && row.need() <= 64).findFirst().orElseThrow();
        Row brings = empty.rows().stream().filter(row -> row.who() == Who.PLAYER && row.need() <= 64).findFirst().orElseThrow();
        // Clear the test arena's low barrier ceiling over the selected template.
        for (int x = 18; x < 18 + empty.width(); x++) for (int z = 14; z < 14 + empty.depth(); z++)
            h.setBlock(new BlockPos(x, GROUND + 5, z), Blocks.AIR);
        var site = new CompanionBuildPlacement.Site(name, h.absolutePos(new BlockPos(18, GROUND, 14)), 0);
        var accepted = CompanionBuildPlacement.settle(s.player, name, site.rotation(), site.corner());
        h.assertTrue(accepted.why() == null, "Board site rejected: " + accepted.why());
        var board = CompanionBuildPlans.read(s.player, java.util.Set.of(site)).getFirst();
        h.assertTrue(board.rows().equals(empty.rows()), "Board assignments differ from the catalogue");
        // The bag holds all of one row, and part of another that only the player has.
        s.companion.setItem(0, new ItemStack(gets.item(), gets.need()));
        int part = Math.max(1, brings.need() / 2);
        s.companion.setItem(1, new ItemStack(brings.item(), part));
        var now = CompanionBuildPlacement.summary(s.player, name);
        var updated = CompanionBuildPlans.read(s.player, java.util.Set.of(site)).getFirst();
        h.assertTrue(updated.rows().equals(now.rows()), "Board assignments did not follow the bag");
        for (Row row : now.rows()) {
            if (row.item() == gets.item()) h.assertTrue(row.who() == Who.COVERED && row.need() == gets.need() && row.have() >= gets.need(), "The covered row: " + row);
            else if (row.item() == brings.item()) {
                h.assertTrue(row.need() == brings.need() && row.have() == part && (part >= brings.need() ? row.who() == Who.COVERED : row.who() == Who.PLAYER), "The part-covered row: " + row);
            } else h.assertTrue(row.need() == empty.rows().stream().filter(r -> r.item() == row.item()).findFirst().orElseThrow().need(), "The need of " + row.item() + " changed with the bag");
        }
        h.assertTrue(now.playerBrings() && now.companionGets() == now.rows().stream().anyMatch(r -> r.who() == Who.COMPANION), "The groups of the bag-filled summary: " + now);
        h.assertTrue(now.rows().stream().mapToInt(Row::need).sum() == empty.rows().stream().mapToInt(Row::need).sum(), "The total need depends on the bag");
        h.assertTrue(CompanionBuildPlacement.summary(s.player, "замок дракона") == null && CompanionBuildPlacement.summary(s.player, null) == null, "A summary for a building that is not in the catalogue");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theShortLineSaysWhoProvidesWhatIsMissing(GameTestHelper h) {
        Row covered = new Row(Items.OAK_PLANKS, 4, 9, Who.COVERED), himself = new Row(Items.COBBLESTONE, 4, 0, Who.COMPANION), given = new Row(Items.GLASS_PANE, 2, 0, Who.PLAYER);
        h.assertTrue("Храм саванны, 7 на 9. Часть материалов принесёшь ты — глянь список.".equals(summary(covered, himself, given).line()), summary(covered, himself, given).line());
        h.assertTrue("Храм саванны, 7 на 9. Часть материалов принесёшь ты — глянь список.".equals(summary(given).line()), summary(given).line());
        h.assertTrue("Храм саванны, 7 на 9. Всё добуду сам.".equals(summary(covered, himself).line()), summary(covered, himself).line());
        h.assertTrue("Храм саванны, 7 на 9. Материалы есть.".equals(summary(covered).line()), summary(covered).line());
        h.assertTrue("Храм саванны, 7 на 9. Материалы есть.".equals(summary().line()), "An empty list of rows");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 10)
    public static void hintsShowTheActualShortfallAndDestination(GameTestHelper h) {
        var stone = new Row(Items.COBBLESTONE, 52, 13, Who.COMPANION);
        var glass = new Row(Items.GLASS_PANE, 5, 3, Who.PLAYER);
        h.assertTrue(stone.hint("Олег", false).contains("Олег добудет ещё 39"), "Wrong shortage");
        h.assertTrue(glass.hint("Олег", true).contains("ещё 2 в сундук") && !glass.hint("Олег", false).contains("сундук"), "Wrong delivery");
        h.succeed();
    }

    private static CompanionBuildSummary.Summary summary(Row... rows) { return new CompanionBuildSummary.Summary("храм саванны", 7, 9, 7, List.of(rows)); }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void anOrderWithoutAPlaceSaysOneShortLineAndWaits(GameTestHelper h) {
        Setup s = setup(h);
        h.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        h.runAfterDelay(20, () -> {
            h.assertTrue(NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The order does not wait for a placement");
            String told = s.companion.getLastTaskResult();
            h.assertTrue(told.equals(CompanionBuildPlacement.summary(s.player, NAME).line()), "He did not say the summary's line: " + told);
            for (String gone : new String[]{"×", "блоков", "Сам добуду", "Принести придётся", "подтверд", "Выбери", "Enter", "минут"})
                h.assertTrue(!told.contains(gone), "The line still carries «" + gone + "»: " + told);
            h.assertTrue(told.length() < 120, "The line is not short: " + told);
            CompanionBuildPlacement.cancel(s.player);
            h.assertTrue(CompanionBuildPlacement.pendingName(s.player) == null && !s.companion.isGatheringTask(), "The cancel left an order");
            h.succeed();
        });
    }

    /**
     * Looking at a building is no order (Oleg, 12.11: a ghost opened only to look stopped the building under way, and every look was a
     * task «не выполнено»). With a building under way the player's Enter on a ghost of another one is checked on the server and touches
     * nothing: a bad place is refused with the reason, a good one asks the client for the order, which waits its turn in the queue with
     * the place in it and, when its turn comes, is set down there without asking again.
     */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aGhostOfAnotherBuildingLeavesTheWorkUnderWayAloneAndItsOrderCarriesThePlace(GameTestHelper h) {
        Setup s = setup(h);
        var link = link(h, s.companion);
        var first = link.submit(List.of(new dev.aicompanion.client.PlannedAction("build_house", 0, 1, NAME)), "gametest-window-first", () -> false);
        BlockPos corner = h.absolutePos(new BlockPos(18, GROUND, 14)), other = h.absolutePos(new BlockPos(4, GROUND, 4));
        // The arena's ceiling is lower than any building but the desert house: opened over the second site.
        for (int x = 2; x < 14; x++) for (int z = 2; z < 14; z++) h.setBlock(new BlockPos(x, GROUND + 5, z), Blocks.AIR);
        int[] stage = {0};
        var second = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        h.succeedWhen(() -> {
            if (stage[0] == 0) {
                h.assertTrue(NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The order does not wait for a placement");
                String refused = CompanionBuildPlacement.confirm(s.player, NAME, 0, corner);
                h.assertTrue(refused == null, "Confirmation refused: " + refused);
                stage[0] = 1;
            }
            if (stage[0] == 1) {
                var far = CompanionBuildPlacement.settle(s.player, OTHER_NAME, 0, other.offset(300, 0, 300));
                var turned = CompanionBuildPlacement.settle(s.player, OTHER_NAME, 7, other);
                var unknown = CompanionBuildPlacement.settle(s.player, "замок дракона", 0, other);
                h.assertTrue(far.why() != null && !far.order() && turned.why() != null && unknown.why() != null, "A bad place or building was accepted: " + far + turned + unknown);
                var good = CompanionBuildPlacement.settle(s.player, OTHER_NAME, 1, other);
                h.assertTrue(good.why() == null && good.order() && good.queued(), "The place was not accepted as an order to queue: " + good);
                h.assertTrue(s.companion.hasActiveWorkOrder() && !first.isDone() && CompanionBuildPlacement.pendingName(s.player) == null, "Looking at another building touched the work under way");
                second.set(link.submit(List.of(new dev.aicompanion.client.PlannedAction("build_house", 0, 1, new CompanionBuildPlacement.Site(OTHER_NAME, other, 1).item())), "gametest-window-second", () -> false));
                h.assertTrue(s.companion.hasActiveWorkOrder() && !first.isDone() && !second.get().isDone(), "The new order did not wait its turn");
                s.companion.stopGatheringForPlayer();
                stage[0] = 2;
            }
            h.assertTrue(first.isDone(), "The stopped work is still running");
            h.assertTrue(first.join().contains("Работа прервана") && !first.join().contains(CompanionBuildPlacement.DROPPED), "The stopped work ends with: " + first.join());
            // The second order's turn: it is under way at once, and no placement is asked for.
            // (In the bare arena there is nothing to build it of, so it may already have ended, having built what it could.)
            h.assertTrue(s.companion.hasActiveWorkOrder() && !second.get().isDone() || second.get().getNow("").contains("блоков «" + OTHER_NAME + "»"), "The order with the place is not under way: " + second.get().getNow("") + " / " + s.companion.getLastTaskResult());
            h.assertTrue(CompanionBuildPlacement.pendingName(s.player) == null, "The order with a place asked for the place again");
            link.close();
        });
    }

    /**
     * An order (the model's) that waits for its place and ends without one — given up, or another building's place set — was never begun:
     * its end is the plain «dropped» line, not «Работа прервана», and it is not kept among the tasks.
     */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void anOrderDroppedBeforeItsPlaceIsNotAmongTheTasks(GameTestHelper h) {
        Setup s = setup(h);
        var link = link(h, s.companion);
        var old = link.submit(List.of(new dev.aicompanion.client.PlannedAction("build_house", 0, 1, OTHER_NAME)), "gametest-window-old", () -> false);
        int[] stage = {0};
        var again = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        h.succeedWhen(() -> {
            if (stage[0] == 0) {
                h.assertTrue(OTHER_NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The order does not wait for a placement");
                h.assertTrue(link.tasks().size() == 1, "The waiting order is not the one task: " + link.tasks());
                var good = CompanionBuildPlacement.settle(s.player, NAME, 0, h.absolutePos(new BlockPos(18, GROUND, 14)));
                h.assertTrue(good.why() == null && good.order() && !good.queued(), "The other building's place was not accepted: " + good);
                stage[0] = 1;
            }
            if (stage[0] == 1) {
                h.assertTrue(old.isDone(), "The dropped order is still running");
                h.assertTrue(old.join().contains(CompanionBuildPlacement.DROPPED) && !old.join().contains("прервана"), "The dropped order ends with: " + old.join());
                h.assertTrue(link.tasks().isEmpty(), "The order that was never begun is among the tasks: " + link.tasks());
                again.set(link.submit(List.of(new dev.aicompanion.client.PlannedAction("build_house", 0, 1, OTHER_NAME)), "gametest-window-again", () -> false));
                stage[0] = 2;
            }
            if (stage[0] == 2) {
                h.assertTrue(OTHER_NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The order does not wait for a placement");
                CompanionBuildPlacement.cancel(s.player);
                stage[0] = 3;
            }
            h.assertTrue(again.get().isDone(), "The cancelled order is still running");
            h.assertTrue(again.get().join().contains(CompanionBuildPlacement.DROPPED) && link.tasks().isEmpty(), "The order given up is among the tasks: " + again.get().join() + " / " + link.tasks());
            link.close();
        });
    }

    @GameTest(template = "empty")
    public static void overlappingGhostsAreRefusedBeforeTheNextClientRefresh(GameTestHelper h) {
        Setup s = setup(h);
        var at = h.absolutePos(new BlockPos(18, GROUND, 14));
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 0, at).order(), "First site refused");
        var overlap = CompanionBuildPlacement.settle(s.player, NAME, 1, at.east());
        h.assertTrue(!overlap.order() && overlap.why() != null, "Two plans claim the same blocks");
        h.assertTrue(!CompanionBuildPlacement.settle(s.player, NAME, 0, at).order(), "Double submission queued twice");
        h.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Cannot request a site");
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 2, at).why() != null
                && NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "Overlap consumed a pending order");
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 2, at.east(5)).why() == null
                && CompanionBuildPlans.read(s.player, java.util.Set.of()).size() == 2, "Adjacent site refused");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cancellingABoardAlsoForgetsTheChatResumeTarget(GameTestHelper h) {
        Setup s = setup(h);
        var at = h.absolutePos(new BlockPos(18, GROUND, 14));
        var site = new CompanionBuildPlacement.Site(NAME, at, 0);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 0, at).order(), "Site refused");
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Cannot begin");
        h.assertTrue(CompanionBuildPlans.remove(s.player, site), "Cannot cancel");
        s.companion.readAdditionalSaveData(CompanionHouseTests.saved(s.companion));
        h.assertTrue(CompanionBuildPlans.takeInterrupted(s.companion) == null, "Cancelled site restarted on login");
        h.assertTrue(!s.companion.startWork("build_house", "resume", 1).success(), "Chat restored a cancelled order");
        h.assertTrue(!s.companion.startWork("build_house", site.item(), 1).success(), "Stale queued order restarted");
        h.assertTrue(!s.companion.hasActiveWorkOrder(), "A cancelled job is running");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cancellingWhileChoosingAnotherHouseDoesNotReviveTheOldSite(GameTestHelper h) {
        Setup s = setup(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(18, GROUND, 14)), 0);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 0, site.corner()).order(), "Site refused");
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Cannot begin");
        h.assertTrue(CompanionBuildPlans.pause(s.player, site), "Cannot pause");
        h.assertTrue(s.companion.startWork("build_house", OTHER_NAME, 1).success(), "Cannot request another house");
        h.assertTrue(CompanionBuildPlans.remove(s.player, site) && OTHER_NAME.equals(CompanionBuildPlacement.pendingName(s.player)),
                "Cancellation interrupted placement of a different site");
        CompanionBuildPlacement.cancel(s.player);
        h.assertTrue(!s.companion.startWork("build_house", "resume", 1).success(), "Restored a cancelled site from the previous order");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyTheActiveCopyCanResumeAndAPauseDuringLoginStillWins(GameTestHelper h) {
        Setup s = setup(h);
        var first = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(18, GROUND, 14)), 0);
        var second = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(4, GROUND, 4)), 1);
        for (var site : List.of(first, second))
            h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, site.rotation(), site.corner()).order(), "Site refused");
        var c = s.companion;
        h.assertTrue(CompanionEvents.executeAction(s.player, "goal_pickaxes", "", 1).success(), "Cannot start earlier goal");
        h.assertTrue(CompanionEvents.executeAction(s.player, "build_house", second.item(), 1).success(), "Cannot start second site");
        var active = CompanionHouseTests.saved(c);
        c.readAdditionalSaveData(active);
        h.assertTrue(c.goals().state() == dev.aicompanion.entity.CompanionGoals.State.PAUSED_PLAYER, "Earlier goal reclaimed the order");
        h.assertTrue(CompanionBuildPlans.pause(s.player, first) && second.item().equals(CompanionBuildPlans.takeInterrupted(c)),
                "Pausing the other board lost the active site");
        c.readAdditionalSaveData(active);
        h.assertTrue(CompanionBuildPlans.pause(s.player, second) && CompanionBuildPlans.takeInterrupted(c) == null,
                "Pause before login sync was ignored");
        active.remove("ActiveBuildSite");
        c.readAdditionalSaveData(active);
        h.assertTrue(CompanionBuildPlans.takeInterrupted(c) == null, "An unrelated active order revived a paused site");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void twoCopiesKeepTheirOwnSitesAfterAnInterruptionAndReload(GameTestHelper h) {
        Setup s = setup(h);
        var first = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(18, GROUND, 14)), 0);
        var second = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(4, GROUND, 4)), 1);
        for (var site : List.of(first, second)) {
            var result = CompanionBuildPlacement.settle(s.player, NAME, site.rotation(), site.corner());
            h.assertTrue(result.why() == null, "Site rejected: " + result.why());
        }
        h.assertTrue(s.companion.startWork("build_house", first.item(), 1).success(), "First site did not start");
        h.assertTrue(CompanionBuildPlans.pause(s.player, second) && first.equals(CompanionBuildPlacement.activeSite(s.player)),
                "Pausing the other board interrupted this build");
        long pausedId = s.companion.activeWorkId();
        h.assertTrue(CompanionBuildPlans.pause(s.player, first) && CompanionBuildPlacement.activeSite(s.player) == null,
                "The active board did not pause its build");
        var paused = s.companion.workResult(pausedId);
        h.assertTrue(paused != null && !paused.success() && paused.message().contains("Стройка на паузе."),
                "The board must also pause an order issued in chat: " + paused);
        var data = CompanionHouseTests.saved(s.companion);
        s.companion.readAdditionalSaveData(data);
        h.assertTrue(CompanionBuildPlans.takeInterrupted(s.companion) == null, "Manual pause lost on login");
        var restored = CompanionBuildPlans.read(s.player, java.util.Set.of());
        h.assertTrue(restored.size() == 2 && restored.stream().allMatch(b -> !b.active() && b.preview() != null && !b.rows().isEmpty()),
                "The paused or queued site was lost on reload");
        h.assertTrue(s.companion.startWork("build_house", second.item(), 1).success()
                && second.equals(CompanionBuildPlacement.activeSite(s.player)), "Another copy resumed at the first site");
        h.assertTrue(CompanionBuildPlans.remove(s.player, second) && CompanionBuildPlacement.activeSite(s.player) == null,
                "Cancelling the active board did not stop the build");
        s.companion.readAdditionalSaveData(CompanionHouseTests.saved(s.companion));
        var kept = CompanionBuildPlans.read(s.player, java.util.Set.of(first));
        h.assertTrue(kept.size() == 1 && first.equals(kept.getFirst().site()) && kept.getFirst().preview() == null,
                "Cancellation or reload changed the wrong site");
        h.assertTrue(s.companion.startWork("build_house", first.item(), 1).success()
                && first.equals(CompanionBuildPlacement.activeSite(s.player)), "Could not resume the saved site");
        h.assertTrue(!CompanionBuildPlans.pause(s.player, second) && first.equals(CompanionBuildPlacement.activeSite(s.player)),
                "An obsolete board changed the resumed build");
        s.companion.stopGatheringForPlayer();
        h.assertTrue(CompanionBuildPlans.remove(s.player, first), "Cannot remove paused site");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 4200)
    public static void anActivePlankHouseAlsoContinuesAtItsOriginalBase(GameTestHelper h) {
        var c = CompanionHouseTests.setup(h);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        CompanionHouseTests.start(h, c);
        BlockPos[] base = {null};
        h.onEachTick(() -> {
            if (base[0] == null) {
                var tag = CompanionHouseTests.saved(c);
                if (tag.getCompound("SmallHouse").getLongArray("Placed").length == 0) return;
                base[0] = CompanionHouseTests.base(c);
                c.readAdditionalSaveData(tag);
                var order = CompanionBuildPlans.takeInterrupted(c);
                h.assertTrue("resume дом".equals(order) && c.startWork("build_house", order, 1).success(), "No restart");
            }
            if (c.hasActiveWorkOrder()) return;
            h.assertTrue(c.didLastTaskSucceed() && base[0].equals(CompanionHouseTests.base(c)), c.getLastTaskResult());
            CompanionHouseTests.complete(h, c, "oak");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void rememberingTheFinishedHouseDoesNotRepairIt(GameTestHelper h) {
        var c = CompanionHouseTests.setup(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        CompanionHouseTests.start(h, c);
        boolean[] broken = {false};
        h.onEachTick(() -> {
            if (broken[0] || c.isGatheringTask() || !c.didLastTaskSucceed()) return;
            CompanionHouseTests.complete(h, c, "oak");
            broken[0] = true;
            var wall = CompanionHouseTests.base(c).offset(1, 1, 4);
            player.teleportTo(wall.getX() + .5, wall.getY(), wall.getZ() + 1.5);
            for (int i = 0; i < 2; i++) h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home refused");
            h.assertTrue(player.gameMode.destroyBlock(wall), "Cannot break wall");
            c.setItem(1, new ItemStack(Items.OAK_PLANKS, 16));
            h.runAfterDelay(500, () -> {
                h.assertTrue(h.getLevel().isEmptyBlock(wall) && !c.hasActiveWorkOrder(), "He undid the player's demolition");
                CompanionHouseTests.start(h, c);
                h.runAfterDelay(450, () -> {
                    h.assertTrue(h.getLevel().getBlockState(wall).is(Blocks.OAK_PLANKS) && c.didLastTaskSucceed(), "Explicit repair failed");
                    h.succeed();
                });
            });
        });
    }

    // At night he also has a spare torch. It must never end up in a cell he has to clear on resume.
    @GameTest(template = "tall_tree", batch = "house_night", timeoutTicks = 9500)
    public static void takingDownAPlacedWallPausesOnlyItsOwnSite(GameTestHelper h) {
        Setup s = setup(h);
        var first = new CompanionBuildPlacement.Site(OTHER_NAME, h.absolutePos(new BlockPos(17, GROUND, 14)), 0);
        var second = new CompanionBuildPlacement.Site(OTHER_NAME, h.absolutePos(new BlockPos(4, GROUND, 4)), 1);
        for (var site : List.of(first, second)) {
            var result = CompanionBuildPlacement.settle(s.player, site.name(), site.rotation(), site.corner());
            h.assertTrue(result.why() == null, "Site refused: " + result.why());
        }
        var c = s.companion;
        int slot = 0;
        for (var row : CompanionBuildPlacement.summary(s.player, OTHER_NAME).rows()) {
            for (int left = row.need() + 1; left > 0; left -= row.item().getDefaultMaxStackSize())
                c.setItem(slot++, new ItemStack(row.item(), Math.min(left, row.item().getDefaultMaxStackSize())));
        }
        c.setItem(slot, new ItemStack(Items.DIRT, 32));
        var preview = CompanionBuildPlacement.preview(h.getLevel(), OTHER_NAME, 0);
        var wall = first.corner().offset(preview.blocks().stream().filter(b -> b.rel().getY() >= 1 && b.state().is(Blocks.COBBLESTONE)).findFirst().orElseThrow().rel());
        var hidden = new java.util.HashSet<BlockPos>();
        var relative = wall.subtract(first.corner());
        h.assertTrue(c.startWork("build_house", first.item(), 1).success(), "Cannot start first site");
        long[] broken = {-1};
        h.onEachTick(() -> {
            if (broken[0] < 0 && h.getLevel().getBlockState(wall).is(Blocks.COBBLESTONE)) {
                preview.refreshHidden(h.getLevel(), first.corner(), java.util.Set.of(), hidden);
                h.assertTrue(hidden.contains(relative), "His real wall still has a ghost");
                h.assertTrue(!preview.refreshHidden(h.getLevel(), first.corner(), java.util.Set.of(), hidden), "Unchanged wall rebaked");
                h.assertTrue(s.player.gameMode.destroyBlock(wall), "Cannot remove wall");
                h.assertTrue(preview.refreshHidden(h.getLevel(), first.corner(), java.util.Set.of(), hidden)
                        && !hidden.contains(relative), "The missing wall did not regain its ghost");
                broken[0] = h.getTick();
            }
            if (broken[0] < 0) return;
            if (h.getTick() == broken[0] + 40) {
                var boards = CompanionBuildPlans.read(s.player, java.util.Set.of());
                h.assertTrue(!c.hasActiveWorkOrder() && h.getLevel().isEmptyBlock(wall) && boards.size() == 2
                        && boards.stream().noneMatch(CompanionBuildPlans.Board::active), "Build did not pause or another plan was lost");
                h.assertTrue(c.startWork("build_house", first.item(), 1).success(), "Board resume refused");
            }
            if (h.getTick() <= broken[0] + 40 || c.hasActiveWorkOrder()) return;
            var boards = CompanionBuildPlans.read(s.player, java.util.Set.of());
            h.assertTrue(c.didLastTaskSucceed() && h.getLevel().getBlockState(wall).is(Blocks.COBBLESTONE)
                    && boards.size() == 1 && boards.getFirst().site().equals(second), c.getLastTaskResult());
            h.assertTrue(s.player.gameMode.destroyBlock(wall), "Cannot remodel the finished house");
            c.readAdditionalSaveData(CompanionHouseTests.saved(c));
            var after = CompanionBuildPlans.read(s.player, java.util.Set.of());
            h.assertTrue(after.size() == 1 && after.getFirst().site().equals(second) && h.getLevel().isEmptyBlock(wall),
                    "Breaking a completed house revived its ghost after reload");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3500)
    public static void footbridgeSpansWaterWithoutFloodingTheBanks(GameTestHelper h) {
        Setup s = setup(h);
        var origin = new BlockPos(18, GROUND, 14);
        var site = new CompanionBuildPlacement.Site("мостик", h.absolutePos(origin), 0);
        // Test lava before flooding the channel. Adjacent water would solidify a lava source immediately.
        h.setBlock(origin.offset(1, 0, 3), Blocks.LAVA);
        h.assertTrue(h.getBlockState(origin.offset(1, 0, 3)).is(Blocks.LAVA)
                && CompanionBuildPlacement.settle(s.player, site.name(), 0, site.corner()).why() != null, "Bridge accepted over lava");
        for (int z = 2; z <= 4; z++) for (int x = -2; x <= 4; x++) h.setBlock(origin.offset(x, 0, z), Blocks.WATER);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, OTHER_NAME, 0, site.corner()).why() != null, "House accepted over water");
        var result = CompanionBuildPlacement.settle(s.player, site.name(), 0, site.corner());
        h.assertTrue(result.why() == null && result.order(), "Bridge refused: " + result.why());
        int slot = 0;
        for (var row : CompanionBuildPlacement.summary(s.player, site.name()).rows())
            s.companion.setItem(slot++, new ItemStack(row.item(), row.need()));
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Cannot start bridge");
        h.onEachTick(() -> {
            if (s.companion.hasActiveWorkOrder()) return;
            h.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            for (int z = 2; z <= 4; z++) for (int x = 0; x < 3; x++) {
                h.assertTrue(h.getBlockState(origin.offset(x, 0, z)).is(Blocks.WATER), "Stream filled in");
                h.assertTrue(h.getBlockState(origin.offset(x, 1, z)).is(Blocks.OAK_PLANKS), "Deck missing");
            }
            h.assertTrue(CompanionBuildPlans.read(s.player, java.util.Set.of()).isEmpty(), "Bridge still pending");
            h.succeed();
        });
    }

    /** A queue of its own: CompanionMultitaskSupport.link closes every other test's link, and these two tests run side by side. */
    private static dev.aicompanion.client.CompanionParkLink link(GameTestHelper h, CompanionEntity companion) {
        var link = new dev.aicompanion.client.CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        return link;
    }

    private static Setup setup(GameTestHelper helper) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            if (helper.getBlockState(new BlockPos(x, GROUND, z)).isAir()) helper.setBlock(new BlockPos(x, GROUND, z), Blocks.RED_SAND);
        }
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 16, GROUND + 1, 16);
        companion.setItem(companion.getContainerSize() - 2, new ItemStack(Items.IRON_SHOVEL));
        var player = helper.makeMockServerPlayerInLevel(); player.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5);
        companion.setOwnerId(player.getUUID()); player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player); companion.setSearchRadius(16);
        CompanionBuildPlacement.clientReady(player);
        return new Setup(companion, player);
    }
}
