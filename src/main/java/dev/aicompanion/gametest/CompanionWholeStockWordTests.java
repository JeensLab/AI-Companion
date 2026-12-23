package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionWholeStockQuestion;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;

/** «Всё» of one of several things (PR #471): the words say which, or he asks. Words and reports only, no world. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWholeStockWordTests {
    private static final int EVERY = PlannedAction.ALL_CARRIED;

    /** PR #471 review: beside «всё» of one thing the number said of another is bound to its own thing, or he is asked. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aNumberIsOfTheThingItIsSaidOf(GameTestHelper h) {
        String iron = "minecraft:iron_ingot", gold = "minecraft:gold_ingot", flint = "minecraft:flint";
        List<String> wrong = new java.util.ArrayList<>();
        // The words, the model's counts of iron and gold, what is left of the plan in that order (none: he is asked).
        Object[][] both = {
                {"отдай 5 железа и всё золото", 0, 5, ""}, {"отдай 5 железа и всё золото", 0, 1, ""}, {"отдай всё золото и 5 железа", 0, 5, ""},
                {"отдай пять слитков железа и всё золото", 0, 5, ""}, {"отдай железо, 5 штук, и всё золото", 0, 5, ""},
                {"отдай железа не больше 5 и всё золото", 0, 5, ""}, {"отдай всё золото, а железа только 5", 0, 5, ""},
                {"отдай 5 железа, потом отдай всё золото", 0, 5, ""}, {"отдай стак железа и всё золото", 0, 64, ""},
                {"отдай 5 железа и всё золото", 3, 0, ""}, {"забери 5 железа и всё золото из сундука", 0, 5, ""},
                {"отдай 5 железа и золота", 5, 0, ""}, {"отдай всё золото и железо, но не больше 5", 0, 0, ""},
                {"отдай 5 железа и всё золото", 5, 0, "5 0"}, {"отдай всё золото и 5 железа", 5, 0, "5 0"},
                {"отдай железо, 5 штук, и всё золото", 5, 0, "5 0"}, {"отдай всё железо и золото", 0, 0, "0 0"}};
        for (Object[] c : both) {
            String type = ((String) c[0]).startsWith("забери") ? "take_items" : "give_items";
            var plan = apply((String) c[0], List.of(step(type, iron, (int) c[1]), step(type, gold, (int) c[2])));
            String counts = plan.stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[3])) wrong.add("«" + c[0] + "» " + c[1] + "," + c[2] + " -> " + plan);
        }
        // The model forgot the other step: the one left keeps its own amount.
        Object[][] alone = {
                {"отдай 5 железа и всё золото", iron, 5}, {"отдай всё золото и 5 железа", iron, 5}, {"отдай 5 железа и всё золото", gold, EVERY},
                {"отдай всё золото и до 5 железа", iron, 5}, {"отдай всё золото и железа 5", iron, 5}, {"отдай всё железо за 5 минут", iron, EVERY}};
        for (Object[] c : alone) {
            var reply = zero((String) c[0], "give_items", (String) c[1]);
            if (reply.actions().size() != 1 || reply.actions().getFirst().count() != (int) c[2]) wrong.add("«" + c[0] + "» -> " + reply.actions());
        }
        // A thing with no known name beside a swapped number: still asked.
        var swapped = apply("отдай 5 кремня и всё золото", List.of(step("give_items", flint, EVERY), step("give_items", gold, 5)));
        if (!swapped.isEmpty()) wrong.add("flint and gold swapped -> " + swapped);
        var right = apply("отдай всё кремень и 5 золота", List.of(step("give_items", flint, EVERY), step("give_items", gold, 5)));
        if (right.size() != 2) wrong.add("flint and gold -> " + right);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** PR #471 second review: a plan the words do not contradict runs as it is; a number swapped between two things is asked. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aCorrectPlanOfTwoThingsIsNotAskedBack(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The words and the steps as «item:count», give_items unless the words say otherwise.
        String[][] right = {
                {"дай одну железную кирку и всё золото", "iron_pickaxe:1 gold_ingot:0"}, {"дай 2 железные кирки и всё золото", "iron_pickaxe:2 gold_ingot:0"},
                {"дай один железный меч и весь уголь", "iron_sword:1 coal:0"}, {"дай 2 дубовые доски и всё железо", "oak_planks:2 iron_ingot:0"},
                {"дай 5 сырого железа и всё золото", "raw_iron:5 gold_ingot:0"}, {"дай 5 шт. железа и всё золото", "iron_ingot:5 gold_ingot:0"},
                {"дай железа штук 5 и всё золото", "iron_ingot:5 gold_ingot:0"}, {"дай железа примерно 5 и всё золото", "iron_ingot:5 gold_ingot:0"},
                {"дай всё железо и золото и 5 угля", "iron_ingot:0 gold_ingot:0 coal:5"},
                {"дай 5 угля, железо и всё золото", "coal:5 iron_ingot:1 gold_ingot:0"}, {"дай 5 угля, всё золото и меч", "coal:5 gold_ingot:0 iron_sword:1"},
                {"дай 5 хлеба, топор и всё золото", "bread:5 iron_axe:1 gold_ingot:0"}, {"дай 5 хлеба топор и всё золото", "bread:5 iron_axe:1 gold_ingot:0"},
                {"сделай из всех брёвен доски и одну деревянную кирку", "oak_planks:0 wooden_pickaxe:1"},
                {"дай 5 берёзовых досок и все дубовые", "birch_planks:5 oak_planks:0"}, {"дай все дубовые доски и 5 берёзовых досок", "oak_planks:0 birch_planks:5"},
                {"дай все каменные кирки и одну железную кирку", "stone_pickaxe:0 iron_pickaxe:1"}, {"дай весь уголь и 5 древесного угля", "coal:0 charcoal:5"},
                {"дай всё железо и 5 железной руды", "iron_ingot:0 iron_ore:5"}, {"отдай 5 дубовых досок и все берёзовые доски", "oak_planks:5 birch_planks:0"}, {"отдай 5 стрел и весь порох", "arrow:5 gunpowder:0"},
                {"отдай все стрелы и 5 пороха", "arrow:0 gunpowder:5"}, {"отдай 5 камня и всю землю", "cobblestone:5 dirt:0"},
                {"отдай пять железных слитков и все золотые", "iron_ingot:5 gold_ingot:0"}};
        String[][] swapped = {
                {"отдай 5 стрел и весь порох", "arrow:0 gunpowder:5"}, {"отдай 5 камня и всю землю", "cobblestone:0 dirt:5"},
                {"отдай все стрелы и 5 пороха", "arrow:5 gunpowder:0"}, {"отдай пять железных слитков и все золотые", "iron_ingot:0 gold_ingot:5"},
                {"отдай 5 слитков железа и все слитки золота", "iron_ingot:0 gold_ingot:5"}, {"отдай 5 дубовых досок и все берёзовые доски", "oak_planks:0 birch_planks:5"},
                {"отдай 5 железной руды и всё железо", "iron_ore:0 iron_ingot:5"}, {"отдай 5 железа и золото", "iron_ingot:5 gold_ingot:0"}};
        for (String[][] table : new String[][][] {right, swapped}) {
            for (String[] c : table) {
                String type = c[0].startsWith("сделай") ? "craft_item" : "give_items";
                var steps = Arrays.stream(c[1].split(" ")).map(item -> step(type, "minecraft:" + item.split(":")[0], Integer.parseInt(item.split(":")[1]))).toList();
                var plan = apply(c[0], steps);
                if (!plan.equals(table == right ? steps : List.<PlannedAction>of())) wrong.add("«" + c[0] + "» " + c[1] + " -> " + plan);
            }
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** PR #471 third review: the whole stock of one of several things only where the words say which; else he asks. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theWholeStockNeedsItsOwnWords(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The words, the model's «item:count», the counts left of the plan (empty: he is asked).
        String[][] cases = {
                {"отдай 5 стрел и весь порох", "gunpowder:5 arrow:0", ""}, {"отдай 5 стрел и весь порох", "gunpowder:0 arrow:5", "0 5"},
                {"отдай 5 дубовых досок и все берёзовые", "birch_planks:5 oak_planks:0", ""},
                {"отдай 5 дубовых досок и все берёзовые", "birch_planks:0 oak_planks:5", "0 5"},
                {"отдай 5 дубовых досок и все берёзовые", "birch_planks:0 oak_planks:0", ""},
                {"отдай 5 еловых досок и все вишнёвые", "cherry_planks:5 spruce_planks:0", ""},
                {"отдай 5 огненных стержней и весь порох", "gunpowder:5 blaze_rod:0", ""},
                {"отдай 5 огненных стержней и весь порох", "blaze_rod:5 gunpowder:0", "5 0"},
                {"отдай 0 стрел и весь порох", "arrow:0 gunpowder:0", ""},
                {"отдай золото и всё железо", "gold_ingot:0", ""}, {"отдай всё железо", "netherite_scrap:0", ""},
                {"отдай 5 перьев и всю шерсть", "feather:0", "5"}, {"отдай 5 стрел и весь порох", "arrow:0", "5"},
                {"отдай 5 стрел и весь порох", "gunpowder:0", "0"}, {"отдай все дубовые доски и все берёзовые", "birch_planks:0 oak_planks:0", "0 0"},
                {"отдай весь порох и все стрелы", "arrow:0 gunpowder:0", "0 0"}, {"отдай всё железо", "iron_ingot:0", "0"},
                {"отдай шерсть всю", "white_wool:0", "0"}, {"отдай все берёзовые доски", "birch_planks:0", "0"}, {"отдай 5 шт. стрел и весь порох", "arrow:5 gunpowder:0", "5 0"}};
        for (String[] c : cases) {
            var steps = Arrays.stream(c[1].split(" ")).map(item -> step("give_items", "minecraft:" + item.split(":")[0], Integer.parseInt(item.split(":")[1]))).toList();
            var plan = apply(c[0], steps);
            String counts = plan.stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[2])) wrong.add("«" + c[0] + "» " + c[1] + " -> " + plan);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Two steps of «всё»: what he says names both, not the last one alone. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void twoWholeStocksAreBothSaid(GameTestHelper h) {
        String oak = "minecraft:oak_planks", birch = "minecraft:birch_planks";
        String given = CompanionDialogue.summarize(List.of(step("give_items", oak, EVERY), step("give_items", birch, EVERY)),
                "Бросил тебе 40 «A» — подбери у ног.\nБросил тебе 8 «B» — подбери у ног.");
        String taken = CompanionDialogue.summarize(List.of(step("take_items", oak, EVERY), step("take_items", birch, EVERY)),
                "Забрал 40 предметов. Ещё 3 не влезло в сумку, они остались на месте. В сумке: A.\nЗабрал 8 предметов. В сумке: A, B.");
        h.assertTrue(given.equals("Бросил тебе 40 «A», 8 «B» — подбери у ног."), "Not both given said: " + given);
        h.assertTrue(taken.contains("40 «Oak Planks», 8 «Birch Planks»") && taken.contains("не влезло"), "Not both taken said: " + taken);
        h.succeed();
    }

    /** PR #471 fourth review: only a provable contradiction is asked back; a whole stock that reads two ways is. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyAContradictionIsAsked(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The words, the model's «item:count», whether he asks; a plan not asked about runs unchanged.
        String[][] cases = {
                // Things by what is left of the words.
                {"отдай весь песок и весь гравий", "sand:0 gravel:0", ""}, {"дай лук и все стрелы", "bow:1 arrow:0", ""},
                {"отдай всё железо и мясо", "iron_ingot:0 beef:0", ""}, {"отдай всё железо и мясо", "iron_ingot:0 beef:1", ""},
                {"дай ведро и всё железо", "bucket:1 iron_ingot:0", ""}, {"отдай всё железо и фонарь", "iron_ingot:0 lantern:1", ""},
                {"отдай весь фонарь и всю наковальню", "lantern:0 anvil:0", ""}, {"отдай 5 фонарей и всю наковальню", "lantern:0 anvil:5", "ask"},
                {"отдай всю еду", "bread:0 apple:0", ""}, {"отдай всю броню", "iron_helmet:0 iron_boots:0", ""},
                {"отдай все слитки", "iron_ingot:0 gold_ingot:0", ""}, {"отдай всю руду", "raw_iron:0 raw_gold:0", ""},
                // A thing named with no amount.
                {"отдай всё железо и золото", "iron_ingot:0 gold_ingot:0", ""}, {"отдай железо и золото всё", "iron_ingot:0 gold_ingot:0", ""},
                {"отдай золото и всё железо", "gold_ingot:0 iron_ingot:0", "ask"}, {"отдай золото и всё железо", "gold_ingot:1 iron_ingot:0", ""},
                {"дай алмаз и всё железо", "diamond:0 iron_ingot:0", "ask"}, {"дай кирку и всё железо", "iron_pickaxe:0 iron_ingot:0", "ask"},
                {"дай 3 железа и алмаз", "iron_ingot:3 diamond:0", "ask"}, {"дай 3 железа и алмаз", "iron_ingot:3 diamond:1", ""},
                {"отдай 5 железа и золота", "iron_ingot:5 gold_ingot:0", "ask"}, {"дай железа и весь уголь", "iron_ingot:10 coal:0", ""},
                {"дай досок и всё железо", "oak_planks:16 iron_ingot:0", ""}, {"отдай мясо и всё железо", "beef:0 iron_ingot:0", "ask"},
                // Adjectives stay with their thing.
                {"отдай 5 золотых яблок и всё золото", "golden_apple:5 gold_ingot:0", ""},
                {"отдай 5 золотых яблок и всё золото", "golden_apple:0 gold_ingot:5", "ask"},
                {"отдай все железные блоки и 5 железа", "iron_block:0 iron_ingot:5", ""},
                {"отдай все железные блоки и 5 железа", "iron_block:5 iron_ingot:0", "ask"},
                {"отдай 5 белой шерсти и всю черную", "white_wool:5 black_wool:0", ""},
                {"отдай 5 белой шерсти и всю черную", "white_wool:0 black_wool:5", "ask"},
                // No punctuation.
                {"отдай железа 5 золото все", "iron_ingot:5 gold_ingot:0", ""}, {"отдай железа 5 золото все", "iron_ingot:0 gold_ingot:5", "ask"},
                // Amounts no rule counts.
                {"отдай жменю железа", "iron_ingot:0", "ask"}, {"отдай десяточек железа", "iron_ingot:0", "ask"},
                {"отдай пол стака железа", "iron_ingot:0", "ask"}};
        for (String[] c : cases) {
            var steps = steps("give_items", c[1]);
            var plan = apply(c[0], steps);
            if (!plan.equals(c[2].isEmpty() ? steps : List.<PlannedAction>of())) wrong.add("«" + c[0] + "» " + c[1] + " -> " + plan);
        }
        // Crafts: the only «всё» beside one thing to craft is its material.
        String[][] crafts = {
                {"распили все дубовые бревна на доски", "oak_planks:0"}, {"переработай все бревна в доски", "oak_planks:0"},
                {"переделай все дубовые доски в палки", "stick:0"}, {"сделай из всех слитков железа блоки", "iron_block:0"},
                {"все сырое железо в блоки", "raw_iron_block:0"}, {"из всех бревен сделай доски и сундук", "oak_planks:0 chest:1"}};
        for (String[] c : crafts) {
            var steps = steps("craft_item", c[1]);
            var plan = apply(c[0], steps);
            if (!plan.equals(steps)) wrong.add("«" + c[0] + "» " + c[1] + " -> " + plan);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** «Сколько именно?» ends with its answer: the plan asked about runs with what he said, whatever the model made of it. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theAnswerToTheQuestionRunsThePlan(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The order, the model's plan, the answer, the plan that runs (empty: asked again, or not an answer).
        String[][] talks = {
                {"give_items", "отдай золото и всё железо", "gold_ingot:0 iron_ingot:0", "всё", "gold_ingot:0 iron_ingot:0"},
                {"give_items", "отдай золото и всё железо", "gold_ingot:0 iron_ingot:0", "да, всё", "gold_ingot:0 iron_ingot:0"},
                {"give_items", "отдай золото и всё железо", "gold_ingot:0 iron_ingot:0", "всё отдай", "gold_ingot:0 iron_ingot:0"},
                {"give_items", "отдай золото и всё железо", "gold_ingot:0 iron_ingot:0", "5", "gold_ingot:5 iron_ingot:0"},
                {"give_items", "отдай 5 стрел и весь порох", "arrow:0 gunpowder:5", "всё", "arrow:0 gunpowder:0"},
                {"give_items", "отдай 5 стрел и весь порох", "arrow:0 gunpowder:5", "стрел 5, пороха всё", "arrow:5 gunpowder:0"},
                {"give_items", "отдай 5 стрел и весь порох", "arrow:0 gunpowder:5", "5", ""},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "пять штук", "iron_ingot:5"},
                {"craft_item", "сделай пол стака досок", "oak_planks:0", "всё", "oak_planks:0"},
                {"craft_item", "сделай жменю досок", "oak_planks:0", "из всех", "oak_planks:0"},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "пойдём домой", ""},
                // The ordinary ways to answer.
                {"give_items", "отдай жменю железа", "iron_ingot:0", "Олег, 5", "iron_ingot:5"},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "пять, Олег", "iron_ingot:5"},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "только 5", "iron_ingot:5"},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "5 хватит", "iron_ingot:5"},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "давай всё", "iron_ingot:0"},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "целиком", "iron_ingot:0"},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "всё что есть", "iron_ingot:0"},
                // «Хватит» without a number calls it off; a bare «ну всё» is no answer either.
                {"give_items", "отдай жменю железа", "iron_ingot:0", "всё, хватит", ""},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "ну всё, хватит", ""},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "хватит, всё", ""},
                {"give_items", "отдай жменю железа", "iron_ingot:0", "ну всё", ""}};
        for (String[] talk : talks) {
            var reply = CompanionPlanRequirements.apply(talk[1], new CompanionReply("Ок", steps(talk[0], talk[2])));
            if (!reply.actions().isEmpty() || !reply.text().startsWith("Сколько ") || OpenRouterClient.wordsRefused(talk[1], true, reply))
                wrong.add("«" + talk[1] + "» is not asked: " + reply);
            CompanionWholeStockQuestion.delivered(reply.text());
            // The model answers «всё» with words alone, or with its own guess.
            var after = apply(talk[3], List.of());
            if (!talk[4].isEmpty() && !after.equals(steps(talk[0], talk[4]))) wrong.add("«" + talk[1] + "» «" + talk[3] + "» -> " + after);
            if (talk[4].isEmpty() && !after.isEmpty()) wrong.add("«" + talk[3] + "» ran " + after);
        }
        // A new topic forgets the question.
        asked("отдай жменю железа", "give_items", "iron_ingot:0");
        apply("пойдём домой", List.of());
        if (!apply("всё", List.of()).isEmpty()) wrong.add("a forgotten question was answered");
        var named = CompanionPlanRequirements.apply("отдай золото и всё железо", new CompanionReply("Ок", steps("give_items", "gold_ingot:0 iron_ingot:0")));
        if (!named.text().contains("Gold Ingot") || named.text().contains("minecraft:")) wrong.add("the thing is not named: " + named.text());
        apply("пойдём домой", List.of());
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** An order with two steps of one thing: the answer is said of both, the hand-over is not lost. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theAnswerKeepsTheHandOver(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        String planks = "minecraft:oak_planks", coal = "minecraft:coal", iron = "minecraft:iron_ingot";
        String[][] talks = {{"сделай десяточек досок и отдай мне", "10"}, {"принеси из сундука 5 угля и всё железо", "всё"}};
        List<List<PlannedAction>> plans = List.of(List.of(step("craft_item", planks, EVERY), step("give_items", planks, EVERY)),
                List.of(step("take_items", coal, EVERY), step("take_items", iron, 5), step("give_items", coal, EVERY), step("give_items", iron, 5)));
        for (int i = 0; i < talks.length; i++) {
            var reply = CompanionPlanRequirements.apply(talks[i][0], new CompanionReply("Ок", plans.get(i)));
            CompanionWholeStockQuestion.delivered(reply.text());
            var after = apply(talks[i][1], List.of());
            var kinds = after.stream().map(step -> step.type() + " " + step.item()).toList();
            if (!reply.actions().isEmpty() || !kinds.equals(plans.get(i).stream().map(step -> step.type() + " " + step.item()).toList()))
                wrong.add("«" + talks[i][0] + "» «" + talks[i][1] + "» asked " + reply.actions() + ", ran " + after);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /**
     * An order stopped, or left in another world, is never run by a later «всё»: its question was not heard, or was answered
     * by something else, or is old.
     */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aCancelledOrderIsNotRunByALaterAnswer(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // «Стоп» while the order was on its way: the screen drops the late reply, the question is never heard.
        CompanionPlanRequirements.apply("отдай жменю железа", new CompanionReply("Ок", steps("give_items", "iron_ingot:0")));
        if (!apply("всё", List.of()).isEmpty()) wrong.add("an unheard question was answered");
        // Another world, then the late reply.
        OpenRouterClient.resetSession();
        CompanionPlanRequirements.apply("отдай жменю железа", new CompanionReply("Ок", steps("give_items", "iron_ingot:0")));
        if (!apply("всё", List.of()).isEmpty()) wrong.add("a question of another world was answered");
        asked("отдай жменю железа", "give_items", "iron_ingot:0");
        OpenRouterClient.resetSession();
        if (!apply("всё", List.of()).isEmpty()) wrong.add("answered after the world changed");
        asked("отдай жменю железа", "give_items", "iron_ingot:0");
        OpenRouterClient.recordPlayerOrder("стоп");
        if (!apply("всё", List.of()).isEmpty()) wrong.add("answered after «стоп»");
        asked("отдай жменю железа", "give_items", "iron_ingot:0");
        OpenRouterClient.recordLocalExchange("как тебя зовут", "Олег.");
        if (!apply("всё", List.of()).isEmpty()) wrong.add("answered after a local reply");
        var old = CompanionPlanRequirements.apply("отдай жменю железа", new CompanionReply("Ок", steps("give_items", "iron_ingot:0")));
        CompanionWholeStockQuestion.delivered(old.text(), "Олег", System.nanoTime() - java.time.Duration.ofSeconds(90).toNanos());
        if (!apply("всё", List.of()).isEmpty()) wrong.add("an old question was answered");
        // The minute is counted to the answer, not to the model's reading of it.
        var slow = CompanionPlanRequirements.apply("отдай жменю железа", new CompanionReply("Ок", steps("give_items", "iron_ingot:0")));
        long now = System.nanoTime(), second = java.time.Duration.ofSeconds(1).toNanos();
        CompanionWholeStockQuestion.delivered(slow.text(), "Олег", now - 61 * second);
        CompanionWholeStockQuestion.heard("всё", "Олег", now - 41 * second);
        if (apply("всё", List.of()).isEmpty()) wrong.add("an answer in time was lost to a slow model");
        // A line said while the answer is with the model does not take the answer back; «стоп» always does.
        asked("отдай жменю железа", "give_items", "iron_ingot:0");
        CompanionWholeStockQuestion.heard("всё", "Олег", System.nanoTime());
        CompanionWholeStockQuestion.heard("спасибо", "Олег", System.nanoTime());
        OpenRouterClient.recordLocalExchange("спасибо", "Не за что.");
        if (apply("всё", List.of()).isEmpty()) wrong.add("«спасибо» lost the answer");
        asked("отдай жменю железа", "give_items", "iron_ingot:0");
        CompanionWholeStockQuestion.heard("всё", "Олег", System.nanoTime());
        CompanionWholeStockQuestion.heard("стоп", "Олег", System.nanoTime());
        OpenRouterClient.recordPlayerOrder("стоп");
        if (!apply("всё", List.of()).isEmpty()) wrong.add("«стоп» did not take the answer back");
        asked("отдай жменю железа", "give_items", "iron_ingot:0");
        CompanionWholeStockQuestion.heard("спасибо", "Олег", System.nanoTime());
        if (!apply("всё", List.of()).isEmpty()) wrong.add("a new line did not forget the question");
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The answer changes only the steps asked about: an amount said of the other operation stays. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theAnswerKeepsTheOtherOperationsAmount(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The order, the model's two steps and their counts, the answer, the counts that run.
        String[][] talks = {
                {"забери из сундука жменю железа и отдай мне 2 железа", "take_items give_items", "0 2", "всё", "0 2"},
                {"забери из сундука жменю железа и отдай мне 2 железа", "take_items give_items", "0 0", "10", "10 2"},
                {"сделай десяточек железных слитков и отдай мне 2", "craft_item give_items", "0 2", "10", "10 2"},
                {"сделай жменю железных слитков и отдай мне всё железо", "craft_item give_items", "0 0", "10", "10 0"},
                {"сделай жменю железных слитков и отдай мне", "craft_item give_items", "0 1", "10", "10 10"},
                {"забери всё железо из сундука и отдай мне жменю", "take_items give_items", "0 0", "5", "0 5"},
                {"отдай мне 2 железа, а из сундука забери жменю", "give_items take_items", "2 0", "7", "2 7"}};
        for (String[] talk : talks) {
            var types = talk[1].split(" ");
            var counts = talk[2].split(" ");
            var question = CompanionPlanRequirements.apply(talk[0], new CompanionReply("Ок", List.of(
                    step(types[0], "minecraft:iron_ingot", Integer.parseInt(counts[0])), step(types[1], "minecraft:iron_ingot", Integer.parseInt(counts[1])))));
            CompanionWholeStockQuestion.delivered(question.text());
            var after = apply(talk[3], List.of()).stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!question.actions().isEmpty() || !after.equals(talk[4])) wrong.add("«" + talk[0] + "» «" + talk[3] + "» asked " + question.actions() + ", ran " + after);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** A forbidden thing is not run, in any order of words; what cannot be told apart is asked about. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aForbiddenThingIsNotRun(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The operation, the words, the model's «item:count», the steps left (empty: he is asked).
        String two = "arrow:0 gunpowder:0", three = "arrow:0 gunpowder:0 flint:0";
        String[][] cases = {
                {"give_items", "отдай все стрелы и не трогай порох", two, "arrow:0"},
                {"give_items", "отдай все стрелы, порох не трогай", two, "arrow:0"},
                {"give_items", "отдай все стрелы, а порох не надо", two, "arrow:0"},
                {"give_items", "порох не надо, отдай все стрелы", two, "arrow:0"},
                {"give_items", "не надо пороха, отдай все стрелы", two, "arrow:0"},
                {"give_items", "отдай все стрелы без пороха", two, "arrow:0"},
                {"give_items", "отдай всё кроме пороха", two, "arrow:0"},
                {"give_items", "отдай все стрелы, но не порох", two, "arrow:0"},
                {"give_items", "отдай все стрелы а порох нет", two, "arrow:0"},
                {"give_items", "отдай стрелы все а порох оставь", two, "arrow:0"},
                {"give_items", "оставь порох себе, а стрелы все отдай", two, "arrow:0"},
                {"give_items", "отдай все стрелы, пороха не давай", two, "arrow:0"},
                {"give_items", "все стрелы отдай, порох придержи", two, "arrow:0"},
                {"give_items", "не отдавай порох, отдай все стрелы", two, "arrow:0"},
                {"give_items", "отдай все стрелы и порох не отдавай", two, "arrow:0"},
                {"give_items", "отдай все стрелы и ни в коем случае не трогай порох", two, "arrow:0"},
                {"give_items", "не трогай порох и кремень, а стрелы все отдай", three, "arrow:0"},
                {"give_items", "отдай всё кроме пороха и кремня", three, "arrow:0"},
                {"take_items", "забери все стрелы из сундука, порох не бери", two, "arrow:0"},
                {"craft_item", "сделай все доски, а палки не делай", "oak_planks:0 stick:0", "oak_planks:0"},
                {"give_items", "отдай все дубовые доски, берёзовые не трогай", "oak_planks:0 birch_planks:0", "oak_planks:0"},
                // Nothing forbidden.
                {"give_items", "отдай все стрелы и весь порох", two, two},
                {"give_items", "отдай все стрелы и порох, не тяни", two, two},
                // Not told apart: asked before anything runs.
                {"give_items", "не отдавай порох", "gunpowder:0", ""},
                {"give_items", "отдай стрелы, порох не трогай", "gunpowder:5", ""},
                {"take_items", "порох из сундука не бери", "gunpowder:0", ""},
                {"take_items", "возьми стрелы, порох из большого сундука не бери", "arrow:12 gunpowder:0", "arrow:12"},
                {"give_items", "отдай всё, только фонарь не трогай", "arrow:0 lantern:0", ""},
                {"give_items", "отдай всё кроме фонаря", "arrow:0 lantern:0", ""},
                {"give_items", "отдай всю еду кроме хлеба", "food:0", ""},
                {"give_items", "отдай все стрелы, порох и кремень не трогай", three, ""}};
        for (String[] c : cases) {
            var plan = apply(c[1], steps(c[0], c[2]));
            var left = c[3].isEmpty() ? List.<PlannedAction>of() : steps(c[0], c[3]);
            if (!plan.equals(left)) wrong.add("«" + c[1] + "» " + c[2] + " -> " + plan);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The number said of another thing or deed is not the hand-over's: it is asked. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aNumberOfAnotherDeedIsNotTheHandOvers(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The words, the thing the model gave a zero, its count in the plan (empty: he is asked).
        String[][] cases = {
                {"отдай золото и сплавь 5 железа", "gold_ingot", ""}, {"отдай железо и убей 5 зомби", "iron_ingot", ""},
                {"отдай всё золото и сплавь 5 железа", "gold_ingot", "0"}, {"отдай золото, 5 штук", "gold_ingot", "5"},
                {"отдай 5 железяк", "iron_ingot", "5"}};
        for (String[] c : cases) {
            var reply = zero(c[0], "give_items", "minecraft:" + c[1]);
            String counts = reply.actions().stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[2])) wrong.add("«" + c[0] + "» -> " + reply.actions());
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    private static void asked(String words, String type, String items) {
        CompanionWholeStockQuestion.delivered(CompanionPlanRequirements.apply(words, new CompanionReply("Ок", steps(type, items))).text());
    }

    /** A thing not known here beside another's «всё» or number takes no whole stock; a group word is said of each. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void anUnknownThingTakesNoOthersAll(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The words, the model's «item:count», whether he asks.
        String[][] cases = {
                {"дай щит и всё железо", "shield:0 iron_ingot:0", "ask"}, {"дай фонарь и всё железо", "lantern:0 iron_ingot:0", "ask"},
                {"дай 5 железа и фонарь", "iron_ingot:5 lantern:0", "ask"}, {"дай щит и всё железо", "shield:0", "ask"},
                {"дай щит и всё железо", "shield:1 iron_ingot:0", ""}, {"дай 5 железа и фонарь", "iron_ingot:5 lantern:1", ""},
                {"отдай всё железо и фонарь", "iron_ingot:0 lantern:0", ""}, {"отдай весь лут", "rotten_flesh:0 string:0", ""},
                {"отдай все инструменты", "iron_pickaxe:0 iron_axe:0", ""}, {"отдай весь песок и весь гравий", "sand:0 gravel:0", ""},
                {"отдай, пожалуйста, мне всё железо", "iron_ingot:0", ""}};
        for (String[] c : cases) {
            var steps = steps("give_items", c[1]);
            var plan = apply(c[0], steps);
            if (!plan.equals(c[2].isEmpty() ? steps : List.<PlannedAction>of())) wrong.add("«" + c[0] + "» " + c[1] + " -> " + plan);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    private static List<PlannedAction> steps(String type, String items) {
        return Arrays.stream(items.split(" ")).map(item -> step(type, "minecraft:" + item.split(":")[0], Integer.parseInt(item.split(":")[1]))).toList();
    }

    /** The model's answer with a zero, read by the codec, then held against the player's words. */
    private static CompanionReply zero(String words, String type, String item) {
        return CompanionPlanRequirements.apply(words, new CompanionReply("Ок", decode(type, item, EVERY)));
    }

    private static PlannedAction step(String type, String item, int count) { return new PlannedAction(type, 0, count, item); }

    private static List<PlannedAction> apply(String words, List<PlannedAction> steps) {
        return CompanionPlanRequirements.apply(words, new CompanionReply("Ок", steps)).actions();
    }

    private static List<PlannedAction> decode(String type, String item, int count) {
        try {
            return CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"" + type + "\",\"item\":\"" + item + "\",\"count\":" + count + "}]"));
        } catch (IllegalStateException refused) {
            return null;
        }
    }
}
