package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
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
public final class CompanionPlanRequirementsTests {

    @GameTest(template = "empty")
    public static void aPlacementCannotBeAddedToAStandaloneOrder(GameTestHelper h) {
        for (String step : List.of(
                "{\"action\":\"guide_death\",\"count\":1}",
                "{\"action\":\"row_boat\",\"item\":\"ride:passenger\"}")) {
            var message = new JsonObject();
            message.addProperty("content", "{\"steps\":[" + step + "]}");
            var decoded = CompanionPlanCodec.decode(message);
            h.assertTrue(decoded.actions().size() == 1, "Expected one valid model step: " + step);
            String request = decoded.actions().getFirst().type().equals("row_boat") ? "поставь сундук и садись в лодку" : "поставь сундук и отведи меня к месту смерти";
            assertRejected(h, request, decoded);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFinalPlanCannotContinueAfterEnteringAPortal(GameTestHelper h) {
        // Supply the prepared steps directly to exercise the final check independently of JSON parsing.
        var plan = new CompanionReply("", List.of(new PlannedAction("enter_portal", 0, 1), new PlannedAction("wait", 5, 1)));
        assertRejected(h, "зайди в портал и подожди", plan);
        h.succeed();
    }

    private static void assertRejected(GameTestHelper h, String request, CompanionReply decoded) {
        CompanionReply result;
        try {
            result = CompanionPlanRequirements.apply(request, decoded);
        } catch (IllegalStateException expected) {
            h.assertTrue(CompanionPlanCodec.rejected(expected), "Unexpected refusal: " + expected.getMessage());
            return;
        }
        h.fail("Expected the whole plan to be rejected: " + result.actions());
    }

    @GameTest(template = "empty")
    public static void preservesAllExplicitBaseRequests(GameTestHelper h) {
        var reply = CompanionPlanRequirements.apply("Можешь внутри нашего дома поставить сундук, печку и сложить все свои вещи в сундук?",
                new CompanionReply("ладно", List.of(new PlannedAction("place_block", 0, 1, "minecraft:chest"))));
        h.assertTrue(reply.actions().size() == 3, "Lost furnace or storage conjunct");
        h.assertTrue(reply.actions().stream().allMatch(s -> s.location().equals("inside_house")), "Lost interior constraint");
        h.assertTrue(reply.actions().get(1).item().equals("minecraft:furnace") && reply.actions().get(2).item().equals("all"), "Wrong prerequisites/storage order");
        h.succeed();
    }

    /** «Остальные вещи оставь себе» put everything away, «все ресурсы» his tools and food too: the wording replaced the model's own step. */
    @GameTest(template = "empty")
    public static void whatTheModelNamedToStoreIsKept(GameTestHelper h) {
        var chest = new PlannedAction("place_block", 0, 1, "minecraft:chest");
        String[][] cases = {{"Поставь сундук, сложи туда камень, остальные вещи оставь себе", "stone", "stone"},
                {"Поставь сундук и сложи в него все ресурсы", "resources", "resources"},
                {"Поставь сундук и сложи в него все вещи кроме еды", "resources", "resources"},
                // Nothing named in the step, or no step at all: the wording says what goes in.
                {"Поставь сундук и сложи в него все свои вещи", "", "all"}, {"Поставь сундук и сложи в него все свои вещи", null, "all"},
                {"Поставь сундук и сложи в него все ресурсы", null, "resources"}, {"Поставь сундук и сложи в него все вещи кроме еды", null, "resources"}};
        for (String[] said : cases) {
            var model = said[1] == null ? List.of(chest) : List.of(chest, new PlannedAction("store_items", 0, 1, said[1]));
            var plan = CompanionPlanRequirements.apply(said[0], new CompanionReply("ладно", model)).actions();
            h.assertTrue(plan.size() == 2 && plan.get(1).type().equals("store_items") && plan.get(1).item().equals(said[2]), "«" + said[0] + "» stores " + said[2] + ": " + plan);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void questionsAndNegationsDoNotInventActions(GameTestHelper h) {
        var empty = new CompanionReply("хорошо", List.of());
        for (String phrase : List.of("Не надо поставить сундук внутри дома", "Почему ты хочешь поставить сундук?", "Где поставить печку"))
            h.assertTrue(CompanionPlanRequirements.apply(phrase, empty).actions().isEmpty(), "Invented order: " + phrase);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aSpecialBlockDoesNotAlsoOrderItsPlainCounterpart(GameTestHelper h) {
        for (String[] pair : List.of(new String[]{"плавильную печь", "blast_furnace"}, new String[]{"сундук-ловушку", "trapped_chest"},
                new String[]{"эндер-сундук", "ender_chest"}, new String[]{"сундук Края", "ender_chest"},
                new String[]{"доменную печь", "blast_furnace"})) {
            var step = new PlannedAction("place_block", 0, 1, "minecraft:" + pair[1]);
            String order = "Поставь " + pair[0];
            var plan = CompanionPlanRequirements.apply(order, new CompanionReply("", List.of(step)));
            h.assertTrue(plan.actions().equals(List.of(step)), "Extra placement: " + plan.actions());
            var empty = CompanionPlanRequirements.apply(order, new CompanionReply("Не могу.", List.of()));
            h.assertTrue(empty.actions().isEmpty(), "Wrong fallback: " + empty.actions());
        }
        var food = CompanionPlanRequirements.apply("Поставь печенье на стол", new CompanionReply("", List.of()));
        h.assertTrue(food.actions().isEmpty(), "Mistook a cookie for a furnace");
        var both = CompanionPlanRequirements.apply("Поставь плавильную печь и обычную печку",
                new CompanionReply("", List.of(new PlannedAction("place_block", 0, 1, "minecraft:blast_furnace"))));
        h.assertTrue(both.actions().size() == 2 && both.actions().getLast().item().equals("minecraft:furnace"), "Lost the plain furnace");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void destinationReferencesAreNotExtraPlacementOrders(GameTestHelper h) {
        var empty = new CompanionReply("хорошо", List.of());
        var near = CompanionPlanRequirements.apply("Поставь сундук рядом с верстаком", empty);
        h.assertTrue(near.actions().size()==1 && near.actions().getFirst().item().equals("minecraft:chest"), "Destination became another order");
        h.assertTrue(CompanionPlanRequirements.apply("Как поставить печку?", empty).actions().isEmpty(), "Question became action");
        h.assertTrue(CompanionPlanRequirements.apply("Поставь сундук или печку", empty).actions().isEmpty(), "Alternative became two actions");
        h.succeed();
    }
}
