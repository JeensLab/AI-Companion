package dev.aicompanion.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The wire formats a model answer may use: tool calls, DSML invokes, a JSON envelope and plain text. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanWireTests {

    @GameTest(template = "empty")
    public static void toolCallsGiveStepsInOrderAndMergeTheirRepeat(GameTestHelper h) {
        String route = "[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}]";
        JsonObject message = new JsonObject();
        message.addProperty("content", "");
        addToolCall(message, "queue_companion_plan", "{\"steps\":" + route + ",\"repeat\":2}");
        addToolCall(message, "queue_companion_plan", "{\"steps\":[{\"action\":\"go_to_place\",\"item\":\"дом\"}],\"repeat\":2}");
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().size() == 3 && reply.repeat() == 2, "Tool calls lost their steps or repeat: " + reply);
        h.assertTrue("дом".equals(reply.actions().get(0).item()) && "дом".equals(reply.actions().get(2).item()),
                "The tool calls changed the step order: " + reply.actions());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void toolCallArgumentsMayBeAJsonObject(GameTestHelper h) {
        JsonObject message = new JsonObject();
        message.addProperty("content", "");
        addToolCall(message, "queue_companion_plan", JsonParser.parseString("{\"steps\":[{\"action\":\"wait\"}]}"));
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().size() == 1 && "wait".equals(reply.actions().getFirst().type()),
                "An object argument lost its step: " + reply);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unknownToolOrDisagreeingRepeatsSpoilThePlan(GameTestHelper h) {
        JsonObject unknown = new JsonObject();
        unknown.addProperty("content", "");
        addToolCall(unknown, "remember_note", "{\"steps\":[{\"action\":\"wait\"}]}");
        refused(h, unknown, "An unknown tool was accepted");

        String route = "{\"steps\":[{\"action\":\"go_to_place\",\"item\":\"дом\"}],\"repeat\":%d}";
        JsonObject disagreeing = new JsonObject();
        disagreeing.addProperty("content", "");
        addToolCall(disagreeing, "queue_companion_plan", route.formatted(2));
        addToolCall(disagreeing, "queue_companion_plan", route.formatted(3));
        refused(h, disagreeing, "Two tool calls with different repeats were accepted");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dsmlInvokeGivesStepsRepeatAndStripMarkup(GameTestHelper h) {
        JsonObject message = new JsonObject();
        String route = "[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}]";
        message.addProperty("content", invoke(route, "5") + " Иду.");
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().size() == 2 && reply.repeat() == 5, "The DSML invoke lost its steps or repeat: " + reply);
        h.assertTrue(reply.text().contains("5 раз") && !reply.text().contains("DSML"), "The reply still carries DSML markup: " + reply.text());
        h.succeed();
    }

    /** Two invokes in one answer: one and the same repeat is the plan's, two different counts spoil it. */
    @GameTest(template = "empty")
    public static void twoInvokesMayNotDisagreeOnTheRepeat(GameTestHelper h) {
        String route = "[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}]";
        JsonObject acceptedText = new JsonObject();
        acceptedText.addProperty("content", invoke(route, "5") + invoke(route, "5"));
        var accepted = CompanionPlanCodec.decode(acceptedText);
        h.assertTrue(accepted.repeat() == 5 && accepted.actions().size() == 4, "Two agreeing invokes were refused: " + accepted);

        JsonObject refusedText = new JsonObject();
        refusedText.addProperty("content", invoke(route, "5") + invoke(route, "2"));
        refused(h, refusedText, "Two invokes with different counts were accepted");

        // A repeat parameter of another invoke is not the plan's.
        JsonObject otherText = new JsonObject();
        otherText.addProperty("content", invoke(route, "") + "<|DSML|invoke name=\"remember_note\">"
                + "<|DSML|parameter name=\"repeat\" string=\"false\">9</|DSML|parameter></|DSML|invoke>");
        var other = CompanionPlanCodec.decode(otherText);
        h.assertTrue(other.repeat() == 1 && other.actions().size() == 2, "Another invoke's repeat became the plan's: " + other);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void jsonEnvelopeCarriesStepsRepeatAndIsFenced(GameTestHelper h) {
        String route = "[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}]";
        JsonObject fenced = new JsonObject();
        fenced.addProperty("content", "```json\n{\"steps\":" + route + ",\"repeat\":3}\n```");
        var reply = CompanionPlanCodec.decode(fenced);
        h.assertTrue(reply.actions().size() == 2 && reply.repeat() == 3, "The fenced envelope lost steps or repeat: " + reply);
        h.assertTrue(reply.text().contains("3 раза"), "The player does not hear the envelope's repeat: " + reply.text());

        JsonObject plain = new JsonObject();
        plain.addProperty("content", "{\"steps\":[{\"action\":\"wait\"}]}");
        var simple = CompanionPlanCodec.decode(plain);
        h.assertTrue(simple.actions().size() == 1 && "wait".equals(simple.actions().getFirst().type()),
                "A plain envelope lost its step: " + simple);

        JsonObject broken = new JsonObject();
        broken.addProperty("content", "{\"steps\":[{\"action\":\"dance\"}]}");
        refused(h, broken, "An invalid envelope plan was accepted");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void plainReplyIsStrippedOfDsmlAndAssistantLabel(GameTestHelper h) {
        JsonObject message = new JsonObject();
        message.addProperty("content", "<|DSML|calls></|DSML|calls> assistant:   Привет,   иду.  ");
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().isEmpty() && reply.text().equals("Привет, иду."), "The plain reply kept markup or label: " + reply.text());

        JsonObject otherInvoke = new JsonObject();
        otherInvoke.addProperty("content", "<|DSML|invoke name=\"remember_note\"><|DSML|parameter name=\"text\">x</|DSML|parameter></|DSML|invoke> Готово.");
        var cleaned = CompanionPlanCodec.decode(otherInvoke);
        h.assertTrue(cleaned.actions().isEmpty() && cleaned.text().equals("Готово."), "Another invoke leaked into the reply: " + cleaned.text());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void contentArrayPartsAreReadAsOneReply(GameTestHelper h) {
        JsonObject message = new JsonObject();
        JsonArray parts = new JsonArray();
        JsonObject first = new JsonObject();
        first.addProperty("type", "text");
        first.addProperty("text", "Первая строка.");
        JsonObject second = new JsonObject();
        second.addProperty("type", "text");
        second.addProperty("text", "Вторая строка.");
        parts.add(first);
        parts.add(second);
        message.add("content", parts);
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().isEmpty() && reply.text().contains("Первая строка.") && reply.text().contains("Вторая строка."),
                "The content parts were not read together: " + reply.text());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void toolCallsWinOverEmbeddedDsmlAndKeepTheirRepeat(GameTestHelper h) {
        String own = "[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"лес\"}]";
        String embedded = "[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"лес\"},"
                + "{\"action\":\"go_to_place\",\"item\":\"река\"}]";
        JsonObject message = new JsonObject();
        message.addProperty("content", invoke(embedded, "7") + " Слушаю.");
        addToolCall(message, "queue_companion_plan", "{\"steps\":" + own + ",\"repeat\":2}");
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().size() == 2 && reply.repeat() == 2,
                "The embedded invoke overrode the tool call: " + reply);
        h.assertTrue(reply.text().contains("2 раза") && !reply.text().contains("7 раз") && !reply.text().contains("DSML"),
                "The reply mixed the embedded invoke into the answer: " + reply.text());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void emptyToolCallsFallBackToContentDsml(GameTestHelper h) {
        String route = "[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}]";
        JsonObject message = new JsonObject();
        message.addProperty("content", invoke(route, "4"));
        message.add("tool_calls", new JsonArray());
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(reply.actions().size() == 2 && reply.repeat() == 4,
                "An empty tool_calls array hid the DSML invoke: " + reply);
        h.succeed();
    }

    private static void refused(GameTestHelper h, JsonObject message, String why) {
        try {
            CompanionPlanCodec.decode(message);
        } catch (IllegalStateException expected) {
            h.assertTrue(expected.getMessage().startsWith("Модель передала некорректный план"), "The player wording changed: " + expected.getMessage());
            return;
        }
        h.fail(why);
    }

    private static void addToolCall(JsonObject message, String name, String arguments) {
        JsonObject function = new JsonObject();
        function.addProperty("name", name);
        function.addProperty("arguments", arguments);
        addCall(message, function);
    }

    private static void addToolCall(JsonObject message, String name, JsonElement arguments) {
        JsonObject function = new JsonObject();
        function.addProperty("name", name);
        function.add("arguments", arguments);
        addCall(message, function);
    }

    private static void addCall(JsonObject message, JsonObject function) {
        JsonObject call = new JsonObject();
        call.add("function", function);
        if (!message.has("tool_calls")) message.add("tool_calls", new JsonArray());
        message.getAsJsonArray("tool_calls").add(call);
    }

    private static String invoke(String steps, String repeat) {
        String repeatParameter = repeat.isEmpty() ? ""
                : "<|DSML|parameter name=\"repeat\" string=\"false\">" + repeat + "</|DSML|parameter>";
        return "<|DSML|invoke name=\"queue_companion_plan\">"
                + "<|DSML|parameter name=\"steps\" string=\"false\">" + steps + "</|DSML|parameter>"
                + repeatParameter + "</|DSML|invoke>";
    }
}
