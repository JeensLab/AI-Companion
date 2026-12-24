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
 * «Всё» and a ban are taken only from a phrase of a closed form with every word of it understood: an order (R1) and a ban (R2), one table each;
 * every other phrase is left to the model's plan as it is (R3). A plan is written «i g5»: iron without a count, five of gold.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSmeltWordsTests {
    private static final String WHOLE = "companion work smelt_items " + PlannedAction.WHOLE_STOCK + " ";

    @GameTest(template = "empty")
    public static void theWholeOrderIsTakenWithoutTheModel(GameTestHelper h) {
        String[][] cases = {{"сплавь всё железо", "i"}, {"Олег, переплавь всё железо, пожалуйста", "i"}, {"сплавь, пожалуйста, всё железо", "i"},
                {"железо всё сплавь", "i"}, {"сплавь железо всё", "i"}, {"всю медь расплавь-ка", "c"}, {"а теперь сплавь всё железо", "i"},
                {"можешь сплавить всё золото?", "g"}, {"надо бы всё железо переплавить", "i"}, {"сплавь всё железо, что есть, без остатка", "i"},
                {"сплавь всё железо и золото", "i g"}, {"сплавь всё железо, медь и золото", "i c g"},
                {"пережги весь песок в стекло", "sand"}, {"переплавь весь булыжник в камень", "cob"}, {"пожарь всё мясо", "meat"},
                {"давай сплавь мне всё железо и медь", "i c"}, {"сплавь всё моё железо", "i"},
                // Putting into a furnace orders the same.
                {"закинь всё железо в печку", "i"}, {"поставь жариться всё мясо", "meat"}, {"железо и золото закинь всё в печку", "i g"},
                // An exception takes only the things of its own part, the others stay ordered.
                {"сплавь всё железо кроме золота", "i"}, {"сплавь всё железо и медь, кроме меди", "i"}, {"сплавь всё золото, железо не трогай", "g"},
                {"сплавь всё железо, не трогай медь", "i"}, {"сплавь всё железо, медь оставь на потом", "i"},
                {"сплавь всё железо и золото, медь не трогай", "i g"}, {"Олег, сплавь всё железо и золото, а медь оставь", "i g"},
                {"сплавь всё золото, не плавь 5 железа", "g"}, {"сплавь всё железо и золото, не плавь 5 железа", "g"},
                // «Надо», «можешь» before the order or right by its verb.
                {"всё железо надо сплавить", "i"}, {"сплавить надо всё железо и золото", "i g"},
                {"можешь, пожалуйста, переплавить всё железо", "i"}, {"давай можешь переплавить всё железо", "i"},
                {"можешь сплавить всё железо, можешь не плавить золото", "i"}};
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

    /** {phrase, the model's plan, what is left of it}. */
    @GameTest(template = "empty")
    public static void aBanAloneDropsItsStepsOfTheModelsPlan(GameTestHelper h) {
        String[][] cases = {{"не плавь", "i g meat", ""}, {"не плавь 5 железа", "i5", ""}, {"не плавь 5 железа", "i g", "g"},
                {"не плавь, 5 железа", "i5", ""}, {"не надо плавить железо", "i", ""},
                {"железо и медь не плавь", "i c g", "g"}, {"не переплавляй железо и медь", "i c", ""},
                {"Олег, не плавь всё железо, пожалуйста", "i g", "g"}, {"но не плавь железо", "i", ""},
                {"не жарь мясо", "meat", ""}, {"не жарь мясо", "beef i", "i"}, {"не плавь медь", "i", "i"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = CompanionPlanRequirements.apply(c[0], new CompanionReply("ок", plan(c[1])));
            // With nothing left the line is our own answer: no retry of the model and no «не понял» takes its place.
            if (!reply.actions().equals(plan(c[2])) || OpenRouterClient.wordsRefused(c[0], true, reply)
                    || c[2].isEmpty() && !reply.text().startsWith("Новую плавку не начинаю.")
                    || String.valueOf(CompanionLocalCommands.route(c[0], "Олег")).startsWith(WHOLE))
                wrong.add("«" + c[0] + "» -> " + reply);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The count of a step without one stays what it is on the model path, a stack at most; the model can not send «всё». */
    @GameTest(template = "empty")
    public static void everyOtherPhraseIsLeftToTheModelsPlan(GameTestHelper h) {
        String[][] cases = {{"сплавь железо", "i"}, {"сплавь 5 железа", "i5"}, {"сплавь всё", "i g"}, {"сплавь всю руду", "i g"},
                {"сплавь всю железную руду", "i"}, {"переплавь весь камень", "stone"}, {"сплавь всё золотое", "g"},
                {"сплавь всё это железо", "i"}, {"сплавь всё железо из сундука", "i"}, {"сплавь всё железо и 5 золота", "i g5"},
                {"сплавь всё железо и сложи в сундук", "i"}, {"пожарь всё мясо кроме говядины", "beef pork"}, {"сплавь всё золото, уголь не трогай", "g"},
                // «Всё» away from its thing, and signs that change how a phrase reads.
                {"ладно всё сплавь медь", "c"}, {"всё хорошо, сплавь железо", "i"}, {"сплавь всё железо (медь не трогай)", "i"},
                {"сплавь всё железо: медь не трогай", "i"}, {"сплавь всё железо — золото не трогай", "i"}, {"он сказал \"сплавь всё железо\"", "i"},
                // A thing in a part with no order joins the list only as it is, and «не» must be clear.
                {"сплавь всё железо и медь мне", "i c"}, {"сплавь всё железо, а золото?", "i g"}, {"сплавь всё железо, медь ладно", "i"}, {"сплавь всё железо, моё золото", "i"},
                {"сплавь всё железо, так, золото", "i"}, {"сплавь всё железо! медь! золото!", "i"}, {"сплавь всё железо, нет, золото", "g"},
                {"сплавь всё железо не трогай золото", "i"}, {"сплавь всё железо, золото не трогай и медь", "i"},
                {"всё железо, медь не плавь", "i c"}, {"Железо. Медь не плавь.", "i c"},
                {"сплавь железо, оставь всё золото", "i g"}, {"надо сплавить всё железо?", "i"},
                // Any other word, and it is no ban.
                {"только железо не плавь", "i g"}, {"не плавь только железо", "i g"}, {"не плавь железо по одному", "i"},
                {"не плавь железо больше", "i"}, {"5 железа не жги", "i5"}, {"не плавь железо, плавь золото", "g"}, {"не плавь железо?", "i"},
                {"не плавь по одному, закинь всё железо сразу", "i"}, {"приготовь мясо, только не пережарь", "meat"},
                {"не жги уголь, закинь всё железо в печку", "i"},
                // What he says he needs is not ordered.
                {"можешь сплавить всё железо, золото нужно мне", "i g"}, {"можешь сплавить всё железо, нужно мне золото", "i g"},
                {"можешь сплавить всё железо и золото нужно мне", "i g"}, {"можешь сплавить всё железо, надо золото", "i g"},
                // A filler does not bring «всё» to its thing; «одну» is «only», no number.
                {"всё хорошо железо сплавь", "i"}, {"сплавь железо спасибо всё", "i"}, {"не плавь одну медь", "c"},
                // «Не надо, плавь железо» orders, with the comma or without it.
                {"не надо плавь железо", "i"}, {"не надо, плавь железо", "i"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = CompanionPlanRequirements.apply(c[0], new CompanionReply("ок", plan(c[1])));
            if (!reply.actions().equals(plan(c[1])) || !reply.text().equals("ок")
                    || String.valueOf(CompanionLocalCommands.route(c[0], "Олег")).startsWith(WHOLE))
                wrong.add("«" + c[0] + "» -> " + reply);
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
