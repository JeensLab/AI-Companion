package dev.aicompanion.client;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a sentence tells him to do something, read from the form of its words and not from a list of works: «встань», «постриги овцу», «расскажи анекдот»,
 * «давай построим дом», «можешь открыть дверь?». The model knows more orders than any list here, so closed are the lists of what is no order: a negation,
 * a question, talk, one more stop. In doubt the answer is no.
 * ponytail: a verb is known by its ending; a noun or a word of talk not named here costs a needless phrase to the model. The way up is a dictionary of forms.
 */
final class CompanionOrderForm {
    private static final String QUESTION = "кто|кого|что|чего|чем|зачем|почему|куда|откуда|где|когда|как(?:ой|ая|ое|ие|ую|им)?|сколько|чей|чья|чье";
    /** Nothing behind these in a clause is an order: «не копай», «кто сказал копай», «мы пошли не туда», «мне надо дом достроить». */
    private static final String NO = "не|ни|нельзя|" + QUESTION + "|если|чтобы|бы|было|буду|будет|самому|самой|мы|они|он|она|мне\\s+(?:\\p{L}+\\s+)?(?:надо|нужно|пора)|(?:надо|нужно)\\s+ли";
    private static final Pattern NO_ORDER = words(NO);
    /** «Стой», «жди» say the stop once more; with a place they are an order to stay there. */
    private static final Pattern STAY_THERE = words("(?:(?:по)?стой|(?:подо)?жди|останься|оставайся|(?:по)?сиди|(?:по)?будь)(?:те)?\\s+"
            + "(?:здесь|тут|там|на\\s+месте|меня|нас|у|возле|около|рядом|дома|снаружи|внутри|самостоятельн\\p{L}*)");
    /** Told to him, but nothing to do. */
    private static final Pattern TALK = words("(?:(?:по|подо|обо)?(?:стой|жди)|погоди|остан(?:ься|овись)|оставайся|(?:по)?сиди|останови|останавливай(?:ся)?|(?:при|за)?тормози|замри|прекра(?:ти|щай)|перестань|кончай|отмен(?:и|яй)"
            + "|от(?:стань|вали|вяжись|цепись)|продолж(?:ай|и)|успокойся|расслабься|отд(?:охни|ыхай)|(?:за|по)?молчи|прости|извини|(?:по)?думай|знай|учти|помни|забудь|берегись|давай"
            // «Брось это», but «брось мне кирку», «оставь вещи в сундуке».
            + "|(?:брось|бросай|оставь|забей)(?!(?:\\s+\\p{L}+){0,2}\\s+(?:мне|нам|око|здесь|тут|там|возле|рядом|в(?!\\s+поко)|на(?!\\s+(?:это|него|нее|них|потом)))\\b))(?:те)?"
            // «Закончи», «закончи копать», but «закончи дом».
            + "|зак(?:он|ан)ч(?:и|ивай)(?=\\s*$|\\s+(?:это|уже|с|на|все|работу|\\p{L}+(?:ть|ти|чь))\\b)|держись(?!\\s+(?:рядом|за|около|возле|ближе|подальше)\\b)"
            + "|(?:сделай|возьми)\\s+(?:паузу|перерыв|вид|себя)|иди\\s+(?:ты|лесом|на\\s*х\\p{L}+|к\\s+черту|в\\s+(?:жоп|баню)\\p{L}*)|(?:попробуй|старайся)\\s+(?:\\p{L}+\\s+)?не"
            // «Дай подумать», «дай мне дом достроить», «дай я сам», «дай мне минуту» ask for no thing.
            + "|дай\\s+(?:\\p{L}+\\s+){0,3}?(?:я|сам|сама|\\p{L}+(?:[аеиоуыя]ть|ти)|(?:минут|секунд|врем)\\p{L}*)"
            // «Смотри, крипер!», «скажи, что ты делаешь» are a warning and a question; «посмотри в сундук», «скажи пароль» are orders.
            + "|(?:(?:по)?смотри|глянь|(?:по)?слушай|(?:рас|под)?скажи|ответь|объясни)(?=(?:\\s+(?:мне|меня|честно|просто|ты))*(?:\\s*$|\\s+(?:не|" + QUESTION + ")(?![\\p{L}-])))");
    /** The ending of an order, but no verb: only those often said in the game. */
    private static final Pattern NO_VERB = words("случай|урожай|сарай|чай|край|\\p{L}*хуй|ведь|при|\\p{L}*зомби|меди|брони|люди|лошади|\\p{L}*[зр]еди|(?:с|по)зади|вещи|овощи|помощи|камни|огни|они|кони|пони|ступени|деревни|двери|три"
            + "|внутри|снаружи|похожи|ножи|гуси|\\p{L}*[мн]очи|печи|ключи|мечи|свечи|кирпичи|тысячи|души|крыши");
    private static final String ON = "(?:по|на|вы|за|у|до|от|ото|об|обо|пере|при|про|раз|рас|разо|с|со|съ|сь|в|во|вс|вз|под|подо|подъ|из|ис|недо)?";
    /** «Копай», «строй», «убей», «встань», «прыгни», with «-те» and «-ся». An ending shared with many nouns is taken with the root before it. */
    private static final Pattern VERB = words("(?:\\p{L}+[аяую]й|" + ON + "(?:строй|крой|рой|[бплшв]ей|грей|клей|жалей)|(?:по|за)сей|(?:по|вы|от|у|с)мой|(?:с)?пой|обустрой"
            + "|\\p{L}*(?:став|готов|плав|прав|здрав|бав|брос|кин|двин|лез|реж|маж|сып|пряч|сун|трон|стан|добуд|крас|глад|ряд|тож|бач|от|близ|шир|ном|ком)ь|" + ON + "(?:сядь|садь|жарь|мерь|чисть|порть|трать|рушь|едь|ешь|вынь|глянь|весь|верь|ляг|меть|ладь)"
            + "|\\p{L}*день(?=с|те|\\s+(?!и\\b))|встреть|ударь|увеличь|ускорь|бегом|\\p{L}+[бвдзжнпрсчшщ]и|" + ON + "(?:вали|коли|стели|шевели|удали|дели|пили|дои|пои|крои)|(?:за|пере|по)сели"
            + "|\\p{L}*(?:возьми|корми|жми|шуми|[аоу]йми|ними|лети|крути|верти|плати|пусти|щити|врати|хвати|свети|чисти|кати|коти|шути|трати|гости|крафти|беги|моги|береги|жги|стриги|секи|пеки|толки|стрели))(?:те)?(?:с[ья])?|\\p{L}*целься");
    /** No work: talk and waiting («давай поговорим», «надо подумать, где строить дом»). */
    private static final String NO_WORK = "(?!(?:(?:по|об|за|при|от|до|вы|рас|раз|под|подо)?(?:говор|болта|дума|дых|жд|суд|молч|слуша|зна|пойм|понят)|(?:по)?смотр|остан[ао]в|перест|прекра|продолж|(?:за)?к[оа]нч|нача|начн|реш[иа]|разобрат|разбер|выб[еи]р"
            + "|забы|скаж|сказа|объясн|успоко|умр|быть)\\p{L}*\\b|с?дела\\p{L}+\\s+(?:паузу|перерыв)\\b)";
    private static final String TO_WORK = NO_WORK + "\\p{L}{2,}(?:ть|ти|чь)(?:с[ья])?", LET_US = NO_WORK + "\\p{L}{2,}[еи]м(?:ся|те)?";
    /** «Давай я попробую построить дом»: he does it himself. */
    private static final String BETWEEN = "(?:(?!(?:я|сам|сама|" + NO + ")(?![\\p{L}-]))[\\p{L}\\d-]+\\s+){0,3}?";
    private static final Pattern ASK = words("пошли|погнали|поехали|поплыли|пойдем(?:те)?|(?:надо|нужно|пора|можешь|сможешь|попробуй|давай(?:те)?)\\s+" + BETWEEN + TO_WORK + "|давай(?:те)?\\s+" + BETWEEN + LET_US);
    /** «Строим дом», «будем строить», the first word only. */
    private static final Pattern WE = words("будем\\s+" + BETWEEN + TO_WORK + "|" + NO_WORK + "(?:\\p{L}{2,}[аяуе]ем|" + ON + "(?:[ий]д|беж|лет|плыв|стро|руб|бер|нес|вез|вед|лез|став|лов)[еи]м)(?:ся|те)?");
    private static final Pattern POLITE = Pattern.compile("(?U)[\\s,]*\\b(?:пожалуйста|пожалуста|плиз)\\b,?|-ка\\b");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\d-]+");

    private CompanionOrderForm() { }

    private static Pattern words(String any) { return Pattern.compile("(?U)(?:" + any + ")(?![\\p{L}-])"); }

    /** In any clause of the sentence, with up to four words before the verb: «я же сказал, камень добудь». */
    static boolean tells(String sentence) {
        String plain = POLITE.matcher(sentence.toLowerCase(Locale.ROOT).replace('ё', 'е')).replaceAll(" ");
        for (String clause : plain.split("[,:—–]")) if (clauseTells(clause)) return true;
        return false;
    }

    private static boolean clauseTells(String clause) {
        var word = WORD.matcher(clause);
        for (int before = 0; before <= 4 && word.find(); before++) {
            String from = clause.substring(word.start());
            if (NO_ORDER.matcher(from).lookingAt()) return false;
            if (STAY_THERE.matcher(from).lookingAt() || ASK.matcher(from).lookingAt() || before == 0 && WE.matcher(from).lookingAt()) return true;
            if (!TALK.matcher(from).lookingAt() && !NO_VERB.matcher(from).lookingAt() && VERB.matcher(from).lookingAt()) return true;
        }
        return false;
    }
}
