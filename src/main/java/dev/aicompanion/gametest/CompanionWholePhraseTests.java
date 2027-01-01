package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.client.CompanionAfterStop;
import dev.aicompanion.client.CompanionBlockOrder;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPickUpCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import dev.aicompanion.client.PlannedAction;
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
        for (String said : List.of("иди в портал, зайди в портал", "иди в портал", "иди в этот портал", "Олег, зайди в незер", "иди в край")) {
            var place = CompanionPlaceSpeech.parse(said, "Олег", none, true);
            h.assertTrue(place.question() == null, "Asked about a marker: " + said + " → " + place.question());
            h.assertValueEqual(CompanionLocalCommands.route(said, "Олег", none, true), "companion enter_portal" + (said.endsWith("незер") ? " nether" : said.endsWith("край") ? " end" : ""), said);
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

    @GameTest(template = "empty")
    public static void conditionalGoalsDoNotRunImmediately(GameTestHelper h) {
        assertRoutes(h, false, new String[][]{
                {"Если стемнеет, отложи цель", null}, {"Отложи пока нашу цель, когда начнётся дождь", null},
                {"Когда рассветёт, вернись к цели", null}, {"Вернись к нашей цели, если останется еда", null},
                {"Продолжай цель, если успеешь", null}, {"Когда вернёшься, возобнови работу", null},
                {"Продолжай то, что ты делал, когда взойдёт солнце", null},
                {"Как только стемнеет, отложи цель", null}, {"Возобнови работу, как только вернёшься", null},
                {"Если стемнеет, отмени цель", null}, {"Когда рассветёт, забудь про дракона", null},
                {"Отмени цель, как только пойдёт дождь", null}, {"Отмени цель, если что-то случится", null},
                {"Продолжай работу, если можешь, когда взойдёт солнце", null},
                {"Продолжай то, что ты делал, когда я тебя позову", null},
                {"Продолжай работу, если что, я рядом", "companion goal resume"},
                {"Продолжай работу, если что зови", "companion goal resume"},
                {"Продолжай работу, если можешь", "companion goal resume"},
                {"Если сможешь, продолжай цель", "companion goal resume long"},
                {"Если что, отмени цель", null}, {"Отмени цель, если что", null}, {"Если что, отложи цель", null},
                {"Стоп! Отмени цель, если что", "companion stop"}, {"Отмени цель, если что. Стоп!", "companion stop"},
                {"Олег, стоп! Отмени цель, если стемнеет", "companion stop"}, {"Если я скажу стоп, отмени цель", null},
                {"Продолжай работу, если хочешь", "companion goal resume"},
                {"Продолжай работу, если можешь и хочешь", "companion goal resume"},
                {"Вернись к цели, если не трудно", "companion goal resume long"},
                {"Отложи цель, если не сложно", "companion goal defer"},
                {"Продолжай то, что ты делал, когда я тебя позвал", "companion goal resume"},
                {"Отмени цель", "companion goal cancel"},
                {"Олег, отложи пока нашу цель", "companion goal defer"}, {"Вернись к цели", "companion goal resume long"},
                {"Стоп! Продолжай работу, когда взойдёт солнце", "companion stop"},
                {"Отмени и вернись к цели", "companion goal resume long"}});
        h.assertTrue(!CompanionLocalCommands.PLAYER_CANCEL.equals(CompanionLocalCommands.cancelReason("Стоп! Отмени цель, если что", "companion stop")),
                "A conditional cancellation turned an immediate pause into a terminal cancellation");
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

    /** Asking what a stop word means must not cancel work. A real «стоп» beside the question is still a pause. */
    @GameTest(template = "empty")
    public static void askingAboutCancellationLeavesWorkAlone(GameTestHelper h) {
        assertRoutes(h, false, new String[][]{
                {"Олег, что значит «отмена»?", null}, {"Олег, я не говорил „отмена“", null},
                {"Если я скажу хватит, иди ко мне", null}, {"Если я скажу стоп, сразу иди ко мне", null},
                {"Если я скажу отмена, защищай меня", null}, {"Если я скажу стой, иди за мной", null},
                {"Если я тебе скажу стоп, сними шлем", null}, {"Что будет, если я тебе скажу стоп?", null},
                {"Что значит „стоп“ и „отмена“?", null}, {"Как работает кнопка отмена?", null},
                {"Что значит стоп, отмена и хватит?", null}, {"Что значит стоп и отмена?", null}, {"Олег, что значит стоп и отмена?", null},
                {"Что значит стоп, иди ко мне", null}, {"Что значит отмена, иди ко мне", null},
                {"Что значит стоп, защищай меня", null}, {"Что значит стоп, стой", null},
                {"Что значит стоп, отмени цель", null},
                {"Если я скажу тебе стоп, иди ко мне", null}, {"Когда я скажу стоп, иди ко мне", null},
                {"Я этого не просил стоп", "companion stop"}, {"Если я скажу стоп, подожди. Стоп!", "companion stop"},
                {"Что значит отмена?", null}, {"Олег, что означает слово стоп?", null},
                {"Что такое команда «отмени задачу»?", null}, {"Как работает команда \"отмени цель\"?", null},
                {"Олег, если я скажу стоп, что ты сделаешь?", null}, {"Олег, не отмени задачу", null},
                {"Что будет, если сказать «отмена»?", null}, {"Что делает команда стоп?", null},
                {"Не стоп", "companion stop"}, {"не не не стоп", "companion stop"}, {"нет не стоп", "companion stop"},
                {"Не стоп там лава", "companion stop"}, {"не остановись там лава", "companion stop"},
                {"Не хватит копать", "companion stop"}, {"не отмена", "companion stop"},
                {"Стоп, ты что делаешь?", "companion stop"}, {"Я не говорил отмена. Стоп!", "companion stop"},
                {"Стоп! Что значит «отмена»?", "companion stop"}, {"Олег, отмени задачу!", "companion stop"},
                {"Отмена", "companion stop"}, {"Олег, отмени цель", "companion goal cancel"}});
        h.assertTrue(!CompanionLocalCommands.PLAYER_CANCEL.equals(CompanionLocalCommands.cancelReason("Стоп! Что значит «отмена»?", "companion stop")),
                "A mention turned a pause into a cancellation");
        h.assertTrue(CompanionLocalCommands.PLAYER_CANCEL.equals(CompanionLocalCommands.cancelReason("Отмени задачу!", "companion stop")),
                "Lost the explicit cancellation");
        h.assertTrue(!CompanionLocalCommands.PLAYER_CANCEL.equals(CompanionLocalCommands.cancelReason("Что значит стоп и отмена?", "companion stop")),
                "A question about two words cancelled the order");
        h.assertTrue(CompanionAfterStop.split("Что значит «стоп»? Добудь камень", "Олег") == null, "A question stopped the order");
        var next = CompanionAfterStop.split("Отмена! Добудь камень", "Олег");
        h.assertTrue(next != null && next.order().equals("Добудь камень"), "The next order was lost");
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

    /** «Стоп. А теперь добудь камень, создай печь» (stream of 20.12): what is asked after the stop goes on as the next phrase, to its command or to the model. */
    @GameTest(template = "empty")
    public static void anOrderAfterAStopIsHeard(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String[] row : new String[][]{
                // {phrase, the order after the stop, its command or null for the model}
                {"Олег стоп. А теперь добудь камень, создай печь", "добудь камень, создай печь", null}, {"стоп. А теперь добудь 5 камня", "добудь 5 камня", "companion work gather_stone 5 resources"},
                {"стоп а теперь добудь камень", "добудь камень", "companion work gather_stone 8 resources"}, {"Стоп, теперь иди за мной", "иди за мной", "companion follow"},
                {"Стоп, лучше построй дом", "построй дом", "companion work build_house 1 resources"}, {"Остановись, а потом сделай меч", "потом сделай меч", null},
                {"Олег, стоп! Олег, надень шлем", "Олег, надень шлем", "companion equip helmet head"}, {"СТОП. ТЕПЕРЬ СНИМИ ШЛЕМ", "СНИМИ ШЛЕМ", "companion unequip head"},
                {"Отмена. Принеси воды", "Принеси воды", "companion work obtain_item 1 minecraft:water_bucket give"}, {"Хватит копать, теперь защищай меня", "защищай меня", "companion guard"},
                {"Стоп. Хватит. Иди ко мне!", "Иди ко мне!", "companion summon"}, {"Положи топор. Возьми кирку", "Возьми кирку", "companion equip pickaxe mainhand"},
                {"Стоп! Копай камень, пока не скажу стоп", "Копай камень, пока не скажу стоп", null}, {"Стоп. Добудь камень. Потом сделай печь", "Добудь камень. Потом сделай печь", null},
                {"Стоп. Ты что делаешь? Иди сюда", "Иди сюда", null}, {"Стоп. Не копай тут, иди сюда", "Не копай тут, иди сюда", null},
                {"Стоп. Я сказал, камень добудь, а не дерево", "Я сказал, камень добудь, а не дерево", null}, {"Стоп. Мне пять досок сделай", "Мне пять досок сделай", null},
                {"Стоп, а теперь давай построим дом", "давай построим дом", null}, {"Стоп. Теперь надо добыть железо", "надо добыть железо", null},
                {"Стоп. А теперь можешь принести воды?", "можешь принести воды?", null}, {"Стоп. Дай Васе кирку", "Дай Васе кирку", null},
                {"Стоп. Добудь камень потом сделай печь", "Добудь камень потом сделай печь", null}, {"Стоп. Дай поесть, если есть", "Дай поесть, если есть", null},
                {"Стоп. Жди меня здесь", "Жди меня здесь", "companion stay"}, {"Стоп. Займись делом", "Займись делом", "companion autonomy on"},
                {"Копай. Стоп. Копай. Теперь стоп. А теперь иди за мной", "иди за мной", "companion follow"}, {"Стоп. Погуляй", "Погуляй", "companion roam"}}) {
            var said = CompanionAfterStop.split(row[0], "Олег");
            if (said == null || !said.order().equals(row[1]) || !Objects.equals(CompanionLocalCommands.route(said.order(), "Олег"), row[2])
                    || !"companion stop".equals(CompanionLocalCommands.route(said.stop(), "Олег"))) wrong.add(row[0] + " → " + said);
        }
        h.assertTrue(wrong.isEmpty(), "The order after the stop is lost or not the one said: " + wrong);
        h.succeed();
    }

    /** An order is known by the form of its words, not by a list of works: whatever verb the player takes, the model is to hear it. */
    @GameTest(template = "empty")
    public static void anyVerbOfAnOrderIsHeardAfterAStop(GameTestHelper h) {
        List<String> lost = new ArrayList<>();
        for (String order : List.of("встань здесь", "стреляй в него!", "дерись", "сражайся с ним", "прогуляйся вокруг дома", "играй на гитаре", "вырой яму", "рой вниз", "постриги овцу", "греби к берегу", "разожги костёр",
                "расскажи анекдот", "скажи, пожалуйста, анекдот", "скажи мне пароль", "поздоровайся со зрителями", "нарисуй карту", "открой дверь", "закрой за собой дверь", "подпрыгни", "присядь", "сядь в лодку", "оседлай лошадь",
                "отвяжи собаку", "уворачивайся", "отступай!", "отойди от меня", "отправляйся домой", "спрячься в доме", "прикройся щитом", "переоденься в алмазку", "взорви тут всё", "возведи стену", "заточи меч", "замани крипера",
                "поверни налево", "подплыви ко мне", "подъедь ко мне", "подвинься", "впусти меня", "очисти инвентарь", "верни кирку", "валите дерево", "дострой дом", "закончи дом", "брось мне кирку", "оставь вещи в сундуке",
                "положи это в сундук", "посмотри в сундук", "держись рядом", "будь рядом", "овец постриги", "быстро развернись", "ты копай тут", "иди-ка сюда", "слушай, принеси воды", "если увидишь железо, добудь его",
                // Not told to him alone, and the same work.
                "давай погуляем", "давай поиграем в прятки", "давай подерёмся", "можешь открыть дверь?", "можешь помочь?", "можешь установить печку?", "надо осветить пещеру", "строим дом", "копаем вниз", "идём домой", "бежим!", "будем строить дом"))
            for (String stop : List.of("Стоп. ", "Олег, стоп! А теперь ", "Остановись, лучше ")) {
                var said = CompanionAfterStop.split(stop + order, "Олег");
                if (said == null || !said.order().equals(order)) lost.add(stop + order + " → " + said);
            }
        h.assertTrue(lost.isEmpty(), "Orders lost after a stop: " + lost);
        h.succeed();
    }

    /** The other side: talk, a question, a no, one more stop, and plain words that end like a verb told to him. */
    @GameTest(template = "empty")
    public static void talkAfterAStopIsNoOrder(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String talk : List.of("не стреляй", "больше не стреляй в меня", "никуда не ходи", "ничего не ломай", "пока не копай", "нельзя ломать мой дом", "попробуй не копать", "можешь не копать?",
                "скажи, что ты делаешь", "скажи мне, зачем ты копаешь", "скажи", "объясни, почему ты там", "какой блок копаешь?", "как ты это сделал?", "что делаем?",
                "хватит играть", "всё, хватит", "всё", "подожди", "замри", "тормози", "прекрати", "перестань ломать", "бросай копать", "закончи копать", "продолжай работу", "успокойся", "отстань", "отдохни", "помолчи",
                "сделай перерыв", "можешь остановиться?", "давай остановимся", "давай сделаем паузу", "давай подождём", "давай подумаем", "давай закончим", "давай продолжим", "давай потом построим", "надо быть осторожнее", "лучше подождём",
                "извини, это я случайно", "прости меня", "забудь про это", "оставь это", "оставь меня в покое", "смотри, крипер!", "смотри куда идёшь", "смотри не упади", "слушай меня", "берегись!", "будь осторожнее", "возьми себя в руки", "иди ты",
                "дай мне дом достроить", "мне надо дом достроить", "дай мне дерево срубить", "давай я попробую построить дом", "дай мне самому дом построить",
                "дай мне спокойно поиграть", "надо ли строить дом?", "мне надо отойти", "мне пора идти", "я сам построю", "потом построим", "умрём же", "посмотрим",
                "мой дом горит", "большой дом получился", "камни кончились", "меди тут нет", "вещи мои где?", "это мои вещи", "двери закрыты", "люди, помощь нужна", "зомби сзади", "скорей!", "ночь уже", "очень темно", "здесь лава", "проблем нет", "шлем потерял"))
            for (String stop : List.of("Стоп. ", "Олег, стоп! А теперь ", "Остановись, лучше ")) {
                var said = CompanionAfterStop.split(stop + talk, "Олег");
                if (said != null) wrong.add(stop + talk + " → " + said);
            }
        h.assertTrue(wrong.isEmpty(), "Talk taken for a new order: " + wrong);
        h.succeed();
    }

    /** «Добудь 10 камня и остановись. Потом построй дом»: the stop ends another order or is for later, and cut there half of what was asked would be lost: he only stops. */
    @GameTest(template = "empty")
    public static void aStopThatEndsAnotherOrderIsNotCutOff(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String said : List.of("Добудь 10 камня и остановись. Потом построй дом", "Иди до реки и остановись. Потом построй дом", "Добудь камень, потом остановись. Затем построй дом", "Добудь камень. Потом остановись. Потом построй дом",
                "Добудь камень. И остановись. Потом построй дом", "Когда дойдёшь, остановись. Потом построй дом", "Остановись у реки. Потом построй дом"))
            if (CompanionAfterStop.split(said, "Олег") != null || !"companion stop".equals(CompanionLocalCommands.route(said, "Олег"))) wrong.add(said + " → " + CompanionAfterStop.split(said, "Олег"));
        // Before the stop there is no order, or it has a stop of its own.
        for (String said : List.of("Не копай, стоп. А теперь иди сюда", "Ты куда копаешь, стоп! Иди сюда", "Перестань копать и остановись. Теперь иди сюда", "Копай. Стоп. Иди сюда", "Добудь 10 камня и остановись. Потом построй дом. Стоп. Иди сюда")) {
            var cut = CompanionAfterStop.split(said, "Олег");
            if (cut == null || !cut.order().equalsIgnoreCase("иди сюда")) wrong.add(said + " → " + cut);
        }
        h.assertTrue(wrong.isEmpty(), "Cut at a stop that ends another order, or not cut at one that does not: " + wrong);
        h.succeed();
    }

    /** «Стой. А теперь добудь камень, создай печь» lost the order as «стоп» did. What «стой» never swallowed goes its own way whole. */
    @GameTest(template = "empty")
    public static void anOrderAfterAStayIsHeard(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String[] row : new String[][]{{"Стой. А теперь добудь камень, создай печь", "добудь камень, создай печь"}, {"Олег, стой! Иди ко мне", "Иди ко мне"}, {"Стой, лучше построй дом", "построй дом"}, {"Стой. Встань здесь", "Встань здесь"}}) {
            var said = CompanionAfterStop.split(row[0], "Олег");
            if (said == null || !said.order().equals(row[1]) || !"companion stay".equals(CompanionLocalCommands.route(said.stop(), "Олег"))) wrong.add(row[0] + " → " + said);
        }
        for (String said : List.of("Стой! Не копай", "Стой. Ты что делаешь?", "Стой. Стой!", "Стой. Жди меня здесь", "Иди сюда. Стой", "Стой. Добудь камень. Стоп", "Стой здесь, а потом иди за мной",
                "Добудь камень и стой. А теперь построй дом", "Не стой столбом. Копай"))
            if (CompanionAfterStop.split(said, "Олег") != null) wrong.add(said + " → " + CompanionAfterStop.split(said, "Олег"));
        h.assertTrue(wrong.isEmpty(), "«Стой» with an order after it: " + wrong);
        h.succeed();
    }

    /** «Олег! Подбери ещё»: the look for a stop in the first half is no new order, and «ещё» is still the chicken he picked up. */
    @GameTest(template = "empty")
    public static void theLookForAStopKeepsWhatHePickedUp(GameTestHelper h) {
        CompanionPickUpCommands.remember(new PlannedAction("pick_up", 0, 64, "minecraft:chicken"));
        var said = CompanionAfterStop.split("Олег! Подбери ещё", "Олег");
        String command = CompanionLocalCommands.route("Олег! Подбери ещё", "Олег");
        CompanionPickUpCommands.forget();
        h.assertTrue(said == null && "companion work pick_up 64 minecraft:chicken".equals(command), "«Ещё» is no more the chicken: " + said + ", " + command);
        h.succeed();
    }

    /** With no clear order in the words after it a «стоп» only stops; and a phrase that is no «стоп» is not cut in two. */
    @GameTest(template = "empty")
    public static void aStopInDoubtOnlyStops(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String said : List.of("стоп", "Олег, стоп!", "Стоп. Стоп. Стоп.", "стоп, не копай", "Стоп. Не копай", "остановись, хватит", "Остановись. Хватит.", "стоп, ты что делаешь",
                "Стоп. Ты что делаешь?", "Стоп. А почему ты дальше не слушаешь?", "Стоп. Куда ты копаешь?", "Стоп. Стой!", "Стоп. Подожди, дай подумать", "Стоп. Дай я сам",
                "Стоп. Дай мне пару минут", "Стоп. Больше не копай", "Стоп. Не надо ничего строить", "Стоп, лучше не надо", "Стоп. Теперь не копай здесь", "Стоп. Перестань строить",
                "Стоп. Потом докопаешь", "Стоп, потом продолжим", "Стоп. Продолжай", "Стоп. Теперь моя очередь копать", "Стоп. Теперь я буду строить", "Стоп. Давай я буду копать",
                "Стоп. Дом потом дострой", "Стоп. Построй дом позже", "Хватит строить. Дом потом дострой", "Стоп, потом докопай", "Стоп. Построй дом завтра",
                "Стоп. Теперь надо подумать", "Стоп. Давай поговорим", "Стоп. Надо было копать там", "Стоп. Кто сказал копай?", "Стоп. Я не говорил копай", "Стоп. Мы пошли не туда",
                "Стоп. Ты построил криво", "Стоп. Как построить дом?", "Стоп. Лучше бы ты копал", "Стоп. Сделай паузу", "Стоп. Брось это", "Стоп. Держись", "Стоп. Спасибо", "Стоп. Тут крипер!",
                // The last word is a stop again, and a comma alone parts no new order from it.
                "Стоп. Копай. Стоп!", "Стоп. Построй дом. Отмена", "Стоп. А теперь хватит копать", "Добудь камень, стоп", "Стоп, добудь камень"))
            if (CompanionAfterStop.split(said, "Олег") != null || !"companion stop".equals(CompanionLocalCommands.route(said, "Олег"))) wrong.add(said + " → " + CompanionAfterStop.split(said, "Олег"));
        for (String said : List.of("Добудь камень. А теперь построй дом", "копай, пока не скажу стоп. Потом построй дом", "Веди на север, пока не скажу стоп. Потом иди домой",
                "Отмени цель. Построй дом", "Не останавливайся. Копай дальше", "иди сюда, теперь стой"))
            if (CompanionAfterStop.split(said, "Олег") != null) wrong.add(said + " → " + CompanionAfterStop.split(said, "Олег"));
        h.assertTrue(wrong.isEmpty(), "Taken for a stop and a new order: " + wrong);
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

    /** The router's question about a marker's name instead of an order. */
    private static boolean asks(String route) { return route != null && route.startsWith(CompanionLocalCommands.PLACE_QUESTION); }

    private static void routes(GameTestHelper h, List<String> markers, String wanted, String... phrases) {
        for (String said : phrases) {
            String route = CompanionLocalCommands.route(said, "Олег", RU, markers, true);
            h.assertTrue(java.util.Objects.equals(wanted, route), "«" + said + "» with " + markers + " → " + route + ", wanted " + wanted);
        }
    }

    /** «Запомни, меня зовут Вася» saved a marker «меня зовут вася»: only a word that points at the spot makes a marker. */
    @GameTest(template = "empty")
    public static void aFactToRememberIsNoMarker(GameTestHelper h) {
        List<String> none = List.of();
        routes(h, none, null, "запомни, меня зовут Вася", "Запомни: не трогай мои сундуки", "запомни, что я живу у моря", "Запомни, я люблю кошек",
                "запомни: следуй за мной только ночью", "запомни это: я люблю кошек", "запомни это место, мне тут нравится", "запомни это место и пойдём дальше");
        for (String said : List.of("запомни это место", "Отметь это место на карте", "отметь на карте это место", "Запомни это место, пожалуйста",
                "запомни, пожалуйста, это место", "запомни это место, Олег")) {
            var place = CompanionPlaceSpeech.parse(said, "Олег", none, true);
            h.assertTrue(place.kind() == CompanionPlaceSpeech.Kind.EMPTY_NAME, "«" + said + "»: " + place);
            h.assertTrue(asks(CompanionLocalCommands.route(said, "Олег", RU, none, true)), "Not asked for the name: " + said);
        }
        routes(h, none, "companion place remember дача", "запомни это место, дача", "запомни это дача", "Олег, отметь это место на карте, дача",
                "запомни, пожалуйста, это место, дача", "запомни, здесь дача", "запомни место: дача", "запомни это место как дача, пожалуйста");
        h.succeed();
    }

    /** «Сходи в лес, наруби дров» was answered with a question about a marker «лес, наруби дров», and nothing was done. */
    @GameTest(template = "empty")
    public static void anErrandInAPlaceIsNoMarkerQuestion(GameTestHelper h) {
        List<String> none = List.of(), well = List.of("колодец");
        for (List<String> markers : List.of(none, well)) {
            routes(h, markers, null, "Сходи в лес, наруби дров", "сходи в лес наруби дров", "иди в лес и добудь дерево", "сходи в шахту за железом",
                    "сходи в лес, жди там", "сходи в лес, пожалуйста, наруби дров", "иди в дом, жди там", "отнеси еду к озеру и возвращайся");
            routes(h, markers, "companion follow", "Пойдём со мной в шахту", "иди за мной в шахту", "Пошли со мной к озеру, Олег!");
            routes(h, markers, "companion goal resume", "Вернись к работе", "возвращайся к своим делам", "Олег, вернись к работе, пожалуйста");
            for (String said : List.of("иди к озеру", "иди к озеру, пожалуйста", "иди к озеру, Олег", "иди к северной ферме"))
                h.assertTrue(asks(CompanionLocalCommands.route(said, "Олег", RU, markers, true)), "An unknown name is no longer asked about: " + said);
        }
        routes(h, well, "companion place go колодец", "иди к колодцу", "иди к колодцу, пожалуйста", "иди к колодцу, Олег");
        // A condition waits for something: no resume on the spot.
        routes(h, none, null, "вернись к работе, когда поешь");
        routes(h, List.of("работа"), "companion place go работа", "вернись к работе");
        h.succeed();
    }

    /** «Отнеси вещи в сундук» was answered «Меток пока нет», while «сложи вещи в сундук» stored them. */
    @GameTest(template = "empty")
    public static void carryingIntoAChestStoresTheThings(GameTestHelper h) {
        List<String> none = List.of(), well = List.of("колодец");
        for (List<String> markers : List.of(none, well)) {
            routes(h, markers, "companion work store_items 1 resources", "Отнеси вещи в сундук", "Олег, отнеси вещи в сундук, пожалуйста", "занеси ресурсы в сундук");
            routes(h, markers, "companion work store_items 1 all", "Перенеси всё в сундук");
            routes(h, markers, "companion work store_items 0 resources minecraft:barrel", "Занеси ресурсы в бочку");
            routes(h, markers, null, "Отнеси железо в печь", "отнеси вещи в мой сундук", "отнеси вещи к сундуку", "отнеси вещи в сундук, жди там",
                    "отнеси вещи в сундук и иди домой");
            h.assertTrue(asks(CompanionLocalCommands.route("отнеси вещи к озеру", "Олег", RU, markers, true)), "An unknown place is no longer asked about");
        }
        routes(h, List.of("сундук"), "companion place carry сундук", "отнеси вещи в сундук");
        h.succeed();
    }

    /** «Забудь, я сам» was answered about markers, and «забудь, дачу потом достроим» took the marker «дача» off the list. */
    @GameTest(template = "empty")
    public static void droppingTheSubjectLeavesTheMarkersAlone(GameTestHelper h) {
        List<String> none = List.of(), dacha = List.of("дача", "колодец");
        for (List<String> markers : List.of(none, dacha))
            routes(h, markers, null, "Забудь, я сам", "забудь я сам", "Забудь", "забудь это", "Забудь, неважно", "Забудь, дачу потом достроим",
                    "забудь, дом я сам дострою", "Забудь, всё", "забудь, пожалуйста, всё", "забудь всё, Олег",
                    "Забудь. Неважно.", "Забудь! Всё.", "Забудь. Дачу потом достроим.");
        routes(h, dacha, "companion place forget дача", "забудь дачу", "забудь, дачу", "забудь мою дачу", "забудь дачу, Олег", "забудь дачу, пожалуйста", "забудь дачу, ладно?",
                "забудь метку дачу", "удали метку дача");
        routes(h, dacha, "companion place forget колодец", "забудь этот колодец", "забудь наш колодец");
        routes(h, dacha, "companion place forget дачу и колодец", "забудь дачу и колодец");
        h.assertTrue(CompanionPlaceSpeech.parse("забудь метку колодца", "Олег", List.of("колодец", "колодцы"), true).kind()
                == CompanionPlaceSpeech.Kind.AMBIGUOUS, "Two markers fit one place: the question is gone");
        // An unknown name, and a saved one with more beside it: a question, and the marker stays.
        for (String said : List.of("забудь озеро", "забудь дом", "забудь наш дом", "забудь дачу достроим завтра", "забудь старую дачу"))
            h.assertTrue(asks(CompanionLocalCommands.route(said, "Олег", RU, dacha, true)), "No question for: " + said);
        h.succeed();
    }

    /** «Иди к руинам» was answered «Не знаю метки «руинам». Известные метки: «руины»»: a name is known in any of its case forms. */
    @GameTest(template = "empty")
    public static void aMarkerIsKnownInEveryCaseForm(GameTestHelper h) {
        String[][] table = {
                {"руины", "иди к руинам", "сходи на руины", "доберись до руин"}, {"горы", "иди к горам", "сходи в горы"}, {"скалы", "проведи меня к скалам"},
                {"острова", "отведи меня к островам", "иди на острова"}, {"поля", "иди к полям"}, {"грядки", "подойди к грядкам"}, {"колодцы", "иди к колодцам"},
                {"остров", "иди к острову", "доберись до острова"}, {"сарай", "иди к сараю", "дойди до сарая"}, {"ручей", "иди к ручью", "дойди до ручья"},
                {"яма", "иди к яме", "иди в яму", "дойди до ям"}, {"ад", "иди в ад", "дойди до ада", "иди к аду"}, {"дно", "сходи на дно", "иди ко дну"},
                {"старая шахта", "сходи в старую шахту", "иди к старой шахте", "дойди до старой шахты"}, {"новая база", "беги на новую базу"},
                {"верхняя дача", "иди на верхнюю дачу"}, {"большое озеро", "иди к большому озеру", "сходи на большое озеро"},
                {"старые ворота", "иди к старым воротам"}, {"база2", "иди на базу2"}, {"дом2", "иди к дому2"},
                // What was known before stays known.
                {"дача", "иди на дачу"}, {"колодец", "иди к колодцу"}, {"замок", "иди к замку"}, {"вигвам", "иди к вигваму"}, {"башня", "иди к башне"},
                {"станция", "сходи на станцию"}, {"железный рудник", "проведи меня до железного рудника"}, {"дом друга", "иди к дому друга"}};
        for (String[] row : table) for (int at = 1; at < row.length; at++) routes(h, List.of(row[0]), "companion place " + (row[at].startsWith("проведи") || row[at].startsWith("отведи") ? "lead " : "go ") + row[0], row[at]);
        routes(h, List.of("старая шахта"), "companion place guard старая шахта", "охраняй старую шахту");
        routes(h, List.of("лесная поляна"), "companion place carry лесная поляна", "отнеси ресы на лесную поляну");
        // Another word that only begins or ends like the name is still asked about, never walked to.
        for (String[] pair : new String[][]{{"остров", "иди к островку"}, {"островок", "иди к острову"}, {"огород", "иди в город"}, {"город", "иди в огород"},
                {"база", "иди на базар"}, {"гора", "иди в город"}, {"поле", "иди на поляну"}, {"шахта", "иди к шахтеру"}, {"кузница", "иди к кузнецу"},
                {"дом", "иди к дыму"}, {"дом", "иди к дому2"}, {"дом2", "иди к дому22"}, {"мост", "иди к морю"}, {"старая шахта", "иди в шахту"}}) {
            String route = CompanionLocalCommands.route(pair[1], "Олег", RU, List.of(pair[0]), true);
            h.assertTrue(asks(route), "«" + pair[1] + "» with «" + pair[0] + "» → " + route);
        }
        // More than a walk, a question or a refusal is the model's, whatever form the name has.
        routes(h, List.of("старая шахта"), null, "сходи в старую шахту за железом", "сходи в старую шахту и принеси угля", "не ходи в старую шахту",
                "где старая шахта?", "далеко до старой шахты?", "ты был в старой шахте?", "иди в старую шахту, потом домой");
        h.succeed();
    }

    /** With «шахта» and «старая шахта» saved, «иди к старой шахте» asked «какую ты имеешь в виду?» however often the full name was said. */
    @GameTest(template = "empty")
    public static void theLongerNameIsThePlaceMeant(GameTestHelper h) {
        List<String> mines = List.of("шахта", "старая шахта"), homes = List.of("дом", "дом друга", "колодец"), dachas = List.of("дача", "дача 2");
        routes(h, mines, "companion place go старая шахта", "иди к старой шахте", "сходи в старую шахту");
        routes(h, mines, "companion place guard старая шахта", "охраняй старую шахту");
        routes(h, mines, "companion place carry старая шахта", "отнеси ресы в старую шахту");
        routes(h, mines, "companion place forget старая шахта", "забудь старую шахту");
        routes(h, mines, "companion place go шахта", "иди к шахте");
        routes(h, homes, "companion place go дом друга", "иди к дому друга");
        routes(h, homes, "companion place forget дом друга", "забудь дом друга");
        routes(h, homes, "companion place go дом", "иди домой", "иди к дому");
        routes(h, dachas, "companion place go дача 2", "иди на дачу 2");
        routes(h, dachas, "companion place go дача", "иди на дачу");
        routes(h, List.of("сад", "огород", "сад и огород"), "companion place go сад и огород", "иди к саду и огороду");
        // Two places in one phrase are still two, the shorter name among them.
        routes(h, mines, null, "иди к старой шахте, потом к шахте", "иди к шахте, потом к старой шахте", "иди к новой шахте");
        routes(h, mines, "companion place forget старую шахту и шахту", "забудь старую шахту и шахту");
        // The name said word for word is that name; a form that both have is still one question.
        List<String> wells = List.of("колодец", "колодцы");
        routes(h, wells, "companion place forget колодец", "забудь колодец");
        routes(h, List.of("остров", "острова"), "companion place go острова", "иди на острова");
        for (String said : List.of("иди к колодцу", "забудь метку колодца", "охраняй колодцев"))
            h.assertTrue(asks(CompanionLocalCommands.route(said, "Олег", RU, wells, true)), "Not asked which one: " + said);
        h.assertTrue(asks(CompanionLocalCommands.route("дойди до лагеря", "Олег", RU, List.of("лагерь", "лагеря"), true)), "Not asked which camp");
        // In a boat «тому» is the island under the crosshair and «другому» one that has no name: he does not sail back to the marker.
        List<String> shores = List.of("остров", "ручей", "другой берег");
        routes(h, shores, "companion work row_boat 1 ride:landmark", "плыви к тому острову", "греби к этому острову");
        routes(h, shores, null, "плыви к другому острову", "отвези меня к соседнему острову");
        routes(h, shores, "companion work row_boat 1 ride:marker:острову", "плыви к острову");
        routes(h, shores, "companion work row_boat 1 ride:marker:другому берегу", "плыви к другому берегу");
        // «Шахты» after «до» and «метку» is «шахта» as well: it is asked about, and nothing is forgotten by a guess.
        List<String> pits = List.of("шахта", "шахты", "остров", "острова", "дача");
        for (String said : List.of("дойди до шахты", "доберись до острова", "отнеси ресы до шахты", "охраняй вход у шахты", "забудь метку шахты", "удали точку острова",
                "забудь метку шахты и дачу")) {
            var place = CompanionPlaceSpeech.parse(said, "Олег", pits, true);
            String both = said.contains("шахты") ? "«шахта», «шахты»" : "«остров», «острова»";
            h.assertTrue(place.kind() == CompanionPlaceSpeech.Kind.AMBIGUOUS && place.question().contains(both), "Not asked which one: " + said + " → " + place);
        }
        routes(h, pits, "companion place go шахты", "иди на шахты");
        routes(h, pits, "companion place go остров", "иди на остров");
        routes(h, pits, "companion place forget шахты", "забудь шахты");
        routes(h, pits, "companion place forget шахта", "забудь метку шахта");
        routes(h, wells, "companion place forget колодцы", "забудь метку колодцы");
        routes(h, List.of("шахта", "дача"), "companion place go шахта", "дойди до шахты");
        routes(h, List.of("шахты", "дача"), "companion place forget шахты", "забудь метку шахты");
        routes(h, pits, null, "дойди до шахты, потом до дачи");
        h.succeed();
    }

    /** «Запомни это место, здесь спавнер» saved «здесь спавнер», and «иди к спавнеру» did not know it: only the name is the name. */
    @GameTest(template = "empty")
    public static void theNameIsWhatIsSaidAfterThePointer(GameTestHelper h) {
        List<String> none = List.of();
        String[][] table = {
                {"спавнер", "запомни это место, здесь спавнер", "отметь это место на карте, тут спавнер", "запомни это место, вот тут спавнер"},
                {"деревня", "запомни это место, тут деревня", "запомни это место, тут есть деревня", "запомни, тут деревня"},
                {"дача", "запомни это место под названием дача", "запомни это место под названием «дача»", "запомни это место, называется дача",
                        "запомни это место, это будет дача", "запомни это место, моя дача"},
                {"ферма", "запомни это место, здесь будет ферма", "запомни, здесь теперь наша ферма"}, {"портал", "запомни это место, тут находится портал"},
                {"железный рудник", "запомни это место под названием железный рудник"},
                {"шахта", "запомни, это наша шахта"}, {"старая шахта", "запомни это место, это наша старая шахта"},
                {"дом", "запомни, это наш дом", "запомни это место, это наш дом", "запомни это место, наш дом", "запомни, это мой дом", "Олег, запомни: это наш дом!"},
                // A name that only begins like such a word keeps all of it.
                {"тамбур", "запомни это место, тамбур"}, {"нашивка", "запомни это место, нашивка"}, {"море", "запомни это место, море"},
                {"наташин дом", "запомни это место, Наташин дом"}, {"тутовая роща", "запомни это место, тутовая роща"}, {"дом друга", "запомни это место, дом друга"}};
        for (String[] row : table) for (int at = 1; at < row.length; at++) routes(h, none, "companion place remember " + row[0], row[at]);
        for (String said : List.of("запомни это место, тут", "запомни это место, это наше")) {
            var place = CompanionPlaceSpeech.parse(said, "Олег", none, true);
            h.assertTrue(place.kind() == CompanionPlaceSpeech.Kind.EMPTY_NAME, "Not asked for the name: «" + said + "»: " + place);
        }
        // A sentence is still the model's, and the home that was understood as the home still is.
        routes(h, none, null, "запомни это место, здесь я живу", "запомни это место, тут мы живём", "запомни, это там, где мы были", "запомни это место, там где рыба",
                "запомни это место, назови его дача", "запомни это место, тут не копай", "запомни, это наш дом, не ломай его", "запомни, наш пароль вишня",
                "запомни, что тут деревня", "запомни, что это наш дом", "запомни, наш дом у реки", "это наш дом?", "тут деревня", "ты запомнил это место?");
        routes(h, none, "companion work set_home 1 resources", "это наш дом", "запомни, тут наш дом", "запомни это место как наш дом");
        h.assertTrue(CompanionLocalCommands.route("запомни, это наш дом", "Олег", RU, none, false) == null, "The markers are off: the home is the model's to name");
        // «Наш» in front of a known name is no second thing to do; «эта дача» may be the one he looks at, and «наша старая» another one.
        routes(h, List.of("дом", "дача"), "companion place go дом", "иди в наш дом", "иди к моему дому");
        routes(h, List.of("дом", "дача"), "companion place go дача", "иди на нашу дачу");
        routes(h, List.of("дом", "дача"), "companion place lead дача", "проведи меня к моей даче");
        routes(h, List.of("дом", "дача"), "companion place carry дом", "отнеси ресы в наш дом");
        routes(h, List.of("дом", "дача"), null, "иди на эту дачу", "иди на нашу старую дачу", "иди в наш дом и жди там", "иди на нашу дачу, потом домой");
        h.succeed();
    }

    /** Everyday words for orders that have a local command: they wait for no model. */
    @GameTest(template = "empty")
    public static void everydayWordsAreTheSameOrders(GameTestHelper h) {
        Map<String, List<String>> said = Map.of(
                "companion follow", List.of("пошли за мной", "Олег, пошли за мной", "пойдём за мной", "идём за мной!", "ну пошли за мной, Олег"),
                "companion summon", List.of("ко мне", "Олег, ко мне!", "ко мне, пожалуйста", "иди ко мне", "Олег, иди ко мне"),
                "companion work gather_wood 8 resources", List.of("добудь дерево", "Олег, добудь дерева", "добудь древесину", "добудь древесины",
                        "наруби дерева", "наруби древесины"),
                "companion work gather_wood 8 resources give", List.of("добудь мне дерева"),
                "companion work gather_wood 5 resources", List.of("добудь 5 древесины", "добудь 5 дерева"));
        List<String> wrong = new ArrayList<>();
        said.forEach((command, phrases) -> {
            for (String phrase : phrases) {
                String became = CompanionLocalCommands.route(phrase, "Олег", RU);
                if (!command.equals(became)) wrong.add(phrase + " → " + became);
            }
        });
        h.assertTrue(wrong.isEmpty(), "Not the order that was said: " + wrong);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void everydayWordsAmongOthersStayTheModels(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String phrase : List.of("не ходи за мной", "не пошли за мной", "пошли за мной волка", "пошли за мной?", "пошли его ко мне", "ко мне идёт крипер",
                "кто ко мне пришёл?", "почему ты не идёшь ко мне", "ко мне?", "ко мне, Олег?", "не ко мне", "добудь дерево и сделай верстак", "сколько дерева добудь",
                "добудь дерево не здесь", "не добудь дерево", "ты добудешь дерево?", "принеси дерево", "принеси дерево сюда", "принеси всю древесину", "добудь всё дерево", "добудь много дерева", "добудь ещё дерева", "скрафти кирку из алмазов", "хочу кирку", "зачем скрафтил кирку")) {
            String became = CompanionLocalCommands.route(phrase, "Олег", RU);
            if (became != null) wrong.add(phrase + " → " + became);
        }
        h.assertTrue(wrong.isEmpty(), "Taken for a local order: " + wrong);
        h.succeed();
    }
}
