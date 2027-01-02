package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionContainers;
import dev.aicompanion.entity.CompanionMarkerNames;
import net.minecraft.core.GlobalPos;

import java.util.List;

/**
 * The player's short orders that never wait for the model («стоп», «иди за мной», «стой», «иди ко мне», simple work requests).
 * No client classes, so the chat screen and the GameTests route a phrase the same way.
 */
public final class CompanionLocalCommands {
    private static final java.util.regex.Pattern GO_ON = java.util.regex.Pattern.compile("(?sU)(?<!\\bне\\s{1,3})\\b(?:(?:продолжай|продолжи|возобнови)\\s+(работу|заказ|цель|дело)"
            + "|(?:продолжай|продолжи)[\\s,]+(?:то[\\s,]+)?что\\s+(?:ты\\s+)?(?:там\\s+)?(?:делал|начал))\\b");
    /** «Дальше к дракону» with the dragon's goal begun is «продолжай цель» (game 30.12: the model called him to the player). The whole phrase only. */
    private static final java.util.regex.Pattern ONWARD_TO_DRAGON = java.util.regex.Pattern.compile("(?U)(?:(?:ну|давай)[\\s,]+)*"
            + "(?:(?:(?:идем|пошли|пойдем)[\\s,]+)?дальше|(?:продолжай|продолжаем|продолжим)\\s+(?:поход|путь))\\s+к\\s+дракону[\\s.!…]*");
    private static final java.util.regex.Pattern RESUME_PAIR = java.util.regex.Pattern.compile("(companion goal resume(?: long)?) (then|after) (companion .+)");
    /** A throw-out told beside «продолжай»: two orders, so the model's, or the first would be dropped in silence. «Не выбрасывай» is none. */
    private static final java.util.regex.Pattern THROW_TOO = java.util.regex.Pattern.compile(
            "(?U)(?<!\\bне\\s{1,3})\\b(?:выброси|выбрось|выкинь|выкидывай|выбрасывай|выбросить|выкинуть)");
    /** «Пока не скажу стоп», «что значит отмена?» and «я не говорил отмена» mention a stop without asking for one. */
    private static final java.util.regex.Pattern MENTIONED_STOP = java.util.regex.Pattern.compile(
            "(?U)\\b(?:(?:пока|покуда)\\s+(?:(?:я|тебе)\\s+)*не\\s+скажу(?:\\s+тебе)?|(?<condition>если|когда)\\s+(?:я\\s+)?(?:тебе\\s+)?(?:скажу|сказать)(?:\\s+тебе)?"
            + "|(?<question>что\\s+(?:значит|означает|такое|делает)|как\\s+работает)(?:\\s+(?:слово|команда|кнопка))?"
            + "|(?<!\\bэтого\\s)не\\s+(?:говорил|сказал|просил)[аи]?|не(?=\\s+отмени\\b))"
            + "[\\s:«\"'“„]+(?:стоп|стой|хватит|остановись|отмена|отмени)\\b"
            // More words asked about: «что значит стоп и отмена?». An unquoted «и отмени» is an order.
            + "(?:[»\"'“”]?(?:\\s+(?:и|или)\\s+|,\\s*(?=[^.!?]*\\?))(?:[«\"'“„](?:стоп|стой|хватит|остановись|отмена|отмени)|(?:стоп|стой|хватит|остановись|отмена))\\b)*");
    /** An order said beside «займись делом» («…, накопай угля»); «не копай» is no order, and «сделай что-нибудь» is the deed of his choice. */
    private static final java.util.regex.Pattern ANOTHER_ORDER = java.util.regex.Pattern.compile("(?U)(?<!\\bне\\s{1,3})\\b(?:(?:добудь|накопай|копай|выкопай|принеси"
            + "|сруби|наруби|руби|собери|построй|дострой|поставь|посади|скрафти|переплавь|приготовь|почини|убей|отнеси|сложи)\\b|сделай\\b(?!\\s+(?:что|чего))"
            + "|(?:иди|сходи|сбегай)\\s+(?:в|во|на|к|ко|за)\\b)");
    /**
     * With the guitar away the music is asked for only so: he is told to play, called to sit by the fire, or a tune or the guitar is named. A plain
     * «веселее» or «быстрее» beside anything but the order to play is praise or haste: «с тобой играть веселее», «в майнкрафт вдвоём веселее», «с музыкой веселее».
     */
    private static final java.util.regex.Pattern MUSIC_ASKED = java.util.regex.Pattern.compile("(?sU)"
            + "\\b(?:сыграй|сгырай|згырай|поиграй|играй|сбацай|забацай|слабай|сыграешь|поиграешь)(?:те)?\\b(?!\\s+(?:в|во|сам|сама|со\\s+мной|с\\s+нами)\\b)"
            + "|\\b(?:посидим|посиди|сядь|садись|присядь|присядем)\\b.{0,20}\\bу\\s+костр"
            + "|^(?!.*\\b(?:(?:весел|бодр|радостн|грустн|печальн|тосклив|быстр|медленн)ее|во\\s+что)\\b).*(?:\\bсыграть\\b|\\bпоиграть\\s+что\\b|\\bчто[- ]?(?:нибудь|то)\\s+поиграть\\b"
            + "|(?<!\\bпод\\s)\\b(?:песню|песенку|мелодию|музыку|гитару|гитаре)\\b"
            + "|\\b(?:включи|включай|вруби|поставь)\\b.*(?:майнкрафт|minecraft)|(?:майнкрафт|minecraft).*\\b(?:включи|включай|вруби|поставь)\\b)");
    private static final String NEAR_PLAYER = "near_player";
    /** "companion place ask <kind> <question>": the phrase reached the place grammar with a name to ask about, not to walk to. */
    public static final String PLACE_QUESTION = "companion place ask ";
    public static final String GUITAR_MOOD_HELP = "companion guitar_mood_help";
    /** Token positions of "companion work <type> <count> [item] [location [cell]]"; the item, the location and the cell are optional. */
    private static final int WORK_COUNT = 3;
    private static final int WORK_ITEM = 4;
    private static final int WORK_LOCATION = 5;
    private static final int WORK_CELL = 6;

    private static final java.util.regex.Pattern GOAL_CONDITION = java.util.regex.Pattern.compile("(?iU)\\b(?:когда|если|как\\s+только)\\b");
    private static final String ASIDE_END = "\\b(?=\\s*(?:$|[,;:.!?…]|(?:зови|продолжай|продолжи|возобнови|вернись|отложи|отмени)\\b))";
    // «Если можешь» softens a request. «Что ты делал, когда я тебя позвал» identifies the old job.
    private static final java.util.regex.Pattern GOAL_ASIDE = java.util.regex.Pattern.compile(
            "(?iU)\\bесли\\s+(?:(?:ты\\s+)?с?можешь|(?:тебе\\s+)?не\\s*(?:трудно|сложно))" + ASIDE_END
            + "|\\b(?:делал|начал)[\\s,]+когда\\s+(?:(?:я|ты|мы|меня|тебя|нас)\\s+){1,2}\\p{L}+л[аои]?(?:ся|сь)?\\b");
    // «Если что, я рядом» and «если хочешь» soften only going on: before a cancel or a deferral «если что» is the condition itself.
    private static final java.util.regex.Pattern RESUME_ASIDE = java.util.regex.Pattern.compile(
            "(?iU)\\bесли\\s+(?:что|(?:ты\\s+)?(?:с?можешь\\s+и\\s+)?хочешь(?:\\s+и\\s+с?можешь)?)" + ASIDE_END);

    /** A «стоп!» of its own beside a conditional order: «Стоп! Отмени цель, если что» stops now, whatever becomes of the rest. */
    private static final java.util.regex.Pattern PLAIN_STOP = java.util.regex.Pattern.compile(
            "(?iU)(?:^|[.!?…])\\s*(?:\\p{L}+\\s*,\\s*)?(?:стоп|стой|остановись|хватит)\\s*(?:[,.!?…]|$)");

    private CompanionLocalCommands() { }

    /** The local command for the phrase ("companion stop", "companion work gather_stone 8 resources"…), or null for the model. */
    public static String route(String text, String companionName) {
        return route(text, companionName, WorkContext.defaults());
    }

    /** The same with the lookups of the client's session; tests hand in their own context. */
    public static String route(String text, String companionName, WorkContext context) {
        // One snapshot of the client's copy: the marker names and the switch come from the same publication.
        CompanionMarkerView.Snapshot known = CompanionMarkerView.snapshot();
        // The names the player's own language gives the game's things: a client showing en_us must still know «тыкву».
        return route(text, companionName, CompanionClientNames.names(), known.names(), known.enabled(), context);
    }

    /**
     * The same for a game where he has the guitar out or not. A phrase that does not ask for the music in so many words («повеселее», «ещё одну») changes the
     * tune he plays; with the guitar away «копай бодрее» is a word of cheer for the model, and the work goes on.
     */
    public static String route(String text, String companionName, boolean guitarOut) {
        return route(text, companionName, guitarOut, WorkContext.defaults());
    }

