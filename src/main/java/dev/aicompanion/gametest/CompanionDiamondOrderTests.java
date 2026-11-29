package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The find_diamonds order on the model side: the plan codec ranges. No world is needed. The direct commands come with the switch (T3). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDiamondOrderTests {
    @GameTest(template = "empty")
    public static void codecAcceptsFindDiamondsFromOneToSixteen(GameTestHelper helper) {
        for (int count : new int[]{1, 3, 16}) {
            PlannedAction goal = goal(helper, "find_diamonds", count);
            helper.assertTrue(goal.count() == count && "find_diamonds".equals(goal.item()), "find_diamonds x" + count + " came out as " + goal);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aGoalWithoutCountAsksForThreeDiamonds(GameTestHelper helper) {
        var parsed = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{'action':'pursue_goal','item':'find_diamonds'}]"));
        helper.assertTrue(parsed.size() == 1 && parsed.getFirst().count() == 3, "find_diamonds without a count came out as " + parsed);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void codecRejectsFindDiamondsOutOfRange(GameTestHelper helper) {
        for (int count : new int[]{0, 17}) helper.assertTrue(rejected(plan("pursue_goal", "find_diamonds", count)), "find_diamonds x" + count + " was accepted");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void codecKeepsOtherGoalsAtTwo(GameTestHelper helper) {
        for (String id : new String[]{"gear_up", "prepare_nether", "defeat_ender_dragon"}) {
            for (int count : new int[]{1, 2}) helper.assertTrue(goal(helper, id, count).count() == count, id + " x" + count + " lost its count");
            helper.assertTrue(rejected(plan("pursue_goal", id, 3)), id + " x3 was accepted");
            helper.assertTrue(rejected(plan("pursue_goal", id, 16)), id + " x16 was accepted");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void modelCannotCallTheMineStepDirectly(GameTestHelper helper) {
        helper.assertTrue(rejected(plan("dig_for_diamonds", "", 3)), "dig_for_diamonds was accepted from a model plan");
        helper.succeed();
    }

    private static String plan(String action, String item, int count) {
        return "[{'action':'" + action + "'" + (item.isEmpty() ? "" : ",'item':'" + item + "'") + ",'count':" + count + "}]";
    }

    private static PlannedAction goal(GameTestHelper helper, String id, int count) {
        var parsed = CompanionPlanCodec.parsePlan(JsonParser.parseString(plan("pursue_goal", id, count)));
        helper.assertTrue(parsed.size() == 1, id + " x" + count + " was split into " + parsed.size() + " steps");
        return parsed.getFirst();
    }

    private static boolean rejected(String json) {
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString(json)); return false; }
        catch (IllegalStateException expected) { return true; }
    }
}
