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
        for (String order : new String[] {"Сплавь 0 железа", "сплавь ноль железа", "сплавь железо 0", "переплавь, пожалуйста, нуль железа",
                "плавь 0 железа", "выплавь 0 железа", "сплавь 0шт железа"}) {
            var reply = CompanionPlanRequirements.apply(order, model);
            h.assertTrue(reply.actions().isEmpty() && reply.text().contains("ноль"), order + " was not asked about: " + reply);
        }
        // A half, a zero said before the smelting verb and the zeros of coordinates are no zero of the smelting.
        for (String order : new String[] {"у нас ноль слитков переплавь железо",
                "сплавь всё железо на координатах 0 64 0"}) {
            h.assertTrue(!CompanionPlanRequirements.apply(order, model).actions().isEmpty(), order + " was asked about");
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

    /** Not run: a question of his that reaches the player as a reply, not as a failure of the model. */
    private static void refused(String order, List<PlannedAction> plan, List<String> wrong) {
        var reply = CompanionPlanRequirements.apply(order, new CompanionReply("ок", plan));
        if (!reply.actions().isEmpty()) wrong.add("«" + order + "» runs " + plan);
        else if (OpenRouterClient.wordsRefused(order, true, reply)) wrong.add("«" + order + "»: the question is lost");
    }

    private static void kept(String order, List<PlannedAction> plan, List<String> wrong) {
        var reply = CompanionPlanRequirements.apply(order, new CompanionReply("ок", plan));
        if (!reply.actions().equals(plan)) wrong.add("«" + order + "» " + plan + " -> " + reply.actions() + " " + reply.text());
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
        kept("10", List.of(fiveIron), wrong);
        refused("10", List.of(iron), wrong);
        kept("сплавь железа два стака", List.of(smelt("raw_iron", 128)), wrong);
        kept("сплавь полтора стака железа", List.of(smelt("raw_iron", 96)), wrong);
        kept("сплавь золота двадцать пять", List.of(smelt("raw_gold", 25)), wrong);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /**
     * Second review of the word check: what is listed with another work is not a list to smelt, a limit is the player's, a common
     * noun's number is shared, and «больше не плавь» is answered.
     */
    @GameTest(template = "empty")
    public static void onlyAProvableContradictionIsAskedAbout(GameTestHelper h) {
        int all = PlannedAction.ALL_CARRIED;
        PlannedAction iron = smelt("raw_iron", all), gold = smelt("raw_gold", all), copper = smelt("raw_copper", all);
        List<String> wrong = new java.util.ArrayList<>();
        for (List<PlannedAction> plan : List.of(List.of(iron, gold), List.of(smelt("raw_iron", 4), smelt("raw_gold", 4)))) {
            for (String order : new String[] {"добудь железо и золото и переплавь", "накопай железа, золота и переплавь",
                    "возьми железо и золото и сплавь", "накопай 10 железа и 5 золота, переплавь и отдай мне"}) {
                // Without a number the counts of a plan are «всё» to smeltEverything: only the question matters here.
                if (CompanionPlanRequirements.apply(order, new CompanionReply("ок", plan)).actions().isEmpty()) wrong.add("«" + order + "» is asked about");
            }
        }
        kept("накопай железа, меди и переплавь", List.of(iron, copper), wrong);
        kept("добудь 10 железа и 5 угля и сплавь", List.of(iron), wrong);
        kept("принеси мясо и рыбу и пожарь", List.of(smelt("beef", all), smelt("cod", all)), wrong);
        refused("возьми 5 золота и 0 железа и сплавь", List.of(smelt("raw_gold", 5), iron), wrong);
        // A limit of the player's and a part to leave him: any plan within it, never the whole stock.
        for (String order : new String[] {"сплавь всё железо, не больше 20", "сплавь всё железо, 20 хватит", "сплавь всё железо, максимум 20 штук",
                "сплавь железо, не более двадцати штук, 20 хватит", "сплавь не больше 20 железа", "сплавь всё железо, хватит 20"}) {
            kept(order, List.of(smelt("raw_iron", 20)), wrong);
            refused(order, List.of(iron), wrong);
            refused(order, List.of(smelt("raw_iron", 21)), wrong);
        }
        for (String order : new String[] {"сплавь всё железо, 5 оставь", "сплавь всё железо кроме 5", "сплавь железо, 5 штук оставь мне",
                "сплавь железо, оставь себе 5", "сплавь всё, 5 железа оставь"}) {
            kept(order, List.of(smelt("raw_iron", 59)), wrong);
            refused(order, List.of(iron), wrong);
        }
        kept("сплавь всё золото, 5 железа оставь", List.of(gold, smelt("raw_iron", 7)), wrong);
        kept("сплавь 10 руды", List.of(smelt("raw_iron", 5), smelt("raw_gold", 5)), wrong);
        kept("пожарь 5 мяса", List.of(smelt("beef", 3), smelt("porkchop", 2)), wrong);
        refused("пожарь 5 мяса", List.of(smelt("beef", 3), smelt("porkchop", 3)), wrong);
        for (String order : new String[] {"больше не плавь", "перестань плавить", "не плавь железо", "хватит плавить", "не надо больше плавить"})
            refused(order, List.of(iron), wrong);
        kept("сплавь всё золото, железо не плавь", List.of(gold), wrong);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /**
     * Third review: a ban of one thing is no ban of the order, a number standing by nothing else is a limit however it is said,
     * and a thing listed with another work may be smelted. Half of each list are phrases nobody named: the rule, not the list.
     */
    @GameTest(template = "empty")
    public static void theRulesHoldForPhrasesNobodyListed(GameTestHelper h) {
        int all = PlannedAction.ALL_CARRIED;
        PlannedAction iron = smelt("raw_iron", all), gold = smelt("raw_gold", all), copper = smelt("raw_copper", all);
        List<String> wrong = new java.util.ArrayList<>();
        // A ban beside anything else is read word by word, the rest of the order runs.
        for (String order : new String[] {"не плавь золото, только железо", "перестань плавить золото и займись железом",
                "золото не плавь, а железо давай", "хватит переплавлять золото, сплавь железо", "золото больше не плавь, железо можно"}) {
            kept(order, List.of(iron), wrong);
            refused(order, List.of(gold, iron), wrong);
        }
        kept("прекрати плавить медь, лучше пожарь мясо", List.of(smelt("beef", all)), wrong);
        kept("не жарь рыбу, пожарь свинину", List.of(smelt("porkchop", all)), wrong);
        for (String order : new String[] {"не плавь больше 5 железа", "не плавь всё, только 5 железа", "не надо плавить больше 5 железа",
                "не переплавляй всё, хватит 5 железа"}) {
            kept(order, List.of(smelt("raw_iron", 5)), wrong);
            refused(order, List.of(iron), wrong);
        }
        kept("не плавь железо, накопай угля и сделай факелы",
                List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore"), new PlannedAction("craft_item", 0, 4, "minecraft:torch")), wrong);
        for (String[] banned : new String[][] {{"сплавь железо, но золото больше не плавь", "raw_iron", "raw_gold"},
                {"переплавь медь, но мясо больше не жарь", "raw_copper", "beef"}}) {
            kept(banned[0], List.of(smelt(banned[1], all)), wrong);
            refused(banned[0], List.of(smelt(banned[1], all), smelt(banned[2], all)), wrong);
        }
        // Nothing but the ban: he says he starts no smelting, and how to end the one that goes.
        for (String order : new String[] {"больше не плавь", "хватит плавить, пожалуйста", "ничего не плавь", "всё, перестань жарить"}) {
            var reply = CompanionPlanRequirements.apply(order, new CompanionReply("ок", List.of(iron)));
            if (!reply.actions().isEmpty() || !reply.text().contains("не начинаю") || !reply.text().contains("«стоп»")
                    || OpenRouterClient.wordsRefused(order, true, reply)) wrong.add("«" + order + "» -> " + reply);
        }
        // A number by itself: never the whole stock, any plan up to it, and it is the number he offers back.
        for (String said : new String[] {"не больше чем 20", "20 максимум", "достаточно 20", "только 20", "20 штук", "больше 20 не надо",
                "20 и хватит", "20 нам хватит", "где-то 20", "ну штук 20", "не выше 20", "20 за глаза"}) {
            String order = "сплавь всё железо, " + said;
            kept(order, List.of(smelt("raw_iron", 20)), wrong);
            kept(order, List.of(smelt("raw_iron", 12)), wrong);
            refused(order, List.of(smelt("raw_iron", 21)), wrong);
            var reply = CompanionPlanRequirements.apply(order, new CompanionReply("ок", List.of(iron)));
            if (!reply.actions().isEmpty() || !reply.text().contains("20 железа")) wrong.add("«" + order + "» -> " + reply.actions() + " " + reply.text());
        }
        kept("сплавь железо, только 20", List.of(smelt("raw_iron", 20)), wrong);
        refused("сплавь железо, только 20", List.of(iron), wrong);
        for (String order : new String[] {"сплавь пол стака железа", "сплавь пол стопки железа", "железа пол стака сплавь"}) {
            kept(order, List.of(smelt("raw_iron", 32)), wrong);
            var reply = CompanionPlanRequirements.apply(order, new CompanionReply("ок", List.of(iron)));
            if (!reply.actions().isEmpty() || !reply.text().contains("32 железа")) wrong.add("«" + order + "» -> " + reply.actions() + " " + reply.text());
        }
        // A number of coal or of time says nothing of the iron.
        for (String said : new String[] {"не больше 10 угля", "угля 5 хватит", "минут 10 хватит", "уголь 3", "секунд 30 на это", "за пять минут"})
            kept("сплавь всё железо, " + said, List.of(iron), wrong);
        // A thing of another work's list that the plan smelts is no contradiction.
        kept("сделай печку, железо и медь переплавь", List.of(iron, copper), wrong);
        kept("возьми уголь, железо и золото переплавь", List.of(iron, gold), wrong);
        kept("скрафти сундук, золото и медь сплавь", List.of(gold, copper), wrong);
        kept("принеси угля, свинину и говядину пожарь", List.of(smelt("porkchop", all), smelt("beef", all)), wrong);
        kept("выкопай песок, булыжник и железо переплавь", List.of(smelt("cobblestone", all), iron), wrong);
        kept("накопай дров, мясо и картошку приготовь", List.of(smelt("beef", all), smelt("potato", all)), wrong);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The phrases his question offers run when said back, and the question itself is no failure of the model. */
    @GameTest(template = "empty")
    public static void theAnswerHeSuggestsRuns(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        PlannedAction iron = smelt("raw_iron", PlannedAction.ALL_CARRIED), gold = smelt("raw_gold", PlannedAction.ALL_CARRIED);
        record Case(String order, List<PlannedAction> plan, List<PlannedAction> all, List<PlannedAction> some) { }
        for (Case test : List.of(
                new Case("сплавь 0 железа", List.of(iron), List.of(iron), List.of(smelt("raw_iron", 5))),
                new Case("сплавь 5 золота и железо", List.of(smelt("raw_gold", 5), iron), List.of(gold, iron),
                        List.of(smelt("raw_gold", 5), smelt("raw_iron", 5))),
                new Case("сплавь 7 золота", List.of(iron), List.of(gold), List.of(smelt("raw_gold", 7))),
                new Case("сплавь всё кроме железа", List.of(iron), List.of(gold), List.of(smelt("raw_gold", 5))),
                new Case("сплавь всё брёвна, не больше 3", List.of(smelt("oak_log", PlannedAction.ALL_CARRIED)),
                        List.of(smelt("oak_log", PlannedAction.ALL_CARRIED)), List.of(smelt("oak_log", 3))),
                new Case("сплавь 0 обломков", List.of(smelt("ancient_debris", PlannedAction.ALL_CARRIED)),
                        List.of(iron), List.of(smelt("raw_iron", 5))))) {
            var reply = CompanionPlanRequirements.apply(test.order(), new CompanionReply("ок", test.plan()));
            var offered = java.util.regex.Pattern.compile("«(сплавь [^»]+)»").matcher(reply.text()).results().map(found -> found.group(1)).toList();
            if (!reply.actions().isEmpty() || offered.size() != 2 || OpenRouterClient.wordsRefused(test.order(), true, reply)) {
                wrong.add("«" + test.order() + "»: no question, " + reply);
                continue;
            }
            kept(offered.get(0), test.all(), wrong);
            kept(offered.get(1), test.some(), wrong);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /**
     * Fourth review: a number is the limit of the smelting only when it has no other owner: a thing of its own, a noun said after it
     * or a give, store or craft step of the same plan.
     */
    @GameTest(template = "empty")
    public static void aNumberWithAnotherOwnerIsNoLimit(GameTestHelper h) {
        int all = PlannedAction.ALL_CARRIED;
        PlannedAction iron = smelt("raw_iron", all), gold = smelt("raw_gold", all);
        PlannedAction giveFive = new PlannedAction("give_items", 0, 5, "minecraft:iron_ingot");
        List<String> wrong = new java.util.ArrayList<>();
        for (String order : new String[] {"сплавь железо на 2 кирки", "сплавь железо, мне нужно на 2 кирки", "сплавь железо на 3 меча",
                "сплавь железо на одну кирку", "сплавь всё железо, печка в 10 блоках", "сплавь всё железо в пяти печах",
                "сплавь железо, осталось 5 слитков", "сплавь железо, пока я тут один", "почему не плавишь железо? сплавь",
                "сплавь всё железо, хватит пяти печек", "сплавь всё железо, угля не больше 10",
                "сплавь железо стаками", "сплавь все стаки железа", "сплавь железо, хотя бы 20", "ты не сплавил железо, сплавь"}) runs(order, List.of(iron), wrong);
        runs("сплавь железо на 2 кирки", List.of(smelt("raw_iron", 6)), wrong);
        runs("сплавь железо на 2 кирки и сделай их", List.of(smelt("raw_iron", 6), new PlannedAction("craft_item", 0, 2, "minecraft:iron_pickaxe")), wrong);
        for (String order : new String[] {"сплавь всё железо, 5 слитков мне", "сплавь всё железо, 5 мне", "сплавь железо отдай мне 5",
                "сплавь всё железо, 5 железа мне"}) runs(order, List.of(iron, giveFive), wrong);
        runs("сплавь всё железо, 10 мне, остальное себе", List.of(iron, new PlannedAction("give_items", 0, 10, "minecraft:iron_ingot")), wrong);
        runs("сплавь всё железо, 10 в сундук", List.of(iron, new PlannedAction("store_items", 0, 10, "minecraft:iron_ingot")), wrong);
        runs("пожарь мясо, мне 5 стейков", List.of(smelt("beef", all), new PlannedAction("give_items", 0, 5, "minecraft:cooked_beef")), wrong);
        // The limit of one thing is not the other's.
        for (String[] said : new String[][] {{"золота не больше 5", "raw_gold", "5"}, {"золота максимум 5", "raw_gold", "5"},
                {"золота хватит 5", "raw_gold", "5"}, {"меди не больше 10", "raw_copper", "10"}, {"картошки не больше 5", "potato", "5"}}) {
            String order = "сплавь железо и " + (said[1].equals("potato") ? "картошку" : said[1].equals("raw_copper") ? "медь" : "золото") + ", " + said[0];
            runs(order, List.of(iron, smelt(said[1], Integer.parseInt(said[2]))), wrong);
            refused(order, List.of(iron, smelt(said[1], all)), wrong);
        }
        runs("возьми золото и железо, железо не трогай, и сплавь", List.of(gold), wrong);
        refused("сплавь железо, не больше 5", List.of(iron), wrong);
        refused("сплавь 5 железок", List.of(iron), wrong);
        refused("сплавь всё железо, 5 мне", List.of(iron), wrong);
        refused("сплавь всё железо и 5 золота", List.of(iron, gold), wrong);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Fifth review: a limit stays a limit beside a give or a store of the same number; the number is the step's only where it is said of handing over. */
    @GameTest(template = "empty")
    public static void aLimitStaysBesideAHandOverOfTheSameNumber(GameTestHelper h) {
        int all = PlannedAction.ALL_CARRIED;
        PlannedAction iron = smelt("raw_iron", all), gold = smelt("raw_gold", all), beef = smelt("beef", all);
        PlannedAction give = new PlannedAction("give_items", 0, 20, "minecraft:iron_ingot"), store = new PlannedAction("store_items", 0, 20, "minecraft:iron_ingot");
        PlannedAction five = new PlannedAction("give_items", 0, 5, "minecraft:iron_ingot"), fiveGold = new PlannedAction("give_items", 0, 5, "minecraft:gold_ingot");
        List<String> wrong = new java.util.ArrayList<>();
        for (String order : new String[] {"сплавь железо, не больше 20, и отдай мне", "сплавь всё железо, 20 хватит, и отдай мне", "сплавь железо, только 20, и дай мне",
                "сплавь железо, максимум 20 мне", "сплавь железо, 20 штук, и отдай мне", "сплавь железо не больше 20 отдай мне"}) {
            refused(order, List.of(iron, give), wrong);
            runs(order, List.of(smelt("raw_iron", 20), give), wrong);
        }
        refused("сплавь железо, максимум 20, и положи в сундук", List.of(iron, store), wrong);
        refused("пожарь мясо, 10 штук, и дай мне", List.of(beef, new PlannedAction("give_items", 0, 10, "minecraft:cooked_beef")), wrong);
        refused("сплавь железо и золото, золота не больше 5, и отдай золото мне", List.of(iron, gold, fiveGold), wrong);
        runs("сплавь железо и золото, золота не больше 5, и отдай золото мне", List.of(iron, smelt("raw_gold", 5), fiveGold), wrong);
        refused("сплавь железо, но не больше 5, отдай мне 5", List.of(smelt("raw_iron", 20), five), wrong);
        refused("сплавь железо, 20 тебе хватит", List.of(iron), wrong);
        for (String order : new String[] {"сплавь всё железо, 5 слитков отдай мне", "сплавь всё железо и дай мне 5", "сплавь всё железо, мне 5 слитков", "сплавь железо дай 5"})
            runs(order, List.of(iron, five), wrong);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Sixth review: a part to leave, a ban of the whole stock, a number shared by several steps, and «и ещё», «не больше». */
    @GameTest(template = "empty")
    public static void theRemainderTheBanAndTheSumHold(GameTestHelper h) {
        int all = PlannedAction.ALL_CARRIED;
        PlannedAction iron = smelt("raw_iron", all), gold = smelt("raw_gold", all), copper = smelt("raw_copper", all), beef = smelt("beef", all);
        PlannedAction iron5 = smelt("raw_iron", 5), gold5 = smelt("raw_gold", 5), iron3 = smelt("raw_iron", 3), gold3 = smelt("raw_gold", 3);
        List<String> wrong = new java.util.ArrayList<>();
        // A part he is to leave, however small it is said to be: never the whole stock.
        for (String said : new String[] {"но оставь хотя бы 5", "оставь минимум 5 штук", "оставь не менее 5", "но хотя бы 5 оставь",
                "чтобы осталось не меньше 5", "пусть останется хотя бы 5", "должно остаться минимум 5", "а 10 придержи",
                "оставляй себе не меньше 3", "не трогай хотя бы 5"}) {
            refused("сплавь всё железо, " + said, List.of(iron), wrong);
            kept("сплавь всё железо, " + said, List.of(smelt("raw_iron", 59)), wrong);
        }
        // No number at all: every step is taken as «всё», so the only safe answer is the question.
        refused("сплавь всё железо, но хоть немного оставь", List.of(iron), wrong);
        refused("пожарь мясо, но хотя бы 5 стейков оставь", List.of(beef), wrong);
        kept("сплавь железо, ничего не оставляй", List.of(iron), wrong);
        // A ban of the whole stock stays one.
        for (String order : new String[] {"не плавь всё железо", "всё железо не плавь", "сплавь железо, но не всё", "сплавь не всё железо",
                "не надо переплавлять все железо", "только не плавь всё железо"}) refused(order, List.of(iron), wrong);
        refused("не надо переплавлять всю медь", List.of(copper), wrong);
        refused("не жарь всё мясо", List.of(beef), wrong);
        kept("не плавь всё, только золото", List.of(gold), wrong);
        kept("сплавь железо, а всё остальное не плавь", List.of(iron), wrong);
        kept("не плавь всё, только 5 железа", List.of(iron5), wrong);
        // One number of several steps is their sum, unless it is «по».
        for (String order : new String[] {"сплавь 5 руды", "сплавь железо и золото, всего 5 штук", "сплавь железо и золото всего 5",
                "сплавь железо и золото, в сумме 5", "сплавь железо и золото, 5 в сумме", "сплавь железо и золото, вместе не больше 5",
                "сплавь железо и золото, не больше 5", "сплавь железо и золото не больше 5", "сплавь железо и золото максимум 5", "переплавь железо и золото, 5 штук", "сплавь руды не больше 5",
                "сплавь 5 железа и золота в сумме", "сплавь всего 5 руды"}) {
            refused(order, List.of(iron5, gold5), wrong);
            refused(order, List.of(iron, gold5), wrong);
            kept(order, List.of(smelt("raw_iron", 2), gold3), wrong);
        }
        refused("пожарь 5 мяса", List.of(smelt("beef", 5), smelt("porkchop", 5)), wrong);
        for (String order : new String[] {"сплавь по 5 железа и золота", "сплавь по 5 руды", "сплавь железо и золото по 5"}) {
            kept(order, List.of(iron5, gold5), wrong);
            refused(order, List.of(iron, gold5), wrong);
        }
        kept("пожарь по 3 мяса", List.of(smelt("beef", 3), smelt("porkchop", 3)), wrong);
        refused("сплавь по 5", List.of(iron), wrong);
        kept("сплавь всего 5 железа и 3 золота", List.of(iron5, gold3), wrong);
        kept("сплавь 5 железа и 3 золота, всего 8", List.of(iron5, gold3), wrong);
        // «И ещё» adds up.
        for (String order : new String[] {"сплавь 5 железа и ещё 3 железа", "сплавь 5 железа и ещё 3", "сплавь 5 и ещё 3 железа",
                "сплавь железа 5 плюс 3", "сплавь пять железа, а потом ещё три", "сплавь 5 железа, ещё железа 3"}) {
            kept(order, List.of(smelt("raw_iron", 8)), wrong);
            refused(order, List.of(iron3), wrong);
            refused(order, List.of(iron5), wrong);
            refused(order, List.of(iron), wrong);
        }
        kept("сплавь 5 железа и ещё 3 золота", List.of(iron5, gold3), wrong);
        kept("сплавь железо и золота не больше 5", List.of(iron, gold5), wrong);
        kept("сплавь железо, золота не больше 5", List.of(iron, gold5), wrong);
        // An upper limit is no exact number.
        for (String order : new String[] {"сплавь не больше 5 железа", "сплавь максимум 5 железа", "сплавь 5 железа максимум",
                "сплавь до 5 железа", "переплавь не более пяти железа", "сплавь железа не выше 5"}) {
            kept(order, List.of(iron3), wrong);
            kept(order, List.of(iron5), wrong);
            refused(order, List.of(smelt("raw_iron", 6)), wrong);
            refused(order, List.of(iron), wrong);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /**
     * Seventh review: «не плавь 5 железа» is a ban, not a limit of five. Beside a ban a number limits only where the words
     * compare with it. «run»: the plan of that many of each thing runs; «ask»: he starts nothing and asks.
     */
    @GameTest(template = "empty")
    public static void aBanBesideANumberIsNoLimit(GameTestHelper h) {
        String[][] cases = {
                {"не плавь 5 железа", "i5", "ask"}, {"не плавь 5", "i5", "ask"}, {"5 железа не плавь", "i5", "ask"},
                {"железа 5 не плавь", "i5", "ask"}, {"не плавь железо 5 штук", "i5", "ask"}, {"Не Плавь Пять Железа".toLowerCase(java.util.Locale.ROOT), "i5", "ask"},
                {"не переплавляй 5 железа", "i5", "ask"}, {"не надо плавить 5 железа", "i5", "ask"}, {"5 железа не надо", "i5", "ask"},
                {"хватит плавить 5 железа", "i5", "ask"}, {"не плавь ни одного железа", "i1", "ask"}, {"не плавь все 5 железа", "i5", "ask"},
                {"не плавь, пожалуйста, 5 железа", "i5", "ask"}, {"сплавь железо, 5 не плавь", "i5", "ask"}, {"сплавь всё золото, не плавь 5 железа", "g i5", "ask"},
                {"сплавь всё золото, не плавь 5 железа", "g", "run"}, {"сплавь всё золото не плавь 5 железа", "i5", "ask"},
                {"не плавь больше 5 железа", "i5", "run"}, {"не плавь больше пяти железа", "i5", "run"}, {"не плавь больше чем 5", "i5", "run"},
                {"не плавь более 5 железа", "i3", "run"}, {"не плавь железа больше 5", "i5", "run"}, {"больше 5 железа не плавь", "i5", "run"},
                {"не плавь больше 5 железа", "i", "ask"}, {"не плавь больше 5", "i9", "ask"}, {"не больше 5 железа сплавь", "i5", "run"},
                {"сплавь железо, не больше 5", "i5", "run"}, {"не надо больше 5 железа", "i5", "run"}, {"не плавь всё, только 5 железа", "i5", "run"},
                {"не плавь все только 5 железа", "i5", "run"}, {"хватит 5 железа", "i5", "run"}, {"сплавь максимум 5 железа", "i5", "run"},
                {"плавь 5 железа", "i5", "run"}, {"больше не плавь", "i", "ask"}};
        expect(h, cases);
    }

    /**
     * Eighth review: a thing put off or left alone in any words is not smelted whole, a ban said after the number is a ban,
     * and ordinary orders are not asked about. Written as in {@link #aBanBesideANumberIsNoLimit}.
     */
    @GameTest(template = "empty")
    public static void aThingLeftInAnyWordsIsNotSmelted(GameTestHelper h) {
        String[][] cases = {
                {"сплавь всю руду, железо оставь на потом", "i g", "ask"}, {"сплавь всю руду, железо потом", "i g", "ask"},
                {"сплавь всю руду, только не железо", "i g", "ask"}, {"сплавь всю руду помимо железа", "i g", "ask"},
                {"сплавь всю руду, железную не трогай", "i g", "ask"}, {"сплавь всю руду, там железо, его не трогай", "i g", "ask"},
                {"сплавь всю руду, железо оставь мне", "i g", "ask"}, {"сплавь всё, но только железо", "i g", "ask"},
                {"сплавь всё железо, чуток оставь", "i", "ask"}, {"5 железа, не плавь", "i5", "ask"}, {"не трогай 5 железа", "i5", "ask"},
                {"оставь 5 железа", "i5", "ask"}, {"добудь железо, плавить не надо", "i", "ask"},
                {"добудь железо и золото, сплавь железо", "i g", "ask"}, {"сплавь всё железо, как будет 5 - остановись", "i", "ask"},
                {"сплавь всё железо, не больше 5-ти", "i", "ask"}, {"сплавь не больше восьми железа", "i8", "run"},
                {"сплавь всё железо, не больше шести", "i6", "run"}, {"сплавь всё железо, не больше двадцати пяти", "i25", "run"},
                {"сплавь всё железо", "i", "run"}, {"накопай железа, золота и переплавь", "i g", "run"},
                {"ты не сплавил железо, сплавь", "i", "run"}, {"сплавь железо и оставь себе", "i", "run"},
                {"сплавь железо, уголь не трогай", "i", "run"}, {"сплавь железо сразу в двух", "i", "run"},
                {"сплавь железо, в сумке 40 железа", "i", "run"}, {"сплавь 5 железа, остальное железо не трогай", "i5", "run"}};
        expect(h, cases);
    }

    private static void expect(GameTestHelper h, String[][] cases) {
        List<String> wrong = new java.util.ArrayList<>();
        for (String[] c : cases) {
            List<PlannedAction> plan = java.util.Arrays.stream(c[1].split(" ")).map(step -> smelt(step.startsWith("g") ? "raw_gold" : "raw_iron",
                    step.length() == 1 ? PlannedAction.ALL_CARRIED : Integer.parseInt(step.substring(1)))).toList();
            if (c[2].equals("run")) kept(c[0], plan, wrong);
            else refused(c[0], plan, wrong);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    private static void runs(String order, List<PlannedAction> plan, List<String> wrong) {
        var reply = CompanionPlanRequirements.apply(order, new CompanionReply("ок", plan));
        if (reply.actions().isEmpty()) wrong.add("«" + order + "» " + plan + " -> " + reply.text());
    }

    private static PlannedAction smelt(String item, int count) {
        return new PlannedAction("smelt_items", 0, count, "minecraft:" + item);
    }
}