    public static String route(String text, String companionName, boolean guitarOut, WorkContext context) {
        String command = route(text, companionName, context);
        return guitarOut || command == null || !command.startsWith("companion campfire")
                || MUSIC_ASKED.matcher(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е')).find() ? command : null;
    }

    /** The same, with the death places the chat screen was offered: a «где я умирал» answer and a route to one of them. */
    public static String route(String text, String companionName, List<GlobalPos> shownDeaths) {
        return route(text, companionName, shownDeaths, WorkContext.defaults());
    }

    public static String route(String text, String companionName, List<GlobalPos> shownDeaths, WorkContext context) {
        String death = deathCommand(text, companionName, shownDeaths);
        return death == null ? route(text, companionName, context) : death;
    }

    /** «Да, веди» after his offer to lead to a death place: the route, the refusal, or null when the phrase is about something else. */
    public static String deathGuideAnswer(String text, String companionName, GlobalPos offered) {
        return CompanionDeathCommands.answer(withoutAddress(text.toLowerCase(java.util.Locale.ROOT), companionName), offered);
    }

    static String deathCommand(String text, String companionName, List<GlobalPos> shownDeaths) {
        String normalized = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        String command = CompanionDeathCommands.route(withoutAddress(normalized, companionName), shownDeaths);
        if (command != null) CompanionPickUpCommands.forget();
        return command;
    }

    /**
     * The same, by the names the game shows for its items. The client's are the player's language; a GameTest, whose
     * server runs en_us, passes its own stand-in for the Russian names the player sees.
     */
    public static String route(String text, String companionName, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        return route(text, companionName, names, WorkContext.defaults());
    }

    public static String route(String text, String companionName, java.util.function.Function<net.minecraft.world.item.Item, String> names,
                               WorkContext context) {
        CompanionMarkerView.Snapshot known = CompanionMarkerView.snapshot();
        return route(text, companionName, names, known.names(), known.enabled(), context);
    }

    /** The same routing with the marker names the caller knows: the chat screen uses the client's copy, tests pass their own. */
    public static String route(String text, String companionName, java.util.List<String> markers, boolean markersEnabled) {
        return route(text, companionName, markers, markersEnabled, WorkContext.defaults());
    }

    public static String route(String text, String companionName, java.util.List<String> markers, boolean markersEnabled, WorkContext context) {
        return route(text, companionName, CompanionClientNames.names(), markers, markersEnabled, context);
    }

    /** Both: the game's item names and the marker names the caller knows. */
    public static String route(String text, String companionName, java.util.function.Function<net.minecraft.world.item.Item, String> names,
                               java.util.List<String> markers, boolean markersEnabled) {
        return route(text, companionName, names, markers, markersEnabled, WorkContext.defaults());
    }

    public static String route(String text, String companionName, java.util.function.Function<net.minecraft.world.item.Item, String> names,
                               java.util.List<String> markers, boolean markersEnabled, WorkContext context) {
        String command = CompanionWorkCommands.forMe(routeInner(text, companionName, names, markers, markersEnabled, context), text);
        // Goal changes can only run now. Neither the local command nor the model can schedule one for later.
        boolean resume = "companion goal resume".equals(command) || "companion goal resume long".equals(command);
        if (resume || "companion goal defer".equals(command) || "companion goal cancel".equals(command)) {
            String rest = GOAL_ASIDE.matcher(text).replaceAll(" ");
            if (resume) rest = RESUME_ASIDE.matcher(rest).replaceAll(" ");
            if (GOAL_CONDITION.matcher(rest).find()) command = PLAIN_STOP.matcher(text).find() ? "companion stop" : null;
        }
        // A question and an order go to the model together. A separate stop still takes effect immediately.
        if (command != null && !"companion stop".equals(command) && asksAboutStop(text)) command = null;
        // «Ещё» repeats only the pickup that was the last order; any other phrase ends that window.
        if (command == null || !command.startsWith("companion work pick_up ")) CompanionPickUpCommands.forget();
        return command;
    }

    private static boolean asksAboutStop(String text) {
        return MENTIONED_STOP.matcher(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е')).results()
                .anyMatch(mention -> mention.group("question") != null);
    }

    private static String routeInner(String text, String companionName, java.util.function.Function<net.minecraft.world.item.Item, String> names,
                                     java.util.List<String> markers, boolean markersEnabled, WorkContext context) {
        String normalized = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        if (CompanionCallPhrases.is(text, companionName)) return CompanionCallPhrases.COMMAND;
        // A second order must reach the planner with the deposit, even if another local command recognises its tail.
        if (CompanionContainerCommands.mentionsMarkedChest(normalized)) {
            String order = CompanionWorkCommands.plain(text, companionName);
            if (order.matches("(?sU)^(?:нет[\\s,]+)?(стоп|отмена|отмени|остановись)\\b.*")) return "companion stop";
            var deposit = CompanionContainerCommands.parse(order, markers);
            return deposit == null ? null : workCommand(deposit);
        }
        String death = CompanionDeathCommands.route(withoutAddress(normalized, companionName), List.of());
        if (death != null) return death;
        String terrain = dev.aicompanion.terrain.TerrainQuestions.command(normalized, companionName);
        if (terrain != null) return terrain;
        String dream = dev.aicompanion.dream.Dreams.question(withoutTrailingAddress(withoutAddress(normalized, companionName), companionName));
        if (dream != null) return dream;
        String memory = memoryCommand(normalized, companionName);
        if (memory != null) return memory;
        // «Что ты умеешь», «расскажи 10 умений»: the list of his real abilities is answered from the code, without the model.
        String abilities = abilitiesCommand(normalized, companionName);
        if (abilities != null) return abilities;
        // «Расскажи факт», «а ты знал?»: a fact of the knowledge base, without the model.
        if (CompanionFactCommands.route(text, companionName) != null) return CompanionFactCommands.COMMAND;
        // «Давай в снежки»: before the guitar's «поиграй» and the work grammar.
        String festive = CompanionNewYearCommands.route(text, companionName);
        if (festive != null) return festive;
        // «Куда идёшь?»: the walk is read from the server, without the model.
        if (whereGoing(normalized, companionName)) return "companion where_going";
        if (whereAreYou(normalized, companionName)) return "companion where_going here";
        String gesture = CompanionGestureCommands.route(text, companionName);
        if (gesture != null) return gesture;
        String road = CompanionRoadSpeech.parse(withoutTrailingAddress(withoutAddress(normalized, companionName), companionName));
        if (road != null) return road;
        if (dev.aicompanion.entity.CompanionBreathBet.asked(withoutTrailingAddress(withoutAddress(normalized, companionName), companionName)))
            return CompanionBreathBetClient.COMMAND;
        if (sleepCommand(normalized, companionName)) return "companion sleep";
        if (wakeCommand(normalized, companionName)) return "companion follow";
        if (roomEntryCommand(normalized, companionName)) return "companion enter_room";
        // «Сколько до рассвета?», «какая луна?»: the world's clock is read on the server, without the model.
        String clock = CompanionClockCommands.route(normalized, companionName, markersEnabled ? markers : List.of());
        if (clock != null) return clock;
        // «Заходим» alone, like «ты первый», needs a portal nearby. A named destination stands on its own.
        if (!normalized.contains("?")) {
            String entry = withoutTrailingAddress(withoutAddress(normalized, companionName), companionName);
            if (entry.matches("(?U)(?:давай[\\s,]+)?заходим\\s+(?:в|через)\\s+"
                    + "(?:портал(?:\\s+(?:в\\s+)?(?:края|край|энда?|незера?))?|край|энд|незер)[\\s.!]*"))
                return portalDestination(entry);
            if (entry.matches("(?U)(?:давай[\\s,]+)?(?:заходим|(?:ты\\s+)?(?:(?:зайди|заходи|войди|входи|иди|проходи|прыгай|прыгни)"
                    + "\\s+(?:туда\\s+)?первым|(?<=ты\\s)первы[йм]))(?:[\\s,]+пожалуйста)?[\\s.!]*")
                    && context.portalNear().getAsBoolean()) return "companion enter_portal";
        }
        String drink = CompanionDrinkCommands.route(normalized, companionName);
        if (drink != null) return drink;
        // «Поешь»: only the bare request; with more in it («поешь и иди домой») the model plans it, with its eat_food step.
        if (CompanionEatCommands.bare(normalized, companionName)) return "companion eat";
        String shield = shieldCommand(normalized, companionName, context);
        if (shield != null) return shield;
        // «Порядок и запас» on and off (CompanionAutonomy). Before «стоп»: «хватит, просто будь рядом» is not a stop of an order.
        if (normalized.contains("просто будь рядом") || normalized.contains("просто держись рядом") || normalized.matches("(?sU).*\\bне\\s+будь\\s+самостоятельн.*")
                || normalized.matches("(?sU).*(?<!\\bне\\s{1,3})\\b(хватит|перестань|прекрати|выключи|отключи)\\b.{0,12}самостоятельн.*")) return "companion autonomy off";
        if (!normalized.matches("(?sU).*\\bне\\s+(делай|займись|занимайся|продолжай|включи|включай|стань|найди)\\b.*")
                && (normalized.matches("(?sU).*\\b(будь|стань)\\s+самостоятельн.*") || normalized.matches("(?sU).*\\b(включи|включай)\\b.{0,12}самостоятельн.*")
                // Game 23.10: «делай что хочешь» went to the model, which sent him for a walk instead; «займись пока чем нибудь» went
                // there too, and the model sent him for stone. A word or two between («пока», «тут», «сам») is the same request.
                || normalized.matches("(?sU).*\\bделай\\b(\\s+\\p{L}+){0,2}?\\s+(что\\s+хочешь|что\\s+угодно|что-нибудь|что\\s+нибудь)\\b.*")
                || normalized.matches("(?sU).*\\bзаймись\\b(\\s+\\p{L}+){0,2}?\\s+(чем|своими\\s+делами|делом)\\b.*")
                || normalized.matches("(?sU).*\\bчем[- ]?(нибудь|то)\\s+займись\\b.*")
                || normalized.matches("(?sU).*\\b(продолжай\\s+)?занимайся\\b.{0,18}\\b(чем|своими\\s+делами)\\b.*")
                || normalized.matches("(?sU).*\\bпродолжай\\s+заниматься\\s+(чем|своими\\s+делами)\\b.*")
                || normalized.contains("займись делом") || normalized.contains("найди себе дело") || normalized.contains("занимайся сам"))) {
            // «Займись чем-нибудь, но сначала добудь камня» is a request with steps, «займись делом, накопай угля» an order: the model plans it.
            if (ANOTHER_ORDER.matcher(normalized).find()) return null;
            if (!normalized.matches("(?sU).*\\b(но|сначала|потом|затем)\\b.*")) return "companion autonomy on";
        }
        // The long goal is named before «стоп» and «отмени»: «отмени цель» ends the goal, while «отмени задачу» stays a stop of the work.
        if (normalized.matches("(?sU).*\\bотложи\\b(\\s+\\p{L}+){0,3}?\\s+цель\\b.*")) return "companion goal defer";
        if (normalized.matches("(?sU).*\\b(вернись|вернемся)\\s+к\\b(\\s+\\p{L}+){0,2}?\\s+цели\\b.*")) return "companion goal resume long";
        if (normalized.matches("(?sU).*\\bкак\\s+там\\b(\\s+\\p{L}+){0,2}?\\s+цель\\b.*")) return "companion goal status";
        // A cancel is terminal: only filler words may stand between the verb and the goal, and «не забудь про цель» is no cancel.
        // Keep «если» so «если я скажу стоп, иди ко мне» cannot become an immediate summons.
        String stopWords = MENTIONED_STOP.matcher(normalized).replaceAll("${condition} ");
        if (stopWords.matches("(?sU).*(?<!\\bне\\s{1,3})\\b(отмени|отмена|забудь)\\b[\\s,]*(?:(?:эту|ту|мою|нашу|долгую|большую|всю|про|пожалуйста)\\b[\\s,]*)*(?:цель|цели|дракона)\\b.*"))
            return "companion goal cancel";
        // «Пойдём в деревню», «где ближайшая деревня?», «в другую», «больше не идём».
        String building = CompanionBuildingCommands.parse(withoutTrailingAddress(withoutAddress(normalized, companionName), companionName),
                markersEnabled ? markers : List.of());
        if (building != null) return building;
        // Before «стоп»: «веди на север, пока не скажу стоп» is the walk, not a stop.
        String marked = CompanionHeadingCommands.markedPlace(normalized, companionName, markers);
        if (marked != null) return marked;
        String heading = CompanionHeadingCommands.parse(normalized, companionName);
        // «Веди к крепости» with a marker the player named so is about that marker (below), not the eye of ender's walk;
        // «брось око» is the eye's whatever the markers, and the Nether's fortress asked for by name is no «крепость у реки».
        if (heading != null && !(heading.matches(".* (?:stronghold|fortress.*)") && normalized.contains("крепост") && markersEnabled
                && markers.stream().anyMatch(marker -> CompanionPlaceSpeech.fortress(marker)
                && (!heading.endsWith(" fortress") || marker.toLowerCase(java.util.Locale.ROOT).matches("(?sU).*(?:адск|незер|\\bад[ау]?\\b).*"))))
                && !(heading.endsWith(" portal") && normalized.contains("портал") && markersEnabled && markers.stream().anyMatch(name -> name.toLowerCase(java.util.Locale.ROOT).contains("портал")))
                // «Веди к порталу» by a frame of the End is about that one; «выведи из незера» said outside it is no walk into a portal.
                && !(heading.endsWith(" portal") && (normalized.contains("портал") ? context.endFrameNear() : context.outsideNether()).getAsBoolean())) return heading;
        normalized = stopWords;
        if (normalized.matches("(?sU).*\\b(стоп|отмена|отмени|остановись)\\b.*")
                || normalized.contains("перестань рубить") || normalized.contains("прекрати рубить")
                || normalized.contains("хватит рубить") || normalized.contains("брось рубить")
                // «Положи топор» is «stop chopping»; with a place in the same clause («в сундук») it is the axe that is to be put there.
                || normalized.matches("(?sU).*\\bположи\\s+топор\\b(?!(?:[^,.!?;]|,\\s*пожалуйста,?)*\\b(?:в|во|на|к|ко|у|под|возле|рядом|сюда|туда|обратно|мне|нам)\\b).*")
                || normalized.contains("останови добычу")
                || normalized.contains("прекрати добычу") || normalized.contains("отмени задачу")
                || normalized.contains("перестань добывать") || normalized.contains("хватит копать") || normalized.contains("прекрати копать")
                || normalized.contains("перестань строить") || normalized.contains("хватит строить") || normalized.contains("прекрати строить")
                || normalized.contains("останови стройку") || normalized.contains("останови строительство")
                || normalized.contains("останови задачу")
                // The music by the fire (CompanionCampfire): «хватит играть» puts the guitar away like any stop.
                || normalized.matches("(?sU).*\\b(хватит|перестань|прекрати|кончай|заканчивай)\\s+(играть|бренчать|музыку)\\b.*") || normalized.contains("убери гитару")) {
            return "companion stop";
        }
        // What goes on is the word after the verb: «продолжай работу, а не цель» is about the work.
        var goOn = GO_ON.matcher(normalized);
        if (goOn.find()) return resumeOrder(goOn, normalized, companionName, names, markers, markersEnabled, context);
        // The goal is named, so neither the rest of a plan put aside nor a broken off walk is meant.
        if (onwardToDragon(text, companionName) && context.dragonGoal().getAsBoolean()) return "companion goal resume long";
        // His own smelt a «стой» left in the furnaces; a bare «забери из печи» stays the take from the nearest furnace.
        // The whole line is the order: «забери своё железо из сундука» is a chest's, the model's.
        var collect = java.util.regex.Pattern.compile("(?sU)\\s*(?:" + java.util.regex.Pattern.quote(companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'))
                + "[\\s,!]+)?(?:ну\\s+|давай\\s+)?(?:забери|захвати)\\s+(?:сво[еюи]\\s+(железо|золото|медь|слитки|плавку)|сво[ею]|плавку)(?:\\s+из\\s+печ\\p{L}*)?(?:[\\s,]+пожалуйста)?[\\s.!]*").matcher(normalized);
        if (collect.matches() && (collect.group(1) != null || normalized.contains("печ") || normalized.contains("плавку"))) return "companion collect" + switch (collect.group(1) == null ? "" : collect.group(1)) {
            case "железо" -> " minecraft:iron_ingot";
            case "золото" -> " minecraft:gold_ingot";
            case "медь" -> " minecraft:copper_ingot";
            default -> "";
        };
        // His own hints say «скажи «продолжай»»: the bare word, alone or after his name, resumes what waits; «продолжай рассказ» is not it.
        if (normalized.matches("(?sU)\\s*(?:" + java.util.regex.Pattern.quote(companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е')) + "[\\s,!]+)?(?:давай\\s+|ну\\s+)?(?:продолжай|продолжи|продолжаем)[\\s.!]*")) return "companion goal resume";
        // A work question is answered here only as the whole phrase: «что ты делаешь, когда я сплю?» and «как там кирки,
        // которые ты делал?» ask more than his work, and the model answers them.
        if (asksMoreThanHisWork(normalized, companionName)) return null;
        // «Что ты делаешь?» is this moment, asked of the server past the task queue like «куда идёшь?»: queued, it waited for the
        // very work it asks about (DONOW). «Как там кирки?» stays the pickaxe order's.
        if (normalized.matches("(?sU).*\\b(что ты (?:сейчас )?делаешь|чем ты (?:сейчас )?занят|как идет работа)\\b.*"))
            return "companion " + dev.aicompanion.entity.CompanionWhereGoing.ACTION + " " + dev.aicompanion.entity.CompanionWhereGoing.NOW;
        if (normalized.matches("(?sU).*\\b(как там (?:наши )?кирки|как идет заказ)\\b.*")) return "companion goal status";
        if (CompanionGoalCommands.pickaxesForTwo(normalized, companionName)) return "companion goal pickaxes";
        // Before the work phrases: «поставь костёр и сыграй» is the evening by the fire, not a block to place.
        String campfire = campfireCommand(normalized, companionName);
        if (campfire != null) return campfire;
        String haul = CompanionHaulCommands.route(text, companionName, CompanionHaulCommands.on());
        if (haul != null) return haul;
        String move = CompanionMoveCommands.route(text, companionName, markersEnabled ? markers : List.of(), CompanionMoveCommands.on());
        if (move != null) return move;
        // «Подбери» takes what lies on the ground here; «принеси» is the work orders below, where the thing may be far.
        // «Ещё» right after a pickup takes the rest of that same thing, not whatever the model guesses.
        PlannedAction more = CompanionPickUpCommands.more(text, companionName);
        if (more != null) {
            CompanionPickUpCommands.remember(more);
            return "companion work " + more.type() + " " + more.count() + " " + more.item();
        }
        PlannedAction picked = CompanionPickUpCommands.parse(text, companionName, names);
        if (picked != null) {
            CompanionPickUpCommands.remember(picked);
            return "companion work " + picked.type() + " " + picked.count() + " " + picked.item();
        }
        String smeltAll = CompanionWorkCommands.smeltAll(text, companionName);
        if (smeltAll != null) return smeltAll;
        String mineAll = CompanionWorkCommands.mineAll(text, companionName);
        if (mineAll != null) return mineAll;
        PlannedAction workAction = CompanionWorkCommands.parse(text, companionName, context);
        if (workAction != null) return workCommand(workAction);
        String water = CompanionWorkCommands.water(text, companionName);
        if (water != null) return water;
        String obsidian = CompanionWorkCommands.obsidian(text, companionName);
        if (obsidian != null) return obsidian;
        // Before the equipment: «сними чары с меча» is the grindstone, not «сними меч».
        String grind = CompanionWorkCommands.grind(text, companionName);
        if (grind != null) return grind;
        String smith = CompanionSmithOrder.route(text, companionName);
        if (smith != null) return smith;
        String brew = CompanionBrewCommands.on() ? CompanionBrewCommands.route(text, companionName) : null;
        if (brew != null) return brew;
        String compost = CompanionWorkCommands.compost(text, companionName);
        if (compost != null) return compost;
        if (CompanionWorkCommands.breakTarget(text, companionName)) return CompanionBlockOrder.COMMAND;
        // «Все такие блоки добудь что видишь», «все заборы сломай»: every block of the kind in his search box, a count the
        // server resolves against the world — before the single order, which would read «все заборы» as one thing named.
        String all = CompanionWorkCommands.allItems(text, companionName, names);
        if (all != null) return all;
        // «Сломай печку и отдай мне»: a single block by its exact name, before the item order that would read it as an obtain.
        String broken = CompanionWorkCommands.breakBlock(text, companionName, names);
        if (broken != null) return broken;
        // «Создай ведро», «скрафти 3 факела»: after every other «сделай» of the grammars above.
        String made = CompanionCraftOrder.route(text, companionName, names);
        if (made != null) return made;
        // «Выброси порох», «выкинь лишнее»: the whole phrase, or nothing.
        String thrown = CompanionThrowOrder.route(text, companionName, names);
        if (thrown != null) return thrown;
        // «Дай кирку», «кинь 4 бревна»: a hand-over of what he carries.
        String gift = CompanionGiveOrder.route(text, companionName, names);
        if (gift != null) return gift;
        // «Это тебе», «оставь себе» about a tool just thrown to him (CompanionToolGift). The whole phrase only, and only with such a tool.
        if (KEEP_GIFT.matcher(CompanionWorkCommands.plain(text, companionName)).matches() && context.giftOpen().getAsBoolean())
            return KEEP_GIFT_COMMAND;
        // «Добудь тыкву», «сорви блок тыквы», «принеси 2 тыквы», «сломай вишнёвый забор»: any thing the game's own registry names, by the same obtain
        // path the ore and obsidian take. After the orders above, so «добудь обсидиан» keeps its ten and «принеси воды» its
        // hand-over; before the places, so «принеси мне тыкву» is no walk to a marker.
        String item = CompanionWorkCommands.itemOrder(text, companionName, names);
        if (item != null) return item;
        // «Запомни это место, это дом» names a marker: after the work grammar, so «запомни это место как дом» stays the
        // home it always was.
        CompanionPlaceSpeech.Result remembered = CompanionPlaceSpeech.remember(text, companionName, markersEnabled);
        if (remembered.kind() == CompanionPlaceSpeech.Kind.REMEMBER) return "companion place remember " + remembered.name();
        // A named place he remembers: «иди к колодцу», «проведи меня до железного рудника», «отведи меня к даче»,
        // «охраняй дачу», «отнеси ресы в дом». What is left after the name decides: a name that itself holds «и»
        // («сад и огород», «дом и баня») leaves nothing, so it stays one local step; «иди к даче, потом домой» leaves
        // «потом домой», and the model plans both legs, which one local walk would lose.
        CompanionPlaceSpeech.Result place = CompanionPlaceSpeech.parse(text, companionName, markers, markersEnabled);
        // «Отгони мобов от дачи», «охраняй дом, пока меня нет», «хватит охранять», and «охраняешь дачу?», which is no order.
        String post = CompanionPostSpeech.route(text, companionName, markers, markersEnabled);
        if (post != null) return post.isEmpty() ? null : post;
        // «Проводишь до дома?»: a marker the words name otherwise stays the walk to it, as before.
        if (CompanionPlaceSpeech.leadsHome(text, companionName)
                && (place.kind() == CompanionPlaceSpeech.Kind.NONE || "дом".equalsIgnoreCase(place.name()))) return "companion place lead дом";
        // A ride for the player or a side of the world the heading did not take: the model's, and not «стой» below.
        if (place.kind() == CompanionPlaceSpeech.Kind.MODEL) return null;
        // «Отнеси вещи в сундук» is «сложи вещи в сундук»: read once more in the words the rules above know.
        if (place.kind() == CompanionPlaceSpeech.Kind.REWORDED) return routeInner(place.name(), companionName, names, markers, markersEnabled, context);
        // «Забудь дачу», «удали метку дачу», «забудь всё»: the list is the player's, and the word takes markers off it.
        // The chat answers it from the store, so no step is checked here and no plan is made.
        if (place.kind() == CompanionPlaceSpeech.Kind.FORGET || place.kind() == CompanionPlaceSpeech.Kind.FORGET_ALL)
            return "companion place forget" + (place.name().isEmpty() ? "" : " " + place.name());
        if (place.kind() == CompanionPlaceSpeech.Kind.GO || place.kind() == CompanionPlaceSpeech.Kind.GUARD
                || place.kind() == CompanionPlaceSpeech.Kind.CARRY) {
            if (!oneStep(place.leftover())) return null;
            String verb = place.kind() == CompanionPlaceSpeech.Kind.GO ? CompanionPlaceSpeech.leads(text) ? "lead" : "go"
                    : place.kind() == CompanionPlaceSpeech.Kind.GUARD ? "guard" : "carry";
            return "companion place " + verb + " " + place.name();
        }
        // An unknown or ambiguous name is asked about here, in this order: an order read above («вернись к цели», «веди на
        // восток 70 блоков», «отвези меня на другой берег») runs and is never turned into a marker question (task 93).
        if (place.question() != null)
            return PLACE_QUESTION + place.kind().name().toLowerCase(java.util.Locale.ROOT) + " " + place.question();
        // Only when the place parse had nothing to say: a request with steps stays the model's, and a digit is no reason to
        // leave the places.
        // …and a condition («когда закончишь», «если сможешь») waits for something: the order would run now and the
        // condition be lost, so the model plans both.
        if (normalized.contains(" и ") || normalized.contains("потом") || normalized.contains("затем")
                || normalized.matches("(?sU).*\\b(когда|если)\\b.*")) return null;
        // Before «стой»: «зайди в портал, жди там» is an order to go in.
        String told = withoutTrailingAddress(withoutAddress(normalized, companionName), companionName);
        if (told.matches("(?sU).*(?<!\\bне\\s{1,3})\\b" + GO_IN + "(\\s+первым)?\\s+(в|через)\\s+((\\p{L}+\\s+)?(портал|незер)\\b.*"
                + "|(край|энд)(\\s+первым)?(?=\\s*(?:$|[,.!?;])|\\s+пожалуйста\\b).*)"))
            return portalOrder(told);
        // «Не стой столбом» is no order; in «стой, не иди туда» only the negated verb is cut out, the rest is read below.
        normalized = normalized.replaceAll("(?U)\\bне\\s+(стой|останься|жди|защищай|защити|прикрывай|помогай|(?:пре)?следуй(?:те)?|иди|пойдем|пошли|приди|подойди|вернись|появись|телепортируйся)\\b", " ");
        if (normalized.matches("(?sU).*\\b(стой|останься|жди)\\b.*")
                || normalized.contains("стой здесь") || normalized.contains("жди тут")) {
            return "companion stay";
        }
        if (normalized.contains("защищай меня") || normalized.contains("защити меня")
                || normalized.contains("прикрывай меня") || normalized.contains("помогай в бою")) {
            return "companion guard";
        }
        if (normalized.contains("прекрати защищать") || normalized.contains("хватит защищать")
                || normalized.contains("перестань атаковать")) {
            return "companion unguard";
        }
        if (normalized.matches("(?sU).*\\b(?:по|про)?следуй(?:те)?\\b.*") || normalized.contains("иди за мной")
                || normalized.contains("пойдем со мной") || normalized.contains("пошли со мной") || wholeCall(normalized, told, "(?:пошли|пойдем|идем)\\s+за\\s+мной")) {
            return "companion follow";
        }
        if (normalized.contains("приди ко мне") || normalized.contains("телепортируйся ко мне")
                || normalized.contains("появись рядом") || normalized.contains("иди ко мне")
                || normalized.contains("подойди ко мне") || normalized.contains("вернись ко мне") || wholeCall(normalized, told, "ко\\s+мне")) {
            return "companion summon";
        }
        if (normalized.contains("погуляй") || normalized.contains("прогуляйся")) return "companion roam";
        if (normalized.matches("(?s).*\\d.*")) return null;
        return CompanionEquipmentCommands.parse(normalized, companionName);
    }

    /** «Ко мне», «пошли за мной»: the whole message only, as «пошли за мной волка» and «ко мне идет крипер» say something else. */
    private static boolean wholeCall(String message, String told, String words) {
        // A «?» after his name goes with the name, so the question is looked for in the whole message.
        return !message.contains("?") && told.matches("(?U)(?:(?:ну|а|давай)[\\s,]+)*" + words + "(?:[\\s,]+пожалуйста)?[\\s.!]*");
    }

    private static String portalDestination(String told) {
        return "companion enter_portal" + (told.matches("(?sU).*\\bнезера?\\b.*") ? " nether" : told.matches("(?sU).*\\b(края|край|энда?)\\b.*") ? " end" : "");
    }

    private static final String GO_IN = "(зайди|заходи|войди|входи|шагни|прыгни|прыгай|пройди|проходи|иди)";
    /** One part of a message that only sends him into a portal, or only asks him to wait there. */
    private static final String PORTAL_PART = "(?:(?:(?:давай|ну|теперь|ладно)\\s+)?(?:пожалуйста\\s+)?(?:ты\\s+)?" + GO_IN + "(?:\\s+туда)?(?:\\s+первым)?\\s+(?:в|через)\\s+"
            + "(?:(?:\\p{L}+\\s+)?(?:портал|незер\\p{L}*)(?:\\s+(?:в\\s+)?(?:края|край|энда?|незера?))?|край|энд)(?:\\s+первым)?(?:\\s+пожалуйста)?"
            + "|(?:и\\s+)?(?:жди|подожди)(?:\\s+меня)?(?:\\s+там)?|давай|ну|ладно|пожалуйста)";

    /**
     * A message with a way into a portal in it. The End is taken only when that is the whole of the message: there is no way back from it, so a
     * second thing to do, another's name, a retelling or a question goes to the model (null). The Nether's portal is entered as before, a question apart.
     */
    private static String portalOrder(String told) {
        if (told.contains("?")) return null;
        boolean whole = java.util.Arrays.stream(told.split("[,.!;—]+")).map(String::strip).allMatch(part -> part.isEmpty() || part.matches("(?U)" + PORTAL_PART));
        // Which one, when it is said: the way into the End is not taken for the Nether's, nor the other way round.
        if (whole) return portalDestination(told);
        return told.matches("(?sU).*(\\b(в|через)\\s+(край|энд)\\b|\\bпортал\\s+(в\\s+)?(края|край|энда?)\\b).*") ? null : "companion enter_portal nether";
    }

    /**
     * «Куда идёшь?», «куда пошёл», «ты куда», «куда собрался», «куда бежишь», «куда идёшь, Олег?», after his name or not: only the whole message counts,
     * so «куда идёшь, давай быстрее» and «скажи куда идёшь и потом копай» stay with the model.
     */
    private static boolean whereGoing(String normalized, String companionName) {
        return withoutTrailingAddress(withoutAddress(normalized, companionName), companionName).matches("(?sU)(?:куда\\s+(?:(?:это|ты|сейчас|же)\\s+){0,2}(?:идешь|пошел|направляешься|собрался|бежишь)"
                + "|куда\\s+ты|ты\\s+куда(?:\\s+(?:это|же|пошел|идешь))?)\\W*");
    }

    /** «Где ты?», «ты где?»: only the whole message, «где ты видел железо» is the model's. */
    private static boolean whereAreYou(String normalized, String companionName) {
        return withoutTrailingAddress(withoutAddress(normalized, companionName), companionName)
                .matches("(?sU)(?:где\\s+(?:же\\s+)?ты|ты\\s+(?:сейчас\\s+)?где)(?:\\s+(?:сейчас|есть|там))?\\W*");
    }

    /**
     * «Прикрой меня», «прикрой щитом», «закрой меня щитом»: the guard with the shield (CompanionBodyguard), and the words that end it.
     * The whole phrase only: «прикрой дверь», «не прикрывай», a question or a longer request («прикрой, пока я копаю») are not it.
     */
    private static String shieldCommand(String text, String companionName, WorkContext context) {
        String rest = withoutTrailingAddress(withoutAddress(text, companionName), companionName);
        String lead = "(?:(?:ну|а|давай|пожалуйста)[\\s,]+)*", tail = "(?:[\\s,]+пожалуйста)?[\\s.!]*";
        String from = "(?:\\s+от\\s+(?:него|них|стрел|скелет\\p{L}*|лучник\\p{L}*))?";
        String cover = "(?:прикрой|прикрывай)\\s+(?:меня(?:\\s+щитом)?|щитом(?:\\s+меня)?)";
        String close = "(?:закрой|закрывай|защити|защищай)\\s+(?:меня\\s+щитом|щитом\\s+меня)";
        if (rest.matches("(?U)" + lead + "(?:" + cover + "|" + close + ")" + from + tail)) return "companion guard shield";
        if (rest.matches("(?U)" + lead + "(?:хватит|перестань|прекрати|можешь\\s+не)\\s+(?:меня\\s+)?(?:прикрывать|прикрывай)(?:\\s+меня)?" + tail)
                || rest.matches("(?U)" + lead + "хватит" + tail) && context.guardingNear().getAsBoolean()) return "companion unguard";
        if (rest.matches("(?U)" + lead + "за\\s+мной" + tail)) return "companion follow";
        return null;
    }

    private static boolean roomEntryCommand(String text, String companionName) {
        String rest = withoutTrailingAddress(withoutAddress(text, companionName), companionName);
        String place = "(?:сюда|ко\\s+мне|внутрь(?:\\s+(?:дома|комнаты|здания|помещения))?"
                + "|(?:в|во)\\s+(?:(?:этот|эту|это)\\s+)?(?:дом|домик|комнату|здание|помещение))";
        return rest.matches("(?U)(?:(?:зайди|заходи|войди|входи)(?:\\s+" + place + ")?"
                + "|(?:ты\\s+)?(?:можешь|сможешь)\\s+(?:зайти|войти)\\s+" + place
                + "|" + place + "\\s+(?:ты\\s+)?(?:можешь|сможешь)\\s+(?:зайти|войти))"
                + "(?:[\\s,]+(?:и\\s+)?(?:закрой|закрывай)\\s+(?:за\\s+собой\\s+)?дверь(?:\\s+за\\s+собой)?)?"
                + "(?:[\\s,]+пожалуйста)?[\\s.!?]*");
    }

    private static boolean sleepCommand(String text, String companionName) {
        String name = java.util.regex.Pattern.quote(companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'));
        return text.matches("(?U)\\s*(?:" + name + "[\\s,]+)?(?:пожалуйста[\\s,]+)?"
                + "(?:иди(?:\\s+ложись)?|ложись|отправляйся|пора|давай)\\s+(?:уже\\s+)?(?:спать|в\\s+кровать)"
                + "(?:[\\s,]+пожалуйста)?[\\s.!]*");
    }

    /** Game 30.12: «вставай» went to the model, which said «уже поднимаюсь» and left him asleep. Up and to the player, as «иди ко мне». */
    private static boolean wakeCommand(String text, String companionName) {
        return withoutTrailingAddress(withoutAddress(text, companionName), companionName).matches("(?U)\\s*(?:(?:давай|ну|так|все|эй)[\\s,]+)*"
                + "(?:вставай|проснись|просыпайся|подъем|хватит\\s+(?:спать|дрыхнуть|валяться))(?:[\\s,]+(?:давай|уже|пожалуйста|соня|утро|пора))*[\\s.!]*");
    }

    /** The words «дальше к дракону» and their like, whole; whether there is such a goal is not asked here. */
    static boolean onwardToDragon(String text, String companionName) {
        String normalized = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        // A «?» after his name would go with the name, so the question is looked for in the whole message.
        return !normalized.contains("?") && ONWARD_TO_DRAGON.matcher(withoutTrailingAddress(withoutAddress(normalized, companionName), companionName)).matches();
    }

    /** A resume is local. Only a separate order can add a step: «копай дальше» describes the same job. */
    private static String resumeOrder(java.util.regex.Matcher resume, String phrase, String name,
                                      java.util.function.Function<net.minecraft.world.item.Item, String> names,
                                      List<String> markers, boolean enabled, WorkContext context) {
        if (THROW_TOO.matcher(phrase).find()) return null;
        String command = "companion goal resume" + ("цель".equals(resume.group(1)) ? " long" : "");
        String before = withoutAddress(phrase.substring(0, resume.start()), name);
        String after = phrase.substring(resume.end()).strip();
        boolean first = before.isEmpty() || before.matches("сначала|давай|пожалуйста,?");
        String other = first ? after.replaceFirst("(?U)^[\\s,.:;!]*(?:(?:и|а)\\s+)?(?:(?:затем|потом|теперь)\\s+)?", "")
                : before.replaceFirst("(?U)^сначала\\s+", "").replaceFirst("(?U)[\\s,.:;!]+(?:(?:и|а)\\s+)?(?:затем|потом|теперь|и|а)?$", "");
        if (other.isBlank() || other.startsWith("не ") || other.matches("(?U).+\\s+дальше[.!]*"
                + "|(?:сделай|закончи)\\s+(?:уже\\s+)?эт(?:и|у|от|о)\\s+.*")) return command;
        if (GO_ON.matcher(other).find()) return null;
        if (phrase.matches("(?sU).*\\b(?:когда|если|как\\s+только)\\b.*"))
            return ANOTHER_ORDER.matcher(phrase).find() || phrase.matches("(?sU).*\\b(?:дай|подбери|иди)\\b.*") ? null : command;
        // Reuse the normal parser for the independent order, including its hand-over and localised item names.
        String step = CompanionWorkCommands.forMe(routeInner(other, name, names, markers, enabled, context), other);
        if (step == null && other.startsWith("принеси ")) {
            // «Принеси камень»: only use a gather that also knows how to hand the result over.
            String dig = other.replaceFirst("^принеси\\s+(?:мне\\s+)?", "добудь мне ");
            String gift = CompanionWorkCommands.forMe(routeInner(dig, name, names, markers, enabled, context), dig);
            if (gift != null && gift.endsWith(" give")) step = gift;
        }
        // A zero-quantity addendum must never turn into the default stack, even via the model's pickup fallback.
        if (step != null && step.startsWith("companion work pick_up ") && other.matches("(?sU).*\\b(?:0+|ноль|нуль)\\b.*")) return command;
        if (step != null && (step.startsWith("companion work ") || step.startsWith("companion place go ") || step.startsWith("companion place lead ")))
            return command + (first ? " then " : " after ") + step;
        return ANOTHER_ORDER.matcher(other).find() ? null : command;
    }

    private static PlannedAction beside(String which) { return new PlannedAction("goal_resume", 0, 1, which, PlannedAction.BESIDE); }

    /**
     * «Продолжай работу и добудь 20 угля»: a phrase with a resume that went to the model whole. The model has no such step, and its
     * new order alone would drop what is put aside, so the resume is added to its plan. Null when the phrase asks for none.
     */
    static PlannedAction resumeBeside(String text) {
        String phrase = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        var resume = GO_ON.matcher(phrase);
        if (!resume.find()) return null;
        // A quoted command or a future condition is not a request to start the parked work now.
        if (phrase.substring(0, resume.start()).matches("(?sU).*(?:\\b(?:если|когда|как\\s+только)\\b.*|[«„“\"']\\s*)")
                || phrase.substring(resume.end()).matches("(?sU)^[\\s,]*(?:если|когда|как\\s+только)\\b.*")) return null;
        return beside("цель".equals(resume.group(1)) ? "long" : "");
    }

    /** «Добудь угля, потом продолжай работу»: the other order is named before the resume. */
    static boolean resumeSaidLast(String text) {
        String phrase = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        var resume = GO_ON.matcher(phrase);
        return resume.find() && ANOTHER_ORDER.matcher(phrase.substring(0, resume.start())).find();
    }

    /** A building's name out of the command line: its words joined there are apart again, and the word that stands for «no item» is no name (the plank house). */
    private static String buildingName(String word) { return "resources".equals(word) ? "" : word.replace('_', ' '); }

    private static String workCommand(PlannedAction workAction) {
        return "companion work " + workAction.type() + " " + workAction.count() + " "
                // The command is a line of words: a building's name of several («деревенский дом») goes as one, joined.
                + (workAction.item().isEmpty() ? "resources" : "build_house".equals(workAction.type()) ? workAction.item().replace(' ', '_') : workAction.item())
                + (NEAR_PLAYER.equals(workAction.location()) ? "" : " " + workAction.location())
                // A cell is named only for a furnace or a brewing stand, so a location always stands before it.
                + ("auto".equals(workAction.slot()) || NEAR_PLAYER.equals(workAction.location()) ? "" : " " + workAction.slot());
    }

    /** Words that only soften the order: «и всё», «пожалуйста» after the place ask no second step of him, and «и обратно» is the same one place walked to and back. */
    private static final java.util.Set<String> SOFTENERS = java.util.Set.of("и", "все", "всё", "пожалуйста", "пожалуста",
            "пожалуй", "спасибо", "ладно", "хорошо", "ок", "ok", "давай", "ну", "плиз", "обратно");

    /**
     * True when the words left after the place name are no second step: nothing, or only the words that soften the
     * order. Anything else — «потом домой», «и домой», «возьми кирку» — is a plan with steps, and the model makes it.
     */
    static boolean oneStep(String leftover) {
        for (String word : CompanionMarkerNames.tokens(leftover)) if (!SOFTENERS.contains(word)) return false;
        return true;
    }

    // A chest marker takes the rest of the command, even when its last word is "give".
    private static boolean markedStore(String command) {
        return command.startsWith("companion work store_items ") && command.contains(" " + CompanionContainers.MARKER);
    }

    /** Handled by the chat itself, like the answers to his questions: no plan and no order. */
    static final String KEEP_GIFT_COMMAND = "companion keep_gift";
    private static final java.util.regex.Pattern KEEP_GIFT = java.util.regex.Pattern.compile("(?U)(?:(?:на|держи|бери|вот)[, ]+)?это (?:тебе(?: подарок)?|подарок)(?:[, ]+держи)?"
            + "|(?:(?:на|держи|бери|это тебе)[, ]+)?оставь(?: (?:это|ее|его|их))? себе(?: (?:это|ее|его|их))?");

    /** The plan step a local command runs. */
    public static PlannedAction action(String command) {
        String namedBoat = "companion work row_boat 1 ";
        if (command.startsWith(namedBoat + "ride:marker:")) return new PlannedAction("row_boat", 0, 1, command.substring(namedBoat.length()));
        if (command.startsWith("companion place ")) return placeAction(command);
        String[] parts = command.split(" ", markedStore(command) ? WORK_LOCATION + 1 : 0);
        return switch (parts[1]) {
            case "goal" -> new PlannedAction("goal_" + parts[2], 0, 1, parts.length > 3 ? parts[3] : "");
            case "equip" -> new PlannedAction("equip_item", 0, 1, parts[2], parts[3]);
            case "unequip" -> new PlannedAction("unequip_item", 0, 1, "", parts[2]);
            case "stay" -> new PlannedAction("wait", 1, 1);
            case "collect" -> new PlannedAction("collect_smelt", 0, 1, parts.length > 2 ? parts[2] : "");
            case "guard" -> new PlannedAction("protect", 0, 1, parts.length > 2 ? parts[2] : "");
            case "unguard" -> new PlannedAction("stop_protect", 0, 1);
            case "summon" -> new PlannedAction("come", 0, 1);
            case "roam" -> new PlannedAction("wander", 0, 1);
            case "eat" -> new PlannedAction("eat_food", 0, 1);
            case "drink" -> new PlannedAction("drink_potion", 0, 1, parts[2]);
            case "enter_portal" -> new PlannedAction("enter_portal", 0, 1, parts.length > 2 ? parts[2] : "");
            case "campfire" -> new PlannedAction("campfire_song", 0, 1, parts.length > 2 ? parts[2] : "");
            case "autonomy" -> new PlannedAction("autonomy", 0, 1, parts[2]);
            case "work" -> {
                String item = parts.length > WORK_ITEM ? parts[WORK_ITEM] : "";
                if ("build_house".equals(parts[2])) item = buildingName(item);
                yield new PlannedAction(parts[2], 0, Integer.parseInt(parts[WORK_COUNT]), item,
                        parts.length > WORK_CELL ? parts[WORK_CELL] : "auto",
                        parts.length > WORK_LOCATION ? parts[WORK_LOCATION] : NEAR_PLAYER);
            }
            default -> new PlannedAction(parts[1], 0, 1);
        };
    }

    private static java.util.List<PlannedAction> eachItem(PlannedAction step) {
        return java.util.Arrays.stream(step.item().split(",")).map(item -> new PlannedAction(step.type(), 0, step.count(), item)).toList();
    }

    /** The plan a local command runs: its step, and for «принеси воды» the hand-over of what it got after it. */
    public static java.util.List<PlannedAction> actions(String command) {
        var pair = RESUME_PAIR.matcher(command);
        if (pair.matches()) {
            PlannedAction resume = beside(action(pair.group(1)).item());
            var steps = new java.util.ArrayList<>(actions(pair.group(3)));
            if (pair.group(2).equals("then")) steps.addFirst(resume);
            else steps.add(resume);
            return List.copyOf(steps);
        }
        // The yes to his proposal to leave (CompanionDangerAnswer): the guard ends and he follows, even if he was standing.
        if ("companion flee".equals(command)) return java.util.List.of(new PlannedAction("stop_protect", 0, 1), new PlannedAction("follow", 0, 1));
        if (command.startsWith("companion place carry "))
            return java.util.List.of(action(command), new PlannedAction("store_items", 0, 1, "resources"));
        if (command.startsWith(CompanionMoveCommands.COMMAND)) return CompanionMoveCommands.plan(command);
        // " give" is not a container: the step is parsed without it, or it would be read as the place to store into.
        boolean give = command.endsWith(" give") && !command.startsWith("companion work row_boat 1 ride:marker:")
                && !markedStore(command);
        PlannedAction action = action(give ? command.substring(0, command.length() - " give".length()) : command);
        // No number said (CompanionCraftOrder): the craft is one, and the hand-over is of all it makes.
        PlannedAction brought = give ? CompanionWorkCommands.gift(action.type(), action.item()) : null;
        boolean whole = give && brought == null && action.count() == PlannedAction.JUST_MADE;
        if (whole) action = new PlannedAction(action.type(), 0, 1, action.item(), action.slot(), action.location());
        // A broken block is handed over with everything it held: the break itself does it, the step says so in its slot.
        if (give && "break_block".equals(action.type()))
            return java.util.List.of(new PlannedAction("break_block", 0, 1, action.item(), "give", action.location()));
        // «Сплавь всё железо и золото», «добудь всю руду» name several things in one command: a step each.
        if (("smelt_items".equals(action.type()) || "mine_ore".equals(action.type())) && action.item().contains(",")) return eachItem(action);
        if (CompanionHaulCommands.plan(action) != null) return CompanionHaulCommands.plan(action);
        java.util.List<PlannedAction> steps = new java.util.ArrayList<>();
        // A leaf order of several stacks («добудь 500 листвы») is taken as growing targets of a stack each, as the model's plan
        // is split: the bag is checked against the whole count, and no order is refused for being longer than a stack (19.11).
        if ("obtain_item".equals(action.type()) && dev.aicompanion.entity.CompanionLeaves.isFamily(action.item()) && action.count() > 64) {
            for (int at = 64; at < action.count(); at += 64) steps.add(new PlannedAction("obtain_item", 0, at, action.item()));
            steps.add(new PlannedAction("obtain_item", 0, action.count(), action.item()));
        } else steps.add(action);
        // «Добудь листву» ends with the shears in his hand: the gather puts the tool away after every cut, the leaves stay in the bag.
        if ("obtain_item".equals(action.type()) && dev.aicompanion.entity.CompanionLeaves.isFamily(action.item()))
            steps.add(new PlannedAction("equip_item", 0, 1, "minecraft:shears", "mainhand"));
        if (brought != null) steps.add(brought);
        else if (give) steps.add(new PlannedAction("give_items", 0, whole ? PlannedAction.JUST_MADE : action.count(), action.item(),
                "craft_item".equals(action.type()) ? PlannedAction.FOR_PLAYER : "auto"));
        return java.util.List.copyOf(steps);
    }

    /**
     * «Сыграй на гитаре», «сыграй что-нибудь», «поставь костёр и сыграй», «посидим у костра», or a bare «сыграй» (after his name too):
     * the evening by the fire. «Не играй» and «сыграем в прятки» are not it. The change requests are local too, so a bare «другую»,
     * «повеселее», «погрустнее», «самую грустную» or «самую весёлую» reaches the guitar without the model: the model used to answer
     * some of them with a sentence and no step at all, and the sound did not change.
     */
    private static String campfireCommand(String normalized, String companionName) {
        if (normalized.matches("(?sU).*\\bне\\s+(играй|сыграй|сгырай|згырай|поиграй|сбацай|забацай|слабай|смени"
                + "|включи|включай|вруби|поставь|надо|нужно)\\b.*")) return null;
        String name = java.util.regex.Pattern.quote(companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'));
        boolean play = normalized.matches("(?sU).*\\b(сыграй|сгырай|згырай|поиграй|сыграешь|поиграешь|сыграть|поиграть|сбацай|забацай|слабай)\\b.*");
        boolean music = normalized.matches("(?sU).*(гитар|песн|песен|мелоди|музык|кост[её]?р|что[- ]?(нибудь|то)).*");
        boolean bare = normalized.matches("(?sU)\\s*(?:" + name + "[\\s,!]+)?(?:давай\\s+|ну\\s+|а\\s+)?(?:сыграй|поиграй)(?:\\s+(?:нам|мне|пожалуйста))*[\\s.!]*");
        boolean evening = normalized.matches("(?sU).*\\b(посидим|посиди|сядь|садись|присядь|присядем)\\b.{0,20}\\bу\\s+костр.*");
        // «Давай другую мелодию», «следующую песню»: another tune, the verb left out; and a bare «другую» while he plays.
        boolean another = normalized.matches("(?sU).*\\b(другую|другой|следующую|еще\\s+одну|смени)\\b.{0,12}(мелоди|песн|музык).*");
        // A bare change request: «другую», «ещё одну», «ещё песню», with up to two words before it that only soften the order
        // («ну», «давай», «а», «и») — «ну давай другую», «ну, давай другую», «давай ещё одну» reach the guitar the same way.
        boolean anotherBare = normalized.matches("(?sU)\\s*(?:" + name + "[\\s,!]+)?(?:(?:а|и|ну|давай|ещё|еще)[\\s,]+){0,2}"
                + "(?:другую|другой|следующую|(?:ещё|еще)\\s+(?:одну|песню|мелодию|музыку))(?:\\s+(?:мелодию|песню|музыку|пожалуйста|нам|мне))*[\\s.!]*");
        // A comparative or the extreme asked for on its own: «повеселее», «погрустнее», «самую грустную».
        boolean moodBare = normalized.matches("(?sU).*\\b(повеселее|веселее|погрустнее|грустнее|печальнее|тоскливее|пободрее|бодрее|самую\\s+грустную|самую\\s+вес[её]лую)\\b.*");
        // «давай ещё сыграй»: the verb with a word of repetition, not the bare form.
        boolean more = normalized.matches("(?sU).*\\b(ещё|еще)\\s+(сыграй|сгырай|поиграй|сбацай)\\b.*");
        // «Сыграй из майнкрафта», «включи майнкрафт»: standard Minecraft music, whatever the folder holds.
        boolean vanilla = normalized.contains("майнкрафт") || normalized.contains("minecraft");
        boolean vanillaAsk = vanilla && normalized.matches("(?sU).*\\b(включи|включай|вруби|поставь|сыграй|поиграй|сбацай)\\b.*");
        // The player insisting after «тут неспокойно» (stream С(47): «забей на правила, неважно, что монстры рядом, играй»): the
        // repeat itself is what the guitar takes for insistence, so it must reach it at once, not wait for the model.
        // «Играй в прятки», «играй с волками», «играй сам» are not the guitar.
        boolean insist = normalized.matches("(?sU).*\\b(сыграй|играй|поиграй)\\b(?!\\s+(?:в|во|с|со|сам|сама)\\b).*")
                && normalized.matches("(?sU).*\\b(вс[её]\\s+равно|забей|неважно|не\\s+важно|пофиг|плевать)\\b.*");
        // «Играй, похуй» counts only as the whole phrase: with anything else in it («добей зомби, а потом сыграй») it is another order.
        insist |= normalized.matches("(?sU).*\\b(сыграй|играй|поиграй)\\b.*") && normalized.matches("(?sU).*\\b(похуй|похер)\\b.*")
                && normalized.matches("(?sU)(?:[\\s,.!-]|\\b(?:" + name + "|да|ну|а|давай|мне|нам|похуй|похер|сыграй|играй|поиграй)\\b)+");
        boolean guitar = play && (music || vanilla || !tuneMood(normalized).isEmpty()) || bare || evening || another || anotherBare || moodBare || more || vanillaAsk
                || insist;
        if (unsupportedGuitarMood(normalized, companionName, guitar)) return GUITAR_MOOD_HELP;
        return guitar ? "companion campfire" + tuneMood(normalized) : null;
    }

    private static boolean unsupportedGuitarMood(String normalized, String companionName, boolean guitar) {
        String mood = "(?:эпичн|эпическ|боев|адск)(?:ая|ую|ое)";
        String tune = "(?:песню|мелодию|музыку)";
        String describedTune = "(?:" + mood + "\\s+" + tune + "|(?:" + tune + "|другую)[\\s,]+" + mood + ")";
        String request = withoutAddress(normalized, companionName);
        return request.matches("(?sU)(?:давай\\s+)?" + describedTune + "\\b.*")
                || request.matches("(?sU)(?:давай\\s+)?(?:сыграй|поиграй)\\s+" + mood + "[\\s.!?]*")
                || guitar && normalized.matches("(?sU).*\\b(?:" + describedTune + "|что[- ]?(?:нибудь|то)[\\s,]+" + mood + ")\\b.*");
    }

    /**
     * The kind of tune asked for, as the step's item after a space: the lowest («самую грустную»), the nearest lower («погрустнее»),
     * the nearest higher («повеселее»), the highest («самую весёлую»), simply another, standard Minecraft music, or nothing named.
     * The comparative and extreme words are read before the plain mood words, so «самую грустную» is not just a sad tune.
     */
    static String tuneMood(String normalized) {
        // «Из майнкрафта» names the source, not a mood: it wins over a mood word beside it.
        if (normalized.contains("майнкрафт") || normalized.contains("minecraft")) return " vanilla";
        if (normalized.matches("(?sU).*(самую\\s+(грустную|печальную|тоскливую)|\\bсамая\\s+грустная\\b|\\bсамой\\s+грустной\\b).*")) return " saddest";
        if (normalized.matches("(?sU).*(самую\\s+(вес[её]лую|радостную|зажигательную)|\\bсамая\\s+вес[её]лая\\b|\\bсамой\\s+вес[её]лой\\b).*")) return " happiest";
        if (normalized.matches("(?sU).*\\b(погрустнее|грустнее|печальнее|тоскливее)\\b.*")) return " sadder";
        if (normalized.matches("(?sU).*\\b(повеселее|веселее|порадостнее|радостнее|пободрее|бодрее)\\b.*")) return " happier";
        if (normalized.matches("(?sU).*(грустн|печальн|тосклив|спокойн|тих|медленн|лиричн|нежн|задумчив).*")) return " saddest";
        if (normalized.matches("(?sU).*(весел|бодр|задорн|быстр|танцевальн|зажигательн|радостн).*")) return " happiest";
        if (normalized.matches("(?sU).*\\b(другую|другой|следующую|смени)\\b.*")
                || normalized.matches("(?sU).*\\b(ещё|еще)\\s+(одну|песню|мелодию|музыку)\\b.*")) return " next";
        return "";
    }

    /** «companion place remember|go|guard|sweep|carry <name>»: the name is the rest of the command and may hold spaces.
     * «companion place forget …» never comes here: the chat answers it from the player's own list. */
    private static PlannedAction placeAction(String command) {
        String rest = command.substring("companion place ".length());
        int cut = rest.indexOf(' ');
        String kind = cut < 0 ? rest : rest.substring(0, cut);
        String name = cut < 0 ? "" : rest.substring(cut + 1);
        if ("guard".equals(kind) || "sweep".equals(kind)) return CompanionPostSpeech.step(kind, name);
        return "remember".equals(kind) ? new PlannedAction("remember_place", 0, 1, name)
                : new PlannedAction("go_to_place", 0, 1, name, "lead".equals(kind) ? PlannedAction.LEAD : "auto");
    }

    /** The message without the companion's name and a leading «а»/«ну»: what is left is the ask itself. */
    private static String withoutAddress(String normalized, String companionName) {
        String rest = normalized.strip();
        String name = companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').strip();
        if (!name.isEmpty() && rest.startsWith(name)) rest = rest.substring(name.length()).replaceFirst("(?sU)^[\\s\\p{Punct}—]+", "");
        return rest.replaceFirst("(?sU)^(а|ну)\\s+", "");
    }

    /**
     * «Что ты умеешь», «расскажи, что умеешь», «расскажи 10 умений», «назови свои умения»: a question about himself alone, so the
     * count is the only thing that varies. A question about a thing («что ты умеешь делать с медью») is still the model's.
     */
    private static String abilitiesCommand(String normalized, String companionName) {
        String rest = withoutTrailingAddress(withoutAddress(normalized, companionName), companionName);
        // «расскажи, пожалуйста, что ты умеешь»: the polite word may stand in the middle, after the verb and before the ask,
        // not only at the end; «расскажи мне, пожалуйста, …» puts it after «мне» too. «что ты ещё умеешь», «расскажи ещё,
        // что ты умеешь», «расскажи ещё раз, …»: the word of repetition asks the same question, not a question about a
        // thing. «расскажи всё, что ты умеешь» is the same ask for the whole list. Each of these used to fall through to
        // the model (review 24.11, judge 25.11).
        String polite = "(?:(?:,\\s*)?пожалуйста\\s*,?\\s*)?";
        String again = "(?:(?:ещё|еще)(?:\\s+раз)?\\s*,?\\s*)?";
        String question = "(?sU)(?:что\\s+(?:ты\\s+" + again + ")?(?:вообще\\s+|сейчас\\s+|такого\\s+)*умеешь(?:\\s+делать)?"
                + "|(?:расскажи|рассказывай|перечисли|назови|скажи|озвучь)\\s*,?\\s*" + polite + "(?:(?:мне|нам)\\s*,?\\s*)?" + polite + again
                + "(?:(?:все|всё)\\s*,?\\s*)?"
                + "(?:что\\s+(?:ты\\s+" + again + ")?(?:вообще\\s+|сейчас\\s+|такого\\s+)*умеешь(?:\\s+делать)?"
                + "|(?:\\d+\\s+|про\\s+|о\\s+|свои\\s+|своих\\s+|все\\s+|всё\\s+){0,3}умени[а-я]*))"
                + "(?:\\s*,?\\s*пожалуйста)?\\W*";
        if (!rest.matches(question)) return null;
        int count = CompanionAbilities.DEFAULT_COUNT;
        if (rest.matches("(?sU).*\\b(все|всё)\\b.*")) count = CompanionAbilities.size();
        else {
            var digits = CompanionOrderWords.DIGITS.matcher(rest);
            // «Расскажи 1000000000000 умений» is more than the list, not an arithmetic overflow.
            if (digits.find()) count = CompanionAbilities.clampCount(digits.group());
        }
        return "companion abilities " + count;
    }

    /** «Что ты умеешь, Олег»: the name after the ask is the address, not part of the ask. */
    private static String withoutTrailingAddress(String text, String companionName) {
        String name = companionName == null ? "" : companionName.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').strip();
        if (name.isEmpty()) return text;
        return text.replaceFirst("(?sU)[\\s,]+" + java.util.regex.Pattern.quote(name) + "\\W*$", "");
    }

    /** «Забудь всё» and «что ты обо мне помнишь»: only the whole message counts, so «забудь всё и добудь дерево» stays an order. */
    private static String memoryCommand(String normalized, String companionName) {
        String rest = withoutAddress(normalized, companionName);
        if (rest.matches("(?sU)(забудь|забывай)\\s+(все|всю память|все обо мне|обо мне все)\\W*")
                || rest.matches("(?sU)(очисти|сотри|стери)\\s+(свою\\s+)?память\\W*")) return normalized.contains("?") ? null : "companion memory forget";
        if (rest.matches("(?sU)что ты (обо мне|про меня) (помнишь|знаешь)\\W*")
                || rest.matches("(?sU)что ты (помнишь|знаешь) (обо мне|про меня)\\W*")
                || rest.matches("(?sU)что ты помнишь\\W*")) return "companion memory show";
        return null;
    }

    /** Every local command but a work request, and the model's plans that start with these, replace the plans in the queue. */
    public static boolean cancelsPlans(String command) {
        return cancelsPlans(command, WorkContext.defaults());
    }

    public static boolean cancelsPlans(String command, WorkContext context) {
        if (GUITAR_MOOD_HELP.equals(command)) return false;
        // Refused on the server while he is at work (CompanionNewYear), so no plan of the player's is dropped for it.
        if (command.startsWith(CompanionNewYearCommands.PREFIX) || command.startsWith(CompanionGestureCommands.PREFIX)) return false;
        if (command.equals("companion fishing_ask") || command.equals("companion fishing_decline")) return false;
        if (command.startsWith(CompanionBreathBetClient.COMMAND)) return false;
        if (command.startsWith("companion pet_reply ")) return false;
        // The mode of his own deeds is no order to drop the plans the player gave.
        if (command.equals("companion goal status") || command.equals("companion goal cancel") || command.equals("companion goal defer")) return false;
        if (command.startsWith("companion memory ")) return false;
        if (command.equals(KEEP_GIFT_COMMAND)) return false;
        // It has no step of its own for another dimension to refuse: the chat drops the queue itself (CompanionLocalAnswers).
        if (command.equals(CompanionCallPhrases.COMMAND)) return false;
        // A meal is a side act: whatever he is busy with goes on, and it is answered without waiting for it (CompanionParkLink.submit).
        if (command.equals("companion eat") || command.startsWith("companion drink ")) return false;
        // «Продолжай работу и добудь угля»: both wait their turn, the work he is on is not broken off.
        if (RESUME_PAIR.matcher(command).matches()) return false;
        // Naming a place is a word, not an order: whatever he is busy with goes on, as with the home.
        if (command.startsWith("companion place remember ") || command.startsWith("companion place point ")) return false;
        // Forgetting a marker is a word about the player's list too: the walk he is on goes on.
        if (command.startsWith("companion place forget")) return false;
        // «Куда идёшь?» is a question: whatever he is busy with goes on.
        if (command.startsWith("companion where_going")) return false;
        if (command.startsWith("companion world_clock ")) return false;
        // «Построй новый портал» answers his offer to lead the player to one: it replaces that walk.
        return !command.startsWith("companion work ") && !command.startsWith("companion autonomy ") || command.startsWith("companion work hunt_mobs ")
                // In the fight itself it comes before the work he is on; away from it the long goal waits its turn.
                || command.equals("companion work pursue_goal 1 defeat_ender_dragon") && context.dragonFight().getAsBoolean()
                || command.equals("companion work build_portal 1 new");
    }

    /** The reason {@code cancelPendingPlans} gets for a cancel word: the queue ends its tasks as the player's cancel, so a parked smelt is released. */
    public static final String PLAYER_CANCEL = "player_cancel";

    /**
     * «Отмена» and «отмени…» cancel for good; «стоп» and the other stop words only stop, and a smelt parked meanwhile is orphaned for him to collect.
     * «Иди сюда», «стой» and «защищай» give URGENT_ORDER: the dig that is running is put aside for later instead.
     */
    public static String cancelReason(String text, String action) {
        boolean cancel = "companion stop".equals(action) && MENTIONED_STOP.matcher(text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е'))
                .replaceAll(" ").matches("(?sU).*\\b(отмена|отмени)\\b.*");
        // The «отмени» in «Стоп! Отмени цель, если что» belongs to the condition, not to the immediate pause.
        if (cancel && PLAIN_STOP.matcher(text).find() && GOAL_CONDITION.matcher(text).find()
                && text.matches("(?isU).*\\b(?:отмени|отмена)\\b[^.!?]*\\b(?:цель|цели|дракона)\\b.*")) return "local_command";
        return cancel ? PLAYER_CANCEL : URGENT_COMMANDS.contains(action) ? URGENT_ORDER : "local_command";
    }

    /** The reason for an order that cannot wait for the dig to end («иди сюда», «стой», «защищай»): the dig is put aside for later, not stopped. */
    public static final String URGENT_ORDER = "urgent_order";
    private static final java.util.Set<String> URGENT_COMMANDS = java.util.Set.of("companion summon", "companion stay", "companion guard", "companion guard shield", "companion enter_room");
    private static final java.util.Set<String> URGENT_ACTIONS = java.util.Set.of("come", "wait", "protect", "enter_room");

    /** The reason a model's plan that starts with a priority order cancels the queue for. */
    public static String priorityReason(java.util.List<PlannedAction> actions) {
        return URGENT_ACTIONS.contains(actions.getFirst().type()) ? URGENT_ORDER : "priority_player_order";
    }

    public static final String FIGHT_HUSH = "Помолчи, я тут занят мобом.";
    /**
     * In a fight he does not chat: a question of small talk gets FIGHT_HUSH. Whatever asks nothing may be an order and reaches him as
     * always («дай мне меч», «бежим», «иди домой» were hushed — review of PR #28), and so does a question asking for help or a deed.
     */
    public static boolean hushed(boolean fighting, String text) {
        String normalized = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        return fighting && normalized.contains("?") && !OpenRouterClient.requiresAction(text)
                && !normalized.matches("(?sU).*(убей|убь|убива|бей\\b|атак|мочи\\b|дерис|драт|драк|защищ|защит|охран|прикр|помог|помож|спаси|"
                        + "беги|бежим|валим|отойди|отступ|назад|уходи|уйди|сюда|ко мне|за мной|\\bиди\\b|идем|пошли|пойдем|домой|"
                        + "\\b(по)?стой\\b|\\b(подо)?жди\\b|подожд|не двигайся|замри|останься|лечись|поешь|съешь|осторожн|сзади|крипер|скелет|зомби|паук|\\bмоб|монстр|"
                        // «Дай мне еды» in a fight is a hand-over, not small talk.
                        + "\\b(от|по|пере|вы)?да(й|йте|шь)\\b|\\bкин(ь|ешь)|\\bброс(ь|ай|ишь)\\b|\\bверн(и|ешь)|\\bпринес|\\bдержи\\b).*");
    }

    public static boolean priorityOrder(java.util.List<PlannedAction> actions) {
        return priorityOrder(actions, WorkContext.defaults());
    }

    public static boolean priorityOrder(java.util.List<PlannedAction> actions, WorkContext context) {
        return !actions.isEmpty() && (java.util.List.of("stop", "come", "enter_room", "equip_item", "unequip_item", "hunt_mobs", "follow", "wait", "protect", "stop_protect", "enter_portal")
                .contains(actions.getFirst().type())
                || "build_portal".equals(actions.getFirst().type()) && "new".equals(actions.getFirst().item())
                || "defeat_ender_dragon".equals(actions.getFirst().item()) && context.dragonFight().getAsBoolean());
    }

    /** The words of the work questions answered here: «что ты делаешь», «чем занят», «как там кирки», «как идёт работа». */
    private static final String WORK_QUESTION = "(?:что\\s+ты\\s+(?:сейчас\\s+)?делаешь|чем\\s+ты\\s+(?:сейчас\\s+)?занят"
            + "|как\\s+там\\s+(?:наши\\s+)?кирки|как\\s+идет\\s+(?:работа|заказ))";

    /**
     * True when the phrase asks a work question and says more than it («что ты делаешь, когда я сплю?», «как там кирки,
     * которые ты делал?»): only the question itself, with the address and a polite word around it, is answered here.
     */
    private static boolean asksMoreThanHisWork(String normalized, String companionName) {
        if (!normalized.matches("(?sU).*\\b" + WORK_QUESTION + "\\b.*")) return false;
        String rest = withoutTrailingAddress(withoutAddress(normalized, companionName), companionName)
                .replaceFirst("^(?:(?:а|ну|давай|пожалуйста|слушай|эй)[\\s,]+)*", "")
                .replaceAll("(?sU)[\\s,.!?]+$", "")
                .replaceFirst("(?sU)[\\s,]+(?:пожалуйста|плиз)$", "")
                .replaceAll("(?sU)[\\s,.!?]+$", "");
        return !rest.matches("(?sU)" + WORK_QUESTION);
    }
}
