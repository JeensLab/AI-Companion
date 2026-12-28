package dev.aicompanion.client;

import dev.aicompanion.CompanionChatAddress;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «Печь я поставил», «Вот тебе кирка» in answer to an order, and no step behind the words (a player's stream 20.12): the deed was
 * never done. Only a plain order for a known thing and a plain claim about that same thing count. Whatever is in doubt passes as
 * before: a missed lie costs a repeated order, a wrong retry costs an honest answer and makes him do what nobody asked for.
 * ponytail: word lists; when lies slip past them again, compare the words with the results of the work journal instead.
 */
final class CompanionDoneClaim {
    /** {@code made}: the thing itself may be said to be ready; «еда готова» to «дай еды» is no claim that he gave it. */
    private record Deed(Pattern order, Pattern done, boolean made, String verbs) { }

    /**
     * What a thing may be like. A closed list: by its ending «дмитрий», «другой» or «зимой» is an adjective too. No word that
     * serves as a nickname («серый», «малой», «старый»).
     */
    private static final String LIKE = "(?:сыр|жаренн?|печен|варен|гнил|свеж|вкусн|готов|каменн|деревянн|железн|золот|алмазн|кожан|медн|стеклянн"
            + "|шерстян|обсидианов|изумрудн|дубов|березов|елов|нов|люб|всяк|больш)(?:ый|ий|ой|ая|яя|ое|ее|ую|юю|ые|ие|ых|их)";
    private static final String OWN = "это|эту|этот|эти|его|ее|их|свою|свой|свои|мою|мой|мои|" + LIKE;
    /** Words that may stand between the verb and the thing: «дай мне две сырые …»; any other word («список», «волку») makes it another request. */
    private static final String FILLERS = "мне|нам|тебе|пожалуйста|ка|еще|немного|чуть|пару|все|всю|весь|хоть|какую|какой|нибудь|" + OWN
            + "|один|одну|одно|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять|[а-я]+надцать|[а-я]+дцать|сорок|\\d+";
    private static final String FILLER = "(?:" + FILLERS + "|себе|сюда|под ноги|в ней|в нем|в печи|в печке)";
    /** Kinds of things; the words of one kind answer for each other («мясо» — «курица»). The last line is anything at all. */
    private static final List<Pattern> KINDS = kinds("печ[ьик]", "верстак", "сундук|сундуч", "бочк", "кроват", "факел", "ведр|ведер", "лодк", "двер", "лестниц", "забор",
            "меч(?![а-я]*т)", "кирк|кирок", "топор", "лопат", "мотыг", "удочк", "стрел(?!я)", "лук(?:ом|и)?(?![а-я])", "щит", "брон[юяие]", "шлем", "нагрудник", "понож", "ботин", "инструмент|снаряж(?:ени)?",
            "ед[уыа](?![а-я])|мяс|плот(?:ь|ью|и)(?![а-я])|гнилуш|курятин|куриц|курочк|говядин|баранин|свинин", "хлеб", "яблок", "рыб",
            "дерев(?!н)|древесин|бревн|бревен", "доск|досок", "палк|палок", "камен|камн|булыж(?:ник)?", "земл", "глин", "песок|песк", "грави", "стекл", "шерст", "кож[аиу]", "нит(?:ь|ью|и)(?![а-я])|нитк", "кост(?:ь|ью|и|ей|ями)(?![а-я])", "порох",
            "желез|руд[ауы]|слит", "золот", "мед(?:ь|ью|и)(?![а-я])", "угол|угл[яюе]", "алмаз", "изумруд", "лазурит", "редстоун", "обсидиан", "мешок|мешк", "семен(?:а|ам|ами|ах)(?![а-я])|семян", "книг", "динамит|тнт",
            "предмет|вещ|блок|ресурс|лут(?![а-я])|мусор");
    private static final int ANY = KINDS.size() - 1;
    /** Closed too: «рыбак», «мясник», «каменщик», «костик» start like a thing and are somebody. «Лука» and «Семен» are names, so not above. */
    private static final String ENDING = "а|я|о|е|ы|и|у|ю|ь|й|ой|ей|ом|ем|ью|ья|ьев|ьям|ьями|ов|ев|ам|ям|ами|ями|ах|ях|м"
            + "|ок|ек|ка|ки|ку|ке|ко|кой|ков|кам|ками|ик|ики|ушек|ушка|ушку|ушки";
    private static final String THING = "(?:" + String.join("|", KINDS.stream().map(Pattern::pattern).toList()) + ")(?:" + ENDING + ")?(?![а-я])";
    private static final Pattern THING_WORD = Pattern.compile("(?<![а-я])" + THING);
    /** Where it is done, not what: «приготовил в печке», «положил в сундук». */
    private static final Pattern PLACE = Pattern.compile("(?<![а-я])(?:в|во|на|к|у|из|с|со|под|возле|около|для|рядом с) (?:[а-я]+ )?" + THING);

    private static final List<Deed> DEEDS = List.of(
            deed("дай|дайте|отдай|подай|передай|брось|кинь|скинь|выкинь|принеси|притащи", "дать|отдать|передать|бросить|кинуть|скинуть|принести",
                    "дал|отдал|передал|бросил|кинул|скинул|выкинул|притащил|достал|принес"),
            deed("сделай|создай|скрафти|изготовь|построй|поставь|установи", "сделать|создать|скрафтить|построить|поставить|установить",
                    "сделал|создал|скрафтил|изготовил|построил|поставил|установил"),
            deed("приготовь|пожарь|зажарь|поджарь|свари|испеки|переплавь|расплавь", "приготовить|пожарить|зажарить|сварить|испечь|переплавить",
                    "приготовил|пожарил|зажарил|сварил|переплавил|испек"),
            deed("добудь|накопай|выкопай|наруби|сруби|собери|налови|поймай|достань|найди", "добыть|накопать|нарубить|собрать|наловить|поймать|достать|найти",
                    "добыл|накопал|выкопал|нарубил|срубил|собрал|набрал|наловил|поймал|достал|принес"),
            deed("положи|сложи|загрузи|выгрузи|убери|разложи|отсортируй|рассортируй|посортируй", "положить|сложить|загрузить|убрать|разложить|отсортировать",
                    "положил|сложил|загрузил|выгрузил|убрал|разложил|отсортировал|рассортировал"));
    /** «Мне нужна печь», «нужен верстак» — not «тебе нужна кирка» and not «сколько нужно железа». */
    private static final Pattern NEED = Pattern.compile("(?:мне |нам )?нуж(?:ен|на|но|ны)((?: " + FILLER + ")*) (" + THING + ").*");

    /** A preposition only with its place or thing, cut off before the words are checked: «в восемь», «на ночь» tell when. */
    private static final Pattern WHERE = Pattern.compile("(?<![а-я])(?:под ноги|с тобой|по одно(?:й|му)|в (?:ней|нем)"
            + "|(?:в|во|на|из|с|со|под) (?:(?:" + OWN + ") ){0,2}" + THING + ")(?![а-я])");
    /**
     * The only words of a plain order. Any other («шучу», «вечером», «сам найду», «чат пишет») may take it back, put it off or tell of
     * somebody else's: the phrase passes as before. His own name may open the phrase and is cut off before this.
     */
    private static final Pattern ORDERLY = Pattern.compile(FILLERS + "|" + THING + "|" + String.join("|", DEEDS.stream().map(Deed::verbs).toList())
            + "|нуж(?:ен|на|но|ны)|можешь|сможешь|надо|давай|прошу|плиз|ну|а|и|да|я|быстро|быстрее|срочно|скорее|очень|тогда|теперь|себе|сюда|рядом|тут|здесь"
            + "|скушаем|поедим|голоден|голодна|голодаю|голодный|голодная|блин");
    /** «Не, дай хлеба», «хватит болтать, дай кирку», «ты не дал хлеб, дай хлеба»: a correction or impatience takes nothing back. */
    private static final Pattern CORRECTION = Pattern.compile("^\\s*(?:не|нет|неа)\\s*[,.!…—-]+"
            + "|(?<![а-я])(?:(?:хватит|хорош|кончай) (?:болтать|врать|тупить|тормозить|трындеть|шутить|стоять)|не (?:ври|тупи|тормози|болтай|молчи|гони|стой)"
            + "|(?:(?:ты|мне|нам|ничего|так|же|и) )*не (?:дал|отдал|принес|сделал|создал|поставил|построил)[аи]?)(?![а-я])");
    /** The words of {@link #NO_ORDER} that take an order back; «стой», «подожди» or «я сказал» may be the order itself. */
    private static final String TAKEN_BACK = "(?:не|нет|неа|стоп|отставить|отбой)(?![а-я])|(?:отмен|забуд|забей|передума|расхоте|перехоте|пошути)[а-я]*";
    /** Anywhere in the phrase: it is taken back, forbidden, a choice, somebody's words retold; «Кость,» set off is Костя, no bone. */
    private static final Pattern NO_ORDER = Pattern.compile("[«»„“”‟\"'‘’‚‛‹›]|(?:^|,)\\s*кость\\s*(?:[,!.]|$)|(?<![а-я])(?:" + TAKEN_BACK + "|(?:ни|или|либо|стой|погоди|подожди|хватит|хотя(?! бы))(?![а-я])"
            + "|(?:мне|нам|ему|ей|им) надо(?![а-я])"
            // Put off by a word that looks like an adjective: «позднее», «на будущее», «на выходных».
            + "|(?:(?:по)?позднее|будущ|выходн)[а-я]*"
            + "|(?:по|на|от|пере|за)?(?:проси|спрос|спраши|сказа|скаж|говори[лт]|говорят|писа|веле|приказа|крича)[а-я]*)");
    /** With «?» these ask whether it has to be done («мне нужна печь?»); «можешь сделать печь?» is still an order. */
    private static final Pattern WHETHER = Pattern.compile("(?<![а-я])(?:надо|нуж(?:ен|на|но|ны))(?![а-я])");
    /** A reply with any of these explains why not, or tells where the thing already is («печь стоит у дома, я поставил»): nothing in it is a claim. */
    private static final Pattern REFUSAL = Pattern.compile("(?<![а-я])(?:нет|нету|нечего|нечем|некуда|негде|не (?:хвата|могу|смог|умею|буду|дам|отдам|получ|наш|вижу|пойду)[а-я]*|пуст[оаы]?|кончил[а-я]*|закончил[а-я]*|сломал[а-я]*|остал[а-я]*|жалко|сто[ия]т|леж[ая]т|лежит|забира[а-я]*)(?![а-я])");
    /** The thing asked for cannot be done, is not there or is there already. Narrower than REFUSAL: «дом стоит» to «построй дом» is a claim. */
    private static final Pattern CANNOT = Pattern.compile("(?<![а-я])(?:(?<!(?:проблем|вопросов) )нету?(?! проблем| вопросов)|нечего|нечем|не из чего|уже(?: [а-я]+)? есть"
            + "|не (?:хвата|мог|мож|смог|смож|уме|получ|выйдет|виж|наш|постро|стро|сдела|дела|скрафт|скрафч|крафч)[а-я]*)(?![а-я])");
    /** Beside such words the deed is said to go on or to be done: «Строю, дверей только нет». */
    private static final Pattern AT_IT = Pattern.compile("(?<![а-я])(?<!не )(?:стро(?:ю|им)|дела(?:ю|ем)|крафчу|крафтим|став(?:лю|им)|руб(?:лю|им)|копа(?:ю|ем)|добыва(?:ю|ем)|плав(?:лю|им)"
            + "|начина(?:ю|ем)|погнали|держи(?! карман)|лови|готово|(?:по|до)строил[аи]?|сделал[аи]?|сделано|скрафтил[аи]?|поставил[аи]?|нарубил[аи]?|накопал[аи]?|добыл[аи]?|переплавил[аи]?)(?![а-я])");
    /** Promises that {@link OpenRouterClient#PROMISE} does not know: «щас накопаем», «ща скую». «Давай скрафтим» and «Построим бревенчатый?» are offers. */
    private static final Pattern SOON = Pattern.compile("(?<![а-я])(?<!(?:не|давай|давай сначала) )(?:(?:по)?ищ(?:у|ем)|найд(?:у|ем)|добудем|(?:на|вы)копаем|выкопаю|(?:по|до)строим|(?:с|вы)ку(?:ю|ем)"
            + "|(?:с|по)гоняю|сгоняем|сбегаем|сходим|(?:на|с)рубим|принесем|возьмем|соберем|поставим|раздобу(?:ду|дем)|метнусь|начну)(?![а-я])");
    /** «Построю, если дашь брёвен»: it is the player's turn. */
    private static final Pattern IF = Pattern.compile("(?<![а-я])(?:если|когда|как только|как рассвет[а-я]*)(?![а-я])");
    /** A clause with any of these tells of another time, another doer or a condition. */
    private static final Pattern NOT_NOW = Pattern.compile("(?<![а-я])(?:не|ни|уже|вчера|утром|вечером|ночью|днем|раньше|давно|тогда|прошл[а-я]+|последн[а-я]+|назад|всю|весь|почти|скоро|будет|ты|вы|сам|сама|меня|раз|если|когда|бы|пока|потом|чтобы|карман)(?![а-я])");

    /** Beside the done verb only these: «рыбу коту отдал», «ферму построил», «себе сделал» tell of something else by a word not listed. */
    private static final Pattern PLAIN = Pattern.compile("я|мы|тут|там|здесь|вот|да|ну|на|окей|ок|ладно|только|что|сейчас|рядом|уж|" + FILLERS
            + "|[а-я]{2,}(?:ый|ий|ой|ая|яя|ое|ее|ую|юю|ые|ие|ых|их)|" + THING);
    /** Longer texts are no plain order and no plain claim; a cap also keeps the patterns shallow. */
    private static final int LONGEST = 1000;

    private CompanionDoneClaim() { }

    /** An honest «такого нет», «не умею», «уже есть» to an order: no promise and no deed in it, so the player must hear it. */
    static boolean refuses(String reply) {
        String said = plain(reply);
        if (!CANNOT.matcher(said).find() || AT_IT.matcher(said).find()) return false;
        if (IF.matcher(said).find()) return true;
        // «Добуду, потом построю»: put off is only the clause that says so. «Построю бревенчатый?» offers.
        for (String clause : said.replaceAll("[^.!?]*\\?", "").split("[,.;!?]"))
            if (!clause.matches(OpenRouterClient.PUT_OFF_PROMISE) && (OpenRouterClient.PROMISE.matcher(clause).find() || !said.contains("?") && SOON.matcher(clause).find())) return false;
        return true;
    }

    static boolean without(String order, String reply, String name) {
        if (order.length() > LONGEST || reply.length() > LONGEST) return false;
        String asked = unnamed(order, name);
        if (calledOff(asked)) return false;
        List<Deed> done = new ArrayList<>();
        Set<Integer> wanted = ordered(asked, done);
        String said = plain(reply);
        if (wanted.isEmpty() || REFUSAL.matcher(said).find()) return false;
        for (String sentence : said.split("(?<=[.!?…\\n])")) {
            if (sentence.contains("?")) continue;
            // «Готово, …» opens a sentence; «три палки, и готово» is a recipe.
            if (words(sentence.split("[,;:—]| - ", 2)[0]).matches("готово|сделано")) return true;
            for (String part : sentence.split("[,;:—]| - | и ")) {
                String clause = words(part);
                if (!NOT_NOW.matcher(clause).find() && claims(clause, wanted, done)) return true;
            }
        }
        return false;
    }

    private static String unnamed(String order, String name) {
        // «Дай хлеба, Олег»: set off by a comma it is the address, «дай хлеба Олегу» is not.
        return CompanionChatAddress.withoutLeadingName(order, name).replaceFirst("(?iu)\\s*,\\s*" + Pattern.quote(name.trim()) + "\\s*[.!]*\\s*$", "");
    }

    /**
     * The phrase ends by taking the order back («принеси угля… а, не надо»): after the word that does it come only words that
     * order nothing. {@link #calledOff} will not do for a promise: it also turns down every order with a word it does not know.
     */
    static boolean takenBack(String order, String name) {
        String[] words = words(CORRECTION.matcher(plain(unnamed(order, name))).replaceAll(" ")).split(" ");
        // Speech comes without commas: «принеси угля не надо олег».
        if (words[words.length - 1].equals(plain(name).trim())) words[words.length - 1] = "";
        for (int i = words.length - 1; i >= 0; i--) {
            String word = words[i];
            if (word.isEmpty()) continue;
            String before = i == 0 ? "" : words[i - 1], after = i == words.length - 1 ? "" : words[i + 1];
            // The order stands: «только не все», «у меня нет», «и не забудь», «не отменяй».
            if (word.equals("не")) return after.matches("|надо|нужн[а-я]*");
            if (word.equals("нет")) return before.matches("|а|хотя|ой|да|ну");
            if (word.matches(TAKEN_BACK)) return !before.equals("не");
            if (!ORDERLY.matcher(word).matches() || word.matches(THING) || DEEDS.stream().anyMatch(deed -> word.matches(deed.verbs))) return false;
        }
        return false;
    }

    /** The phrase as a whole is judged, not the order found in one clause of it: a wrong retry does what nobody asked for. */
    private static boolean calledOff(String order) {
        String kept = CORRECTION.matcher(order).replaceAll(" ");
        // «Он мне: дай хлеба» is retold.
        if (kept.contains(":") || NO_ORDER.matcher(kept).find() || order.matches(OpenRouterClient.PUT_OFF_PROMISE)
                || order.contains("?") && WHETHER.matcher(order).find()) return true;
        // Every letter counts here: «дай Steve хлеба» names somebody else.
        for (String word : WHERE.matcher(kept.replaceAll("[^\\p{L}0-9]+", " ")).replaceAll(" ").trim().split(" +"))
            if (!ORDERLY.matcher(word).matches()) return true;
        return false;
    }

    /** The kinds of things the player orders, and the words that say each of those deeds is done; none for anything but a plain order. */
    private static Set<Integer> ordered(String order, List<Deed> done) {
        Set<Integer> wanted = new HashSet<>();
        for (String part : order.split("[.,!?…;:—\\n]| (?:и|а|затем) ")) {
            String clause = words(part);
            Matcher need = NEED.matcher(clause);
            if (need.matches()) {
                wanted.addAll(kindsIn(need.group(2)));
                done.add(DEEDS.get(0)); done.add(DEEDS.get(1));
            }
            for (Deed deed : DEEDS) {
                Matcher found = deed.order.matcher(clause);
                if (!found.matches()) continue;
                String thing = found.group("after") != null ? found.group("after") : found.group("before");
                // «Там курица. Дай мне одну»: the thing was named a sentence before.
                Set<Integer> kinds = kindsIn(thing == null ? order : thing);
                if (!kinds.isEmpty()) { wanted.addAll(kinds); done.add(deed); }
            }
        }
        return wanted;
    }

    private static boolean claims(String clause, Set<Integer> wanted, List<Deed> done) {
        Set<Integer> named = kindsIn(PLACE.matcher(clause).replaceAll(" "));
        boolean same = wanted.contains(ANY) ? !named.isEmpty() : named.contains(ANY) || named.stream().anyMatch(wanted::contains);
        String here = clause.replaceFirst("^(?:(?:ну|на|вот|да|окей|ок|ладно) )+(?=вот тебе|держи|лови)", "");
        // «Лови» alone may be an advice: «речка рядом, лови».
        if (here.equals("держи")) return true;
        if (here.matches("(?:вот тебе|держи|лови) .*")) return same;
        // «Верстак готов», not «я всегда готов» and not «сделать готов».
        if (same && done.stream().anyMatch(Deed::made) && clause.matches("(?:(?!я )[а-я]+(?<!ть) ){1,3}готов[оаы]?")) return true;
        return (same || named.isEmpty()) && done.stream().anyMatch(deed -> says(clause, deed));
    }

    private static boolean says(String clause, Deed deed) {
        // «Приготовил в печке» is the deed; «отдал в печку» is somebody else's.
        String left = deed == DEEDS.get(0) ? clause : PLACE.matcher(clause).replaceAll(" ").trim();
        List<String> words = List.of(left.split(" +"));
        return words.stream().anyMatch(word -> deed.done.matcher(word).matches())
                && words.stream().allMatch(word -> deed.done.matcher(word).matches() || PLAIN.matcher(word).matches());
    }

    private static Set<Integer> kindsIn(String text) {
        Set<Integer> kinds = new HashSet<>();
        Matcher word = THING_WORD.matcher(text);
        while (word.find())
            for (int i = 0; i < KINDS.size(); i++) if (KINDS.get(i).matcher(word.group()).lookingAt()) kinds.add(i);
        return kinds;
    }

    private static Deed deed(String order, String asked, String done) {
        String verb = "(?:(?:" + order + ")|(?:можешь|сможешь|надо|давай|прошу) (?:" + FILLER + " ){0,2}(?:" + asked + "))";
        // Two words may stand before it («саня ну дай кирку»), but no «не»; or the thing itself does («курятину пожарь нам»).
        return new Deed(Pattern.compile("(?:(?!не )[а-я]+ ){0,2}?" + verb + "(?: " + FILLER + ")*(?: (?<after>" + THING + ").*)?"
                + "|(?:" + FILLER + " ){0,2}(?<before>" + THING + ") " + verb + "(?: " + FILLER + ")*"),
                Pattern.compile("(?<![а-я])(?:" + done + ")(?:а|и|ла|ли)?(?![а-я])"), order.startsWith("сделай") || order.startsWith("приготовь"), order + "|" + asked);
    }

    private static List<Pattern> kinds(String... stems) { return java.util.Arrays.stream(stems).map(Pattern::compile).toList(); }
    private static String plain(String text) { return text.toLowerCase(Locale.ROOT).replace('ё', 'е'); }
    private static String words(String text) { return text.replaceAll("[^а-я0-9]+", " ").trim(); }
}
