package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.client.CompanionMemoryFlow;
import dev.aicompanion.client.OpenRouterClient;

import java.util.List;

/** The flow, completer and completion fixtures the memory tests share. */
final class CompanionMemoryTestKit {
    static final String VALID = "{\"memories\":[{\"kind\":\"player_fact\",\"text\":\"Игрок любит железо\"},"
            + "{\"kind\":\"promise\",\"text\":\"Обещал показать шахту\"}],\"call_me\":\"Роб\"}";
    static final String CUT_OFF = "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"memories\\\":[\"}}]}";

    private CompanionMemoryTestKit() { }

    static void resetFlow() {
        CompanionMemoryFlow.useCompleter(null);
        CompanionMemoryFlow.unbind();
        OpenRouterClient.resetSession();
    }

    static String completionText(String response) { return OpenRouterClient.completionText(JsonParser.parseString(response).getAsJsonObject()); }

    static String role(List<JsonObject> history, int index) { return history.get(index).get("role").getAsString(); }

    static String text(List<JsonObject> history, int index) { return history.get(index).get("content").getAsString(); }
}
