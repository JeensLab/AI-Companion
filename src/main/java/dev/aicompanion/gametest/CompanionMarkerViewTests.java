package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionMarkerView;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMarkerViewTests {

    /** The chat's recognition copy follows every settings change at once, and pull reads the list on the server thread. */
    @GameTest(template = "empty")
    public static void theRecognitionCopyFollowsTheServerList(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        var added = CompanionMarkerBoard.addHere(owner, "дача");
        h.assertTrue(added.place() != null, "The marker was refused");
        h.assertTrue(CompanionMarkerView.names().contains("дача"), "The new name did not reach recognition: " + CompanionMarkerView.names());
        var marker = store.all(c.getOwnerId()).getFirst();
        h.assertTrue(CompanionMarkerBoard.rename(owner, marker.id(), "дача2"), "The rename was refused");
        h.assertTrue(CompanionMarkerView.names().contains("дача2") && !CompanionMarkerView.names().contains("дача"),
                "The rename did not reach recognition: " + CompanionMarkerView.names());
        h.assertTrue(CompanionMarkerBoard.forget(owner, marker.id()), "The delete was refused");
        h.assertTrue(!CompanionMarkerView.names().contains("дача2"), "The delete did not reach recognition: " + CompanionMarkerView.names());
        h.assertTrue(CompanionMarkerBoard.addHere(owner, "колодец").place() != null, "The second marker was refused");
        boolean[] pulled = {false};
        CompanionMarkerView.pull(owner, true, (names, on) -> pulled[0] = names.contains("колодец") && on);
        h.succeedWhen(() -> h.assertTrue(pulled[0], "pull did not deliver the names on the server thread: " + CompanionMarkerView.names()));
    }

    /** The recognition copy is one snapshot: a phrase is routed against names and switch from the same publication. */
    @GameTest(template = "empty")
    public static void theRecognitionSnapshotNeverPairsNewNamesWithTheOldSwitch(GameTestHelper h) {
        CompanionMarkerView.deliver(List.of("дача"), false);
        var off = CompanionMarkerView.snapshot();
        h.assertTrue(off.names().equals(List.of("дача")) && !off.enabled(), "The switched-off snapshot: " + off);
        h.assertTrue(CompanionLocalCommands.route("иди к даче", "Олег") == null, "The router walked with the switch off");
        CompanionMarkerView.deliver(List.of("колодец"), true);
        var on = CompanionMarkerView.snapshot();
        h.assertTrue(on.names().equals(List.of("колодец")) && on.enabled(), "The switched-on snapshot: " + on);
        h.assertTrue("companion place go колодец".equals(CompanionLocalCommands.route("иди к колодцу", "Олег")),
                "The router missed the new snapshot: " + CompanionLocalCommands.route("иди к колодцу", "Олег"));
        // Two publications alternate; every read must be one whole pair, never a name with the other switch.
        CompanionMarkerView.deliver(List.of("дача"), true);
        var torn = new java.util.concurrent.atomic.AtomicReference<String>();
        var done = new java.util.concurrent.CountDownLatch(1);
        Thread writer = new Thread(() -> {
            try {
                for (int index = 0; index < 200_000; index++) {
                    CompanionMarkerView.deliver(List.of("дача"), true);
                    CompanionMarkerView.deliver(List.of("колодец"), false);
                }
            } finally {
                done.countDown();
            }
        }, "marker-view-writer");
        writer.start();
        int reads = 0;
        do {
            var snapshot = CompanionMarkerView.snapshot();
            boolean first = snapshot.names().equals(List.of("дача")) && snapshot.enabled();
            boolean second = snapshot.names().equals(List.of("колодец")) && !snapshot.enabled();
            if (!first && !second) { torn.set(snapshot.toString()); break; }
            reads++;
        } while (done.getCount() > 0 && reads < 2_000_000);
        try {
            writer.join(5000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        h.assertTrue(torn.get() == null, "A torn read paired the names with the other switch: " + torn.get());
        h.assertTrue(reads > 0, "No read of the copy happened");
        // Leave the shared copy as the rest of the suite expects it.
        CompanionMarkerView.deliver(List.of(), true);
        h.succeed();
    }
}
