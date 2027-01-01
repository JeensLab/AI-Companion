package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkerNames;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMarkerBoardTests {

    // ---- the settings list ----

    /** Renaming keeps the point and the id; a name another marker has is refused. */
    @GameTest(template = "empty")
    public static void renamingAMarkerKeepsItsPlaceAndRefusesDuplicates(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        var first = store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1).marker();
        var second = store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2).marker();
        h.assertTrue(CompanionMarkerBoard.rename(owner, first.id(), "дачный участок"), "The rename was refused");
        var renamed = store.byId(c.getOwnerId(), first.id());
        h.assertTrue(renamed != null && renamed.name().equals("дачный участок") && renamed.pos().equals(first.pos()), "The rename moved it: " + renamed);
        h.assertTrue(!CompanionMarkerBoard.rename(owner, second.id(), "дачный участок"), "A duplicate name was taken");
        h.assertTrue(!CompanionMarkerBoard.rename(owner, second.id(), "а".repeat(CompanionMarkerNames.MAX + 1)), "A 25-character name was taken");
        h.assertTrue(!CompanionMarkerBoard.rename(owner, second.id(), "   "), "An empty name was taken");
        h.succeed();
    }

    /** The screen's save: a refused rename leaves the coordinates as they were; an accepted one moves the marker. */
    @GameTest(template = "empty")
    public static void aRefusedRenameDoesNotMoveTheMarker(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        var second = store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2).marker();
        BlockPos wanted = c.blockPosition().offset(6, 0, 3);
        var refused = CompanionMarkerBoard.save(owner, second.id(), "дача", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(!refused.renamed() && !refused.moved(), "A duplicate rename reported a save: " + refused);
        var unchanged = store.byId(c.getOwnerId(), second.id());
        h.assertTrue(unchanged.name().equals("колодец") && unchanged.pos().equals(second.pos()),
                "A refused rename still moved the marker: " + unchanged);
        var accepted = CompanionMarkerBoard.save(owner, second.id(), "колодец2", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(accepted.renamed() && accepted.moved(), "An accepted save was refused: " + accepted);
        var saved = store.byId(c.getOwnerId(), second.id());
        h.assertTrue(saved.name().equals("колодец2") && saved.pos().equals(wanted), "The accepted save did not land: " + saved);
        h.succeed();
    }

    /** The screen's answer names the cause: a vanished marker is not a bad name, and each bad name has its own line. */
    @GameTest(template = "empty")
    public static void theSaveTellsAVanishedMarkerFromANameThatDidNotFit(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        var second = store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2).marker();
        BlockPos wanted = c.blockPosition().offset(4, 0, 2);
        var gone = CompanionMarkerBoard.save(owner, UUID.randomUUID(), "новое имя", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(!gone.renamed() && !gone.moved(), "A vanished marker reported a save: " + gone);
        h.assertTrue(gone.message().contains("уже нет") && !gone.message().contains("символов"), "A vanished marker blamed the name: " + gone.message());
        var absent = CompanionMarkerBoard.save(null, second.id(), "новое имя", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(!absent.renamed() && absent.message().contains("нет на сервере"), "An absent player was not said: " + absent.message());
        var tooLong = CompanionMarkerBoard.save(owner, second.id(), "а".repeat(CompanionMarkerNames.MAX + 1), wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(tooLong.message().contains("до " + CompanionMarkerNames.MAX + " символов"), "No length line: " + tooLong.message());
        var coordinates = CompanionMarkerBoard.save(owner, second.id(), "100, 64, 200", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(coordinates.message().contains("координаты"), "No coordinates line: " + coordinates.message());
        var taken = CompanionMarkerBoard.save(owner, second.id(), "дача", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(taken.message().contains("уже есть у метки «дача»"), "No duplicate line: " + taken.message());
        h.assertTrue(!tooLong.message().equals(coordinates.message()) && !coordinates.message().equals(taken.message()),
                "One line for every cause: " + tooLong.message() + " / " + coordinates.message() + " / " + taken.message());
        // No refused save moved the marker; the name that fits saves it and moves the point.
        var untouched = store.byId(c.getOwnerId(), second.id());
        h.assertTrue(untouched.name().equals("колодец") && untouched.pos().equals(second.pos()), "A refused save moved the marker: " + untouched);
        var saved = CompanionMarkerBoard.save(owner, second.id(), "колодец2", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(saved.renamed() && saved.moved() && "Метка сохранена.".equals(saved.message()), "The save: " + saved);
        var landed = store.byId(c.getOwnerId(), second.id());
        h.assertTrue(landed.name().equals("колодец2") && landed.pos().equals(wanted), "The accepted save did not land: " + landed);
        h.succeed();
    }

    /** At the cap, renaming an existing marker changes it in place: nothing is evicted. */
    @GameTest(template = "empty")
    public static void renamingAtTheCapDoesNotEvict(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        for (int index = 1; index <= CompanionMarkers.MOST; index++)
            store.add(c.getOwnerId(), "метка" + index, h.getLevel().dimension(), c.blockPosition().offset(index, 0, 0), index);
        var oldest = store.all(c.getOwnerId()).getFirst();
        h.assertTrue(CompanionMarkerBoard.rename(owner, oldest.id(), "первая"), "The rename at the cap was refused");
        var after = store.all(c.getOwnerId());
        h.assertTrue(after.size() == CompanionMarkers.MOST, "The rename changed the count: " + after.size());
        h.assertTrue(after.stream().anyMatch(marker -> marker.id().equals(oldest.id()) && marker.name().equals("первая")),
                "The renamed marker is missing: " + after);
        h.assertTrue(after.stream().noneMatch(marker -> marker.name().equals("метка1")), "The old name stayed: " + after);
        h.assertTrue(after.stream().anyMatch(marker -> marker.name().equals("метка20")), "The newest marker was evicted: " + after);
        h.succeed();
    }

    /** Deleting one marker leaves its neighbour, and the list is what the screen shows. */
    @GameTest(template = "empty")
    public static void deletingAMarkerRemovesOnlyIt(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        var first = store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1).marker();
        store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        h.assertTrue(CompanionMarkerBoard.places(owner).size() == 2, "The list: " + CompanionMarkerBoard.places(owner));
        h.assertTrue(CompanionMarkerBoard.forget(owner, first.id()), "The delete was refused");
        var left = CompanionMarkerBoard.places(owner);
        h.assertTrue(left.size() == 1 && left.getFirst().name().equals("колодец"), "The neighbour went too: " + left);
        h.assertTrue(!CompanionMarkerBoard.forget(owner, first.id()), "A second delete reported success");
        h.succeed();
    }

    /** Coordinates are edited and clamped to the world border and the build height, not rejected. */
    @GameTest(template = "empty")
    public static void coordinatesAreClampedToTheWorldBorder(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        var marker = store.add(c.getOwnerId(), "далеко", h.getLevel().dimension(), c.blockPosition(), 1).marker();
        int far = 30_000_000;
        h.assertTrue(CompanionMarkerBoard.move(owner, marker.id(), far, 10_000, -far), "The move was refused");
        var moved = store.byId(c.getOwnerId(), marker.id());
        var border = h.getLevel().getWorldBorder();
        h.assertTrue(moved != null && moved.pos().getX() <= Math.ceil(border.getMaxX()) - 1 && moved.pos().getX() >= Math.floor(border.getMinX()),
                "X is outside the border: " + moved);
        h.assertTrue(moved.pos().getZ() <= Math.ceil(border.getMaxZ()) - 1 && moved.pos().getZ() >= Math.floor(border.getMinZ()),
                "Z is outside the border: " + moved);
        h.assertTrue(moved.pos().getY() == h.getLevel().getMaxBuildHeight() - 1, "Y is not clamped to the build height: " + moved);
        h.assertTrue(CompanionMarkerBoard.move(owner, marker.id(), 10, 64, 12), "A plain move was refused");
        h.assertTrue(store.byId(c.getOwnerId(), marker.id()).pos().equals(new BlockPos(10, 64, 12)), "The plain move changed: " + store.byId(c.getOwnerId(), marker.id()));
        h.succeed();
    }

    /** «Добавить здесь»: the player's own point becomes a marker. */
    @GameTest(template = "empty")
    public static void thePlayersCurrentPositionBecomesAMarker(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        BlockPos at = h.absolutePos(new BlockPos(20, 1, 24));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        var added = CompanionMarkerBoard.addHere(owner, "лагерь");
        h.assertTrue(added.place() != null && added.place().name().equals("лагерь"), "Not added: " + added);
        h.assertTrue(added.place().x() == at.getX() && added.place().y() == at.getY() && added.place().z() == at.getZ(), "Not at the player: " + added);
        h.assertTrue("world".equals(added.place().world()), "Wrong world name: " + added.place().world());
        h.assertTrue(added.message().contains("Запомнил место «лагерь»"), "No honest line: " + added.message());
        var empty = CompanionMarkerBoard.addHere(owner, "");
        h.assertTrue(empty.place() == null && empty.message().contains("пустым"), "An empty name was added: " + empty);
        h.succeed();
    }

    /** A name the store refuses in the screen's add is said as that refusal, never as a missing player. */
    @GameTest(template = "empty")
    public static void theAddSaysItsOwnRefusalInsteadOfAMissingPlayer(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var coordinates = CompanionMarkerBoard.addHere(owner, "100, 64, 200");
        h.assertTrue(coordinates.place() == null && coordinates.message().contains("координаты"), "A coordinate name was added: " + coordinates);
        h.assertTrue(!coordinates.message().contains("нет на сервере"), "The refusal blamed the player: " + coordinates.message());
        var tooLong = CompanionMarkerBoard.addHere(owner, "а".repeat(CompanionMarkerNames.MAX + 1));
        h.assertTrue(tooLong.place() == null && tooLong.message().contains("до " + CompanionMarkerNames.MAX + " символов"),
                "No length line: " + tooLong.message());
        h.assertTrue(!tooLong.message().contains("нет на сервере"), "The length refusal blamed the player: " + tooLong.message());
        // A vanished player is still said as the missing player, and nothing else.
        var absent = CompanionMarkerBoard.addHere(null, "дача");
        h.assertTrue(absent.place() == null && absent.message().contains("нет на сервере"), "A missing player was not said: " + absent);
        // And the add that fits still lands where the player stands.
        var added = CompanionMarkerBoard.addHere(owner, "лагерь");
        h.assertTrue(added.place() != null && added.message().contains("Запомнил место «лагерь»"), "The add: " + added);
        h.succeed();
    }

    /** An emptied coordinate of a marker was saved as 0 and the place was lost: the markers screen saves three typed numbers or nothing. */
    @GameTest(template = "empty")
    public static void anEmptyMarkerCoordinateIsNoZero(GameTestHelper h) {
        h.assertTrue(new BlockPos(12, 64, -7).equals(CompanionMarkerBoard.typed("12", "64", "-7")), "12 64 -7: " + CompanionMarkerBoard.typed("12", "64", "-7"));
        h.assertTrue(BlockPos.ZERO.equals(CompanionMarkerBoard.typed("0", "0", "0")), "A typed zero is a zero");
        for (String[] point : new String[][]{{"", "64", "-7"}, {"12", "", "-7"}, {"12", "64", ""}, {"-", "64", "-7"}, {"", "", ""}})
            h.assertTrue(CompanionMarkerBoard.typed(point[0], point[1], point[2]) == null, "A point out of «" + String.join("», «", point) + "»");
        h.succeed();
    }
}
