package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** «Дай мне кирку», «брось дерево», «кинь 4 бревна» without the model (stream 20.12: the model answered with talk and threw nothing). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGiveOrderTests {
    /** The game's Russian names of what the phrases are about; the test server runs en_us. */
    private static final Map<String, String> RU = Map.ofEntries(Map.entry("wooden_pickaxe", "Деревянная кирка"), Map.entry("stone_pickaxe", "Каменная кирка"),
            Map.entry("iron_pickaxe", "Железная кирка"), Map.entry("iron_sword", "Железный меч"), Map.entry("torch", "Факел"), Map.entry("furnace", "Печь"),
            Map.entry("bread", "Хлеб"), Map.entry("apple", "Яблоко"), Map.entry("diamond", "Алмаз"), Map.entry("stick", "Палка"), Map.entry("iron_ingot", "Железный слиток"),
            Map.entry("dirt", "Земля"), Map.entry("sand", "Песок"), Map.entry("gravel", "Гравий"), Map.entry("glass", "Стекло"), Map.entry("gunpowder", "Порох"),
            Map.entry("sugar", "Сахар"), Map.entry("leather", "Кожа"), Map.entry("paper", "Бумага"), Map.entry("cobblestone", "Булыжник"), Map.entry("stone", "Камень"),
            Map.entry("coal", "Уголь"), Map.entry("charcoal", "Древесный уголь"), Map.entry("clay", "Глина"), Map.entry("clay_ball", "Комок глины"),
            Map.entry("light", "Свет"), Map.entry("tripwire_hook", "Крюк"), Map.entry("bone", "Кость"), Map.entry("snowball", "Снежок"), Map.entry("fishing_rod", "Удочка"),
            Map.entry("leather_leggings", "Кожаные штаны"), Map.entry("iron_leggings", "Железные поножи"), Map.entry("iron_boots", "Железные ботинки"),
            Map.entry("shears", "Ножницы"), Map.entry("sea_lantern", "Морской фонарь"), Map.entry("bucket", "Ведро"), Map.entry("water_bucket", "Ведро воды"),
            Map.entry("chest", "Сундук"), Map.entry("stone_sword", "Каменный меч"), Map.entry("oak_log", "Дубовое бревно"), Map.entry("oak_wood", "Дубовая древесина"),
            Map.entry("chicken", "Сырая курица"), Map.entry("cooked_chicken", "Жареная курица"), Map.entry("oak_door", "Дубовая дверь"),
            Map.entry("white_wool", "Белая шерсть"),
            Map.entry("totem_of_undying", "Тотем бессмертия"), Map.entry("netherite_scrap", "Незеритовый лом"), Map.entry("iron_helmet", "Железный шлем"), Map.entry("map", "Чистая карта"), Map.entry("filled_map", "Карта"),
            Map.entry("ender_eye", "Око Эндера"), Map.entry("ender_pearl", "Эндер-жемчуг"), Map.entry("diamond_pickaxe", "Алмазная кирка"), Map.entry("compass", "Компас"), Map.entry("clock", "Часы"),
            Map.entry("gold_ingot", "Золотой слиток"), Map.entry("ghast_tear", "Слеза гаста"), Map.entry("melon_seeds", "Семена арбуза"));
    /** Said at once to a hand-over that waits: it promises no thing, for nobody has looked into the bag yet. */
    private static final String WAITS = "Закончу дело — посмотрю, смогу ли отдать. Нужно сразу — скажи «стой» и повтори.";

    private static String route(String phrase) {
        return CompanionLocalCommands.route(phrase, "Олег", item -> RU.getOrDefault(BuiltInRegistries.ITEM.getKey(item).getPath(), "?"), List.of(), false);
    }

    private static void gives(GameTestHelper h, String[][] table) {
        for (String[] said : table) {
            String command = route(said[0]);
            h.assertTrue(("companion work give_items " + said[1]).equals(command), "«" + said[0] + "» became " + command);
        }
        h.succeed();
    }

    private static void notGiven(GameTestHelper h, String... phrases) {
        for (String phrase : phrases) {
            String command = route(phrase);
            h.assertTrue(command == null || !command.contains("give_items"), "«" + phrase + "» became " + command);
        }
    }

    @GameTest(template = "empty")
    public static void aKindOfThingIsHandedOverByItsWord(GameTestHelper h) {
        gives(h, new String[][]{
                {"дай мне кирку", "1 pickaxe"}, {"Можешь бросить мне под ноги кирку?", "1 pickaxe"}, {"кирку дай", "1 pickaxe"},
                {"Олег, дай мне топор!", "1 axe"}, {"отдай свой меч", "1 sword"}, {"дай лопату", "1 shovel"}, {"дай мотыгу", "1 hoe"}, {"дай тяпку", "1 hoe"},
                {"дай шлем", "1 helmet"}, {"дай нагрудник", "1 chestplate"}, {"дай поножи", "1 leggings"}, {"дай штаны", "1 leggings"},
                {"дай ботинки", "1 boots"}, {"дай сапоги", "1 boots"},
                {"брось мне любой предмет", "1 spare"}, {"брось мне что-нибудь", "1 spare"}, {"кинь что нибудь", "1 spare"}, {"дай что угодно", "1 spare"},
                {"Можешь дать мне еды?", "8 food"}, {"дай еду", "8 food"}, {"дай что-нибудь поесть", "8 food"}, {"дай ка что нибудь покушать", "8 food"},
                {"дай пожрать", "8 food"}, {"дай кушать", "8 food"}, {"можно мне поесть?", "8 food"},
                {"дай мне дерево", "64 logs"}, {"Дай дерево", "64 logs"}, {"брось мне дерево", "64 logs"}, {"дай дров", "64 logs"}, {"дай древесину", "64 logs"},
                {"кинь брёвна", "64 logs"}, {"дай камень", "64 stone"}, {"дай досок", "64 planks"}, {"дай немного досок", "64 planks"},
                {"дай глину", "64 clay"}, {"четыре глины дай", "4 clay"}, {"дай 4 глины", "4 clay"}, {"дай уголь", "64 coal"}, {"дай угля", "64 coal"}});
    }

    @GameTest(template = "empty")
    public static void everyVerbAndPoliteWordReadsTheSameOrder(GameTestHelper h) {
        List<String[]> table = new ArrayList<>();
        for (String said : List.of("отдай мне кирку", "передай кирку", "подай кирку", "брось кирку", "кинь кирку", "скинь кирку",
                "подкинь кирку", "подбрось кирку", "дайте кирку", "дай-ка кирку", "дай ка кирку", "а дай мне кирку", "а, дай кирку", "мне дай кирку",
                "ты можешь дать мне кирку", "сможешь кинуть мне кирку", "дашь кирку?", "отдашь кирку", "кинешь кирку", "бросишь мне кирку", "скинешь кирку",
                "можно мне кирку", "а можешь дать кирку", "кирку дай мне", "выбрось мне кирку", "выкинь кирку под ноги", "дай сюда кирку", "дай уже кирку",
                "дай плиз кирку", "дай мне кирку пж", "дай кирку, а?", "дай кирку, спасибо", "дай лишнюю кирку", "дай запасную кирку", "дай какую-нибудь кирку",
                "дай какую нибудь кирку", "дай любую кирку", "ну дай кирку", "дай кирку, пожалуйста", "дай кирку, Олег?"))
            table.add(new String[]{said, "1 pickaxe"});
        table.add(new String[]{"верни алмазную кирку", "1 minecraft:diamond_pickaxe"});
        table.add(new String[]{"мне кинь факелов", "64 minecraft:torch"});
        table.add(new String[]{"кинь сюда факелы", "64 minecraft:torch"});
        table.add(new String[]{"дай ещё факелов", "64 minecraft:torch"});
        table.add(new String[]{"дай, пожалуйста, хлеба", "8 minecraft:bread"});
        gives(h, table.toArray(String[][]::new));
    }

    @GameTest(template = "empty")
    public static void aNumberSaidIsTheNumberHandedOver(GameTestHelper h) {
        gives(h, new String[][]{
                {"кинь 4 бревна", "4 logs"}, {"Кинь четыре дерева", "4 logs"}, {"дай пару факелов", "2 minecraft:torch"},
                {"дай стак факелов", "64 minecraft:torch"}, {"дай 5 штук факелов", "5 minecraft:torch"}, {"дай две кирки", "2 pickaxe"},
                {"дай пару ботинок", "1 boots"}, {"дай пару поножей", "1 leggings"}, {"дай пару ножниц", "1 minecraft:shears"},
                {"дай 3 железных слитка", "3 minecraft:iron_ingot"}, {"дай 1 кирку", "1 pickaxe"}});
    }

    @GameTest(template = "empty")
    public static void withNoNumberTheWordSaysHowMany(GameTestHelper h) {
        gives(h, new String[][]{
                {"дай факел", "1 minecraft:torch"}, {"дай факелы", "64 minecraft:torch"}, {"дай палку", "1 minecraft:stick"},
                {"дай алмаз", "1 minecraft:diamond"}, {"дай алмазы", "64 minecraft:diamond"}, {"дай хлеб", "1 minecraft:bread"},
                {"дай часы", "1 minecraft:clock"}, {"брось бревно", "1 logs"}, {"дай доску", "1 planks"}, {"дай хлеба", "8 minecraft:bread"}, {"дай яблоко", "1 minecraft:apple"}, {"дай яблок", "8 minecraft:apple"},
                {"дай жареную курицу", "1 minecraft:cooked_chicken"}, {"дай печку", "1 minecraft:furnace"}, {"дай каменную кирку", "1 minecraft:stone_pickaxe"},
                {"дай удочку", "1 minecraft:fishing_rod"}, {"кинь мне удочку", "1 minecraft:fishing_rod"}, {"дай морской фонарь", "1 minecraft:sea_lantern"},
                {"дай кожаные штаны", "1 minecraft:leather_leggings"}, {"дай железные штаны", "1 minecraft:iron_leggings"},
                {"дай железные сапоги", "1 minecraft:iron_boots"},
                // The thing's own name with the hyphen left out or the words turned round is still one of it.
                {"дай эндер-жемчуг", "1 minecraft:ender_pearl"}, {"дай эндер жемчуг", "1 minecraft:ender_pearl"}, {"дай слиток железный", "1 minecraft:iron_ingot"},
                // The main word of the name says how many, whatever form the others take.
                {"дай жемчуг эндера", "1 minecraft:ender_pearl"}, {"дай слиток золота", "1 minecraft:gold_ingot"}, {"дай слезу гаста", "1 minecraft:ghast_tear"},
                {"дай жемчуга эндера", "64 minecraft:ender_pearl"}, {"дай слитки золота", "64 minecraft:gold_ingot"}, {"дай слёзы гаста", "64 minecraft:ghast_tear"},
                {"дай семена арбуза", "64 minecraft:melon_seeds"},
                // Names that end as an instrumental does.
                {"дай тотем бессмертия", "1 minecraft:totem_of_undying"}, {"дай незеритовый лом", "1 minecraft:netherite_scrap"}, {"дай железный шлем", "1 minecraft:iron_helmet"},
                // What is poured or counted by the handful comes by the handful, whatever form of the word was said.
                {"дай землю", "64 minecraft:dirt"}, {"дай земли", "64 minecraft:dirt"}, {"дай песок", "64 minecraft:sand"}, {"дай гравий", "64 minecraft:gravel"},
                {"дай стекло", "64 minecraft:glass"}, {"дай порох", "64 minecraft:gunpowder"}, {"дай сахар", "64 minecraft:sugar"},
                {"дай кожу", "64 minecraft:leather"}, {"дай бумагу", "64 minecraft:paper"}, {"дай булыжник", "64 minecraft:cobblestone"},
                // «Много» is a handful and not all of it: of food he keeps something to heal himself with.
                {"дай много факелов", "64 minecraft:torch"}, {"дай побольше факелов", "64 minecraft:torch"}, {"дай много еды", "8 food"},
                {"дай все факелы", "0 minecraft:torch"}, {"отдай все брёвна", "0 logs"}, {"дай всю еду", "0 food"}, {"дай весь хлеб", "0 minecraft:bread"},
                {"дай весь уголь", "0 coal"}});
    }

    @GameTest(template = "empty")
    public static void whatIsNoPlainRequestStaysWithTheModel(GameTestHelper h) {
        notGiven(h, "дай пять", "дай мне пять минут", "дай пройти", "дай подумать", "дай совет", "дай мне совет", "дай мне минуту",
                "дай угадаю, ты принёс железо", "брось это дело", "брось его", "кинь ссылку", "скинь координаты сундука", "дай хлебу остыть",
                "Дай мне одну", "дай мне всё", "отдай все ресурсы", "дай железо", "дай мясо", "дай рыбу", "дай шерсть", "дай вещи", "дай мне инструменты",
                "дай курицу", "дай дверь", "дай мне место", "дай рецепт печи", "дай название для меча", "дай мне список предметов", "дай свет", "дай час", "дай угол",
                "дай бог здоровья", "дай леща", "дай в морду", "дай слово", "отдай честь", "подай сигнал", "брось якорь",
                "дай кирку и меч", "дай кирку и топор", "дай Васе кирку", "дай волку кость", "дай ему кирку", "вася дай кирку", "Саня, дай кирку",
                "Паша, дай меч", "мама дай еды", "зомби меч дай", "дай кирку, если найдёшь", "дай кирку когда закончишь", "дай кирку а потом копай",
                "дай кирку выкопать весь камень", "дай мне меч из сундука", "кинь кирку в лаву", "кинь дерево в сундук",
                "брось всё", "брось копать", "брось работу", "отдай мне", "И дай мне", "дай мне железные вещи", "пожарь тогда еду из сундука и дай мне",
                "Давай скушаем по одной гнилой плоти с тобой. Дай мне одну", "Дай одну курятину", "Можно мне курочку?", "бро дай кирку", "дай киркку", "дай кирук",
                "выбрось землю", "выкинь кирку", "дай 0 факелов", "дай 100 брёвен", "дай 3 нет 4 факела", "дай все 5 факелов",
                // A refusal, a correction, a quote, a later time.
                "Дай мне кирку, хотя нет, не надо.", "дай хлеба, хотя не надо", "дай кирку нет топор", "дай кирку ой топор", "дай кирку, а не, топор",
                "дай факел нет не надо", "Дай хлеба! Шучу", "Дай хлеба. Всё, уже нашёл", "дай мне хлеба попозже", "дай хлеба вечером",
                "дай мне хлеба в случае чего", "не дай кирку", "не давай кирку", "не давай ему кирку", "никому не дай меч", "не надо дай кирку",
                "он мне: дай хлеба", "я сказал дай кирку", "я же просил: дай кирку", "чат говорит дай меч", "чат пишет дай хлеба", "скажи дай хлеба",
                "он дал мне кирку", "Я говорил: «Дай мне кирку»?", "не ври, дай кирку", "ты мне не дал хлеб, дай хлеба", "мне нужна кирка", "есть кирка?",
                // «Мой» is the player's own thing, not one of his; an instrumental is what to throw with; a rod cast is fishing.
                // So does «верни» with no thing named: the pickaxe the player lent him, not any of his.
                "верни кирку", "верни мне меч", "кирку верни", "верни вещь",
                "верни мой меч", "отдай мои алмазы", "дай мне мою кирку", "кинь удочку", "брось удочку", "можешь бросить удочку", "кинь снежком",
                "кинь камнем", "кинь факелом", "кинь тотемом бессмертия", "дай мечом", "дай топором", "кинь киркой", "дай мечом каменным", "кинь кирками",
                "скинь лишнее", "дай ненужное", "выбрось мне лишнее");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theGrammarsAroundKeepTheirPhrases(GameTestHelper h) {
        h.assertTrue("companion stop".equals(route("брось рубить")), "Stop: " + route("брось рубить"));
        for (String eye : List.of("кинь око края", "кинь око эндера", "брось око эндера"))
            h.assertTrue("companion work walk_heading 0 stronghold".equals(route(eye)), "«" + eye + "» became " + route(eye));
        notGiven(h, "можешь кинуть око эндера?");
        for (String eye : List.of("кинь мне око эндера", "дай око эндера"))
            h.assertTrue("companion work give_items 1 minecraft:ender_eye".equals(route(eye)), "«" + eye + "» became " + route(eye));
        for (String water : List.of("дай воды", "дай мне ведро воды")) h.assertTrue(route(water) != null && route(water).contains("water_bucket"), water + ": " + route(water));
        h.assertTrue("companion work give_items 1 all".equals(route("отдай мне все вещи")), "All: " + route("отдай мне все вещи"));
        h.assertTrue(route("кинь саженцы в компостер") != null && route("кинь саженцы в компостер").contains("compost"), "Compost: " + route("кинь саженцы в компостер"));
        String made = route("сделай каменный меч и дай его мне");
        h.assertTrue(made != null && made.startsWith("companion work craft_item"), "Craft: " + made);
        String broken = route("сломай печку и отдай мне");
        h.assertTrue(broken != null && broken.contains("break"), "Break: " + broken);
        h.succeed();
    }

    /** The iron one of the bag goes, the stone one he holds stays. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void thePickaxeOfTheBagGoesAndHisHandStays(GameTestHelper h) {
        CompanionEntity c = scene(h, new ItemStack(Items.IRON_PICKAXE));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var told = say(h, c, "дай мне кирку");
        done(h, told, () -> {
            h.assertTrue(given(h, c, Items.IRON_PICKAXE) == 1 && given(h, c, Items.STONE_PICKAXE) == 0, "Threw: " + told.join());
            h.assertTrue(c.getMainHandItem().is(Items.STONE_PICKAXE) && carried(c, Items.IRON_PICKAXE) == 0, "Left with: " + c.getStoredItemsSummary());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void theOnlyPickaxeLeavesHisHand(GameTestHelper h) {
        CompanionEntity c = scene(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var told = say(h, c, "Можешь бросить мне под ноги кирку?");
        done(h, told, () -> h.assertTrue(given(h, c, Items.STONE_PICKAXE) == 1 && carried(c, Items.STONE_PICKAXE) == 0, told.join()));
    }

    /** Two logs of two woods for four asked: both go, each is named, and the shortage is said. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void fewerThanAskedSaysSoAndNamesEachSort(GameTestHelper h) {
        CompanionEntity c = scene(h, new ItemStack(Items.OAK_LOG), new ItemStack(Items.SPRUCE_LOG));
        var actions = CompanionLocalCommands.actions(route("кинь 4 бревна"));
        var told = play(h, c, actions);
        done(h, told, () -> {
            h.assertTrue(given(h, c, Items.OAK_LOG) == 1 && given(h, c, Items.SPRUCE_LOG) == 1, "Threw: " + told.join());
            String spoken = CompanionDialogue.summarize(actions, told.join());
            h.assertTrue(spoken.contains("1 «" + name(Items.OAK_LOG) + "», 1 «" + name(Items.SPRUCE_LOG) + "»") && spoken.contains("Больше в сумке нет."), "Said: " + spoken);
        });
    }

    /** As many as asked: nothing about a shortage. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void theNumberAskedIsThrownWithNoWordOfShortage(GameTestHelper h) {
        CompanionEntity c = scene(h, new ItemStack(Items.OAK_LOG, 6));
        var told = say(h, c, "кинь 4 бревна");
        done(h, told, () -> {
            h.assertTrue(given(h, c, Items.OAK_LOG) == 4 && carried(c, Items.OAK_LOG) == 2, "Threw: " + told.join());
            h.assertTrue(!told.join().contains("Больше"), told.join());
        });
    }

    /** No diamond: he says so, mines nothing, crafts no torch of what he has, and throws nothing. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void withNoneOfTheThingHeDoesNotGoForIt(GameTestHelper h) {
        CompanionEntity c = scene(h, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.COAL), new ItemStack(Items.STICK));
        BlockPos ore = new BlockPos(4, 1, 7);
        h.setBlock(ore, Blocks.DIAMOND_ORE);
        var told = say(h, c, "дай алмаз").thenCompose(first -> say(h, c, "дай факел").thenApply(second -> first + "\n" + second));
        long[] saidAt = {-1};
        h.succeedWhen(() -> {
            h.assertTrue(told.isDone(), "Still running: " + c.getLastTaskResult());
            if (saidAt[0] < 0) saidAt[0] = h.getTick();
            h.assertTrue(h.getTick() - saidAt[0] >= 100, "Watching what he does next");
            h.assertTrue(told.join().split("У меня нет ", -1).length == 3, "Said: " + told.join());
            h.assertTrue(!c.isWorking() && h.getBlockState(ore).is(Blocks.DIAMOND_ORE), "He went for it: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.COAL) == 1 && carried(c, Items.STICK) == 1 && carried(c, Items.TORCH) == 0 && carried(c, Items.IRON_PICKAXE) == 1,
                    "Bag: " + c.getStoredItemsSummary());
            h.assertTrue(around(h, c).isEmpty() && owner(h, c).getInventory().isEmpty(), "Something was thrown: " + told.join());
        });
    }

    /** The spoken line is the refusal itself: «нет дерева» was heard as a felling that found no tree. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theRefusalIsSpokenAsItIs(GameTestHelper h) {
        CompanionEntity c = scene(h);
        String[][] asked = {{"дай кирку", "У меня нет кирки."}, {"дай дерево", "У меня нет дерева."}, {"дай камень", "У меня нет камня."},
                {"дай досок", "У меня нет досок."}, {"дай уголь", "У меня нет угля."}, {"дай еды", "У меня нет нормальной еды."},
                {"брось любой предмет", "Лишнего у меня нет."}, {"дай факел", "У меня нет факела."}};
        List<String> spoken = new ArrayList<>();
        CompletableFuture<String> chain = CompletableFuture.completedFuture("");
        for (String[] one : asked) chain = chain.thenCompose(before -> {
            var actions = CompanionLocalCommands.actions(route(one[0]));
            return play(h, c, actions).thenApply(report -> {
                spoken.add(CompanionDialogue.summarize(actions, report));
                return report;
            });
        });
        var told = chain;
        done(h, told, () -> {
            for (int i = 0; i < asked.length; i++) h.assertTrue(asked[i][1].equals(spoken.get(i)), "«" + asked[i][0] + "» is answered «" + spoken.get(i) + "»");
        });
    }

    /** What is worn stays on him, and he says that it is on him and how to get it; what he advises works. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theChestplateHeWearsStaysOn(GameTestHelper h) {
        CompanionEntity c = scene(h);
        Map<EquipmentSlot, Item> worn = Map.of(EquipmentSlot.HEAD, Items.IRON_HELMET, EquipmentSlot.CHEST, Items.IRON_CHESTPLATE,
                EquipmentSlot.LEGS, Items.IRON_LEGGINGS, EquipmentSlot.FEET, Items.IRON_BOOTS);
        worn.forEach((slot, item) -> c.setItemSlot(slot, new ItemStack(item)));
        String[][] asked = {{"дай шлем", "сними шлем"}, {"дай штаны", "сними поножи"}, {"дай железные сапоги", "сними ботинки"}, {"дай нагрудник", "сними нагрудник"}};
        CompletableFuture<String> chain = CompletableFuture.completedFuture("");
        for (String[] one : asked) chain = chain.thenCompose(before -> {
            var actions = CompanionLocalCommands.actions(route(one[0]));
            return play(h, c, actions).thenApply(report -> {
                String spoken = CompanionDialogue.summarize(actions, report);
                h.assertTrue(("Это надето на мне, с себя не отдаю. Скажи «" + one[1] + "» и повтори.").equals(spoken), "«" + one[0] + "» is answered «" + spoken + "»");
                worn.forEach((slot, item) -> h.assertTrue(c.getItemBySlot(slot).is(item), "Took off " + item));
                h.assertTrue(around(h, c).isEmpty(), "Something was thrown: " + report);
                return report;
            });
        });
        var told = chain.thenCompose(before -> {
            command(h, c, route("сними нагрудник"));
            return say(h, c, "дай нагрудник");
        });
        done(h, told, () -> h.assertTrue(given(h, c, Items.IRON_CHESTPLATE) == 1 && c.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), told.join()));
    }

    /** With another one in the bag that one goes, and the worn one stays. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void theSpareChestplateGoesAndTheWornOneStays(GameTestHelper h) {
        CompanionEntity c = scene(h, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        var told = say(h, c, "дай нагрудник");
        done(h, told, () -> h.assertTrue(given(h, c, Items.DIAMOND_CHESTPLATE) == 1 && c.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), told.join()));
    }

    /** What sits in his left hand is his to give too: «у меня нет меча» was said with the sword in it. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void theSwordOfHisLeftHandIsGiven(GameTestHelper h) {
        CompanionEntity c = scene(h);
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_SWORD));
        var told = say(h, c, "дай меч");
        done(h, told, () -> h.assertTrue(given(h, c, Items.IRON_SWORD) == 1 && carried(c, Items.IRON_SWORD) == 0, told.join()));
    }

    /** «Любой предмет» is junk only, one of it; with no junk left everything stays. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void anyThingIsOneOfTheJunk(GameTestHelper h) {
        ItemStack[] dear = {new ItemStack(Items.DIAMOND), new ItemStack(Items.BREAD, 3), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.TORCH, 9),
                new ItemStack(Items.COAL, 4), new ItemStack(Items.CHARCOAL), new ItemStack(Items.ARROW, 7)};
        CompanionEntity c = scene(h, dear);
        c.setItem(dear.length, new ItemStack(Items.DIRT, 5));
        var told = say(h, c, "брось мне любой предмет").thenCompose(first -> {
            h.assertTrue(carried(c, Items.DIRT) == 4 && given(h, c, Items.DIRT) == 1, "One dirt: " + c.getStoredItemsSummary() + ", " + first);
            c.setItem(dear.length, ItemStack.EMPTY);
            return say(h, c, "дай что-нибудь");
        });
        done(h, told, () -> {
            h.assertTrue(told.join().contains("Лишнего у меня нет."), told.join());
            for (ItemStack kept : dear) h.assertTrue(carried(c, kept.getItem()) == kept.getCount() && given(h, c, kept.getItem()) == 0, "Threw " + kept);
        });
    }

    /** Dug clay is balls in the bag. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void clayInBallsIsHandedOver(GameTestHelper h) {
        CompanionEntity c = scene(h, new ItemStack(Items.CLAY_BALL, 6));
        var told = say(h, c, "четыре глины дай");
        done(h, told, () -> h.assertTrue(given(h, c, Items.CLAY_BALL) == 4 && carried(c, Items.CLAY_BALL) == 2, told.join()));
    }

    /** «Сделай кирку», then «дай кирку»: the one just made goes from his hand, the worn one of the bag stays. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theNewPickaxeGoesNotTheOldOne(GameTestHelper h) {
        ItemStack old = new ItemStack(Items.STONE_PICKAXE);
        old.setDamageValue(50);
        CompanionEntity c = scene(h, old, new ItemStack(Items.COBBLESTONE, 3), new ItemStack(Items.STICK, 2));
        h.setBlock(new BlockPos(5, 1, 6), Blocks.CRAFTING_TABLE);
        var told = say(h, c, "сделай каменную кирку").thenCompose(made -> say(h, c, "дай кирку"));
        done(h, told, () -> {
            var thrown = java.util.stream.Stream.concat(owner(h, c).getInventory().items.stream(), around(h, c).stream())
                    .filter(stack -> stack.is(Items.STONE_PICKAXE)).toList();
            h.assertTrue(thrown.size() == 1 && !thrown.getFirst().isDamaged(), "Threw " + thrown + ": " + told.join());
            h.assertTrue(carried(c, Items.STONE_PICKAXE) == 1, "Bag: " + c.getStoredItemsSummary());
        });
    }

    /** A thing the player named is his keepsake: a worn plain one goes before it. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aNamedThingIsTheLastToGo(GameTestHelper h) {
        ItemStack named = new ItemStack(Items.STONE_PICKAXE), worn = new ItemStack(Items.IRON_PICKAXE);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Зубочистка"));
        worn.setDamageValue(30);
        CompanionEntity c = scene(h, named, worn);
        var told = say(h, c, "дай кирку");
        done(h, told, () -> h.assertTrue(given(h, c, Items.IRON_PICKAXE) == 1 && carried(c, Items.STONE_PICKAXE) == 1, told.join()));
    }

    /**
     * A dig put aside for «продолжай» is not dropped by a hand-over, nor by one that finds nothing; «продолжай» then digs the rest.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aDigPutAsideOutlivesAHandOverAndGoesOn(GameTestHelper h) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = link(h, c);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 6), new PlannedAction("come", 0, 1)), "give-park", () -> false);
        long[] stoppedAt = {-1}, givenAt = {-1};
        boolean[] resumed = {false};
        CompletableFuture<?>[] gave = {null};
        int[] vein = {-1};
        h.onEachTick(() -> {
            if (stoppedAt[0] < 0) {
                if (carried(c, Items.COBBLESTONE) < 2) return;
                stoppedAt[0] = h.getTick();
                link.cancelAll(false, false, true);
                var player = owner(h, c);
                player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "companion stay");
            } else if (gave[0] == null && h.getTick() - stoppedAt[0] >= 40) {
                vein[0] = veinLeft(h);
                h.assertTrue(!c.isWorking() && vein[0] > 4, "«Стой» did not stop the dig: " + vein[0] + " stone left");
                gave[0] = link.submit(CompanionLocalCommands.actions(route("дай алмаз")), "give-none", () -> false)
                        .thenCompose(none -> link.submit(CompanionLocalCommands.actions(route("дай мне кирку")), "give-pickaxe", () -> false));
            } else if (gave[0] != null && gave[0].isDone() && givenAt[0] < 0) {
                givenAt[0] = h.getTick();
            } else if (givenAt[0] >= 0 && !resumed[0] && h.getTick() - givenAt[0] >= 60) {
                h.assertTrue(veinLeft(h) == vein[0], "He dug before «продолжай»: " + vein[0] + " -> " + veinLeft(h));
                h.assertTrue(pickaxesGiven(h, c) == 1, "No pickaxe thrown");
                resumed[0] = true;
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "give-go-on", () -> false);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(resumed[0], "Not resumed yet");
            h.assertTrue(!c.isWorking() && carried(c, Items.COBBLESTONE) == 6 && veinLeft(h) == 4, "The rest was not dug: " + carried(c, Items.COBBLESTONE)
                    + " cobblestone, " + veinLeft(h) + " stone left, " + c.getLastTaskResult());
        });
    }

    /** Asked while he digs: he says at once that it waits, hands over after; asked with nothing to do, he says nothing extra. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void busyHeSaysTheHandOverWaits(GameTestHelper h) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = link(h, c);
        List<String> idle = new ArrayList<>(), busy = new ArrayList<>();
        var give = CompanionLocalCommands.actions(route("дай мне кирку"));
        link.submit(List.of(new PlannedAction("gather_stone", 0, 2)), "give-busy-dig", () -> false);
        var told = link.submit(give, "give-busy", () -> false, null, busy::add);
        boolean[] asked = {false};
        h.succeedWhen(() -> {
            h.assertTrue(told.isDone(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(busy.equals(List.of(WAITS)), "Said while busy: " + busy);
            // He digs with the better one, so the stone one is the one in the bag.
            h.assertTrue(pickaxesGiven(h, c) == 1 && carried(c, Items.COBBLESTONE) == 2, "Not handed over after the dig: " + told.join());
            if (!asked[0]) {
                asked[0] = true;
                link.submit(CompanionLocalCommands.actions(route("дай камень")), "give-idle", () -> false, null, idle::add);
            }
            h.assertTrue(idle.isEmpty(), "Said with nothing to do: " + idle);
        });
    }

    /** Asked while he digs for what he does not have: the wait promises nothing, «нет» comes after the dig. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void busyHePromisesNoThingHeHasNot(GameTestHelper h) {
        promisesNothing(h, "дай алмаз", false, "У меня нет ");
    }

    /** Nor to a player who has gone to another dimension: he has the pickaxe and cannot bring it there. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "portal")
    public static void busyHePromisesNothingAcrossDimensions(GameTestHelper h) {
        promisesNothing(h, "дай мне кирку", true, "Я сейчас в другом измерении");
    }

    private static void promisesNothing(GameTestHelper h, String asked, boolean away, String answer) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = link(h, c);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 2)), "give-nothing-dig", () -> false);
        List<String> busy = new ArrayList<>();
        List<CompletableFuture<String>> told = new ArrayList<>();
        h.onEachTick(() -> {
            if (!told.isEmpty() || !c.isWorking()) return;
            if (away) owner(h, c).teleportTo(h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0, 0, 0);
            told.add(link.submit(CompanionLocalCommands.actions(route(asked)), "give-nothing", () -> false, null, busy::add));
        });
        h.succeedWhen(() -> {
            h.assertTrue(!told.isEmpty() && told.getFirst().isDone(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(busy.equals(List.of(WAITS)), "Said while busy: " + busy);
            h.assertTrue(told.getFirst().join().contains(answer) && carried(c, Items.COBBLESTONE) == 2, "After the dig: " + told.getFirst().join());
        });
    }

    /** A dig of one step put aside by «стой» does not go on by itself after a hand-over: «за мной» sends him back to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aSingleDigWaitsForItsWordAfterAHandOver(GameTestHelper h) {
        singleDigWaits(h, "дай мне кирку", 1, false);
    }

    /** Nor after a hand-over that finds nothing, nor after a reload that follows it: «продолжай» does. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aSingleDigWaitsForItsWordAfterARefusedHandOver(GameTestHelper h) {
        singleDigWaits(h, "дай алмаз", 0, true);
    }

    private static void singleDigWaits(GameTestHelper h, String asked, int given, boolean reloaded) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = link(h, c);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 6)), "give-single", () -> false);
        long[] stoppedAt = {-1}, answeredAt = {-1};
        boolean[] sentOn = {false};
        CompletableFuture<?>[] gave = {null};
        int[] vein = {-1};
        h.onEachTick(() -> {
            if (stoppedAt[0] < 0) {
                if (carried(c, Items.COBBLESTONE) < 2) return;
                stoppedAt[0] = h.getTick();
                link.cancelAll(false, false, true);
                command(h, c, "companion stay");
            } else if (gave[0] == null) {
                if (h.getTick() - stoppedAt[0] < 40) return;
                vein[0] = veinLeft(h);
                h.assertTrue(!c.isWorking() && vein[0] > 4, "«Стой» did not stop the dig: " + vein[0] + " stone left");
                gave[0] = link.submit(CompanionLocalCommands.actions(route(asked)), "give-single-ask", () -> false);
            } else if (answeredAt[0] < 0) {
                if (!gave[0].isDone()) return;
                answeredAt[0] = h.getTick();
                if (reloaded) c.load(c.saveWithoutId(new CompoundTag()));
            } else if (!sentOn[0] && h.getTick() - answeredAt[0] >= 200) {
                h.assertTrue(!c.isWorking() && veinLeft(h) == vein[0], "He went back to dig by himself: " + vein[0] + " -> " + veinLeft(h));
                h.assertTrue(pickaxesGiven(h, c) == given, "Pickaxes thrown: " + pickaxesGiven(h, c));
                sentOn[0] = true;
                if (reloaded) link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "give-single-on", () -> false);
                else command(h, c, "companion follow");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(sentOn[0], "Not sent on yet");
            h.assertTrue(!c.isWorking() && carried(c, Items.COBBLESTONE) == 6 && veinLeft(h) == 4, "The rest was not dug: " + carried(c, Items.COBBLESTONE)
                    + " cobblestone, " + veinLeft(h) + " stone left, " + c.getLastTaskResult());
        });
    }

    /**
     * A dig taken up by «продолжай» is the companion's own work, not a plan of the queue: the wait is said all the same, once, and the
     * promise holds however long he digs (here over the runner's 20 seconds).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aResumedDigSaysTheHandOverWaits(GameTestHelper h) {
        longResumedDig(h, false);
    }

    /** The long wait is not for ever: «стой» drops the hand-over with the dig. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aStopDropsTheHandOverThatWaits(GameTestHelper h) {
        longResumedDig(h, true);
    }

    /** 36 stones, «стой», «продолжай», «дай кирку» while he digs; {@code stopped}: «стой» again, 25 seconds into the wait. */
    private static void longResumedDig(GameTestHelper h, boolean stopped) {
        CompanionEntity c = digger(h);
        for (int x = 21; x < 24; x++) for (int z = 16; z < 26; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        CompanionParkLink link = link(h, c);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 36)), "give-resumed", () -> false);
        List<String> busy = new ArrayList<>();
        var give = CompanionLocalCommands.actions(route("дай мне кирку"));
        long[] stoppedAt = {-1}, askedAt = {-1}, endedAt = {-1};
        int[] dug = {0};
        boolean[] resumed = {false};
        List<CompletableFuture<String>> gave = new ArrayList<>();
        h.onEachTick(() -> {
            if (stoppedAt[0] < 0) {
                if (carried(c, Items.COBBLESTONE) < 2) return;
                stoppedAt[0] = h.getTick();
                link.cancelAll(false, false, true);
                command(h, c, "companion stay");
            } else if (!resumed[0]) {
                if (h.getTick() - stoppedAt[0] < 40) return;
                resumed[0] = true;
                dug[0] = carried(c, Items.COBBLESTONE);
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "give-resumed-on", () -> false);
            } else if (gave.isEmpty()) {
                if (!c.isWorking() || carried(c, Items.COBBLESTONE) <= dug[0]) return;
                askedAt[0] = h.getTick();
                gave.add(link.submit(give, "give-resumed-ask", () -> false, null, busy::add));
            } else if (h.getTick() - askedAt[0] >= 5 && endedAt[0] < 0) {
                h.assertTrue(busy.equals(List.of(WAITS)), "Said over the resumed dig: " + busy);
                if (stopped && h.getTick() - askedAt[0] >= 500) {
                    h.assertTrue(!gave.getFirst().isDone() && c.isWorking(), "Not waiting 25 s later: " + gave.getFirst().getNow("") + " " + c.getLastTaskResult());
                    endedAt[0] = h.getTick();
                    link.cancelAll(false, false, true);
                    command(h, c, "companion stay");
                } else if (!stopped && gave.getFirst().isDone()) {
                    String report = gave.getFirst().join();
                    h.assertTrue(!c.isWorking(), "Answered while he still digs: «" + CompanionDialogue.summarize(give, report) + "», " + report);
                    endedAt[0] = h.getTick();
                }
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(endedAt[0] >= 0 && h.getTick() - endedAt[0] >= (stopped ? 200 : 5), "Still running: " + c.getLastTaskResult());
            h.assertTrue(gave.getFirst().isDone(), "The hand-over is still waiting: " + c.getLastTaskResult());
            if (stopped) {
                h.assertTrue(!c.isWorking() && pickaxesGiven(h, c) == 0 && carried(c, Items.STONE_PICKAXE) + carried(c, Items.IRON_PICKAXE) == 2,
                        "«Стой» did not drop it: " + gave.getFirst().join() + ", " + c.getStoredItemsSummary());
            } else {
                h.assertTrue(endedAt[0] - askedAt[0] > 20 * CompanionPlanRunner.IDLE_WAIT_SECONDS, "Too short a dig to prove it: " + (endedAt[0] - askedAt[0]));
                h.assertTrue(pickaxesGiven(h, c) == 1 && carried(c, Items.STONE_PICKAXE) + carried(c, Items.IRON_PICKAXE) == 1 && carried(c, Items.COBBLESTONE) == 36,
                        "Not handed over after the dig: " + gave.getFirst().join());
            }
        });
    }

    private static final String ASK_AGAIN = "Иду. Не успел отдать тебе кирку — попроси ещё раз.";
    /** «Иди ко мне» while the promised hand-over waits for a resumed dig: it is dropped, and he says so once (203). */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aCallSaysThePromisedHandOverIsToBeAskedAgain(GameTestHelper h) {
        calledOverAPromise(h, false, false, false);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aCallSaysTheHandOverInLineIsToBeAskedAgain(GameTestHelper h) {
        calledOverAPromise(h, true, false, false);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aCallAfterAStopSaysNothingOfTheHandOver(GameTestHelper h) {
        calledOverAPromise(h, false, true, false);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anUrgentCallPutsTheHandOverAsideUnrepeated(GameTestHelper h) {
        calledOverAPromise(h, false, false, true);
    }

    private static void calledOverAPromise(GameTestHelper h, boolean inLine, boolean stopped, boolean urgentCall) {
        CompanionEntity c = digger(h);
        for (int x = 21; x < 24; x++) for (int z = 16; z < 26; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        CompanionParkLink link = link(h, c);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 36)), "give-called", () -> false);
        var give = CompanionLocalCommands.actions(route("дай мне кирку"));
        var come = CompanionLocalCommands.actions("companion summon");
        List<String> said = new ArrayList<>(), spoken = CompanionStopResumeTests.spoken(h, c);
        long[] stoppedAt = {inLine ? 0 : -1}, askedAt = {-1}, droppedAt = {-1}, calledAt = {-1};
        int[] dug = {0}, generation = {0};
        boolean[] resumed = {inLine}, wentOn = {false};
        // As the game takes an order that drops the plans (CompanionActionExecutor).
        BiConsumer<List<PlannedAction>, Boolean> order = (plan, urgent) -> link.interrupt(plan, () -> {
            if (urgent) link.markUrgent(urgentCall);
            generation[0]++; link.cancelAll(false, false, urgent);
        });
        h.onEachTick(() -> {
            if (stoppedAt[0] < 0) {
                if (carried(c, Items.COBBLESTONE) < 2) return;
                stoppedAt[0] = h.getTick();
                link.cancelAll(false, false, true);
                command(h, c, "companion stay");
            } else if (!resumed[0]) {
                if (h.getTick() - stoppedAt[0] < 40) return;
                resumed[0] = true; dug[0] = carried(c, Items.COBBLESTONE);
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "give-called-on", () -> false);
            } else if (askedAt[0] < 0) {
                if (!c.isWorking() || carried(c, Items.COBBLESTONE) <= dug[0] + 1) return;
                askedAt[0] = h.getTick();
                link.submit(give, "give-called-ask", () -> generation[0] != 0, null, said::add);
            } else if (droppedAt[0] < 0) {
                if (h.getTick() - askedAt[0] < 30) return;
                h.assertTrue(said.equals(List.of(WAITS)) && pickaxesGiven(h, c) == 0, "Not waiting: " + said);
                droppedAt[0] = h.getTick(); if (stopped) order.accept(List.of(new PlannedAction("stop", 0, 1)), false);
            } else if (calledAt[0] < 0) {
                if (stopped && h.getTick() - droppedAt[0] < 3) return;
                calledAt[0] = h.getTick(); order.accept(come, true);
                int now = generation[0]; link.submit(come, "give-called-come", () -> generation[0] != now, null, said::add);
            } else if (urgentCall && !wentOn[0] && h.getTick() - calledAt[0] >= 200) {
                h.assertTrue(pickaxesGiven(h, c) == 0, "Given before «продолжай»"); wentOn[0] = true;
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "give-called-go-on", () -> false);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(calledAt[0] >= 0 && h.getTick() - calledAt[0] >= 600, "Not watched long enough: " + c.getLastTaskResult());
            int thrown = urgentCall ? 1 : 0;
            h.assertTrue(pickaxesGiven(h, c) == thrown && carried(c, Items.STONE_PICKAXE) + carried(c, Items.IRON_PICKAXE) == 2 - thrown,
                    "Pickaxes thrown " + pickaxesGiven(h, c) + ", " + c.getStoredItemsSummary() + ", said " + said + " " + spoken);
            h.assertTrue(said.equals(inLine || !stopped && !urgentCall ? List.of(WAITS, ASK_AGAIN) : List.of(WAITS)), "Said: " + said);
            h.assertTrue(!urgentCall || spoken.stream().anyMatch(line -> line.startsWith("Отложил")), "Nothing said of putting aside: " + spoken);
        });
    }

    /** Turned away twice, the refusal is heard as it is, whatever was asked: «не нашёл камня» while he digs stone is untrue. */
    @GameTest(template = "empty")
    public static void theBusyRefusalIsSpokenAsItIs(GameTestHelper h) {
        List<PlannedAction> asked = List.of(new PlannedAction("give_items", 0, 1, "pickaxe"), new PlannedAction("gather_stone", 0, 6),
                new PlannedAction("gather_wood", 0, 4), new PlannedAction("craft_item", 0, 1, "minecraft:stone_pickaxe"));
        for (String deed : List.of("добычу камня (14 из 34)", "рубку дерева")) {
            String refusal = "Погоди, доделаю " + deed + " — потом.";
            for (PlannedAction action : asked) {
                String spoken = CompanionDialogue.summarize(List.of(action),
                        "Повтор шага: дождался конца предыдущей работы и начал снова.\nПлан остановлен: " + refusal);
                h.assertTrue(refusal.equals(spoken), action.type() + " over «" + deed + "» is answered «" + spoken + "»");
            }
        }
        h.succeed();
    }

    /** The player's own things, picked up at his death, are not «нет»: they go back once the player is near. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void thePlayersOwnThingsAreNotSaidToBeNone(GameTestHelper h) {
        CompanionEntity c = scene(h);
        BlockPos far = h.absolutePos(new BlockPos(13, 1, 13));
        owner(h, c).teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        // Walled in: free to follow, he reaches the player before the last answer and hands the diamonds over by himself.
        for (BlockPos wall : BlockPos.betweenClosed(3, 1, 3, 5, 3, 5)) if (wall.getX() != 4 || wall.getZ() != 4) h.setBlock(wall, Blocks.BEDROCK);
        c.playersThings.keep(new ItemStack(Items.DIAMOND, 3));
        String theirs = "Твои вещи у меня, подойди — отдам.";
        String[][] asked = {{"верни алмазы", theirs}, {"верни мне алмазы", theirs}, {"отдай мне все вещи", theirs}, {"дай факел", "У меня нет факела."}};
        List<String> spoken = new ArrayList<>();
        CompletableFuture<String> chain = CompletableFuture.completedFuture("");
        for (String[] one : asked) chain = chain.thenCompose(before -> {
            var actions = CompanionLocalCommands.actions(route(one[0]));
            return play(h, c, actions).thenApply(report -> {
                spoken.add(CompanionDialogue.summarize(actions, report));
                return report;
            });
        });
        var told = chain;
        done(h, told, () -> {
            for (int i = 0; i < asked.length; i++) h.assertTrue(asked[i][1].equals(spoken.get(i)), "«" + asked[i][0] + "» is answered «" + spoken.get(i) + "»");
            h.assertTrue(c.keptForPlayer(Items.DIAMOND) == 3 && around(h, c).isEmpty(), "The diamonds: " + c.keptForPlayer(Items.DIAMOND) + " kept, " + around(h, c));
        });
    }

    private static void command(GameTestHelper h, CompanionEntity c, String command) {
        var player = owner(h, c);
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    private static int pickaxesGiven(GameTestHelper h, CompanionEntity c) {
        return given(h, c, Items.STONE_PICKAXE) + given(h, c, Items.IRON_PICKAXE);
    }

    private static int veinLeft(GameTestHelper h) {
        int left = 0;
        for (int z = 16; z < 26; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.STONE)) left++;
        return left;
    }

    /** A vein of ten stones and two pickaxes, one of them to give. */
    private static CompanionEntity digger(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int z = 16; z < 26; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        CompanionEntity c = spawn(h, new BlockPos(16, 1, 16), new BlockPos(11, 1, 11));
        // He strolls by the player while the dig waits: the vein stays in reach from any side of the scene.
        c.setSearchRadius(24);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        return c;
    }

    private static CompanionParkLink link(GameTestHelper h, CompanionEntity c) {
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        return link;
    }

    private static CompanionEntity scene(GameTestHelper h, ItemStack... bag) {
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = spawn(h, new BlockPos(4, 1, 4), new BlockPos(6, 1, 4));
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot].copy());
        return c;
    }

    private static CompanionEntity spawn(GameTestHelper h, BlockPos at, BlockPos player) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(player);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        return c;
    }

    private static CompletableFuture<String> play(GameTestHelper h, CompanionEntity c, List<PlannedAction> actions) {
        return CompanionPlanRunner.run(actions, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-give-order", () -> false))
                .thenApply(CompanionPlanRunner.Outcome::report);
    }

    private static CompletableFuture<String> say(GameTestHelper h, CompanionEntity c, String phrase) {
        String command = route(phrase);
        h.assertTrue(command != null, "«" + phrase + "» is left to the model");
        return play(h, c, CompanionLocalCommands.actions(command));
    }

    private static void done(GameTestHelper h, CompletableFuture<String> told, Runnable check) {
        h.succeedWhen(() -> {
            h.assertTrue(told.isDone() && !told.isCompletedExceptionally(), "Plan still running or broken: " + told);
            check.run();
        });
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    private static List<ItemStack> around(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, owner(h, c).getBoundingBox().inflate(8)).stream().map(ItemEntity::getItem).toList();
    }

    /** What reached the player: in his inventory, still in the air or lying at his feet. */
    private static int given(GameTestHelper h, CompanionEntity c, Item item) {
        return owner(h, c).getInventory().countItem(item)
                + around(h, c).stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** What he still has, both hands included. */
    private static int carried(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    private static String name(Item item) { return new ItemStack(item).getHoverName().getString(); }
}
