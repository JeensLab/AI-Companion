package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * «Всё» of one thing: a count of 0 on craft_item, give_items and take_items. A craft of all the bag allows is made a stack
 * a step and gathers nothing; a hand-over and a take move all of that thing and say the true number.
 * Every test with a bench or a chest has a batch of its own: the tests of one batch run side by side and within reach.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWholeStockTests {
    private static final int EVERY = PlannedAction.ALL_CARRIED;

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void zeroIsEverythingForCraftGiveAndTakeOnly(GameTestHelper h) {
        String[][] taken = {{"craft_item", "minecraft:oak_planks"}, {"give_items", "minecraft:iron_ingot"}, {"give_items", "food"},
                {"give_items", "logs"}, {"give_items", "all"}, {"take_items", "minecraft:iron_ingot"}, {"take_items", "logs"},
                {"take_items", "stone"}, {"take_items", "food"}, {"take_items", "all"}};
        for (String[] step : taken) {
            var plan = decode(step[0], step[1], EVERY);
            h.assertTrue(plan != null && plan.size() == 1 && plan.getFirst().count() == ("all".equals(step[1]) && "give_items".equals(step[0]) ? 1 : EVERY),
                    "Zero refused or changed: " + step[0] + " " + step[1] + " " + plan);
        }
        String[][] refused = {{"gather_wood", ""}, {"mine_ore", "minecraft:iron_ore"}, {"equip_item", "minecraft:iron_sword"}, {"take_items", ""},
                {"place_block", "minecraft:chest"}};
        for (String[] step : refused) h.assertTrue(decode(step[0], step[1], EVERY) == null, "Zero taken for " + step[0] + " " + step[1]);
        h.assertTrue(decode("craft_item", "minecraft:oak_planks", -1) == null, "A negative count was taken");
        // No number is one piece, as it was; food is all there is up to a stack.
        for (String type : List.of("craft_item", "give_items", "take_items"))
            h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"" + type + "\",\"item\":\"minecraft:oak_planks\"}]"))
                    .getFirst().count() == 1, type + " without a number is not one");
        h.assertTrue(OpenRouterClient.planTool().toString().contains("0 — всё"), "The schema does not say what zero is");
        h.succeed();
    }

    /** Only the player's «всё», said of this step, makes it everything: a craft must not eat things for a number that was not said. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyTheWordsMakeItEverything(GameTestHelper h) {
        expect(h, "из всех брёвен сделай доски", "craft_item", "minecraft:oak_planks", 1, EVERY);
        expect(h, "Переработай все брёвна в доски", "craft_item", "minecraft:oak_planks", 64, EVERY);
        expect(h, "сделай из всего дерева палки", "craft_item", "minecraft:stick", 4, EVERY);
        expect(h, "Олег, отдай всё железо", "give_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "отдай мне всю еду", "give_items", "food", 64, EVERY);
        expect(h, "железо отдай всё", "give_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "забери всё железо из сундука", "take_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "забери железо из сундука, всё, что есть", "take_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "принеси мне весь уголь", "give_items", "minecraft:coal", 1, EVERY);
        // A zero from the model with no such word is the ordinary count of a missing number.
        expect(h, "сделай доски", "craft_item", "minecraft:oak_planks", EVERY, 1);
        expect(h, "дай еды", "give_items", "food", EVERY, 64);
        // «Всё» that is not about this step.
        for (String words : List.of("всё, сделай мне кирку", "Олег, всё. Сделай мне кирку", "сделай кирку и всё", "сделай кирку, это всё",
                "всё равно сделай кирку", "сделай мне всё что нужно для кирки", "сделай мне всё, что надо для кирки", "сделай всё-таки кирку",
                "сделай кирку для всех", "весь день прошу: сделай кирку", "всё, теперь сделай кирку", "мы все ждём, сделай кирку", "сделай кирку, сделай всё сам"))
            expect(h, words, "craft_item", "minecraft:stone_pickaxe", 1, 1);
        expect(h, "отдай 5 железа, и всё", "give_items", "minecraft:iron_ingot", 5, 5);
        expect(h, "не отдавай всё железо", "give_items", "minecraft:iron_ingot", 1, 1);
        // The «всё» of the take is not the craft's beside it.
        var both = apply("забери всё из сундука и сделай кирку", List.of(step("take_items", "all", 1), step("craft_item", "minecraft:stone_pickaxe", 1)));
        h.assertTrue(both.get(1).count() == 1, "The take's «всё» made the craft everything: " + both);
        // Two such steps: which one «всё» is of is left to the model, and its zeros are kept.
        var two = apply("сделай все доски и все палки", List.of(step("craft_item", "minecraft:oak_planks", EVERY), step("craft_item", "minecraft:stick", EVERY)));
        h.assertTrue(two.stream().allMatch(action -> action.count() == EVERY), "The model's zeros were lost: " + two);
        var one = apply("сделай доски и все палки", List.of(step("craft_item", "minecraft:oak_planks", 4), step("craft_item", "minecraft:stick", 4)));
        h.assertTrue(one.stream().allMatch(action -> action.count() == 4), "One of two steps was chosen for him: " + one);
        h.succeed();
    }

    /** «Всё» of a purpose, of a part, of another verb: none of them is the amount; «сколько сможешь» is one. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aPurposeOrAPartIsNotEverything(GameTestHelper h) {
        String chest = "minecraft:chest", iron = "minecraft:iron_ingot", planks = "minecraft:oak_planks";
        for (String words : List.of("сделай сундук чтобы сложить все вещи", "сделай сундук под все вещи", "сделай сундук, чтобы все вещи убрать",
                "сделай сундук на все вещи", "сделай сундук и сложи туда все вещи")) {
            expect(h, words, "craft_item", chest, 1, 1);
            expect(h, words, "craft_item", chest, EVERY, 1);
        }
        for (String words : List.of("сделай кирку чтобы добыть все железо", "сделай кирку добыть все железо"))
            expect(h, words, "craft_item", "minecraft:stone_pickaxe", EVERY, 1);
        expect(h, "сделай печку переплавить все железо", "craft_item", "minecraft:furnace", 1, 1);
        expect(h, "дай кирку выкопать весь камень", "give_items", "minecraft:stone_pickaxe", 1, 1);
        expect(h, "возьми из сундука лопату выкопать весь песок", "take_items", "minecraft:iron_shovel", 1, 1);
        expect(h, "дай еды на весь путь", "give_items", "food", 64, 64);
        expect(h, "дай еды на весь путь", "give_items", "food", EVERY, 64);
        // The infinitive that is the order itself, and a noun that looks like one.
        expect(h, "можешь отдать все железо", "give_items", iron, 1, EVERY);
        expect(h, "отдай шерсть всю", "give_items", "minecraft:white_wool", 1, EVERY);
        expect(h, "сделай мне все доски", "craft_item", planks, 1, EVERY);
        // A part of it: the model's number stands.
        expect(h, "отдай все железо, но стак оставь себе", "give_items", iron, 32, 32);
        expect(h, "отдай все железо кроме стака", "give_items", iron, 10, 10);
        expect(h, "отдай почти все железо", "give_items", iron, 60, 60);
        expect(h, "забери все железо из сундука, стак оставь", "take_items", iron, 5, 5);
        // The model's zero is right without the word.
        expect(h, "сделай досок сколько сможешь", "craft_item", planks, EVERY, EVERY);
        expect(h, "сделай максимум досок", "craft_item", planks, EVERY, EVERY);
        expect(h, "отдай железо полностью", "give_items", iron, EVERY, EVERY);
        expect(h, "забери железо сколько влезет", "take_items", iron, EVERY, EVERY);
        expect(h, "да", "give_items", iron, EVERY, EVERY);
        // And wrong when the word is negated or of another step.
        expect(h, "не отдавай все железо", "give_items", iron, EVERY, 1);
        var other = apply("забери все из сундука и сделай кирку", List.of(step("take_items", "all", 1), step("craft_item", "minecraft:stone_pickaxe", EVERY)));
        h.assertTrue(other.get(1).count() == 1, "The take's «всё» made the craft's zero everything: " + other);
        // A craft and the hand-over of what it makes are one thing.
        var made = apply("сделай мне из всех брёвен доски", List.of(step("craft_item", planks, 1), step("give_items", planks, 1)));
        h.assertTrue(made.size() == 2 && made.stream().allMatch(action -> action.count() == EVERY), "Not all made and given: " + made);
        var zeros = apply("сделай все доски и отдай мне", List.of(step("craft_item", planks, EVERY), step("give_items", planks, EVERY)));
        h.assertTrue(zeros.stream().allMatch(action -> action.count() == EVERY), "The zeros were lost: " + zeros);
        h.succeed();
    }

    /** PR #471 review: the model's own zero must not turn an order with a number or a remainder into the whole stock. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theModelsZeroKeepsThePlayersLimit(GameTestHelper h) {
        String iron = "minecraft:iron_ingot", planks = "minecraft:oak_planks";
        List<String> wrong = new java.util.ArrayList<>();
        Object[][] counted = {
                {"отдай 5 железа", "give_items", iron, 5}, {"Отдай Пять железа", "give_items", iron, 5}, {"дай пару железа", "give_items", iron, 2},
                {"отдай стак железа", "give_items", iron, 64}, {"отдай двадцать железа", "give_items", iron, 20}, {"отдай все 5 железа", "give_items", iron, 5},
                {"отдай железо, 5 штук", "give_items", iron, 5}, {"отдай 5 железа, и всё", "give_items", iron, 5}, {"отдай 5 еды", "give_items", "food", 5},
                {"Забери 3 железа из сундука", "take_items", iron, 3}, {"Сделай 4 доски из всех брёвен", "craft_item", planks, 4},
                {"сделай 4 доски", "craft_item", planks, 4}, {"добудь 7 угля, а потом отдай всё железо", "give_items", iron, EVERY},
                {"отдай всё железо и добудь 7 угля", "give_items", iron, EVERY},
                {"отдай пятнадцать железа", "give_items", iron, 15}, {"отдай два стака железа", "give_items", iron, 128},
                {"отдай все стаки железа", "give_items", iron, EVERY}, {"отдай всё железо и сделай 2 кирки", "give_items", iron, EVERY},
                // The whole stock stays the whole stock.
                {"отдай всё железо", "give_items", iron, EVERY}, {"забери всё железо из сундука", "take_items", iron, EVERY},
                {"забери всё железо из 2 сундуков", "take_items", iron, EVERY}, {"из всех брёвен сделай доски", "craft_item", planks, EVERY},
                {"отдай железо и оставайся тут", "give_items", iron, EVERY}, {"отдай всё, что осталось, из железа", "give_items", iron, EVERY}};
        for (Object[] c : counted) {
            var reply = zero((String) c[0], (String) c[1], (String) c[2]);
            if (reply.actions().size() != 1 || reply.actions().getFirst().count() != (int) c[3]) wrong.add("«" + c[0] + "» -> " + reply.actions() + " " + reply.text());
        }
        String[][] unclear = {
                {"отдай всё железо, но стак оставь себе", "give_items", iron}, {"Сделай из всех брёвен доски, но оставь себе стак", "craft_item", planks},
                {"отдай все железо кроме стака", "give_items", iron}, {"отдай всё железо кроме 5", "give_items", iron},
                {"отдай почти всё железо", "give_items", iron}, {"отдай половину железа", "give_items", iron},
                {"отдай несколько железа", "give_items", iron}, {"отдай семьдесят железа", "give_items", iron},
                {"отдай всё железо, а 5 себе", "give_items", iron}, {"отдай всё железо. оставь себе пару", "give_items", iron},
                {"отдай всё железо, потом оставь себе стак", "give_items", iron}, {"отдай всё железо, чтобы у тебя остался стак", "give_items", iron},
                {"отдай железо на 3 кирки", "give_items", iron}, {"переработай все брёвна в доски, из 5 хватит", "craft_item", planks},
                {"забери всё железо из сундука, стак оставь", "take_items", iron},
                {"отдай железо, но не всё", "give_items", iron}, {"отдай всё железо без стака", "give_items", iron},
                {"отдай всё железо и себе возьми немного", "give_items", iron}, {"отдай всё железо, 5 мне оставь", "give_items", iron}, {"отдай всё железо кроме стака и поставь сундук", "give_items", iron}};
        for (String[] c : unclear) {
            var reply = zero(c[0], c[1], c[2]);
            if (!reply.actions().isEmpty() || !reply.text().contains("Сколько")) wrong.add("«" + c[0] + "» is not asked: " + reply.actions());
        }
        // Two things in one order: the number of one is never given to the other, and nothing turns into everything.
        for (String said : List.of("отдай 5 железа и всё золото", "отдай 5 железа, потом отдай всё золото", "отдай всё железо и 5 золота")) {
            var reply = CompanionPlanRequirements.apply(said, new CompanionReply("Ок",
                    List.of(step("give_items", iron, EVERY), step("give_items", "minecraft:gold_ingot", EVERY))));
            if (!reply.actions().isEmpty()) wrong.add("«" + said + "» -> " + reply.actions());
        }
        var two = apply("забери 3 железа из сундука и отдай мне", List.of(step("take_items", iron, EVERY), step("give_items", iron, EVERY)));
        if (!two.stream().allMatch(action -> action.count() == 3) || two.size() != 2) wrong.add("take and hand over: " + two);
        var made = apply("сделай 4 доски из всех брёвен и отдай мне", List.of(step("craft_item", planks, EVERY), step("give_items", planks, EVERY)));
        if (!made.stream().allMatch(action -> action.count() == 4) || made.size() != 2) wrong.add("craft and hand over: " + made);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** A number limits the order only when it is bound to it; a part is asked about only when he clearly keeps one. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyABoundNumberLimitsTheZero(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        // The counts of the steps the words leave of one «give all the iron» zero; none: he is asked.
        String[][] orders = {
                {"отдай всё железо, ничего не оставляй", "0"}, {"отдай всё железо, чтобы ничего не осталось", "0"},
                {"отдай всё оставшееся железо", "0"}, {"отдай всё железо, что я оставил в сундуке", "0"},
                {"оставь меня в покое и отдай всё железо", "0"}, {"отдай всё железо, а уголь оставь себе", "0"},
                {"отдай всё железо и иди на 5 блоков", "0"}, {"отдай всё железо из 2 сундуков за 3 минуты", "0"},
                {"отдай всё железо игроку Nurik 77", "0"}, {"отдай всё железо, у меня осталось 2 слитка", "0"},
                {"отдай всё железо, не больше 5", "5"}, {"отдай всё железо, максимум двадцать", "20"},
                {"отдай всё железо, 10 штук", "10"}, {"отдай всё железо, 5 нам хватит", "5"}, {"отдай всё железо, достаточно 5", "5"},
                {"отдай всё железо, 5 максимум", "5"}, {"отдай всё железо, 5 мне хватит", "5"}, {"отдай всё железо, 5", "5"}, {"отдай пару стаков железа", "128"},
                {"отдай 3000 железа", "640"},
                {"отдай всё железо кроме 5"}, {"отдай половину железа"}, {"отдай часть железа"}, {"отдай почти всё железо"},
                {"отдай всё железо, оставь себе немного"}, {"отдай всё железо, но придержи десяток"},
                {"отдай всё железо за вычетом 5"}, {"дай мне 5 железа, всё остальное себе"},
                {"отдай немного железа"}, {"дай горсть железа"}, {"отдай треть железа"}, {"отдай четверть железа"},
                {"отдай всё железо, но стак не отдавай"}, {"отдай всё железо, стак сохрани"}, {"отдай всё железо, 5 слитков не трогай"},
                {"отдай всё железо, стак пусть у тебя будет"}, {"отдай всё железо, хватит десяти"}, {"отдай всё железо, не больше чем 5", "5"},
                {"отдай 50% железа"}, {"отдай 0,5 стака железа"}, {"отдай 0 железа"}, {"отдай ноль железа"}, {"отдай нуль железа"}};
        for (String[] order : orders) {
            var reply = zero(order[0], "give_items", "minecraft:iron_ingot");
            String counts = reply.actions().stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(order.length > 1 ? order[1] : "")) wrong.add("«" + order[0] + "» -> " + reply.actions());
            // His question is not the model's words: an order answered by it is not refused.
            if (order.length == 1 && OpenRouterClient.wordsRefused(order[0], true, reply)) wrong.add("«" + order[0] + "»: the question is lost");
        }
        // More than one step carries goes in several, as a number of the model does.
        Object[][] split = {{"сделай из всех брёвен доски и убей 2 зомби", "craft_item", "minecraft:oak_planks", "0"},
                {"сделай из всех брёвен доски за 5 минут", "craft_item", "minecraft:oak_planks", "0"},
                {"сделай ноль досок из всех брёвен", "craft_item", "minecraft:oak_planks", ""},
                {"сделай из всех досок палки, мне нужно 20", "craft_item", "minecraft:stick", "20"},
                {"из всех брёвен сделай 4 доски", "craft_item", "minecraft:oak_planks", "4"},
                {"сделай из всех брёвен доски, 5 брёвен не трогай", "craft_item", "minecraft:oak_planks", ""},
                {"сделай 128 досок", "craft_item", "minecraft:oak_planks", "64 64"},
                {"забери 200 железа из сундука", "take_items", "minecraft:iron_ingot", "64 64 64 8"}};
        for (Object[] c : split) {
            var steps = zero((String) c[0], (String) c[1], (String) c[2]).actions();
            String counts = steps.stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[3])) wrong.add("«" + c[0] + "» -> " + steps);
        }
        // A zero beside another step with its own number: each keeps its own.
        Object[][] pairs = {
                {"отдай всё золото и 5 железа", "give_items", "minecraft:gold_ingot", 0, "give_items", "minecraft:iron_ingot", 5},
                {"сделай из всех брёвен доски и 4 палки", "craft_item", "minecraft:oak_planks", 0, "craft_item", "minecraft:stick", 4},
                {"забери всё железо и стак угля из сундука", "take_items", "minecraft:iron_ingot", 0, "take_items", "minecraft:coal", 64},
                {"дай всё железо и одну кирку", "give_items", "minecraft:iron_ingot", 0, "give_items", "minecraft:iron_pickaxe", 1}};
        for (Object[] c : pairs) {
            var steps = List.of(step((String) c[1], (String) c[2], (int) c[3]), step((String) c[4], (String) c[5], (int) c[6]));
            var plan = apply((String) c[0], steps);
            if (!plan.equals(steps)) wrong.add("«" + c[0] + "» -> " + plan);
        }
        // A zero after another step: its own words decide it, not the number the model gave the other one.
        Object[][] zeros = {
                {"забери 5 угля из сундука и отдай мне 5 железа", "take_items", "minecraft:coal", 5, "give_items", "minecraft:iron_ingot", "5 5"},
                {"сделай кирку и отдай одно железо", "craft_item", "minecraft:iron_pickaxe", 1, "give_items", "minecraft:iron_ingot", "1 1"},
                {"дай 3 кирки и 3 железа", "give_items", "minecraft:iron_pickaxe", 3, "give_items", "minecraft:iron_ingot", "3 3"},
                {"забери всё железо из сундука, 5 дай мне", "take_items", "minecraft:iron_ingot", 0, "give_items", "minecraft:iron_ingot", "0 5"},
                {"дай кирку и одно железо", "give_items", "minecraft:iron_pickaxe", 1, "give_items", "minecraft:iron_ingot", ""}};
        for (Object[] c : zeros) {
            var plan = apply((String) c[0], List.of(step((String) c[1], (String) c[2], (int) c[3]), step((String) c[4], (String) c[5], EVERY)));
            String counts = plan.stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[6])) wrong.add("«" + c[0] + "» -> " + plan);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The model's answer with a zero, read by the codec, then held against the player's words. */
    private static CompanionReply zero(String words, String type, String item) {
        return CompanionPlanRequirements.apply(words, new CompanionReply("Ок", decode(type, item, EVERY)));
    }

    /** «Из всех досок палки»: when the planks run out the logs stay logs. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_sticks_planks")
    public static void theLogsAreNotEatenWhenThePlanksRunOut(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 10));
        companion.setItem(1, new ItemStack(Items.OAK_LOG, 64));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:stick", EVERY)), "sticks-planks");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.STICK) == 20 && count(companion, Items.OAK_LOG) == 64 && count(companion, Items.OAK_PLANKS) == 0,
                    "Not the planks alone: " + companion.getStoredItemsSummary() + " / " + run.join().report());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_sticks_logs")
    public static void logsAloneStillBecomeSticks(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 4));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:stick", EVERY)), "sticks-logs");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.STICK) == 32 && count(companion, Items.OAK_LOG) == 0,
                    "Not 32 sticks of 4 logs: " + companion.getStoredItemsSummary() + " / " + run.join().report());
        });
    }

    /** «Стоп» between two stacks: what is made stays, nothing more is made, nothing is lost. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_cancel")
    public static void stopEndsTheCraftBetweenStacks(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        for (int slot = 0; slot < 3; slot++) companion.setItem(slot, new ItemStack(Items.OAK_LOG, 64));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:oak_planks", EVERY).success(), "Not accepted");
        int[] stopped = {0};
        long[] at = {0};
        h.succeedWhen(() -> {
            if (stopped[0] == 0) {
                h.assertTrue(count(companion, Items.OAK_PLANKS) >= 64, "No stack yet");
                CompanionEvents.executeAction(owner, "stop", "", 1);
                stopped[0] = count(companion, Items.OAK_PLANKS);
                at[0] = h.getTick();
            }
            h.assertTrue(h.getTick() - at[0] >= 40, "Waiting after the stop");
            h.assertTrue(stopped[0] < 640 && count(companion, Items.OAK_PLANKS) == stopped[0]
                    && count(companion, Items.OAK_LOG) * 4 + stopped[0] == 768, "Went on after the stop: " + companion.getStoredItemsSummary());
        });
    }

    /** One free cell: a stack is made, and the full bag is said. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_craft_full")
    public static void aFullBagEndsTheCraft(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 64));
        for (int slot = 1; slot < companion.getContainerSize() - 1; slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:oak_planks", EVERY)), "craft-full");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 64 && count(companion, Items.OAK_LOG) == 48
                    && report.contains("Скрафтил всего 64") && report.contains("нет места"), "Not one stack and why: " + companion.getStoredItemsSummary() + " / " + report);
        });
    }

    /** A craft and the hand-over of it, both «всё»: all that was made reaches the player. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_craft_give")
    public static void everythingMadeIsHandedOver(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 20));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:oak_planks", EVERY), step("give_items", "minecraft:oak_planks", EVERY)), "craft-give");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 0 && received(h, companion, Items.OAK_PLANKS) == 80,
                    "Not 80 planks at the player: " + received(h, companion, Items.OAK_PLANKS) + " / " + run.join().report());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "wholestock_take_two")
    public static void everyIngotIsTakenFromBothChests(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        BlockPos first = new BlockPos(10, 1, 8), second = new BlockPos(10, 1, 11);
        h.setBlock(first, Blocks.CHEST);
        h.setBlock(second, Blocks.CHEST);
        ((Container) h.getBlockEntity(first)).setItem(0, new ItemStack(Items.IRON_INGOT, 12));
        ((Container) h.getBlockEntity(second)).setItem(0, new ItemStack(Items.IRON_INGOT, 30));
        var run = run(h, companion, List.of(step("take_items", "minecraft:iron_ingot", EVERY)), "take-two");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 42 && run.join().report().contains("Забрал 42"),
                    "Not both chests: " + companion.getStoredItemsSummary() + " / " + run.join().report());
        });
    }

    /** The hand changed on the way for another pickaxe: the very one he held is his again before the throw, not its namesake. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_hand")
    public static void theSameToolComesBackToHand(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos stand = h.absolutePos(new BlockPos(1, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        ItemStack held = new ItemStack(Items.IRON_PICKAXE), spare = new ItemStack(Items.IRON_PICKAXE);
        held.setDamageValue(5);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        companion.setItem(1, spare.copy());
        companion.setItemSlot(EquipmentSlot.MAINHAND, held.copy());
        var run = run(h, companion, List.of(step("give_items", "minecraft:iron_ingot", EVERY)), "same-hand");
        h.runAtTickTime(8, () -> {
            h.assertTrue(!run.isDone(), "Given before the hand could change");
            companion.setItem(1, held.copy());
            companion.setItemSlot(EquipmentSlot.MAINHAND, spare.copy());
        });
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(companion.getMainHandItem().getDamageValue() == 5 && companion.getMainHandItem().is(Items.IRON_PICKAXE),
                    "Another pickaxe stayed in the hand: " + companion.getMainHandItem().getDamageValue() + " / " + run.join().report());
        });
    }

    /** «Из всех брёвен сделай доски»: every log of the bag, the model's one piece notwithstanding, and not one new log. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_planks")
    public static void everyLogInTheBagBecomesPlanks(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 20));
        BlockPos tree = new BlockPos(12, 1, 8);
        h.setBlock(tree, Blocks.OAK_LOG);
        var steps = apply("из всех брёвен сделай доски", List.of(step("craft_item", "minecraft:oak_planks", 1)));
        var run = run(h, companion, steps, "planks");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 80 && count(companion, Items.OAK_LOG) == 0,
                    "Not 80 planks of 20 logs: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertBlockPresent(Blocks.OAK_LOG, tree);
            String said = CompanionDialogue.summarize(steps, report);
            h.assertTrue(report.contains("Скрафтил всего 80") && said.contains("80"), "The number is not said: " + said + " / " + report);
        });
    }

    /** PR #471 check: one step is one wood; the logs left are counted where he hears it. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_one_wood")
    public static void theLogsOfAnotherWoodAreNamed(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 10));
        companion.setItem(1, new ItemStack(Items.BIRCH_LOG, 10));
        var steps = apply("из всех брёвен сделай доски", List.of(step("craft_item", "minecraft:oak_planks", 1)));
        var run = run(h, companion, steps, "one-wood");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report(), said = CompanionDialogue.summarize(steps, report);
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 40 && count(companion, Items.BIRCH_LOG) == 10,
                    "Not the oak alone: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(said.contains("других пород не трогал: 10"), "The logs left are not said: " + said + " / " + report);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_each_wood")
    public static void aStepForEachWoodMakesPlanksOfBoth(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 10));
        companion.setItem(1, new ItemStack(Items.BIRCH_LOG, 10));
        var steps = apply("из всех брёвен сделай доски", List.of(step("craft_item", "minecraft:oak_planks", EVERY),
                step("craft_item", "minecraft:birch_planks", EVERY)));
        var run = run(h, companion, steps, "each-wood");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 40 && count(companion, Items.BIRCH_PLANKS) == 40,
                    "Not both woods: " + companion.getStoredItemsSummary() + " / " + run.join().report());
            String said = CompanionDialogue.summarize(steps, run.join().report()), capped = CompanionDialogue.summarize(steps,
                    "Скрафтил всего 640 «A». За раз больше 640 не делаю. В сумке: B.\nСкрафтил всего 40 «C» — из сумки больше не выходит.");
            h.assertTrue(said.contains("40 «Oak Planks», 40 «Birch Planks»") && !said.contains("не трогал"), "Not both woods said: " + said);
            h.assertTrue(capped.contains("За раз больше 640 не делаю. Скрафтил всего 40 «C»"), "The first limit is lost: " + capped);
        });
    }

    /**
     * Ten stacks are the most, and they are not planned in one tick: at most a stack appears in a tick, a few ticks apart.
     * The worst tick of the craft is written to the log.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "wholestock_pace")
    public static void theStacksAreMadeOneAtATime(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        for (int slot = 0; slot < 3; slot++) companion.setItem(slot, new ItemStack(Items.OAK_LOG, 64));
        companion.setItem(3, new ItemStack(Items.OAK_LOG, 8));
        var pace = new Pace(h, companion, Items.OAK_PLANKS, "planks to the cap");
        var run = run(h, companion, List.of(step("craft_item", "minecraft:oak_planks", EVERY)), "pace");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 640 && count(companion, Items.OAK_LOG) == 40,
                    "Not ten stacks of 160 logs: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(report.contains("Скрафтил всего 640") && report.contains("640 не делаю"), "The limit is not said: " + report);
            pace.check(10);
        });
    }

    /** 400 planks are 50 chests: the stack of 64 does not come out, and smaller ones are tried a tick each, down to the last chest. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "wholestock_chests")
    public static void whatAStackCannotMakeIsMadeInSmallerOnes(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 64));
        companion.setItem(1, new ItemStack(Items.OAK_LOG, 36));
        var pace = new Pace(h, companion, Items.CHEST, "chests of 100 logs");
        var run = run(h, companion, List.of(step("craft_item", "minecraft:chest", EVERY)), "chests");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.CHEST) == 50 && count(companion, Items.OAK_LOG) == 0 && count(companion, Items.OAK_PLANKS) == 0,
                    "Not 50 chests of 100 logs: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(report.contains("Скрафтил всего 50"), "The number is not said: " + report);
            pace.check(3);
        });
    }

    /** Nothing to make it of is an ordinary refusal: not the shortage the runner answers by going to gather. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_nothing")
    public static void nothingToCraftIsAnOrdinaryRefusal(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        BlockPos tree = new BlockPos(12, 1, 8);
        h.setBlock(tree, Blocks.OAK_LOG);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        var order = CompanionEvents.executeAction(owner, "craft_item", "minecraft:oak_planks", EVERY);
        h.assertTrue(order.success(), "Not accepted as work: " + order.message());
        long work = companion.activeWorkId();
        h.succeedWhen(() -> {
            var result = companion.workResult(work);
            h.assertTrue(result != null, "Still working: " + companion.getLastTaskResult());
            h.assertTrue(!result.success() && result.status() == CompanionActionResult.Status.FAILED, "Not a plain refusal: " + result.status() + " " + result.message());
            h.assertBlockPresent(Blocks.OAK_LOG, tree);
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 0 && count(companion, Items.OAK_LOG) == 0, "Something appeared: " + companion.getStoredItemsSummary());
        });
    }

    /** «Всё» of an iron tool is made of the ingots carried: no ore is dug for it, unlike «сделай меч». */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_iron_none")
    public static void everySwordIsNoReasonToMine(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        BlockPos ore = new BlockPos(12, 1, 8);
        h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(1, new ItemStack(Items.STICK, 4));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:iron_sword", EVERY)), "no-iron");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(run.join().report().contains("План остановлен"), "Not refused: " + run.join().report());
            h.assertBlockPresent(Blocks.IRON_ORE, ore);
            h.assertTrue(count(companion, Items.IRON_SWORD) == 0 && count(companion, Items.STICK) == 4, "Something was made: " + companion.getStoredItemsSummary());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_iron_swords")
    public static void everyIngotCarriedBecomesSwords(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        companion.setItem(1, new ItemStack(Items.STICK, 4));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:iron_sword", EVERY)), "swords");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_SWORD) == 2 && companion.getMainHandItem().isEmpty() && count(companion, Items.IRON_INGOT) == 1,
                    "Not two swords of five ingots: " + companion.getStoredItemsSummary() + " / " + run.join().report());
        });
    }

    /** «Отдай всё железо»: every ingot of the bag, nothing else. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_give")
    public static void everyIngotIsHandedOver(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 10));
        companion.setItem(2, new ItemStack(Items.IRON_INGOT, 30));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var steps = apply("отдай всё железо", List.of(step("give_items", "minecraft:iron_ingot", 1)));
        var run = run(h, companion, steps, "give-iron");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 0 && count(companion, Items.OAK_PLANKS) == 10
                    && companion.getMainHandItem().is(Items.STONE_SWORD), "Not the iron alone: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(received(h, companion, Items.IRON_INGOT) == 94, "Not 94 at the player: " + received(h, companion, Items.IRON_INGOT));
            h.assertTrue(CompanionDialogue.summarize(steps, report).contains("94"), "The number is not said: " + CompanionDialogue.summarize(steps, report));
        });
    }

    /** «Отдай все кирки»: the bag's pickaxes; the one he works with stays in his hand while the bag had one to give. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "wholestock_tools")
    public static void theWorkingToolInHandStays(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var first = run(h, companion, List.of(step("give_items", "minecraft:iron_pickaxe", EVERY)), "give-picks");
        var second = new java.util.ArrayList<CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.succeedWhen(() -> {
            h.assertTrue(first.isDone(), "The plan still runs: " + companion.getLastTaskResult());
            if (second.isEmpty()) {
                h.assertTrue(count(companion, Items.IRON_PICKAXE) == 0 && companion.getMainHandItem().is(Items.IRON_PICKAXE),
                        "The hand's pickaxe was given, or the bag's kept: " + companion.getStoredItemsSummary() + " / " + first.join().report());
                h.assertTrue(first.join().report().contains("В руке оставил себе одну"), "The one kept is not said: " + first.join().report());
                // With none left in the bag the order is of the one in hand, as «отдай кирку» is.
                second.add(run(h, companion, List.of(step("give_items", "minecraft:iron_pickaxe", EVERY)), "give-last-pick"));
            }
            h.assertTrue(second.getFirst().isDone(), "The second plan still runs");
            h.assertTrue(companion.getMainHandItem().isEmpty() && received(h, companion, Items.IRON_PICKAXE) == 3,
                    "Not the last pickaxe too: " + second.getFirst().join().report());
        });
    }

    /** «Забери всё железо из сундука»: every stack of it, the rest stays, the number is said. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_take")
    public static void everyIngotIsTakenFromTheChest(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(10, 1, 8), Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(new BlockPos(10, 1, 8));
        for (int slot = 0; slot < 3; slot++) chest.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
        chest.setItem(3, new ItemStack(Items.IRON_INGOT, 8));
        chest.setItem(4, new ItemStack(Items.GOLD_INGOT, 10));
        var steps = apply("забери всё железо из сундука", List.of(step("take_items", "minecraft:iron_ingot", 1)));
        var run = run(h, companion, steps, "take-iron");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 200 && count(companion, Items.GOLD_INGOT) == 0 && chest.getItem(4).getCount() == 10,
                    "Not all the iron alone: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(!report.contains("План остановлен") && CompanionDialogue.summarize(steps, report).contains("200"),
                    "The number is not said: " + CompanionDialogue.summarize(steps, report) + " / " + report);
        });
    }

    /** One free cell for 200 ingots in a double chest: a stack is taken, and what stayed is said once, not once a half. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_take_full")
    public static void whatDidNotFitIsSaid(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        BlockPos left = new BlockPos(10, 1, 8), right = left.east();
        var state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        h.setBlock(left, state.setValue(ChestBlock.TYPE, ChestType.LEFT));
        h.setBlock(right, state.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        Container chest = (Container) h.getBlockEntity(left);
        for (int slot = 0; slot < 3; slot++) chest.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
        chest.setItem(3, new ItemStack(Items.IRON_INGOT, 8));
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        var steps = List.of(step("take_items", "minecraft:iron_ingot", EVERY));
        var run = run(h, companion, steps, "take-full");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 64, "Not the stack that fits: " + companion.getStoredItemsSummary() + " / " + report);
            String said = CompanionDialogue.summarize(steps, report);
            h.assertTrue(!report.contains("План остановлен") && said.contains("Забрал 64") && said.contains("136") && !said.contains("272"),
                    "What stayed is not said: " + said + " / " + report);
        });
    }

    /** «Всё» is not all there is while a chest with more of it stays shut: it is named with its reason. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_take_shut")
    public static void theShutChestIsSaid(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        BlockPos open = new BlockPos(10, 1, 8), shut = new BlockPos(10, 1, 11);
        h.setBlock(open, Blocks.CHEST);
        h.setBlock(shut, Blocks.CHEST);
        h.setBlock(shut.above(), Blocks.STONE);
        ((Container) h.getBlockEntity(open)).setItem(0, new ItemStack(Items.IRON_INGOT, 12));
        ((Container) h.getBlockEntity(shut)).setItem(0, new ItemStack(Items.IRON_INGOT, 30));
        var run = run(h, companion, List.of(step("take_items", "minecraft:iron_ingot", EVERY)), "take-shut");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 12 && report.contains("Забрал 12") && report.contains("сверху блок"),
                    "The shut chest is not said: " + companion.getStoredItemsSummary() + " / " + report);
        });
    }

    /** At most a stack of the product appears in one tick, a few ticks apart; the worst server tick of the craft goes to the log. */
    private static final class Pace {
        private final String what;
        private final GameTestHelper h;
        private int have, rises;
        private long lastRise = -100, closest = Long.MAX_VALUE, worstNanos;
        private int most;

        Pace(GameTestHelper h, CompanionEntity companion, Item product, String what) {
            this.h = h;
            this.what = what;
            var server = h.getLevel().getServer();
            h.onEachTick(() -> {
                int now = count(companion, product);
                // The tick just ended, and only while the craft goes on.
                if (companion.isGatheringTask()) worstNanos = Math.max(worstNanos, server.getTickTimesNanos()[Math.floorMod(server.getTickCount() - 1, 100)]);
                if (now > have) {
                    most = Math.max(most, now - have);
                    if (rises > 0) closest = Math.min(closest, h.getTick() - lastRise);
                    rises++;
                    lastRise = h.getTick();
                    have = now;
                }
            });
        }

        void check(int stacks) {
            com.mojang.logging.LogUtils.getLogger().info("Whole stock craft, {}: worst tick {} ms, {} stacks, closest {} ticks",
                    what, worstNanos / 1_000_000.0, rises, closest);
            h.assertTrue(most <= 64 && rises >= stacks && closest >= 4, "Not a stack at a time: most " + most + ", " + rises + " rises, closest " + closest);
        }
    }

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

    private static PlannedAction step(String type, String item, int count) { return new PlannedAction(type, 0, count, item); }

    private static List<PlannedAction> apply(String words, List<PlannedAction> steps) {
        return CompanionPlanRequirements.apply(words, new CompanionReply("Ок", steps)).actions();
    }

    /** The plan of one step after the words: its count. A «give it to me» step a rule added is not looked at. */
    private static void expect(GameTestHelper h, String words, String type, String item, int fromModel, int expected) {
        var plan = apply(words, List.of(step(type, item, fromModel)));
        var found = plan.stream().filter(action -> action.type().equals(type) && action.item().equals(item)).findFirst();
        h.assertTrue(found.isPresent() && found.get().count() == expected, "«" + words + "»: " + fromModel + " became " + plan + ", not " + expected);
    }

    private static List<PlannedAction> decode(String type, String item, int count) {
        try {
            return CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"" + type + "\",\"item\":\"" + item + "\",\"count\":" + count + "}]"));
        } catch (IllegalStateException refused) {
            return null;
        }
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity companion, List<PlannedAction> steps, String trace) {
        return CompanionPlanRunner.run(steps, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-wholestock-" + trace, () -> false));
    }

    /** What reached the player: in his inventory or lying by him as a gift. */
    private static int received(GameTestHelper h, CompanionEntity companion, Item item) {
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        return owner.getInventory().countItem(item) + h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(8),
                e -> e.getItem().is(item) && e.getPersistentData().getBoolean("aicompanion:gift")).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static int count(CompanionEntity companion, Item item) {
        int total = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) total += companion.getItem(slot).getCount();
        return total;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setFollowing(false);
        return companion;
    }
}
