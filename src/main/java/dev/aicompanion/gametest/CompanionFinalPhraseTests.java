package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** What he says at the end of a plan of several steps, and what he hands over by a plan of the model (ticket 222). */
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
        says(h, plan("gather_wood 32"), String.join("\n", step, step.replace("срубил 16", "срубил 17")), "Набрал 33 бревна. Возвращаюсь.");
        String all = "Доступного дерева больше не нашёл. Давай поищем в другом месте.", none = "План остановлен: Сбор завершён: в пределах 48 блоков не нашёл доступных деревьев.";
        says(h, plan("gather_wood 48"), String.join("\n", step, step, "План остановлен: Сбор завершён раньше цели: срубил 5 из 16 брёвен; рядом больше нет доступных брёвен. У меня в сумке: 37 Oak Log."),
                "Набрал 37 брёвен из 48. " + all);
        says(h, plan("gather_wood 48"), String.join("\n", step, none), "Набрал 16 брёвен из 48. " + all);
        says(h, plan("gather_wood 16"), none, all);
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
        String cut = "Добыл 1 корову из 3: в сумке прибавилось 3 «Сырая говядина». В пределах 32 блоков коров больше не нашёл.\nПереплавил 3.";
        says(h, plan("hunt_animals cow 3", "smelt_items meat 1"), cut, "Добыл 1 корову из 3 и пожарил мясо.");
        says(h, List.of(new PlannedAction("hunt_animals", 0, 3, "food"), new PlannedAction("smelt_items", 0, 1, "minecraft:meat")), cut, "Готово, добыл 1 корову и пожарил мясо.");
        h.succeed();
    }

    /** Stone and sand go in steps of 64: «добудь 128 камня» that runs out is told by the 128, and two whole steps of sand are one number. */
    @GameTest(template = "empty")
    public static void stoneAndSandInStepsAreCountedWhole(GameTestHelper h) {
        var stone = plan("gather_stone 64", "gather_stone 64");
        String done = "Добыл 64 блоков камня." + BAG, cut = "План остановлен: Добыл %d из 64. Проверил доступные выходы камня в пределах 32 блоков.";
        says(h, stone, done + "\n" + cut.formatted(10), "Накопал только 74 из 128 камня — больше безопасного камня рядом не нашёл.");
        says(h, stone, done + "\n" + cut.formatted(0), "Накопал только 64 из 128 камня — больше безопасного камня рядом не нашёл.");
        says(h, stone, cut.formatted(40), "Накопал только 40 из 128 камня — больше безопасного камня рядом не нашёл.");
        says(h, stone, cut.formatted(0), "Камня не добыл — не нашёл, как безопасно к нему подобраться.");
        says(h, plan("gather_stone 64"), cut.formatted(10), "Накопал только 10 из 64 камня — больше безопасного камня рядом не нашёл.");
        var sand = plan("gather_loose sand 64", "gather_loose sand 64");
        String dug = "Добыча песка завершена: добыл 64 блоков." + BAG;
        says(h, sand, dug + "\n" + dug, "Готово, накопал песка: 128. Возвращаюсь.");
        says(h, sand, dug + "\nПлан остановлен: Нашёл только 10 из 64 блоков песка поблизости. Отведи меня от воды к открытому участку песка и попроси снова.",
                "Накопал только 74 из 128 песка — больше безопасного участка рядом не нашёл.");
        says(h, plan("gather_loose sand 64", "gather_loose gravel 10"), dug + "\nДобыча гравия завершена: добыл 10 блоков." + BAG, "Готово, накопал песка: 64, гравия: 10. Возвращаюсь.");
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

    /** «Сделай ещё одну кирку» right after the first is refused as a repeat: he says so, not «Кирка готова». */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aPickaxeRefusedAsARepeatIsNotSaidToBeReady(GameTestHelper h) {
        Scene s = scene(h, Items.IRON_INGOT, 6, Items.STICK, 4);
        var one = CompanionPlanRequirements.apply("сделай железную кирку", reply("craft_item iron_pickaxe 1")).actions();
        var more = CompanionPlanRequirements.apply("сделай ещё одну железную кирку", reply("craft_item iron_pickaxe 1")).actions();
        var played = play(h, s.c(), one).thenCompose(first -> play(h, s.c(), more));
        h.succeedWhen(() -> {
            ends(h, s, played, Items.IRON_PICKAXE, 1, 0);
            String said = CompanionDialogue.summarize(more, played.join().report());
            h.assertTrue(said.contains("только что сделал") && said.contains("не делаю") && !said.contains("готова"), "Said: " + said);
        });
    }

    @GameTest(template = "empty")
    public static void whatElseThePlanDidIsSaidWithTheRefusal(GameTestHelper h) {
        String again = "» я только что сделал, она у меня. Ещё одну не делаю — если нужна вторая, попроси отдельно чуть позже.", pickaxe = "«" + name("stone_pickaxe") + again,
                sword = "Скрафтил 1 " + name("stone_sword") + ".", both = "«" + name("stone_pickaxe") + "», «" + name("stone_axe") + "» я только что сделал, они у меня. Ещё раз не делаю";
        says(h, plan("craft_item stone_pickaxe 1", "craft_item stone_sword 1"), pickaxe + "\n" + sword, "Меч готов. " + pickaxe);
        says(h, plan("craft_item stone_pickaxe 1", "give_items cobblestone 5"), pickaxe + "\nБросил тебе 5 «Булыжник» — подбери у ног.", "Бросил тебе 5 «Булыжник» — подбери у ног. " + pickaxe);
        String said = CompanionDialogue.summarize(plan("craft_item stone_pickaxe 1", "craft_item stone_axe 1", "equip_item stone_axe 1"),
                pickaxe + "\n" + pickaxe.replace(name("stone_pickaxe"), name("stone_axe")) + "\nУже экипирован: " + name("stone_axe"));
        h.assertTrue(said.startsWith(both), "Said: " + said);
        h.succeed();
    }

    /** «Себе», then «мне» by the model's plan: the hand-over added to it is of a new pickaxe, his own stays with him. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aPickaxeForThePlayerByTheModelsPlanIsANewOne(GameTestHelper h) {
        oneEach(h, Items.IRON_PICKAXE, "сделай мне железную кирку", reply("craft_item iron_pickaxe 1"), Items.IRON_INGOT, 6, Items.STICK, 4);
    }

    /** The model's own hand-over, in words that name no craft, and of a thing that is no tool. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aShieldTheModelHandsOverIsANewOne(GameTestHelper h) {
        oneEach(h, Items.SHIELD, "мне нужен ещё один щит", reply("craft_item shield 1", "give_items shield 1"), Items.IRON_INGOT, 2, Items.OAK_PLANKS, 12);
    }

    @GameTest(template = "empty")
    public static void onlyWhatThePlanMakesBeforeItIsHandedOverAsNew(GameTestHelper h) {
        for (String[] order : new String[][]{
                {"сделай себе и мне каменную кирку", "for_player", "craft_item stone_pickaxe 1"},
                {"сделай железный меч и отдай мне", "for_player", "craft_item iron_sword 1", "give_items iron_sword 1"},
                {"отдай мне свою кирку и сделай себе новую", "auto", "give_items iron_pickaxe 1", "craft_item iron_pickaxe 1"},
                {"дай мне железную кирку", "auto", "give_items iron_pickaxe 1"},
                {"сделай меч и отдай мне 3 меча", "auto", "craft_item iron_sword 1", "give_items iron_sword 3"},
                {"сделай меч и отдай мне все мечи", "auto", "craft_item iron_sword 1", "give_items iron_sword 0"},
                {"сделай доски и сундук, дай мне 4 доски", "auto", "craft_item oak_planks 12", "craft_item chest 1", "give_items oak_planks 4"}}) {
            var steps = CompanionPlanRequirements.apply(order[0], reply(java.util.Arrays.copyOfRange(order, 2, order.length))).actions();
            var gives = steps.stream().filter(step -> step.type().equals("give_items")).map(PlannedAction::slot).toList();
            h.assertTrue(gives.equals(List.of(order[1])), "«" + order[0] + "»: " + steps);
        }
        h.succeed();
    }

    /** One of the thing for himself, then the player's order: one stays, one new is given. */
    private static void oneEach(GameTestHelper h, Item made, String phrase, CompanionReply model, Item part, int parts, Item other, int others) {
        Scene s = scene(h, part, parts, other, others);
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(made).getPath();
        var order = CompanionPlanRequirements.apply(phrase, model).actions();
        var played = play(h, s.c(), plan("craft_item " + id + " 1")).thenCompose(own -> play(h, s.c(), order));
        h.succeedWhen(() -> {
            ends(h, s, played, made, 1, 1);
            says(h, order, played.join().report(), "Готово, сделал и отдал тебе.");
        });
    }

    private static void ends(GameTestHelper h, Scene s, CompletableFuture<CompanionPlanRunner.Outcome> played, Item made, int kept, int given) {
        h.assertTrue(played.isDone() && !played.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
        int got = Stream.concat(s.owner().getInventory().items.stream(), h.getLevel().getEntitiesOfClass(ItemEntity.class, s.owner().getBoundingBox().inflate(6)).stream()
                .map(ItemEntity::getItem)).filter(stack -> stack.is(made)).mapToInt(ItemStack::getCount).sum();
        h.assertTrue(CompanionMineAllTests.count(s.c(), made) == kept && got == given, "He has " + CompanionMineAllTests.count(s.c(), made) + " of " + kept
                + ", the player got " + got + " of " + given + ": " + played.join().report());
    }

    private static void says(GameTestHelper h, List<PlannedAction> steps, String report, String expected) {
        String said = CompanionDialogue.summarize(steps, report);
        h.assertTrue(expected.equals(said), "Said: " + said + " | " + report);
    }

    private static String name(String item) { return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(item))).getHoverName().getString(); }

    /** Steps as the model writes them («action item count», the item without «minecraft:»), through its codec. */
    private static List<PlannedAction> plan(String... steps) {
        return CompanionPlanCodec.parsePlan(JsonParser.parseString(Stream.of(steps).map(step -> step.split(" ")).map(part -> "{\"action\":\"" + part[0] + "\",\"count\":" + part[part.length - 1]
                + (part.length < 3 ? "" : ",\"item\":\"minecraft:" + part[1] + "\"") + "}").collect(java.util.stream.Collectors.joining(",", "[", "]"))));
    }

    private static CompanionReply reply(String... steps) { return new CompanionReply("", plan(steps)); }

    private static CompletableFuture<CompanionPlanRunner.Outcome> play(GameTestHelper h, CompanionEntity c, List<PlannedAction> steps) {
        return CompanionPlanRunner.run(steps, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-final-phrase", () -> false));
    }

    private record Scene(CompanionEntity c, ServerPlayer owner) { }

    /** He at a workbench with the parts in his bag, the player two blocks away. */
    private static Scene scene(GameTestHelper h, Item part, int parts, Item other, int others) {
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(5, 1, 6), Blocks.CRAFTING_TABLE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new BlockPos(4, 1, 4));
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(6, 1, 4));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, new ItemStack(part, parts));
        c.setItem(1, new ItemStack(other, others));
        return new Scene(c, owner);
    }
}
