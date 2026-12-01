package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.OpenRouterClient;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A topic of his own from the bank goes to the model's history marked as his own small talk: asked «к чему это ты вкинул»
 * in the middle of mining, he had nothing to go on and invented «кирку и лопату переделал, глюкануло» (30.11).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOwnTopicTests {
    @GameTest(template = "empty", batch = "memory_session")
    public static void hisOwnTopicIsKnownToTheModelAsSmallTalk(GameTestHelper h) {
        try {
            OpenRouterClient.resetSession();
            String topic = "Кроссовки — это обувь или образ жизни? Мне нечего обуть, я в пикселях.";
            OpenRouterClient.recordOwnTopic(topic);
            var history = OpenRouterClient.historySnapshot();
            var said = history.get(history.size() - 2);
            var note = history.getLast();
            h.assertTrue("assistant".equals(said.get("role").getAsString()) && topic.equals(said.get("content").getAsString()),
                    "The topic is not his own line in the history: " + history);
            String text = note.get("content").getAsString();
            h.assertTrue("user".equals(note.get("role").getAsString()) && text.contains("сам") && text.contains("тишину"),
                    "Nothing tells the model the line was his own small talk: " + history);
            h.succeed();
        } finally {
            OpenRouterClient.resetSession();
        }
    }
}
