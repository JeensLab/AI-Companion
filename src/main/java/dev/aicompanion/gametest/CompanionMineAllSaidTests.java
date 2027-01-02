package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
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
 * «Всю руду» and a ban of digging are taken only from a phrase of the closed form with every word of it understood: an order (R1)
 * and a ban (R2), one table each; every other phrase is left to the model's plan as it is (R3). Ores are written by letter: «k»
 * coal, «i» iron, «c» copper, «l» lapis, «g» gold, «r» redstone, «d» diamond, «e» emerald, «q» quartz; a plan «i4 k» is four iron
 * and a coal step with no count.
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
                {"добудь все алмазы, что видишь", "d"}, {"накопай все алмазы сколько есть рядом", "d"}, {"добудь всю алмазную руду и все изумруды рядом", "d e"},
                {"всю руду добудь, там лава осторожно", ALL}, {"добудь всю руду", ALL},
                {"Олег, выкопай, пожалуйста, всю руду", ALL}, {"накопай все ископаемые в пещере", ALL},
                // An exception takes only the things of its own part.
                {"добудь всю руду, кроме угля", BUT_COAL}, {"добудь всю руду кроме угля", BUT_COAL}, {"добудь всю руду, уголь не надо", BUT_COAL}, {"добудь всю руду, а уголь оставь", BUT_COAL},
                {"добудь всю руду, уголь оставь на потом", BUT_COAL}, {"добудь всю руду, не трогай уголь", BUT_COAL},
                {"добудь всю руду, не копай уголь", BUT_COAL}, {"добудь всю руду, кроме угля и меди", "i l g r d e q"},
                {"добудь всё золото, уголь не трогай", "g"}, {"добудь всё железо и медь, железо не трогай", "c"}};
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

    /** {phrase, the model's plan, what is left of it}. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aBanAloneDropsItsStepsOfTheModelsPlan(GameTestHelper h) {
        String[][] cases = {{"не копай", "i4 k4", ""}, {"не копай уголь", "k4", ""}, {"не копай всю руду", "i4 k4", ""},
                {"не добывай уголь", "i4 k4", "i4"}, {"уголь не копай", "i4 k4", "i4"}, {"не копай 5 железа", "i5 g3", "g3"},
                {"не надо добывать железо и уголь", "i k g", "g"}, {"Олег, не копай руду, пожалуйста", "i4 k4", ""},
                {"не копай медь", "i4", "i4"}, {"Олег. Не копай уголь. Спасибо.", "i4 k4", "i4"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = said(c[0], c[1]);
            // With nothing left the line is our own answer: no retry of the model and no «не понял» takes its place.
            if (!reply.actions().equals(plan(c[2])) || OpenRouterClient.wordsRefused(c[0], true, reply)
                    || c[2].isEmpty() && !reply.text().startsWith("Копать не начинаю.")
                    || String.valueOf(CompanionLocalCommands.route(c[0], "Олег")).startsWith(WHOLE))
                wrong.add("«" + c[0] + "» -> " + reply);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** The plan and its line are the model's own; the model can not send «всё». */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void everyOtherPhraseIsLeftToTheModelsPlan(GameTestHelper h) {
        // Every step has its number here, sixteen after «всё»: rules that were there before give it.
        String[][] cases = {{"добудь железо", "i4"}, {"добудь 5 железа", "i5"}, {"добудь все железо, всего 5", "i5"},
                {"добудь всё железо и три золота", "i4 g3"}, {"накопай железа на все железные инструменты", "i16"},
                {"добудь все железо, чуток оставь", "i16"}, {"добудь всё железо из сундука", "i16"}, {"собери всю руду", "i16"},
                {"всю руду копаем?", "i4 k4"}, {"добудь всю руду, уголь потом", "i4 k4"}, {"добудь всю руду, без угля", "i4 k4"},
                // An exception before the order; all the ore together with a kind of it, «эту», a bare adjective, a name, «всё» away from its thing.
                {"кроме угля добудь всю руду", "i4 k4"}, {"уголь не трогай, всю руду добудь", "i4 k4"}, {"добудь всё железо, алмаз", "i4 d4"},
                {"добудь всю руду, железо", "i16"}, {"всю руду: железо и уголь", "i4 k4"}, {"добудь всю руду (железо и уголь)", "i4 k4"},
                {"добудь всю руду — железо и медь", "i4 c4"}, {"добудь всю эту руду", "i16"}, {"добудь вон ту всю руду", "i16"},
                {"добудь всю ближайшую руду", "i16"}, {"добудь всё железное", "i16"}, {"добудь всю железную и медную руду", "i4 c4"},
                {"всё теперь добудь уголь", "k16"}, {"ладно всё добудь уголь", "k16"}, {"всё тут, добудь железо", "i16"},
                // Iron left out of an order that needs an iron pickaxe: he would dig iron for it.
                {"добудь всю руду, кроме железа", "g16"}, {"добудь всю руду, железо не трогай", "g4"}, {"не трогай железо, добудь всю руду", "g4"},
                {"добудь всё золото, железо не трогай", "g4"},
                // Any other word, and it is no ban.
                {"не копай больше 5 железа", "i5"}, {"не копай тут", "i4"}, {"не копай камень", "i4"}, {"железа не добыть", "i4"},
                {"не добыть ли нам железа", "i4"}, {"без железа не добыть алмазы, принеси железа", "i4"}, {"не копай уголь, копай железо", "i4 k4"},
                {"не копай уголь?", "k4"},
                // A thing beside the ban, over a comma or in another sentence, may be what he is to dig.
                {"всю руду, уголь не копай", "i4 k4"}, {"железо и медь, уголь не копай", "i4 c4 k4"}, {"Железо и медь. Уголь не копай.", "i4 c4 k4"},
                {"не копай уголь. Железо!", "i4 k4"}, {"не копай уголь, железо", "i4 k4"}, {"не копай, железо!", "i4"},
                // Diamonds with no word of the place or of sight right after them are not the ore in sight: the model sends him down the mine.
                {"Олег, ты тут? Добудь все алмазы", "d16"}, {"эй, ты здесь? добудь все алмазы", "d16"}, {"не стой тут, добудь все алмазы", "d16"},
                {"ты тут добудь все алмазы", "d16"}, {"добудь все алмазы, уголь тут не трогай", "d16"}, {"добудь все алмазы, в пещере не упади", "d16"},
                {"добудь тут всю алмазную руду и все изумруды", "d16 e16"},
                {"бро добудь все алмазы", "d16"}, {"быстро добудь все алмазы", "d16"}, {"все алмазы добудь", "d16"}, {"можешь добыть все алмазы?", "d16"},
                {"добудь всю алмазную руду", "d16"}, {"добудь все алмазы и золото", "d16 g16"}, {"добудь все алмазы и изумруды", "d16 e16"}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var reply = said(c[0], c[1]);
            if (!reply.actions().equals(plan(c[1])) || !reply.text().equals("ок")
                    || String.valueOf(CompanionLocalCommands.route(c[0], "Олег")).startsWith(WHOLE))
                wrong.add("«" + c[0] + "» -> " + reply + " / " + CompanionLocalCommands.route(c[0], "Олег"));
        }
        // A furnace or a bag beside the ore is another work: not taken, and the smelting of it is planned as it was.
        for (String order : new String[] {"накопай всё железо в печку", "накопай всё железо в слитки", "добудь всё железо из сумки"}) {
            String routed = CompanionLocalCommands.route(order, "Олег");
            if (routed != null && routed.startsWith(WHOLE)) wrong.add("«" + order + "» -> " + routed);
        }
        // Diamonds with no «рядом» stay the long search for them.
        String search = CompanionLocalCommands.route("добудь все алмазы", "Олег");
        if (!"companion work pursue_goal 16 find_diamonds".equals(search)) wrong.add("«добудь все алмазы» -> " + search);
        for (String all : new String[] {"mine_ore\",\"item\":\"minecraft:iron_ore", "fill_bucket\",\"item\":\"minecraft:water_bucket"}) {
            try {
                CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"" + all + "\",\"count\":" + PlannedAction.ALL_CARRIED + "}]"));
                wrong.add("the model sent «всё»: " + all);
            } catch (RuntimeException expected) { }
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /**
     * The reviewer's scene: «уголь оставь на потом» with only iron and coal in sight. All the iron, not one coal block, and no iron
     * pickaxe made of his ingots for the gold or diamonds that are not there.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anOreLeftForLaterStaysInTheWall(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> iron = face(h, 2, 2, 11, 18), coal = face(h, Blocks.COAL_ORE, 3, 3, 11, 18);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        companion.setItem(1, new ItemStack(Items.STICK, 2));
        companion.setItem(2, new ItemStack(Items.CRAFTING_TABLE));
        String routed = CompanionLocalCommands.route("добудь всю руду, уголь оставь на потом", "Олег");
        h.assertTrue(routed != null && routed.startsWith(WHOLE), "Not a direct order: " + routed);
        var plan = CompanionPlanRunner.run(CompanionLocalCommands.actions(routed),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-mine-said", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(iron.stream().allMatch(ore -> h.getBlockState(ore).isAir()) && count(companion, Items.RAW_IRON) == 8, "Iron left: " + report);
            h.assertTrue(coal.stream().allMatch(ore -> h.getBlockState(ore).is(Blocks.COAL_ORE)) && count(companion, Items.COAL) == 0, "Coal dug: " + report);
            h.assertTrue(count(companion, Items.IRON_PICKAXE) == 0 && count(companion, Items.IRON_INGOT) == 3, "A pickaxe for nothing: " + report);
        });
    }

    /** The reply to the player's words when the model answered them with this plan. */
    private static CompanionReply said(String said, String modelPlan) {
        return CompanionPlanRequirements.apply(said, new CompanionReply("ок", plan(modelPlan)));
    }

    private static List<PlannedAction> plan(String steps) {
        if (steps.isEmpty()) return List.of();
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
