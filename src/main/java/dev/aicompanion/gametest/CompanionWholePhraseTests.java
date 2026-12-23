package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.client.CompanionBlockOrder;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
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
