package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** What he says at the end of a plan of several steps (ticket 222). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFinalPhraseTests {
    private static final String IRON = " «железная руда»: в сумке прибавилось 1 «Рудное железо».", COAL = " «угольная руда»: в сумке прибавилось 1 «Уголь».",
            NO_IRON = " Больше доступной руды «железная руда» рядом нет.", NO_COAL = " Больше доступной руды «угольная руда» рядом нет.", BAG = " В сумке: 3 Палка.",
            STOP = "План остановлен: ", NOT_DONE = "\nНе выполнено: добыть железо";

    /** «Наруби 48 дерева» runs in steps of 16: the player hears all 48, not the first step. */
    @GameTest(template = "empty")
    public static void woodCutInStepsIsCountedWhole(GameTestHelper h) {
        String step = "Закончил сбор: срубил 16 брёвен (цель была 16). Текущее дерево закончил. У меня в сумке: 16 Oak Log.";
        says(h, plan("gather_wood 48"), String.join("\n", step, step, step.replace("срубил 16", "срубил 17")), "Набрал 49 брёвен. Возвращаюсь.");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void eachOreOfTheOrderIsNamed(GameTestHelper h) {
        says(h, plan("mine_ore iron 5", "mine_ore coal 3"), "Добыл 5 блоков" + IRON + BAG + "\nДобыл 3 блока" + COAL + BAG, "Готово, накопал железа и угля: 8 блоков руды.");
        says(h, plan("mine_ore iron 20"), "Добыл 16 блоков" + IRON + BAG + "\nДобыл 4 блока" + IRON + BAG, "Готово, накопал железа: 20 блоков руды.");
        // The stone of the same plan is no iron.
        says(h, plan("mine_ore iron 5", "gather_stone 10"), "Добыл 5 блоков" + IRON + BAG + "\nДобыл 10 блоков камня." + BAG, "Готово, накопал железа: 5 блоков руды.");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void eachAnimalOfTheOrderIsNamed(GameTestHelper h) {
        String cows = "Готово, добыл 2 коровы: в сумке прибавилось 3 «Сырая говядина».", pigs = "Готово, добыл 3 свиньи: в сумке прибавилось 5 «Сырая свинина».";
        says(h, plan("hunt_animals cow 2", "hunt_animals pig 3"), cows + "\n" + pigs, "Готово, добыл 2 коровы и 3 свиньи.");
        says(h, plan("hunt_animals cow 2", "hunt_animals pig 3", "smelt_items meat 1"), cows + "\n" + pigs + "\nПереплавил 8.", "Готово, добыл 2 коровы и 3 свиньи и пожарил мясо.");
        says(h, plan("hunt_animals cow 18", "hunt_animals pig 3"), cows.replace("2 коровы", "16 коров") + "\n" + cows + "\n" + pigs, "Готово, добыл 18 коров и 3 свиньи.");
        h.succeed();
    }

    /** «Добудь 40 железа» that runs out on the third step: 37 of 40, not the 5 of 8 of that step. */
    @GameTest(template = "empty")
    public static void anOreOrderCutShortIsCountedWhole(GameTestHelper h) {
        String full = "Добыл 16 блоков" + IRON + BAG + "\n";
        var forty = plan("mine_ore iron 40");
        says(h, forty, full + full + STOP + "Добыл 5 из 8 блоков" + IRON + NO_IRON + BAG, "Накопал только 37 из 40 — больше железа рядом не нашёл.");
        says(h, forty, full + full + STOP + "Добыл 0 из 8 блоков" + IRON + NO_IRON + BAG, "Накопал только 32 из 40 — больше железа рядом не нашёл.");
        says(h, forty, full + STOP + "Добыл 5 из 16 блоков" + IRON + NO_IRON + BAG + NOT_DONE, "Накопал только 21 из 40 — больше железа рядом не нашёл.");
        says(h, forty, STOP + "Добыл 0 из 16 блоков" + IRON + NO_IRON + BAG + NOT_DONE, "Не нашёл железа поблизости.");
        // Flint goes in steps of 8, and its step has words of its own.
        says(h, plan("gather_loose flint 8", "gather_loose flint 8"), "Добыча кремня завершена: выпало 8 кремня." + BAG + "\n" + STOP + "Выпало 3 из 8 кремня: время вышло. Попроси ещё раз.",
                "Кремня выпало только 11 из 16: время вышло. Попроси ещё раз.");
        // The ore a craft needed was no order of the player: the numbers stay those of its step.
        says(h, plan("obtain_item iron_helmet 1"), "Добыл 3 блока" + IRON + BAG + "\n" + STOP + "Добыл 1 из 2 блоков" + IRON + NO_IRON + BAG, "Накопал только 1 из 2 — больше железа рядом не нашёл.");
        h.succeed();
    }

    /** The second kind fell short: what the first one gave is said too. */
    @GameTest(template = "empty")
    public static void whatTheOtherKindGaveIsSaidWithTheFailure(GameTestHelper h) {
        var ores = plan("mine_ore iron 5", "mine_ore coal 3");
        String iron = "Добыл 5 блоков" + IRON + BAG + "\n" + STOP;
        says(h, ores, iron + "Добыл 1 из 3 блоков" + COAL + NO_COAL + BAG, "Накопал железа: 5 блоков руды, а угля только 1 из 3 — больше угля рядом не нашёл.");
        says(h, ores, iron + "Добыл 0 из 3 блоков" + COAL + NO_COAL + BAG, "Накопал железа: 5 блоков руды. Не нашёл угля поблизости.");
        var animals = plan("hunt_animals cow 2", "hunt_animals pig 3");
        String cows = "Готово, добыл 2 коровы: в сумке прибавилось 3 «Сырая говядина».\n" + STOP, none = " В пределах 48 блоков свиней больше не нашёл.";
        says(h, animals, cows + "Добыл 1 свинью из 3: в сумке прибавилось 1 «Сырая свинина»." + none, "Добыл только 2 коровы и 1 свинью — больше рядом не нашёл.");
        says(h, animals, cows + "Никого не добыл из 3." + none, "Добыл только 2 коровы — больше рядом не нашёл.");
        h.succeed();
    }

    /** The same with the lines the work itself writes: both iron ores, and one coal where three were ordered. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void ironDugAndCoalThatRanOutAreBothSaid(GameTestHelper h) {
        CompanionEntity c = CompanionMineAllTests.flat(h);
        CompanionMineAllTests.wall(h);
        CompanionMineAllTests.face(h, Blocks.IRON_ORE, 2, 2, 14, 15);
        CompanionMineAllTests.face(h, Blocks.COAL_ORE, 2, 2, 17, 17);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var steps = plan("mine_ore iron 2", "mine_ore coal 3");
        var played = play(h, c, steps);
        h.succeedWhen(() -> {
            h.assertTrue(played.isDone() && !played.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            says(h, steps, played.join().report(), "Накопал железа: 2 блока руды, а угля только 1 из 3 — больше угля рядом не нашёл.");
        });
    }

    private static void says(GameTestHelper h, List<PlannedAction> steps, String report, String expected) {
        String said = CompanionDialogue.summarize(steps, report);
        h.assertTrue(expected.equals(said), "Said: " + said + " | " + report);
    }

    /** Steps as the model writes them («action item count», the item without «minecraft:»), through its codec. */
    private static List<PlannedAction> plan(String... steps) {
        return CompanionPlanCodec.parsePlan(JsonParser.parseString(Stream.of(steps).map(step -> step.split(" ")).map(part -> "{\"action\":\"" + part[0] + "\",\"count\":" + part[part.length - 1]
                + (part.length < 3 ? "" : ",\"item\":\"minecraft:" + part[1] + "\"") + "}").collect(java.util.stream.Collectors.joining(",", "[", "]"))));
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> play(GameTestHelper h, CompanionEntity c, List<PlannedAction> steps) {
        return CompanionPlanRunner.run(steps, new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-final-phrase", () -> false));
    }
}
