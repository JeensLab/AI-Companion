package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static dev.aicompanion.gametest.CompanionMineAllTests.*;

/**
 * «Всю руду» is taken only from an order understood whole (R1); a doubt about an ore the model's plan digs is asked, a bare ban
 * drops the step (R2); every other phrase keeps the plan it had without this order (R3). Ores are written by letter: «k» coal,
 * «i» iron, «c» copper, «l» lapis, «g» gold, «r» redstone, «d» diamond, «e» emerald, «q» quartz; a plan «i4 k» is four iron and
 * a coal step with no count.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineAllSaidTests {
    private static final String WHOLE = "companion work mine_ore " + PlannedAction.ALL_CARRIED + " ";
    private static final String WATER = "companion work fill_bucket " + PlannedAction.ALL_CARRIED + " minecraft:water_bucket";
    private static final String ALL = "k i c l g r d e q", BUT_COAL = "i c l g r d e q";

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theWholeOrderIsTakenWithoutTheModel(GameTestHelper h) {
        String[][] cases = {{"добудь всё железо, что видишь", "i"}, {"Олег, выкопай весь уголь", "k"}, {"накопай всю медь рядом", "c"},
                {"добудь все алмазы рядом", "d"}, {"нужно всю железную руду выкопать", "i"}, {"можешь добыть всё железо и уголь?", "i k"},
                {"добудь все алмазы и изумруды", "d e"}, {"добудь всю руду", ALL}, {"Олег, выкопай, пожалуйста, всю руду", ALL},
                {"накопай все ископаемые в пещере", ALL},
                {"добудь всю руду, кроме угля", BUT_COAL}, {"кроме угля добудь всю руду", BUT_COAL}, {"уголь не трогай, всю руду добудь", BUT_COAL},
                {"добудь всю руду, уголь не надо", BUT_COAL}, {"добудь всю руду, а уголь оставь", BUT_COAL}, {"добудь всю руду, но не уголь", BUT_COAL},
                {"добудь всю руду, кроме угля и железа", "c l g r d e q"}, {"добудь всё золото, только не уголь", "g"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            String routed = CompanionLocalCommands.route(c[0], "Олег");
            List<PlannedAction> steps = plan(c[1]);
            if (!(WHOLE + steps.stream().map(PlannedAction::item).collect(Collectors.joining(","))).equals(routed)) wrong.add("«" + c[0] + "» -> " + routed);
            else if (!CompanionLocalCommands.actions(routed).equals(steps)) wrong.add("«" + c[0] + "» runs " + CompanionLocalCommands.actions(routed));
        }
        for (String said : new String[] {"Олег, наполни все вёдра", "наполни все вёдра водой", "заполни все пустые вёдра", "набери всю воду"})
            if (!WATER.equals(CompanionLocalCommands.route(said, "Олег"))) wrong.add("«" + said + "» -> " + CompanionLocalCommands.route(said, "Олег"));
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anOrderNotUnderstoodWholeTakesNothingWhole(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String order : new String[] {"добудь железо", "добудь 5 железа", "не добудь всё железо", "не копай всю руду", "всю руду копаем?",
                "добудь всё железо, потом добудь 2 угля", "добудь все железо, всего 5", "добудь все железо, чуток оставь",
                "накопай железа на все железные инструменты", "добудь всё железо из сундука", "собери всю руду",
                "добудь всю руду, не трогай уголь", "добудь всю руду, уголь оставь на потом", "добудь всю руду, уголь потом",
                "добудь всю руду, без угля", "наполни все 3 ведра водой", "не наполняй все ведра", "заполни все ведра лавой"}) {
            String routed = CompanionLocalCommands.route(order, "Олег");
            if (routed != null && (routed.startsWith(WHOLE) || routed.equals(WATER))) wrong.add("«" + order + "» -> " + routed);
        }
        // Diamonds with no «рядом» stay the long search for them.
        String search = CompanionLocalCommands.route("добудь все алмазы", "Олег");
        if (!"companion work pursue_goal 16 find_diamonds".equals(search)) wrong.add("«добудь все алмазы» -> " + search);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aDoubtAboutAPlannedOreIsAsked(GameTestHelper h) {
        String[][] cases = {{"добудь всю руду, уголь оставь на потом", "углём"}, {"Добудь Всю Руду, Уголь Оставь На Потом", "углём"},
                {"добудь всю руду уголь оставь на потом", "углём"}, {"добудь всю руду, оставь уголь на потом", "углём"},
                {"добудь всю руду, оставь на потом уголь", "углём"}, {"добудь всю руду, уголь на потом", "углём"},
                {"добудь всю руду, отложи пока уголь", "углём"}, {"добудь всю руду, не трогай уголь", "углём"},
                {"добудь всю руду, а уголь позже", "углём"}, {"добудь всю руду, без угля", "углём"}, {"добудь всю руду, помимо угля", "углём"},
                {"добудь всю руду, уголь я сам добуду", "углём"}, {"добудь всю руду, не трогай железо", "железом"},
                {"уголь не копай, накопай 5 железа", "углём"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = said(c[0], "i4 k4");
            // The question is our own answer: no retry of the model and no «не понял» takes its place.
            if (!reply.actions().isEmpty() || !reply.text().startsWith("Не понял, что с " + c[1] + ".") || OpenRouterClient.wordsRefused(c[0], true, reply))
                wrong.add("«" + c[0] + "» -> " + reply);
        }
        String asked = said("добудь всю руду, уголь оставь на потом", "i4 k4").text();
        if (!asked.equals("Не понял, что с углём. Скажи одной фразой: «добудь всю руду, кроме угля» или «добудь 5 железа».")) wrong.add(asked);
        // Both ways out run without the model.
        for (String[] answer : new String[][] {{"добудь всю руду, кроме угля", WHOLE}, {"добудь 5 железа", "companion work mine_ore 5 "}}) {
            String routed = CompanionLocalCommands.route(answer[0], "Олег");
            if (routed == null || !routed.startsWith(answer[1])) wrong.add("«" + answer[0] + "» -> " + routed);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aBanWithNoOrderBesideItDropsTheDig(GameTestHelper h) {
        String[][] cases = {{"не копай уголь", "k4"}, {"не копай всю руду", "i4 k4"}, {"не добудь всю руду", "i4 k4"}, {"не добудь всё железо", "i4"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = said(c[0], c[1]);
            if (!reply.actions().isEmpty() || !reply.text().startsWith("Копать не начинаю.") || OpenRouterClient.wordsRefused(c[0], true, reply))
                wrong.add("«" + c[0] + "» -> " + reply);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The counts are those the phrase had without an order for all; the model can not send «всё». */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void everyOtherPhraseKeepsTheModelsPlan(GameTestHelper h) {
        String[][] cases = {{"добудь всё железо из сундука", "i4", "i16"}, {"добудь все железо, всего 5", "i4", "i5"},
                {"добудь железо для кузницы", "i4", "i4"}, {"накопай железа на все железные инструменты", "i4", "i16"},
                {"добудь все железо, чуток оставь", "i4", "i16"}, {"всю руду копаем?", "i4 k4", "i4 k4"},
                {"у меня только уголь, добудь железо", "i4 k4", "i4 k4"}, {"добудь железо и оставь в сундуке", "i4", "i4"},
                {"добудь всю руду, только железо", "i4 k4", "i4 k4"},
                {"добудь пять железа и всю медь", "i5 c4", "i5 c4"}, {"добудь всё железо и три золота", "i4 g3", "i4 g3"}, {"добудь все железо и весь уголь, потом вернись", "i4 k4", "i4 k4"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = said(c[0], c[1]);
            if (!reply.actions().equals(plan(c[2]))) wrong.add("«" + c[0] + "» -> " + reply);
        }
        for (String all : new String[] {"mine_ore\",\"item\":\"minecraft:iron_ore", "fill_bucket\",\"item\":\"minecraft:water_bucket"}) {
            try {
                CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"" + all + "\",\"count\":" + PlannedAction.ALL_CARRIED + "}]"));
                wrong.add("the model sent «всё»: " + all);
            } catch (RuntimeException expected) { }
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The reviewer's scene: «уголь оставь на потом» and the model's four iron, four coal. Not one coal block leaves the wall. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anOreLeftForLaterStaysInTheWall(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> iron = face(h, 2, 2, 11, 18), coal = face(h, Blocks.COAL_ORE, 3, 3, 11, 18);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        String said = "добудь всю руду, уголь оставь на потом";
        String routed = CompanionLocalCommands.route(said, "Олег");
        List<PlannedAction> steps = routed != null ? CompanionLocalCommands.actions(routed) : said(said, "i4 k4").actions();
        if (!steps.isEmpty()) run(h, companion, steps);
        h.runAfterDelay(400, () -> {
            h.assertTrue(coal.stream().allMatch(ore -> h.getBlockState(ore).is(Blocks.COAL_ORE)) && count(companion, Items.COAL) == 0, "Coal was dug: " + steps);
            h.assertTrue(iron.stream().allMatch(ore -> h.getBlockState(ore).is(Blocks.IRON_ORE)), "Dug before the answer: " + steps);
            h.succeed();
        });
    }

    /**
     * «Всю руду, кроме угля» with only iron and coal in sight: all the iron and not one coal, and no iron pickaxe made of his
     * ingots for the gold or diamonds that are not there.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anOreExceptedStaysAndNoPickaxeIsMadeForWhatIsNotThere(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> iron = face(h, 2, 2, 11, 18), coal = face(h, Blocks.COAL_ORE, 3, 3, 11, 18);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        companion.setItem(1, new ItemStack(Items.STICK, 2));
        companion.setItem(2, new ItemStack(Items.CRAFTING_TABLE));
        String routed = CompanionLocalCommands.route("добудь всю руду, кроме угля", "Олег");
        h.assertTrue(routed != null && routed.startsWith(WHOLE), "Not a direct order: " + routed);
        var plan = run(h, companion, CompanionLocalCommands.actions(routed));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(iron.stream().allMatch(ore -> h.getBlockState(ore).isAir()) && count(companion, Items.RAW_IRON) == 8, "Iron left: " + report);
            h.assertTrue(coal.stream().allMatch(ore -> h.getBlockState(ore).is(Blocks.COAL_ORE)) && count(companion, Items.COAL) == 0, "Coal dug: " + report);
            h.assertTrue(count(companion, Items.IRON_PICKAXE) == 0 && count(companion, Items.IRON_INGOT) == 3, "A pickaxe for nothing: " + report);
        });
    }

    private static java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity companion, List<PlannedAction> steps) {
        return CompanionPlanRunner.run(steps, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-mine-said", () -> false));
    }

    /** The reply to the player's words when the model answered them with this plan. */
    private static CompanionReply said(String said, String modelPlan) {
        return CompanionPlanRequirements.apply(said, new CompanionReply("ок", plan(modelPlan)));
    }

    private static List<PlannedAction> plan(String steps) {
        return Arrays.stream(steps.split(" ")).map(step -> {
            String count = step.substring(1);
            String ore = switch (step.charAt(0)) {
                case 'k' -> "coal";
                case 'i' -> "iron";
                case 'c' -> "copper";
                case 'l' -> "lapis";
                case 'g' -> "gold";
                case 'r' -> "redstone";
                case 'd' -> "diamond";
                case 'e' -> "emerald";
                default -> "quartz";
            };
            return new PlannedAction("mine_ore", 0, count.isEmpty() ? PlannedAction.ALL_CARRIED : Integer.parseInt(count), "minecraft:" + ore + "_ore");
        }).toList();
    }
}
