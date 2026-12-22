package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The words of an order to smelt against the plan made of them: whose is «всё» and whose is each number. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSmeltWordsTests {
    /** «0» is no order of smelting at all, though the count of «всё» is 0 too: the phrase is left to the model. */
    @GameTest(template = "empty")
    public static void anExplicitZeroSmeltsNothing(GameTestHelper h) {
        for (String order : new String[] {"сплавь 0 железа", "сплавь 0 золота", "переплавь 0 песка", "сплавь всё 0 железа"}) {
            String routed = CompanionLocalCommands.route(order, "Олег");
            h.assertTrue(routed == null, order + ": " + routed);
        }
        for (String[] order : new String[][] {{"сплавь всё железо", "0"}, {"сплавь железо", "0"}, {"сплавь  железо", "0"}, {"сплавь 5 железа", "5"}}) {
            String routed = CompanionLocalCommands.route(order[0], "Олег");
            h.assertTrue(("companion work smelt_items " + order[1] + " minecraft:raw_iron").equals(routed), order[0] + ": " + routed);
        }
        h.succeed();
    }

    /** The model's step carries no count, which the codec reads as «всё»: after a said zero the plan is refused, not run. */
    @GameTest(template = "empty")
    public static void aModelPlanDoesNotSmeltAfterASaidZero(GameTestHelper h) {
        var model = new CompanionReply("ок", CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(
                "[{\"action\":\"smelt_items\",\"item\":\"minecraft:raw_iron\"}]")));
        for (String order : new String[] {"Сплавь 0 железа", "сплавь ноль железа", "сплавь железо 0", "переплавь, пожалуйста, нуль железа"}) {
            String refused = null;
            try { CompanionPlanRequirements.apply(order, model); } catch (IllegalStateException no) { refused = no.getMessage(); }
            h.assertTrue(refused != null && refused.contains("Ноль"), order + " was not refused: " + refused);
        }
        for (String order : new String[] {"плавь 0 железа", "выплавь 0 железа", "сплавь 0шт железа"}) {
            String refused = null;
            try { CompanionPlanRequirements.apply(order, model); } catch (IllegalStateException no) { refused = no.getMessage(); }
            h.assertTrue(refused != null && refused.contains("Ноль"), order + " was not refused: " + refused);
        }
        // A half, a zero said before the smelting verb and the zeros of coordinates are no zero of the smelting.
        for (String order : new String[] {"у нас ноль слитков переплавь железо",
                "сплавь всё железо на координатах 0 64 0"}) {
            try { CompanionPlanRequirements.apply(order, model); } catch (IllegalStateException no) { h.fail(order + " was refused: " + no.getMessage()); }
        }
        h.assertTrue(CompanionLocalCommands.route("сплавь ноль железа", "Олег") == null, "«Ноль» became a command");
        for (String order : new String[] {"сплавь всё железо", "сплавь железо", "сплавь всё железо, потом дай 0 угля", "сплавь всё железо и дай ноль угля"}) {
            var steps = CompanionPlanRequirements.apply(order, model).actions();
            h.assertTrue(steps.size() == 1 && steps.getFirst().count() == PlannedAction.ALL_CARRIED, order + ": " + steps);
        }
        var five = new CompanionReply("ок", List.of(new PlannedAction("smelt_items", 0, 5, "minecraft:raw_iron")));
        for (String order : new String[] {"сплавь 5 железа", "сплавь пять железа"})
            h.assertTrue(CompanionPlanRequirements.apply(order, five).actions().equals(five.actions()), "A named number changed: " + order);
        h.succeed();
    }

    /** PR #468 review: beside several things to smelt the verb is shared; a plan the words do not contradict runs as it is. */
    @GameTest(template = "empty")
    public static void aZeroInAListOfTheSmeltingRefusesThePlan(GameTestHelper h) {
        PlannedAction iron = new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron");
        PlannedAction gold = new PlannedAction("smelt_items", 0, 5, "minecraft:raw_gold");
        PlannedAction some = new PlannedAction("smelt_items", 0, 3, "minecraft:raw_iron");
        List<String> wrong = new java.util.ArrayList<>();
        for (String order : new String[] {"сплавь 5 золота и 0 железа", "сплавь 5 золота, 0 железа", "сплавь 5 золота и ноль железа",
                "сплавь золото и железо 0", "сплавь 0 железа и 5 золота", "сплавь пять золота, железа ноль", "сплавь 5 золота, а железа 0",
                "сплавь 5 золота, медь и 0 железа", "сплавь 5 слитков золота, потом 0 железа", "переплавь 5 золота, и ещё 0 штук железа",
                "сплавь 5 золота и нуля железа", "0 железа сплавь", "ноль железа переплавь и 5 золота", "сплавь 5 золота и дай угля, потом сплавь 0 железа",
                "пожарь 5 говядины и 0 свинины", "сплавь 5 золота в печи и 0 железа", "возьми 5 золота и 0 железа и сплавь", "5 золота и 0 железа — сплавь",
                "золота 5, железа 0, сплавь", "поплавь 5 золота и 0 железа", "плавим 5 золота и 0 железа", "положи в печку 5 золота и 0 железа",
                "кинь в печь 5 золота и 0 железа", "пожарить 5 говядины и 0 свинины", "приготовь 5 золота и 0 железа", "запечь 5 говядины и 0 свинины"}) {
            refused(order, List.of(gold, iron), wrong);
        }
        for (String order : new String[] {"0 железа сплавь", "плавим 0 железа", "положи в печку 0 железа", "кинь в печь ноль железа", "приготовь 0 мяса"})
            refused(order, List.of(iron), wrong);
        for (String order : new String[] {"переплавь железо, а то слитков ноль", "сплавь всё железо, угля 0",
                "сплавь всё железо, осталось 0 угля", "сплавь всё железо, в сундуке ноль слитков", "сплавь всё железо и отнеси на 100, 64, 0",
                "сплавь всё железо, печка на 100, 64, 0", "сплавь всё железо и потом беги на 0, 0", "сплавь всё железо, в печке 0 угля"}) {
            kept(order, List.of(iron), wrong);
        }
        kept("пожарь мясо, еды ноль", List.of(new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:beef")), wrong);
        kept("сплавь 5 золота, угля 0", List.of(gold), wrong);
        for (String order : new String[] {"сплавь 5 золота и 3 железа, угля 0", "сплавь 5 золота и 3 железа и отнеси на 100, 64, 0",
                "возьми 0 угля и сплавь 5 золота и 3 железа"}) {
            kept(order, List.of(gold, some), wrong);
        }
        for (String order : new String[] {"сплавь всё железо и 5 золота, у меня 0 угля",
                "сплавь всё железо и 5 золота и отнеси на 100, 64, 0", "сплавь 5 золота и всё железо"}) {
            kept(order, List.of(gold, iron), wrong);
        }
        for (String order : new String[] {"сплавь 5 золота и дай 0 угля", "сплавь 5 золота, отдай мне 0 угля"}) kept(order, List.of(gold), wrong);
        // A number the player did not say beside the whole stock: the zero is taken as the other thing's.
        PlannedAction one = new PlannedAction("smelt_items", 0, 1, "minecraft:raw_iron");
        for (String order : new String[] {"сплавь 5 золота и 0 железа", "сплавь 5 золота, а железа ноль"}) refused(order, List.of(gold, one), wrong);
        kept("сплавь пять золота и три железа, угля 0", List.of(gold, some), wrong);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    private static void refused(String order, List<PlannedAction> plan, List<String> wrong) {
        try { CompanionPlanRequirements.apply(order, new CompanionReply("ок", plan)); wrong.add("«" + order + "» runs"); } catch (IllegalStateException no) { }
    }

    private static void kept(String order, List<PlannedAction> plan, List<String> wrong) {
        try {
            var steps = CompanionPlanRequirements.apply(order, new CompanionReply("ок", plan)).actions();
            if (!steps.equals(plan)) wrong.add("«" + order + "» -> " + steps);
        } catch (IllegalStateException no) { wrong.add("«" + order + "» is refused"); }
    }

    /**
     * PR #468 review, third round: each number, zero and «всё» belongs to its own thing. A plan that does not match the words,
     * or words that do not say whose the amount is, make him ask.
     */
    @GameTest(template = "empty")
    public static void everyAmountBelongsToItsOwnThing(GameTestHelper h) {
        PlannedAction iron = smelt("raw_iron", PlannedAction.ALL_CARRIED), gold = smelt("raw_gold", 5);
        PlannedAction fiveIron = smelt("raw_iron", 5), threeIron = smelt("raw_iron", 3);
        List<String> wrong = new java.util.ArrayList<>();
        // The three of the review.
        refused("Сплавь 5 золота и 0 железа".toLowerCase(java.util.Locale.ROOT), List.of(gold, fiveIron), wrong);
        refused("сплавь 5 золота и 0 железа", List.of(iron), wrong);
        refused("сплавь 5 золота,0 железа", List.of(gold, iron), wrong);
        for (String order : new String[] {"сплавь золото, а железо не надо", "сплавь золото, железо не плавь", "сплавь всё кроме железа",
                "сплавь всё, кроме золота и железа", "сплавь 5 золота, не надо железа"}) refused(order, List.of(gold, iron), wrong);
        // Numbers that changed places, a number nobody said, a thing the model left out.
        refused("сплавь 3 золота и 5 железа", List.of(gold, threeIron), wrong);
        refused("сплавь золота 3, железа 5", List.of(gold, threeIron), wrong);
        refused("сплавь 5 золота и 5 железа", List.of(gold), wrong);
        refused("сплавь 5 золота и 5 железа", List.of(fiveIron), wrong);
        refused("сплавь 5 золота и всё железо", List.of(iron), wrong);
        refused("сплавь 5 золота", List.of(iron), wrong);
        refused("сплавь золото", List.of(iron), wrong);
        refused("сплавь 5 золота и железо", List.of(gold, iron), wrong);
        refused("сплавь 10 железа", List.of(fiveIron), wrong);
        refused("сплавь всё железо", List.of(iron, smelt("raw_gold", PlannedAction.ALL_CARRIED), smelt("raw_copper", 5)), wrong);
        refused("сплавь 0,5 стака железа", List.of(iron), wrong);
        refused("сплавь половину железа", List.of(iron), wrong);
        // Right plans, in any order.
        for (List<PlannedAction> plan : List.of(List.of(gold, fiveIron), List.of(fiveIron, gold))) {
            for (String order : new String[] {"сплавь 5 золота и 5 железа", "сплавь 5 железа,5 золота", "сплавь по 5 золота и железа",
                    "сплавь золота 5, железа пять"}) kept(order, plan, wrong);
        }
        kept("сплавь 3 золота и 5 железа", List.of(fiveIron, smelt("raw_gold", 3)), wrong);
        kept("сплавь всё железо и 5 золота", List.of(gold, iron), wrong);
        kept("сплавь железо и 5 золота", List.of(iron, gold), wrong);
        kept("сплавь 5 золота, а железо всё", List.of(gold, iron), wrong);
        kept("сплавь всё кроме железа", List.of(smelt("raw_gold", PlannedAction.ALL_CARRIED)), wrong);
        kept("сплавь железо, золото не надо", List.of(iron), wrong);
        kept("сплавь всё", List.of(iron, smelt("raw_gold", PlannedAction.ALL_CARRIED)), wrong);
        kept("переплавь всю руду", List.of(iron, smelt("raw_gold", PlannedAction.ALL_CARRIED)), wrong);
        kept("пожарь мясо", List.of(smelt("beef", PlannedAction.ALL_CARRIED), smelt("porkchop", PlannedAction.ALL_CARRIED)), wrong);
        kept("переплавь железную руду в 2 печах", List.of(iron), wrong);
        kept("сплавь полстака железа", List.of(smelt("raw_iron", 32)), wrong);
        kept("сплавь два стака железа", List.of(smelt("raw_iron", 64), smelt("raw_iron", 64)), wrong);
        kept("сплавь двадцать пять слитков золота", List.of(smelt("raw_gold", 25)), wrong);
        kept("сплавь железо, всего 5 штук", List.of(fiveIron), wrong);
        // The answer to his question runs, a thing he does not know passes, and only a contradiction is asked about.
        for (String answer : new String[] {"всё", "все", "всё железо", "только железо"}) kept(answer, List.of(iron), wrong);
        kept("всё", List.of(smelt("raw_gold", PlannedAction.ALL_CARRIED), iron), wrong);
        for (String answer : new String[] {"5", "пять", "железа 5"}) kept(answer, List.of(fiveIron), wrong);
        kept("5", List.of(smelt("raw_gold", 3), fiveIron), wrong);
        kept("сплавь 5 обломков", List.of(smelt("ancient_debris", 5)), wrong);
        kept("сплавь все древние обломки", List.of(smelt("ancient_debris", PlannedAction.ALL_CARRIED)), wrong);
        kept("сплавь обломки в 2 печах", List.of(smelt("ancient_debris", PlannedAction.ALL_CARRIED)), wrong);
        kept("сплавь обломки, железо не надо", List.of(smelt("ancient_debris", PlannedAction.ALL_CARRIED)), wrong);
        kept("сплавь железо, топи деревом", List.of(iron), wrong);
        kept("сплавь всё железо за 5 минут", List.of(iron), wrong);
        refused("сплавь 5 обломков", List.of(smelt("ancient_debris", PlannedAction.ALL_CARRIED)), wrong);
        refused("10", List.of(fiveIron), wrong);
        kept("сплавь железа два стака", List.of(smelt("raw_iron", 128)), wrong);
        kept("сплавь полтора стака железа", List.of(smelt("raw_iron", 96)), wrong);
        kept("сплавь золота двадцать пять", List.of(smelt("raw_gold", 25)), wrong);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    private static PlannedAction smelt(String item, int count) {
        return new PlannedAction("smelt_items", 0, count, "minecraft:" + item);
    }
}
