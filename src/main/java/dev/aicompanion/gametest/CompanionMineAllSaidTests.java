package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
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
import java.util.List;
import java.util.stream.Collectors;

import static dev.aicompanion.gametest.CompanionMineAllTests.*;

/** What the player said against an order for all (PR #472 review): a total, a remainder to leave and an ore not to touch. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineAllSaidTests {
    /**
     * The model's plan of four iron, and four coal where the words speak of coal or of ore: «iron coal» is what is left of it,
     * 0 an order for all, «-» no such step, «ask» the question before any work.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aTotalARemainderAndAnOreNotToTouchAreKept(GameTestHelper h) {
        String[][] cases = {
                // A total said beside a limit keeps the limit.
                {"добудь все железо, но не больше 5 блоков всего", "5 -"},
                {"добудь все железо, всего не больше 5", "5 -"},
                {"добудь все железо, всего 5", "5 -"},
                {"добудь все железо, 5 блоков всего", "5 -"},
                {"добудь все железо, не больше 5 в сумме", "5 -"},
                {"добудь все железо, максимум 5 на все", "5 -"},
                {"добудь все железо и весь уголь: не больше 5 в общей сложности", "ask"},
                // One total over two ores: how to share it is his to say.
                {"добудь все железо и весь уголь, всего не больше 5 блоков", "ask"},
                {"добудь все железо и весь уголь, не больше 5 блоков всего", "ask"},
                {"всего не больше 5 блоков: все железо и весь уголь добудь", "ask"},
                {"добудь все железо и весь уголь, вместе не больше пяти", "ask"},
                {"добудь всю руду, в сумме 5 штук", "ask"},
                {"добудь все железо и уголь, всего 5", "ask"},
                {"добудь все железо и весь уголь, всего по 5 блоков", "5 5"},
                {"добудь всего 4 железа и весь уголь", "4 0"},
                // A remainder to be left, whatever the bound is called.
                {"добудь все железо, но оставь хотя бы 5", "ask"},
                {"добудь все железо, оставь минимум 5 блоков", "ask"},
                {"добудь все железо, оставь не менее пяти", "ask"},
                {"добудь все железо, оставь мне хотя бы 5", "ask"},
                {"добудь все железо, оставь, пожалуйста, не меньше 5", "ask"},
                {"добудь все железо, хотя бы 5 оставь", "ask"},
                {"добудь все железо, чтобы осталось не меньше 5", "ask"},
                {"добудь все железо, пусть хотя бы 5 останется", "ask"},
                {"добудь все железо, минимум 5 не трогай", "ask"},
                // An ore he said not to touch: its step is dropped, the rest stays all.
                {"добудь всю руду, но не трогай уголь", "0 -"},
                {"добудь всю руду кроме угля", "0 -"},
                {"добудь всю руду, без угля", "0 -"},
                {"добудь всю руду, уголь не надо", "0 -"},
                {"добудь всю руду, только не копай уголь", "0 -"},
                {"добудь всю руду, уголь не трогай", "0 -"},
                {"добудь всю руду, а уголь оставь", "0 -"},
                {"кроме угля добудь всю руду", "0 -"},
                {"накопай все, кроме угля", "0 -"},
                {"не бери уголь, выкопай всю руду", "0 -"},
                {"добудь всю руду, за исключением угольной руды", "0 -"},
                {"добудь всю руду, не трогай железо", "- 0"},
                {"добудь все железо, а не уголь", "0 -"},
                {"добудь всю руду, кроме угля и железа", "ask"},
                {"добудь всю руду, не больше 5 блоков, уголь не нужен", "5 -"},
                {"добудь все железо и уголь не трогай", "0 -"},
                // Words that only look like it.
                {"добудь всю руду, уголь не забудь", "0 0"},
                {"добудь всю руду, не только уголь", "0 0"},
                {"добудь все железо и весь уголь, уголь не надо плавить", "0 0"},
                {"добудь все железо и весь уголь, без угля не переплавить", "0 0"},
                {"добудь все железо и весь уголь, угля не нужно больше 5", "0 5"}};
        check(h, cases);
    }

    /**
     * Second review: an ore put off for later is not dug now, in whatever words; where the words do not say whether it is
     * only the order of the work or a thing to leave, he asks. Written as in {@link #aTotalARemainderAndAnOreNotToTouchAreKept}.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anOrePutOffIsNotDugNow(GameTestHelper h) {
        check(h, new String[][] {
                {"добудь всю руду, уголь оставь на потом", "0 -"},
                {"Добудь Всю Руду, Уголь Оставь На Потом", "0 -"},
                {"добудь всю руду уголь оставь на потом", "0 -"},
                {"добудь всю руду, оставь уголь на потом", "0 -"},
                {"добудь всю руду, оставь на потом уголь", "0 -"},
                {"добудь всю руду, уголь на потом", "0 -"},
                {"добудь всю руду, уголь - на потом", "0 -"},
                {"добудь всю руду, а уголь потом оставь", "0 -"},
                {"добудь всю руду, уголь отложи", "0 -"},
                {"добудь всю руду, отложи пока уголь", "0 -"},
                {"добудь всю руду, уголь подождет", "0 -"},
                {"добудь всю руду, пока не трогай уголь", "0 -"},
                {"добудь всю руду, уголь пока не трогай", "0 -"},
                {"добудь всю руду, уголь не трогай пока что", "0 -"},
                {"добудь всю руду, уголь пока не надо", "0 -"},
                {"добудь всю руду, уголь не надо пока", "0 -"},
                {"добудь всю руду, уголь пока оставь", "0 -"},
                {"добудь всю руду, кроме угля пока", "0 -"},
                {"добудь всю руду, но не уголь", "0 -"},
                {"добудь всю руду, только не уголь", "0 -"},
                {"добудь всю руду, только железо", "0 -"},
                {"добудь всю руду, но только железо.", "0 -"},
                {"добудь только все железо и весь уголь", "0 0"},
                {"добудь всю руду, не только железо", "0 0"},
                {"добудь всю руду, уголь потом", "ask"},
                {"добудь всю руду, а уголь позже", "ask"},
                {"добудь всю руду, с углем подожди", "ask"},
                {"добудь всю руду, уголь в следующий раз", "0 -"},
                {"добудь всю руду, уголь в стене оставь там", "ask"},
                {"добудь все железо, а потом весь уголь", "0 4"},
                {"добудь все железо и весь уголь, потом вернись", "0 0"},
                {"добудь все железо и весь уголь и оставь себе", "0 0"}});
    }

    /**
     * Third review: the model's number becomes «всё» only when every word of the order is known; an unknown word leaves it,
     * and an unknown word beside one of restriction is asked about. Without «всё» nothing is read at all.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void onlyAWholeUnderstoodOrderIsMadeAll(GameTestHelper h) {
        check(h, new String[][] {
                {"добудь всю руду, уголь мне не нужен", "0 -"},
                {"добудь всю руду, не трогай уголь, золото", "0 -"},
                {"добудь всю руду, уголь, золото не трогай", "0 -"},
                {"накопай все, кроме угля", "0 -"},
                {"добудь всю руду, уголь игнорируй", "ask"},
                {"добудь всю руду, помимо угля", "ask"},
                {"добудь всю руду, угля хватает", "ask"},
                {"добудь всю руду, уголь я сам добуду", "ask"},
                {"добудь всю руду, уголь трогать не надо", "ask"},
                {"добудь все железо, чуток оставь", "ask"},
                {"добудь все железо, не трогай 5", "ask"},
                {"добудь все железо, остальное не трогай", "ask"},
                {"добудь все железо, не выше 5", "ask"},
                {"добудь все железо, но не больше 5шт", "5 -"},
                {"добудь все железо, не больше 5-ти штук", "5 -"},
                {"добудь все железо, не больше восьми", "8 -"},
                {"добудь все железо, хватит и пяти", "5 -"},
                {"добудь все железо, остановись на 5", "5 -"},
                {"добудь все железо и оставь в сундуке", "0 -"},
                {"добудь все железо, потом переплавь его", "0 -"},
                {"добудь все железо, не отходи далеко", "0 -"},
                {"добудь все железо, только осторожно", "0 -"},
                {"добудь весь уголь и все железо, переплавь только железо", "0 0"},
                // Unknown words and no restriction, or no «всё»: the number is what it would be without this order.
                {"добудь все железо для кузницы", "16 -"},
                {"у меня только уголь, добудь железо", "4 4"},
                {"добудь железо и оставь в сундуке", "4 -"},
                {"я вижу только уголь, добудь алмазы", "4 4"}});
    }

    private static void check(GameTestHelper h, String[][] cases) {
        String iron = "{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}";
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            var steps = modelPlan(c[0], c[0].toLowerCase(java.util.Locale.ROOT).matches(".*(уг[ол]|руд).*") ? "[" + iron + "," + iron.replace("iron", "coal") + "]" : "[" + iron + "]");
            String left = steps.isEmpty() ? "ask" : List.of("minecraft:iron_ore", "minecraft:coal_ore").stream()
                    .map(item -> steps.stream().filter(step -> step.item().equals(item)).map(step -> String.valueOf(step.count())).findFirst().orElse("-"))
                    .collect(Collectors.joining(" "));
            if (!left.equals(c[1])) wrong.add("«" + c[0] + "» -> " + left + ", not " + c[1]);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Eight iron in the wall, «не больше 5 блоков всего»: five are mined. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aLimitCalledATotalIsTheNumberMined(GameTestHelper h) {
        mined(h, "добудь все железо, но не больше 5 блоков всего", 5, 0);
    }

    /** Eight iron and eight coal, «всю руду, но не трогай уголь»: all the iron, not one coal. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anOreNotToTouchStaysInTheWall(GameTestHelper h) {
        mined(h, "добудь всю руду, но не трогай уголь", 8, 0);
    }

    /** The reviewer's scene: «уголь оставь на потом» takes all the iron and not one coal. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anOreLeftForLaterStaysInTheWall(GameTestHelper h) {
        mined(h, "добудь всю руду, уголь оставь на потом", 8, 0);
    }

    private static void mined(GameTestHelper h, String said, int iron, int coal) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 2, 2, 11, 18), dark = face(h, Blocks.COAL_ORE, 3, 3, 11, 18);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        String step = "{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}";
        List<PlannedAction> steps = modelPlan(said, said.contains("уг") ? "[" + step + "," + step.replace("iron", "coal") + "]" : "[" + step + "]");
        var plan = CompanionPlanRunner.run(steps, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-mine-said", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            long gone = ores.stream().filter(ore -> h.getBlockState(ore).isAir()).count();
            long coalGone = dark.stream().filter(ore -> h.getBlockState(ore).isAir()).count();
            h.assertTrue(gone == iron && coalGone == coal && count(companion, Items.RAW_IRON) == iron && count(companion, Items.COAL) == coal,
                    "Mined " + gone + " iron, " + coalGone + " coal: " + companion.getStoredItemsSummary());
        });
    }
}
