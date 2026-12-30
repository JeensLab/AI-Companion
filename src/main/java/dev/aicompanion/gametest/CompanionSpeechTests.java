package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionNumbers;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Game log 22.10 (build f21ae3e): «добудь пять руды», «добудь 20», «сколько сможешь», «бесконечно» — always one block and
 * «готово»; «+1 «Рудное железо»» after every order; a minute of «minecraft:furnace на 21, 70, -129 …» read aloud.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSpeechTests {
    private static final PlannedAction ONE_IRON = new PlannedAction("mine_ore", 0, 1, "minecraft:iron_ore");

    @GameTest(template = "empty")
    public static void modelVoiceUsesThreeShortSentences(GameTestHelper h) {
        String shortReply = "Держись у стены. Я прикрою!";
        h.assertTrue(CompanionDialogue.spokenModelReply(shortReply).equals(shortReply), "Changed a short reply");
        String spoken = "Разбей кристаллы. Держись подальше от дыхания. Стреляй из лука.";
        String detail = spoken + " Когда дракон сядет, подойди сбоку.";
        var message = new com.google.gson.JsonObject();
        message.addProperty("content", detail);
        var reply = CompanionPlanCodec.decode(message);
        h.assertTrue(CompanionDialogue.spokenModelReply(reply.text()).equals(spoken), "Voiced the entire reply");
        h.assertTrue(reply.text().equals(detail), "Lost advice from chat");
        String lower = "ты сбивай кристаллы. я прикрою. береги стрелы.";
        h.assertTrue(CompanionDialogue.spokenModelReply(lower + " потом пойдём к порталу.").equals(lower), "Lowercase bypassed the cap");
        String list = "1. Сбивай кристаллы.\n2. Я прикрою.\n3. Отбеги в сторону.";
        h.assertTrue(CompanionDialogue.spokenModelReply(list + "\n4. Возьми меч.").equals(list), "Counted list numbers as sentences");
        String lines = "Возьми лук\nРазбей кристаллы\nЯ прикрою";
        h.assertTrue(CompanionDialogue.spokenModelReply(lines + "\nСмотри вверх").equals(lines), "Read a fourth line");
        String longSentence = "Прежде чем прыгать, " + "смотри под ноги ".repeat(24) + "и бери блоки.";
        String excerpt = CompanionDialogue.spokenModelReply(longSentence);
        h.assertTrue(excerpt.length() <= 240 && excerpt.endsWith("…")
                && longSentence.startsWith(excerpt.substring(0, excerpt.length() - 1) + " "), "Cut a single long sentence mid-word");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dragonBattleAdviceInChatStaysShortUnlessAskedForDetail(GameTestHelper h) {
        String roles = "Ты разбей кристаллы. Я прикрою. Берегись дыхания.";
        String full = roles + " А потом дракон сядет на портал. Бей сбоку.";
        for (String question : List.of("Как будем драться с драконом, кто что делает?", "Олег, какой план боя с драконом?",
                "Как победить дракона Края?"))
            h.assertTrue(CompanionDialogue.chatModelReply(question, full, line -> 1).equals(roles), "Long combat answer: " + question);
        for (String question : List.of("Расскажи подробно, как победить дракона", "Как строить дом?",
                "Как получить яйцо дракона?", "Расскажи историю про бой с драконом"))
            h.assertTrue(CompanionDialogue.chatModelReply(question, full, line -> 5).equals(full), "Lost requested details: " + question);
        String prompt = "Как будем биться с драконом?";
        String narrow = CompanionDialogue.chatModelReply(prompt, full, line -> (line.length() + 9) / 10);
        h.assertTrue(narrow.equals("Ты разбей кристаллы."), "Wrapped past three rows: " + narrow);
        String longLine = "Сначала сбей кристаллы на башнях, пока я отвлекаю дракона";
        String cut = CompanionDialogue.chatModelReply(prompt, longLine, line -> (line.length() + 9) / 10);
        h.assertTrue(cut.equals("Сначала сбей кристаллы на…"), "Cut through a word: " + cut);
        String steps = "1. Сбей кристаллы.\n2. Бей сбоку.\n3. Отойди от дыхания.";
        String numbered = CompanionDialogue.chatModelReply(prompt, steps + "\n4. Держись рядом.", line -> (int) line.lines().count());
        h.assertTrue(numbered.equals(steps), "Lost a step or kept its number alone: " + numbered);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void spokenAmountsAreWhatHeDigs(GameTestHelper h) {
        h.assertTrue(CompanionNumbers.parse("добудь пять руды").count() == 5, "«пять»");
        h.assertTrue(CompanionNumbers.parse("Хорошо. Теперь дабудь 20 камня.").count() == 20, "«20»");
        h.assertTrue(CompanionNumbers.parse("накопай двадцать пять угля").count() == 25, "«двадцать пять»");
        h.assertTrue(CompanionNumbers.parse("добудь столько железной руды, сколько сможешь").count() == CompanionNumbers.AS_MANY, "«сколько сможешь»");
        h.assertTrue(CompanionNumbers.parse("Братан, добывай нам железа бесконечно").count() == CompanionNumbers.AS_MANY, "«бесконечно»");
        h.assertTrue(CompanionNumbers.parse("Добудь нам больше железа").count() == CompanionNumbers.MORE, "«больше»");
        h.assertTrue(CompanionNumbers.parse("добудь 5 железа и 3 угля").count() == CompanionNumbers.UNCLEAR, "two numbers");

        h.assertTrue(counts("А дабудька пять руды", ONE_IRON).equals(List.of(5)), "five: " + counts("А дабудька пять руды", ONE_IRON));
        h.assertTrue(counts("дабудь 20 железа", ONE_IRON).equals(List.of(16, 4)), "twenty: " + counts("дабудь 20 железа", ONE_IRON));
        h.assertTrue(counts("Хорошо, добудь этой киркой столько железной руды, сколько сможешь", ONE_IRON).equals(List.of(16)), "as many");
        h.assertTrue(counts("Добудь нам больше железа и пойди его переплавь в печке", ONE_IRON).equals(List.of(8)), "more");
        h.assertTrue(counts("добудь железо", ONE_IRON).equals(List.of(4)), "no number for ore is four");
        h.assertTrue(counts("добудь одну железную руду", ONE_IRON).equals(List.of(1)), "one is one");
        var craft = new CompanionReply("", List.of(new PlannedAction("mine_ore", 0, 6, "minecraft:iron_ore"), new PlannedAction("craft_item", 0, 2, "minecraft:iron_pickaxe")));
        h.assertTrue(CompanionPlanRequirements.apply("сделай 2 железных кирки", craft).actions().equals(craft.actions()), "Craft count went to the ore");

        var smelt = CompanionPlanRequirements.apply("Добудь нам больше железа и пойди его переплавь в печке", new CompanionReply("", List.of(ONE_IRON))).actions();
        h.assertTrue(smelt.size() == 2 && smelt.get(1).type().equals("smelt_items") && smelt.get(1).item().equals("minecraft:raw_iron")
                && smelt.get(1).count() == PlannedAction.ALL_CARRIED, "Smelting lost from «добудь и переплавь»: " + smelt);

        var noCount = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\"}]"));
        h.assertTrue(noCount.getFirst().count() == 4, "Model step without count: " + noCount);

        h.assertTrue(CompanionWorkCommands.parse("Олег, дабудь-ка двадцать камня", "Олег").count() == 20, "local stone in words");
        h.assertTrue(CompanionWorkCommands.parse("добудь пять железа", "Олег").count() == 5, "local ore in words");
        h.assertTrue(CompanionWorkCommands.parse("добудь железа сколько сможешь", "Олег").count() == 16, "local ore as many");
        h.assertTrue(CompanionWorkCommands.parse("переплавь всё железо", "Олег").count() == PlannedAction.ALL_CARRIED, "local smelt all");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void zeroIsNotTheDefaultGatherAmount(GameTestHelper h) {
        for (String phrase : List.of("Олег, добудь 0 камня", "добудь 0 камней", "добудь 0 песка", "накопай 0 красного песка",
                "выкопай 0 гравия", "добудь 0 кремня", "собери 0 листвы", "наруби 0 брёвен", "добудь 0 железа",
                "добудь 0 алмазов рядом", "сруби ноль деревьев", "накопай нуль камня", "добудь 0 стаков камня")) {
            String command = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(command == null, "A zero became an order: " + phrase + " -> " + command);
        }
        h.assertTrue("companion work gather_stone 8 resources".equals(CompanionLocalCommands.route("добудь   камня", "Олег")),
                "A missing count lost its default");
        h.assertTrue("companion work gather_stone 3 resources".equals(CompanionLocalCommands.route("добудь 3 камня", "Олег")),
                "A positive count was lost");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void resultsAreSaidLikeAPersonNotAMachine(GameTestHelper h) {
        var five = List.of(new PlannedAction("mine_ore", 0, 5, "minecraft:iron_ore"));
        String done = CompanionDialogue.summarize(five, "Добыл 5 блоков «железная руда»: в сумке прибавилось 5 «Рудное железо». В сумке: 3 Палка.");
        h.assertTrue(done.contains("накопал железа") && done.contains("5 блоков") && !done.contains("+") && !done.contains("Рудное"), done);
        String partial = CompanionDialogue.summarize(five, "План остановлен: Добыл 1 из 5 блоков «железная руда»: в сумке прибавилось 1 «Рудное железо». "
                + "Больше доступной руды «железная руда» рядом нет. В сумке: 3 Палка.");
        h.assertTrue(partial.startsWith("Накопал только 1 из 5") && !partial.contains("Готово") && !partial.contains("«"), partial);

        String house = "План остановлен: Нужно подойти к известному верстаку. Известные места: minecraft:furnace на 21, 70, -129 в minecraft:overworld (поставил) "
                + "(проверено); minecraft:crafting_table на 23, 70, -130 в minecraft:overworld (поставил) (проверено)";
        String said = CompanionDialogue.summarize(List.of(new PlannedAction("build_house", 0, 1)), house);
        h.assertTrue(!said.contains("minecraft:") && !said.matches("(?s).*-?\\d+, -?\\d+.*") && said.length() <= 200, "Technical text spoken: " + said);

        var model = new com.google.gson.JsonObject();
        model.addProperty("content", "Верстак рядом: minecraft:crafting_table.");
        String reply = CompanionPlanCodec.decode(model).text();
        h.assertTrue(!reply.contains("minecraft:") && reply.contains("Верстак"), "ID in a spoken reply: " + reply);
        h.succeed();
    }

    /** «Добудь 64 угля» became 48 and «128 камня» 64 with «готово», and not a word that the order was shortened. */
    @GameTest(template = "empty")
    public static void aLargeSpokenAmountIsNotCutShort(GameTestHelper h) {
        var coal = new PlannedAction("mine_ore", 0, 16, "minecraft:coal_ore");
        var stone = new PlannedAction("gather_stone", 0, 64);
        amount(h, "добудь 64 угля", 64, coal, coal, coal, coal);
        amount(h, "добудь стак угля", 64, coal);
        amount(h, "добудь 128 камня", 128, stone, stone);
        amount(h, "наруби 100 бревен", 100, new PlannedAction("gather_wood", 0, 16));
        amount(h, "добудь 64 угля, и чтобы через 10 минут был тут", 64, coal, coal, coal, coal);
        // More than the steps of one plan hold: he digs what they hold and says so.
        var all = java.util.Collections.nCopies(CompanionPlanCodec.MAX_STEPS, coal);
        for (var model : List.of(List.of(coal), all)) {
            var most = CompanionPlanRequirements.apply("добудь 500 угля", new CompanionReply("Иду.", model));
            h.assertTrue(most.actions().equals(all) && most.text().contains("192"), "Shortened without a word: " + most);
        }
        h.assertTrue(CompanionPlanRequirements.apply("сруби сто деревьев", new CompanionReply("Иду.", List.of(new PlannedAction("gather_wood", 0, 16)))).text().contains("192"), "Trees");
        // No number said: what the model made up stays bounded.
        amount(h, "накопай камня", 64, stone, stone);
        h.succeed();
    }

    /** «Добудь 20 мяса и пожарь» as two hunts: nine pigs around ended the first one short, the second is no furnace, and the meat stayed raw. */
    @GameTest(template = "empty")
    public static void aBigHuntIsOneStepBeforeTheFurnace(GameTestHelper h) {
        var full = new PlannedAction("hunt_animals", 0, 16, "any");
        var cook = new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:meat");
        for (var said : java.util.Map.of("добудь 20 мяса и пожарь", List.of(full, new PlannedAction("hunt_animals", 0, 4, "any"), cook),
                "добудь стак мяса и пожарь", List.of(full, full, full, full, cook), "добудь 20 коров и пожарь мясо", List.of(full, cook)).entrySet()) {
            var reply = CompanionPlanRequirements.apply(said.getKey(), new CompanionReply("Иду.", said.getValue()));
            var plan = reply.actions();
            h.assertTrue(plan.equals(List.of(full, cook)) && CompanionDialogue.continueAfterPartialGather(plan.getFirst(), plan.subList(1, plan.size()), false, "Добыл 9 свиней из 16."),
                    "A small herd leaves the meat raw: " + said.getKey() + " became " + plan);
            h.assertTrue(reply.text().equals("Иду. За один заказ осилю 16 животных."), "Shortened without a word: " + reply.text());
        }
        h.succeed();
    }

    /** «Накопай кремня и сложи всё в сундук» became 64 flints, hours of digging: only a number the player said lifts the limits. */
    @GameTest(template = "empty")
    public static void wordsWithoutANumberKeepTheSmallLimits(GameTestHelper h) {
        var flint = new PlannedAction("gather_loose", 0, 2, "minecraft:flint");
        amount(h, "накопай кремня и сложи всё в сундук", 16, flint, new PlannedAction("store_items", 0, 1, "resources"));
        for (String phrase : List.of("набери много кремня для стрел", "набери побольше кремня для стрел", "накопай ещё кремня, стрелы кончились")) amount(h, phrase, 16, flint);
        amount(h, "добудь 24 кремня", 24, flint);
        // Two different numbers: the sum stays the model's.
        var step = new PlannedAction("gather_loose", 0, 8, "minecraft:flint");
        amount(h, "добудь 24 кремня, через 10 минут уходим", 24, step, step, step);
        h.succeed();
    }

    /** «Накопай камня на 2 печки» dug two blocks: any number of the sentence was taken for the amount. */
    @GameTest(template = "empty")
    public static void aNumberOfSomethingElseIsNotTheAmount(GameTestHelper h) {
        var stone = new PlannedAction("gather_stone", 0, 16);
        for (String phrase : List.of("накопай камня на 2 печки", "накопай камня на две каменные печки", "накопай камня для трёх печек", "накопай камня и сложи всё в один сундук",
                "накопай камня, встретимся через 10 минут", "покопай камня 10 минут", "накопай камня на высоте 12", "накопай камня за 2 захода")) amount(h, phrase, 16, stone);
        amount(h, "добудь железа на 2 кирки", 6, new PlannedAction("mine_ore", 0, 6, "minecraft:iron_ore"));
        // «Один» of who goes is no number at all: four, as for «сходи за железом».
        for (String phrase : List.of("сходи один за железом", "сходи за железом один, я подожду", "ты один сходи за железом")) amount(h, phrase, 4, ONE_IRON);
        amount(h, "сходи один, добудь 10 железа", 10, ONE_IRON);
        // Still the amount, whatever word stands before it.
        amount(h, "накопай камня на 20 блоков", 20, stone);
        amount(h, "накопай камня на 20 каменных блоков", 20, stone);
        amount(h, "накопай камня на два стака", 128, stone);
        amount(h, "сходи за 20 железа", 20, ONE_IRON);
        amount(h, "добудь один уголь", 1, new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore"));
        amount(h, "поохоться на двух коров", 2, new PlannedAction("hunt_animals", 0, 1, "minecraft:cow"));
        h.succeed();
    }

    /** «Сруби три дерева» was three logs, one tree. The words tell trees from wood: «10 дерева» and «десять бревен» stay logs. */
    @GameTest(template = "empty")
    public static void treesAreCountedAsTreesNotLogs(GameTestHelper h) {
        for (var said : java.util.Map.of("сруби два дерева", 10, "сруби три дерева", 15, "сруби дерево", 8, "сруби одно дерево", 1,
                "наруби десять бревен", 10, "наруби 10 дерева", 10, "сруби 3 бревна", 3).entrySet()) {
            var order = CompanionWorkCommands.parse(said.getKey(), "Олег");
            h.assertTrue(order != null && order.type().equals("gather_wood") && order.count() == said.getValue(), said + " became " + order);
        }
        var five = new PlannedAction("gather_wood", 0, 5);
        amount(h, "сруби пять деревьев", 25, five);
        amount(h, "сруби 3 больших дерева", 15, five);
        amount(h, "сруби два дуба", 10, new PlannedAction("gather_wood", 0, 2, "minecraft:oak_log"));
        amount(h, "сруби 20 бревен с больших деревьев", 20, five);
        amount(h, "наруби 5 дерева", 5, five);
        h.succeed();
    }

    private static void amount(GameTestHelper h, String text, int expected, PlannedAction... model) {
        var plan = CompanionPlanRequirements.apply(text, new CompanionReply("Иду.", List.of(model))).actions();
        h.assertTrue(plan.stream().filter(step -> step.type().equals(model[0].type())).mapToInt(PlannedAction::count).sum() == expected, "«" + text + "» is " + expected + ": " + plan);
    }

    private static List<Integer> counts(String text, PlannedAction step) {
        return CompanionPlanRequirements.apply(text, new CompanionReply("", List.of(step))).actions().stream()
                .filter(action -> action.type().equals(step.type())).map(PlannedAction::count).toList();
    }
    @GameTest(template = "empty")
    public static void characterKeepsAcceptanceFailureCancellationAndSuccessDistinct(GameTestHelper h) {
        var house=List.of(new PlannedAction("build_house",0,1));
        String accepted=CompanionDialogue.acknowledge(house);
        h.assertTrue(!accepted.contains("готов")&&!accepted.contains("построил"),"Acceptance became success");
        String success=CompanionDialogue.summarize(house,"Дом построен.");
        h.assertTrue(success.contains("Дом готов")&&success.contains("заебись"),"Confirmed joy lost");
        String failure=CompanionDialogue.summarize(house,"План остановлен: В сумке нет места.");
        h.assertTrue(failure.contains("сумка забита")&&!failure.contains("готов")&&!failure.contains("Дом"),"Failure gained a false result");
        String cancelled=CompanionDialogue.summarize(house,"План остановлен: Заказ отменён.");
        h.assertTrue(cancelled.equals("Ладно, остановился."),"Cancellation became a complaint or success");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aHouseOrderWaitsForTheServerOnBothChatRoutes(GameTestHelper h) {
        String order = "построй дом";
        var local = CompanionWorkCommands.parse(order, "Олег");
        var message = new com.google.gson.JsonObject();
        message.addProperty("content", "{\"reply\":\"Дом готов, пойдём посмотрим!\",\"steps\":[{\"action\":\"build_house\"}]}");
        var decoded = CompanionPlanRequirements.apply(order, CompanionPlanCodec.decode(message));
        h.assertTrue(decoded.actions().equals(List.of(local)), "The model and the local command requested different work");
        h.assertTrue(decoded.text().isBlank() && CompanionDialogue.acknowledge(List.of(local)).isBlank(), "Promised a house before a refusal");
        String refusal = "Не нашёл ровную свободную площадку 7×7 рядом.";
        for (boolean direct : List.of(true, false)) {
            String answer = CompanionDialogue.summarize(decoded.actions(), "План остановлен: " + refusal);
            h.assertTrue(CompanionDialogue.heard(decoded.actions(), answer, direct, false).equals(refusal), "Lost reason: " + answer);
        }
        var wood = new PlannedAction("gather_wood", 0, 1);
        h.assertTrue(CompanionDialogue.acknowledge(List.of(local, wood)).isBlank(), "Announced a later step first");
        h.assertTrue(CompanionDialogue.acknowledge(List.of(wood, local)).equals(CompanionDialogue.acknowledge(List.of(wood))),
                "A later build silenced the first step");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void buildingPauseAndResumeNeverSoundLikeCompletion(GameTestHelper h) {
        var house = List.of(new PlannedAction("build_house", 0, 1, "бревенчатый дом@4,5,6,1"));
        for (var report : List.of("Стройка на паузе.", "План остановлен: Стройка на паузе.")) {
            var heard = CompanionDialogue.heard(house, CompanionDialogue.summarize(house, report), true, false);
            h.assertTrue(heard.equals("Окей, стройка пока на паузе."), "Wrong pause reply: " + heard);
        }
        var resumed = CompanionDialogue.acknowledge(List.of(new PlannedAction("build_house", 0, 1, "resume")));
        h.assertTrue(resumed.equals("Проверю, можно ли продолжить стройку."), "Wrong resume reply: " + resumed);
        h.assertTrue(CompanionDialogue.acknowledge(house).contains("бревенчатый дом"), "New house sounded like a resume");
        h.assertTrue(!CompanionDialogue.summarize(house, "Строю дом.").contains("Дом готов"), "Progress became success");
        h.assertTrue(CompanionDialogue.summarize(house, "Построил: бревенчатый дом. Место: 4, 5, 6.").contains("Дом готов"),
                "Lost completion of a real template");
        // Game 30.12: «Дом готов» of a watchtower.
        java.util.Map.of("бревенчатый дом", "Дом готов,", "сторожевая башня", "Башня готова,", "стена 12", "Стена готова,", "кузница равнин 2", "Кузница готова,", "сарай", "Сарай готов,")
                .forEach((name, said) -> h.assertTrue(CompanionDialogue.summarize(house, "Построил: " + name + ". Место: 4, 5, 6.").startsWith(said),
                        "«" + name + "» was called: " + CompanionDialogue.summarize(house, "Построил: " + name + ". Место: 4, 5, 6.")));
        h.succeed();
    }
}
