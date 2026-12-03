package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A model that writes {@code "count": null} for «no number» must not make the whole plan invalid. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanNullFieldTests {
    @GameTest(template = "empty")
    public static void nullCountAndItemMeanMissing(GameTestHelper h) {
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"gather_stone\",\"count\":null,\"item\":null}]"));
        h.assertTrue(steps.size() == 1 && steps.getFirst().count() == 8, "Parsed " + steps);
        boolean rejected;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":null,\"count\":1}]")); rejected = false; }
        catch (IllegalStateException invalid) { rejected = true; }
        h.assertTrue(rejected, "A null action was accepted");
        h.succeed();
    }

    /** A refused plan says why for the journal (plan_rejected): the step, its action and the rule; the player's text stays the same. */
    @GameTest(template = "empty")
    public static void refusalCarriesItsReason(GameTestHelper h) {
        String far = reason(h, "{\"action\":\"walk_heading\",\"count\":9999,\"item\":\"north\"}");
        h.assertTrue(far.contains("step 1") && far.contains("walk_heading") && far.contains("9999") && far.contains("CompanionPlanCodec.java:"), "Reason: " + far);
        String unknown = reason(h, "{\"action\":\"dance\"}");
        h.assertTrue(unknown.contains("dance") && unknown.contains("rule parsePlanWithRepeat"), "Reason: " + unknown);
        // A rule over the whole plan names no step: a long goal beside another step.
        String beside = reason(h, "{\"action\":\"pursue_goal\",\"item\":\"gear_up\"},{\"action\":\"follow\"}");
        h.assertTrue(beside.startsWith("steps: rule requireStandalone"), "Reason: " + beside);
        String broken = reason(h, "{\"action\":null}");
        h.assertTrue(broken.contains("NullPointerException"), "Reason: " + broken);
        h.succeed();
    }

    private static String reason(GameTestHelper h, String step) {
        var function = new com.google.gson.JsonObject();
        function.addProperty("name", "queue_companion_plan");
        function.addProperty("arguments", "{\"steps\":[" + step + "]}");
        var call = new com.google.gson.JsonObject();
        call.add("function", function);
        var calls = new com.google.gson.JsonArray();
        calls.add(call);
        var message = new com.google.gson.JsonObject();
        message.add("tool_calls", calls);
        try { CompanionPlanCodec.decode(message); }
        catch (IllegalStateException refused) {
            h.assertTrue(refused.getMessage().startsWith("Модель передала некорректный план"), "Player text changed: " + refused.getMessage());
            return String.valueOf(CompanionPlanCodec.reason(refused));
        }
        throw new AssertionError("Accepted: " + step);
    }
}
