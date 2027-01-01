package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkerNames;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlaceSpeechTests {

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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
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
}
