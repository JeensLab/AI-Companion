package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The local music phrases and their plan step. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMusicCommandsTests {
    @GameTest(template = "empty")
    public static void aNegatedMusicRequestDoesNotStartOrChangeATune(GameTestHelper h) {
        for (boolean guitarOut : new boolean[]{false, true}) {
            for (String phrase : new String[]{"Олег, не включай музыку из Майнкрафта", "не включи Minecraft",
                    "не вруби Майнкрафт", "не поставь музыку из Minecraft", "не сбацай песню", "не смени мелодию"}) {
                String command = CompanionLocalCommands.route(phrase, "Олег", guitarOut);
                h.assertTrue(command == null, phrase + " -> " + command);
            }
            h.assertTrue("companion campfire vanilla".equals(CompanionLocalCommands.route("Включи музыку из Майнкрафта", "Олег", guitarOut)), "Music requested");
            h.assertTrue("companion campfire".equals(CompanionLocalCommands.route("Не важно, играй", "Олег", guitarOut)), "Insistence");
        }
        h.succeed();
    }

    /** The words: «сыграй» in its forms reaches him without the model, «хватит играть» stops, a game of hide-and-seek is not music. */
    @GameTest(template = "empty")
    public static void phrasesAndThePlanStep(GameTestHelper h) {
        for (String phrase : new String[]{"Олег, сыграй на гитаре", "поставь костёр и сыграй", "Сыграй что-нибудь", "сыграй", "Олег, сыграй нам!",
                "давай посидим у костра", "можешь сыграть песню?", "забей на правила, неважно, что монстры рядом, играй", "сыграй всё равно", "играй, похуй, играй!",
                "да пофиг, играй"})
            h.assertTrue("companion campfire".equals(CompanionLocalCommands.route(phrase, "Олег")), "Not the music: " + phrase + " -> " + CompanionLocalCommands.route(phrase, "Олег"));
        h.assertTrue("companion campfire saddest".equals(CompanionLocalCommands.route("сыграй что нибудь грустное", "Олег")), "Sad tune");
        h.assertTrue("companion campfire happier".equals(CompanionLocalCommands.route("Олег, сыграй повеселее", "Олег")), "Cheerful tune");
        // The change requests are local too: a bare «другую», «повеселее», «погрустнее», «самую грустную» or «самую весёлую» must not
        // wait for the model, which used to answer some of them with a sentence and no step at all.
        h.assertTrue("companion campfire next".equals(CompanionLocalCommands.route("давай другую мелодию", "Олег")), "Another tune: " + CompanionLocalCommands.route("давай другую мелодию", "Олег"));
        h.assertTrue("companion campfire next".equals(CompanionLocalCommands.route("другую", "Олег")), "A bare «другую»: " + CompanionLocalCommands.route("другую", "Олег"));
        // Up to two words that only soften the order before it («ну», «давай», «а», «и») and «ещё» with the song named: these used
        // to reach the model, which answered with a sentence and no step, and the tune did not change.
        for (String phrase : new String[]{"ну давай другую", "ну, давай другую", "ещё одну", "давай ещё одну", "ещё песню",
                "Олег, ну давай другую", "а ну другую", "и ещё одну", "ну давай ещё песню"})
            h.assertTrue("companion campfire next".equals(CompanionLocalCommands.route(phrase, "Олег")),
                    "Not another tune: " + phrase + " -> " + CompanionLocalCommands.route(phrase, "Олег"));
        // Two fillers at most: a third word of the kind leaves the phrase to the model, as before.
        h.assertTrue(!"companion campfire next".equals(CompanionLocalCommands.route("ну а и другую", "Олег")), "Three fillers were taken");
        h.assertTrue("companion campfire sadder".equals(CompanionLocalCommands.route("погрустнее", "Олег")), "«Погрустнее»: " + CompanionLocalCommands.route("погрустнее", "Олег"));
        h.assertTrue("companion campfire sadder".equals(CompanionLocalCommands.route("нет есть грустнее", "Олег")), "«Грустнее»: " + CompanionLocalCommands.route("нет есть грустнее", "Олег"));
        h.assertTrue("companion campfire saddest".equals(CompanionLocalCommands.route("самую грустную", "Олег")), "«Самую грустную»: " + CompanionLocalCommands.route("самую грустную", "Олег"));
        h.assertTrue("companion campfire saddest".equals(CompanionLocalCommands.route("самую грустную сгырай", "Олег")), "«Самую грустную сгырай»: " + CompanionLocalCommands.route("самую грустную сгырай", "Олег"));
        h.assertTrue("companion campfire happiest".equals(CompanionLocalCommands.route("самую весёлую", "Олег")), "«Самую весёлую»: " + CompanionLocalCommands.route("самую весёлую", "Олег"));
        h.assertTrue("companion campfire".equals(CompanionLocalCommands.route("давай ещё сыграй", "Олег")), "«Давай ещё сыграй»: " + CompanionLocalCommands.route("давай ещё сыграй", "Олег"));
        for (String phrase : new String[]{"сыграй из майнкрафта", "сыграй что-нибудь из майнкрафта", "включи майнкрафт", "Олег, вруби майнкрафт"})
            h.assertTrue("companion campfire vanilla".equals(CompanionLocalCommands.route(phrase, "Олег")), "Not vanilla music: " + phrase + " -> " + CompanionLocalCommands.route(phrase, "Олег"));
        h.assertTrue("vanilla".equals(CompanionLocalCommands.actions("companion campfire vanilla").getFirst().item()), "Vanilla lost on the way to the step");
        h.assertTrue(CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString("[{\"action\":\"campfire_song\",\"item\":\"vanilla\"}]")).getFirst().item().equals("vanilla"), "Codec vanilla");
        h.assertTrue("saddest".equals(CompanionLocalCommands.actions("companion campfire saddest").getFirst().item()), "Mood lost on the way to the step");
        h.assertTrue(CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString("[{\"action\":\"campfire_song\",\"item\":\"saddest\"}]")).getFirst().item().equals("saddest"), "Codec mood");
        h.assertTrue(CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString("[{\"action\":\"campfire_song\",\"item\":\"happier\"}]")).getFirst().item().equals("happier"), "Codec relative mood");
        for (String phrase : new String[]{"хватит играть", "Олег, перестань играть", "убери гитару"})
            h.assertTrue("companion stop".equals(CompanionLocalCommands.route(phrase, "Олег")), "Not a stop: " + phrase);
        for (String phrase : new String[]{"давай сыграем в прятки", "не играй сейчас на гитаре", "поставь костёр", "расскажи про майнкрафт",
                "мне всё равно, во что играть", "не играй, мне всё равно", "иди играй с волками, мне всё равно", "мне всё равно, играй во что хочешь",
                "неважно, сыграй в прятки", "пофиг, играй сам", "не играй, похуй", "играй сам, похуй", "похуй, добей зомби, а потом сыграй", "играй, похуй, и дай мне хлеба", "похуй, во что ты играл"})
            h.assertTrue(!"companion campfire".equals(CompanionLocalCommands.route(phrase, "Олег")), "Taken for music: " + phrase);
        var step = CompanionLocalCommands.actions("companion campfire").getFirst();
        h.assertTrue("campfire_song".equals(step.type()) && step.count() == 1 && step.item().isEmpty(), "Local step: " + step);
        var plan = CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString("[{\"action\":\"campfire_song\"}]"));
        h.assertTrue(plan.size() == 1 && "campfire_song".equals(plan.getFirst().type()) && plan.getFirst().count() == 1, "Plan: " + plan);
        for (String bad : new String[]{"[{\"action\":\"campfire_song\",\"count\":2}]", "[{\"action\":\"campfire_song\",\"item\":\"minecraft:campfire\"}]"}) {
            boolean refused = false;
            try { CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(bad)); } catch (IllegalStateException expected) { refused = true; }
            h.assertTrue(refused, "Accepted " + bad);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unsupportedGuitarMoodDoesNotReplaceTheCurrentOrder(GameTestHelper h) {
        for (String phrase : new String[]{"давай другую песню, адскую", "эпическую песню для битвы с драконом",
                "Олег, сыграй что-нибудь боевое", "сыграй адскую"}) {
            String command = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue("companion guitar_mood_help".equals(command), "Expected a mood reply for «" + phrase + "», got " + command);
            h.assertTrue(!CompanionLocalCommands.cancelsPlans(command), "A mood reply cancelled the current order");
        }
        h.assertTrue("companion campfire next".equals(CompanionLocalCommands.route("давай другую песню", "Олег")),
                "An ordinary request for another tune should still change it");
        h.assertTrue("companion campfire happiest".equals(CompanionLocalCommands.route("сыграй адски весёлую песню", "Олег")),
                "An intensifier should not change the meaning of a supported mood");
        h.assertTrue(CompanionLocalCommands.route("Я слышал адскую песню", "Олег") == null,
                "Talking about a song should not be treated as an order");
        h.succeed();
    }
}
