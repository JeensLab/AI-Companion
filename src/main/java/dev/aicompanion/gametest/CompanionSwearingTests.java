package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionPersonality;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionDecency;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** «Мат в речи» off: the prompt asks for none, and a model that swears all the same is softened before the chat and the voice. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSwearingTests {
    private static final Pattern SWEAR = Pattern.compile("(?iu)бля|заеб|подъеб|нахрена|хуй|пизд");

    @GameTest(template = "empty")
    public static void commonSwearingIsSoftenedAndTheMeaningStays(GameTestHelper h) {
        String[][] pairs = {{"Бля, лава рядом!", "Блин, лава рядом!"}, {"Сам поешь, я тоже голоден, бля.", "Сам поешь, я тоже голоден, блин."},
                {"Заебись копнули!", "Отлично копнули!"}, {"Нахрена тебе столько земли?", "Зачем тебе столько земли?"},
                {"Иди нахуй, крипер!", "Иди нафиг, крипер!"}, {"Пиздец, крипер.", "Капец, крипер."}, {"Охуенный дом.", "Офигенный дом."},
                {"Ёбаный скелет!", "Долбаный скелет!"}, {"Какая-то хуйня.", "Какая-то фигня."}, {"Меня это заебало.", "Меня это задолбало."},
                {"Вот мудак этот крипер.", "Вот дурак этот крипер."}, {"БЛЯТЬ, упал.", "БЛИН, упал."}, {"Мне похуй на дождь.", "Мне пофиг на дождь."},
                {"Я заебался копать.", "Я задолбался копать."}, {"Бляяя, лава рядом!", "Блин, лава рядом!"}, {"Блят, крипер сзади!", "Блин, крипер сзади!"},
                {"Ебучий крипер сзади!", "Вонючий крипер сзади!"}, {"Там дохуя зомби, не лезь!", "Там дофига зомби, не лезь!"}, {"Ни хуя не вижу.", "Нифига не вижу."},
                {"Хули ты стоишь?", "Чего ты стоишь?"}, {"Эта сука взорвала дом.", "Эта зараза взорвала дом."}, {"Эти суки меня окружили.", "Эти заразы меня окружили."},
                {"Убью эту суку!", "Убью эту заразу!"}, {"Потом сука крипер вылез.", "Потом зараза крипер вылез."}, {"Бл*ть, упал.", "Блин, упал."}, {"Ёб твою мать, крипер!", "Ёлки-палки, крипер!"},
                // Latin look-alikes read the same on screen.
                {"Бля, xуйня вышла.", "Блин, фигня вышла."}};
        for (String[] pair : pairs) {
            String said = CompanionDecency.clean(pair[0], false);
            h.assertTrue(said.equals(pair[1]), "«" + pair[0] + "» became «" + said + "»");
        }
        h.succeed();
    }

    /** Nothing but pronouns and the like is left of these: they go whole, and nothing beside them does. */
    @GameTest(template = "empty")
    public static void aSwearWithNothingToSayBesideItTakesItsSentence(GameTestHelper h) {
        for (String bad : new String[]{"Они выебываются.", "Распиздяй ты.", "Подзаебался я.", "Х*й там.", "Он ёбнутый совсем.", "**Он** ёбнутый.", "Это охуительно.", "Ты какой-то ёбнутый сегодня.", "А ты, еблан?"}) {
            String said = CompanionDecency.clean("Лава рядом. " + bad, false);
            h.assertTrue(said.equals("Лава рядом."), "Passed: " + said);
        }
        h.succeed();
    }


    @GameTest(template = "empty")
    public static void aWarningOfOneSentenceIsNeverSilenced(GameTestHelper h) {
        String said = CompanionDecency.clean("Уёбывай, крипер сзади!", false);
        h.assertTrue(said.equals("Беги, крипер сзади!"), "Said: «" + said + "»");
        h.succeed();
    }

    /** A warning keeps its words whatever stands beside it: only the swear word goes. */
    @GameTest(template = "empty")
    public static void aWarningBesideOtherSentencesIsNeverLost(GameTestHelper h) {
        String[][] pairs = {{"Уёбывай, крипер сзади! Я прикрою.", "Беги, крипер сзади! Я прикрою."}, {"Ладно. Не подходи к ёбнутому криперу!", "Ладно. Не подходи к криперу!"},
                {"Не лезь, там ёбнутая лава! Я за тобой.", "Не лезь, там лава! Я за тобой."}, {"Я тут. Уёбывай, крипер сзади!", "Я тут. Беги, крипер сзади!"},
                {"Осторожно, ебейший обрыв! Ладно.", "Осторожно, обрыв! Ладно."}, {"Ладно. Там охуеть сколько пауков, назад, распиздяй!", "Ладно. Там офигеть сколько пауков, назад!"},
                {"Съёбывай от крипера! Я прикрою.", "Беги от крипера! Я прикрою."}, {"Я тут. Уёбывайте отсюда!", "Я тут. Бегите отсюда!"}, {"Съебись!", "Беги!"},
                {"Пиздуй от лавы.", "Беги от лавы."}, {"Хуярь скелета! Я прикрою.", "Бей скелета! Я прикрою."}, {"TNT под дверью, распиздяй! Я снаружи.", "TNT под дверью! Я снаружи."}, {"Обернись, еблан! Он за тобой.", "Обернись! Он за тобой."}, {"Пиздуй в дом! Ночь.", "Беги в дом! Ночь."}, {"Не наебнись с обрыва! Держись левее.", "Не свались с обрыва! Держись левее."},
                {"Съёбывайся оттуда! Я жду.", "Беги оттуда! Я жду."}, {"Хуячь блок под себя, лава! Я рядом.", "Ставь блок под себя, лава! Я рядом."}, {"Крипер щас ебанёт! Отходи.", "Крипер щас долбанёт! Отходи."},
                {"Хуячьте его, распиздяи, крипер рядом! Ладно.", "Бейте его, крипер рядом! Ладно."}, {"Сьебался зомби.", "Сбежал зомби."}};
        for (String[] pair : pairs) {
            String said = CompanionDecency.clean(pair[0], false);
            h.assertTrue(said.equals(pair[1]), "«" + pair[0] + "» became «" + said + "»");
            h.assertTrue(CompanionDecency.clean(pair[0], true).equals(pair[0]), "Changed with the switch on: " + pair[0]);
        }
        h.succeed();
    }

    /** Only the swear word goes, whatever the sentence is about, wherever the word stands and whatever is said beside it: no list of dangers decides. */
    @GameTest(template = "empty")
    public static void aSwearTakesNoOtherWordWithIt(GameTestHelper h) {
        said(h, new String[][]{{"Там ёбнутая ловушка!", "Там ловушка!"}, {"Там ёбнутая ловушка! Я за тобой.", "Там ловушка! Я за тобой."}, {"Я здесь. Там ёбнутая ловушка!", "Я здесь. Там ловушка!"},
                {"Не открывай этот ёбнутый сундук-ловушку! Я снаружи.", "Не открывай этот сундук-ловушку! Я снаружи."}, {"Я прикрою. Впереди ёбнутая растяжка!", "Я прикрою. Впереди растяжка!"},
                {"Там ловушка ёбнутая! Я за тобой.", "Там ловушка! Я за тобой."}, {"Ловушка ёбнутая! Я тут.", "Ловушка! Я тут."}, {"Тут растяжка ёбнутая, не дёргай! Я за тобой.", "Тут растяжка, не дёргай! Я за тобой."},
                {"Он ёбнутую ловушку поставил! Я за тобой.", "Он ловушку поставил! Я за тобой."}, {"Там **ёбнутая** ловушка! Жди.", "Там ловушка! Жди."}, {"Там ёбнутые 5 ловушек! Жди.", "Там 5 ловушек! Жди."},
                {"Там ёбнутая, хитрая ловушка! Жди.", "Хитрая ловушка! Жди."}, {"«Ёбнутая ловушка» готова. Жди.", "«ловушка» готова. Жди."}, {"Там ё*нутая ловушка! Я за тобой.", "Там ловушка! Я за тобой."},
                {"Там хитровыебанный механизм! Я за тобой.", "Там механизм! Я за тобой."}, {"Там нах*й ловушка! Жду.", "Там ловушка! Жду."}, {"Мост ёбнулся! Иди в обход.", "Мост! Иди в обход."},
                {"Факелов нихуища нет! Возвращаемся.", "Факелов нет! Возвращаемся."}, {"Не выёбывайся и копай вниз по одному. Ладно.", "И копай вниз по одному. Ладно."}, {"Иди в пизду. Ладно.", "Иди нафиг. Ладно."}});
        h.succeed();
    }

    /** A part of the sentence that says nothing without its swear word goes, the others stay; the common verbs have a mild word. */
    @GameTest(template = "empty")
    public static void theOtherPartsOfTheSentenceStay(GameTestHelper h) {
        said(h, new String[][]{{"Не открывай сундук, он ёбнутый! Я снаружи.", "Не открывай сундук! Я снаружи."}, {"Не бери эту кирку, она ёбнутая! Возьми мою.", "Не бери эту кирку! Возьми мою."},
                {"Не выёбывайся, там ловушка! Я рядом.", "Там ловушка! Я рядом."}, {"Не жми эту хуету! Я рядом.", "Не жми эту! Я рядом."}, {"Нам пизда, уходим! Свет есть.", "Уходим! Свет есть."},
                {"Не заходи туда, там раздатчик хуярит! Я снаружи.", "Не заходи туда, там раздатчик долбит! Я снаружи."}, {"Там ебашит лучник! Жду.", "Там долбит лучник! Жду."},
                {"Не жми кнопку, всё наебнётся! Я снаружи.", "Не жми кнопку, всё рухнет! Я снаружи."}, {"Мост разъебало, иди в обход! Я рядом.", "Мост разнесло, иди в обход! Я рядом."},
                {"Крипер нас сейчас выебет! Беги.", "Крипер нас сейчас прикончит! Беги."}, {"Кирка, которую ты проебал, лежит у печки.", "Кирка, которую ты потерял, лежит у печки."}});
        h.succeed();
    }

    /** The «не» inside a swear word stays with what it forbids. */
    @GameTest(template = "empty")
    public static void aBanDoesNotBecomeAnOrder(GameTestHelper h) {
        said(h, new String[][]{{"Нехуй лезть в лаву! Я рядом.", "Нечего лезть в лаву! Я рядом."}, {"Не хуй бить свинозомби!", "Нечего бить свинозомби!"}, {"Нехуя трогать чужой сундук!", "Нечего трогать чужой сундук!"},
                {"В пизду эту шахту, там лава!", "Нафиг эту шахту, там лава!"}, {"Я не ебу, где алмазы.", "Я не знаю, где алмазы."}, {"Я не пизжу, там алмазы.", "Я не вру, там алмазы."}});
        h.succeed();
    }

    /** A swear word said to him or set off by a comma takes nothing of what is said beside it, however short. */
    @GameTest(template = "empty")
    public static void aShortWarningBesideAnAddressStays(GameTestHelper h) {
        said(h, new String[][]{{"Не туда, еблан! Я снаружи.", "Не туда! Я снаружи."}, {"Не туда еблан! Я снаружи.", "Не туда! Я снаружи."}, {"Не здесь, еблан! Жду.", "Не здесь! Жду."},
                {"Сюда, распиздяй! Я прикрою.", "Сюда! Я прикрою."}, {"Ко мне, еблан! Крипер сзади.", "Ко мне! Крипер сзади."}, {"Они за тобой, распиздяй! Беги.", "Они за тобой! Беги."},
                {"Доски есть. Их 64, распиздяй!", "Доски есть. Их 64!"}, {"120 64 -300, распиздяй! Жду.", "120 64 -300! Жду."}, {"Да, распиздяй. Иду.", "Да. Иду."}});
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theLessCommonFormsAreSeenToo(GameTestHelper h) {
        said(h, new String[][]{{"Эти уёбки меня окружили!", "Эти меня окружили!"}, {"Там два уёбка с луками!", "Там два с луками!"}, {"Этот дом спизжен у жителей.", "Этот дом у жителей."}, {"Невъебенный дом вышел!", "Дом вышел!"},
                {"Ебошь скелета!", "Бей скелета!"}, {"Он доебся до меня.", "Он до меня."}, {"Отьебись от сундука, там TNT!", "Отстань от сундука, там TNT!"}, {"Кто-то спиздил алмазы.", "Кто-то стащил алмазы."},
                {"Сучий крипер взорвал дверь.", "Крипер взорвал дверь."}, {"Зае*ись! Копаем.", "Копаем."}, {"На**й отсюда, крипер!", "Отсюда, крипер!"}, {"Ё**ный крипер!", "Крипер!"}, {"Ху*ня. Пошли.", "Пошли."},
                {"**П*здец** как темно!", "Как темно!"}});
        h.succeed();
    }

    private static void said(GameTestHelper h, String[][] pairs) {
        for (String[] pair : pairs) {
            String said = CompanionDecency.clean(pair[0], false);
            h.assertTrue(said.equals(pair[1]), "«" + pair[0] + "» became «" + said + "»");
            h.assertTrue(CompanionDecency.clean(pair[0], true).equals(pair[0]), "Changed with the switch on: " + pair[0]);
        }
    }

    @GameTest(template = "empty")
    public static void aMaskedSwearWithAPrefixIsSeen(GameTestHelper h) {
        for (String bad : new String[]{"Совсем ох*ел?", "Мне пох@й.", "Он меня за*бал.", "Вот п*здец.", "Ты распи#дяй.", "Какая х**ня.", "Ни х#я себе.", "Это п**дец.", "Вот с*ка."}) {
            String said = CompanionDecency.clean("Ладно. " + bad, false);
            h.assertTrue(said.equals("Ладно."), "Passed: " + said);
        }
        said(h, new String[][]{{"Пошёл ты нах*й!", "Пошёл ты!"}, {"Иди нах**.", "Иди."}, {"Пи*дец кирке.", "Кирке."}, {"Ах*енно вышло.", "Вышло."}});
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void ordinaryWordsStayAsTheyAre(GameTestHelper h) {
        for (String good : new String[]{"Подстрахую тебя у лавы.", "Художник из меня худой.", "Бляха на ремне.", "Мандарины и хлеб.", "Небо чистое, тебе видно?",
                "Сук на дереве, сучок и сучья.", "Психую у костра.", "Похудел без еды.", "Требуется железо.", "Учебный бой, себе потребуется щит.",
                "Мудрый житель.", "Сухарь и сухой куст.", "Блин, капец как темно.", "Ухудшилось.", "Колебался у обрыва.", "Мебель в доме.", "Рубль и рублю дуб.",
                "Употреблять в пищу.", "Оскорблять не буду.", "Стебель бамбука.", "Обрубаю сухие суки.", "Слез с сука на землю.", "Блямба на стене.", "Подебоширить бы.", "**Лава** рядом, *стой*.", "Дебошир и вебсайт.", "**Хлеб** и *блок*.",
                "Лезь по суку наверх.", "Повис на толстом суку.", "Ползи по этому суку.", "Привязал верёвку к суку.", "Сижу на другом суку.", "**Бабочка** и *буквы*.", "Считаю: 2*2, x*y.", "Версия **21.1.x**, или **x**."})
            h.assertTrue(CompanionDecency.clean(good, false).equals(good), "Changed: " + CompanionDecency.clean(good, false));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void withTheSwitchOnNothingChangesAndASlurIsCutEitherWay(GameTestHelper h) {
        h.assertTrue(OpenRouterConfig.SWEARING.getDefault(), "The switch does not open on");
        String words = "Бля, заебись копнули!";
        h.assertTrue(CompanionDecency.clean(words, true).equals(words), "Swearing was softened with the switch on");
        for (boolean swearing : new boolean[]{true, false})
            h.assertTrue(CompanionDecency.clean("Ладно. Темно, как у негра в заднице.", swearing).equals("Ладно."), "A slur passed, swearing " + swearing);
        h.succeed();
    }

    /** The lowest level asks for none, so neither its own line nor the teasing one may teach him a swear word. */
    @GameTest(template = "empty")
    public static void thePromptOfTheSwitchOffHoldsNoSwearing(GameTestHelper h) {
        var player = Map.of(CompanionPersonality.Trait.SWEARING, 2, CompanionPersonality.Trait.TEASE, 0);
        String off = OpenRouterClient.buildPersona("Весёлый напарник.", "Гоша", player, false);
        h.assertTrue(off.contains("Не матерись совсем") && !SWEAR.matcher(off).find(), "The prompt still teaches swearing: " + off);
        // The default wishes themselves say «матерись естественно»: the switch speaks after them.
        String usual = OpenRouterClient.buildPersona(OpenRouterConfig.PERSONALITY.getDefault(), "Гоша", player, false);
        h.assertTrue(usual.indexOf("Игрок выключил мат") > usual.indexOf("матерись"), "The switch does not have the last word: " + usual);
        h.assertTrue(CompanionPersonality.spoken(player, true).equals(player), "The switch on changed his character");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void hisReadyLineAboutTheHouseIsSoftenedToo(GameTestHelper h) {
        String ready = CompanionDialogue.summarize(List.of(new PlannedAction("build_house", 0, 1)), "Дом построен.");
        String said = CompanionDecency.clean(ready, false);
        h.assertTrue(!SWEAR.matcher(said).find() && said.startsWith("Дом готов"), "Said: " + said);
        h.succeed();
    }
}
