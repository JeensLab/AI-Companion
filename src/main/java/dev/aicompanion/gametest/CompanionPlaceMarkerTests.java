package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionMarkerView;
import dev.aicompanion.client.CompanionParkHold;
import dev.aicompanion.client.CompanionPlaceSpeech;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkerNames;
import dev.aicompanion.entity.CompanionMarkers;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * «Запомни это место, дача» (3GFBJ): named markers of the player — saving by phrase, recognition in free speech by
 * Russian word forms, one honest question for an unknown or ambiguous name, «забудь дачу» taking one or every marker off
 * the list, a real walk by the normal path, another dimension said as it is, renaming, deleting, coordinates, the cap and
 * its eviction, persistence, the settings switch, and the two plan actions with their codec and runner wiring.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlaceMarkerTests {

    // ---- the phrase: what a marker is called ----

    /** «запомни это место, это дом», «запомни это дом2», «запомни это колодец»: the words after «это» are the name. */
    @GameTest(template = "empty")
    public static void rememberingPhrasesSaveTheNameTheySay(GameTestHelper h) {
        List<String> markers = List.of();
        h.assertTrue("companion place remember дом".equals(CompanionLocalCommands.route("запомни это место, это дом", "Олег", markers, true)),
                "«место, это дом»: " + CompanionLocalCommands.route("запомни это место, это дом", "Олег", markers, true));
        h.assertTrue("companion place remember дом2".equals(CompanionLocalCommands.route("запомни это дом2", "Олег", markers, true)),
                "Digits in a name: " + CompanionLocalCommands.route("запомни это дом2", "Олег", markers, true));
        h.assertTrue("companion place remember колодец".equals(CompanionLocalCommands.route("запомни это колодец", "Олег", markers, true)),
                "Well: " + CompanionLocalCommands.route("запомни это колодец", "Олег", markers, true));
        h.assertTrue("companion place remember железный рудник".equals(CompanionLocalCommands.route("Олег, запомни это железный рудник!", "Олег", markers, true)),
                "Name with a space: " + CompanionLocalCommands.route("Олег, запомни это железный рудник!", "Олег", markers, true));
        h.assertTrue("companion place remember дача".equals(CompanionLocalCommands.route("запомни это \"дача\"", "Олег", markers, true)),
                "Quotes: " + CompanionLocalCommands.route("запомни это \"дача\"", "Олег", markers, true));
        // The name may be exactly 24 characters; 25 are too long.
        String longest = "а".repeat(CompanionMarkerNames.MAX);
        h.assertTrue(("companion place remember " + longest).equals(CompanionLocalCommands.route("запомни это " + longest, "Олег", markers, true)),
                "24 characters: " + CompanionLocalCommands.route("запомни это " + longest, "Олег", markers, true));
        h.assertTrue(asks(CompanionLocalCommands.route("запомни это " + longest + "а", "Олег", markers, true)),
                "25 characters were taken");
        // An empty name is not a marker: one honest question, no command.
        var empty = CompanionPlaceSpeech.parse("запомни это место", "Олег", markers, true);
        h.assertTrue(empty.kind() == CompanionPlaceSpeech.Kind.EMPTY_NAME, "An empty name: " + empty.kind());
        h.assertTrue(empty.question() != null && empty.question().contains("Как назвать"), "No honest question: " + empty.question());
        h.assertTrue(asks(CompanionLocalCommands.route("запомни это место", "Олег", markers, true)), "An empty name became a command");
        // The home phrases keep their meaning, and the work grammar is checked before markers.
        h.assertTrue("companion work set_home 1 resources".equals(CompanionLocalCommands.route("запомни это место как дом", "Олег", markers, true)),
                "The home phrase was taken as a marker: " + CompanionLocalCommands.route("запомни это место как дом", "Олег", markers, true));
        h.succeed();
    }

    /** A marker is saved where the player stands, and his absence is said honestly instead of pretending it is his point. */
    @GameTest(template = "empty")
    public static void theMarkerIsSavedAtTheOwnersPoint(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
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

    /** A name written straight into the store is checked like a rename: an over-long, empty or coordinate name is refused. */
    @GameTest(template = "empty")
    public static void anOverLongNameWrittenDirectlyIsRejected(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        String longest = "а".repeat(CompanionMarkerNames.MAX);
        h.assertTrue(store.add(c.getOwnerId(), longest, h.getLevel().dimension(), c.blockPosition(), 1).marker() != null,
                "A name of exactly the limit was refused");
        var tooLong = store.add(c.getOwnerId(), longest + "б", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        h.assertTrue(tooLong.refused(), "A 25-character name was stored: " + tooLong);
        h.assertTrue(tooLong.refusal().contains("до " + CompanionMarkerNames.MAX + " символов"), "No honest line: " + tooLong.refusal());
        var coordinates = store.add(c.getOwnerId(), "100, 64, 200", h.getLevel().dimension(), c.blockPosition(), 3);
        h.assertTrue(coordinates.refused() && coordinates.refusal().contains("координаты"), "A coordinate name was stored: " + coordinates);
        var empty = store.add(c.getOwnerId(), "   ", h.getLevel().dimension(), c.blockPosition(), 4);
        h.assertTrue(empty.refused() && empty.refusal().contains("пустым"), "An empty name was stored: " + empty);
        var stored = store.all(c.getOwnerId());
        h.assertTrue(stored.size() == 1 && stored.getFirst().name().equals(longest), "A refused name was stored: " + stored);
        // Nothing was written, so the reload has nothing to drop either.
        var server = h.getLevel().getServer();
        var loaded = CompanionMarkers.load(store.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        h.assertTrue(loaded.all(c.getOwnerId()).size() == 1 && loaded.all(c.getOwnerId()).getFirst().name().equals(longest),
                "The reload lost or gained a marker: " + loaded.all(c.getOwnerId()));
        h.succeed();
    }

    // ---- free speech: the five verbs and the Russian word forms ----

    /** «иди к колодцу», «проведи меня до железного рудника», «отведи меня к даче», «охраняй дачу», «отнеси ресы в дом». */
    @GameTest(template = "empty")
    public static void theFiveVerbsResolveTheMarkerByWordForms(GameTestHelper h) {
        List<String> markers = List.of("колодец", "железный рудник", "дача", "дом");
        h.assertTrue("companion place go колодец".equals(CompanionLocalCommands.route("иди к колодцу", "Олег", markers, true)),
                "«иди к колодцу»: " + CompanionLocalCommands.route("иди к колодцу", "Олег", markers, true));
        h.assertTrue("companion place lead железный рудник".equals(CompanionLocalCommands.route("проведи меня до железного рудника", "Олег", markers, true)),
                "«проведи меня до железного рудника»: " + CompanionLocalCommands.route("проведи меня до железного рудника", "Олег", markers, true));
        h.assertTrue("companion place lead дача".equals(CompanionLocalCommands.route("отведи меня к даче", "Олег", markers, true)),
                "«отведи меня к даче»: " + CompanionLocalCommands.route("отведи меня к даче", "Олег", markers, true));
        h.assertTrue("companion place guard дача".equals(CompanionLocalCommands.route("охраняй дачу", "Олег", markers, true)),
                "«охраняй дачу»: " + CompanionLocalCommands.route("охраняй дачу", "Олег", markers, true));
        h.assertTrue("companion place carry дом".equals(CompanionLocalCommands.route("отнеси ресы в дом", "Олег", markers, true)),
                "«отнеси ресы в дом»: " + CompanionLocalCommands.route("отнеси ресы в дом", "Олег", markers, true));
        // Case does not matter, and the name keeps its own spelling in the answer.
        h.assertTrue("companion place go Колодец".equals(CompanionLocalCommands.route("иди к КОЛОДЦУ", "Олег", List.of("Колодец"), true)),
                "Case: " + CompanionLocalCommands.route("иди к КОЛОДЦУ", "Олег", List.of("Колодец"), true));
        // The guard is one step, the post at the place; the carry has its second step, the things put down there.
        var guard = CompanionLocalCommands.actions("companion place guard дача");
        h.assertTrue(guard.size() == 1 && "protect".equals(guard.get(0).type()) && "post:дача".equals(guard.get(0).item()), "Guard plan: " + guard);
        var carry = CompanionLocalCommands.actions("companion place carry дом");
        h.assertTrue(carry.size() == 2 && "go_to_place".equals(carry.get(0).type()) && "store_items".equals(carry.get(1).type())
                && "resources".equals(carry.get(1).item()), "Carry plan: " + carry);
        h.succeed();
    }

    /** «Охраняй меня» is no marker (the word points at a person), and «до дома» without a marker stays the model's, not a question. */
    @GameTest(template = "empty")
    public static void peopleAndTheHomeWordAreNotMarkers(GameTestHelper h) {
        String guard = CompanionLocalCommands.route("охраняй меня", "Олег", List.of("дача"), true);
        h.assertTrue(guard == null || !guard.startsWith("companion place"),
                "«охраняй меня» became a place order: " + guard);
        var home = CompanionPlaceSpeech.parse("проведи меня до дома", "Олег", List.of("дача"), true);
        h.assertTrue(home.kind() == CompanionPlaceSpeech.Kind.NONE && home.question() == null,
                "«до дома» became a question: " + home.kind() + " " + home.question());
        h.succeed();
    }

    /** Names with digits and spaces are ordinary names: «дом2», «шахта 3», «железный рудник» resolve like any word. */
    @GameTest(template = "empty")
    public static void namesWithDigitsAndSpacesResolve(GameTestHelper h) {
        List<String> none = List.of();
        h.assertTrue("companion place remember дом2".equals(CompanionLocalCommands.route("запомни это дом2", "Олег", none, true)),
                "«запомни это дом2»: " + CompanionLocalCommands.route("запомни это дом2", "Олег", none, true));
        h.assertTrue("companion place go дом2".equals(CompanionLocalCommands.route("иди к дому2", "Олег", List.of("дом2"), true)),
                "«иди к дому2»: " + CompanionLocalCommands.route("иди к дому2", "Олег", List.of("дом2"), true));
        h.assertTrue("companion place go шахта 3".equals(CompanionLocalCommands.route("иди к шахте 3", "Олег", List.of("шахта 3"), true)),
                "«иди к шахте 3»: " + CompanionLocalCommands.route("иди к шахте 3", "Олег", List.of("шахта 3"), true));
        h.assertTrue("companion place go железный рудник".equals(CompanionLocalCommands.route("иди к железному руднику", "Олег", List.of("железный рудник"), true)),
                "«иди к железному руднику»: " + CompanionLocalCommands.route("иди к железному руднику", "Олег", List.of("железный рудник"), true));
        // At run time: remembering the name and walking to it.
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var remembered = CompanionEvents.executeAction(owner, "remember_place", "дом2", 1);
        h.assertTrue(remembered.success(), "«дом2» was refused: " + remembered.message());
        var markers = CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(markers.size() == 1 && markers.getFirst().name().equals("дом2"), "The name lost its digit: " + markers);
        var walked = CompanionEvents.executeAction(owner, "go_to_place", "дому2", 1);
        h.assertTrue(walked.success(), "«иди к дому2» was refused: " + walked.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeed();
    }

    /** «сад и огород», «дом и баня»: a name the screen accepts holds «и», and speech resolves it too. */
    @GameTest(template = "empty")
    public static void namesWithConjunctionsRememberAndWalk(GameTestHelper h) {
        List<String> none = List.of();
        h.assertTrue("companion place remember сад и огород".equals(CompanionLocalCommands.route("запомни это сад и огород", "Олег", none, true)),
                "«запомни это сад и огород»: " + CompanionLocalCommands.route("запомни это сад и огород", "Олег", none, true));
        h.assertTrue("companion place remember дом и баня".equals(CompanionLocalCommands.route("запомни это место, дом и баня", "Олег", none, true)),
                "«запомни это место, дом и баня»: " + CompanionLocalCommands.route("запомни это место, дом и баня", "Олег", none, true));
        h.assertTrue("companion place go сад и огород".equals(CompanionLocalCommands.route("иди к саду и огороду", "Олег", List.of("сад и огород"), true)),
                "«иди к саду и огороду»: " + CompanionLocalCommands.route("иди к саду и огороду", "Олег", List.of("сад и огород"), true));
        h.assertTrue("companion place lead дом и баня".equals(CompanionLocalCommands.route("веди меня к дому и бане", "Олег", List.of("сад и огород", "дом и баня"), true)),
                "«веди меня к дому и бане»: " + CompanionLocalCommands.route("веди меня к дому и бане", "Олег", List.of("сад и огород", "дом и баня"), true));
        // A request with steps still stays the model's: only a name the place parse resolved wins over «и»/«потом».
        h.assertTrue(CompanionLocalCommands.route("иди к озеру, потом домой", "Олег", List.of("дача"), true) == null,
                "A request with steps became a walk");
        // At run time: the name is remembered by speech and walked to.
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var remembered = CompanionEvents.executeAction(owner, "remember_place", "сад и огород", 1);
        h.assertTrue(remembered.success(), "«сад и огород» was refused: " + remembered.message());
        var markers = CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(markers.size() == 1 && markers.getFirst().name().equals("сад и огород"), "The name was cut: " + markers);
        var walked = CompanionEvents.executeAction(owner, "go_to_place", "саду и огороду", 1);
        h.assertTrue(walked.success(), "«иди к саду и огороду» was refused: " + walked.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeed();
    }

    /**
     * «иди к даче, потом домой»: the name resolves, but the words left after it are a second leg, so the model plans
     * both; a name that holds «и» itself leaves nothing, and a phrase that only softens the order stays one step.
     */
    @GameTest(template = "empty")
    public static void aSecondLegAfterAKnownNameGoesToTheModel(GameTestHelper h) {
        List<String> markers = List.of("дача");
        h.assertTrue(CompanionLocalCommands.route("иди к даче, потом домой", "Олег", markers, true) == null,
                "Two legs became one walk: " + CompanionLocalCommands.route("иди к даче, потом домой", "Олег", markers, true));
        h.assertTrue(CompanionLocalCommands.route("веди меня к даче, затем домой", "Олег", markers, true) == null,
                "«затем» lost the second leg: " + CompanionLocalCommands.route("веди меня к даче, затем домой", "Олег", markers, true));
        // A comma separates a second place just as well: «домой» is no word that softens the order.
        h.assertTrue(CompanionLocalCommands.route("иди к даче, домой", "Олег", markers, true) == null,
                "A comma and a second place became one walk: " + CompanionLocalCommands.route("иди к даче, домой", "Олег", markers, true));
        h.assertTrue(CompanionLocalCommands.route("отнеси ресы в дом, потом домой", "Олег", List.of("дом"), true) == null,
                "The carry kept only its first leg: " + CompanionLocalCommands.route("отнеси ресы в дом, потом домой", "Олег", List.of("дом"), true));
        h.assertTrue(CompanionLocalCommands.route("охраняй дачу, потом домой", "Олег", markers, true) == null,
                "The guard kept only its first leg: " + CompanionLocalCommands.route("охраняй дачу, потом домой", "Олег", markers, true));
        // The names that hold «и» themselves are one name: nothing is left after them, so they stay local.
        h.assertTrue("companion place go сад и огород".equals(CompanionLocalCommands.route("иди к саду и огороду", "Олег", List.of("сад и огород"), true)),
                "«сад и огород»: " + CompanionLocalCommands.route("иди к саду и огороду", "Олег", List.of("сад и огород"), true));
        h.assertTrue("companion place lead дом и баня".equals(CompanionLocalCommands.route("веди меня к дому и бане", "Олег", List.of("сад и огород", "дом и баня"), true)),
                "«дом и баня»: " + CompanionLocalCommands.route("веди меня к дому и бане", "Олег", List.of("сад и огород", "дом и баня"), true));
        // One leg stays local, and so does one leg with only the words that soften it.
        h.assertTrue("companion place go дача".equals(CompanionLocalCommands.route("иди к даче", "Олег", markers, true)),
                "«иди к даче»: " + CompanionLocalCommands.route("иди к даче", "Олег", markers, true));
        h.assertTrue("companion place go дача".equals(CompanionLocalCommands.route("иди к даче и всё", "Олег", markers, true)),
                "«иди к даче и всё»: " + CompanionLocalCommands.route("иди к даче и всё", "Олег", markers, true));
        h.assertTrue("companion place go дача".equals(CompanionLocalCommands.route("иди к даче, пожалуйста", "Олег", markers, true)),
                "«иди к даче, пожалуйста»: " + CompanionLocalCommands.route("иди к даче, пожалуйста", "Олег", markers, true));
        h.assertTrue("companion place guard дача".equals(CompanionLocalCommands.route("охраняй дачу и всё", "Олег", markers, true)),
                "«охраняй дачу и всё»: " + CompanionLocalCommands.route("охраняй дачу и всё", "Олег", markers, true));
        h.assertTrue("companion place carry дом".equals(CompanionLocalCommands.route("отнеси ресы в дом и всё", "Олег", List.of("дом"), true)),
                "«отнеси ресы в дом и всё»: " + CompanionLocalCommands.route("отнеси ресы в дом и всё", "Олег", List.of("дом"), true));
        h.succeed();
    }

    // ---- «забудь дачу»: the player's own list, one honest line, and no «какую?» for two named markers ----

    /** «забудь точку дачу», «забудь метку дачу», «забудь дачу», «удали точку дачу», «удали метку дачу»: the marker goes. */
    @GameTest(template = "empty")
    public static void everyForgetPhraseTakesTheMarkerItNamesOffTheList(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        for (String phrase : List.of("забудь точку дачу", "забудь метку дачу", "забудь дачу", "удали точку дачу", "удали метку дачу")) {
            store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
            var speech = CompanionPlaceSpeech.parse(phrase, "Олег", List.of("дача"), true);
            h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.FORGET && "дача".equals(speech.name()),
                    "«" + phrase + "»: " + speech.kind() + " «" + speech.name() + "»");
            h.assertTrue(speech.question() == null, "«" + phrase + "» asked instead of forgetting: " + speech.question());
            h.assertTrue("companion place forget дача".equals(CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), true)),
                    "«" + phrase + "» routed: " + CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), true));
            var forgotten = CompanionMarkerBoard.forgetSpoken(owner, speech.name());
            h.assertTrue(forgotten.count() == 1 && forgotten.message().contains("«дача»"), "«" + phrase + "» answer: " + forgotten.message());
            h.assertTrue(forgotten.message().chars().filter(ch -> ch == '?').count() == 0, "A question instead of the line: " + forgotten.message());
            h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "«" + phrase + "» left the marker: " + store.all(c.getOwnerId()));
        }
        h.succeed();
    }

    /** A name no marker has: one question with the known names, and the marker stays where it was. */
    @GameTest(template = "empty")
    public static void anUnknownForgetNameAsksOnceAndForgetsNothing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        var speech = CompanionPlaceSpeech.parse("забудь озеро", "Олег", List.of("дача"), true);
        h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.UNKNOWN, "Unknown forget name: " + speech.kind());
        h.assertTrue(speech.question() != null && speech.question().contains("«дача»"), "The known names are not listed: " + speech.question());
        h.assertTrue(speech.question().chars().filter(ch -> ch == '?').count() == 1, "Not one question: " + speech.question());
        h.assertTrue(asks(CompanionLocalCommands.route("забудь озеро", "Олег", List.of("дача"), true)), "An unknown name became a command");
        h.assertTrue(store.all(c.getOwnerId()).size() == 1, "An unknown name forgot the marker: " + store.all(c.getOwnerId()));
        // «Забудь остров» with the two islands he saved: no name fits, and the one question lists them both.
        var islands = CompanionPlaceSpeech.parse("забудь остров", "Олег", List.of("второй остров", "островок"), true);
        h.assertTrue(islands.question() != null && islands.question().contains("«второй остров»") && islands.question().contains("«островок»"),
                "The islands are not listed: " + islands.question());
        h.assertTrue(islands.question().chars().filter(ch -> ch == '?').count() == 1, "Not one question: " + islands.question());
        h.succeed();
    }

    /** «Забудь метку колодца» with «колодец» and «колодцы» saved: one question «какую?», and both stay. */
    @GameTest(template = "empty")
    public static void severalSimilarMarkersAskOnceAndBothStay(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition(), 1);
        store.add(c.getOwnerId(), "колодцы", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        var speech = CompanionPlaceSpeech.parse("забудь метку колодца", "Олег", List.of("колодец", "колодцы"), true);
        h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.AMBIGUOUS, "Similar markers: " + speech.kind());
        h.assertTrue(speech.question().contains("«колодец»") && speech.question().contains("«колодцы»"), "Both not named: " + speech.question());
        h.assertTrue(speech.question().chars().filter(ch -> ch == '?').count() == 1, "Not one question: " + speech.question());
        h.assertTrue(asks(CompanionLocalCommands.route("забудь метку колодца", "Олег", List.of("колодец", "колодцы"), true)),
                "An ambiguous name became a command");
        h.assertTrue(store.all(c.getOwnerId()).size() == 2, "An ambiguous name forgot a marker: " + store.all(c.getOwnerId()));
        h.succeed();
    }

    /** «Забудь всё» / «забудь все метки»: every marker goes, and the line names how many there were. */
    @GameTest(template = "empty")
    public static void forgettingEverythingNamesTheCountAndEmptiesTheList(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        for (int index = 1; index <= 3; index++)
            store.add(c.getOwnerId(), "метка" + index, h.getLevel().dimension(), c.blockPosition().offset(index, 0, 0), index);
        List<String> names = List.of("метка1", "метка2", "метка3");
        h.assertTrue(CompanionPlaceSpeech.parse("забудь всё", "Олег", names, true).kind() == CompanionPlaceSpeech.Kind.FORGET_ALL,
                "«забудь всё» is not the whole list");
        h.assertTrue("companion place forget".equals(CompanionLocalCommands.route("забудь все метки", "Олег", names, true)),
                "«забудь все метки» routed: " + CompanionLocalCommands.route("забудь все метки", "Олег", names, true));
        var forgotten = CompanionMarkerBoard.forgetAll(owner);
        h.assertTrue(forgotten.count() == 3 && forgotten.message().contains("3"), "No count: " + forgotten.message());
        h.assertTrue(forgotten.message().chars().filter(ch -> ch == '?').count() == 0, "A question instead of the line: " + forgotten.message());
        h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "The list is not empty: " + store.all(c.getOwnerId()));
        var again = CompanionMarkerBoard.forgetAll(owner);
        h.assertTrue(again.count() == 0 && again.message().contains("нет"), "An empty list: " + again.message());
        h.succeed();
    }

    /** «Забудь дом»: the marker of that name goes; with no such marker it is the home he knows, and the line says so. */
    @GameTest(template = "empty")
    public static void theHomeWordIsForgottenOnlyWhenAMarkerHasThatName(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        var home = CompanionPlaceSpeech.parse("забудь дом", "Олег", List.of("дача"), true);
        h.assertTrue(home.kind() == CompanionPlaceSpeech.Kind.HOME, "«забудь дом» without a marker: " + home.kind());
        h.assertTrue(home.question() != null && home.question().contains("дом") && home.question().chars().filter(ch -> ch == '?').count() == 0,
                "The home is not said as it is: " + home.question());
        h.assertTrue(asks(CompanionLocalCommands.route("забудь дом", "Олег", List.of("дача"), true)), "The home word became a command");
        h.assertTrue(store.all(c.getOwnerId()).size() == 1, "The home word forgot a marker: " + store.all(c.getOwnerId()));
        // A marker named «дом» is a marker: that word takes it off the list, and the neighbour stays.
        store.add(c.getOwnerId(), "дом", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        var marker = CompanionPlaceSpeech.parse("забудь дом", "Олег", List.of("дача", "дом"), true);
        h.assertTrue(marker.kind() == CompanionPlaceSpeech.Kind.FORGET && "дом".equals(marker.name()),
                "A marker «дом»: " + marker.kind() + " «" + marker.name() + "»");
        var forgotten = CompanionMarkerBoard.forgetSpoken(owner, marker.name());
        h.assertTrue(forgotten.count() == 1 && forgotten.message().contains("«дом»"), "The marker «дом» was not forgotten: " + forgotten.message());
        var left = store.all(c.getOwnerId());
        h.assertTrue(left.size() == 1 && left.getFirst().name().equals("дача"), "The home word forgot more: " + left);
        h.succeed();
    }

    /** With «Метки на карте» off the list is still the player's: «забудь дачу» takes the marker off it. */
    @GameTest(template = "empty")
    public static void forgettingWorksWithTheFeatureSwitchedOff(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        c.setMarkersEnabled(false);
        var speech = CompanionPlaceSpeech.parse("забудь дачу", "Олег", List.of("дача"), false);
        h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.FORGET, "A switched-off feature lost the forget word: " + speech.kind());
        h.assertTrue("companion place forget дача".equals(CompanionLocalCommands.route("забудь дачу", "Олег", List.of("дача"), false)),
                "A switched-off feature routed: " + CompanionLocalCommands.route("забудь дачу", "Олег", List.of("дача"), false));
        h.assertTrue(CompanionMarkerBoard.forgetSpoken(owner, speech.name()).count() == 1, "The marker stayed with the switch off");
        h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "The list is not empty: " + store.all(c.getOwnerId()));
        h.succeed();
    }

    /** Forgetting one marker leaves its neighbours, and a name that fits none changes nothing. */
    @GameTest(template = "empty")
    public static void forgettingOneMarkerLeavesItsNeighbours(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        store.add(c.getOwnerId(), "баня", h.getLevel().dimension(), c.blockPosition().offset(4, 0, 0), 3);
        var forgotten = CompanionMarkerBoard.forgetSpoken(owner, "даче");
        h.assertTrue(forgotten.count() == 1 && forgotten.message().contains("«дача»"), "The answer: " + forgotten.message());
        var left = store.all(c.getOwnerId());
        h.assertTrue(left.size() == 2 && left.stream().noneMatch(marker -> marker.name().equals("дача")), "The neighbours: " + left);
        h.assertTrue(CompanionMarkerBoard.forgetSpoken(owner, "озеру").count() == 0, "A name that fits none forgot something");
        h.assertTrue(store.all(c.getOwnerId()).size() == 2, "A name that fits none changed the list: " + store.all(c.getOwnerId()));
        h.succeed();
    }

    /** «Забудь дачу и колодец»: two names, two markers, both go — no «какую?». */
    @GameTest(template = "empty")
    public static void twoNamesInOneForgetPhraseAreBothForgotten(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        var speech = CompanionPlaceSpeech.parse("забудь дачу и колодец", "Олег", List.of("дача", "колодец"), true);
        h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.FORGET && speech.question() == null,
                "Two names became a question: " + speech.kind() + " " + speech.question());
        h.assertTrue("companion place forget дачу и колодец".equals(CompanionLocalCommands.route("забудь дачу и колодец", "Олег", List.of("дача", "колодец"), true)),
                "Two names routed: " + CompanionLocalCommands.route("забудь дачу и колодец", "Олег", List.of("дача", "колодец"), true));
        var forgotten = CompanionMarkerBoard.forgetSpoken(owner, speech.name());
        h.assertTrue(forgotten.count() == 2 && forgotten.message().contains("«дача»") && forgotten.message().contains("«колодец»"),
                "Both not named: " + forgotten.message());
        h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "A marker stayed: " + store.all(c.getOwnerId()));
        h.succeed();
    }

    /** Two markers named as two legs are no ambiguity: the model plans the whole route, not one walk. */
    @GameTest(template = "empty")
    public static void twoNamedLegsGoToTheModelInsteadOfAQuestion(GameTestHelper h) {
        List<String> islands = List.of("второй остров", "первый остров");
        String both = "иди на второй остров потом на первый остров, так 5 раз";
        var speech = CompanionPlaceSpeech.parse(both, "Олег", islands, true);
        h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.NONE && speech.question() == null,
                "Two islands became a question: " + speech.kind() + " " + speech.question());
        h.assertTrue(CompanionLocalCommands.route(both, "Олег", islands, true) == null, "Two islands became one walk");
        List<String> two = List.of("второй остров", "островок");
        String back = "иди на второй остров потом на островок и обратно, и так 5 раз";
        var islandAndIslet = CompanionPlaceSpeech.parse(back, "Олег", two, true);
        h.assertTrue(islandAndIslet.kind() == CompanionPlaceSpeech.Kind.NONE && islandAndIslet.question() == null,
                "The island and the islet became a question: " + islandAndIslet.kind() + " " + islandAndIslet.question());
        h.assertTrue(CompanionLocalCommands.route(back, "Олег", two, true) == null, "The island and the islet became one walk");
        // One place that several markers fit still asks once.
        var one = CompanionPlaceSpeech.parse("иди к колодцу", "Олег", List.of("колодец", "колодцы"), true);
        h.assertTrue(one.kind() == CompanionPlaceSpeech.Kind.AMBIGUOUS, "One place with two markers: " + one.kind());
        h.assertTrue(asks(CompanionLocalCommands.route("иди к колодцу", "Олег", List.of("колодец", "колодцы"), true)), "An ambiguous place walked");
        // «Иди к острову» with the two islands saved is still one question and no walk.
        var island = CompanionPlaceSpeech.parse("иди к острову", "Олег", two, true);
        h.assertTrue(island.question() != null && asks(CompanionLocalCommands.route("иди к острову", "Олег", two, true)),
                "The island word walked without asking: " + island.kind());
        // A single name with a return trip stays local.
        h.assertTrue("companion place go дача".equals(CompanionLocalCommands.route("иди к даче и обратно", "Олег", List.of("дача"), true)),
                "«иди к даче и обратно»: " + CompanionLocalCommands.route("иди к даче и обратно", "Олег", List.of("дача"), true));
        h.succeed();
    }

    /** «Иди ко мне» and «веди меня ко мне»: a person word is never a marker, even when a marker is called «мне». */
    @GameTest(template = "empty")
    public static void personWordsAreNeverMarkerNames(GameTestHelper h) {
        List<String> markers = List.of("мне", "дача");
        for (String phrase : List.of("иди ко мне", "иди к нам", "подойди ко мне", "веди меня ко мне")) {
            var speech = CompanionPlaceSpeech.parse(phrase, "Олег", markers, true);
            h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.NONE && speech.question() == null,
                    "«" + phrase + "»: " + speech.kind() + " " + speech.question());
        }
        h.assertTrue("companion summon".equals(CompanionLocalCommands.route("иди ко мне", "Олег", markers, true)),
                "«иди ко мне» lost the summon: " + CompanionLocalCommands.route("иди ко мне", "Олег", markers, true));
        h.assertTrue("companion place go дом".equals(CompanionLocalCommands.route("иди к дому", "Олег", List.of("дом"), true)),
                "«иди к дому»: " + CompanionLocalCommands.route("иди к дому", "Олег", List.of("дом"), true));
        h.assertTrue(CompanionPlaceSpeech.parse("забудь меня", "Олег", markers, true).kind() == CompanionPlaceSpeech.Kind.NONE,
                "«забудь меня» asked about a marker");
        h.succeed();
    }

    /** «Забудь цель» and «забудь задачу» stay the orders they were: the goal and stop grammar own those words. */
    @GameTest(template = "empty")
    public static void forgettingAnOrderIsNotAMarkerQuestion(GameTestHelper h) {
        List<String> markers = List.of("дача");
        h.assertTrue("companion goal cancel".equals(CompanionLocalCommands.route("забудь цель", "Олег", markers, true)),
                "«забудь цель»: " + CompanionLocalCommands.route("забудь цель", "Олег", markers, true));
        h.assertTrue(CompanionPlaceSpeech.parse("забудь цель", "Олег", markers, true).kind() == CompanionPlaceSpeech.Kind.NONE,
                "«забудь цель» asked about a marker");
        h.assertTrue(CompanionLocalCommands.route("забудь задачу", "Олег", markers, true) == null,
                "«забудь задачу» became a marker question: " + CompanionLocalCommands.route("забудь задачу", "Олег", markers, true));
        h.assertTrue(CompanionLocalCommands.route("забудь про молоко", "Олег", markers, true) == null,
                "«забудь про молоко» became a marker question: " + CompanionLocalCommands.route("забудь про молоко", "Олег", markers, true));
        h.succeed();
    }

    /**
     * A forget word about a thing, not about the list: «забудь, что я говорил», «забудь, где дача», «забудь всё про
     * молоко», «забудь всё про метку», «забудь про дачу» name no marker and stay the model's. «Забудь всё» and
     * «забудь все метки» still empty the list.
     */
    @GameTest(template = "empty")
    public static void aForgetWordAboutAThingLeavesTheListAlone(GameTestHelper h) {
        List<String> markers = List.of("дача", "колодец");
        for (String phrase : List.of("забудь, что я говорил", "забудь как мы ходили за грибами", "забудь когда это было",
                "забудь где дача", "забудь всё про молоко", "забудь всё про метку", "забудь про дачу", "забудь об этом")) {
            var speech = CompanionPlaceSpeech.parse(phrase, "Олег", markers, true);
            h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.NONE && speech.question() == null,
                    "«" + phrase + "» became a marker word: " + speech.kind() + " " + speech.question());
            h.assertTrue(CompanionLocalCommands.route(phrase, "Олег", markers, true) == null,
                    "«" + phrase + "» routed: " + CompanionLocalCommands.route(phrase, "Олег", markers, true));
        }
        // The whole list still goes: «забудь всё» with nothing after it, and «забудь все метки».
        h.assertTrue(CompanionPlaceSpeech.parse("забудь всё", "Олег", markers, true).kind() == CompanionPlaceSpeech.Kind.FORGET_ALL,
                "«забудь всё» is not the whole list");
        h.assertTrue(CompanionPlaceSpeech.parse("забудь все метки", "Олег", markers, true).kind() == CompanionPlaceSpeech.Kind.FORGET_ALL,
                "«забудь все метки» is not the whole list");
        // The list itself is untouched by the phrases that stayed the model's, and «забудь всё» empties it.
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        store.add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition(), 1);
        store.add(c.getOwnerId(), "колодец", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        h.assertTrue(CompanionPlaceSpeech.parse("забудь всё про молоко", "Олег", List.of("дача", "колодец"), true)
                        .kind() != CompanionPlaceSpeech.Kind.FORGET_ALL, "«забудь всё про молоко» emptied the list");
        h.assertTrue(store.all(c.getOwnerId()).size() == 2, "«забудь всё про молоко» changed the list: " + store.all(c.getOwnerId()));
        var forgotten = CompanionMarkerBoard.forgetAll(owner);
        h.assertTrue(forgotten.count() == 2 && store.all(c.getOwnerId()).isEmpty(),
                "«забудь всё» left markers: " + forgotten.count() + " " + store.all(c.getOwnerId()));
        h.succeed();
    }

    /** A coordinate triple is not a name: one question, and no marker is made. */
    @GameTest(template = "empty")
    public static void aCoordinateTripleAsksOneQuestionInsteadOfBecomingAMarker(GameTestHelper h) {
        var speech = CompanionPlaceSpeech.remember("запомни это место, 100, 64, 200", "Олег", true);
        h.assertTrue(speech.kind() == CompanionPlaceSpeech.Kind.COORDINATES, "A coordinate triple was taken: " + speech.kind());
        h.assertTrue(speech.question() != null && speech.question().contains("координаты"), "No honest question: " + speech.question());
        h.assertTrue(speech.question().chars().filter(ch -> ch == '?').count() == 1, "Not one question: " + speech.question());
        h.assertTrue(asks(CompanionLocalCommands.route("запомни это место, 100, 64, 200", "Олег", List.of(), true)),
                "The coordinate triple became a command");
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var result = CompanionEvents.executeAction(owner, "remember_place", "100, 64, 200", 1);
        h.assertTrue(!result.success() && result.message().contains("координаты"), "The server took the coordinates: " + result.message());
        h.assertTrue(CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId()).isEmpty(), "A coordinate marker was saved");
        h.succeed();
    }

    // ---- one honest question, never a guess ----

    /** The router's own question about a name: no command, no walk, and no request to the model. */
    private static boolean asks(String routed) {
        return routed != null && routed.startsWith(CompanionLocalCommands.PLACE_QUESTION);
    }

    /** An unknown name: exactly one question with the known names, and no trip. */
    @GameTest(template = "empty")
    public static void anUnknownNameAsksOnceAndStartsNoTrip(GameTestHelper h) {
        var result = CompanionPlaceSpeech.parse("иди к озеру", "Олег", List.of("дача", "колодец"), true);
        h.assertTrue(result.kind() == CompanionPlaceSpeech.Kind.UNKNOWN, "Unknown name: " + result.kind());
        h.assertTrue(result.question() != null && result.question().contains("«дача»") && result.question().contains("«колодец»"),
                "The known names are not listed: " + result.question());
        h.assertTrue(result.question().chars().filter(ch -> ch == '?').count() == 1, "Not one question: " + result.question());
        String asked = CompanionLocalCommands.route("иди к озеру", "Олег", List.of("дача", "колодец"), true);
        h.assertTrue((CompanionLocalCommands.PLACE_QUESTION + "unknown " + result.question()).equals(asked),
                "An unknown name is not the router's question: " + asked);
        // No markers at all: he says so and tells how to make one.
        var none = CompanionPlaceSpeech.parse("иди к озеру", "Олег", List.of(), true);
        h.assertTrue(none.kind() == CompanionPlaceSpeech.Kind.UNKNOWN && none.question().contains("Меток пока нет"),
                "No markers: " + none.question());
        h.succeed();
    }

    /** Two markers that fit the same name: one question, no trip, no guess. */
    @GameTest(template = "empty")
    public static void twoSimilarMarkersAskOnceAndStartNoTrip(GameTestHelper h) {
        var result = CompanionPlaceSpeech.parse("иди к колодцу", "Олег", List.of("колодец", "колодцы"), true);
        h.assertTrue(result.kind() == CompanionPlaceSpeech.Kind.AMBIGUOUS, "Similar markers: " + result.kind());
        h.assertTrue(result.question().contains("«колодец»") && result.question().contains("«колодцы»"), "Both not named: " + result.question());
        h.assertTrue(result.question().chars().filter(ch -> ch == '?').count() == 1, "Not one question: " + result.question());
        String asked = CompanionLocalCommands.route("иди к колодцу", "Олег", List.of("колодец", "колодцы"), true);
        h.assertTrue((CompanionLocalCommands.PLACE_QUESTION + "ambiguous " + result.question()).equals(asked),
                "An ambiguous name is not the router's question: " + asked);
        h.succeed();
    }

    /**
     * Task 93: the chat asks about a marker only when the router reached its place grammar. An order read before it runs:
     * «веди на восток 70 блоков» answered «Меток пока нет…», and so did «вернись к цели» and «отвези меня на другой берег».
     */
    @GameTest(template = "empty")
    public static void anOrderReadBeforeThePlacesIsNoMarkerQuestion(GameTestHelper h) {
        String[][] said = {
                {"веди на восток 70 блоков", "companion work walk_heading 70 east"},
                {"Олег, веди на северо-восток", "companion work walk_heading 0 northeast"},
                {"вернись к цели", "companion goal resume long"},
                {"иди в кровать", "companion sleep"},
                {"отвези меня на другой берег", "companion work row_boat 1 ride:look"}};
        for (String[] pair : said) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег", List.of(), true);
            h.assertTrue(pair[1].equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        // Two markers fit two words of the tail: the heading was read first all the same.
        String both = CompanionLocalCommands.route("веди на восток пока не найдем деревню", "Олег", List.of("восток", "деревня"), true);
        h.assertTrue("companion work walk_heading 0 east:village".equals(both), "With markers «восток», «деревня»: " + both);
        h.succeed();
    }

    /**
     * Tasks 112, 113: a side of the world the heading did not take («иди на север и добудь дерево») and a ride for the player
     * («отвези меня к озеру») with no marker of that name are the model's, never a question about a marker «север» or «озеру».
     */
    @GameTest(template = "empty")
    public static void aSideOfTheWorldOrARideIsNoMarkerQuestion(GameTestHelper h) {
        List<String> toModel = List.of("иди на север и добудь дерево", "иди на север, жди там", "Олег, сходи на юго-запад и принеси угля",
                "Олег, ИДИ НА СЕВЕР, ЖДИ ТАМ", "иди в сторону юга и добудь дерево", "иди в сторону севера, жди там",
                "отвези меня на север", "отвези меня к озеру", "отвези нас к пещере", "отвези меня к озеру, жди там",
                "отвези меня на север, стой там", "отвези пожалуйста меня к озеру", "отвезите меня к озеру");
        for (String said : toModel) {
            String routed = CompanionLocalCommands.route(said, "Олег", List.of(), true);
            h.assertTrue(routed == null, "«" + said + "» routed as " + routed);
        }
        // With the markers switched off, and with markers named «север» and «дача», it is the model's all the same: no bare
        // stay, no bag carried to the «дача» for a ride.
        for (String said : List.of("иди на север, жди там", "отвези меня к озеру, жди там")) {
            String routed = CompanionLocalCommands.route(said, "Олег", List.of(), false);
            h.assertTrue(routed == null, "Markers off: «" + said + "» routed as " + routed);
        }
        for (String said : List.of("иди на север, жди там", "отвези нас к даче", "отвези меня на дачу")) {
            String routed = CompanionLocalCommands.route(said, "Олег", List.of("север", "дача"), true);
            h.assertTrue(routed == null, "With markers: «" + said + "» routed as " + routed);
        }
        // «Забудь север» is a word about the list: it is still answered from it.
        h.assertTrue(asks(CompanionLocalCommands.route("забудь север", "Олег", List.of("дача"), true)), "«забудь север» is no question");
        // A marker of that name still takes the ride, and an unknown place and things to carry are still asked about.
        String ride = CompanionLocalCommands.route("отвези меня к озеру", "Олег", List.of("озеро"), true);
        h.assertTrue(ride != null && ride.startsWith("companion work row_boat 1 ride:marker:"), "A ride to the marker: " + ride);
        h.assertTrue(asks(CompanionLocalCommands.route("иди к озеру", "Олег", List.of(), true)), "«иди к озеру» is no question");
        h.assertTrue(asks(CompanionLocalCommands.route("отнеси ресы к озеру", "Олег", List.of(), true)), "«отнеси ресы к озеру» is no question");
        h.assertTrue(asks(CompanionLocalCommands.route("иди к северной ферме", "Олег", List.of(), true)), "A marker name is not a side");
        h.succeed();
    }

    /** At run time too: an unknown or ambiguous name is answered honestly, and no work order starts. */
    @GameTest(template = "empty")
    public static void theServerAnswersAnUnknownNameHonestly(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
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
        CompanionEntity c = spawn(h);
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

    // ---- the walk ----

    /** A marker ten blocks away: he walks there by the normal path and says where he arrived. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void heWalksToAMarkerInTheSameDimension(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos marker = h.absolutePos(new BlockPos(18, 1, 8));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), marker, 1);
        var result = CompanionEvents.executeAction(player(h, c), "go_to_place", "даче", 1);
        h.assertTrue(result.success(), "The walk was refused: " + result.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The walk is still running: " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().distSqr(marker) <= 4 * 4,
                    "He did not arrive: " + c.blockPosition() + " marker " + marker + " " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «дача»"), "No honest arrival: " + c.getLastTaskResult());
        });
    }

    /**
     * «Домой», «иди домой», «пойди домой», «сходи домой», «вернись домой»: the walk home is a local order, with a marker
     * named «дом» and without one, and with the markers switched off. A second leg stays the model's.
     */
    @GameTest(template = "empty")
    public static void theWalkHomeIsALocalOrderWithOrWithoutAMarker(GameTestHelper h) {
        for (String phrase : List.of("домой", "иди домой", "давай домой", "пойди домой", "сходи домой", "вернись домой", "Олег, иди домой!")) {
            String routed = CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), true);
            h.assertTrue("companion place go дом".equals(routed), "«" + phrase + "»: " + routed);
        }
        h.assertTrue("companion place go дом".equals(CompanionLocalCommands.route("иди домой", "Олег", List.of("дом"), true)),
                "A marker named «дом» was not taken: " + CompanionLocalCommands.route("иди домой", "Олег", List.of("дом"), true));
        // The home he knows needs no markers: the order works with the feature switched off too.
        h.assertTrue("companion place go дом".equals(CompanionLocalCommands.route("иди домой", "Олег", List.of(), false)),
                "A switched-off feature lost the walk home: " + CompanionLocalCommands.route("иди домой", "Олег", List.of(), false));
        h.assertTrue(CompanionLocalCommands.route("иди домой, потом к даче", "Олег", List.of("дача"), true) == null,
                "Two legs became one walk home: " + CompanionLocalCommands.route("иди домой, потом к даче", "Олег", List.of("дача"), true));
        h.succeed();
    }

    /** «Иди домой» with a marker named «дом»: he walks to that marker by the normal path, not to the home. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theWalkHomeGoesToAMarkerNamedHome(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos marker = h.absolutePos(new BlockPos(18, 1, 8));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", h.getLevel().dimension(), marker, 1);
        var result = CompanionEvents.executeAction(player(h, c), "go_to_place", "дом", 1);
        h.assertTrue(result.success(), "The walk home was refused: " + result.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The walk home is still running: " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().distSqr(marker) <= 4 * 4,
                    "He did not arrive at the marker: " + c.blockPosition() + " marker " + marker + " " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «дом»"), "No honest arrival: " + c.getLastTaskResult());
        });
    }

    private static PlannedAction markedStore(GameTestHelper h, String order) {
        String command = CompanionLocalCommands.route(order, "Олег", List.of("Северный склад"), true);
        h.assertTrue(command != null, "The marked chest order was not routed: " + order);
        var steps = CompanionLocalCommands.actions(command);
        h.assertTrue(steps.size() == 1 && "store_items".equals(steps.getFirst().type()), "Unexpected plan: " + steps);
        return steps.getFirst();
    }

    @GameTest(template = "empty")
    public static void onlyThePlayersDepositOrderCanNameAChestMarker(GameTestHelper h) {
        var simple = markedStore(h, "Сложи в сундук у метки «Северный склад»");
        h.assertTrue("marker:северный склад".equals(simple.location()) && simple.count() == PlannedAction.ALL_CARRIED
                && "resources".equals(simple.item()) && CompanionDialogue.acknowledge(List.of(simple)).isEmpty(), "Bad destination: " + simple);
        var suffix = markedStore(h, "Убери всё в сундук рядом с меткой Base give");
        h.assertTrue("marker:base give".equals(suffix.location()) && "all".equals(suffix.item()), "A name became a hand-over");
        var carried = markedStore(h, "Отнеси вещи в сундук около метки склад");
        h.assertTrue(carried.location().equals("marker:склад"), "A delivery went to an ordinary chest: " + carried);
        var plain = markedStore(h, "Сложи камень в сундук");
        h.assertTrue("near_player".equals(plain.location()) && plain.count() == 1, "Changed the ordinary chest order");
        h.assertTrue(CompanionLocalCommands.route("Не сложи вещи в сундук у метки склад", "Олег", List.of("склад"), true) == null,
                "Acted on a negation");

        var decoded = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString(
                "[{\"action\":\"store_items\",\"item\":\"minecraft:diamond\",\"count\":3}]")));
        var reply = CompanionPlanRequirements.apply("Сложи 3 алмаза в сундук у метки «Северный склад».", decoded);
        var step = reply.actions().getFirst();
        h.assertTrue(reply.actions().size() == 1 && step.location().equals(simple.location()) && step.count() == 3
                && "minecraft:diamond".equals(step.item()), "Lost the player's marker or changed the validated item: " + step);
        h.assertTrue(CompanionPlanRequirements.apply("Сложи 3 алмаза в сундук", decoded).equals(decoded), "Invented a marker");
        boolean refused = false;
        try {
            CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"store_items\",\"location\":\"marker:склад\"}]"));
        } catch (IllegalStateException expected) { refused = true; }
        h.assertTrue(refused, "The model supplied a marker of its own");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositLeavesTheNextOrderToTheModel(GameTestHelper h) {
        String order = "Сложи вещи в сундук у метки ";
        var names = List.of("склад", "сад", "сад и огород");
        for (String tail : List.of(" и отдай мне камень", ", потом пойди домой", " затем иди домой", " если сможешь", " возьми кирку")) {
            String local = CompanionLocalCommands.route(order + "склад" + tail, "Олег", names, true);
            h.assertTrue(local == null, "The deposit swallowed a second order: " + local);
        }
        for (String tail : List.of(", спасибо", " и всё", ", пожалуйста!")) {
            String local = CompanionLocalCommands.route(order + "склад" + tail, "Олег", names, true);
            h.assertTrue(local != null && "marker:склад".equals(CompanionLocalCommands.actions(local).getFirst().location()),
                    "The marker includes the polite ending: " + local);
        }
        String garden = CompanionLocalCommands.route(order + "сад и огород, спасибо", "Олег", names, true);
        h.assertTrue(garden != null && "marker:сад и огород".equals(CompanionLocalCommands.actions(garden).getFirst().location()),
                "Split a known name at the conjunction: " + garden);
        h.assertTrue(CompanionLocalCommands.route(order + "склад и отдай мне камень", "Олег", List.of(), true) == null,
                "A stale marker list swallowed the next step");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositCountsOnlyItsOwnItems(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:iron_ingot"}]
                """)));
        for (String order : List.of("Сложи железо в сундук у метки склад 2", "Отдай 3 камня, потом сложи железо в сундук у метки склад",
                "Сложи железо в сундук у метки склад и отдай мне 3 камня")) {
            var step = CompanionPlanRequirements.apply(order, plan).actions().getFirst();
            h.assertTrue(step.count() == PlannedAction.ALL_CARRIED && step.location().equals(order.endsWith("2") ? "marker:склад 2" : "marker:склад"),
                    "Count from the marker or another order: " + step);
        }
        var one = CompanionPlanRequirements.apply("Сложи один слиток железа в сундук у метки склад", plan);
        h.assertTrue(one.actions().getFirst().count() == 1, "An explicit one became the whole bag");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oneMarkedChestTakesBothOrdersAndTwoAskThePlayer(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone"},{"action":"store_items","item":"logs","count":1}]
                """)));
        var both = CompanionPlanRequirements.apply("Сложи камень и дерево в сундук у метки склад", plan);
        h.assertTrue(both.actions().size() == 2 && both.actions().getFirst().item().equals("stone") && both.actions().getLast().item().equals("logs")
                && both.actions().stream().allMatch(s -> s.location().equals("marker:склад") && s.count() == PlannedAction.ALL_CARRIED),
                "The single destination did not reach both steps: " + both);
        String split = "Сложи камень в сундук у метки склад и сложи дерево в сундук у метки дом";
        var same = CompanionPlanRequirements.apply(split.replace("дом", "склад"), plan);
        h.assertTrue(same.actions().equals(both.actions()), "The same name twice caused a question: " + same);
        var question = CompanionPlanRequirements.apply(split, plan);
        h.assertTrue(question.actions().isEmpty() && !question.text().isBlank() && !OpenRouterClient.wordsRefused(split, true, question),
                "The player did not get the destination question: " + question);
        h.assertTrue(OpenRouterClient.wordsRefused(split, true, new CompanionReply("Не знаю.", List.of())), "Accepted an unrelated refusal");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositSeparatesTheNameFromTheItem(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            var names = List.of("склад", "склад 2");
            CompanionMarkerView.deliver(names, true);
            var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"stone","count":3}]
                    """)));
            for (String order : List.of("Положи в сундук у метки склад камень", "Сложи в сундук у метки склад вещи",
                    "Положи в сундук у метки склад камень, пожалуйста",
                    "Убери в сундук у метки склад ресурсы", "Сложи камень в сундук у метки склад а потом иди домой")) {
                h.assertTrue(CompanionLocalCommands.route(order, "Олег", names, true) == null, "Swallowed the rest of the order");
                var step = CompanionPlanRequirements.apply(order, plan).actions().getFirst();
                h.assertTrue(step.location().equals("marker:склад") && step.count() == PlannedAction.ALL_CARRIED, "Wrong name or count: " + step);
            }
            var longer = CompanionPlanRequirements.apply("Сложи камень в сундук у метки склад восток", plan);
            h.assertTrue(longer.actions().getFirst().location().equals("marker:склад восток"), "Redirected an unknown longer name");
            var counted = CompanionPlanRequirements.apply("Положи в сундук у метки склад 2 три камня", plan).actions().getFirst();
            h.assertTrue(counted.location().equals("marker:склад 2") && counted.count() == 3, "Lost a trailing count: " + counted);
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedChestKeepsEveryItemAfterTheName(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад", "склад 2"), true);
            var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"stone"},{"action":"store_items","item":"logs","count":3},
                     {"action":"give_items","item":"minecraft:iron_ingot","count":2}]
                    """)));
            for (String tail : List.of("склад 2 камень и 3 бревна", "«склад 2» камень, три бревна")) {
                var steps = CompanionPlanRequirements.apply("Сложи в сундук у метки " + tail + " и отдай мне 2 железа", plan).actions();
                h.assertTrue(steps.size() == 3 && steps.get(0).count() == PlannedAction.ALL_CARRIED && steps.get(1).count() == 3
                        && steps.get(0).location().equals("marker:склад 2") && steps.get(1).location().equals("marker:склад 2")
                        && steps.get(2).equals(plan.actions().get(2)), "Lost the second quantity after the marker: " + steps);
            }
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedChestKeepsCountsWhenThePlanReordersItems(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"logs","count":3},{"action":"store_items","item":"stone"}]
                """)));
        for (String order : List.of("Сложи камень и 3 бревна в сундук у метки склад",
                "Сложи в сундук у метки «склад» камень и три бревна")) {
            var steps = CompanionPlanRequirements.apply(order, plan).actions();
            h.assertTrue(steps.size() == 2 && steps.getFirst().item().equals("logs") && steps.getFirst().count() == 3
                    && steps.getLast().item().equals("stone") && steps.getLast().count() == PlannedAction.ALL_CARRIED,
                    "Applied the quantity by step position: " + steps);
        }
        var other = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:lantern","count":1},{"action":"store_items","item":"stone"}]
                """)));
        var one = CompanionPlanRequirements.apply("Сложи камень и один фонарь в сундук у метки склад", other).actions();
        h.assertTrue(one.getFirst().count() == 1 && one.getLast().count() == PlannedAction.ALL_CARRIED,
                "Lost an explicit one for an unfamiliar name: " + one);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositHonorsWholeAndExplicitAmounts(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад"), true);
            for (String[] example : List.of(new String[]{"всё железо", "minecraft:iron_ingot"}, new String[]{"все алмазы", "minecraft:diamond"},
                    new String[]{"всю еду", "minecraft:bread"}, new String[]{"ещё железо", "minecraft:iron_ingot"},
                    new String[]{"все вещи", "all"}, new String[]{"один слиток", "minecraft:iron_ingot"}, new String[]{"все камни", "stone"})) {
                var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                        [{"action":"store_items","item":"%s"}]
                        """.formatted(example[1]))));
                String order = example[0].equals("все камни") ? "Сложи в сундук у метки склад все камни"
                        : "Сложи " + example[0] + " в сундук у метки склад";
                var step = CompanionPlanRequirements.apply(order, plan).actions().getFirst();
                int expected = example[0].equals("один слиток") ? 1 : PlannedAction.ALL_CARRIED;
                h.assertTrue(step.location().equals("marker:склад") && step.count() == expected, "Wrong amount for " + order + ": " + step);
            }
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestUsesAmountsBeforeAndAfterItsName(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад"), true);
            var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"stone","count":3},{"action":"store_items","item":"logs","count":4},
                     {"action":"store_items","item":"minecraft:iron_ingot"}]
                    """)));
            var pair = new CompanionReply("", plan.actions().subList(0, 2));
            for (String words : List.of("3 камня, и 4 бревна", "3 камня, 4 бревна", "3 камня и четыре бревна", "камень, и 4 бревна")) {
                var steps = CompanionPlanRequirements.apply("Сложи в сундук у метки склад " + words, pair).actions();
                h.assertTrue(steps.size() == 2 && steps.getFirst().count() == (words.startsWith("3") ? 3 : PlannedAction.ALL_CARRIED)
                        && steps.getLast().count() == 4 && steps.stream().allMatch(s -> s.location().equals("marker:склад")),
                        "Lost a list quantity after the name: " + words + " -> " + steps);
            }
            var three = CompanionPlanRequirements.apply("Сложи в сундук у метки склад 3 камня, и 4 бревна, и 2 железа", plan).actions();
            h.assertTrue(three.stream().map(PlannedAction::count).toList().equals(List.of(3, 4, 2))
                    && three.stream().allMatch(s -> s.location().equals("marker:склад")), "Lost a third quantity: " + three);
            var split = CompanionPlanRequirements.apply("Сложи камень в сундук у метки склад и 5 железа",
                    new CompanionReply("", List.of(plan.actions().getLast(), plan.actions().getFirst()))).actions();
            h.assertTrue(split.size() == 2 && split.getFirst().count() == 5 && split.getLast().count() == PlannedAction.ALL_CARRIED,
                    "The item before the chest hid the next quantity: " + split);
            var units = CompanionPlanRequirements.apply("Сложи камень в сундук у метки склад, 10 штук",
                    new CompanionReply("", List.of(plan.actions().getFirst()))).actions();
            h.assertTrue(units.size() == 1 && units.getFirst().count() == 10, "Lost the trailing quota: " + units);
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestRestoresAMissingCountAndKeepsTheNextOrder(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone"},{"action":"give_items","item":"minecraft:bread","count":1}]
                """)));
        for (String words : List.of("Сложи три камня в сундук у метки склад и отдай мне хлеб",
                "В сундук у метки склад сложи 3 камня и отдай мне хлеб")) {
            var steps = CompanionPlanRequirements.apply(words, plan).actions();
            h.assertTrue(steps.size() == 2 && steps.getFirst().count() == 3 && steps.getFirst().location().equals("marker:склад")
                    && steps.getLast().equals(plan.actions().getLast()), "Lost the player's quota: " + words + " -> " + steps);
        }
        var stone = new CompanionReply("", List.of(plan.actions().getFirst()));
        var group = CompanionPlanRequirements.apply("Сложи 3 булыжника в сундук у метки склад", stone).actions();
        h.assertTrue(group.size() == 1 && group.getFirst().count() == 3, "The stone group lost a specific amount: " + group);
        var diamond = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:diamond"}]
                """)));
        for (String words : List.of("Сложи 3 алмаза в сундук у метки склад", "Отнеси 3 алмаза в сундук около метки склад",
                "Не мог бы ты сложить три алмаза в сундук у метки склад?")) {
            var steps = CompanionPlanRequirements.apply(words, diamond).actions();
            h.assertTrue(steps.size() == 1 && steps.getFirst().count() == 3 && steps.getFirst().location().equals("marker:склад"),
                    "The marker or number was lost: " + words + " -> " + steps);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestNeverRedirectsAnotherChestOrGuessesAReserve(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone"},{"action":"store_items","item":"logs","count":3}]
                """)));
        for (String words : List.of("Сложи 3 бревна в сундук рядом, а камень сложи в сундук у метки склад",
                "Сложи камень в сундук у метки склад, а дерево в сундук", "Сложи вещи в сундук у метки склад, но инструменты не трогай",
                "Сложи камень в сундук у метки склад, оставь себе 5", "Сложи 0 камня в сундук у метки склад",
                "Сложи 65 камня в сундук у метки склад")) {
            var answer = CompanionPlanRequirements.apply(words, plan);
            h.assertTrue(answer.actions().isEmpty() && !answer.text().isBlank() && !OpenRouterClient.wordsRefused(words, true, answer),
                    "Guessing a destination or quantity: " + words + " -> " + answer);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestTakesNoForeignNumber(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад"), true);
            String chest = "в сундук у метки склад";
            // {phrase, the model's plan as item:count pairs (no count = the codec's one), expected counts of the chest steps}
            for (String[] example : List.of(
                    new String[]{"Сложи вещи " + chest + " и добудь 5 железа", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + " и подожди 5 минут", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + " и накопай 10 земли", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + " и убей 3 зомби", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + ", 5 минут подожди", "resources", "0"},
                    new String[]{"Сложи всё " + chest + " и добудь 5 железа", "all", "0"},
                    new String[]{"5 железа сложи " + chest, "minecraft:iron_ingot:5", "5"},
                    new String[]{"5 железа сложи " + chest, "minecraft:iron_ingot", "5"},
                    new String[]{"Возьми 3 алмаза из печи и положи " + chest, "minecraft:diamond:3", "3"},
                    new String[]{"Скрафти 4 факела и положи их " + chest, "minecraft:torch", "4"},
                    new String[]{"Сложи 5 еды " + chest, "minecraft:bread:3,minecraft:apple:2", "3,2"},
                    new String[]{"Сложи 20 брёвен " + chest, "minecraft:oak_log:12,minecraft:birch_log:8", "12,8"},
                    new String[]{"Сложи " + chest + " камень и 2 фонаря", "stone,minecraft:lantern:2", "0,2"},
                    new String[]{"Сложи 5 фонарей " + chest, "minecraft:lantern:5", "5"})) {
                List<String> json = new ArrayList<>();
                for (String step : example[1].split(",")) {
                    int colon = step.lastIndexOf(':');
                    boolean counted = colon >= 0 && Character.isDigit(step.charAt(colon + 1));
                    json.add("{\"action\":\"store_items\",\"item\":\"" + (counted ? step.substring(0, colon) + "\",\"count\":"
                            + step.substring(colon + 1) : step + "\"") + "}");
                }
                var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("[" + String.join(",", json) + "]")));
                var answer = CompanionPlanRequirements.apply(example[0], plan);
                var counts = answer.actions().stream().filter(s -> s.location().equals("marker:склад")).map(s -> String.valueOf(s.count())).toList();
                h.assertTrue(String.join(",", counts).equals(example[2]), "Wrong amounts: " + example[0] + " -> " + answer);
            }
            var two = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"minecraft:bread"},{"action":"store_items","item":"minecraft:apple"}]
                    """)));
            var asked = CompanionPlanRequirements.apply("Сложи 5 еды " + chest, two);
            h.assertTrue(asked.actions().isEmpty() && !asked.text().isBlank(), "One number became two quotas: " + asked);
            var iron = new CompanionReply("", List.of(new PlannedAction("store_items", 0, 1, "minecraft:iron_ingot")));
            var half = CompanionPlanRequirements.apply("Половину железа сложи " + chest, iron);
            h.assertTrue(half.actions().isEmpty() && !half.text().isBlank(), "A fraction moved everything: " + half);
            var lanterns = new CompanionReply("", List.of(new PlannedAction("store_items", 0, 1, "stone"),
                    new PlannedAction("store_items", 0, 1, "minecraft:lantern")));
            var missing = CompanionPlanRequirements.apply("Сложи " + chest + " камень и 2 фонаря", lanterns);
            h.assertTrue(missing.actions().isEmpty() && !missing.text().isBlank(), "An unknown count moved everything: " + missing);
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_all_picks")
    public static void aMarkedChestTakesAllToolsOnlyWhenAsked(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        placedByPlayer(h, player(h, c), target, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var decoded = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:iron_pickaxe"}]
                """)));
        var single = CompanionPlanRequirements.apply("Сложи железную кирку в сундук у метки склад", decoded);
        h.assertTrue(single.actions().getFirst().count() == 1, "A single tool became the entire stock");
        var plan = CompanionPlanRequirements.apply("Сложи все железные кирки в сундук у метки склад", decoded);
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-all-tools", () -> false);
        var result = CompanionPlanRunner.run(plan.actions(), port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the tool deposit");
            Container chest = (Container) h.getBlockEntity(target);
            h.assertTrue(count(chest, Items.IRON_PICKAXE) == 2 && count(c, Items.IRON_PICKAXE) == 0,
                    "The marked chest did not take both tools: " + result.join().report());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_all_iron")
    public static void allIronAtAMarkerMovesEveryIngot(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        placedByPlayer(h, player(h, c), target, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 40));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:iron_ingot"}]
                """));
        var plan = CompanionPlanRequirements.apply("Сложи всё железо в сундук у метки склад", new CompanionReply("", steps));
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-all-iron", () -> false);
        var result = CompanionPlanRunner.run(plan.actions(), port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the deposit");
            Container chest = (Container) h.getBlockEntity(target);
            h.assertTrue(count(chest, Items.IRON_INGOT) == 40 && count(c, Items.IRON_INGOT) == 0,
                    "Stored " + count(chest, Items.IRON_INGOT) + " of 40: " + result.join().report());
        });
    }

    @GameTest(template = "empty")
    public static void aStopBeforeAMarkedChestStillStops(GameTestHelper h) {
        h.assertTrue("companion stop".equals(CompanionLocalCommands.route("Стоп, не складывай вещи в сундук у метки склад", "Олег", List.of("склад"), true)),
                "A deposit hid the stop");
        h.assertTrue("companion stop".equals(CompanionLocalCommands.route("Нет, стоп, не складывай в сундук у метки склад", "Олег", List.of("склад"), true)),
                "A correction before stop hid the stop");
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_whole")
    public static void aModelDepositStoresAllIronAndOnlyTheRequestedStone(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        placedByPlayer(h, player(h, c), target, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 40));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 7));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад 2", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone","count":3},{"action":"store_items","item":"minecraft:iron_ingot"}]
                """));
        var plan = CompanionPlanRequirements.apply("Сложи в сундук у метки «склад 2» железо и 3 камня", new CompanionReply("", steps));
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-marker-count", () -> false);
        var result = CompanionPlanRunner.run(plan.actions(), port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for both deposits");
            Container chest = (Container) h.getBlockEntity(target);
            h.assertTrue(count(chest, Items.IRON_INGOT) == 40 && count(c, Items.IRON_INGOT) == 0
                    && count(chest, Items.COBBLESTONE) == 3 && count(c, Items.COBBLESTONE) == 4, "Wrong quotas: " + result.join().report());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_partial")
    public static void aMarkedTrappedChestReportsAPartialDepositOnce(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        placedByPlayer(h, player(h, c), target, Blocks.TRAPPED_CHEST);
        Container chest = (Container) h.getBlockEntity(target);
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.COBBLESTONE, i == 0 ? 61 : 64));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var step = markedStore(h, "Сложи камень в сундук у метки склад");
        h.assertTrue(c.startWork(step.type(), step.item(), step.count(), step.location()).success(), "Deposit refused");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.didLastTaskSucceed(), "The partial deposit must fail");
            String result = c.getLastTaskResult();
            h.assertTrue(chest.getItem(0).getCount() == 64 && count(c, Items.COBBLESTONE) == 4 && result.contains("Сложил 3 ")
                    && result.indexOf("Сложил") == result.lastIndexOf("Сложил"), "Wrong transfer or repeated count: " + result);
        });
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositKeepsTheValidatedPlan(GameTestHelper h) {
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:diamond","count":3},{"action":"give_items","item":"minecraft:stone","count":1}]
                """));
        var plan = new CompanionReply("", steps);
        String order = "Сложи 3 алмаза в сундук у метки склад и отдай мне камень";
        var reply = CompanionPlanRequirements.apply(order, plan);
        var store = reply.actions().getFirst();
        h.assertTrue(reply.actions().size() == 2 && reply.actions().getLast().equals(steps.getLast()) && reply.repeat() == plan.repeat()
                && store.location().equals("marker:склад") && store.count() == 3 && store.item().equals("minecraft:diamond"),
                "Lost the named chest or changed the validated plan: " + reply);
        var single = new CompanionReply("", List.of(steps.getFirst()));
        var polite = CompanionPlanRequirements.apply("Можешь сложить 3 алмаза в сундук у метки склад?", single);
        h.assertTrue(polite.actions().getFirst().equals(store), "The polite request lost its marker: " + polite);
        var reversed = CompanionPlanRequirements.apply("Отдай камень, потом сложи 3 алмаза в сундук у метки «Сад и огород», спасибо",
                new CompanionReply("", List.of(steps.getLast(), steps.getFirst())));
        h.assertTrue(reversed.actions().getFirst().equals(steps.getLast())
                && reversed.actions().getLast().location().equals("marker:сад и огород"), "Changed the wrong step: " + reversed);
        var placement = CompanionPlanRequirements.apply("Поставь печь внутри дома и сложи вещи в сундук у метки склад", single);
        h.assertTrue(placement.actions().size() == 2 && placement.actions().getLast().location().equals(store.location())
                && placement.actions().getLast().count() == PlannedAction.ALL_CARRIED
                && placement.actions().getFirst().location().equals("inside_house"), "The placement replaced the chest: " + placement);
        var ambiguous = CompanionPlanRequirements.apply("Сложи вещи в сундук у метки склад и сложи камень в сундук у метки дом",
                new CompanionReply("", List.of(steps.getFirst(), steps.getFirst())));
        h.assertTrue(ambiguous.actions().isEmpty() && !ambiguous.text().isBlank(), "Guessed the destination of two deposits");
        h.assertTrue(CompanionPlanRequirements.apply(order, new CompanionReply("", List.of())).actions().isEmpty(),
                "Added a deposit to an empty plan");
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_by_marker")
    public static void theNamedChestWinsOverAnOldChestAndItsGroups(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos old = new BlockPos(10, 1, 8), target = new BlockPos(22, 1, 8);
        placedByPlayer(h, player(h, c), old, Blocks.CHEST);
        placedByPlayer(h, player(h, c), target, Blocks.CHEST);
        Container other = (Container) h.getBlockEntity(old);
        other.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        c.setSearchRadius(8);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Северный склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var step = markedStore(h, "Олег, сложи вещи в сундук у метки «Северный склад».");
        var plan = List.of(step);
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-marker", () -> false);
        var result = CompanionPlanRunner.run(plan, port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the deposit");
            String report = result.join().report();
            h.assertTrue(count((Container) h.getBlockEntity(target), Items.COBBLESTONE) == 7 && count(other, Items.COBBLESTONE) == 2
                    && count(c, Items.COBBLESTONE) == 0, "The wrong chest got the stone: " + report);
            h.assertTrue(c.blockPosition().distSqr(h.absolutePos(target)) < 16, "Stored the stone from afar");
            h.assertTrue(CompanionDialogue.summarize(plan, report).contains("Северный склад"), "No destination in the answer: " + report);
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_count")
    public static void aCountedDepositUsesTheClosestChestToTheMarker(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        c.setOtherContainers(false);
        BlockPos other = new BlockPos(16, 1, 8), target = new BlockPos(22, 1, 8);
        placedByPlayer(h, player(h, c), other, Blocks.CHEST);
        placedByPlayer(h, player(h, c), target, Blocks.CHEST);
        Container farther = (Container) h.getBlockEntity(other);
        farther.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        c.setItem(1, new ItemStack(Items.OAK_LOG, 5));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var step = markedStore(h, "Сложи 3 камня в сундук у метки склад");
        var start = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(start.success(), start.message());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(count((Container) h.getBlockEntity(target), Items.COBBLESTONE) == 3 && count(farther, Items.COBBLESTONE) == 2
                    && count(c, Items.COBBLESTONE) == 4 && count(c, Items.OAK_LOG) == 5, "Wrong target, filter or count: " + c.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_moved")
    public static void movingTheMarkerOnTheWayCancelsTheDeposit(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos target = new BlockPos(22, 1, 8), moved = new BlockPos(10, 1, 8);
        placedByPlayer(h, player(h, c), target, Blocks.CHEST);
        placedByPlayer(h, player(h, c), moved, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        var markers = CompanionMarkers.get(h.getLevel().getServer());
        var marker = markers.add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1).marker();
        var step = markedStore(h, "Сложи в сундук у метки Склад");
        var start = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(start.success(), start.message());
        h.runAfterDelay(10, () -> h.assertTrue(markers.move(c.getOwnerId(), marker.id(), h.absolutePos(moved)), "Could not move the marker"));
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.didLastTaskSucceed() && c.getLastTaskResult().contains("Метка изменилась"), c.getLastTaskResult());
            h.assertTrue(((Container) h.getBlockEntity(target)).isEmpty() && ((Container) h.getBlockEntity(moved)).isEmpty()
                    && count(c, Items.COBBLESTONE) == 7, "Moved items after a change of destination");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_no_marker_chest")
    public static void aBlockedChestByTheMarkerNeverRedirectsTheDeposit(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos old = new BlockPos(10, 1, 8);
        placedByPlayer(h, player(h, c), old, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        c.setItem(1, new ItemStack(Items.CHEST));
        BlockPos blocked = new BlockPos(22, 1, 8);
        placedByPlayer(h, player(h, c), blocked, Blocks.CHEST);
        h.setBlock(blocked.above(), Blocks.STONE);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(blocked.west()), 1);
        var step = markedStore(h, "Сложи камень в сундук у метки Склад");
        h.assertTrue(c.startWork(step.type(), step.item(), step.count(), step.location()).success(), "Store refused");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.didLastTaskSucceed() && c.getLastTaskResult().contains("Склад"), c.getLastTaskResult());
            h.assertTrue(((Container) h.getBlockEntity(old)).isEmpty() && ((Container) h.getBlockEntity(blocked)).isEmpty()
                    && count(c, Items.COBBLESTONE) == 7 && count(c, Items.CHEST) == 1,
                    "Used an unrelated chest or placed a new one");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200, batch = "store_marker_refusals")
    public static void aMarkedDepositRequiresOneEnabledLocalMarker(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        var markers = CompanionMarkers.get(h.getLevel().getServer());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        var step = markedStore(h, "Положи камень в сундук у метки склад");
        var unnamed = markedStore(h, "Сложи вещи в сундук у метки");
        var empty = c.startWork(unnamed.type(), unnamed.item(), unnamed.count(), unnamed.location());
        h.assertTrue(!empty.success() && empty.message().contains("Название метки"), "A missing name became a plain chest order");
        var missing = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!missing.success() && missing.message().contains("Меток пока нет"), "No marker: " + missing.message());
        markers.add(c.getOwnerId(), "склад", Level.NETHER, c.blockPosition(), 1);
        var specific = markedStore(h, "Сложи в сундук у метки Северный склад");
        var unknown = c.startWork(specific.type(), specific.item(), specific.count(), specific.location());
        h.assertTrue(!unknown.success() && unknown.message().contains("Не знаю метки"), "Matched only part of the name: " + unknown.message());
        var far = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!far.success() && far.message().contains("другом измерении"), "Other world: " + far.message());
        markers.add(c.getOwnerId(), "склады", h.getLevel().dimension(), c.blockPosition(), 2);
        var exact = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!exact.success() && exact.message().contains("другом измерении"), "Lost the exact name: " + exact.message());
        var ambiguous = markedStore(h, "Положи камень в сундук у метки склада");
        var both = c.startWork(ambiguous.type(), ambiguous.item(), ambiguous.count(), ambiguous.location());
        h.assertTrue(!both.success() && both.message().contains("Какую"), "Ambiguous name: " + both.message());
        c.setMarkersEnabled(false);
        var off = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!off.success() && off.message().contains("выключены") && !c.hasActiveWorkOrder()
                && count(c, Items.COBBLESTONE) == 7, "Disabled markers: " + off.message());
        h.succeed();
    }

    /**
     * «Сложи домой» goes to the marker named «дом», not to the home the player named earlier: the store and the walk home
     * are one place (HMK72). The old home chest stays untouched even though it is nearer to him.
     */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void theStoreHomeGoesToTheMarkerNamedHome(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos oldChest = new BlockPos(1, 1, 8);
        placedByPlayer(h, owner, oldChest, Blocks.CHEST);
        BlockPos marker = new BlockPos(22, 1, 8);
        placedByPlayer(h, owner, marker, Blocks.CHEST);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", h.getLevel().dimension(), h.absolutePos(marker), 1);
        h.assertTrue(c.getPlacesForAi().contains("метка «дом»"), "The marker is not the home: " + c.getPlacesForAi());
        h.assertTrue(c.getPlacesForAi().contains("дом на " + h.absolutePos(marker).toShortString()), "The home is not at the marker: " + c.getPlacesForAi());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(c.startWork("store_items", "stone", 7, "home").success(), "Store home order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The store is still running: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed(), "The store failed: " + c.getLastTaskResult());
            h.assertTrue(count((Container) h.getBlockEntity(marker), Items.COBBLESTONE) == 7,
                    "The marker chest holds " + count((Container) h.getBlockEntity(marker), Items.COBBLESTONE) + " of 7: " + c.getLastTaskResult());
            h.assertTrue(count((Container) h.getBlockEntity(oldChest), Items.COBBLESTONE) == 0,
                    "The old home chest was used: " + c.getLastTaskResult());
        });
    }

    /** A marker «дом» in another dimension does not move the store home here: the named home stays the one he can walk to. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aMarkerInAnotherDimensionDoesNotMoveTheStoreHome(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos chest = new BlockPos(1, 1, 8);
        placedByPlayer(h, owner, chest, Blocks.CHEST);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", Level.NETHER, h.absolutePos(new BlockPos(22, 1, 8)), 1);
        h.assertTrue(c.getPlacesForAi().contains("назвал игрок"), "The named home was lost: " + c.getPlacesForAi());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(c.startWork("store_items", "stone", 7, "home").success(), "Store home order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The store is still running: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed(), "The store failed: " + c.getLastTaskResult());
            h.assertTrue(count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) == 7,
                    "The named home chest holds " + count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) + " of 7: " + c.getLastTaskResult());
        });
    }

    /** Markers switched off: a saved marker «дом» does not move the store home; the home he knows is used. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aSwitchedOffMarkerDoesNotMoveTheStoreHome(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos chest = new BlockPos(1, 1, 8);
        placedByPlayer(h, owner, chest, Blocks.CHEST);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", h.getLevel().dimension(), h.absolutePos(new BlockPos(22, 1, 8)), 1);
        c.setMarkersEnabled(false);
        h.assertTrue(c.getPlacesForAi().contains("назвал игрок"), "A switched-off marker is the home: " + c.getPlacesForAi());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(c.startWork("store_items", "stone", 7, "home").success(), "Store home order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The store is still running: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed(), "The store failed: " + c.getLastTaskResult());
            h.assertTrue(count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) == 7,
                    "The named home chest holds " + count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) + " of 7: " + c.getLastTaskResult());
        });
    }

    /** «Иди домой» with no marker of that name: the walk goes to the home he knows («это наш дом»), as the store trip does. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theWalkHomeGoesToTheHomeThePlayerNamed(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos home = owner.blockPosition();
        h.assertTrue(!c.blockPosition().equals(home), "He already stands at home");
        var result = CompanionEvents.executeAction(owner, "go_to_place", "дом", 1);
        h.assertTrue(result.success(), "The walk home was refused: " + result.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The walk home is still running: " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().distSqr(home) <= 4 * 4,
                    "He did not arrive home: " + c.blockPosition() + " home " + home + " " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Пришёл домой."), "No honest arrival home: " + c.getLastTaskResult());
        });
    }

    /** «Иди домой» when the home the player named stands in another dimension: said honestly, and no walk is begun. */
    @GameTest(template = "empty")
    public static void theHomeInAnotherDimensionIsAnsweredHonestly(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        h.assertTrue(CompanionEvents.executeAction(player(h, c), "set_home", "", 1).success(), "Home not taken");
        // The same save with the home in the Nether: what the player named in another world, as it comes back from a load.
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        CompoundTag home = saved.getCompound("HomePlace");
        h.assertTrue(!home.isEmpty(), "No home saved");
        home.putString("Dimension", "minecraft:the_nether");
        saved.put("HomePlace", home);
        c.readAdditionalSaveData(saved);
        var result = c.goToPlace("дом");
        h.assertTrue(!result.success(), "A walk home across dimensions reported success");
        h.assertTrue(result.message().contains("в другом измерении") && result.message().contains("nether"),
                "The other dimension is not said: " + result.message());
        h.assertTrue(c.workPhase().isEmpty(), "He walked off: " + c.workPhase());
        h.succeed();
    }

    /**
     * A home named in the Nether while a building of the player's stands here: the named home is the home, so «иди домой»
     * says the other dimension instead of walking to the build in this one, which CompanionPlaces.home() falls back to.
     */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theNamedHomeInAnotherDimensionOutranksTheBuildHere(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        // A chest of his on the surface: a building of his here, which CompanionPlaces.home() would take for a home.
        placedByPlayer(h, owner, new BlockPos(18, 1, 8), Blocks.CHEST);
        h.assertTrue(c.getPlacesForAi().contains("дом на "), "No home of his in this dimension to fall back to: " + c.getPlacesForAi());
        // The same save with the named home in the Nether: what the player named in another world, as it comes back from a load.
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        CompoundTag home = saved.getCompound("HomePlace");
        h.assertTrue(!home.isEmpty(), "No home saved");
        home.putString("Dimension", "minecraft:the_nether");
        saved.put("HomePlace", home);
        c.readAdditionalSaveData(saved);
        h.assertTrue(c.getPlacesForAi().contains("дом на "), "The build here was lost, so nothing was skipped: " + c.getPlacesForAi());
        var result = c.goToPlace("дом");
        h.assertTrue(!result.success(), "A walk home across dimensions reported success");
        h.assertTrue(result.message().contains("в другом измерении") && result.message().contains("nether"),
                "The other dimension is not said: " + result.message());
        h.assertTrue(c.workPhase().isEmpty(), "He walked off to the build here: " + c.workPhase());
        String said = CompanionDialogue.summarize(List.of(new PlannedAction("go_to_place", 0, 1, "дом")), "План остановлен: " + result.message());
        h.assertTrue(said.equals("Дом в другом измерении — туда пешком не дойти. Горящего портала туда я не знаю: проведи меня мимо него — запомню."), "Not said as the home: " + said);
        h.succeed();
    }

    /** A marker in the Nether while he is in the overworld: said as it is, no walk and no timeout. */
    @GameTest(template = "empty")
    public static void aMarkerInAnotherDimensionIsAnsweredHonestly(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        BlockPos marker = h.absolutePos(new BlockPos(40, 64, 40));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "портал", Level.NETHER, marker, 1);
        var result = CompanionEvents.executeAction(player(h, c), "go_to_place", "порталу", 1);
        h.assertTrue(!result.success(), "A walk into another dimension reported success");
        h.assertTrue(result.message().contains("в другом измерении") && result.message().contains("nether"),
                "The other dimension is not said: " + result.message());
        h.assertTrue(c.workPhase().isEmpty(), "He walked off into another dimension: " + c.workPhase());
        var listed = CompanionMarkerBoard.places(player(h, c));
        h.assertTrue(listed.size() == 1 && "nether".equals(listed.getFirst().world()), "The settings list lost the world: " + listed);
        h.succeed();
    }

    /** An owner online in the Nether while he stands in the Overworld: his feet are saved, and the line says so. */
    @GameTest(template = "empty")
    public static void anOwnerOnlineInAnotherDimensionIsSaidHonestly(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        owner.teleportTo(nether, 1000.5, 70, 1000.5, 0, 0);
        h.assertTrue(owner.level() == nether, "The owner is not in the Nether: " + owner.level().dimension().location());
        h.assertTrue(!owner.blockPosition().equals(c.blockPosition()), "The two dimensions share a point");
        var result = c.rememberPlace("портал");
        h.assertTrue(result.success(), "The marker was refused: " + result.message());
        h.assertTrue(result.message().contains("стою я"), "The owner's point in another dimension was taken as his: " + result.message());
        h.assertTrue(!result.message().contains("в другом мире"),
                "The marker was placed in the owner's dimension: " + result.message());
        var markers = CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(markers.size() == 1, "Not saved: " + markers);
        var marker = markers.getFirst();
        h.assertTrue(marker.pos().equals(c.blockPosition()), "Not his own feet: " + marker.pos() + " he at " + c.blockPosition());
        h.assertTrue(marker.dimension().equals(h.getLevel().dimension()), "The marker took the owner's dimension: " + marker.dimension());
        h.succeed();
    }

    /** A marker moved three blocks above him: an honest «нет пути», and the plan ends instead of walking forever. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aMarkerAboveHisHeadEndsWithAnHonestNoPath(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        var marker = store.add(c.getOwnerId(), "высоко", h.getLevel().dimension(), c.blockPosition(), 1).marker();
        BlockPos above = c.blockPosition().offset(2, 3, 0);
        h.assertTrue(CompanionMarkerBoard.move(owner, marker.id(), above.getX(), above.getY(), above.getZ()), "The move was refused");
        var plan = CompanionPlanRunner.run(List.of(new PlannedAction("go_to_place", 0, 1, "высоко")),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-marker-above", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The walk to the marker above never ended: " + c.getLastTaskResult());
            var outcome = plan.join();
            h.assertTrue(outcome.report().contains("нет пути") && outcome.report().contains("«высоко»"),
                    "No honest no-path answer: " + outcome.report());
            h.assertTrue(outcome.recoveries() == 0 && !outcome.report().contains("Повтор шага"),
                    "The no-path walk was retried: " + outcome.report());
        });
    }

    // ---- the settings list ----

    /** Renaming keeps the point and the id; a name another marker has is refused. */
    @GameTest(template = "empty")
    public static void renamingAMarkerKeepsItsPlaceAndRefusesDuplicates(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        h.assertTrue(tooLong.message().equals(CompanionMarkerNames.refusal("а".repeat(CompanionMarkerNames.MAX + 1))),
                "The board's length line differs from the one source: " + tooLong.message());
        var coordinates = CompanionMarkerBoard.save(owner, second.id(), "100, 64, 200", wanted.getX(), wanted.getY(), wanted.getZ());
        h.assertTrue(coordinates.message().contains("координаты"), "No coordinates line: " + coordinates.message());
        h.assertTrue(coordinates.message().equals(CompanionMarkerNames.refusal("100, 64, 200")),
                "The board's coordinate line differs from the one source: " + coordinates.message());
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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

    /** The chat's recognition copy follows every settings change at once, and pull reads the list on the server thread. */
    @GameTest(template = "empty")
    public static void theRecognitionCopyFollowsTheServerList(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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

    /** Twenty markers are the limit: the twenty-first evicts the oldest and the answer names it. */
    @GameTest(template = "empty")
    public static void theTwentyFirstMarkerEvictsTheOldestWithAnHonestLine(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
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
        CompanionEntity c = spawn(h);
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
        list.add(markerTag(UUID.randomUUID(), "дача", "minecraft:overworld", 1, 64, 2, 5));
        list.add(markerTag(UUID.randomUUID(), "", "minecraft:overworld", 0, 0, 0, 6));
        list.add(markerTag(UUID.randomUUID(), "а".repeat(CompanionMarkerNames.MAX + 1), "minecraft:overworld", 0, 0, 0, 7));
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
        badEntries.add(markerTag(UUID.randomUUID(), "колодец", "not a location", 2, 64, 3, 9));
        badEntries.add(markerTag(UUID.randomUUID(), "а".repeat(CompanionMarkerNames.MAX + 1), "minecraft:overworld", 2, 64, 3, 10));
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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
        CompanionEntity c = spawn(h);
        ServerPlayer owner = player(h, c);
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

    // ---- the codec and the plan ----

    /** Both actions are accepted with a name; empty, long, coordinate and unknown-field steps spoil the plan. */
    @GameTest(template = "empty")
    public static void theCodecTakesBothActionsAndRefusesBadOnes(GameTestHelper h) {
        var remembered = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"remember_place\",\"item\":\"дача\"}]"));
        h.assertTrue(remembered.size() == 1 && "remember_place".equals(remembered.getFirst().type()) && "дача".equals(remembered.getFirst().item()),
                "remember_place: " + remembered);
        var went = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"go_to_place\",\"item\":\"железный рудник\"}]"));
        h.assertTrue(went.size() == 1 && "go_to_place".equals(went.getFirst().type()) && "железный рудник".equals(went.getFirst().item()),
                "go_to_place: " + went);
        String longest = "а".repeat(CompanionMarkerNames.MAX);
        var longestPlan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"go_to_place\",\"item\":\"" + longest + "\"}]"));
        h.assertTrue(longestPlan.size() == 1 && longest.equals(longestPlan.getFirst().item()), "A 24-character name was refused");
        for (String bad : List.of(
                "[{\"action\":\"remember_place\",\"item\":\"\"}]",
                "[{\"action\":\"remember_place\",\"item\":\"" + "а".repeat(CompanionMarkerNames.MAX + 1) + "\"}]",
                "[{\"action\":\"go_to_place\",\"item\":\"100, 64, 200\"}]",
                "[{\"action\":\"go_to_place\",\"item\":\"дача\",\"count\":2}]",
                "[{\"action\":\"go_to_place\",\"item\":\"дача\",\"location\":\"inside_house\"}]",
                "[{\"action\":\"fly_to_place\",\"item\":\"дача\"}]",
                "[{\"action\":\"remember_place\"}]")) {
            boolean refused = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(bad)); } catch (RuntimeException expected) { refused = true; }
            h.assertTrue(refused, "Accepted: " + bad);
        }
        h.assertTrue(CompanionPlanCodec.ACTIONS.contains("remember_place") && CompanionPlanCodec.ACTIONS.contains("go_to_place"),
                "The actions are not offered to the model");
        h.succeed();
    }

    /** The local command becomes the plan step: remembering keeps the name, going keeps the name as it was said. */
    @GameTest(template = "empty")
    public static void placeActionParsesRememberAndGo(GameTestHelper h) {
        var remember = CompanionLocalCommands.action("companion place remember железный рудник");
        h.assertTrue("remember_place".equals(remember.type()) && "железный рудник".equals(remember.item()) && remember.count() == 1,
                "remember_place step: " + remember);
        var go = CompanionLocalCommands.action("companion place go дом2");
        h.assertTrue("go_to_place".equals(go.type()) && "дом2".equals(go.item()) && go.count() == 1, "go_to_place step: " + go);
        var rememberPlan = CompanionLocalCommands.actions("companion place remember дача");
        h.assertTrue(rememberPlan.size() == 1 && "remember_place".equals(rememberPlan.getFirst().type()),
                "The remember plan is not one step: " + rememberPlan);
        h.succeed();
    }

    /** A named place neither gives nor takes an item: a parked smelt does not hold it back. */
    @GameTest(template = "empty")
    public static void aNamedPlaceDoesNotWaitForAParkedSmelt(GameTestHelper h) {
        var parked = List.of(new CompanionParkHold.Parked("minecraft:raw_iron", "minecraft:iron_ingot"));
        h.assertTrue(!CompanionParkHold.held(List.of(new PlannedAction("go_to_place", 0, 1, "дача")), parked),
                "The walk waited for the parked smelt");
        h.assertTrue(!CompanionParkHold.held(List.of(new PlannedAction("remember_place", 0, 1, "дача")), parked),
                "Remembering waited for the parked smelt");
        // Control: a hand-over of the parked product still waits.
        h.assertTrue(CompanionParkHold.held(List.of(new PlannedAction("give_items", 0, 1, "minecraft:iron_ingot")), parked),
                "A product hand-over stopped waiting");
        h.succeed();
    }

    /** remember_place then go_to_place in one plan: both run in order, and the walk is waited for by its work id. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void thePlanRunsRememberThenGoInOrder(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        var plan = CompanionPlanRunner.run(List.of(
                        new PlannedAction("remember_place", 0, 1, "дача"),
                        new PlannedAction("go_to_place", 0, 1, "дача")),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-marker-plan", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + c.getLastTaskResult());
            var outcome = plan.join();
            int saved = outcome.report().indexOf("Запомнил место «дача»");
            int arrived = outcome.report().indexOf("Пришёл к метке «дача»");
            h.assertTrue(saved >= 0 && arrived > saved, "Not in order: " + outcome.report());
            h.assertTrue(outcome.skipped().isEmpty() && !outcome.report().contains("Не выполнено"), "A step was skipped: " + outcome.report());
            h.assertTrue(CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId()).size() == 1,
                    "The marker is missing: " + CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId()));
        });
    }

    /**
     * The runner waits for the walk itself: the plan stays running while he is still on his way and reports the arrival
     * only after it, rather than treating the walk as done when it is dispatched.
     */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theRunnerWaitsForTheWalkBeforeReportingIt(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        BlockPos marker = h.absolutePos(new BlockPos(22, 1, 20));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), marker, 1);
        var plan = CompanionPlanRunner.run(List.of(new PlannedAction("go_to_place", 0, 1, "дача")),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-marker-waits", () -> false));
        // Five ticks in, the walk is still going: a plan that does not wait would already have reported it done.
        h.runAfterDelay(5, () -> {
            h.assertTrue(!plan.isDone(), "The plan reported the walk done while he was still walking: " + c.getLastTaskResult());
            h.assertTrue(c.workPhase().startsWith("PLACE"), "The walk is not the running work: " + c.workPhase());
            h.assertTrue(c.blockPosition().distSqr(marker) > 4 * 4, "He arrived before the plan was checked: " + c.blockPosition());
        });
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + c.getLastTaskResult());
            var outcome = plan.join();
            h.assertTrue(outcome.report().contains("Пришёл к метке «дача»"), "No arrival in the plan: " + outcome.report());
            h.assertTrue(c.blockPosition().distSqr(marker) <= 4 * 4, "He did not arrive: " + c.blockPosition() + " marker " + marker);
        });
    }

    /** A plan whose walk names no known marker: the honest answer is the plan's answer, and no trip starts. */
    @GameTest(template = "empty")
    public static void thePlanAnswersAnUnknownMarkerHonestly(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), c.blockPosition().offset(4, 0, 0), 1);
        var plan = CompanionPlanRunner.run(List.of(new PlannedAction("go_to_place", 0, 1, "озеро")),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-marker-unknown", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + c.getLastTaskResult());
            var outcome = plan.join();
            h.assertTrue(outcome.report().contains("Не знаю метки «озеро»") && outcome.report().contains("«дача»"),
                    "No honest answer in the plan: " + outcome.report());
            h.assertTrue(outcome.recoveries() == 0 && !outcome.report().contains("Повтор шага"),
                    "An unknown name was retried: " + outcome.report());
            h.assertTrue(c.workPhase().isEmpty(), "A trip started for an unknown name: " + c.workPhase());
        });
    }

    /** A plan step whose marker is in another dimension: said honestly, and not retried. */
    @GameTest(template = "empty")
    public static void aCrossDimensionPlanStepIsNotRetried(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "портал", Level.NETHER, h.absolutePos(new BlockPos(40, 64, 40)), 1);
        var plan = CompanionPlanRunner.run(List.of(new PlannedAction("go_to_place", 0, 1, "порталу")),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-marker-nether-plan", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + c.getLastTaskResult());
            var outcome = plan.join();
            h.assertTrue(outcome.report().contains("в другом измерении") && outcome.report().contains("nether"),
                    "The other dimension is not said: " + outcome.report());
            h.assertTrue(outcome.recoveries() == 0 && !outcome.report().contains("Повтор шага"),
                    "The cross-dimension step was retried: " + outcome.report());
            h.assertTrue(c.workPhase().isEmpty(), "He walked off into another dimension: " + c.workPhase());
        });
    }

    // ---- fixtures ----

    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
    }

    /** How many of the item a chest holds, in all slots. */
    private static int count(Container container, Item item) {
        int found = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(item)) found += stack.getCount();
        }
        return found;
    }

    /** A block set down by the player, as the game tells it (CompanionPlayerBuilds learns his buildings so). */
    private static void placedByPlayer(GameTestHelper h, ServerPlayer player, BlockPos cell, Block block) {
        h.setBlock(cell, block);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)),
                Blocks.GRASS_BLOCK.defaultBlockState(), player));
    }

    /** One saved marker as the store writes it, for the load tests. */
    private static CompoundTag markerTag(UUID id, String name, String dimension, int x, int y, int z, long created) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name);
        tag.putString("dimension", dimension);
        tag.putInt("x", x);
        tag.putInt("y", y);
        tag.putInt("z", z);
        tag.putLong("created", created);
        return tag;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setFollowing(false);
        // The world's store outlives a test: this owner starts with no markers of his own.
        var store = CompanionMarkers.get(h.getLevel().getServer());
        for (var marker : store.all(owner.getUUID())) store.remove(owner.getUUID(), marker.id());
        return companion;
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }
}
