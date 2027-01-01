package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionMarkerView;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMarkers;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.ArrayList;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMarkedDepositTests {

    private static PlannedAction markedStore(GameTestHelper h, String order) {
        String command = CompanionLocalCommands.route(order, "Олег", List.of("Северный склад"), true);
        h.assertTrue(command != null, "The marked chest order was not routed: " + order);
        var steps = CompanionLocalCommands.actions(command);
        h.assertTrue(steps.size() == 1 && "store_items".equals(steps.getFirst().type()), "Unexpected plan: " + steps);
        return steps.getFirst();
    }

    @GameTest(template = "empty")
    public static void onlyThePlayersDepositOrderCanNameAChestMarker(GameTestHelper h) {
        var simple = markedStore(h, "Сложи в сундук у метки «Северный склад»");
        h.assertTrue("marker:северный склад".equals(simple.location()) && simple.count() == PlannedAction.ALL_CARRIED
                && "resources".equals(simple.item()) && CompanionDialogue.acknowledge(List.of(simple)).isEmpty(), "Bad destination: " + simple);
        var suffix = markedStore(h, "Убери всё в сундук рядом с меткой Base give");
        h.assertTrue("marker:base give".equals(suffix.location()) && "all".equals(suffix.item()), "A name became a hand-over");
        var carried = markedStore(h, "Отнеси вещи в сундук около метки склад");
        h.assertTrue(carried.location().equals("marker:склад"), "A delivery went to an ordinary chest: " + carried);
        var plain = markedStore(h, "Сложи камень в сундук");
        h.assertTrue("near_player".equals(plain.location()) && plain.count() == 1, "Changed the ordinary chest order");
        h.assertTrue(CompanionLocalCommands.route("Не сложи вещи в сундук у метки склад", "Олег", List.of("склад"), true) == null,
                "Acted on a negation");

        var decoded = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString(
                "[{\"action\":\"store_items\",\"item\":\"minecraft:diamond\",\"count\":3}]")));
        var reply = CompanionPlanRequirements.apply("Сложи 3 алмаза в сундук у метки «Северный склад».", decoded);
        var step = reply.actions().getFirst();
        h.assertTrue(reply.actions().size() == 1 && step.location().equals(simple.location()) && step.count() == 3
                && "minecraft:diamond".equals(step.item()), "Lost the player's marker or changed the validated item: " + step);
        h.assertTrue(CompanionPlanRequirements.apply("Сложи 3 алмаза в сундук", decoded).equals(decoded), "Invented a marker");
        boolean refused = false;
        try {
            CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"store_items\",\"location\":\"marker:склад\"}]"));
        } catch (IllegalStateException expected) { refused = true; }
        h.assertTrue(refused, "The model supplied a marker of its own");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositLeavesTheNextOrderToTheModel(GameTestHelper h) {
        String order = "Сложи вещи в сундук у метки ";
        var names = List.of("склад", "сад", "сад и огород");
        for (String tail : List.of(" и отдай мне камень", ", потом пойди домой", " затем иди домой", " если сможешь", " возьми кирку")) {
            String local = CompanionLocalCommands.route(order + "склад" + tail, "Олег", names, true);
            h.assertTrue(local == null, "The deposit swallowed a second order: " + local);
        }
        for (String tail : List.of(", спасибо", " и всё", ", пожалуйста!")) {
            String local = CompanionLocalCommands.route(order + "склад" + tail, "Олег", names, true);
            h.assertTrue(local != null && "marker:склад".equals(CompanionLocalCommands.actions(local).getFirst().location()),
                    "The marker includes the polite ending: " + local);
        }
        String garden = CompanionLocalCommands.route(order + "сад и огород, спасибо", "Олег", names, true);
        h.assertTrue(garden != null && "marker:сад и огород".equals(CompanionLocalCommands.actions(garden).getFirst().location()),
                "Split a known name at the conjunction: " + garden);
        h.assertTrue(CompanionLocalCommands.route(order + "склад и отдай мне камень", "Олег", List.of(), true) == null,
                "A stale marker list swallowed the next step");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositCountsOnlyItsOwnItems(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:iron_ingot"}]
                """)));
        for (String order : List.of("Сложи железо в сундук у метки склад 2", "Отдай 3 камня, потом сложи железо в сундук у метки склад",
                "Сложи железо в сундук у метки склад и отдай мне 3 камня")) {
            var step = CompanionPlanRequirements.apply(order, plan).actions().getFirst();
            h.assertTrue(step.count() == PlannedAction.ALL_CARRIED && step.location().equals(order.endsWith("2") ? "marker:склад 2" : "marker:склад"),
                    "Count from the marker or another order: " + step);
        }
        var one = CompanionPlanRequirements.apply("Сложи один слиток железа в сундук у метки склад", plan);
        h.assertTrue(one.actions().getFirst().count() == 1, "An explicit one became the whole bag");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oneMarkedChestTakesBothOrdersAndTwoAskThePlayer(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone"},{"action":"store_items","item":"logs","count":1}]
                """)));
        var both = CompanionPlanRequirements.apply("Сложи камень и дерево в сундук у метки склад", plan);
        h.assertTrue(both.actions().size() == 2 && both.actions().getFirst().item().equals("stone") && both.actions().getLast().item().equals("logs")
                && both.actions().stream().allMatch(s -> s.location().equals("marker:склад") && s.count() == PlannedAction.ALL_CARRIED),
                "The single destination did not reach both steps: " + both);
        String split = "Сложи камень в сундук у метки склад и сложи дерево в сундук у метки дом";
        var same = CompanionPlanRequirements.apply(split.replace("дом", "склад"), plan);
        h.assertTrue(same.actions().equals(both.actions()), "The same name twice caused a question: " + same);
        var question = CompanionPlanRequirements.apply(split, plan);
        h.assertTrue(question.actions().isEmpty() && !question.text().isBlank() && !OpenRouterClient.wordsRefused(split, true, question),
                "The player did not get the destination question: " + question);
        h.assertTrue(OpenRouterClient.wordsRefused(split, true, new CompanionReply("Не знаю.", List.of())), "Accepted an unrelated refusal");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositSeparatesTheNameFromTheItem(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            var names = List.of("склад", "склад 2");
            CompanionMarkerView.deliver(names, true);
            var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"stone","count":3}]
                    """)));
            for (String order : List.of("Положи в сундук у метки склад камень", "Сложи в сундук у метки склад вещи",
                    "Положи в сундук у метки склад камень, пожалуйста",
                    "Убери в сундук у метки склад ресурсы", "Сложи камень в сундук у метки склад а потом иди домой")) {
                h.assertTrue(CompanionLocalCommands.route(order, "Олег", names, true) == null, "Swallowed the rest of the order");
                var step = CompanionPlanRequirements.apply(order, plan).actions().getFirst();
                h.assertTrue(step.location().equals("marker:склад") && step.count() == PlannedAction.ALL_CARRIED, "Wrong name or count: " + step);
            }
            var longer = CompanionPlanRequirements.apply("Сложи камень в сундук у метки склад восток", plan);
            h.assertTrue(longer.actions().getFirst().location().equals("marker:склад восток"), "Redirected an unknown longer name");
            var counted = CompanionPlanRequirements.apply("Положи в сундук у метки склад 2 три камня", plan).actions().getFirst();
            h.assertTrue(counted.location().equals("marker:склад 2") && counted.count() == 3, "Lost a trailing count: " + counted);
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedChestKeepsEveryItemAfterTheName(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад", "склад 2"), true);
            var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"stone"},{"action":"store_items","item":"logs","count":3},
                     {"action":"give_items","item":"minecraft:iron_ingot","count":2}]
                    """)));
            for (String tail : List.of("склад 2 камень и 3 бревна", "«склад 2» камень, три бревна")) {
                var steps = CompanionPlanRequirements.apply("Сложи в сундук у метки " + tail + " и отдай мне 2 железа", plan).actions();
                h.assertTrue(steps.size() == 3 && steps.get(0).count() == PlannedAction.ALL_CARRIED && steps.get(1).count() == 3
                        && steps.get(0).location().equals("marker:склад 2") && steps.get(1).location().equals("marker:склад 2")
                        && steps.get(2).equals(plan.actions().get(2)), "Lost the second quantity after the marker: " + steps);
            }
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedChestKeepsCountsWhenThePlanReordersItems(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"logs","count":3},{"action":"store_items","item":"stone"}]
                """)));
        for (String order : List.of("Сложи камень и 3 бревна в сундук у метки склад",
                "Сложи в сундук у метки «склад» камень и три бревна")) {
            var steps = CompanionPlanRequirements.apply(order, plan).actions();
            h.assertTrue(steps.size() == 2 && steps.getFirst().item().equals("logs") && steps.getFirst().count() == 3
                    && steps.getLast().item().equals("stone") && steps.getLast().count() == PlannedAction.ALL_CARRIED,
                    "Applied the quantity by step position: " + steps);
        }
        var other = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:lantern","count":1},{"action":"store_items","item":"stone"}]
                """)));
        var one = CompanionPlanRequirements.apply("Сложи камень и один фонарь в сундук у метки склад", other).actions();
        h.assertTrue(one.getFirst().count() == 1 && one.getLast().count() == PlannedAction.ALL_CARRIED,
                "Lost an explicit one for an unfamiliar name: " + one);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositHonorsWholeAndExplicitAmounts(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад"), true);
            for (String[] example : List.of(new String[]{"всё железо", "minecraft:iron_ingot"}, new String[]{"все алмазы", "minecraft:diamond"},
                    new String[]{"всю еду", "minecraft:bread"}, new String[]{"ещё железо", "minecraft:iron_ingot"},
                    new String[]{"все вещи", "all"}, new String[]{"один слиток", "minecraft:iron_ingot"}, new String[]{"все камни", "stone"})) {
                var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                        [{"action":"store_items","item":"%s"}]
                        """.formatted(example[1]))));
                String order = example[0].equals("все камни") ? "Сложи в сундук у метки склад все камни"
                        : "Сложи " + example[0] + " в сундук у метки склад";
                var step = CompanionPlanRequirements.apply(order, plan).actions().getFirst();
                int expected = example[0].equals("один слиток") ? 1 : PlannedAction.ALL_CARRIED;
                h.assertTrue(step.location().equals("marker:склад") && step.count() == expected, "Wrong amount for " + order + ": " + step);
            }
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestUsesAmountsBeforeAndAfterItsName(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад"), true);
            var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"stone","count":3},{"action":"store_items","item":"logs","count":4},
                     {"action":"store_items","item":"minecraft:iron_ingot"}]
                    """)));
            var pair = new CompanionReply("", plan.actions().subList(0, 2));
            for (String words : List.of("3 камня, и 4 бревна", "3 камня, 4 бревна", "3 камня и четыре бревна", "камень, и 4 бревна")) {
                var steps = CompanionPlanRequirements.apply("Сложи в сундук у метки склад " + words, pair).actions();
                h.assertTrue(steps.size() == 2 && steps.getFirst().count() == (words.startsWith("3") ? 3 : PlannedAction.ALL_CARRIED)
                        && steps.getLast().count() == 4 && steps.stream().allMatch(s -> s.location().equals("marker:склад")),
                        "Lost a list quantity after the name: " + words + " -> " + steps);
            }
            var three = CompanionPlanRequirements.apply("Сложи в сундук у метки склад 3 камня, и 4 бревна, и 2 железа", plan).actions();
            h.assertTrue(three.stream().map(PlannedAction::count).toList().equals(List.of(3, 4, 2))
                    && three.stream().allMatch(s -> s.location().equals("marker:склад")), "Lost a third quantity: " + three);
            var split = CompanionPlanRequirements.apply("Сложи камень в сундук у метки склад и 5 железа",
                    new CompanionReply("", List.of(plan.actions().getLast(), plan.actions().getFirst()))).actions();
            h.assertTrue(split.size() == 2 && split.getFirst().count() == 5 && split.getLast().count() == PlannedAction.ALL_CARRIED,
                    "The item before the chest hid the next quantity: " + split);
            var units = CompanionPlanRequirements.apply("Сложи камень в сундук у метки склад, 10 штук",
                    new CompanionReply("", List.of(plan.actions().getFirst()))).actions();
            h.assertTrue(units.size() == 1 && units.getFirst().count() == 10, "Lost the trailing quota: " + units);
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestRestoresAMissingCountAndKeepsTheNextOrder(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone"},{"action":"give_items","item":"minecraft:bread","count":1}]
                """)));
        for (String words : List.of("Сложи три камня в сундук у метки склад и отдай мне хлеб",
                "В сундук у метки склад сложи 3 камня и отдай мне хлеб")) {
            var steps = CompanionPlanRequirements.apply(words, plan).actions();
            h.assertTrue(steps.size() == 2 && steps.getFirst().count() == 3 && steps.getFirst().location().equals("marker:склад")
                    && steps.getLast().equals(plan.actions().getLast()), "Lost the player's quota: " + words + " -> " + steps);
        }
        var stone = new CompanionReply("", List.of(plan.actions().getFirst()));
        var group = CompanionPlanRequirements.apply("Сложи 3 булыжника в сундук у метки склад", stone).actions();
        h.assertTrue(group.size() == 1 && group.getFirst().count() == 3, "The stone group lost a specific amount: " + group);
        var diamond = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:diamond"}]
                """)));
        for (String words : List.of("Сложи 3 алмаза в сундук у метки склад", "Отнеси 3 алмаза в сундук около метки склад",
                "Не мог бы ты сложить три алмаза в сундук у метки склад?")) {
            var steps = CompanionPlanRequirements.apply(words, diamond).actions();
            h.assertTrue(steps.size() == 1 && steps.getFirst().count() == 3 && steps.getFirst().location().equals("marker:склад"),
                    "The marker or number was lost: " + words + " -> " + steps);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestNeverRedirectsAnotherChestOrGuessesAReserve(GameTestHelper h) {
        var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone"},{"action":"store_items","item":"logs","count":3}]
                """)));
        for (String words : List.of("Сложи 3 бревна в сундук рядом, а камень сложи в сундук у метки склад",
                "Сложи камень в сундук у метки склад, а дерево в сундук", "Сложи вещи в сундук у метки склад, но инструменты не трогай",
                "Сложи камень в сундук у метки склад, оставь себе 5", "Сложи 0 камня в сундук у метки склад",
                "Сложи 65 камня в сундук у метки склад")) {
            var answer = CompanionPlanRequirements.apply(words, plan);
            h.assertTrue(answer.actions().isEmpty() && !answer.text().isBlank() && !OpenRouterClient.wordsRefused(words, true, answer),
                    "Guessing a destination or quantity: " + words + " -> " + answer);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void markedChestTakesNoForeignNumber(GameTestHelper h) {
        var before = CompanionMarkerView.snapshot();
        try {
            CompanionMarkerView.deliver(List.of("склад"), true);
            String chest = "в сундук у метки склад";
            // {phrase, the model's plan as item:count pairs (no count = the codec's one), expected counts of the chest steps}
            for (String[] example : List.of(
                    new String[]{"Сложи вещи " + chest + " и добудь 5 железа", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + " и подожди 5 минут", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + " и накопай 10 земли", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + " и убей 3 зомби", "resources", "0"},
                    new String[]{"Сложи вещи " + chest + ", 5 минут подожди", "resources", "0"},
                    new String[]{"Сложи всё " + chest + " и добудь 5 железа", "all", "0"},
                    new String[]{"5 железа сложи " + chest, "minecraft:iron_ingot:5", "5"},
                    new String[]{"5 железа сложи " + chest, "minecraft:iron_ingot", "5"},
                    new String[]{"Возьми 3 алмаза из печи и положи " + chest, "minecraft:diamond:3", "3"},
                    new String[]{"Скрафти 4 факела и положи их " + chest, "minecraft:torch", "4"},
                    new String[]{"Сложи 5 еды " + chest, "minecraft:bread:3,minecraft:apple:2", "3,2"},
                    new String[]{"Сложи 20 брёвен " + chest, "minecraft:oak_log:12,minecraft:birch_log:8", "12,8"},
                    new String[]{"Сложи " + chest + " камень и 2 фонаря", "stone,minecraft:lantern:2", "0,2"},
                    new String[]{"Сложи 5 фонарей " + chest, "minecraft:lantern:5", "5"})) {
                List<String> json = new ArrayList<>();
                for (String step : example[1].split(",")) {
                    int colon = step.lastIndexOf(':');
                    boolean counted = colon >= 0 && Character.isDigit(step.charAt(colon + 1));
                    json.add("{\"action\":\"store_items\",\"item\":\"" + (counted ? step.substring(0, colon) + "\",\"count\":"
                            + step.substring(colon + 1) : step + "\"") + "}");
                }
                var plan = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("[" + String.join(",", json) + "]")));
                var answer = CompanionPlanRequirements.apply(example[0], plan);
                var counts = answer.actions().stream().filter(s -> s.location().equals("marker:склад")).map(s -> String.valueOf(s.count())).toList();
                h.assertTrue(String.join(",", counts).equals(example[2]), "Wrong amounts: " + example[0] + " -> " + answer);
            }
            var two = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                    [{"action":"store_items","item":"minecraft:bread"},{"action":"store_items","item":"minecraft:apple"}]
                    """)));
            var asked = CompanionPlanRequirements.apply("Сложи 5 еды " + chest, two);
            h.assertTrue(asked.actions().isEmpty() && !asked.text().isBlank(), "One number became two quotas: " + asked);
            var iron = new CompanionReply("", List.of(new PlannedAction("store_items", 0, 1, "minecraft:iron_ingot")));
            var half = CompanionPlanRequirements.apply("Половину железа сложи " + chest, iron);
            h.assertTrue(half.actions().isEmpty() && !half.text().isBlank(), "A fraction moved everything: " + half);
            var lanterns = new CompanionReply("", List.of(new PlannedAction("store_items", 0, 1, "stone"),
                    new PlannedAction("store_items", 0, 1, "minecraft:lantern")));
            var missing = CompanionPlanRequirements.apply("Сложи " + chest + " камень и 2 фонаря", lanterns);
            h.assertTrue(missing.actions().isEmpty() && !missing.text().isBlank(), "An unknown count moved everything: " + missing);
        } finally {
            CompanionMarkerView.deliver(before.names(), before.enabled());
        }
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_all_picks")
    public static void aMarkedChestTakesAllToolsOnlyWhenAsked(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), target, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var decoded = new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:iron_pickaxe"}]
                """)));
        var single = CompanionPlanRequirements.apply("Сложи железную кирку в сундук у метки склад", decoded);
        h.assertTrue(single.actions().getFirst().count() == 1, "A single tool became the entire stock");
        var plan = CompanionPlanRequirements.apply("Сложи все железные кирки в сундук у метки склад", decoded);
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-all-tools", () -> false);
        var result = CompanionPlanRunner.run(plan.actions(), port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the tool deposit");
            Container chest = (Container) h.getBlockEntity(target);
            h.assertTrue(CompanionMarkerTestKit.count(chest, Items.IRON_PICKAXE) == 2 && CompanionMarkerTestKit.count(c, Items.IRON_PICKAXE) == 0,
                    "The marked chest did not take both tools: " + result.join().report());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_all_iron")
    public static void allIronAtAMarkerMovesEveryIngot(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), target, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 40));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:iron_ingot"}]
                """));
        var plan = CompanionPlanRequirements.apply("Сложи всё железо в сундук у метки склад", new CompanionReply("", steps));
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-all-iron", () -> false);
        var result = CompanionPlanRunner.run(plan.actions(), port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the deposit");
            Container chest = (Container) h.getBlockEntity(target);
            h.assertTrue(CompanionMarkerTestKit.count(chest, Items.IRON_INGOT) == 40 && CompanionMarkerTestKit.count(c, Items.IRON_INGOT) == 0,
                    "Stored " + CompanionMarkerTestKit.count(chest, Items.IRON_INGOT) + " of 40: " + result.join().report());
        });
    }

    @GameTest(template = "empty")
    public static void aStopBeforeAMarkedChestStillStops(GameTestHelper h) {
        h.assertTrue("companion stop".equals(CompanionLocalCommands.route("Стоп, не складывай вещи в сундук у метки склад", "Олег", List.of("склад"), true)),
                "A deposit hid the stop");
        h.assertTrue("companion stop".equals(CompanionLocalCommands.route("Нет, стоп, не складывай в сундук у метки склад", "Олег", List.of("склад"), true)),
                "A correction before stop hid the stop");
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_whole")
    public static void aModelDepositStoresAllIronAndOnlyTheRequestedStone(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), target, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 40));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 7));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад 2", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"stone","count":3},{"action":"store_items","item":"minecraft:iron_ingot"}]
                """));
        var plan = CompanionPlanRequirements.apply("Сложи в сундук у метки «склад 2» железо и 3 камня", new CompanionReply("", steps));
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-marker-count", () -> false);
        var result = CompanionPlanRunner.run(plan.actions(), port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for both deposits");
            Container chest = (Container) h.getBlockEntity(target);
            h.assertTrue(CompanionMarkerTestKit.count(chest, Items.IRON_INGOT) == 40 && CompanionMarkerTestKit.count(c, Items.IRON_INGOT) == 0
                    && CompanionMarkerTestKit.count(chest, Items.COBBLESTONE) == 3 && CompanionMarkerTestKit.count(c, Items.COBBLESTONE) == 4, "Wrong quotas: " + result.join().report());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_partial")
    public static void aMarkedTrappedChestReportsAPartialDepositOnce(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos target = new BlockPos(12, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), target, Blocks.TRAPPED_CHEST);
        Container chest = (Container) h.getBlockEntity(target);
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.COBBLESTONE, i == 0 ? 61 : 64));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var step = markedStore(h, "Сложи камень в сундук у метки склад");
        h.assertTrue(c.startWork(step.type(), step.item(), step.count(), step.location()).success(), "Deposit refused");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.didLastTaskSucceed(), "The partial deposit must fail");
            String result = c.getLastTaskResult();
            h.assertTrue(chest.getItem(0).getCount() == 64 && CompanionMarkerTestKit.count(c, Items.COBBLESTONE) == 4 && result.contains("Сложил 3 ")
                    && result.indexOf("Сложил") == result.lastIndexOf("Сложил"), "Wrong transfer or repeated count: " + result);
        });
    }

    @GameTest(template = "empty")
    public static void aMarkedDepositKeepsTheValidatedPlan(GameTestHelper h) {
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"store_items","item":"minecraft:diamond","count":3},{"action":"give_items","item":"minecraft:stone","count":1}]
                """));
        var plan = new CompanionReply("", steps);
        String order = "Сложи 3 алмаза в сундук у метки склад и отдай мне камень";
        var reply = CompanionPlanRequirements.apply(order, plan);
        var store = reply.actions().getFirst();
        h.assertTrue(reply.actions().size() == 2 && reply.actions().getLast().equals(steps.getLast()) && reply.repeat() == plan.repeat()
                && store.location().equals("marker:склад") && store.count() == 3 && store.item().equals("minecraft:diamond"),
                "Lost the named chest or changed the validated plan: " + reply);
        var single = new CompanionReply("", List.of(steps.getFirst()));
        var polite = CompanionPlanRequirements.apply("Можешь сложить 3 алмаза в сундук у метки склад?", single);
        h.assertTrue(polite.actions().getFirst().equals(store), "The polite request lost its marker: " + polite);
        var reversed = CompanionPlanRequirements.apply("Отдай камень, потом сложи 3 алмаза в сундук у метки «Сад и огород», спасибо",
                new CompanionReply("", List.of(steps.getLast(), steps.getFirst())));
        h.assertTrue(reversed.actions().getFirst().equals(steps.getLast())
                && reversed.actions().getLast().location().equals("marker:сад и огород"), "Changed the wrong step: " + reversed);
        var placement = CompanionPlanRequirements.apply("Поставь печь внутри дома и сложи вещи в сундук у метки склад", single);
        h.assertTrue(placement.actions().size() == 2 && placement.actions().getLast().location().equals(store.location())
                && placement.actions().getLast().count() == PlannedAction.ALL_CARRIED
                && placement.actions().getFirst().location().equals("inside_house"), "The placement replaced the chest: " + placement);
        var ambiguous = CompanionPlanRequirements.apply("Сложи вещи в сундук у метки склад и сложи камень в сундук у метки дом",
                new CompanionReply("", List.of(steps.getFirst(), steps.getFirst())));
        h.assertTrue(ambiguous.actions().isEmpty() && !ambiguous.text().isBlank(), "Guessed the destination of two deposits");
        h.assertTrue(CompanionPlanRequirements.apply(order, new CompanionReply("", List.of())).actions().isEmpty(),
                "Added a deposit to an empty plan");
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_by_marker")
    public static void theNamedChestWinsOverAnOldChestAndItsGroups(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos old = new BlockPos(10, 1, 8), target = new BlockPos(22, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), old, Blocks.CHEST);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), target, Blocks.CHEST);
        Container other = (Container) h.getBlockEntity(old);
        other.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        c.setSearchRadius(8);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Северный склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var step = markedStore(h, "Олег, сложи вещи в сундук у метки «Северный склад».");
        var plan = List.of(step);
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-store-marker", () -> false);
        var result = CompanionPlanRunner.run(plan, port);
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the deposit");
            String report = result.join().report();
            h.assertTrue(CompanionMarkerTestKit.count((Container) h.getBlockEntity(target), Items.COBBLESTONE) == 7 && CompanionMarkerTestKit.count(other, Items.COBBLESTONE) == 2
                    && CompanionMarkerTestKit.count(c, Items.COBBLESTONE) == 0, "The wrong chest got the stone: " + report);
            h.assertTrue(c.blockPosition().distSqr(h.absolutePos(target)) < 16, "Stored the stone from afar");
            h.assertTrue(CompanionDialogue.summarize(plan, report).contains("Северный склад"), "No destination in the answer: " + report);
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_count")
    public static void aCountedDepositUsesTheClosestChestToTheMarker(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        c.setOtherContainers(false);
        BlockPos other = new BlockPos(16, 1, 8), target = new BlockPos(22, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), other, Blocks.CHEST);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), target, Blocks.CHEST);
        Container farther = (Container) h.getBlockEntity(other);
        farther.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        c.setItem(1, new ItemStack(Items.OAK_LOG, 5));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1);
        var step = markedStore(h, "Сложи 3 камня в сундук у метки склад");
        var start = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(start.success(), start.message());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(CompanionMarkerTestKit.count((Container) h.getBlockEntity(target), Items.COBBLESTONE) == 3 && CompanionMarkerTestKit.count(farther, Items.COBBLESTONE) == 2
                    && CompanionMarkerTestKit.count(c, Items.COBBLESTONE) == 4 && CompanionMarkerTestKit.count(c, Items.OAK_LOG) == 5, "Wrong target, filter or count: " + c.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_marker_moved")
    public static void movingTheMarkerOnTheWayCancelsTheDeposit(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos target = new BlockPos(22, 1, 8), moved = new BlockPos(10, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), target, Blocks.CHEST);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), moved, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        var markers = CompanionMarkers.get(h.getLevel().getServer());
        var marker = markers.add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(target.west()), 1).marker();
        var step = markedStore(h, "Сложи в сундук у метки Склад");
        var start = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(start.success(), start.message());
        h.runAfterDelay(10, () -> h.assertTrue(markers.move(c.getOwnerId(), marker.id(), h.absolutePos(moved)), "Could not move the marker"));
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.didLastTaskSucceed() && c.getLastTaskResult().contains("Метка изменилась"), c.getLastTaskResult());
            h.assertTrue(((Container) h.getBlockEntity(target)).isEmpty() && ((Container) h.getBlockEntity(moved)).isEmpty()
                    && CompanionMarkerTestKit.count(c, Items.COBBLESTONE) == 7, "Moved items after a change of destination");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "store_no_marker_chest")
    public static void aBlockedChestByTheMarkerNeverRedirectsTheDeposit(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos old = new BlockPos(10, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), old, Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        c.setItem(1, new ItemStack(Items.CHEST));
        BlockPos blocked = new BlockPos(22, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, CompanionMarkerTestKit.player(h, c), blocked, Blocks.CHEST);
        h.setBlock(blocked.above(), Blocks.STONE);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "Склад", h.getLevel().dimension(), h.absolutePos(blocked.west()), 1);
        var step = markedStore(h, "Сложи камень в сундук у метки Склад");
        h.assertTrue(c.startWork(step.type(), step.item(), step.count(), step.location()).success(), "Store refused");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.didLastTaskSucceed() && c.getLastTaskResult().contains("Склад"), c.getLastTaskResult());
            h.assertTrue(((Container) h.getBlockEntity(old)).isEmpty() && ((Container) h.getBlockEntity(blocked)).isEmpty()
                    && CompanionMarkerTestKit.count(c, Items.COBBLESTONE) == 7 && CompanionMarkerTestKit.count(c, Items.CHEST) == 1,
                    "Used an unrelated chest or placed a new one");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200, batch = "store_marker_refusals")
    public static void aMarkedDepositRequiresOneEnabledLocalMarker(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        var markers = CompanionMarkers.get(h.getLevel().getServer());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        var step = markedStore(h, "Положи камень в сундук у метки склад");
        var unnamed = markedStore(h, "Сложи вещи в сундук у метки");
        var empty = c.startWork(unnamed.type(), unnamed.item(), unnamed.count(), unnamed.location());
        h.assertTrue(!empty.success() && empty.message().contains("Название метки"), "A missing name became a plain chest order");
        var missing = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!missing.success() && missing.message().contains("Меток пока нет"), "No marker: " + missing.message());
        markers.add(c.getOwnerId(), "склад", Level.NETHER, c.blockPosition(), 1);
        var specific = markedStore(h, "Сложи в сундук у метки Северный склад");
        var unknown = c.startWork(specific.type(), specific.item(), specific.count(), specific.location());
        h.assertTrue(!unknown.success() && unknown.message().contains("Не знаю метки"), "Matched only part of the name: " + unknown.message());
        var far = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!far.success() && far.message().contains("другом измерении"), "Other world: " + far.message());
        markers.add(c.getOwnerId(), "склады", h.getLevel().dimension(), c.blockPosition(), 2);
        var exact = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!exact.success() && exact.message().contains("другом измерении"), "Lost the exact name: " + exact.message());
        var ambiguous = markedStore(h, "Положи камень в сундук у метки склада");
        var both = c.startWork(ambiguous.type(), ambiguous.item(), ambiguous.count(), ambiguous.location());
        h.assertTrue(!both.success() && both.message().contains("Какую"), "Ambiguous name: " + both.message());
        c.setMarkersEnabled(false);
        var off = c.startWork(step.type(), step.item(), step.count(), step.location());
        h.assertTrue(!off.success() && off.message().contains("выключены") && !c.hasActiveWorkOrder()
                && CompanionMarkerTestKit.count(c, Items.COBBLESTONE) == 7, "Disabled markers: " + off.message());
        h.succeed();
    }
}
