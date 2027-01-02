package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLocalCommandsTests {

    @GameTest(template="empty")
    public static void theForgetAndShowPhrasesAreRouted(GameTestHelper h) {
        h.assertTrue("companion memory forget".equals(CompanionLocalCommands.route("Олег, забудь всё", "Олег")), "«забудь всё» not routed");
        h.assertTrue("companion memory show".equals(CompanionLocalCommands.route("что ты обо мне помнишь", "Олег")), "«что ты обо мне помнишь» not routed");
        h.assertTrue(CompanionLocalCommands.route("забудь всё и добудь дерево", "Олег") == null, "A compound order was taken for forgetting");
        h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion memory forget"), "Memory command cancels plans");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void forgetQuestionsDoNotEraseMemoryOrMarkers(GameTestHelper h) {
        for (boolean enabled : new boolean[]{true, false}) {
            for (String phrase : List.of("Олег, забудь всё?", "Сотри свою память?", "Очисти память?!", "Забудь дачу?", "Забудь метку дача?", "Удали все метки?",
                    "Забудь дачу? Пожалуйста?", "Забудь всё? Спасибо?")) {
                String route = CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), enabled);
                h.assertTrue(route == null, phrase + " -> " + route);
            }
            for (String phrase : List.of("Забудь дачу!", "Забудь дачу, ладно?", "Забудь дачу, пожалуйста?", "Забудь дачу, спасибо?",
                    "Забудь дачу, пожалуй?", "Забудь дачу, ну?", "Забудь дачу, пожалуйста?!",
                    "Удали метку дача, пожалуйста?", "Олег, забудь дачу, ПЛИЗ?", "Забудь дачу, давай?")) {
                String route = CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), enabled);
                h.assertTrue("companion place forget дача".equals(route), phrase + " -> " + route);
            }
            h.assertTrue("companion place forget".equals(CompanionLocalCommands.route("Олег, забудь всё, пожалуйста?", "Олег", List.of("дача"), enabled)),
                    "A polite request to clear markers should only clear markers");
        }
        h.assertTrue("companion memory forget".equals(CompanionLocalCommands.route("Олег, забудь всё!", "Олег")), "Lost the forget order");
        h.assertTrue("companion memory show".equals(CompanionLocalCommands.route("Что ты обо мне помнишь?", "Олег")), "Lost the memory question");
        h.succeed();
    }
}
