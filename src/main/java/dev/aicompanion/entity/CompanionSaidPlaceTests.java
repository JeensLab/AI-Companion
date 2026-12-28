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
        for (int x = 20; x < 28; x++) for (int z = 12; z < 20; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        c.setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
        link.submit(List.of(new PlannedAction("gather_dirt", 0, 48)), "gametest-said-work", () -> false);
        BlockPos said = player.blockPosition();
        CompanionAskedPoint here = CompanionAskedPoint.of(h.getLevel().dimension(), player.position());
        CompanionAskedPoint nether = CompanionAskedPoint.of(Level.NETHER, player.position());
        long[] work = {0};
        List<CompletableFuture<String>> reports = new java.util.ArrayList<>();
        h.succeedWhen(() -> {
            if (reports.isEmpty()) {
                h.assertTrue(c.hasActiveWorkOrder(), "The work has not started");
                work[0] = c.activeWorkId();
                player.teleportTo(player.getX() + 6, player.getY(), player.getZ());
                reports.add(link.submit(List.of(remember("дача")), "gametest-said-place", () -> false, here));
                reports.add(link.submit(List.of(remember("крепость")), "gametest-said-nether", () -> false, nether));
                reports.add(link.submit(List.of(new PlannedAction("set_home", 0, 1)), "gametest-said-home", () -> false, here));
            }
            h.assertTrue(reports.stream().allMatch(CompletableFuture::isDone), "Waits behind the work");
            h.assertTrue(c.hasActiveWorkOrder() && c.activeWorkId() == work[0], "The work was stopped: " + c.getLastTaskResult());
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
