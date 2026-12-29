package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMarkerNames;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the player says about a named place: «запомни это место, это дом» saves a marker, «иди к колодцу», «проведи меня
 * до железного рудника», «отведи меня к даче», «охраняй дачу» and «отнеси ресы в дом» walk to one, «домой» and «иди
 * домой» walk home (a marker named «дом» first, the home he knows otherwise), and «забудь дачу»,
 * «забудь метку дачу», «удали точку дачу» or «забудь всё» take one or every marker off his list. A forget word about a
 * thing, not a place — «забудь, что я говорил», «забудь, где дача», «забудь про молоко», «забудь всё про метку» — names
 * no marker and stays the model's. A name that fits no marker, or one place that more than one marker fits, is answered
 * with one honest question and no walk; two markers
 * named as two legs («иди на второй остров потом на первый остров») are left to the model, which plans the whole route.
 * So is a phrase whose tail is more than a name: «запомни, меня зовут Вася», «сходи в лес, наруби дров», «забудь, я сам».
 * <p>
 * No client classes, so the chat screen and the GameTests read the same phrases. Names are the player's own words: the
 * comparison is generic (stems and Russian case forms), never a list of known place words. What the phrase still says
 * after the name («потом домой») is the {@link Result#leftover()}, so the router can leave a two-step request to the
 * model instead of walking only its first leg.
 */
public final class CompanionPlaceSpeech {
    /** {@code MODEL}: a ride for the player, a side of the world, a fact to remember, an errand in a place — the model's, read by no
     * rule after the places. {@code REWORDED}: no marker at all but an order the router knows in other words, and the name is that
     * order: «сложи вещи в сундук» for «отнеси вещи в сундук». */
    public enum Kind { NONE, REMEMBER, GO, GUARD, CARRY, FORGET, FORGET_ALL, UNKNOWN, AMBIGUOUS, HOME, EMPTY_NAME, TOO_LONG, COORDINATES, MODEL, REWORDED }

    /** kind: what the phrase means; name: the marker it names (for a forget of several, the phrase as said, which the
     * store resolves to every marker it means); question: the one honest question or line, or null; leftover: what the
     * phrase still says after the name («потом домой» in «иди к даче, потом домой»). */
    public record Result(Kind kind, String name, String question, String leftover) {
        public Result(Kind kind, String name, String question) { this(kind, name, question, ""); }
        static Result none() { return new Result(Kind.NONE, "", null); }
        static Result model() { return new Result(Kind.MODEL, "", null); }
    }

    /** The group «here» is the word that points at the spot; without it the phrase is a fact to remember, not a place. */
    private static final Pattern REMEMBER = Pattern.compile("(?U)^(?:запомни|запомните|запиши|запишите|отметь|отметьте)\\b\\s*[,:;—-]?\\s*"
            + "(?<here>(?:(?:это|вот\\s+это|здесь|тут)\\b\\s*)?место\\b(?:\\s+как\\b)?|(?:это|вот\\s+это|здесь|тут)\\b)?"
            + "\\s*[,:;—-]?\\s*(?<name>.*)$");
    /** «Отметь это место на карте»: where the marker is shown, no part of its name. */
    private static final Pattern ON_THE_MAP = Pattern.compile("(?U)[\\s,]*\\bна\\s+карт[еу]\\b");
    /** «Забудь дачу»: the bare word names a saved marker to take off the list. */
    private static final Pattern FORGET_BARE = Pattern.compile("(?U)^(?:забудь|забудьте)\\b"
            + "(?<pause>\\s*[.!…,:;—-]+)?\\s*(?:(?:эту|ту|мою|нашу|этот|тот|мой|наш|это|мое|наше)\\s+)?(?<name>.*)$");
    /** «Забудь метку дачу», «удали точку дачу»: the object word says the name is a marker, not a thing to forget about. */
    private static final Pattern FORGET_NAMED = Pattern.compile("(?U)^(?:забудь|забудьте|удали|удалите)\\b"
            + "\\s*[,:;—-]?\\s*(?:(?:эту|ту|мою|нашу|это)\\s+)?(?:метк[ауие]|точк[ауие]|мест[оа])\\b\\s*[,:;—-]?\\s*(.*)$");
    /** «Забудь всё», «забудь все метки»: every marker of the list goes. The tail is what follows «всё». «Забудь, всё» drops the subject. */
    private static final Pattern FORGET_ALL = Pattern.compile("(?U)^(?:забудь|забудьте|удали|удалите)\\s+вс[её]\\b\\s*(.*)$");
    /** «домой», «иди домой», «давай домой», «вернись домой»: the walk home takes no preposition and needs no marker. */
    private static final Pattern HOME_GO = Pattern.compile("(?U)^(?:давай\\b[\\s,]+)?(?:(?:иди|идите|пойди|пойдите|сходи|сходите|сбегай|беги|бегите|шагай|шагайте"
            + "|ступай|ступайте|веди|ведите|проводи|проводите|дойди|дойдите|вернись|вернитесь|возвращайся|возвращайтесь|пошли|пойдем|идем)\\b[\\s,!]+)?домой\\b(.*)$");
    /** «Проводишь до дома?», «отведи домой», «пошли домой»: the walk home with the player, not his own («иди домой»). */
    private static final Pattern HOME_LEAD = Pattern.compile("(?U)^(?:(?:ну|а|давай|слушай)\\b[\\s,]+)*(?:(?:можешь|сможешь)\\s+(?:(?:меня|нас)\\s+)?(?:проводить|отвести|довести|провести)"
            + "|проводи(?:шь|ть|те)?|проведи(?:те)?|проведешь|отведи(?:те)?|отведешь|доведи(?:те)?|доведешь|веди(?:те)?|пошли|пойдем|идем)"
            + "(?:\\s+(?:меня|нас))?\\s+(?:домой|(?:до|к)\\s+(?:дома|дому|дом))[\\s?.!]*$");
    /** The name the walk home is ordered by: a marker of that name comes first, and the home he knows otherwise. */
    private static final String HOME_NAME = "дом";
    private static final Pattern GO = Pattern.compile("(?U)^(?:иди|идите|пойди|пойдите|сходи|сходите|сбегай|беги|бегите|шагай|шагайте"
            + "|ступай|ступайте|веди|ведите|проведи|проведите|проводи|проводите|отведи|отведите|доведи|доведите|подведи|подведите"
            + "|дойди|дойдите|доберись|доберитесь|подойди|подойдите|вернись|вернитесь|возвращайся|пошли|пойдем|идем)\\b"
            + "(?:\\s+\\p{L}+){0,3}?\\s+(?:к|ко|до|в|на|у)\\s+(.+)$");
    private static final Pattern GUARD = Pattern.compile("(?U)^(?:охраняй|охраняйте|охранять|охраняешь|сторожи|сторожите"
            + "|защищай|защищайте|защити|защитить|защищаешь|прикрывай|прикрывайте|береги|берегите)\\b"
            + "(?:\\s+(?:наш|наша|наше|наши|мою|мой|моя|мои|ту|тот|этот|эту|нашу|нашего)\\b)?\\s+(.+)$");
    private static final Pattern CARRY = Pattern.compile("(?U)^(?:отнеси|отнесите|отнести|занеси|занесите|занести|унеси|унесите|унести"
            + "|перенеси|перенесите|перенести|отвези|отвезите|отвезти|снеси|снесите|снести|доставь|доставьте|доставить)\\b"
            + "(?:\\s+\\p{L}+){0,4}?\\s+(?:в|во|к|ко|до|на)\\s+(.+)$");
    /** «Отвези меня», «отвези нас»: the player rides along, nothing is carried. */
    private static final Pattern RIDE = Pattern.compile("(?U)^(?:отвези|отвезите|отвезти)(?:\\s+\\p{L}+){0,2}?\\s+(?:меня|нас)\\b");
    /** «Дойди до шахты», «иди к базе у шахты»: the place is asked for in the genitive, where «шахты» may be «шахта» too. */
    private static final Pattern GENITIVE = Pattern.compile("(?U)\\b(?:до|у)\\b");
    /** «Север», «сторону юга», «самый север», «юго-запад»: a side of the world, not a marker's name. */
    private static final Pattern SIDE = Pattern.compile("(?U)^(?:(?:сторону|самый|крайний)\\s+)?(?:(?:северо|юго)\\s*-?\\s*)?(?:север|юг|восток|запад)[ауе]?\\b");
    /** «Пошли в ад», «идём к дракону», «пойдём в пещеру»: with no marker named so it is the place the game has, never a name to ask about. */
    private static final Pattern GAME_PLACE = Pattern.compile("(?U)(?:ада?|аду|кра[йяю]|энда?|энду|(?:нижн|верхн|адск)\\p{L}* мир\\p{L}*|эндер мир\\p{L}*|(?:эндер )?дракон\\p{L}*|шахт(?:[аеуы]|ой|ою|ам|ами|ах)?|пещер(?:[аеуы]|ой|ою|ам|ами|ах)?)(?: \\p{L}+)?");
    /** «Пойдём со мной в шахту», «иди за мной в лес»: he goes with the player, not to a marker. */
    private static final Pattern WITH_ME = Pattern.compile("(?U)\\b(?:со|за)\\s+мной\\b");
    /** «Отнеси вещи в сундук», «отнеси железо в печь»: a block that takes things, not an unknown marker. */
    private static final Pattern CONTAINER = Pattern.compile("(?U)\\b(?:сундук|сундуч|бочк|ящик|шалкер|воронк|раздатчик|выбрасывател|коптильн|печ[ьик]|стойк|компостер)");
    /** Words that point at a person, not at a place: «охраняй меня», «иди ко мне», «веди меня ко мне» name no marker. */
    private static final Set<String> PEOPLE = Set.of("меня", "нас", "себя", "его", "нее", "ее", "их", "вас", "тебя",
            "мне", "нам", "себе", "ему", "ей", "им", "вам", "тебе");
    /** Who does something, and «не»: with one of them the words after «запомни это место» are a sentence, not a name. */
    private static final Set<String> SUBJECTS = Set.of("я", "ты", "мы", "вы", "он", "она", "они", "не");
    /** «Вернись к работе», «возвращайся к своим делам»: the order he was doing, not a place. */
    private static final Set<String> WORK_WORDS = Set.of("работе", "заказу", "делу", "делам");
    /** A longer tail is no name to ask about: «сходи в лес наруби дров», «сходи в шахту за железом». */
    private static final int NAME_WORDS = 2;
    /** «Забудь про молоко», «забудь об этом»: the word is a thing he is told about, not a place to take off the list. */
    private static final Set<String> PREPOSITIONS = Set.of("про", "о", "об", "обо");
    /** «Забудь, что я говорил», «забудь, где дача»: a clause opener says what he is told about, not a place on the list. */
    private static final Set<String> CLAUSE_WORDS = Set.of("что", "как", "когда", "где");
    /** «Забудь цель», «забудь задачу»: an order he is doing, not a place on the list — the goal and stop grammar own them. */
    private static final Set<String> ORDER_WORDS = Set.of("цель", "цели", "дракона", "задачу", "задачи");
    /** «дом» and «домик» are the home he already knows: with no marker of that name the phrase stays the model's. */
    private static final Set<String> HOME_WORDS = Set.of("дом", "домик");
    /** Words that say the request has more than one leg: «и», «потом», «затем», «обратно», «снова», «ещё раз». */
    private static final Set<String> STEPS = Set.of("и", "потом", "затем", "обратно", "снова", "опять", "еще", "раз");
    /** Words that still mean the list itself when they follow «забудь всё»: «забудь все метки», «забудь всё точки». */
    private static final Set<String> LIST_WORDS = Set.of("метки", "метку", "меток", "точки", "точку", "точек",
            "места", "место", "метками", "точками", "все", "всё");
    /** Polite or filler words that do not turn «забудь всё» into a compound order. */
    private static final Set<String> SOFTENERS = Set.of("давай", "ну", "и", "всё", "все");

    private static final Pattern LEADS = Pattern.compile("(?U)\\b(?:веди|ведите|проведи|проведите|проводи|проводите|отведи|отведите|доведи|доведите|пошли|пойдем|идем)\\b");

    /** «Отведи меня домой», «проведи нас домой»: the led forms of the walk home that {@link #HOME_GO} does not read. */
    private static final Pattern HOME_LED = Pattern.compile("(?U)^(?:давай\\b[\\s,]+)?(?:веди|ведите|проведи|проведите|проводи|проводите|отведи|отведите|доведи|доведите)\\b"
            + "(?:\\s+(?:меня|нас)\\b)?[\\s,!]+домой\\b(.*)$");
    /** The slot of a go_to_place with more to do after it where the player is: no portal is taken (CompanionPortalLeg). */
    public static final String SLOT_STAY = "stay";

    private CompanionPlaceSpeech() { }

    /** «Веди», «проводи», «отведи меня», «пошли»: the player comes along and is waited for, on the way (CompanionHomeEscort) and at a portal (CompanionPortalLeg). */
    static boolean leads(String text) { return LEADS.matcher(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е')).find(); }

    /** The marker order of the phrase, or NONE when the phrase says nothing about a named place. */
    public static Result parse(String text, String companionName, List<String> knownNames, boolean enabled) {
        if (text == null) return Result.none();
        String said = plain(text, companionName);
        if (said.isEmpty()) return Result.none();
        // «Забудь дачу» is a word about the list, not about walking: it works with the feature switched off.
        Result forgotten = forget(said, knownNames);
        if (forgotten != null) {
            // Check the original ending: plain() has already stripped «пожалуйста» from «забудь дачу, пожалуйста?».
            if ((forgotten.kind() == Kind.FORGET || forgotten.kind() == Kind.FORGET_ALL) && said.contains("?")
                    && !politeQuestion(text)) return Result.model();
            return forgotten;
        }
        // «Иди домой» is the walk home, not a named place: it works with the markers switched off, and a marker named
        // «дом» is taken first where there is one.
        var home = HOME_GO.matcher(said);
        if (!home.matches()) home = HOME_LED.matcher(said);
        if (home.matches()) return new Result(Kind.GO, HOME_NAME, null, CompanionMarkerNames.clean(home.group(1)));
        // «Отвези меня к озеру» is a ride for the player, not things to carry (task 113), and «иди на север и добудь дерево» a
        // side of the world the heading did not take (task 112): the model's, with the markers on or off, so a tail «…, жди
        // там» never becomes a bare stay. With a marker of the name the boat ride is the heading grammar's, read before.
        if (RIDE.matcher(said).find() || CompanionHeadingCommands.rowsToPlace(said)) return Result.model();
        for (Pattern order : List.of(CARRY, GUARD, GO)) {
            var m = order.matcher(said);
            if (!m.matches()) continue;
            if (SIDE.matcher(m.group(1).strip()).find()) return Result.model();
            break;
        }
        if (!enabled) return Result.none();
        Result remembered = remember(said);
        if (remembered.kind() != Kind.NONE) return remembered;
        var carried = CARRY.matcher(said);
        if (carried.matches()) return place(Kind.CARRY, carried.group(1), knownNames, said);
        var guarded = GUARD.matcher(said);
        if (guarded.matches()) return place(Kind.GUARD, guarded.group(1), knownNames, said);
        var went = GO.matcher(said);
        if (went.matches()) return place(Kind.GO, went.group(1), knownNames, said);
        return Result.none();
    }

    private static final Pattern LAST_ASKED = Pattern.compile("(?sU)[^?]*[\\s,]+(\\p{L}+)\\s*!*\\?[?!]*");
    /** Softeners of an order that are part of what is asked when the «?» hangs on them: «забудь всё?». */
    private static final Set<String> ASKED_WORDS = Set.of("и", "все", "обратно");

    /** «Забудь дачу, пожалуй?»: the «?» hangs on a word that only softens the order, the same words {@code oneStep} knows. */
    private static boolean politeQuestion(String text) {
        var asked = LAST_ASKED.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е').strip());
        return asked.matches() && !ASKED_WORDS.contains(asked.group(1)) && CompanionLocalCommands.oneStep(asked.group(1));
    }

    /** True when the whole phrase asks him to see the player home. A marker with a like name («до дома у реки») is no match. */
    static boolean leadsHome(String text, String companionName) {
        return text != null && HOME_LEAD.matcher(plain(text, companionName)).matches();
    }

    /** Only the remembering part of the phrase: used before the work grammar, so «запомни это дом2» keeps its digits. */
    public static Result remember(String text, String companionName, boolean enabled) {
        return !enabled || text == null ? Result.none() : remember(plain(text, companionName));
    }

    private static Result remember(String said) {
        var remembered = REMEMBER.matcher(ON_THE_MAP.matcher(said).replaceAll(""));
        if (!remembered.matches()) return Result.none();
        String name = CompanionMarkerNames.nameIn(remembered.group("name"));
        List<String> words = CompanionMarkerNames.tokens(name);
        // «Запомни, меня зовут Вася», «запомни это: я люблю кошек», «запомни это место и пойдём»: a fact or a second order.
        if (remembered.group("here") == null || personWord(words) || words.stream().anyMatch(SUBJECTS::contains)
                || !words.isEmpty() && (CLAUSE_WORDS.contains(words.getFirst()) || STEPS.contains(words.getFirst()))) return Result.model();
        if (name.isEmpty()) return new Result(Kind.EMPTY_NAME, "", "Как назвать это место? Скажи «запомни это место, " + "название».");
        // One validator for speech, the plan codec and the screen: a name they refuse is not a marker here either.
        if (!CompanionMarkerNames.valid(name)) {
            if (name.length() > CompanionMarkerNames.MAX)
                return new Result(Kind.TOO_LONG, name, "Название метки — до " + CompanionMarkerNames.MAX + " символов. Как назвать это место покороче?");
            return new Result(Kind.COORDINATES, name, "«" + name + "» — это координаты, а не название. Как назвать это место?");
        }
        return new Result(Kind.REMEMBER, name, null);
    }

    /** The forget order of the phrase, or null when the phrase is not about taking a marker off the list. */
    private static Result forget(String said, List<String> knownNames) {
        var all = FORGET_ALL.matcher(said);
        if (all.matches()) {
            // «Забудь всё про молоко», «забудь всё про метку»: «всё» with a preposition after it is a subject he is told
            // about, not the list, so the model answers and no marker goes. The bare «забудь всё» still empties it.
            if (PREPOSITIONS.contains(firstWord(all.group(1)))) return Result.none();
            // «Забудь всё и добудь дерево» is a compound order: only the whole message counts as «всё».
            if (!onlyTheList(all.group(1))) return Result.none();
            return new Result(Kind.FORGET_ALL, "", null);
        }
        var named = FORGET_NAMED.matcher(said);
        var bare = FORGET_BARE.matcher(said);
        boolean asMarker = named.matches();
        if (!asMarker && !bare.matches()) return null;
        String target = (asMarker ? named.group(1) : bare.group("name")).strip();
        List<String> words = CompanionMarkerNames.tokens(target), matches = CompanionMarkerNames.named(knownNames, target, asMarker);
        // «Забудь», «забудь, я сам», «забудь, дачу потом достроим» drop the subject: without «метку» the phrase is about the list only
        // when it names a marker right after the verb, or is one word that may be a name («забудь озеро»).
        boolean more = !asMarker && !namesOnly(matches, target);
        if (more && (bare.group("pause") != null || matches.isEmpty() && (words.size() != 1 || words.getFirst().equals("это")))) return Result.none();
        if (words.isEmpty()) return new Result(Kind.EMPTY_NAME, "", forgetEmpty(knownNames));
        // A person word, a clause opener, a preposition or an order's own word names no marker: «забудь меня»,
        // «забудь, что я говорил», «забудь про молоко», «забудь задачу» stay the model's.
        if (personWord(words) || CLAUSE_WORDS.contains(words.getFirst()) || PREPOSITIONS.contains(words.getFirst())
                || ORDER_WORDS.contains(words.getFirst())) return Result.none();
        // «Забудь старую дачу», «забудь дачу достроим завтра»: a marker's name with more beside it is asked about, never taken off.
        if (more && !matches.isEmpty()) return new Result(Kind.AMBIGUOUS, target, forgetEmpty(knownNames));
        if (matches.isEmpty()) {
            // «Дом» is the home he knows: with no marker of that name the line says so, and the home is never forgotten.
            if (!stemOfFirstHomeWord(words).isEmpty()) return new Result(Kind.HOME, CompanionMarkerNames.clean(target), homeLine(target));
            return new Result(Kind.UNKNOWN, target, forgetUnknown(target, knownNames));
        }
        if (matches.size() == 1) return new Result(Kind.FORGET, matches.getFirst(), null);
        // One place that several markers fit is a question; names that take different words are different markers, and
        // both go («забудь дачу и колодец»), never a question. «Метку шахты и дачу» with «шахта» and «шахты» is one all the same.
        if (sameWords(matches, target) || matches.size() > CompanionMarkerNames.named(knownNames, target).size())
            return new Result(Kind.AMBIGUOUS, target, ambiguous(target, matches));
        return new Result(Kind.FORGET, CompanionMarkerNames.clean(target), null);
    }

    /** True when the phrase names markers and says nothing more: «дачу и колодец», «дачу, ладно?», not «дачу потом достроим». */
    private static boolean namesOnly(List<String> matches, String target) {
        List<String> words = CompanionMarkerNames.tokens(target);
        for (String name : matches) {
            int[] span = CompanionMarkerNames.span(name, matches, target);
            words.subList(span[0], span[1] + 1).replaceAll(word -> "и");
        }
        return !matches.isEmpty() && CompanionLocalCommands.oneStep(String.join(" ", words));
    }

    private static Result place(Kind kind, String tail, List<String> knownNames, String said) {
        String target = tail.strip();
        List<String> words = CompanionMarkerNames.tokens(target);
        if (words.isEmpty() || personWord(words)) return Result.none();
        List<String> matches = CompanionMarkerNames.named(knownNames, target, GENITIVE.matcher(said).find());
        if (matches.size() == 1) return new Result(kind, matches.getFirst(), null, CompanionMarkerNames.without(matches.getFirst(), target));
        if (matches.size() > 1) {
            // Two markers named as two legs are no ambiguity: with a step word («потом», «и», «обратно», «так 5 раз») the
            // model plans the whole route. Only one place reference that several markers fit is a question.
            if (!sameWords(matches, target) && hasSteps(target)) return Result.none();
            return new Result(Kind.AMBIGUOUS, target, ambiguous(target, matches));
        }
        // «Иди в портал»: the game's portal, not an unknown marker — going in is the router's enter_portal (#259).
        // One word may stand before it, as in the router's rule: «иди в этот портал», «иди в адский портал».
        // «Иди в край» and nothing more is the End, too.
        if (kind == Kind.GO && (words.stream().limit(2).anyMatch(w -> w.startsWith("портал") || w.startsWith("незер"))
                || words.size() == 1 && (words.getFirst().equals("край") || words.getFirst().equals("энд")))) return Result.none();
        // «Сходи в лес, наруби дров», «иди в дом, жди там»: more than one leg, so the model plans it all and no rule below takes a part.
        if (hasSteps(target)) return Result.model();
        // No marker: «дом» and «домик» are the home he knows, not an unknown name to ask about.
        if (HOME_WORDS.contains(stemOfFirstHomeWord(words))) return Result.none();
        // A trade errand («сходи купи шлем у кузнеца», «сходи в деревню, проверь торговцев») or the village itself, with no marker of
        // that name, is the model's: it knows the traders and the way (game 18.11; review round 3 — the verb stands before the «у/в»).
        if (CompanionTradeWords.about(said) || words.getFirst().startsWith("деревн")) return Result.none();
        // «Веди к крепости» with no marker named so is the walk where his eye of ender flies (CompanionHeadingCommands); with a
        // «крепость у реки» or a «крепость2» among the markers it is still the question which one.
        if (String.join(" ", words).matches("(?:(?:адск|незерск)\\p{L}* )?крепост.*") && knownNames.stream().noneMatch(CompanionPlaceSpeech::fortress)) return Result.none();
        if (kind == Kind.GO && WITH_ME.matcher(said).find()) return Result.none();
        if (kind == Kind.GO && WORK_WORDS.contains(words.getLast())) return new Result(Kind.REWORDED, "продолжай работу", null);
        // The model's: it tells «пошли в ад» of the road from the word of a cross player.
        if (kind == Kind.GO && GAME_PLACE.matcher(String.join(" ", words)).matches()
                && knownNames.stream().noneMatch(name -> samePlace(name, words.getFirst()))) return Result.model();
        if (kind == Kind.CARRY && CONTAINER.matcher(target).find()) return new Result(Kind.REWORDED, said.replaceFirst("\\S+", "сложи"), null);
        return words.size() > NAME_WORDS ? Result.model() : new Result(Kind.UNKNOWN, target, unknown(target, knownNames));
    }

    /** A marker with the place in its name, «шахта 2» for «в шахту»: then the question is which marker to go to. */
    private static boolean samePlace(String marker, String said) {
        String stem = said.substring(0, Math.max(2, said.length() - 1));
        return CompanionMarkerNames.tokens(marker).stream().anyMatch(word -> word.startsWith(stem) && GAME_PLACE.matcher(word).matches());
    }

    /** A marker with «крепость» in its name: «веди к крепости» is about the markers then, not the eye of ender's walk. */
    static boolean fortress(String marker) { return marker.toLowerCase(Locale.ROOT).contains("крепост"); }

    /**
     * True when every matched name takes the same words of the phrase: one place reference that several markers fit
     * («колодец» and «колодцы» for «к колодцу»). Names on different words are different places of the phrase.
     */
    private static boolean sameWords(List<String> matches, String target) {
        int[] first = null;
        for (String name : matches) {
            int[] span = CompanionMarkerNames.span(name, matches, target);
            if (span == null) continue;
            if (first == null) { first = span; continue; }
            if (span[0] > first[1] || span[1] < first[0]) return false;
        }
        return true;
    }

    /** True when the phrase names more than one leg: a comma or a step word («и», «потом», «обратно», «ещё раз»). */
    static boolean hasSteps(String said) {
        if (said.contains(",")) return true;
        for (String word : CompanionMarkerNames.tokens(said)) if (STEPS.contains(word)) return true;
        return false;
    }

    /** The first word of a tail, or "" when it has none: what «забудь всё про …» says after «всё». */
    private static String firstWord(String tail) {
        List<String> words = CompanionMarkerNames.tokens(tail);
        return words.isEmpty() ? "" : words.getFirst();
    }

    /** True when «забудь всё» is the whole message: nothing after it but words about the list itself. */
    private static boolean onlyTheList(String tail) {
        for (String word : CompanionMarkerNames.tokens(tail)) {
            if (!LIST_WORDS.contains(word) && !SOFTENERS.contains(word)) return false;
        }
        return true;
    }

    /** A word that points at a person is never a marker name, whatever the list holds. */
    private static boolean personWord(List<String> words) {
        for (String word : words) if (PEOPLE.contains(word)) return true;
        return false;
    }

    /** The head word of the target when it is a home word: «до дома», «к домику», «в дом». */
    private static String stemOfFirstHomeWord(List<String> words) {
        for (String word : words) {
            for (String home : HOME_WORDS) if (CompanionMarkerNames.matches(home, word)) return home;
        }
        return "";
    }

    private static String ambiguous(String target, List<String> matches) {
        return "Под «" + CompanionMarkerNames.clean(target) + "» подходят метки: " + quoted(matches)
                + ". Какую ты имеешь в виду?";
    }

    private static String unknown(String target, List<String> knownNames) {
        String clean = CompanionMarkerNames.clean(target);
        if (knownNames.isEmpty()) return "Меток пока нет. Скажи «запомни это место, " + clean + "», и я запомню.";
        return "Не знаю метки «" + clean + "». Известные метки: " + quoted(knownNames) + ". К какой идти?";
    }

    /** «Забудь дом» with no marker of that name: it is the home he knows, and the home is never forgotten silently. */
    private static String homeLine(String target) {
        return "«" + CompanionMarkerNames.clean(target) + "» — это наш дом, а не метка: дом я не забываю.";
    }

    private static String forgetEmpty(List<String> knownNames) {
        if (knownNames.isEmpty()) return "Меток пока нет: забывать нечего.";
        return "Какую метку забыть? Известные метки: " + quoted(knownNames) + ".";
    }

    private static String forgetUnknown(String target, List<String> knownNames) {
        String clean = CompanionMarkerNames.clean(target);
        if (knownNames.isEmpty()) return "Меток пока нет: «" + clean + "» забывать нечего.";
        return "Не знаю метки «" + clean + "». Известные метки: " + quoted(knownNames) + ". Какую забыть?";
    }

    private static String quoted(List<String> names) {
        return String.join(", ", names.stream().map(name -> "«" + name + "»").toList());
    }

    /** Lower case, ё as е, without «пожалуйста», his name in front or at the end and the full stop or «!» at the end. */
    private static String plain(String text, String companionName) {
        String value = text.toLowerCase(Locale.ROOT).replace('ё', 'е').strip();
        String name = companionName == null || companionName.isBlank() ? null : Pattern.quote(companionName.toLowerCase(Locale.ROOT).replace('ё', 'е'));
        if (name != null) value = value.replaceFirst("^" + name + "[,! ]+", "");
        value = value.replaceAll("(?U)(?<=\\S)[\\s,]*\\bпожалуйста\\b", "");
        // «Забудь всё, Олег» keeps the address and stays the model's: read as «забудь всё», it would empty the list.
        if (name != null) value = value.replaceFirst("(?U)(?<!\\bвсе[\\s,]{0,4})[\\s,]+" + name + "[\\s.!]*$", "");
        return value.replaceAll("[.!]+$", "").strip();
    }
}
