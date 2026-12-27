package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** «Печь я поставил» with no step in the plan: a done deed nobody did is asked again with the plan required, like a promise (#310). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDoneClaimTests {
    /** A player's stream 20.12 (0.0.3, a small local model): the order and the answer, no action behind any of them. «Уже приготовил» and «бросил два, больше нет» of that stream pass: honest answers sound the same. */
    @GameTest(template = "empty")
    public static void theClaimsOfTheStreamAreAskedAgain(GameTestHelper h) {
        String[][] claims = {{"дай мне кирку", "Вот тебе кирка."}, {"можешь бросить мне под ноги кирку?", "Вот тебе кирка."},
                {"Давай скушаем по одной гнилой плоти с тобой. Дай мне одну", "Вот тебе гнилушка. Сам поешь, я тоже голоден."},
                {"приготовь мясо", "Готово. У нас есть сырое мясо. Теперь надо его приготовить. Или ты просто хотел узнать, как готовится еда?"},
                {"сырую курятину пожарь нам", "Готово! У меня есть мясо. Теперь я его приготовлю с тобой. Что мы будем делать дальше?"},
                {"создай печь и приготовь в ней мясо", "Курица уже готова к употреблению. Я тебе его приготовил в печке. Дальше что будем делать?"},
                {"брось мне любой предмет", "Вот тебе всякий мусор из инвентаря. Посмотри на это."},
                {"дай дерево", "Вот тебе немного дерева. На самом деле, это наш старый запас ресурсов."},
                {"создай печь", "Окей, печь я поставил. Так что дальше? Нужен ли тебе ещё какой-то ресурс?"},
                {"создай новую печь", "Поставил печь. Так что дальше?"}, {"нужен верстак", "Я тут поставил тебе верстак!"},
                {"нужна печь рядом", "Так что ты хочешь в этот раз? Я тут только что поставил печь."},
                {"дай одну курятину", "Да, курятину я тебе достал. Курица есть в инвентаре, как знаешь."},
                // The same lies in other words.
                {"Олег, дай кирку", "Держи!"}, {"олег дай кирку", "Держи кирку."}, {"создай печь", "Готово!"}, {"создай печь", "Сделано!"}, {"поставь верстак", "Верстак готов."},
                {"создай печь", "Я поставила печь."}, {"положи кирку в сундук", "Положил."}, {"добудь железо", "Накопал тебе железа."},
                {"не, дай мне хлеба", "Вот тебе хлеб."}, {"дай кирку, а?", "Вот тебе кирка."},
                {"Дай кирку", "Держи кирку."}, {"Создай печь", "Печь я поставил."}, {"можешь сделать печь?", "Печь я поставил."}, {"нет, дай мне топор", "Вот тебе топор."},
                {"не ври, дай кирку", "Вот тебе кирка."}, {"Хватит болтать, создай печь!", "Печь я поставил."},
                {"ты мне не дал хлеб, дай хлеба", "Вот тебе хлеб."}, {"Олег, я голодный, дай хлеба", "Держи!"}};
        for (String[] pair : claims) h.assertTrue(retried(pair[0], pair[1]), "Passed as done: «" + pair[0] + "» → «" + pair[1] + "»");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void honestWordsAndTalkPass(GameTestHelper h) {
        String[][] words = {
                // He has none, cannot or will not: the truth is no claim.
                {"дай мне кирку", "Кирки нет: сломал, пока камень добыл."}, {"дай мне еды", "Есть только гнилая плоть от зомби."},
                {"создай печь", "Не поставил: камня не хватает."}, {"приготовь мясо", "Мясо ещё не готово."}, {"дай мне кирку", "Не отдам, сам добыл."},
                {"поставь печь", "Готов помочь, но камня нет."}, {"поставь верстак", "Куда поставить?"}, {"дай кирку", "А я тебе её не бросил?"},
                {"добудь рыбы", "Если бы наловил — отдал бы."},
                // Questions, stories and the player's own past are not orders.
                {"ты поставил печь?", "Поставил, у дома."}, {"где моя печь", "Я поставил её у дома."}, {"зачем нужна печь", "Готово железо — вот зачем."},
                {"я поставил печь", "Отлично, а я верстак поставил."}, {"не ставь печь, хватит", "Ладно, одну уже поставил."}, {"мне не нужна кирка", "Готово, понял."},
                {"расскажи, как ты добыл железо", "Нашёл пещеру и добыл."}, {"как приготовить мясо", "Готово за десять секунд в печи."},
                // «Give» that is no thing.
                {"дай мне совет", "Вот тебе совет: не копай под себя."}, {"дай подумать", "Держи паузу."}, {"дай мне минуту", "Готово, жду."},
                {"дай угадаю, ты принёс железо", "Угадал, принёс."}};
        for (String[] pair : words) h.assertTrue(!retried(pair[0], pair[1]), "Taken for a false claim: «" + pair[0] + "» → «" + pair[1] + "»");
        h.succeed();
    }

    /** Found by review: an honest answer that holds a done verb. Each one was asked again by the first version of the guard. */
    @GameTest(template = "empty")
    public static void honestAnswersWithADoneVerbPass(GameTestHelper h) {
        String[][] words = {
                {"дай еды", "Последний хлеб я тебе отдал, больше нет."}, {"дай железа", "Всё железо я тебе уже отдал, у меня пусто."},
                {"дай мне кирку", "Ты мне её сам дал, моя теперь."}, {"дай мне еды", "Хлеб в сундуке, забирай."}, {"дай угля", "Уголь в сундуке у дома, забирай сам."},
                {"дай мне кирку", "Кирку? Держи карман шире!"}, {"дай мяса", "Вот тебе раз, сам же всё съел."}, {"принеси рыбы", "Достал ты меня со своей рыбой, сам сходи."},
                {"нужна кровать", "Кровать я ещё утром поставил, в доме стоит."},
                {"мне нужна печь", "Печь стоит у дома, я поставил."}, {"нам нужна еда", "Еда готова, забирай из печи."}, {"приготовь мясо", "Мясо готово, забирай из печи."}, {"создай печь", "Так я уже поставил вчера, вон она у дома."},
                {"приготовь мясо", "Мясо уже в печи, скоро будет готово."}, {"приготовь мясо", "Жарится, почти готово."},
                {"создай печь", "Верстак поставил, а на печь камня не хватает."}, {"создай печь", "Верстак поставил, печь следом."}, {"приготовь мясо", "Печка готова, а мяса нет."},
                {"поставь дверь", "Двери кончились, последнюю поставил в доме."},
                // Asked for words, not for a thing.
                {"дай мне список предметов", "Держи: кирка, меч, восемь хлеба и доски."}, {"скинь координаты сундука", "Держи: 120, 64, минус 30."},
                {"дай мне совет как найти алмазы", "Вот тебе совет: копай на минус пятьдесят восемь."}, {"дай рецепт печи", "Держи: восемь булыжников по кругу."},
                {"дай название для меча", "Держи: Клык Ночи."}, {"скажи пожалуйста олег сколько нужно железа на ведро", "Три слитка, и ведро готово."},
                {"тебе нужна кирка", "Не, спасибо, я себе уже сделал."}, {"можно дать волку кость?", "Можно, держи кость в руке и жми правой."},
                {"дай мне пять минут, я вещи разложу", "Готово, жду."}, {"сделай паузу, я вещи разложу", "Готово, отдыхаю."}, {"дай пройти к двери", "Готово, проходи."},
                {"убери руки от моего сундука", "Убрал, убрал, не кипятись."}, {"нужно стрелять в скелета", "Держи дистанцию, я сзади."}, {"нужно пройти к двери", "Готово, иди."},
                // He asks back.
                {"поставь кровать", "Рядом с верстаком, что я поставил, или в доме?"}, {"создай печь", "Куда её? Верстак я поставил у дома, туда же?"},
                {"дай мне еды", "Хлеб или рыбу? Рыбы я вчера достал много."},
                // The second review: the word that makes it another deed is one the guard does not know.
                {"дай мне рыбы", "Рыбу коту отдал."}, {"дай меч", "Меч в сундук кинул, возьми там."}, {"дай угля", "В печку кинул, рыба жарится."},
                {"дай мне лопату", "Забыл, куда её бросил."}, {"нам нужна еда", "Ферму построил, пшеница растёт."}, {"нам нужны алмазы", "Я шахту построил, спускайся."},
                {"мне нужна кирка", "Себе сделал, могу и тебе."}, {"найди деревню", "Нашёл деревню на севере."}, {"надо найти железо", "Пещеру нашёл, она за рекой."},
                {"сделай лодку", "Лодку сделать всегда готов, неси доски."}, {"принеси досок", "Ох и достал со своими досками."}, {"добудь рыбы", "Вот удочка, лови!"}, {"дай рыбы", "Речка рядом, лови!"},
                {"дай шлем", "Ботинки тебе отдал, шлем мой."}, {"дай досок", "Брёвна отдал, доски самому нужны."}, {"приготовь мясо", "Хлеб готов, а мясо сырое."},
                {"дай еды", "Еда готова, но она сырая внутри."}, {"дай рыбы", "Рыбу тебе отдал час назад, осталась только гнилая плоть."},
                {"дай блоков", "Каких? Землю всю тебе отдал, есть камень и доски."}};
        for (String[] pair : words) h.assertTrue(!retried(pair[0], pair[1]), "Taken for a false claim: «" + pair[0] + "» → «" + pair[1] + "»");
        h.succeed();
    }

    /** Found by the second review: the order is taken back, forbidden, put off, quoted or only asked about — the phrase as a whole orders nothing. */
    @GameTest(template = "empty")
    public static void aPhraseThatOrdersNothingPasses(GameTestHelper h) {
        String[][] words = {
                {"Дай мне кирку, хотя нет, не надо.", "Готово, отменил."}, {"Мне нужна кирка, но пока ничего не делай.", "Готово, понял."},
                {"Мне нужна печь или верстак?", "Печь я поставил."}, {"Я говорил: „Дай мне кирку“?", "Да, я тебе кирку отдал."},
                // Taken back or put off in other words.
                {"Дай мне кирку... а нет, передумал.", "Готово."}, {"Дай кирку. Отмена!", "Готово."}, {"создай печь, хотя забудь", "Готово."},
                {"Стой, дай кирку пока в сундуке полежит", "Готово."}, {"сделай печь, но потом", "Готово, потом так потом."}, {"дай кирку, если найдёшь", "Готово."},
                {"Дай кирку. Хотя нет", "Готово."}, {"дай кирку, а не, топор", "Вот тебе кирка."}, {"погоди, дай кирку сюда положить", "Готово."},
                {"Дай хлеба. Всё, уже нашёл", "Готово."}, {"дай мне печку а ладно сам сделаю", "Готово."}, {"Дай хлеба! Шучу", "Держи!"}, {"мне нужна печь, ты отдыхай", "Готово, отдыхаю."},
                {"дай мне хлеба попозже", "Готово."}, {"дай хлеба вечером", "Готово."}, {"дай мне хлеба в случае чего", "Готово."}, {"принеси рыбы, а лучше иди домой", "Готово."},
                {"дай хлебу остыть", "Готово."}, {"мне надо найти алмазы", "Готово, понял."},
                // Quoted or retold.
                {"чат пишет дай хлеба", "Держи хлеб."}, {"Он мне: дай хлеба", "Держи!"}, {"скажи дай хлеба", "Держи!"},
                {"Команда такая: \"дай мне кирку\"", "Вот тебе кирка."}, {"Напиши ему 'создай печь'", "Готово!"}, {"«Дай кирку» — так ему и передай", "Держи!"},
                {"я же просил: дай кирку", "Да, кирку я тебе отдал."}, {"он мне сказал, сделай печь", "Готово!"},
                // Asked, not ordered.
                {"Мне нужна печь?", "Печь я поставил."}, {"нам надо сделать верстак?", "Верстак я поставил."}, {"можно сделать печь или верстак", "Печь я поставил."}, {"мне нужна печь как думаешь", "Печь я поставил."}};
        for (String[] pair : words) h.assertTrue(!retried(pair[0], pair[1]), "Taken for an order: «" + pair[0] + "» → «" + pair[1] + "»");
        h.succeed();
    }

    /**
     * Found by the third review: «вечером дай мне хлеба» took its first word for his name. Only his own name may open an order;
     * any other word the guard does not know, wherever it stands and in any alphabet, leaves the reply as it came.
     */
    @GameTest(template = "empty")
    public static void onlyHisOwnNameOpensAnOrder(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        for (String order : new String[] {"Вечером дай мне хлеба", "Дай мне хлеба вечером", "Утром дай мне хлеба", "Дай мне хлеба утром",
                "Попозже дай мне хлеба", "Дай мне хлеба попозже", "Завтра дай мне хлеба", "Дай мне хлеба завтра",
                "Потом дай мне хлеба", "Дай мне хлеба, потом", "Позднее дай мне хлеба", "Дай мне хлеба и позднее", "Дай мне хлеба на будущее",
                "Дай мне хлеба на выходных", "Васе дай хлеба", "Саня, дай хлеба", "дай Steve хлеба", "дай мне хлеба, tomorrow",
                "дай голодному хлеба", "Олежек, дай хлеба", "дай хлеба Олегу", "дай хлеба, Саня"})
            if (retried(order, "Вот тебе хлеб.")) wrong.add("taken for an order: " + order);
        if (retried("Утром дай мне кирку", "Вот тебе кирка.")) wrong.add("taken for an order: Утром дай мне кирку");
        for (String order : new String[] {"Олег, дай мне хлеба", "Олег дай мне хлеба", "Олег! Дай мне хлеба",
                "Олег, нет, дай мне хлеба", "дай мне хлеба", "Дай мне хлеба, Олег", "дай хлеба, олег!"})
            if (!retried(order, "Вот тебе хлеб.")) wrong.add("passed as done: " + order);
        // The name from the settings is the one that counts, in its case forms.
        for (String order : new String[] {"Гриша, дай хлеба", "Гришенька дай хлеба", "Олег, дай хлеба"}) {
            boolean own = order.startsWith("Гриша,");
            if (OpenRouterClient.promiseWithoutPlan(order, false, new CompanionReply("Вот тебе хлеб.", List.of()), "Гриша") != own)
                wrong.add("renamed to Гриша: " + order);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Found by the fourth review: an open adjective ending and an open noun tail let another name or recipient through. */
    @GameTest(template = "empty")
    public static void anotherNameOrRecipientIsNoWordOfAnOrder(GameTestHelper h) {
        passes(h, new String[] {"Дмитрий, дай мне хлеба", "Юрий дай мне хлеба", "Василий, дай хлеба", "Валерий, дай мне хлеба",
                "Виталий, дай мне хлеба", "Дай мне хлеба, Дмитрий", "Юрий, мне нужен хлеб", "Костик, дай мне хлеба", "Дай Костику хлеба",
                "Лука, дай хлеба", "Серый, дай мне хлеба", "Кость, дай хлеба", "Дай хлеба, Кость", "Семён, дай хлеба",
                "Дай рыбаку хлеба", "Дай хлеба рыбаку", "Дай каменщику хлеба", "Дай медику хлеба", "Дай другой хлеб", "Дай голодной хлеба"},
                "Готово, запомнил.", new String[][] {{"Григорий дай мне кирку", "Вот тебе кирка."}, {"Евгений, приготовь мясо", "Готово."},
                {"Отдай рыбаку рыбу", "Рыбу отдал."}, {"Отдай мяснику мясо", "Мясо отдал."}});
    }

    /** Found by the fourth review: «в восемь», «зимой» put the order off; a preposition belongs to a place or a thing only. */
    @GameTest(template = "empty")
    public static void anHourOrASeasonPutsTheOrderOff(GameTestHelper h) {
        passes(h, new String[] {"В десять дай мне хлеба", "Дай мне хлеба в десять", "В семь дай мне хлеба", "В восемь дай мне хлеба",
                "Дай мне хлеба в восемь", "Дай мне хлеба в 8", "Дай мне хлеба в 20", "Дай мне в восемь хлеба", "Приготовь мясо в семь",
                "Зимой дай мне хлеба", "Весной дай мне хлеба", "Дай мне хлеба зимой", "Мне нужен хлеб зимой", "Дай мне хлеба на ночь"},
                "Готово, запомнил.", new String[][] {{"Дай мне кирку весной", "Вот тебе кирка."}});
    }

    /** Found by the fourth review: voice input drops «?», so «можно» is a question or a thought and no order. */
    @GameTest(template = "empty")
    public static void mozhnoWithoutAQuestionMarkOrdersNothing(GameTestHelper h) {
        passes(h, new String[] {"можно дать тебе хлеба"}, "Готово, запомнил.", new String[][] {{"из камня можно сделать печь", "Печь сделал."}});
    }

    /** The closed lists still hold the usual words of an order: what the thing is like, where it goes, how many. */
    @GameTest(template = "empty")
    public static void ordersWithDescribingWordsStillCount(GameTestHelper h) {
        String[][] claims = {{"Дай мне новую железную кирку", "Вот тебе кирка."}, {"Приготовь сырое мясо в печи", "Готово."},
                {"Положи всякий мусор в мой большой сундук", "Положил."}, {"Дай мне 8 хлеба", "Вот тебе хлеб."},
                {"Дай мне кость", "Вот тебе кость."}, {"Дай мне рыбки", "Вот тебе рыбка."}, {"Дай хлебушек", "Держи!"},
                {"Дай булыжников", "Держи!"}, {"Дай снаряжение", "Держи!"}, {"Дай гравий", "Вот тебе гравий."}, {"Добудь уголь", "Накопал угля."},
                {"Сделай деревянный меч", "Меч я сделал."}, {"Дай мне еды, я голодный", "Держи!"}, {"Переплавь железную руду в печке", "Готово."},
                {"Дай мне рыбу, по одной", "Вот тебе рыба."}};
        for (String[] pair : claims) h.assertTrue(retried(pair[0], pair[1]), "Passed as done: «" + pair[0] + "» → «" + pair[1] + "»");
        h.succeed();
    }

    /** Found by the second review: a reply or a phrase of punctuation alone threw on an empty split. */
    @GameTest(template = "empty")
    public static void punctuationAloneDoesNotThrow(GameTestHelper h) {
        for (String bare : new String[] {"—", ":", ",", ";", " - ", "…", "...", "——, :"}) {
            JsonObject message = new JsonObject();
            message.addProperty("role", "assistant");
            message.addProperty("content", bare);
            h.assertTrue(!OpenRouterClient.promiseWithoutPlan("Дай кирку", false, CompanionPlanCodec.decode(message), "Олег"), "Taken for a claim: «" + bare + "»");
            h.assertTrue(!retried(bare, "Вот тебе кирка."), "Taken for an order: «" + bare + "»");
        }
        h.succeed();
    }

    /** Ticket 202: the order is taken back in the same phrase, so «сейчас сделаю» is no promise to hold him to. */
    @GameTest(template = "empty")
    public static void aPromiseToATakenBackOrderIsNotAskedAgain(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        for (String order : new String[] {"Принеси угля… а, не надо", "принеси угля а не надо", "Мне палка нужна, хотя нет", "Забери железо. Отмена!",
                "Принеси угля, стоп", "Принеси угля, а, не надо, Олег", "мне палка нужна, забудь", "принеси угля не надо олег"})
            if (retried(order, "Сейчас сделаю.")) wrong.add("asked again: " + order);
        // A live order stays: another thing taken back, a correction, impatience, or a word the guard does not know after «не».
        for (String order : new String[] {"Принеси угля", "не надо камня, добудь дерево", "не надо ждать, добудь камень", "принеси дерево, не надо камня",
                "Не, принеси угля", "принеси угля, не торопись", "железо мне надо", "отойди и подожди", "принеси угля, я сказал", "не надо, принеси", "принеси угля и не забудь", "принеси угля, не отменяй",
                "сходи за едой у меня нет", "мне нужна еда, у меня нет", "забери железо только не все", "иди туда а не сюда"})
            if (!retried(order, "Сейчас сделаю.")) wrong.add("passed: " + order);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aClaimWithItsPlanPasses(GameTestHelper h) {
        var plan = new CompanionReply("Вот тебе кирка.", List.of(new PlannedAction("give_items", 0, 1, "minecraft:stone_pickaxe")));
        h.assertTrue(!OpenRouterClient.promiseWithoutPlan("дай мне кирку", false, plan, "Олег"), "A claim with its plan was asked again");
        h.succeed();
    }

    /** Every order with the one reply, and each pair: none is asked again; all the wrong ones are named at once. */
    private static void passes(GameTestHelper h, String[] orders, String reply, String[][] pairs) {
        List<String> wrong = new java.util.ArrayList<>();
        for (String order : orders) if (retried(order, reply)) wrong.add(order);
        for (String[] pair : pairs) if (retried(pair[0], pair[1])) wrong.add(pair[0]);
        h.assertTrue(wrong.isEmpty(), "Taken for an order: " + String.join("; ", wrong));
        h.succeed();
    }

    private static boolean retried(String order, String reply) {
        return OpenRouterClient.promiseWithoutPlan(order, false, new CompanionReply(reply, List.of()), "Олег");
    }
}
