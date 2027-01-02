package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkerNames;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;
import java.util.UUID;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMarkersTests {

    /** A marker is saved where the player stands, and his absence is said honestly instead of pretending it is his point. */
    @GameTest(template = "empty")
    public static void theMarkerIsSavedAtTheOwnersPoint(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var result = CompanionEvents.executeAction(owner, "remember_place", "колодец", 1);
        h.assertTrue(result.success(), "The marker was refused: " + result.message());
        h.assertTrue(result.message().contains("Запомнил место «колодец»"), "No honest answer: " + result.message());
        h.assertTrue(!result.message().contains("стою я"), "An online owner's point was called the companion's: " + result.message());
        String heard = dev.aicompanion.client.CompanionDialogue.speakable(result.message());
        h.assertTrue(heard.equals("Запомнил место «колодец»."), "The player hears: " + heard);
        var markers = CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(markers.size() == 1, "Not saved: " + markers);
        var marker = markers.getFirst();
        h.assertTrue(marker.pos().equals(owner.blockPosition()), "Saved elsewhere: " + marker.pos() + " owner at " + owner.blockPosition());
        h.assertTrue(marker.dimension().equals(owner.level().dimension()), "Another dimension: " + marker.dimension());
        h.assertTrue(marker.created() > 0, "No creation time: " + marker.created());
        // With no owner online there is no player's point: his own feet are saved, and the answer says so.
        UUID away = UUID.randomUUID();
        c.setOwnerId(away);
        var offline = c.rememberPlace("дом");
        h.assertTrue(offline.success() && offline.message().contains("стою я"), "The absent owner was not said: " + offline.message());
        var own = CompanionMarkers.get(h.getLevel().getServer()).all(away);
        h.assertTrue(own.size() == 1 && own.getFirst().pos().equals(c.blockPosition()),
                "The companion's own point was not saved: " + own + " he at " + c.blockPosition());
        CompanionMarkers.get(h.getLevel().getServer()).remove(away, own.getFirst().id());
        h.succeed();
    }

    /** The same name again moves that one marker: its id and creation time stay, no second marker is made. */
    @GameTest(template = "empty")
    public static void theSameNameMovesTheMarkerInsteadOfAddingASecond(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        BlockPos first = c.blockPosition().offset(2, 0, 0);
        var saved = store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), first, 100).marker();
        BlockPos second = c.blockPosition().offset(5, 0, 0);
        var again = store.add(c.getOwnerId(), "ДАЧА", h.getLevel().dimension(), second, 200);
        h.assertTrue(again.moved(), "The same name made a second marker: " + again);
        h.assertTrue(again.evicted() == null, "A move evicted a marker: " + again.evicted());
        h.assertTrue(again.marker().id().equals(saved.id()), "The move changed the id: " + again.marker());
        h.assertTrue(again.marker().pos().equals(second), "The marker did not move: " + again.marker());
        h.assertTrue(again.marker().created() == 100, "The move changed the creation time: " + again.marker());
        h.assertTrue(store.all(c.getOwnerId()).size() == 1, "Two markers carry one name: " + store.all(c.getOwnerId()));
        h.succeed();
    }

    /** At run time too: an unknown or ambiguous name is answered honestly, and no work order starts. */
    @GameTest(template = "empty")
    public static void theServerAnswersAnUnknownNameHonestly(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition().offset(4, 0, 0), 1);
        var unknown = CompanionEvents.executeAction(owner, "go_to_place", "озеро", 1);
        h.assertTrue(!unknown.success() && unknown.message().contains("Не знаю метки «озеро»") && unknown.message().contains("«дача»"),
                "No honest answer: " + unknown.message());
        h.assertTrue(c.workPhase().isEmpty(), "A trip started for an unknown name: " + c.workPhase());
        store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(8, 0, 0), 2);
        store.add(c.getOwnerId(), "колодцы", h.getLevel().dimension(), c.blockPosition().offset(6, 0, 0), 3);
        var ambiguous = CompanionEvents.executeAction(owner, "go_to_place", "колодцу", 1);
        h.assertTrue(!ambiguous.success() && ambiguous.message().contains("«колодец»") && ambiguous.message().contains("«колодцы»"),
                "Ambiguity not said: " + ambiguous.message());
        h.assertTrue(ambiguous.message().chars().filter(ch -> ch == '?').count() == 1, "Not one question: " + ambiguous.message());
        h.assertTrue(c.workPhase().isEmpty(), "A trip started for an ambiguous name: " + c.workPhase());
        h.succeed();
    }

    /** Matching is per owner: each player's names resolve only in his own list. */
    @GameTest(template = "empty")
    public static void matchingIsPerOwner(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer ownerB = h.makeMockServerPlayerInLevel();
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        store.add(ownerB.getUUID(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        h.assertTrue(store.matching(c.getOwnerId(), "даче").size() == 1, "The owner lost his own name: " + store.matching(c.getOwnerId(), "даче"));
        h.assertTrue(store.matching(c.getOwnerId(), "колодцу").isEmpty(), "The owner saw another list: " + store.matching(c.getOwnerId(), "колодцу"));
        h.assertTrue(store.matching(ownerB.getUUID(), "колодцу").size() == 1, "The other owner lost his name: " + store.matching(ownerB.getUUID(), "колодцу"));
        h.assertTrue(store.matching(ownerB.getUUID(), "даче").isEmpty(), "The other owner saw the first list: " + store.matching(ownerB.getUUID(), "даче"));
        // The same name in both lists is two independent markers.
        store.add(ownerB.getUUID(), "дача", h.getLevel().dimension(), c.blockPosition().offset(4, 0, 0), 3);
        h.assertTrue(store.matching(c.getOwnerId(), "даче").size() == 1 && store.matching(ownerB.getUUID(), "даче").size() == 1,
                "One name in two lists: " + store.matching(c.getOwnerId(), "даче") + " / " + store.matching(ownerB.getUUID(), "даче"));
        h.succeed();
    }

    /** Another player cannot see or change a marker that is not his. */
    @GameTest(template = "empty")
    public static void anotherOwnerCannotSeeOrChangeTheMarker(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer ownerB = h.makeMockServerPlayerInLevel();
        var store = CompanionMarkers.get(h.getLevel().getServer());
        var marker = store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition().offset(3, 0, 0), 1).marker();
        h.assertTrue(CompanionMarkerBoard.places(ownerB).isEmpty(), "The screen shows another owner's marker: " + CompanionMarkerBoard.places(ownerB));
        h.assertTrue(store.byId(ownerB.getUUID(), marker.id()) == null, "Another owner found the marker by id");
        h.assertTrue(!CompanionMarkerBoard.rename(ownerB, marker.id(), "чужая"), "Another owner renamed the marker");
        h.assertTrue(!CompanionMarkerBoard.move(ownerB, marker.id(), 1, 2, 3), "Another owner moved the marker");
        h.assertTrue(!CompanionMarkerBoard.forget(ownerB, marker.id()), "Another owner deleted the marker");
        var left = store.all(c.getOwnerId());
        h.assertTrue(left.size() == 1 && left.getFirst().name().equals("дача") && left.getFirst().pos().equals(marker.pos()),
                "The marker changed under another owner: " + left);
        h.succeed();
    }

    /** Twenty markers are the limit: the twenty-first evicts the oldest and the answer names it. */
    @GameTest(template = "empty")
    public static void theTwentyFirstMarkerEvictsTheOldestWithAnHonestLine(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        for (int index = 1; index <= CompanionMarkers.MOST; index++)
            store.add(c.getOwnerId(), "метка" + index, h.getLevel().dimension(), c.blockPosition().offset(index, 0, 0), index);
        var result = CompanionEvents.executeAction(owner, "remember_place", "метка21", 1);
        h.assertTrue(result.success(), "The twenty-first marker was refused: " + result.message());
        h.assertTrue(result.message().contains("«метка1»") && result.message().contains("забыл"),
                "The evicted marker is not named: " + result.message());
        var markers = store.all(c.getOwnerId());
        h.assertTrue(markers.size() == CompanionMarkers.MOST, "The cap is not kept: " + markers.size());
        h.assertTrue(markers.stream().noneMatch(marker -> marker.name().equals("метка1")), "The oldest stayed: " + markers);
        h.assertTrue(markers.stream().anyMatch(marker -> marker.name().equals("метка21")), "The new one is missing: " + markers);
        h.succeed();
    }

    // ---- persistence and old worlds ----

    /** Markers survive a save and load: id, name, dimension, point and time come back the same. */
    @GameTest(template = "empty")
    public static void markersSurviveASaveAndLoad(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        var server = h.getLevel().getServer();
        var store = CompanionMarkers.get(server);
        var marker = store.add(c.getOwnerId(), "железный рудник", h.getLevel().dimension(), new BlockPos(12, 64, -30), 12345).marker();
        var saved = store.save(new CompoundTag(), server.registryAccess());
        var loaded = CompanionMarkers.load(saved, server.registryAccess());
        var markers = loaded.all(c.getOwnerId());
        h.assertTrue(markers.size() == 1, "The marker did not survive: " + markers);
        var back = markers.getFirst();
        h.assertTrue(back.id().equals(marker.id()) && back.name().equals(marker.name()) && back.pos().equals(marker.pos())
                && back.dimension().equals(marker.dimension()) && back.created() == marker.created(), "The marker came back changed: " + back);
        // Another player's list is his own: nothing leaks into it.
        h.assertTrue(loaded.all(java.util.UUID.randomUUID()).isEmpty(), "Another owner has markers");
        h.succeed();
    }

    /** A world saved before markers: no data, no crash, an empty list and the switch on. */
    @GameTest(template = "empty")
    public static void anOldWorldWithoutMarkersLoadsCleanly(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        var server = h.getLevel().getServer();
        var loaded = CompanionMarkers.load(new CompoundTag(), server.registryAccess());
        h.assertTrue(loaded.all(c.getOwnerId()).isEmpty(), "An empty save has markers: " + loaded.all(c.getOwnerId()));
        var half = new CompoundTag();
        half.put("owners", new CompoundTag());
        h.assertTrue(CompanionMarkers.load(half, server.registryAccess()).all(c.getOwnerId()).isEmpty(), "An empty owners tag has markers");
        // The companion's switch is a setting, not saved data: an old entity loads with it on.
        c.readAdditionalSaveData(new CompoundTag());
        h.assertTrue(c.markersEnabled(), "An old companion loaded with markers off");
        h.succeed();
    }

    /** Corrupt entries in a saved list are skipped: the good marker survives and nothing throws. */
    @GameTest(template = "empty")
    public static void loadSkipsCorruptMarkersWithoutThrowing(GameTestHelper h) {
        var server = h.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        ListTag list = new ListTag();
        list.add(CompanionMarkerTestKit.markerTag(UUID.randomUUID(), "дача", "minecraft:overworld", 1, 64, 2, 5));
        list.add(CompanionMarkerTestKit.markerTag(UUID.randomUUID(), "", "minecraft:overworld", 0, 0, 0, 6));
        list.add(CompanionMarkerTestKit.markerTag(UUID.randomUUID(), "а".repeat(CompanionMarkerNames.MAX + 1), "minecraft:overworld", 0, 0, 0, 7));
        CompoundTag noDimension = new CompoundTag();
        noDimension.putUUID("id", UUID.randomUUID());
        noDimension.putString("name", "шахта");
        noDimension.putLong("created", 8);
        list.add(noDimension);
        CompoundTag owners = new CompoundTag();
        owners.put(owner.toString(), list);
        CompoundTag tag = new CompoundTag();
        tag.put("owners", owners);
        var loaded = CompanionMarkers.load(tag, server.registryAccess());
        var markers = loaded.all(owner);
        h.assertTrue(markers.size() == 1, "The corrupt entries were not skipped: " + markers);
        h.assertTrue(markers.getFirst().name().equals("дача") && markers.getFirst().pos().equals(new BlockPos(1, 64, 2)),
                "The good marker came back changed: " + markers.getFirst());
        h.succeed();
    }

    /** A bad owner key, a bad dimension and a 25-character name are skipped without throwing. */
    @GameTest(template = "empty")
    public static void loadSkipsBadOwnerKeysDimensionsAndLongNames(GameTestHelper h) {
        var server = h.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        ListTag badEntries = new ListTag();
        badEntries.add(CompanionMarkerTestKit.markerTag(UUID.randomUUID(), "колодец", "not a location", 2, 64, 3, 9));
        badEntries.add(CompanionMarkerTestKit.markerTag(UUID.randomUUID(), "а".repeat(CompanionMarkerNames.MAX + 1), "minecraft:overworld", 2, 64, 3, 10));
        CompoundTag owners = new CompoundTag();
        owners.put("not-a-uuid", badEntries);
        owners.put(owner.toString(), badEntries);
        CompoundTag tag = new CompoundTag();
        tag.put("owners", owners);
        var loaded = CompanionMarkers.load(tag, server.registryAccess());
        h.assertTrue(loaded.all(owner).isEmpty(), "A bad entry survived: " + loaded.all(owner));
        h.succeed();
    }

    // ---- the switch ----

    /** Switched off: no recognition, no remembering, no walks; the settings list is still readable. */
    @GameTest(template = "empty")
    public static void switchedOffThereIsNoRecognitionAndNoTrip(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition().offset(6, 0, 0), 1);
        c.setMarkersEnabled(false);
        h.assertTrue(CompanionPlaceSpeech.parse("иди к даче", "Олег", List.of("дача"), false).kind() == CompanionPlaceSpeech.Kind.NONE,
                "A switched-off feature recognised a name");
        h.assertTrue(CompanionLocalCommands.route("иди к даче", "Олег", List.of("дача"), false) == null,
                "A switched-off feature started a trip");
        var walked = CompanionEvents.executeAction(owner, "go_to_place", "дача", 1);
        h.assertTrue(!walked.success() && walked.message().contains("выключены"), "A trip with the switch off: " + walked.message());
        h.assertTrue(c.workPhase().isEmpty(), "A walk started with the switch off: " + c.workPhase());
        var remembered = CompanionEvents.executeAction(owner, "remember_place", "колодец", 1);
        h.assertTrue(!remembered.success() && remembered.message().contains("выключены"), "A marker was saved with the switch off: " + remembered.message());
        h.assertTrue(CompanionMarkerBoard.places(owner).size() == 1, "The list is not readable with the switch off");
        h.succeed();
    }

    /** Switched back on, the same names are recognised and walked to again. */
    @GameTest(template = "empty")
    public static void switchingBackOnRestoresWalking(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition().offset(6, 0, 0), 1);
        c.setMarkersEnabled(false);
        h.assertTrue(!CompanionEvents.executeAction(owner, "go_to_place", "даче", 1).success(), "The walk ran with the switch off");
        c.setMarkersEnabled(true);
        h.assertTrue("companion place go дача".equals(CompanionLocalCommands.route("иди к даче", "Олег", List.of("дача"), true)),
                "The phrase is not recognised after switching on");
        var walked = CompanionEvents.executeAction(owner, "go_to_place", "даче", 1);
        h.assertTrue(walked.success(), "The walk was refused after switching on: " + walked.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeed();
    }
}
