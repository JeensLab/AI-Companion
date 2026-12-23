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
                {"пережги весь песок в стекло", "sand"}, {"переплавь весь булыжник в камень", "cob"}, {"пожарь всё мясо", "meat"},
                // An exception takes only the things of its own part, the others stay ordered.
                {"сплавь всё железо и золото, медь не трогай", "i g"}, {"Олег, сплавь всё железо и золото, а медь оставь", "i g"},
                {"сплавь всё железо и медь, а золото не трогай, пожалуйста", "i c"}, {"кроме золота сплавь всё железо", "i"}, {"не забудь сплавить всё железо", "i"},
                {"золото не трогай, сплавь всё железо и медь", "i c"}};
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
                "сплавь всё железо, что найдёшь у Пети", "сплавь всё золото, 5 железа не трогай",
                // A «не трогай», «оставь» said before its own thing, or with no clear border before it, is never read backwards.
                "сплавь железо, оставь всё золото", "сплавь всё железо и золото, не трогай медь", "сплавь всё железо, золото не трогай и медь",
                "пожарь мясо, не трогай всё железо", "сплавь всё золото железо не трогай", "сплавь всё железо не трогай", "сплавь всё железо и медь оставь золото",
                "сплавь всё железо, медь оставь, золото",
                // Smooth stone is made of stone, not of cobblestone: which one is meant is the model's.
                "переплавь весь камень", "переплавь весь камень в гладкий камень"}) {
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
                {"сплавь всё железо и половину золота", "i g", "золотом"}, {"пожарь всё мясо, говядину оставь", "beef pork", "говядиной"},
                {"сплавь всё золото железо не трогай", "g i", "железом"}, {"сплавь железо, оставь всё золото", "i g", "золотом"},
                // A real ban said of the only thing planned is still asked about.
                {"всё железо плавить не надо", "i", "железом"}, {"только не вздумай сплавить всё железо", "i", "железом"},
                {"сплавь всё железо и медь и золото оставь", "i c", "медью"}};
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
                {"не жарь мясо", "meat", ""}, {"железо не надо, сплавь 5 золота", "g5 i5", "g5"},
                {"приготовь еду, но рыбу не жарь", "beef cod", "beef"}, {"5 железа, не плавь", "i5", ""}, {"сплавь 5 золота, но не плавь", "g5", "g5"},
                {"накопай железа, но не плавь", "i", ""}};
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
                {"сплавь 5 железа, остальное не трогай", "i5"},
                // A side remark forbids nothing that the model plans.
                {"приготовь мясо, только не пережарь", "meat"}, {"испеки картошку, не сожги", "potato"},
                {"не жги уголь, закинь всё железо в печку", "i"}, {"не плавь по одному, закинь всё железо сразу", "i"},
                {"не жги дерево закинь железо на угле", "i"},
                // The only thing of the plan with no «не» beside it is not asked about.
                {"не стой столбом сплавь всё железо", "i"}, {"мне нужно золото, сплавь всё что есть", "g"},
                {"сплавь всё железо, нет, золото", "g"}, {"сплавь всё железо не трогай золото", "i"}, {"почему бы не сплавить всё железо", "i"}, {"сплавь железо оставь нам всю медь", "i"},
                {"переплавь весь камень", "stone"}};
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
