package dev.aicompanion.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The words the player hears for a checked plan: cleaned, filtered, acknowledged or refused as an empty answer. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanReplyTests {

    /** «Патрулируй дом→дача→дом 2 раза»: the spoken route keeps every leg in order, and the count in the player's word. */
    @GameTest(template = "empty")
    public static void theSpokenRouteKeepsEveryLegAndItsNumeral(GameTestHelper h) {
        var two = CompanionPlanCodec.decode(toolCall(
                "{\"steps\":[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"},"
                        + "{\"action\":\"go_to_place\",\"item\":\"дом\"}],\"repeat\":2}"));
        h.assertTrue(two.text().contains("Маршрут «дом» → «дача» → «дом» — 2 раза."),
                "The return leg or the count is not said: " + two.text());
        var five = CompanionPlanCodec.decode(toolCall(
                "{\"steps\":[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}],\"repeat\":5}"));
        h.assertTrue(five.text().contains("— 5 раз."), "The count is not said in the player's word: " + five.text());
        h.assertTrue(!five.text().contains("5 раза") && !two.text().contains("2 раз."), "A wrong numeral: " + two.text() + " / " + five.text());
        // «11 раз», «21 раз», «22 раза»: the teens and the ones decide the word, not the last digit alone.
        h.assertTrue("раз".equals(CompanionDialogue.times(11)) && "раз".equals(CompanionDialogue.times(21))
                && "раза".equals(CompanionDialogue.times(22)) && "раза".equals(CompanionDialogue.times(4)),
                "The numeral does not follow the count");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cleanReplyDropsPlanMarkersCodeAndSpacing(GameTestHelper h) {
        String[][] pairs = {
                {"  Ладно,   сделаю.  [Запланировано: wait]", "Ладно, сделаю."},
                {"Готово. PlannedAction[wait]", "Готово."},
                {"Иду. ```json {\"steps\":[]} ```", "Иду."},
                {"Ответ {\"action\":\"wait\"} готов.", "Ответ готов."}
        };
        for (String[] pair : pairs) {
            JsonObject message = text(pair[0]);
            var reply = CompanionPlanCodec.decode(message);
            h.assertTrue(reply.actions().isEmpty() && reply.text().equals(pair[1]), "The reply was not cleaned: " + reply.text());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void filteredReplyWithAPlanFallsBackToTheAck(GameTestHelper h) {
        JsonObject message = toolCallWithText("Как у негра в заднице!", "{\"steps\":[{\"action\":\"wait\"}]}");
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().size() == 1, "The plan was lost with the filtered reply: " + reply);
        h.assertTrue(reply.text().equals(CompanionDialogue.acknowledge(reply.actions(), reply.repeat())) && !reply.text().contains("негр"),
                "The filtered reply did not fall back to the acknowledgement: " + reply.text());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void emptyReplyWithAPlanIsAcknowledged(GameTestHelper h) {
        for (String content : new String[]{"", "   "}) {
            JsonObject message = toolCallWithText(content, "{\"steps\":[{\"action\":\"wait\"}]}");
            var reply = CompanionPlanCodec.decode(message);
            h.assertTrue(reply.actions().size() == 1 && !reply.text().isBlank()
                    && reply.text().equals(CompanionDialogue.acknowledge(reply.actions(), reply.repeat())),
                    "An empty reply beside a plan was not acknowledged: " + reply);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void modelReplyWithAPlanIsReplacedByTheAck(GameTestHelper h) {
        for (String phrase : List.of("План принят.", "Понял, выполняю.", "Результат сообщу после действий.", "Сейчас всё будет.")) {
            JsonObject message = toolCallWithText(phrase, "{\"steps\":[{\"action\":\"wait\"}]}");
            var reply = CompanionPlanCodec.decode(message);
            String ack = CompanionDialogue.acknowledge(reply.actions(), reply.repeat());
            h.assertTrue(reply.text().equals(ack) && !reply.text().equals(phrase),
                    "The model's own words replaced the acknowledgement: " + reply.text());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void emptyReplyWithoutAPlanIsRefused(GameTestHelper h) {
        try {
            CompanionPlanCodec.decode(text("   "));
        } catch (IllegalStateException expected) {
            h.assertTrue(expected.getMessage().startsWith("Модель вернула пустой ответ без команд."), "The empty reply wording changed: " + expected.getMessage());
            h.assertTrue(CompanionPlanCodec.rejected(expected), "An empty reply was not counted as a rejected answer");
            h.succeed();
            return;
        }
        h.fail("An empty reply without a plan was accepted");
    }

    private static JsonObject text(String content) {
        JsonObject message = new JsonObject();
        message.addProperty("content", content);
        return message;
    }

    private static JsonObject toolCall(String arguments) {
        return toolCallWithText("", arguments);
    }

    private static JsonObject toolCallWithText(String content, String arguments) {
        JsonObject function = new JsonObject();
        function.addProperty("name", "queue_companion_plan");
        function.addProperty("arguments", arguments);
        JsonObject call = new JsonObject();
        call.add("function", function);
        JsonArray calls = new JsonArray();
        calls.add(call);
        JsonObject message = new JsonObject();
        message.addProperty("content", content);
        message.add("tool_calls", calls);
        return message;
    }
}
