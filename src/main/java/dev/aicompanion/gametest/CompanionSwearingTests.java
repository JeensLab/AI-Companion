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

    @GameTest(template = "empty")
    public static void aSwearWithNoMildWordTakesOnlyItsSentence(GameTestHelper h) {
        for (String bad : new String[]{"Они выебываются.", "Опять проебали кирку.", "Распиздяй ты.", "Подзаебался я.", "Х*й там.", "Он ёбнутый совсем.", "Это охуительно."}) {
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

    /** What was cut decides, not a word of danger: without a word said of the next one the sentence still stands. */
    @GameTest(template = "empty")
    public static void aSwearSaidOfAWordLeavesItsSentence(GameTestHelper h) {
        String[][] pairs = {{"Там ёбнутая ловушка!", "Там ловушка!"}, {"Там ёбнутая ловушка! Я за тобой.", "Там ловушка! Я за тобой."}, {"Я здесь. Там ёбнутая ловушка!", "Я здесь. Там ловушка!"},
                {"Не открывай этот ёбнутый сундук-ловушку! Я снаружи.", "Не открывай этот сундук-ловушку! Я снаружи."}, {"Я прикрою. Впереди ёбнутая растяжка!", "Я прикрою. Впереди растяжка!"},
                {"Ёбнутая растяжка впереди! Стою.", "Растяжка впереди! Стою."}, {"Я у ёбнутого сундука. Жду.", "Я у сундука. Жду."}, {"Тут пиздецки холодно. Я к печке.", "Тут холодно. Я к печке."},
                {"Тут уёбищная растяжка. Я за тобой.", "Тут растяжка. Я за тобой."}, {"Там ёбн*тая ловушка! Жду.", "Там ловушка! Жду."}};
        for (String[] pair : pairs) {
            String said = CompanionDecency.clean(pair[0], false);
            h.assertTrue(said.equals(pair[1]), "«" + pair[0] + "» became «" + said + "»");
            h.assertTrue(CompanionDecency.clean(pair[0], true).equals(pair[0]), "Changed with the switch on: " + pair[0]);
        }
        h.succeed();
    }

    /** A definition after its word, a swear between the word and its sign, a mask: the named thing stays. */
    @GameTest(template = "empty")
    public static void aSwearAfterItsWordLeavesTheWarning(GameTestHelper h) {
        said(h, new String[][]{{"Там ловушка ёбнутая! Я за тобой.", "Там ловушка! Я за тобой."}, {"Я здесь. Там ловушка ёбнутая!", "Я здесь. Там ловушка!"}, {"Там ловушка ёбнутая!", "Там ловушка!"},
                {"Ловушка ёбнутая! Я тут.", "Ловушка! Я тут."}, {"Тут растяжка ёбнутая, не дёргай! Я за тобой.", "Тут растяжка, не дёргай! Я за тобой."},
                {"Не открывай этот сундук ёбнутый! Я снаружи.", "Не открывай этот сундук! Я снаружи."}, {"Он ёбнутую ловушку поставил! Я за тобой.", "Он ловушку поставил! Я за тобой."},
                {"Я ёбнутую растяжку вижу! Стой.", "Я растяжку вижу! Стой."}, {"Там ловушка ёбнутая у входа! Жди.", "Там ловушка у входа! Жди."},
                {"Там **ёбнутая** ловушка! Жди.", "Там ловушка! Жди."}, {"Там ёбнутые 5 ловушек! Жди.", "Там 5 ловушек! Жди."}, {"Там ёбнутая и опасная ловушка! Жди.", "Там опасная ловушка! Жди."},
                {"Там ёбнутая, хитрая ловушка! Жди.", "Хитрая ловушка! Жди."}, {"«Ёбнутая ловушка» готова. Жди.", "«ловушка» готова. Жди."},
                {"Там хитровыебанный механизм! Я за тобой.", "Там механизм! Я за тобой."}, {"Там ё*нутая ловушка! Я за тобой.", "Там ловушка! Я за тобой."},
                {"Там е***утая ловушка! Я за тобой.", "Там ловушка! Я за тобой."}});
        h.succeed();
    }

    /** A swear that says what happens takes its part of the sentence, not the warning in the other one. */
    @GameTest(template = "empty")
    public static void aWarningInAnotherPartIsKept(GameTestHelper h) {
        said(h, new String[][]{{"Не заходи туда, там раздатчик хуярит! Я снаружи.", "Не заходи туда, там раздатчик! Я снаружи."}, {"Не открывай сундук, он ёбнутый! Я снаружи.", "Не открывай сундук! Я снаружи."},
                {"Не открывай этот сундук, там пиздорез! Я снаружи.", "Не открывай этот сундук! Я снаружи."}, {"Не жми кнопку, всё наебнётся! Я снаружи.", "Не жми кнопку! Я снаружи."},
                {"Не ломай этот блок, всё наебнётся! Я держу.", "Не ломай этот блок! Я держу."}, {"Не выёбывайся, там ловушка! Я рядом.", "Там ловушка! Я рядом."},
                {"Мост разъебало, иди в обход! Я рядом.", "Иди в обход! Я рядом."}, {"Не бери эту кирку, она ёбнутая! Возьми мою.", "Не бери эту кирку! Возьми мою."},
                {"Не жми эту хуету! Я рядом.", "Не жми эту! Я рядом."}, {"Меня ебашит скелет! Помоги.", "Меня скелет! Помоги."}});
        h.succeed();
    }

    /** A swear said of him or of what he did is not a definition: no stump of its sentence is left. */
    @GameTest(template = "empty")
    public static void aPredicateLeavesNoStump(GameTestHelper h) {
        for (String bad : new String[]{"Ты какой-то ёбнутый сегодня.", "Кирка ёбнутая совсем.", "Ты совсем ёбнутый что ли?", "Этот житель ёбнутый на голову.",
                "Мы не ёбнутые туда лезть.", "Нашёл проёбанный тобой меч.", "Он с ебланом говорил.", "А ты, еблан?"}) {
            String said = CompanionDecency.clean("Ладно. " + bad, false);
            h.assertTrue(said.equals("Ладно."), "Passed: " + said);
        }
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
        for (String bad : new String[]{"Пошёл ты нах*й!", "Совсем ох*ел?", "Мне пох@й.", "Он меня за*бал.", "Вот п*здец.", "Ты распи#дяй.", "Пи*дец кирке.", "Какая х**ня.", "Ни х#я себе.", "Ах*енно вышло.", "Да *бать эту кирку.", "Это п**дец.", "Вот с*ка.", "Иди нах**."}) {
            String said = CompanionDecency.clean("Ладно. " + bad, false);
            h.assertTrue(said.equals("Ладно."), "Passed: " + said);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void ordinaryWordsStayAsTheyAre(GameTestHelper h) {
        for (String good : new String[]{"Подстрахую тебя у лавы.", "Художник из меня худой.", "Бляха на ремне.", "Мандарины и хлеб.", "Небо чистое, тебе видно?",
                "Сук на дереве, сучок и сучья.", "Психую у костра.", "Похудел без еды.", "Требуется железо.", "Учебный бой, себе потребуется щит.",
                "Мудрый житель.", "Сухарь и сухой куст.", "Блин, капец как темно.", "Ухудшилось.", "Колебался у обрыва.", "Мебель в доме.", "Рубль и рублю дуб.",
                "Употреблять в пищу.", "Оскорблять не буду.", "Стебель бамбука.", "Обрубаю сухие суки.", "Слез с сука на землю.", "Блямба на стене.", "Подебоширить бы.", "**Хлеб** и *блок*.",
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
