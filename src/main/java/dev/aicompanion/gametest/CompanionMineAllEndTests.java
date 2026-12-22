package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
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
import java.util.concurrent.CompletableFuture;

import static dev.aicompanion.gametest.CompanionMineAllTests.*;

/** How an order for all the ore ends when something on its way fails or is put aside (ticket 52); the scenes of {@link CompanionMineAllTests}. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineAllEndTests {
    /** The iron pickaxe breaks, the furnace stage for another fails and Silk Touch left no raw gold: the order still ends, once. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aFailedFurnaceStageOfAnOrderForAllEndsIt(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, Blocks.GOLD_ORE, 2, 2, 14, 19);
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 2);
        worn.enchant(h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
        companion.setItemSlot(EquipmentSlot.MAINHAND, worn);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 3));
        h.assertTrue(companion.startWork("mine_ore", "gold", PlannedAction.ALL_CARRIED).success(), "Order for all the gold not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.startsWith("Добыл 2 блока «золотая руда»") && said.contains("Кирки не осталось"), "Result: " + said);
        });
    }

    /** No iron for the pickaxe of the gold: that kind gave nothing, the coal after it is still dug. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aKindWithNoPickaxeForItDoesNotStopTheNextOne(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> coal = face(h, Blocks.COAL_ORE, 2, 2, 14, 16);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var plan = plan(h, companion, all("gold"), all("coal"));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(!report.contains("План остановлен") && report.contains("Добыл 3 блока «угольная руда»"), "Report: " + report);
            h.assertTrue(coal.stream().allMatch(ore -> h.getBlockState(ore).isAir()), "Coal left");
            String heard = CompanionDialogue.summarize(List.of(all("gold"), all("coal")), report);
            h.assertTrue("Готово, накопал угля: 3 блока руды. Больше доступной рядом нет. Для золота нужна железная кирка, а железа я не набрал.".equals(heard), "Heard: " + heard);
        });
    }

    /** A resumed plan that fails before its ore step: what that step had mined is not counted into a later order. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void theCountPutAsideDoesNotOutliveItsPlan(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 2, 2, 11, 21);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        List<CompletableFuture<String>> resumed = new ArrayList<>();
        long[] again = {-1};
        int[] left = {0};
        h.onEachTick(() -> {
            if (resumed.isEmpty()) {
                if (count(companion, Items.RAW_IRON) < 2 || !companion.parkWork(true)) return;
                companion.deferPlan(List.of(new PlannedAction("smelt_items", 0, 1, "minecraft:raw_gold"), all("iron")), companion.planDeferToken());
                resumed.add(link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-mine-all-stale", () -> false));
            } else if (again[0] < 0 && resumed.getFirst().isDone() && !companion.isWorking()) {
                left[0] = (int) ores.stream().filter(ore -> h.getBlockState(ore).is(Blocks.IRON_ORE)).count();
                if (companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success()) again[0] = companion.activeWorkId();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(again[0] >= 0, "The new order not given yet");
            done(h, companion);
            h.assertTrue(resumed.getFirst().join().contains("План остановлен"), "The resumed plan did not fail: " + resumed.getFirst().join());
            CompanionActionResult result = companion.workResult(again[0]);
            h.assertTrue(result != null && result.message().startsWith("Добыл " + left[0] + " блок"), left[0] + " were left | " + result);
        });
    }

    /** The bag is full down in the pit and the stone of the stair out does not fit: the order for all ends where he stands, done. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aStairOutThatDoesNotFitEndsAnOrderForAll(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 8; x <= 24; x++) for (int z = 8; z <= 24; z++) for (int y = 1; y < SURFACE; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 20; x <= 21; x++) for (int y = 3; y < SURFACE; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.AIR);
        h.setBlock(new BlockPos(22, 3, 20), Blocks.COAL_ORE);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 19, SURFACE, 20);
        bind(h, companion);
        companion.setFollowing(false);
        // The player is away: beside him the order would not look for a way out of the pit.
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        var away = h.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, SURFACE, 2.5));
        player.teleportTo(away.x, away.y, away.z);
        companion.setItem(0, new ItemStack(Items.COAL, 63));
        // Room for the one stone over the coal, none for the stone of a stair.
        companion.setItem(1, new ItemStack(Items.COBBLESTONE, 63));
        for (int slot = 2; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "coal", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        long id = companion.activeWorkId();
        // The order began on the surface; he is at the coal in the pit, as after a drop into it.
        h.runAfterDelay(2, () -> companion.moveTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(21.5, 3, 20.5))));
        h.succeedWhen(() -> {
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && result.message().startsWith("Добыл 1 блок «угольная руда»")
                    && result.message().contains("Наверх пока не выбрался"), "Result: " + result);
            // Ended at the first stair that did not fit, not after trying every side and step.
            h.assertTrue(pitSteps(companion) == 1, "Stair steps tried: " + pitSteps(companion));
        });
    }

    /** A vein that runs below the depth of the look is not followed there. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void anOrderForAllFollowsAVeinNoDeeperThanItsLook(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> vein = face(h, 1, 3, 16, 16);
        // The order begins twelve up, on a stair down to the ground: the look ends at y = 3, and from down there the vein could be followed on.
        for (int down = 0; down < 11; down++) for (int y = 1; y <= 11 - down; y++) h.setBlock(new BlockPos(16, y, 16 - down), Blocks.BEDROCK);
        companion.moveTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(16.5, 12, 16.5)));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.startsWith("Добыл 1 блок «железная руда»"), "Result: " + said);
            h.assertTrue(h.getBlockState(vein.get(0)).is(Blocks.IRON_ORE) && h.getBlockState(vein.get(1)).is(Blocks.IRON_ORE), "Followed below the look: " + said);
        });
    }

    /** The limit on wood trips is for tries in a row: a pickaxe in hand starts it anew, or a long order for all ends «no pickaxe» among trees. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aPickaxeInHandStartsTheWoodTripsOfAnOrderForAllAnew(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, 2, 2, 14, 16);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        setWork(companion, "woodAttempts", 2);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(Integer.valueOf(0).equals(work(companion, "woodAttempts")), "Wood trips still counted: " + work(companion, "woodAttempts"));
        });
    }

    private static int pitSteps(CompanionEntity companion) {
        try {
            var mining = work(companion, "oreMining");
            var field = mining.getClass().getDeclaredField("pitSteps"); field.setAccessible(true);
            return field.getInt(mining);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void setWork(CompanionEntity companion, String name, int value) {
        try {
            var work = CompanionEntity.class.getDeclaredField("work"); work.setAccessible(true);
            var field = work.get(companion).getClass().getDeclaredField(name); field.setAccessible(true);
            field.setInt(work.get(companion), value);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** PR #472, third review: the player's limit holds whatever number the model gave; a number that cannot be placed is asked back. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aLimitOfThePlayerIsNeverAll(GameTestHelper h) {
        String iron = "{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}";
        List<String> wrong = new ArrayList<>();
        // The model's number, what he said, what is left.
        for (String said : new String[]{"но не больше 5 блоков|4|5", "5 блоков хватит|4|5", "максимум 5|4|5", "не больше 5|40|5", "хватит пяти|1|5",
                "5 уж точно не больше|4|0", "тридцати хватит|4|30", "в радиусе 4 блоков|4|0", "за 10 блоков|10|0", "в 4 блоках|4|0",
                "ни одного не оставляй|4|0", "ни одной не пропусти|4|0", "ни одного блока не оставляй|4|0",
                "минимум 5|4|0", "хотя бы 5 блоков|4|0", "не меньше 5|4|0", "y 12|4|0", "на слое 12 только|4|0", "на высоте 12 блоков|4|0", "не выше 5 блоков|4|0",
                "ниже 5 блоков|4|0", "глубже 5 не надо|4|0", "в пределах 20 блоков|4|0", "не отходи больше 20 блоков|4|0", "не уходи дальше 20 блоков|4|0",
                "копай до 20|4|0", "на 100, 64, 200|4|0", "пока я тут один|1|0", "возле дома 3|4|0", "в шахте 2|4|0", "там 5 блоков|4|0",
                "у меня 5 железа|4|0", "и немного угля|4|0", "немного подожди|4|0", "половину отдай мне|4|0", "за один раз|1|0", "там 3 паука|4|0",
                "5 мин|4|0", "на два нагрудника|2|0", "найди 2 коровы|4|0", "5 свечей|4|0",
                "5|4|5", "железа 5|4|5", "5 штук|4|5", "мне нужно 5|4|5",
                "мне нужно на 2 кирки|4|0", "мне надо сделать 2 кирки|4|0", "нужно 2 нагрудника|4|0", "хватит на 2 кирки|4|0", "только возьми 2 факела|4|0",
                "только на 16 слое|4|0", "до 20 слоя|4|0", "не уходи далеко, максимум 20 блоков|4|0", "на 20 блоков не отходи|4|0", "осталось 5 слитков|4|0",
                "не бери больше 5|4|5", "больше 5 не бери|4|5", "около 10|4|10", "ну 10|4|10", "когда будет 10, остановись|4|10", "5 железа на кирку и меч|4|5",
                "пары хватит|4|2"}) {
            String[] c = said.split("\\|");
            int expected = c[2].equals("0") ? PlannedAction.ALL_CARRIED : Integer.parseInt(c[2]);
            // «Уж точно не больше» leaves the number unplaced: any answer but «all» is right.
            if (said.startsWith("5 уж")) {
                var steps = CompanionMineAllTests.modelPlan("добудь всё железо, " + c[0], "[" + iron + "]");
                if (steps.stream().anyMatch(step -> step.count() == PlannedAction.ALL_CARRIED)) wrong.add("«" + c[0] + "» -> " + steps);
            } else CompanionMineAllTests.exact("добудь всё железо, " + c[0], Integer.parseInt(c[1]), expected, wrong);
        }
        for (String[] c : new String[][]{{"добудь всё железо, потом добудь 4 блока угля", "0 4"}, {"добудь всё железо, потом добудь 4 штуки угля", "0 4"},
                {"добудь всё железо и 4 блока угля", "0 4"}, {"добудь всё железо в радиусе 4 блоков и 4 угля", "0 4"}}) {
            var steps = CompanionMineAllTests.modelPlan(c[0], "[" + iron + "," + iron.replace("iron_ore", "coal_ore") + "]");
            String counts = steps.stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[1])) wrong.add("«" + c[0] + "» -> " + steps);
        }
        // Which of two ores the number is of: {said, the other ore, its count of the model, what is left of both}.
        for (String[] c : new String[][]{{"добудь всё железо и угля 5", "coal", "5", "0 5"}, {"добудь всё железо и золото, но золота не больше 5", "gold", "5", "0 5"},
                {"добудь всю руду, но угля только 5", "coal", "4", "0 5"}}) {
            var steps = CompanionMineAllTests.modelPlan(c[0], "[" + iron + "," + iron.replace("iron_ore", c[1] + "_ore").replace(":4}", ":" + c[2] + "}") + "]");
            String counts = steps.stream().map(step -> String.valueOf(step.count())).collect(java.util.stream.Collectors.joining(" "));
            if (!counts.equals(c[3])) wrong.add("«" + c[0] + "» -> " + steps);
        }
        // Nothing to restore the amount from: he is asked and nothing runs, not even a placement read from the words.
        for (String tail : new String[]{"кроме 5", "кроме последних 5", "оставь мне 5", "5 не трогай", "но немного", "половину хватит",
                "пять шесть штук", "15 20 блоков хватит", "5 хватит, нет, 7 хватит", "кроме 5 и поставь сундук"}) {
            var reply = CompanionPlanRequirements.apply("добудь всё железо, " + tail,
                    new CompanionReply("ок", CompanionPlanCodec.parsePlan(JsonParser.parseString("[" + iron + "]"))));
            if (!reply.actions().isEmpty() || !reply.text().startsWith("Не понял, сколько")) wrong.add("«" + tail + "» -> " + reply.actions());
            // His question is not the model's words: an order answered by it is not refused.
            else if (dev.aicompanion.client.OpenRouterClient.wordsRefused("добудь всё железо, " + tail, true, reply)) wrong.add("«" + tail + "»: the question is lost");
        }
        // A thing not known here is the plan's other step's; and the two answers the question asks for run with no model.
        var candles = CompanionMineAllTests.modelPlan("добудь всё железо и 5 свечей", "[" + iron + ",{\"action\":\"craft_item\",\"item\":\"minecraft:candle\",\"count\":5}]");
        if (candles.size() != 2 || candles.getFirst().count() != PlannedAction.ALL_CARRIED) wrong.add("candles -> " + candles);
        for (String[] answer : new String[][]{{"добудь 5 железа", "companion work mine_ore 5 minecraft:iron_ore"},
                {"добудь всё железо", "companion work mine_ore 0 minecraft:iron_ore"}}) {
            String route = CompanionLocalCommands.route(answer[0], "Олег");
            if (!answer[1].equals(route)) wrong.add("«" + answer[0] + "» -> " + route);
        }
        var water = CompanionMineAllTests.modelPlan("набери всю воду в 3 ведра", "[{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":1}]");
        if (!water.equals(List.of(new PlannedAction("obtain_item", 0, 3, "minecraft:water_bucket")))) wrong.add("three buckets -> " + water);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }
}
