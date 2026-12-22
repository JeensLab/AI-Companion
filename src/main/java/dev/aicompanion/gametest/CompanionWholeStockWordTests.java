package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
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
                {"отдай 5 железа и золота", 5, 0, "5 0"}, {"отдай всё золото и железо, но не больше 5", 0, 0, ""},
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
                {"дай 5 угля, железо и всё золото", "coal:5 iron_ingot:0 gold_ingot:0"}, {"отдай 5 железа и золото", "iron_ingot:5 gold_ingot:0"}, {"дай 5 угля, всё золото и меч", "coal:5 gold_ingot:0 iron_sword:1"},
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
                {"отдай 5 железной руды и всё железо", "iron_ore:0 iron_ingot:5"}};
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
                {"отдай 5 огненных стержней и весь порох", "blaze_rod:5 gunpowder:0", ""},
                {"отдай 0 стрел и весь порох", "arrow:0 gunpowder:0", ""},
                {"отдай золото и всё железо", "gold_ingot:0", ""}, {"отдай всё железо", "netherite_scrap:0", ""},
                {"отдай 5 перьев и всю шерсть", "feather:0", ""}, {"отдай 5 стрел и весь порох", "arrow:0", "5"},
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
