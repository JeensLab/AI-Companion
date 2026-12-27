package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.aicompanion.gametest.CompanionPortalTests.*;

/**
 * «Иди к даче», «веди домой» with the place in the other dimension (CompanionPortalLeg): through the portal he knows and on to the place.
 * The landing in the Nether is a closed room with its own lit portal at the scaled point, so the game brings him out there.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalLegTests {
    private static final int GROUND = 5;
    private static final BlockPos GATE = new BlockPos(15, GROUND + 2, 16), HOME = new BlockPos(5, GROUND + 1, 24);

    @AfterBatch(batch = "leg_there")
    public static void afterThere(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_led")
    public static void afterLed(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "leg_gone")
    public static void afterGone(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** There and back: to a mark in the Nether, stopped after the crossing and taken up by «продолжай»; then home by the portal he came out of, the player staying in the Nether. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_there")
    public static void toAMarkInTheNetherAndHomeAgain(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        int[] step = {0};
        h.runAfterDelay(2, () -> {
            var sent = s.go("дача", "auto");
            h.assertTrue(sent.success(), "Not sent: " + sent.message());
            step[0] = 1;
        });
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there(), here = s.here();
            if (step[0] == 1) {
                h.assertTrue(over != null && over.busyForOrders(), "Not crossed with the order: " + s.said());
                CompanionEvents.executeAction(s.owner, "stop", "", 1);
                h.assertTrue(!over.busyForOrders(), "Not stopped");
                var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
                h.assertTrue(on.success(), "Not taken up: " + on.message());
                step[0] = 2;
            }
            if (step[0] == 2) {
                h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "In the Nether: " + s.said());
                // Said by the player beside him in the Nether, who stays there: he goes home alone.
                s.owner.teleportTo(s.nether, s.mark.getX() - 1.5, s.mark.getY(), s.mark.getZ() + .5, 0, 0);
                var home = s.go("дом", "auto");
                h.assertTrue(home.success(), "Home: " + home.message());
                step[0] = 3;
            }
            h.assertTrue(step[0] == 3 && here != null && here.getLastTaskResult().contains("Пришёл к метке «дом»"), "Back: " + s.said());
            s.close();
        });
    }

    /** «Веди»: the player left behind is waited for before the portal and behind it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_led")
    public static void ledHeWaitsForThePlayerOnBothSides(GameTestHelper h) {
        Scene s = scene(h, 15, 8);
        stand(h, s.owner, new BlockPos(2, GROUND + 1, 28));
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "lead").success(), "Not sent"));
        h.runAfterDelay(150, () -> {
            CompanionEntity here = s.here();
            h.assertTrue(here != null && here.blockPosition().closerThan(h.absolutePos(new BlockPos(15, GROUND + 1, 8)), 4), "Went without the player: " + s.said());
            stand(h, s.owner, new BlockPos(13, GROUND + 1, 13));
        });
        int[] waited = {0};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            h.assertTrue(over != null, "Not through: " + s.said());
            if (s.owner.level() != s.nether) {
                h.assertTrue(over.busyForOrders() && !over.blockPosition().closerThan(s.mark, 3), "Walked on alone: " + s.said());
                h.assertTrue(++waited[0] > 100, "Waiting");
                s.owner.teleportTo(s.nether, s.mark.getX() - 5.5, s.mark.getY(), s.mark.getZ() + .5, 0, 0);
            }
            h.assertTrue(over.getLastTaskResult().contains("Пришёл к метке «дача»"), "After the player: " + s.said());
            s.close();
        });
    }

    /** The portal goes out on the way: an honest line, the order kept, and «продолжай» after it is lit again. With none known, one line and no walk. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "leg_gone")
    public static void aPortalGoneOutKeepsTheOrder(GameTestHelper h) {
        Scene s = scene(h, 3, 3);
        h.runAfterDelay(2, () -> h.assertTrue(s.go("дача", "auto").success(), "Not sent"));
        h.runAfterDelay(6, () -> {
            for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 4; y++) h.setBlock(new BlockPos(x, y, 16), Blocks.AIR);
        });
        h.runAfterDelay(20, () -> {
            CompanionEntity here = s.here();
            h.assertTrue(here.getLastTaskResult().contains("погас или сломан") && !here.busyForOrders(), "Gone out: " + s.said());
            var none = s.go("дача", "auto");
            h.assertTrue(!none.success() && none.message().contains("Горящего портала туда я не знаю"), "With no portal: " + none.message());
            lightPortal(h);
            var on = CompanionEvents.executeAction(s.owner, "goal_resume", "", 1);
            h.assertTrue(on.success(), "Not taken up: " + on.message());
        });
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity over = s.there();
            h.assertTrue(over != null && over.getLastTaskResult().contains("Пришёл к метке «дача»"), "Not there: " + s.said());
            s.close();
        });
    }

    private static void stand(GameTestHelper h, ServerPlayer owner, BlockPos cell) {
        BlockPos at = h.absolutePos(cell);
        owner.teleportTo(h.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
    }

    private record Scene(GameTestHelper h, ServerLevel nether, UUID id, ServerPlayer owner, BlockPos room, BlockPos mark, Runnable keep) {
        dev.aicompanion.entity.CompanionActionResult go(String name, String slot) { return CompanionEvents.executeAction(owner, "go_to_place", name, 1, slot); }
        CompanionEntity here() { return h.getLevel().getEntity(id) instanceof CompanionEntity c ? c : null; }
        CompanionEntity there() { return nether.getEntity(id) instanceof CompanionEntity c ? c : null; }
        String said() {
            CompanionEntity c = here() != null ? here() : there();
            return c == null ? "he is nowhere" : (there() != null ? "Nether " : "Overworld ") + c.blockPosition().toShortString() + ": " + c.getLastTaskResult();
        }
        void close() {
            var markers = CompanionMarkers.get(nether.getServer());
            for (var mark : List.copyOf(markers.all(owner.getUUID()))) markers.remove(owner.getUUID(), mark.id());
            for (BlockPos pos : BlockPos.betweenClosed(room.offset(-6, 1, -6), room.offset(6, 5, 6))) nether.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
            CompanionEntity c = here() != null ? here() : there();
            if (c != null) {
                dev.aicompanion.entity.CompanionChunks.release(c.getUUID());
                c.discard();
            }
            nether.getServer().getPlayerList().remove(owner);
        }
    }

    /** The Overworld arena with a lit portal, the room in the Nether it leads to, a mark «дача» in that room and a mark «дом» here. */
    private static Scene scene(GameTestHelper h, int x, int z) {
        ground(h);
        lightPortal(h);
        CompanionEntity companion = spawn(h, x, z);
        companion.rememberPlaced(h.absolutePos(GATE));
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        Runnable keep = prepareLanding(h, nether, GATE);
        BlockPos gate = h.absolutePos(GATE), room = new BlockPos(gate.getX() / 8, 70, gate.getZ() / 8);
        for (BlockPos pos : BlockPos.betweenClosed(room.offset(-7, 0, -7), room.offset(7, 6, 7)))
            nether.setBlock(pos, Math.abs(pos.getX() - room.getX()) == 7 || Math.abs(pos.getZ() - room.getZ()) == 7 || pos.getY() == room.getY()
                    || pos.getY() == room.getY() + 6 ? Blocks.BEDROCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 18);
        var lit = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X);
        for (int dx = -1; dx <= 2; dx++) for (int dy = 1; dy <= 5; dy++)
            nether.setBlock(room.offset(dx, dy, 0), dx == -1 || dx == 2 || dy == 1 || dy == 5 ? Blocks.OBSIDIAN.defaultBlockState() : lit, 18);
        BlockPos mark = room.offset(5, 1, 5);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        var markers = CompanionMarkers.get(nether.getServer());
        markers.add(owner.getUUID(), "дача", Level.NETHER, mark, 0);
        markers.add(owner.getUUID(), "дом", Level.OVERWORLD, h.absolutePos(HOME), 0);
        return new Scene(h, nether, companion.getUUID(), owner, room, mark, keep);
    }
}
