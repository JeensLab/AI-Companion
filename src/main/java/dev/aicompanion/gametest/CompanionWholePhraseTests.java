package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** A direct command is the whole order, not a word inside a longer phrase (#259): the stream's phrases go to the model. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWholePhraseTests {
    @GameTest(template = "empty")
    public static void aNameQuestionIsTheWholePhrase(GameTestHelper h) {
        for (String asked : List.of("как тебя зовут?", "Привет, как тебя зовут?", "Какое у тебя имя?", "Слушай, а как к тебе обращаться?", "Твоё имя?",
                "Олег, как тебя зовут?", "как тебя зовут, Олег?", "Здравствуйте, как тебя зовут…", "Эй, Олег — как тебя зовут?"))
            h.assertTrue(CompanionIdentity.isNameQuestion(asked, "Олег"), "Not a name question: " + asked);
        for (String said : List.of("Слушай, а тебе нравится твоё имя, Олег? Оцени от 1 до 10", "нравится твоё имя?", "как тебя зовут друзья в деревне?"))
            h.assertFalse(CompanionIdentity.isNameQuestion(said, "Олег"), "Taken for a name question: " + said);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void intoThePortalIsAnOrderToGoInNotAMarker(GameTestHelper h) {
        List<String> none = List.of(), well = List.of("колодец");
        for (String said : List.of("иди в портал, зайди в портал", "иди в портал", "иди в этот портал", "Олег, зайди в незер")) {
            var place = CompanionPlaceSpeech.parse(said, "Олег", none, true);
            h.assertTrue(place.question() == null, "Asked about a marker: " + said + " → " + place.question());
            h.assertValueEqual(CompanionLocalCommands.route(said, "Олег", none, true), "companion enter_portal", said);
        }
        h.assertValueEqual(CompanionLocalCommands.route("иди к колодцу", "Олег", well, true), "companion place go колодец", "marker");
        h.assertTrue(CompanionPlaceSpeech.parse("иди к колодцу", "Олег", none, true).question() != null, "An unknown marker is no longer asked about");
        h.succeed();
    }

    /** Questions and errands with an order's word inside stay the model's; the order itself is still a command. */
    @GameTest(template = "empty")
    public static void aPhraseWithAnOrdersWordInsideGoesToTheModel(GameTestHelper h) {
        List<String> none = List.of();
        for (String said : List.of("а не маленький ли дом 7×7, это единственный, который ты можешь строить?",
                "как закончишь переплавлять железо, возвращайся домой, ладно?", "не жди"))
            h.assertTrue(CompanionLocalCommands.route(said, "Олег", none, true) == null && CompanionPlaceSpeech.parse(said, "Олег", none, true).question() == null,
                    "Not the model's: " + said + " → " + CompanionLocalCommands.route(said, "Олег", none, true));
        h.assertValueEqual(CompanionLocalCommands.route("жди меня у дома", "Олег", none, true), "companion stay", "a real wait");
        h.succeed();
    }
}
