package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.client.CompanionBlockOrder;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import dev.aicompanion.client.CompanionWorkCommands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** A direct command is the whole order, not a word inside a longer phrase (#259): the stream's phrases go to the model. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWholePhraseTests {
    /** The Russian names the player sees; the server of a test runs en_us. */
    private static final Map<String, String> NAMES = Map.of("furnace", "Печь", "chest", "Сундук", "stone", "Камень");
    private static final Function<Item, String> RU = item -> {
        String name = NAMES.get(BuiltInRegistries.ITEM.getKey(item).getPath());
        return name != null ? name : new ItemStack(item).getHoverName().getString();
    };

    @GameTest(template = "empty")
    public static void aNameQuestionIsTheWholePhrase(GameTestHelper h) {
        for (String asked : List.of("как тебя зовут?", "Привет, как тебя зовут?", "Какое у тебя имя?", "Слушай, а как к тебе обращаться?", "Твоё имя?",
                "Олег, как тебя зовут?", "как тебя зовут, Олег?", "Здравствуйте, как тебя зовут…", "Эй, Олег — как тебя зовут?"))
            h.assertTrue(CompanionIdentity.isNameQuestion(asked), "Not a name question: " + asked);
        for (String said : List.of("Слушай, а тебе нравится твоё имя, Олег? Оцени от 1 до 10", "нравится твоё имя?", "как тебя зовут друзья в деревне?"))
            h.assertFalse(CompanionIdentity.isNameQuestion(said), "Taken for a name question: " + said);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void intoThePortalIsAnOrderToGoInNotAMarker(GameTestHelper h) {
        List<String> none = List.of(), well = List.of("колодец");
        for (String said : List.of("иди в портал, зайди в портал", "иди в портал", "иди в этот портал", "Олег, зайди в незер")) {
            var place = CompanionPlaceSpeech.parse(said, "Олег", none, true);
            h.assertTrue(place.question() == null, "Asked about a marker: " + said + " → " + place.question());
            h.assertValueEqual(CompanionLocalCommands.route(said, "Олег", none, true), "companion enter_portal", said);
        }
        h.assertValueEqual(CompanionLocalCommands.route("иди к колодцу", "Олег", well, true), "companion place go колодец", "marker");
        h.assertTrue(CompanionPlaceSpeech.parse("иди к колодцу", "Олег", none, true).question() != null, "An unknown marker is no longer asked about");
        h.succeed();
    }

    /** Questions and errands with an order's word inside stay the model's; the order itself is still a command. */
    @GameTest(template = "empty")
    public static void aPhraseWithAnOrdersWordInsideGoesToTheModel(GameTestHelper h) {
        List<String> none = List.of();
        for (String said : List.of("а не маленький ли дом 7×7, это единственный, который ты можешь строить?",
                "как закончишь переплавлять железо, возвращайся домой, ладно?", "не жди"))
            h.assertTrue(CompanionLocalCommands.route(said, "Олег", none, true) == null && CompanionPlaceSpeech.parse(said, "Олег", none, true).question() == null,
                    "Not the model's: " + said + " → " + CompanionLocalCommands.route(said, "Олег", none, true));
        h.assertValueEqual(CompanionLocalCommands.route("жди меня у дома", "Олег", none, true), "companion stay", "a real wait");
        h.succeed();
    }

    /** The bug's phrases: a question about the house, a condition about coming home, a question that says more than his work. */
    @GameTest(template = "empty")
    public static void aQuestionOrAConditionIsNoOrder(GameTestHelper h) {
        List<String> markers = List.of("дом", "колодец", "дача");
        for (String said : List.of("дом 7×7?", "дом 7×7", "а не маленький ли дом 7×7?", "Этот дом слишком маленький?",
                "когда закончишь — домой", "Домой, когда закончишь", "Не, не, возвращайся домой к нашим сундукам, да, как всё закончишь",
                "Что ты делаешь, когда я сплю?", "Что ты делаешь сегодня вечером?", "Чем ты занят в свободное время?",
                "Как там наши кирки, которые ты делал?", "Как идёт работа, когда я копаю?")) {
            String route = CompanionLocalCommands.route(said, "Олег", markers, true);
            h.assertTrue(route == null, "Not the model's: " + said + " → " + route);
        }
        h.succeed();
    }

    /** An order with a condition waits for it: the order would run now and the condition be lost, so the model plans both. */
    @GameTest(template = "empty")
    public static void anOrderWithAConditionGoesToTheModel(GameTestHelper h) {
        List<String> markers = List.of("дом", "колодец", "дача");
        for (String said : List.of("иди ко мне, когда закончишь копать", "Слушай, иди ко мне, когда освободишься",
                "Зайди в портал, когда закончишь", "Погуляй, когда стемнеет", "Иди за мной, если не занят",
                "Стой, когда я скажу", "Погуляй, если хочешь", "Построй дом, когда закончишь копать")) {
            String route = CompanionLocalCommands.route(said, "Олег", markers, true);
            h.assertTrue(route == null, "Not the model's: " + said + " → " + route);
        }
        h.succeed();
    }

    /** «Исследуй» and «обследуй» hold «следуй» inside: a cave to look at is no «за мной». */
    @GameTest(template = "empty")
    public static void exploringIsNotFollowing(GameTestHelper h) {
        assertRoutes(h, false, new String[][]{
                {"исследуй пещеру", null}, {"Олег, обследуй шахту", null}, {"Исследуй всё вокруг", null}, {"не исследуй пещеру", null}, {"преследуй его", null},
                {"следуй за мной", "companion follow"}, {"Олег, следуйте за мной по пещере", "companion follow"}, {"последуй за мной", "companion follow"}});
        h.succeed();
    }

    /** With the guitar away a word of cheer is no request for a tune: the work goes on. With it out, or with the music named, it is one. */
    @GameTest(template = "empty")
    public static void aWordOfCheerIsNoTuneWithoutTheGuitar(GameTestHelper h) {
        assertRoutes(h, false, new String[][]{
                {"Копай бодрее!", null}, {"С тобой веселее!", null}, {"Вдвоём веселее", null}, {"Ещё одну", null}, {"давай ещё одну", null}, {"бодрее!", null},
                // «Играть» and «игра» are the game, and the music may be named in praise.
                {"С тобой играть веселее!", null}, {"Вдвоём играть веселее", null}, {"Играть стало веселее", null}, {"копай бодрее, игра ждёт", null},
                {"В майнкрафт вдвоём веселее", null}, {"с тобой поиграть веселее", null}, {"копай быстрее, я хочу поиграть", null}, {"дай спокойно поиграть", null},
                {"поиграй с нами, так веселее", null}, {"давай поиграем во что-нибудь повеселее", null}, {"с музыкой веселее", null}, {"у костра веселее!", null},
                {"сыграй повеселее", "companion campfire happier"}, {"сгырай повеселее", "companion campfire happier"}, {"играй погрустнее", "companion campfire sadder"},
                {"играй веселее", "companion campfire happier"}, {"можешь сыграть повеселее?", "companion campfire happier"}, {"можешь что-нибудь поиграть?", "companion campfire"},
                {"посидим у костра, так веселее", "companion campfire happier"}, {"песню повеселее", "companion campfire happier"},
                {"самую грустную песню", "companion campfire saddest"}, {"ещё песню", "companion campfire next"},
                {"давай другую мелодию", "companion campfire next"}, {"посидим у костра", "companion campfire"},
                {"включи майнкрафт", "companion campfire vanilla"}, {"сыграй", "companion campfire"}});
        assertRoutes(h, true, new String[][]{
                {"повеселее", "companion campfire happier"}, {"нет есть грустнее", "companion campfire sadder"},
                {"самую грустную", "companion campfire saddest"}, {"ещё одну", "companion campfire next"}, {"другую", "companion campfire next"}});
        h.succeed();
    }

    /** «Пока не скажу стоп» says when the order ends, not that it ends now; a «стоп» outside those words still stops. */
    @GameTest(template = "empty")
    public static void untilISayStopIsNoStop(GameTestHelper h) {
        assertRoutes(h, false, new String[][]{
                {"Копай камень, пока не скажу стоп", null}, {"Копай, пока я не скажу «стоп»", null}, {"руби деревья, пока я тебе не скажу остановись", null},
                {"копай, пока не скажу стой", null}, {"иди за мной, пока не скажу стоп", "companion follow"},
                {"защищай меня, пока не скажу стоп", "companion guard"}, {"веди на север, пока не скажу стоп", "companion work walk_heading 0 north"},
                {"стоп", "companion stop"}, {"Олег, стоп!", "companion stop"}, {"всё, остановись", "companion stop"},
                {"Стоп! Копай камень, пока не скажу стоп", "companion stop"}, {"копай, пока не скажу. Стоп!", "companion stop"},
                {"остановись, пока не скажу копать", "companion stop"}});
        h.succeed();
    }

    /** «Положи топор» is «stop chopping» while no place for the axe is named. */
    @GameTest(template = "empty")
    public static void theAxeIntoAChestIsNoStop(GameTestHelper h) {
        assertRoutes(h, false, new String[][]{
                {"Положи топор в сундук", null}, {"Положи топор мне в сундук, он мне нужен", null}, {"положи топор, пожалуйста, в сундук", null},
                {"положи топоры в сундук", null}, {"положи топор рядом со мной", null},
                {"положи топор", "companion stop"}, {"Олег, положи топор, хватит", "companion stop"}, {"положи топор, на нас напали!", "companion stop"}});
        h.succeed();
    }

    /** «Займись делом» with an order beside it is that order: it does not switch his own deeds on and lose the coal. */
    @GameTest(template = "empty")
    public static void anOrderBesideHisOwnDeedsIsNotLost(GameTestHelper h) {
        assertRoutes(h, false, new String[][]{
                {"Займись делом, накопай угля", null}, {"Олег, хватит стоять, займись делом: принеси дров", null}, {"займись делом и построй дом", null},
                {"накопай угля, займись делом", null}, {"займись делом, сходи в шахту за железом", null}, {"хватит копать, займись делом: принеси дров", null},
                {"займись делом", "companion autonomy on"}, {"иди займись делом", "companion autonomy on"}, {"займись пока чем-нибудь", "companion autonomy on"},
                {"делай что хочешь", "companion autonomy on"}, {"делай что хочешь, только не копай под домом", "companion autonomy on"},
                {"займись делом, сделай что-нибудь полезное", "companion autonomy on"}});
        h.succeed();
    }

    /** «Что добыть и сколько?» is asked back only of a bare «добудь ресурсы»: a purpose, a question, a second order or a «стоп» is not lost in it. */
    @GameTest(template = "empty")
    public static void resourcesForAPurposeAreNotAskedBack(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String said : List.of("добудь ресурсы для железной брони", "Собери ресурсы на портал в Незер", "Сколько надо собрать ресурсов на маяк?",
                "Собери ресурсы и сложи в сундук", "Стоп, не добывай больше ресурсы", "не добывай ресурсы", "собери ещё", "добудь 5 камня"))
            if (CompanionWorkCommands.asksToCollectWithoutItem(said, "Олег")) wrong.add(said);
        for (String said : List.of("добудь ресурсы", "Олег, собери мне ещё ресурсов, пожалуйста", "ну накопай каких-нибудь ресурсов", "надо собрать ресурсы", "собери!"))
            if (!CompanionWorkCommands.asksToCollectWithoutItem(said, "Олег") || CompanionLocalCommands.route(said, "Олег") != null) wrong.add(said);
        h.assertTrue(wrong.isEmpty(), "Asked back wrongly, or not asked: " + wrong);
        h.succeed();
    }

    /** Rows of {phrase, command}, null for the model; every row that went elsewhere is named. */
    private static void assertRoutes(GameTestHelper h, boolean guitarOut, String[][] table) {
        List<String> wrong = new ArrayList<>();
        for (String[] row : table) {
            String route = CompanionLocalCommands.route(row[0], "Олег", guitarOut);
            if (!Objects.equals(route, row[1])) wrong.add(row[0] + " → " + route);
        }
        h.assertTrue(wrong.isEmpty(), "Wrong routes: " + wrong);
    }

    /** Every direct command of the router still fires on its normal phrasing, and on the clear order shapes around it. */
    @GameTest(template = "empty")
    public static void everyDirectOrderStillFires(GameTestHelper h) {
        List<String> markers = List.of("дом", "колодец", "дача");
        String[][] table = {
                {"стой", "companion stay"}, {"жди тут", "companion stay"}, {"иди за мной", "companion follow"},
                {"иди ко мне", "companion summon"}, {"защищай меня", "companion guard"}, {"хватит защищать", "companion unguard"},
                {"погуляй", "companion roam"}, {"поешь", "companion eat"}, {"иди спать", "companion sleep"},
                {"куда идёшь?", "companion where_going"}, {"что ты умеешь", "companion abilities 5"},
                {"расскажи 10 умений", "companion abilities 10"}, {"что ты помнишь", "companion memory show"},
                {"забудь всё", "companion memory forget"}, {"включи самостоятельность", "companion autonomy on"},
                {"хватит, просто будь рядом", "companion autonomy off"}, {"отложи цель", "companion goal defer"},
                {"вернись к цели", "companion goal resume long"}, {"как там цель", "companion goal status"},
                {"отмени цель", "companion goal cancel"}, {"продолжай", "companion goal resume"},
                {"продолжай работу", "companion goal resume"}, {"что ты делаешь?", "companion where_going now"},
                {"иди на север 50 блоков", "companion work walk_heading 50 north"},
                {"сыграй на гитаре", "companion campfire"}, {"поставь костёр и сыграй", "companion campfire"},
                // A clear order shape: the polite word, the address, the encouragement and the size of the plot.
                {"построй дом", "companion work build_house 1 resources"},
                {"построй дом 7×7", "companion work build_house 1 resources"},
                {"построй дом, пожалуйста", "companion work build_house 1 resources"},
                {"построй дом, Олег", "companion work build_house 1 resources"},
                {"ну построй дом", "companion work build_house 1 resources"},
                {"давай построй дом", "companion work build_house 1 resources"},
                {"построй деревенский дом", "companion work build_house 1 деревенский_дом"},
                {"дострой дом", "companion work build_house 1 resume_дом"},
                {"добудь 5 камня", "companion work gather_stone 5 resources"},
                {"принеси воды", "companion work obtain_item 1 minecraft:water_bucket give"},
                {"добудь обсидиан", "companion work obtain_item 10 minecraft:obsidian"},
                {"сними чары с меча", "companion work disenchant_item 1 sword"},
                {"сломай печку", "companion work break_block 1 minecraft:furnace"},
                {"поставь сундук", "companion work place_block 1 minecraft:chest"},
                {"поставь 3 сундука", "companion work place_block 3 minecraft:chest"},
                {"убей монстров", "companion work hunt_mobs 1 resources"},
                {"собери урожай", "companion work harvest_crops 64 any"},
                {"сделай огород", "companion work farm_crops 8 minecraft:wheat_seeds"},
                {"посади морковь", "companion work farm_crops 8 minecraft:carrot"},
                {"переплавь железо", "companion work smelt_items 0 minecraft:raw_iron"},
                {"сделай каменную кирку", "companion work craft_item 1 minecraft:stone_pickaxe"},
                {"сделай кровать", "companion work obtain_item 1 minecraft:bed"},
                {"разложи сундуки", "companion work sort_chests 1 resources"},
                {"построй портал", "companion work build_portal 1 resources"},
                {"сделай железного голема", "companion work build_golem 1 iron"},
                {"сделай загон для коров", "companion work build_pen 4 minecraft:cow"},
                {"разведи свиней", "companion work breed_animals 1 minecraft:pig"},
                {"запомни это место, дом", "companion place remember дом"},
                {"забудь дачу", "companion place forget дача"},
                {"охраняй дачу", "companion place guard дача"},
                {"отнеси ресы в дом", "companion place carry дом"},
                {"иди к колодцу", "companion place go колодец"}, {"иди домой", "companion place go дом"},
                {"почини кирку", "companion work repair_item 1 pickaxe"},
                {"закинь саженцы в компостер", "companion work compost_items 0 saplings"},
                {"подбери камень", "companion work pick_up 64 minecraft:stone"},
                {"сруби дерево", "companion work gather_wood 8 resources"},
                {"добудь листву", "companion work obtain_item 16 leaves"},
                {"зайди в портал", "companion enter_portal"},
                {"удобри огород", "companion work use_bone_meal 64 any"},
                {"вырасти дерево", "companion work use_bone_meal 1 sapling"},
                {"налови 5 рыб", "companion work fish 5 fish"},
                {"добудь 3 алмаза", "companion work pursue_goal 3 find_diamonds"},
                {"копай вот этот блок", CompanionBlockOrder.COMMAND}};
        for (String[] row : table) {
            String route = CompanionLocalCommands.route(row[0], "Олег", RU, markers, true);
            h.assertValueEqual(route, row[1], row[0]);
        }
        h.succeed();
    }
}
