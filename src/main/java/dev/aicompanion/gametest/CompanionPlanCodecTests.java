package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import java.util.List;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanCodecTests {

    @GameTest(template = "empty")
    public static void aListInsteadOfAPlanFieldRejectsTheWholeAnswer(GameTestHelper h) {
        for (String bad : List.of("""
                {"action":["give_items"],"item":"all"}""", """
                {"action":"give_items","item":["all"]}""", """
                {"action":"give_items","item":"minecraft:diamond","count":[2]}""", """
                {"action":"wait","seconds":[7]}""")) {
            var message = new JsonObject();
            message.addProperty("content", "{\"steps\":[{\"action\":\"come\"}," + bad + "]}");
            assertMalformedAnswer(h, message);
        }
        var route = new JsonObject();
        route.addProperty("content", """
                {"steps":[{"action":"go_to_place","item":"дом"}],"repeat":[2]}""");
        assertMalformedAnswer(h, route);
        assertMalformedAnswer(h, JsonParser.parseString("""
                {"tool_calls":[{"function":{"name":["queue_companion_plan"],"arguments":{"steps":[{"action":"come"}]}}}]}""").getAsJsonObject());
        var good = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"give_items","item":"minecraft:diamond","count":2,"slot":null}]"""));
        h.assertTrue(good.size() == 1 && good.getFirst().count() == 2, "Valid stack refused");
        h.succeed();
    }

    private static void assertMalformedAnswer(GameTestHelper h, JsonObject message) {
        try { CompanionPlanCodec.decode(message); }
        catch (IllegalStateException expected) {
            h.assertTrue(CompanionPlanCodec.rejected(expected), "Unexpected refusal: " + expected.getMessage());
            return;
        }
        h.fail("Malformed answer reached the queue: " + message);
    }

    @GameTest(template = "empty")
    public static void locationProtocolRejectsUnknownDestinations(GameTestHelper h) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"place_block\",\"item\":\"minecraft:chest\",\"location\":\"inside_house\"}]"));
        h.assertTrue(plan.getFirst().location().equals("inside_house"), "Interior location lost");
        boolean rejected = false;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"place_block\",\"item\":\"minecraft:chest\",\"location\":\"anywhere\"}]")); }
        catch (IllegalStateException expected) { rejected = true; }
        h.assertTrue(rejected, "Unknown destination accepted"); h.succeed();
    }
}
