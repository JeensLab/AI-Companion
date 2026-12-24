package dev.aicompanion.client;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * «Саня, стоп. А теперь добудь камень»: a stop and an order in one line. The router hears the «стоп» and drops the rest, so the order is cut off
 * here and goes on as the next phrase. Only what is surely a new order counts: a sentence of its own, or «теперь», «лучше», «потом» before it,
 * and a verb that sends him to do something. «Стоп, не копай», «остановись, хватит», «стоп, ты что делаешь» only stop him.
 */
public final class CompanionAfterStop {
    /** The words up to the order, a «стоп» by themselves, and the order without the «а теперь» that joined them. */
    public record Said(String stop, String order) { }

    private static final String STOP = "companion stop";
    private static final Pattern NEXT = Pattern.compile("(?iuU)[.!?…;\\n]+|[\\s,]+(?=(?:(?:а|и|но|ну)\\s+)?(?:теперь|лучше|потом|затем)\\b)");
    /** «Потом» stays: when it is to be done is the order's own business. */
    private static final Pattern JOINT = Pattern.compile("(?iuU)^(?:(?:а|и|но|ну|теперь|лучше)(?![\\p{L}-])[\\s,]*)+");
    /** Before the verb these make it no order: «не копай», «кто сказал копай», «мы пошли не туда». */
    private static final String NO_ORDER = "не|ни|нельзя|кто|что|чего|зачем|почему|куда|откуда|где|когда|как|сколько|если|пока|чтобы|бы|было|буду|будет|самому|самой|мы|они|он|она";
    private static final String DO = "добудь|добывай|(?:на|вы|вс|рас|про|за|по|до|под)?копай|(?:при|от|у|за|вы|пере|под|с)?н[ео]си|(?:с|на|по|вы)?руб(?:и|ай)"
            + "|(?:по|до|от|пере|при)?строй|сооруди|поставь|ставь|установи|размести|положи|повесь|(?:по|за)?сади|сажай|(?:по|за)сей"
            + "|с?крафт[иь]|сделай(?!\\s+(?:паузу|перерыв|вид)\\b)|создай|изготовь|смастери|(?:пере|рас|вы|с)?плав(?:ь|и|ляй)|(?:по|за)?жарь|приготовь|свари|испеки|(?:по)?чини"
            + "|(?:у|пере|до|раз|от)?бей|убивай|атакуй|нападай|уничтожь"
            // «Дай подумать», «дай я сам», «дай мне минуту» ask for no thing.
            + "|(?:от|по|пере|вы)?дай(?!(?:\\s+(?:мне|нам|ему|ей|им|я))*\\s+(?:я|сам|сама|\\p{L}+(?:[аеиоуыя]ть|ти)|(?:\\p{L}+\\s+)?(?:минут|секунд|врем)\\p{L}*)\\b)|отдавай|(?:с|вы|под)?кинь|кидай|выброси|брось\\s+(?:мне|нам)"
            + "|сложи|складывай|разложи|(?:от|рас)?сортируй|выгрузи|загрузи|(?:у|со|за|вы|раз|на|под|пере)?б(?:ери|ирай)|возьми|подними|достань|доставай|(?:вы|при)?тащи|захвати"
            + "|(?:на)?лови|поймай|(?:по)?рыбачь|(?:по|от|об)?ищи|разведай|(?:ис|об)следуй|осмотри|проверь|покажи|запомни|отметь|займись"
            + "|иди|приди|\\p{L}*йди|\\p{L}*ходи|(?:с|по|у|за)?беги|сбегай|бегом|вернись|верни|возвращайся|догоняй|(?:по)?следуй|(?:от|про|по|вы|при|за|у|раз|под)?веди"
            + "|(?:вы|с|за|под|пере)?лез(?:ь|и|ай)|спускайся|спустись|поднимайся|поднимись|забирайся|(?:по|при|от|до)?плыви|(?:по)?езжай|прыг(?:ай|ни)|держись\\s+(?:рядом|за|около|возле|ближе|подальше)|появись|телепортируйся"
            + "|садись|сядь|ложись|спи|поспи|(?:на|о|пере)д(?:ень|евай)(?:ся)?|сними|снимай|экипируй|вооружись|(?:по|съ)?ешь|покушай|(?:вы|по)?пей|(?:по|вы|под)?лечись"
            + "|защищай|защити|охраняй|(?:от|за|при)кр(?:ой|ывай)|помоги|помогай|спаси|(?:с|по|раз)?ломай|(?:рас|о|по|за)чисти|засыпь|(?:за|на|по)лей|наполни|подожги|зажги"
            + "|потуши|погаси|освети|взорви|(?:по|на)корми|приручи|приручай|подои|(?:под|о)стриги|(?:за|при)гони|позови|сыграй|поиграй|спой|станцуй|обменяй|купи|продай|зачаруй|улучши"
            + "|выложи|замости|проложи|огороди";
    /** «Стой», «жди» say the stop once more; with a place they are an order to stay there. */
    private static final String STAY = "(?:по)?стой|(?:подо)?жди|останься|оставайся|(?:по)?сиди";
    private static final String PLACE = "здесь|тут|там|на\\s+месте|меня|нас|у|возле|около|рядом|дома|снаружи|внутри";
    /** «Давай построим дом», «надо добыть камень», «можешь принести воды?». */
    private static final String ASK = "давай(?:те)?(?:-ка)?|надо|нужно|пора|можешь|сможешь|попробуй";
    private static final String WORK = "(?:добы|добуд|(?:на|вы|рас|про|за|по)?коп(?:а|н)|(?:при|от|у|за)нес|(?:с|на|по|вы)?руб|соб[еи]?р|(?:по|до|от|пере)?стро|(?:по)?стави|постав|(?:по)?сад|сажа"
            + "|(?:с)?дела|созда|с?крафт|(?:пере|рас|вы|с)?плав|(?:по)?жар|(?:при)?готов|(?:по)?чин|уби|убь|взя|возьм|сложи|разлож|убер|убра|най[тд]|иска|поис|сход|пой[тд]|идти|верн|спуст|подн"
            + "|пойма|(?:на|по)?лов|(?:по)?рыбач|(?:по)?охот|сыгра|поигра|зай[тд]|вый[тд]|подой[тд]|помоч|помож|помог|защи|охран|(?:по|на)корм|прируч|(?:по)?спать|поесть|поеди|отда|дать|дади)\\p{L}*(?<=ть|ти|чь|ться|тись|ем|им|емся|имся)";
    private static final Pattern ORDER = Pattern.compile("(?U)(?:^|[,:—–])\\s*(?:(?!(?:" + NO_ORDER + ")(?![\\p{L}-]))[\\p{L}\\d-]+\\s+){0,4}?(?:(?:" + DO + ")(?:те)?"
            + "|(?:" + STAY + ")(?:те)?\\s+(?:" + PLACE + ")|пошли|пойдем(?:те)?|погнали|поехали|поплыли|(?:" + ASK + ")\\s+(?:(?!(?:" + NO_ORDER + ")(?![\\p{L}-]))[\\p{L}\\d-]+\\s+){0,3}?" + WORK + ")\\b");

    private CompanionAfterStop() { }

    /** Null when the phrase holds no order after its «стоп»: it goes the ordinary way whole, and with a «стоп» in it he only stops. */
    public static Said split(String text, String companionName) {
        var next = NEXT.matcher(text);
        while (next.find()) {
            String stop = text.substring(0, next.end()).strip(), rest = text.substring(next.end()).strip();
            // A «стоп» after the order takes it back: «стоп. Копай. Стоп!».
            if (orders(rest) && STOP.equals(CompanionLocalCommands.route(stop, companionName)) && !STOP.equals(CompanionLocalCommands.route(rest, companionName)))
                return new Said(stop, JOINT.matcher(rest).replaceFirst(""));
        }
        return null;
    }

    /** The first sentence sends him to do something, in any of its clauses: «я же сказал, добудь камень». */
    private static boolean orders(String rest) {
        return ORDER.matcher(rest.split("[.!?…;\\n]", 2)[0].toLowerCase(Locale.ROOT).replace('ё', 'е')).find();
    }
}
