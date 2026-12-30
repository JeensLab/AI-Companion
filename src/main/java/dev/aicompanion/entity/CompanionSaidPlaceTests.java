package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** «Запомни это место» and «это наш дом» take the spot the player stood on when he said it, whatever runs meanwhile (ticket 191, bug 29). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSaidPlaceTests {
    private static PlannedAction remember(String name) { return new PlannedAction("remember_place", 0, 1, name); }

    /** Said alone while he digs: saved at once at the asked point and in its dimension, and the digging goes on. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aPlaceSaidDuringWorkIsSavedAtOnceWhereSaid(GameTestHelper h) {
        CompanionEntity c = floor(h);
        ServerPlayer player = owner(h, c);
        CompanionParkLink link = link(h, c);
        for (int x = 20; x < 28; x++) for (int z = 12; z < 20; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
        c.setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
        link.submit(List.of(new PlannedAction("gather_dirt", 0, 48)), "gametest-said-work", () -> false);
        BlockPos said = player.blockPosition();
        CompanionAskedPoint here = CompanionAskedPoint.of(h.getLevel().dimension(), player.position());
        CompanionAskedPoint nether = CompanionAskedPoint.of(Level.NETHER, player.position());
        long[] work = {0};
        String[] trace = {null};
        List<CompletableFuture<String>> reports = new java.util.ArrayList<>();
        h.succeedWhen(() -> {
            if (reports.isEmpty()) {
                h.assertTrue(c.hasActiveWorkOrder(), "The work has not started");
                work[0] = c.activeWorkId();
                trace[0] = c.diagnosticTrace();
                player.teleportTo(player.getX() + 6, player.getY(), player.getZ());
                reports.add(link.submit(List.of(remember("дача")), "gametest-said-place", () -> false, here));
                reports.add(link.submit(List.of(remember("крепость")), "gametest-said-nether", () -> false, nether));
                reports.add(link.submit(List.of(new PlannedAction("set_home", 0, 1)), "gametest-said-home", () -> false, here));
            }
            h.assertTrue(reports.stream().allMatch(CompletableFuture::isDone), "Waits behind the work");
            h.assertTrue(c.hasActiveWorkOrder() && c.activeWorkId() == work[0], "The work was stopped: " + c.getLastTaskResult());
            h.assertTrue(java.util.Objects.equals(trace[0], c.diagnosticTrace()), "The work lost its journal trace: " + trace[0] + " -> " + c.diagnosticTrace());
            assertMarker(h, c, "дача", h.getLevel().dimension(), said);
            assertMarker(h, c, "крепость", Level.NETHER, said);
            var home = c.places.home();
            h.assertTrue(home != null && home.pos().equals(said), "Home: " + home + ", said at " + said);
            link.close();
        });
    }

    /**
     * A later step of a longer plan keeps the asked point through the line, an urgent order and «продолжай». After a walk to a
     * marker «this place» is where the player is when the walk is over.
     */
    @GameTest(template = "empty", timeoutTicks = 800)
    public static void aPlaceInALongerPlanKeepsTheAskedPoint(GameTestHelper h) {
        CompanionEntity c = floor(h);
        ServerPlayer player = owner(h, c);
        CompanionParkLink link = link(h, c);
        BlockPos said = player.blockPosition();
        Vec3 at = player.position();
        CompanionAskedPoint asked = CompanionAskedPoint.of(h.getLevel().dimension(), at);
        h.assertTrue(c.rememberPlace("колодец").success(), "SETUP: no marker to walk to");
        link.submit(List.of(new PlannedAction("wait", 4, 1)), "gametest-said-first", () -> false);
        link.submit(List.of(new PlannedAction("wait", 1, 1), remember("дача")), "gametest-said-later", () -> false, asked);
        h.runAfterDelay(8, () -> {
            link.markUrgent();
            link.cancelAll(false, false, true);
            link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-said-urgent", () -> false);
            player.teleportTo(at.x + 6, at.y, at.z);
        });
        List<CompletableFuture<String>> reports = new java.util.ArrayList<>();
        h.runAfterDelay(70, () -> {
            reports.add(link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "gametest-said-go-on", () -> false));
            reports.add(link.submit(List.of(new PlannedAction("go_to_place", 0, 1, "колодец"), remember("у колодца")), "gametest-said-walk", () -> false, asked));
        });
        h.succeedWhen(() -> {
            h.assertTrue(reports.size() == 2 && reports.stream().allMatch(CompletableFuture::isDone), "Not done yet");
            assertMarker(h, c, "дача", h.getLevel().dimension(), said);
            assertMarker(h, c, "у колодца", h.getLevel().dimension(), said.offset(6, 0, 0));
            link.close();
        });
    }

    /** The player follows him on a walk: «this place» is where the walk ends. */
    @GameTest(template = "empty", timeoutTicks = 800)
    public static void aPlaceAfterALedWalkIsWhereTheWalkEnds(GameTestHelper h) {
        CompanionEntity c = floor(h);
        ServerPlayer player = owner(h, c);
        CompanionParkLink link = link(h, c);
        BlockPos said = player.blockPosition();
        CompanionAskedPoint asked = CompanionAskedPoint.of(h.getLevel().dimension(), player.position());
        CompletableFuture<String> report = link.submit(List.of(new PlannedAction("walk_heading", 0, 6, "east"), remember("лагерь")), "gametest-said-led", () -> false, asked);
        h.succeedWhen(() -> {
            if (!report.isDone()) player.teleportTo(c.getX() - 2, c.getY(), c.getZ());
            h.assertTrue(report.isDone(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(!player.blockPosition().equals(said), "SETUP: the player did not move");
            assertMarker(h, c, "лагерь", h.getLevel().dimension(), player.blockPosition());
            link.close();
        });
    }

    /** Told to lead from the far end of the field: he comes to the player and leads him from there, not waits where he stands. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void leadsFromThePlayerNotFromWhereHeWas(GameTestHelper h) {
        CompanionEntity c = floor(h);
        ServerPlayer player = owner(h, c);
        BlockPos stands = h.absolutePos(new BlockPos(2, 1, 2)), far = h.absolutePos(new BlockPos(28, 1, 28));
        player.teleportTo(stands.getX() + .5, stands.getY(), stands.getZ() + .5);
        c.moveTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        CompanionParkLink link = link(h, c);
        CompletableFuture<String> report = link.submit(List.of(new PlannedAction("walk_heading", 0, 6, "east")), "gametest-led-from-afar", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(report.isDone(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(report.join().contains("Прошли 6 блоков на восток") && c.distanceTo(player) < 12, report.join() + ", ended " + c.distanceTo(player) + " from him");
            link.close();
        });
    }

    /** The walk is over when «стой» cuts the plan: the rest, resumed, still means the place where the player is, not where he asked. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aPlaceAfterAFinishedWalkIsNotStampedByStopAndResume(GameTestHelper h) {
        CompanionEntity c = floor(h);
        ServerPlayer player = owner(h, c);
        CompanionParkLink link = link(h, c);
        Vec3 at = player.position();
        BlockPos said = player.blockPosition();
        CompanionMarkers.get(h.getLevel().getServer()).addSaid(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition(), h.getLevel().getGameTime());
        link.submit(List.of(new PlannedAction("go_to_place", 0, 1, "колодец"), new PlannedAction("wait", 6, 1), remember("после")), "gametest-said-cut", () -> false,
                CompanionAskedPoint.of(h.getLevel().dimension(), at));
        h.runAfterDelay(60, () -> {
            link.markUrgent();
            link.cancelAll(false, false, true);
            link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-said-cut-urgent", () -> false);
            player.teleportTo(at.x + 6, at.y, at.z);
        });
        List<CompletableFuture<String>> reports = new java.util.ArrayList<>();
        h.runAfterDelay(120, () -> reports.add(link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "gametest-said-cut-go-on", () -> false)));
        h.succeedWhen(() -> {
            h.assertTrue(!reports.isEmpty() && reports.getFirst().isDone(), "«Продолжай» has not run yet");
            assertMarker(h, c, "после", h.getLevel().dimension(), said.offset(6, 0, 0));
            link.close();
        });
    }

    /** The player has gone through a portal while the model thought: both words are kept where they were said, and the home's answer says where. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void anOwnerInAnotherDimensionNamesTheSpotHeAskedAt(GameTestHelper h) {
        CompanionEntity c = floor(h);
        ServerPlayer player = owner(h, c);
        CompanionParkLink link = link(h, c);
        BlockPos said = player.blockPosition();
        CompanionAskedPoint asked = CompanionAskedPoint.of(h.getLevel().dimension(), player.position());
        player.teleportTo(h.getLevel().getServer().getLevel(Level.NETHER), 1000.5, 70, 1000.5, 0, 0);
        CompletableFuture<String> report = link.submit(List.of(remember("дача"), new PlannedAction("set_home", 0, 1)), "gametest-said-away", () -> false, asked);
        h.succeedWhen(() -> {
            h.assertTrue(report.isDone(), "Not answered");
            assertMarker(h, c, "дача", h.getLevel().dimension(), said);
            var home = c.places.home();
            h.assertTrue(home != null && home.pos().equals(said), "Home: " + home + ", said at " + said);
            h.assertTrue(report.join().contains("наш дом — " + said.toShortString()), "The home's answer: " + report.join());
            link.close();
        });
    }

    private static void assertMarker(GameTestHelper h, CompanionEntity c, String name, net.minecraft.resources.ResourceKey<Level> dimension, BlockPos pos) {
        var found = CompanionMarkers.get(h.getLevel().getServer()).matching(c.getOwnerId(), name);
        h.assertTrue(found.size() == 1 && found.getFirst().pos().equals(pos) && found.getFirst().dimension().equals(dimension),
                "Marker «" + name + "»: " + found + ", said at " + pos);
    }

    private static CompanionParkLink link(GameTestHelper h, CompanionEntity c) {
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        return link;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    private static CompanionEntity floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return c;
    }
}
