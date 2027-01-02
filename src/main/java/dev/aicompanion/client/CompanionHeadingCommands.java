package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMarkerNames;

import java.util.regex.Pattern;

/**
 * «Веди на северо-восток», «пройди 200 блоков на запад», «веди на юг, пока не найдём деревню» (issue #71): the whole phrase is
 * the order, so a request with more in it («…и добудь дерево») goes to the model. «Веди к крепости», «брось око» the same.
 */
public final class CompanionHeadingCommands {
    private static final String COMPASS = "(?:северо|юго)[\\s-]?(?:запад|восток)|север|юг|запад|восток";
    private static final String DISTANCE = "(\\d{1,4})\\s*(?:блок\\p{L}*|шаг\\p{L}*|метр\\p{L}*)?";
    private static final String UNTIL_STOP = "(?:пока|покуда)\\s+(?:(?:я|тебе)\\s+)*не\\s+скажу(?:\\s+тебе)?[\\s:«\"'“„]+стоп[.!]*[»\"'”’“]?";
    private static final String ROW_UNTIL_STOP = "(?:[\\s,]+" + UNTIL_STOP + ")?";
    private static final Pattern ORDER = Pattern.compile("(?sU)(?:(?:ну|а|давай|пожалуйста)[\\s,]+)*"
            + "(?:веди|поведи|отведи|проведи|иди|пойди|пошли|пойдем|идем|двигай|двигаем|шагай|пройди|пройдем)(?:\\s+(?:нас|меня))?"
            + "(?:\\s+" + DISTANCE + ")?"
            + "\\s+(?:на|в\\s+сторону|к)\\s+(" + COMPASS + ")[ауе]?"
            + "(?:\\s+" + DISTANCE + ")?"
            + "(?:[\\s,]+(?:" + UNTIL_STOP + "|(?:пока|покуда)\\s+не\\s+(?:найдем|найдешь|увидим|увидишь|встретим)\\s+(\\p{L}+)))?"
            + "[\\s,.!]*(?:пожалуйста)?[\\s.!]*");
    /**
     * «Веди к крепости», «найди адскую крепость»: the fortress of the Nether named so, the End's («крепость Края», «брось око»: where
     * his eye of ender flies), or, with neither named, the one of the world they are in.
     */
    private static final Pattern FORTRESS = Pattern.compile("(?sU)(?:(?:ну|а|давай|пожалуйста)[\\s,]+)*"
            + "(?:(?:(?:веди|поведи|отведи|проведи|иди|пойди|пошли|пойдем|идем|погнали)(?:\\s+(?:нас|меня))?\\s+(?:к|в|до)"
            + "|(?:найди|ищи|поищи|найдем|поищем)(?:\\s+(?:нам|мне))?)\\s+(?:(?<hell>адск|незерск)\\p{L}*\\s+)?крепост[иь](?:\\s+(?:(?<end>края)|(?<nether>незера|в\\s+незере)))?"
            + "|(?<eye>брось|бросай|кинь|кидай|запусти)\\s+око(?:\\s+(?:края|эндера))?"
            // «Комната портала», «портал Края» name the stronghold; a bare «портал» may be the one to the Nether.
            // «В портал Края» is a step through it (enter_portal, the model's): «в» goes with the room only.
            + "|(?<room>(?:(?:(?:веди|поведи|отведи|проведи|пошли|пойдем|идем)(?:\\s+(?:нас|меня))?\\s+(?:в|к)|(?:найди|ищи|поищи|найдем|поищем))\\s+"
            + "комнат\\p{L}*\\s+(?:с\\s+)?портал\\p{L}*(?:\\s+края)?"
            + "|(?:(?:веди|поведи|отведи|проведи|пошли|пойдем|идем)(?:\\s+(?:нас|меня))?\\s+к|(?:найди|ищи|поищи|найдем|поищем))\\s+портал\\p{L}*\\s+(?:в\\s+)?края)))[\\s,.!]*(?:пожалуйста)?[\\s.!]*");
    /** «Веди к порталу», «выведи нас из Незера»: the portal he remembers, the way back. «Иди в портал» is going in, another order. */
    private static final Pattern PORTAL = Pattern.compile("(?sU)(?:(?:ну|а|давай|пожалуйста)[\\s,]+)*"
            + "(?:(?:веди|поведи|отведи|проведи|проводи|доведи|иди|пойди|пошли|пойдем|идем|погнали|вернемся|возвращаемся)(?:\\s+(?:нас|меня))?(?:\\s+(?:назад|обратно))?\\s+(?:к|до)"
            + "\\s+(?:(?:нашему|нашего|тому|того)\\s+)?портал[уа](?:\\s+(?:назад|обратно|домой))?|выведи(?:\\s+(?:нас|меня))?\\s+из\\s+(?:незера|ада))[\\s,.!]*(?:пожалуйста)?[\\s.!]*");
    /** «Обходим», an answer to his own question only: no «потом», no «?», nothing more in the phrase. */
    private static final Pattern ROUND = Pattern.compile("(?sU)(?:(?:да|ну|а|давай|тогда|лучше|пожалуйста)[\\s,]+)*"
            + "(?:обходим|обойдем|(?:(?:пошли|пойдем|идем|веди)\\s+)?в\\s+обход)(?:[\\s,]+пожалуйста)?[\\s.!]*");
    private static final String ROW_START = "(?:переплыви|переплывем|переплыть)\\s+(?:(?<solo>сам)\\s+)?на\\s*(?:лодке|плоту)";
    private static final String ROW_POLITE = "(?:(?:ну|а|давай|пожалуйста|ты|тогда)[\\s,]+)*";
    private static final String ROW_END = "(?:[\\s,.!—]+(?:бро|брат(?:ан)?|друг))?[\\s,.!?]*(?:пожалуйста)?[\\s.!?]*";
    private static final String ROW_SIDE = "(?:(чуть|сильно)\\s+)?(левее|правее|на\\s*лево|на\\s*право)";
    private static final String ROW_VESSEL = "на\\s*(?:(?:этой|этом)\\s+)?(?:лодке|плоту|ней|нем)";
    private static final String ROW_MOVE = "плыви|плыть|греби|грести|плывем|гребем|поплыли";
    private static final Pattern ROW = Pattern.compile("(?sU)" + ROW_POLITE + ROW_START
            + "(?:\\s+(?:на\\s+(" + COMPASS + ")|" + ROW_SIDE + "))?" + ROW_END);
    private static final Pattern ROW_TURN = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:(?:греби|возьми|поверни|держи)\\s+)?" + ROW_SIDE + ROW_END);
    private static final Pattern ROW_LANDMARK = Pattern.compile("(?sU)" + ROW_POLITE + "(?:(" + ROW_START + ")\\s+|(" + ROW_MOVE + ")\\s+)?"
            + "к\\s+(?:той|тому|этой|этому)\\s+\\p{L}+(?:[\\s-]+(?!(?:и|потом|затем)\\b)\\p{L}+){0,2}" + ROW_END);
    private static final String ROW_SEAT = "(?:в\\s+(?:(?:эту|ту)\\s+)?лодку|на\\s+(?:(?:этот|тот)\\s+)?плот)";
    private static final String ROW_HELM = "за\\s+(?:весла|руль)";
    private static final Pattern ROW_BOARD = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:(?:садись|сядь|сесть|залезай|залезь|забирайся|запрыгивай|запрыгни)\\s+(?:(?:первым|сначала)\\s+)?"
            + "(?:" + ROW_SEAT + "(?:\\s+" + ROW_HELM + ")?|" + ROW_HELM + "(?:\\s+" + ROW_SEAT + ")?)"
            + "|(?:бери|возьми)\\s+весла|(?:рули|управляй)\\s+(?:(?:этой|этим)\\s+)?(?:лодкой|плотом))"
            + "(?:[\\s,.!—]+(?:я\\s+(?:за\\s+тобой|сяду\\s+(?:следом|вторым))|и\\s+жди\\s+меня))?" + ROW_END);
    private static final Pattern ROW_MARKER = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:" + ROW_MOVE + "|доплыви|доплывем|отвези\\s+меня)\\s+(?:" + ROW_VESSEL + "\\s+)?"
            + "(?:к|до)\\s+(?:(метк[еи]|точк[еи])\\s+)?(.+)");
    /** «К тому острову» is the one under the crosshair, «к другому» is none he has named; a marker called «другой берег» still is. */
    private static final Pattern POINTED = Pattern.compile("(?U)(?:т(?:ой|ому|ого)|эт(?:ой|ому|ого)|друг(?:ой|ому|ого)|соседн\\p{L}+|ближайш\\p{L}+)\\b.*");
    private static final Pattern AIMED_MARKER = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:поставь|создай|добавь)\\s+(?:метку|точку)\\s+(.+?)\\s+(?:по\\s+прицелу|туда,?\\s+куда\\s+я\\s+смотрю)" + ROW_END);
    private static final Pattern ROW_PASSENGER_SEAT = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:садись|сядь|сесть|залезай|залезь|запрыгивай)\\s+(?:(?:" + ROW_SEAT + ")\\s+)?(?:пассажиром|на\\s+второе\\s+место)"
            + "(?:[\\s,.!—]+я\\s+(?:рулю|буду\\s+(?:рулить|грести)))?" + ROW_END);
    private static final Pattern ROW_READY = Pattern.compile("(?sU)(?:да[\\s,]+)?(?:да|ага|угу|(?:я\\s+)?готова?|поехали|погнали|давай)" + ROW_END);
    private static final Pattern ROW_WAIT = Pattern.compile("(?sU)(?:нет|(?:я\\s+)?не\\s+готова?|подожди|погоди)" + ROW_END);
    private static final Pattern ROW_COURSE = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:" + ROW_MOVE + "|продолжай\\s+(?:плыть|грести))"
            + "(?:\\s+" + ROW_VESSEL + ")?(?:\\s+(прямо|вперед|дальше|назад|обратно|(?:вон\\s+)?туда)|\\s+на\\s+(" + COMPASS + "))?"
            + ROW_UNTIL_STOP + ROW_END);
    private static final String ROW_SEA = "(?:до|в)\\s+(?:моря|море|океана|океан)|к\\s+(?:морю|океану)";
    private static final String ROW_LAKE = "(?:до\\s+озера|в\\s+озеро|к\\s+озеру|на\\s+озеро)";
    private static final Pattern ROW_COMPASS_REPLY = Pattern.compile("(?sU)" + ROW_POLITE + "на\\s+(" + COMPASS + ")" + ROW_END);
    private static final Pattern ROW_BACK = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:(" + ROW_MOVE + ")\\s+)?(?:(чуть|немного|немножко)\\s+)?(?:назад|обратно)" + ROW_END);
    private static final Pattern ROW_CHANNEL = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:" + ROW_MOVE + "|выплыви|выплывем)\\s+"
            + "(?:по\\s+(?:(?:этому|этой)\\s+)?(?:(реке|руслу)|проливу|протоке|каналу)(?:\\s+(" + ROW_SEA + "))?|(" + ROW_SEA + ")"
            + "|(на\\s+(?:(?:большую|открытую)\\s+воду|простор))|(" + ROW_LAKE + "))" + ROW_UNTIL_STOP + ROW_END);
    private static final String RIVER = "(?:" + ROW_MOVE + "|продолжай\\s+плыть)\\s+(?:" + ROW_VESSEL
            + "\\s+)?по\\s+(?:(?:этой|этому)\\s+)?(?:реке|руслу|проливу|протоке)";
    private static final String RIVER_THEN = "(?:" + RIVER + "[\\s,.!?—]+(?:и\\s+)?)?";
    private static final String WHEN = "(?:когда|как\\s+только|если)\\s+";
    private static final String RIVER_LANDMARK = "(?:(?:увидишь|заметишь|найдешь)\\s+(?:(?:какую-нибудь|какой-нибудь|ближайшую|ближайший|разрушенный)\\s+)?(деревню|портал))";
    private static final String DOCK_NEAR = "(?:рядом(?:\\s+с\\s+(?:ней|ним))?\\s+)?(?:причаль|причали|причаливай|пристань)"
            + "(?:\\s+(?:рядом(?:\\s+с\\s+(?:ней|ним))?|у\\s+(?:нее|него)))?";
    private static final Pattern ROW_RIVER_DOCK = Pattern.compile("(?sU)" + ROW_POLITE + RIVER_THEN
            + WHEN + RIVER_LANDMARK + "[\\s,.!?—]+" + DOCK_NEAR + ROW_END);
    private static final String ROW_STOP = "(?:остановись|стоп)";
    private static final String SEA_ARRIVAL = WHEN
            + "(?:доплывешь|доедешь|вы(?:плывешь|йдешь)|доберешься)\\s+(?:до|к|в|на)\\s+(?:мор[еяю]|океан[ау]?)";
    private static final Pattern ROW_RIVER_SEA = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:" + RIVER_THEN + "(?:" + ROW_STOP + "[\\s,]+" + SEA_ARRIVAL
            + "|" + SEA_ARRIVAL + "[\\s,.!?—]+(?:тогда\\s+)?" + ROW_STOP + ")"
            + "|(?:" + ROW_MOVE + ")\\s+(?:" + ROW_SEA + ")[\\s,.!?—]+(?:и\\s+)?(?:там\\s+)?" + ROW_STOP + ")" + ROW_END);
    private static final Pattern ROW_RESUME = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:продолжай|продолжи|продолжаем|возобнови)(?:\\s+(?:плыть|грести|путь))?" + ROW_END);
    private static final Pattern ROW_SIGHT = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:(?:" + ROW_MOVE + ")\\s+)?(?:(?:вон|вот)\\s+туда|(?:туда,?\\s+)?куда\\s+я\\s+смотрю)" + ROW_END);
    private static final Pattern ROW_SWAP = Pattern.compile("(?sU)" + ROW_POLITE + "(?:поменяемся|меняемся)\\s+местами" + ROW_END);
    private static final String SETBACK = "(?:в\\s+|на\\s+(?:отступе|расстоянии)\\s+|с\\s+отступом\\s+)"
            + "(\\d{1,3}|\\p{L}+(?:\\s+\\p{L}+)?)\\s+блок(?:ах|ов|а)?";
    private static final Pattern ROW_SETBACK = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:" + ROW_MOVE + "|держись|держи\\s+курс)\\s+" + SETBACK + "(?:\\s+от\\s+берега)?" + ROW_END);
    private static final Pattern ROW_KEEP_SEA = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:(?:" + ROW_MOVE + ")\\s+в\\s*доль\\s+берега[\\s,.]+(?:и\\s+)?)?"
            + "(?:в\\s+рек[уи]\\s+не\\s+(?:заплывай|заходи|сворачивай)"
            + "|не\\s+(?:заплывай|заходи|сворачивай)\\s+в\\s+рек[уи])" + ROW_END);
    private static final Pattern ROW_COAST = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:(?:я\\s+)?не\\s+просил(?:а)?\\s+причаливать[\\s,.!?]+)?"
            + "(?:(?:(сам)\\s+)?(?:" + ROW_MOVE + "|можешь\\s+(?:просто\\s+)?(?:плыть|грести))"
            + "(?:\\s+(сам))?(?:\\s+" + ROW_VESSEL + ")?\\s+)?в\\s*доль\\s+бе?рега"
            + "(?:\\s+со\\s+мной)?(?:\\s+" + SETBACK + "(?:\\s+от\\s+берега)?)?"
            + "(?:[\\s,]+(?:бро|брат(?:ан)?))?" + ROW_UNTIL_STOP + ROW_END);
    private static final Pattern ROW_DOCK = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:причаль|причали|причаливай|пристань)(?:\\s+(?:к\\s+берегу|здесь|тут))?" + ROW_END);
    private static final Pattern ROW_ISLAND = Pattern.compile("(?sU)" + ROW_POLITE
            + "(?:оплыви|оплывем|обплыви|обплывем)\\s+(?:(сам)\\s+)?(?:(?:этот|тот)\\s+)?остров" + ROW_END);
    private static final String ROW_COAST_TARGET = "(?:(?:в\\s*доль|вокруг)\\s+бе?рега|(?:в\\s*доль|вокруг)\\s+(?:(?:этого|того)\\s+)?острова)";
    private static final String ROW_RIDE_TARGET = "(?:" + ROW_COAST_TARGET + "|на\\s+(?:другой|тот|противоположный)\\s+берег|через\\s+реку)";
    private static final String RIDE_SMALL_TALK = "все\\s+(?:норм(?:ально)?|хорошо)|слушай|брат(?:ан)?|бро|йоу|йо|эй|окей|ок|да";
    private static final String RIDE_RECREATION = "кататься|покататься|прокатиться";
    private static final Pattern ROW_PASSENGER = Pattern.compile("(?sU)(?:(?:" + RIDE_SMALL_TALK + ")[\\s,.!?—]+)*" + ROW_POLITE
            + "(?:видишь\\s+(?:(?:эту|этот)\\s+)?(?:лодку|плот)[\\s,.:!?]+)?"
            + "(?:(?:(?:погнали[\\s,]+)?(?:можешь\\s+)?(?:(?:провези|перевези|повези|отвези|вези)\\s+(?:меня|нас)"
            + "|(?:катай|прокати|прокатишь|покатай|покатаешь|прокатить|покатать)(?:\\s+(?:меня|нас))?)"
            + "|(?:погнали|пошли|поехали|поплыли|плывем|давай)(?:\\s+(?:" + RIDE_RECREATION + "))?|(?:катаемся|покатаемся|прокатимся|" + RIDE_RECREATION + "))\\s+"
            + "(?:" + ROW_VESSEL + "(?:\\s+(?:" + RIDE_RECREATION + "))?(?:\\s+(" + ROW_RIDE_TARGET + "))?"
            + "|(" + ROW_RIDE_TARGET + ")(?:\\s+" + ROW_VESSEL + ")?)"
            + "|можешь\\s+(?:меня|нас)\\s+(" + ROW_COAST_TARGET + ")\\s+(?:прокатить|покатать))"
            + "(?:[\\s,.!—]+(?:бро|брат(?:ан)?|поплыли|погнали|поехали))*" + ROW_END);

    private CompanionHeadingCommands() { }

    static String markedPlace(String normalized, String companionName, java.util.List<String> markers) {
        String rest = withoutName(normalized, companionName);
        var point = AIMED_MARKER.matcher(rest);
        if (point.matches()) return CompanionLocalCommands.placePoint(CompanionMarkerNames.nameIn(point.group(1)));
        var course = ROW_MARKER.matcher(rest);
        if (!course.matches()) return null;
        String raw = course.group(2).replaceFirst("[.!?]+$", "");
        // Strip the address before the name length check, but keep a marker literally called «порт Олег».
        String target = markers.stream().anyMatch(raw::equalsIgnoreCase) ? raw
                : withoutTrailingName(raw, companionName).replaceFirst("(?U)[\\s,]+пожалуйста$", "");
        String name = CompanionMarkerNames.clean(target);
        if (!CompanionMarkerNames.valid(name)) return null;
        var matches = CompanionMarkerNames.named(markers, name);
        if (matches.isEmpty()) {
            // The server may already know an explicit marker missing from the client snapshot.
            if (course.group(1) == null) return null;
            boolean quoted = target.matches("[«\"'„“][^«»\"'„“”]+[»\"'”“]");
            if (!quoted && (CompanionPlaceSpeech.hasSteps(name)
                    || name.matches("(?sU).*(?:[.!?;…]|\\s+(?:стоп|остановись|отмена|отмени)\\b).*"))) return null;
        } else {
            if (course.group(1) == null && POINTED.matcher(name).matches()
                    && matches.stream().noneMatch(marker -> CompanionMarkerNames.matches(marker.split(" ")[0], name.split(" ")[0]))) return null;
            // «К саду и огороду» can be one marker. «К саду и причаль» gives a second order after its name.
            if (matches.stream().noneMatch(marker -> CompanionLocalCommands.oneStep(CompanionMarkerNames.without(marker, name)))) return null;
        }
        return "companion work row_boat 1 ride:marker:" + name;
    }

    static boolean rowsToPlace(String said) {
        return ROW_MARKER.matcher(said).matches();
    }

    static String boardingAnswer(String text, String companionName) {
        String rest = withoutName(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'), companionName);
        if (ROW_READY.matcher(rest).matches()) return "companion work row_turn 1 ready";
        if (ROW_WAIT.matcher(rest).matches()) return "companion work row_turn 1 wait_passenger";
        return null;
    }

    static String aboardCourse(String text, String companionName) {
        String rest = withoutName(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'), companionName);
        var compass = ROW_COMPASS_REPLY.matcher(rest.replaceFirst("^(?:бля|блин|просто)[ ,]+", ""));
        if (compass.matches()) return "companion work row_boat 1 ride:" + heading(compass.group(1));
        return backward(rest, true);
    }

    static boolean resumesRowing(String text, String companionName) {
        return ROW_RESUME.matcher(withoutName(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'), companionName)).matches();
    }

    private static String setbackSuffix(String words) {
        if (words == null) return "";
        var amount = CompanionNumbers.parse(words.replace("двадцати", "двадцать").replace("десяти", "десять"));
        return amount.rest().isEmpty() ? ":" + amount.count() : null;
    }

    private static String backward(String rest, boolean aboard) {
        var matcher = ROW_BACK.matcher(rest);
        if (!matcher.matches() || !aboard && matcher.group(1) == null) return null;
        return "companion work row_boat 1 ride:" + (matcher.group(2) == null ? "back" : "short_back");
    }

    /** "companion work walk_heading <blocks, 0 until «стоп»> <heading[:target]>", or null. {@code normalized}: lower case, ё as е. */
    static String parse(String normalized, String companionName) {
        String rest = withoutTrailingName(withoutName(normalized, companionName), companionName);
        var passenger = ROW_PASSENGER.matcher(rest);
        if (passenger.matches()) {
            String target = passenger.group(1);
            if (target == null) target = passenger.group(2);
            if (target == null) target = passenger.group(3);
            String aim = target == null ? "board" : target.endsWith("берега") || target.endsWith("брега")
                    ? "coast" : target.endsWith("острова") ? "island" : "look";
            return "companion work row_boat 1 ride:" + aim;
        }
        if (ROW_PASSENGER_SEAT.matcher(rest).matches()) return "companion work row_boat 1 ride:passenger";
        if (ROW_BOARD.matcher(rest).matches()) return "companion work row_boat 1 ride:board";
        if (ROW_KEEP_SEA.matcher(rest).matches()) return "companion work row_boat 1 ride:coast_ocean";
        var coast = ROW_COAST.matcher(rest);
        if (coast.matches()) {
            String offset = setbackSuffix(coast.group(3));
            return offset == null ? null : "companion work row_boat 1 "
                    + (coast.group(1) != null || coast.group(2) != null ? "coast" : "ride:coast") + offset;
        }
        var setback = ROW_SETBACK.matcher(rest);
        if (setback.matches()) {
            String offset = setbackSuffix(setback.group(1));
            return offset == null ? null : "companion work row_boat 1 ride:coast" + offset;
        }
        var riverDock = ROW_RIVER_DOCK.matcher(rest);
        if (riverDock.matches())
            return "companion work row_boat 1 ride:" + ("деревню".equals(riverDock.group(1)) ? "river_village" : "river_portal");
        if (ROW_RIVER_SEA.matcher(rest).matches()) return "companion work row_boat 1 ride:sea";
        var channel = ROW_CHANNEL.matcher(rest);
        if (channel.matches()) {
            String aim = channel.group(5) != null ? "lake" : channel.group(4) != null ? "open_water"
                    : channel.group(2) != null || channel.group(3) != null ? "sea" : channel.group(1) != null ? "river" : "channel";
            return "companion work row_boat 1 ride:" + aim;
        }
        if (ROW_SIGHT.matcher(rest).matches()) return "companion work row_boat 1 ride:sight";
        if (ROW_SWAP.matcher(rest).matches()) return "companion work row_turn 1 swap";
        if (ROW_DOCK.matcher(rest).matches()) return "companion work row_turn 1 dock";
        var island = ROW_ISLAND.matcher(rest);
        if (island.matches()) return "companion work row_boat 1 " + (island.group(1) == null ? "ride:island" : "island");
        String back = backward(rest, false);
        if (back != null) return back;
        var course = ROW_COURSE.matcher(rest);
        if (course.matches()) {
            String relative = course.group(1);
            String aim = course.group(2) != null ? heading(course.group(2)) : relative == null ? "forward" : switch (relative) {
                case "назад", "обратно" -> "back";
                case "туда", "вон туда" -> "sight";
                case "прямо", "вперед" -> "straight";
                default -> "forward";
            };
            return "companion work row_boat 1 ride:" + aim;
        }
        var row = ROW.matcher(rest);
        if (row.matches()) {
            String aim = row.group(2) != null ? heading(row.group(2)) : row.group(4) != null ? rowSide(row.group(3), row.group(4)) : "look";
            return "companion work row_boat 1 " + (row.group("solo") == null ? "ride:" : "") + aim;
        }
        var turn = ROW_TURN.matcher(rest);
        if (turn.matches()) return "companion work row_turn 1 " + rowSide(turn.group(1), turn.group(2));
        var landmark = ROW_LANDMARK.matcher(rest);
        if (landmark.matches()) {
            if (landmark.group("solo") != null) return "companion work row_boat 1 landmark";
            return landmark.group(1) == null && landmark.group(3) == null ? "companion work row_turn 1 landmark"
                    : "companion work row_boat 1 ride:landmark";
        }
        var fortress = FORTRESS.matcher(rest);
        if (fortress.matches()) return "companion work walk_heading 0 " + (fortress.group("eye") != null || fortress.group("room") != null || fortress.group("end") != null ? "stronghold"
                : fortress.group("hell") != null || fortress.group("nether") != null ? "fortress" : "fortress_here");
        if (PORTAL.matcher(rest).matches()) return "companion work walk_heading 0 portal";
        var matcher = ORDER.matcher(rest);
        if (!matcher.matches()) return null;
        String heading = heading(matcher.group(2));
        String distance = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
        String target = matcher.group(4) == null ? "" : target(matcher.group(4));
        if (heading == null || target == null || matcher.group(1) != null && matcher.group(3) != null) return null;
        int blocks = distance == null ? 0 : Integer.parseInt(distance);
        if (distance != null && blocks == 0) return null; // Only an omitted distance means «until told to stop».
        return "companion work walk_heading " + blocks + " " + heading + (target.isEmpty() ? "" : ":" + target);
    }

    /** The way round, while the companion's question about the water lives; null otherwise, and the model hears the phrase. */
    public static String roundAnswer(String text, String companionName, dev.aicompanion.entity.CompanionEntity speaker) {
        if (speaker == null || !dev.aicompanion.entity.CompanionBoatSeats.asksAboutWater(speaker)) return null;
        String normalized = text.strip().toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        String rest = withoutTrailingName(withoutName(normalized, companionName), companionName);
        return ROUND.matcher(rest).matches() ? "companion work walk_heading 0 round" : null;
    }

    /**
     * «Плывём» while he walks round the water, a new «веди …» while he leads anywhere, and a boat ride then when a boat is about: it
     * takes that walk's place in the queue, not the turn after it. «Продолжай» takes the walk up again. {@code lineWaits}: something
     * besides the walk is in the queue, and replacing would sweep it away — the new order then joins the line.
     */
    public static boolean leavesTheRound(String command, dev.aicompanion.entity.CompanionEntity speaker, boolean lineWaits) {
        if (speaker == null) return false;
        if ("companion work row_boat 1 ride:forward".equals(command) && dev.aicompanion.entity.CompanionBoatSeats.onWayRound(speaker)) return true;
        // A ride to a pointed or marked place may be refused (nothing under the crosshair, no such mark): it waits its turn.
        return !lineWaits && (command.startsWith("companion work row_boat 1 ride:") && !command.matches(".* ride:(landmark|island|marker:).*")
                && dev.aicompanion.entity.CompanionSites.leadingByBoats(speaker)
                || command.startsWith("companion work walk_heading ") && dev.aicompanion.entity.CompanionSites.leading(speaker));
    }

    /** The same with nothing besides the walk in the queue. */
    public static boolean leavesTheRound(String command, dev.aicompanion.entity.CompanionEntity speaker) { return leavesTheRound(command, speaker, false); }

    private static String withoutTrailingName(String text, String companionName) {
        String name = companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').strip();
        if (name.isEmpty() || !text.contains(name)) return text;
        return text.replaceFirst("(?sU)[\\s,]+" + Pattern.quote(name) + "(?=[\\s.!]*$)", "");
    }

    private static String withoutName(String text, String companionName) {
        String rest = text.strip();
        String name = companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').strip();
        return !name.isEmpty() && rest.startsWith(name) ? rest.substring(name.length()).replaceFirst("(?sU)^[\\s\\p{Punct}—]+", "") : rest;
    }

    private static String heading(String word) {
        return switch (word.replaceAll("[\\s-]", "")) {
            case "север" -> "north";
            case "северовосток" -> "northeast";
            case "восток" -> "east";
            case "юговосток" -> "southeast";
            case "юг" -> "south";
            case "югозапад" -> "southwest";
            case "запад" -> "west";
            case "северозапад" -> "northwest";
            default -> null;
        };
    }

    private static String rowSide(String strength, String word) {
        String side = word.contains("лев") ? "left" : "right";
        return "сильно".equals(strength) ? "hard_" + side : side;
    }

    private static String target(String word) {
        // The whole noun matters: «морковь» starts like «море», «лестница» like «лес».
        return switch (word) {
            case "деревню", "деревни", "деревень", "деревушку", "деревеньку" -> "village";
            case "воду", "воды", "озеро", "озера", "реку", "реки", "море", "моря" -> "water";
            case "лес", "леса", "лесок", "деревья", "деревьев" -> "forest";
            case "джунгли", "джунглей" -> "jungle";
            case "животных", "животное", "животного" -> "animals";
            case "корову", "коровы", "коров", "коровок", "коровку" -> "cow";
            case "свинью", "свиньи", "свиней", "свинку", "свинок" -> "pig";
            case "овцу", "овцы", "овец", "овечку", "овечек" -> "sheep";
            case "курицу", "курицы", "куриц", "кур", "курочку", "курочек" -> "chicken";
            case "кролика", "кроликов" -> "rabbit";
            default -> null;
        };
    }
}
