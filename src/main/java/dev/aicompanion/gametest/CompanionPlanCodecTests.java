package dev.aicompanion.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.entity.CompanionVillageBuildings;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The plan codec itself: null fields, step values, repeat rules, splitting and the diagnostic reason of a refusal. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanCodecTests {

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

    @GameTest(template = "empty")
    public static void repeatIsAllowedOnlyForAWalkingRoute(GameTestHelper h) {
        String route = "{\"steps\":[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}],\"repeat\":50}";
        var plan = CompanionPlanCodec.parsePlanWithRepeat(JsonParser.parseString(route));
        h.assertTrue(plan.actions().size() == 2 && plan.repeat() == 50, "The repeat was lost: " + plan);
        // Without the field the plan runs once, as it did before.
        var once = CompanionPlanCodec.parsePlanWithRepeat(JsonParser.parseString("{\"steps\":[{\"action\":\"go_to_place\",\"item\":\"дача\"}]}"));
        h.assertTrue(once.repeat() == 1 && once.actions().size() == 1, "A plan without repeat changed: " + once);
        // repeat 1 beside another action is the same as no repeat at all.
        var mixed = CompanionPlanCodec.parsePlanWithRepeat(JsonParser.parseString("{\"steps\":[{\"action\":\"store_items\",\"item\":\"resources\"}],\"repeat\":1}"));
        h.assertTrue(mixed.repeat() == 1 && "store_items".equals(mixed.actions().getFirst().type()), "repeat 1 refused another action: " + mixed);
        // Any other action in the plan, a count out of range or a fractional one spoils it whole.
        String walk = "{\"action\":\"go_to_place\",\"item\":\"дом\"}";
        for (String bad : List.of(
                "{\"steps\":[" + walk + ",{\"action\":\"store_items\",\"item\":\"resources\"}],\"repeat\":5}",
                "{\"steps\":[" + walk + "],\"repeat\":0}",
                "{\"steps\":[" + walk + "],\"repeat\":101}",
                "{\"steps\":[" + walk + "],\"repeat\":2.5}")) {
            boolean refused = false;
            try { CompanionPlanCodec.parsePlanWithRepeat(JsonParser.parseString(bad)); } catch (RuntimeException expected) { refused = true; }
            h.assertTrue(refused, "Accepted: " + bad);
        }
        // The 12-step cap is on the written steps, not on the walks the repeat adds; 13 steps with a repeat are refused.
        StringBuilder many = new StringBuilder("{\"steps\":[");
        for (int step = 0; step < CompanionPlanCodec.MAX_STEPS + 1; step++) many.append(step == 0 ? "" : ",").append(walk);
        many.append("],\"repeat\":2}");
        boolean refused = false;
        try { CompanionPlanCodec.parsePlanWithRepeat(JsonParser.parseString(many.toString())); } catch (RuntimeException expected) { refused = true; }
        h.assertTrue(refused, "13 written steps with a repeat were accepted: " + many);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theRepeatExpandsIntoTheQueuedStepsInOrder(GameTestHelper h) {
        var written = CompanionPlanCodec.parsePlan(JsonParser.parseString(
                "{\"steps\":[{\"action\":\"go_to_place\",\"item\":\"дом\"},{\"action\":\"go_to_place\",\"item\":\"дача\"}],\"repeat\":50}"));
        var queued = CompanionPlanCodec.repeated(written, 50);
        h.assertTrue(queued.size() == 100, "The route was not repeated: " + queued.size());
        h.assertTrue(queued.get(0).item().equals("дом") && queued.get(1).item().equals("дача")
                && queued.get(2).item().equals("дом") && queued.get(99).item().equals("дача"),
                "The legs are out of order: " + queued.subList(0, 4) + " … " + queued.getLast());
        h.assertTrue(queued.stream().allMatch(step -> "go_to_place".equals(step.type())), "A step of another kind was queued");
        h.assertTrue(CompanionPlanCodec.repeated(written, 1).equals(written), "One repeat changed the plan");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void buildingNamesAreTakenAsTheCatalogueSpellsThem(GameTestHelper h) {
        for (var building : CompanionVillageBuildings.all()) {
            var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"build_house\",\"item\":\"" + building.name().toUpperCase() + "\"}]"));
            h.assertTrue(plan.getFirst().item().equals(building.name()), "«" + building.name() + "» is not taken as the catalogue spells it");
        }
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"build_house\",\"item\":\"resume\"}]")).getFirst().item().equals("resume"), "resume refused");
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"build_house\"}]")).getFirst().item().isEmpty(), "The plank house refused");
        // A kind is the model's shortcut and still the catalogue's: it names no building outside it.
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"build_house\",\"item\":\"кузница\"}]")).getFirst().item().equals("кузница"), "A kind refused");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unknownBuildingRefusalNamesSimilarAndKinds(GameTestHelper h) {
        String like = refusal(h, "кузница дракона"), nothing = refusal(h, "замок дракона");
        var smithies = CompanionVillageBuildings.all().stream().filter(b -> "кузница".equals(b.kind())).toList();
        h.assertTrue(like.contains("Похожие") && like.contains(smithies.getFirst().name()) && !like.contains(CompanionVillageBuildings.all().getLast().name()) && like.length() < 400, "No few similar ones: " + like);
        h.assertTrue(nothing.contains("храм") && nothing.contains("кузница") && nothing.length() < 400, "No kinds named: " + nothing);
        h.succeed();
    }

    /** The refusal the player reads when the model's plan names a building the catalogue lacks (the plan is rejected whole, as today). */
    private static String refusal(GameTestHelper h, String invented) {
        JsonObject call = JsonParser.parseString("{\"function\":{\"name\":\"queue_companion_plan\",\"arguments\":\"[{\\\"action\\\":\\\"wait\\\"},{\\\"action\\\":\\\"build_house\\\",\\\"item\\\":\\\"" + invented + "\\\"}]\"}}").getAsJsonObject();
        JsonObject message = new JsonObject();
        message.addProperty("content", "");
        var calls = new JsonArray();
        calls.add(call);
        message.add("tool_calls", calls);
        try { CompanionPlanCodec.decode(message); } catch (IllegalStateException refused) { return refused.getMessage(); }
        h.fail("A building outside the catalogue was accepted: " + invented);
        return "";
    }

    private static String reason(GameTestHelper h, String step) {
        var function = new JsonObject();
        function.addProperty("name", "queue_companion_plan");
        function.addProperty("arguments", "{\"steps\":[" + step + "]}");
        var call = new JsonObject();
        call.add("function", function);
        var calls = new JsonArray();
        calls.add(call);
        var message = new JsonObject();
        message.add("tool_calls", calls);
        try { CompanionPlanCodec.decode(message); }
        catch (IllegalStateException refused) {
            h.assertTrue(refused.getMessage().startsWith("Модель передала некорректный план"), "Player text changed: " + refused.getMessage());
            return String.valueOf(CompanionPlanCodec.reason(refused));
        }
        throw new AssertionError("Accepted: " + step);
    }
}
