package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * «Всё» is taken only from an order understood whole (R1); a doubt about a thing the model's plan smelts is asked, a bare ban drops
 * the step (R2); every other phrase is left to the model's plan as it is (R3). A plan is written «i g5»: iron without a count, five of gold.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSmeltWordsTests {
    private static final String WHOLE = "companion work smelt_items " + PlannedAction.WHOLE_STOCK + " ";

    @GameTest(template = "empty")
    public static void theWholeOrderIsTakenWithoutTheModel(GameTestHelper h) {
        String[][] cases = {{"сплавь всё железо", "i"}, {"Олег, переплавь всё железо, пожалуйста", "i"}, {"железо всё сплавь", "i"},
                {"всю медь расплавь-ка", "c"}, {"можешь сплавить всё золото?", "g"}, {"надо бы всё железо переплавить", "i"},
                {"переплавь всю железную руду в печке", "i"}, {"сплавь всё железо, что есть, без остатка", "i"},
                {"сплавь всё железо и золото", "i g"}, {"сплавь всё железо и всю медь в двух печах", "i c"},
                {"сплавь всё золото, железо не трогай", "g"}, {"сплавь всё железо кроме золота", "i"}, {"сплавь всё золото, но не железо", "g"},
                {"пережги весь песок в стекло", "sand"}, {"переплавь весь булыжник в камень", "cob"}, {"пожарь всё мясо", "meat"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            String routed = CompanionLocalCommands.route(c[0], "Олег");
            String expected = WHOLE + plan(c[1]).stream().map(PlannedAction::item).collect(Collectors.joining(","));
            if (!expected.equals(routed)) wrong.add("«" + c[0] + "» -> " + routed);
            else if (!CompanionLocalCommands.actions(routed).equals(plan(c[1]).stream()
                    .map(step -> new PlannedAction("smelt_items", 0, PlannedAction.WHOLE_STOCK, step.item())).toList()))
                wrong.add("«" + c[0] + "» runs " + CompanionLocalCommands.actions(routed));
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anOrderNotUnderstoodWholeTakesNothingWhole(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String order : new String[] {"сплавь железо", "сплавь 5 железа", "сплавь всё", "сплавь всю руду", "пожарь всю рыбу",
                "не сплавь всё железо", "не надо всё железо плавить", "только не всё железо плавь", "всё, сплавь железо", "сплавь железо, и всё",
                "сплавь всё железо и", "сплавь всё железо и 5 золота", "сплавь весь стак железа", "сплавь всё железо из сундука",
                "сплавь всё железо и сложи в сундук", "сплавь всё железо, золото мне на яблоко", "пожарь всё мясо кроме говядины",
                "сплавь всё железо, что найдёшь у Пети", "сплавь всё золото, 5 железа не трогай"}) {
            String routed = CompanionLocalCommands.route(order, "Олег");
            if (routed != null && routed.startsWith(WHOLE)) wrong.add("«" + order + "» -> " + routed);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aDoubtAboutAPlannedThingIsAsked(GameTestHelper h) {
        String[][] cases = {{"сплавь всё золото, не плавь 5 железа", "g i5", "железом"}, {"сплавь всё золото, железо мне на ведро не надо", "g i", "железом"},
                {"сплавь всё, железо оставь на потом", "i g", "железом"}, {"сплавь всю руду кроме железа", "i g", "железом"},
                {"сплавь всю руду, железа не больше 5", "i g", "железом"}, {"сплавь всё золото, 5 железа потом", "g i5", "железом"},
                {"сплавь всё железо и половину золота", "i g", "золотом"}, {"пожарь всё мясо, говядину оставь", "beef pork", "говядиной"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = CompanionPlanRequirements.apply(c[0], new CompanionReply("ок", plan(c[1])));
            // The question is our own answer: no retry of the model and no «не понял» takes its place.
            if (!reply.actions().isEmpty() || !reply.text().startsWith("Не понял, что с " + c[2] + ".") || OpenRouterClient.wordsRefused(c[0], true, reply))
                wrong.add("«" + c[0] + "» -> " + reply);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aBanWithNoOrderBesideItDropsTheSmelt(GameTestHelper h) {
        String[][] cases = {{"не плавь 5 железа", "i5", ""}, {"5 железа не жги", "i5", ""}, {"не надо плавить железо", "i", ""},
                {"не жарь мясо", "meat", ""}, {"железо не надо, сплавь 5 золота", "g5 i5", "g5"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = CompanionPlanRequirements.apply(c[0], new CompanionReply("ок", plan(c[1])));
            if (!reply.actions().equals(plan(c[2])) || OpenRouterClient.wordsRefused(c[0], true, reply)) wrong.add("«" + c[0] + "» -> " + reply);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The count of a step without one stays what it is on the model path, a stack at most; the model can not send «всё». */
    @GameTest(template = "empty")
    public static void everyOtherPhraseKeepsTheModelsPlan(GameTestHelper h) {
        String[][] cases = {{"сплавь железо", "i"}, {"сплавь всё железо из сундука", "i"}, {"сплавь всё железо и 5 золота", "i g5"},
                {"сплавь всё железо, а золота 5", "i g5"}, {"сплавь всё железо, пока я строю", "i"}, {"займись железом, сплавь всё", "i"},
                {"сплавь всё золото, уголь не трогай", "g"}, {"сплавь всю руду, не больше 5 железа", "i5 g"}, {"сплавь всё, без железа никак", "i"},
                {"сплавь 5 железа, остальное не трогай", "i5"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = CompanionPlanRequirements.apply(c[0], new CompanionReply("ок", plan(c[1])));
            if (!reply.actions().equals(plan(c[1]))) wrong.add("«" + c[0] + "» -> " + reply);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        boolean refused = false;
        try {
            CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(
                    "[{\"action\":\"smelt_items\",\"item\":\"minecraft:raw_iron\",\"count\":" + PlannedAction.WHOLE_STOCK + "}]"));
        } catch (RuntimeException invalid) {
            refused = true;
        }
        h.assertTrue(refused, "The model sent «всё»");
        h.succeed();
    }

    private static List<PlannedAction> plan(String steps) {
        if (steps.isEmpty()) return List.of();
        return Arrays.stream(steps.split(" ")).map(step -> {
            String thing = step.replaceAll("\\d", ""), count = step.substring(thing.length());
            String item = switch (thing) {
                case "i" -> "raw_iron";
                case "g" -> "raw_gold";
                case "c" -> "raw_copper";
                case "cob" -> "cobblestone";
                case "pork" -> "porkchop";
                default -> thing;
            };
            return new PlannedAction("smelt_items", 0, count.isEmpty() ? PlannedAction.ALL_CARRIED : Integer.parseInt(count), "minecraft:" + item);
        }).toList();
    }
}
