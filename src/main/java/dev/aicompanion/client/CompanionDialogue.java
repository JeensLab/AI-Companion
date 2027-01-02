package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionContainers;

import java.util.List;
import java.util.regex.Pattern;

/** Player-facing language. Raw plans and exact inventory results remain engine data. */
public final class CompanionDialogue {
    static final String RESUME_BUILD = "Проверю, можно ли продолжить стройку.";

    private CompanionDialogue() { }

    public static String cleanReply(String text) {
        return names(text.replaceAll("(?s)\\[(?:Запланировано|Фактический отчёт|Что вышло на деле|Контекст мира).*", "")
                .replaceAll("(?s)PlannedAction\\[.*", "")
                .replaceAll("(?s)```.*?```", "")
                .replaceAll("\\{[^{}]*\"(?:action|steps)\"[^{}]*}", "")).replaceAll("[ \\t]+", " ").trim();
    }

    private static final Pattern ID = Pattern.compile("\\b([a-z0-9_.-]+):([a-z0-9/._-]+)");

    /** «minecraft:crafting_table» becomes «Верстак»: a friend says the name, not the ID (game log 22.10). */
    static String names(String text) {
        var matcher = ID.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String id = matcher.group(), namespace = matcher.group(1);
            var location = net.minecraft.resources.ResourceLocation.tryParse(id);
            // Another namespace is left alone unless it really is an item: a URL or a dimension id is no thing of ours.
            if (!"minecraft".equals(namespace) && !AICompanionMod.MOD_ID.equals(namespace)
                    && (location == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(location))) continue;
            String name = itemName(id);
            matcher.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(name.equals(id) ? matcher.group(2).replace('_', ' ') : name));
        }
        return matcher.appendTail(result).toString();
    }

    /** One place or a list of them: «12, 64, -30», «1, 2, 3; -4, 5, 6». */
    private static final String PLACES = "-?\\d+, -?\\d+, -?\\d+(?:; -?\\d+, -?\\d+, -?\\d+)*";

    private static final Pattern GOAL_LIST = Pattern.compile("^(Дело долгое: [^.]+\\.) Сделаю: [^.]+\\.(?: Дальше — вместе с тобой: [^.]+\\.)?");

    /** A long goal taken: the list of its steps is for the chat, read aloud it is a minute of paid voice (CompanionPlaybooks.summary). A short one is said. */
    public static String spokenGoal(String text) {
        return text.length() <= MODEL_VOICE_CHARACTERS ? text : GOAL_LIST.matcher(text).replaceFirst("$1 Весь список в чате.");
    }

    private static final int MODEL_VOICE_SENTENCES = 3;
    private static final int MODEL_VOICE_CHARACTERS = 240;
    // A model can start the next sentence in lowercase or put each step on a separate line.
    private static final Pattern VOICE_END = Pattern.compile("(?U)[.!?…]+[»”\")]*+(?=\\s|$)|\\R|\\z");

    public static String spokenModelReply(String text) {
        String reply = text.strip();
        if (reply.isEmpty()) return "";
        var boundaries = VOICE_END.matcher(reply).region(0, Math.min(reply.length(), MODEL_VOICE_CHARACTERS + 1));
        int end = 0, count = 0;
        while (boundaries.find() && boundaries.end() <= MODEL_VOICE_CHARACTERS) {
            String phrase = reply.substring(end, boundaries.end()).strip();
            // Keep a numbered list marker with the instruction that follows it.
            if (phrase.isEmpty() || phrase.matches("\\d+\\.")) continue;
            end = boundaries.end();
            if (++count == MODEL_VOICE_SENTENCES || end == reply.length()) break;
        }
        if (end > 0) return reply.substring(0, end).stripTrailing();
        if (reply.length() <= MODEL_VOICE_CHARACTERS) return reply;

        // A single very long sentence still needs a limit. Keep the final word whole when possible.
        int limit = MODEL_VOICE_CHARACTERS - 1;
        int cut = limit;
        while (cut > 0 && !Character.isWhitespace(reply.charAt(cut))) cut--;
        if (cut == 0) cut = Character.isLowSurrogate(reply.charAt(limit)) ? limit - 1 : limit;
        return reply.substring(0, cut).stripTrailing() + "…";
    }

    /**
     * What Oleg says aloud after work: the gist in a sentence or two. Lists of places, the bag, the recipe chain and coordinates
     * stay in the journal (game log 22.10: 465 characters of «minecraft:furnace на 21, 70, -129 … (проверено)» read aloud for a minute).
     */
    public static String speakable(String text) {
        if (text == null) return "";
        String result = text.split("Известные места:|В сумке:|У меня в сумке:|Цепочка:|Координаты:|Материалы сохранены", 2)[0];
        // A smelt names its furnaces in a sentence of their own (issue 61: «Печь.» was left of it).
        result = names(cleanReply(result)).replaceAll("\\s*Печ(?:ь на|и:) " + PLACES + "\\.", "")
                .replaceAll("(?:\\s(?:на|в|у))?\\s*\\(?" + PLACES + "\\)?", "")
                .replaceAll("\\s+([.,;:!?])", "$1").replaceAll("\\s+", " ").trim();
        if (result.length() <= 200) return result;
        int end = Math.max(result.lastIndexOf(". ", 200), Math.max(result.lastIndexOf("! ", 200), result.lastIndexOf("? ", 200)));
        return end > 40 ? result.substring(0, end + 1) : result.substring(0, 197).trim() + "…";
    }

    public static String acknowledge(List<PlannedAction> actions) {
        return acknowledge(actions, 1);
    }

    /** A walking route walked several times says so: the player hears the count he asked for before the walk starts. */
    public static String acknowledge(List<PlannedAction> actions, int repeat) {
        // The queue can tell whether sorting has to wait only after submission.
        if (!actions.isEmpty() && "sort_chests".equals(actions.getFirst().type())) return "";
        // Wait for the server to check the setting before announcing a deposit into an optional container.
        if (!actions.isEmpty() && "store_items".equals(actions.getFirst().type())
                && CompanionContainers.NAMEABLE.contains(actions.getFirst().location())) return "";
        // A plain house can still be refused. For a named build or resume, identify the request without promising it.
        if (!actions.isEmpty() && "build_house".equals(actions.getFirst().type())) {
            String item = actions.getFirst().item();
            if (item.isEmpty()) return "";
            return item.startsWith("resume") ? RESUME_BUILD : "Проверю, получится ли построить «" + CompanionBuildPlacement.Site.nameOf(item) + "».";
        }
        if (actions.isEmpty()) return "";
        if ("gather_wood".equals(actions.getFirst().type())) {
            for (PlannedAction step : actions.reversed()) {
                if ("craft_item".equals(step.type())) return "Схожу за деревом, чтобы " + describe(step) + ".";
            }
            return "Ладно, я за деревом. Лесопилка на выезде.";
        }
        String text = switch (actions.getFirst().type()) {
            case "gather_dirt" -> "Окей, накопаю земли.";
            case "gather_loose" -> "Ладно, возьму лопату и накопаю " + looseWord(actions.getFirst()) + ".";
            case "gather_stone" -> "Ладно, возьму кирку и пойду за камнем.";
            case "store_items" -> actions.getFirst().location().startsWith(CompanionContainers.MARKER) || CompanionMoveCommands.moves(actions.getFirst())
                    ? "" : "Сейчас сложу " + CompanionContainers.into(actions.getFirst().location()) + ".";
            case "build_portal" -> "Окей, займусь порталом в Незер.";
            case "open_end_portal" -> "Окей, вставлю очи в портал Края.";
            case "build_cobble_gen" -> "Окей, сделаю генератор булыжника.";
            case "build_golem" -> "snow".equals(actions.getFirst().item()) ? "Окей, слеплю снеговика." : "Окей, сделаю железного голема.";
            case "craft_item" -> "Сейчас сделаю.";
            case "equip_item" -> "Сейчас возьму.";
            case "unequip_item" -> "Ага, уберу.";
            case "place_block" -> "Поставлю вот тут.";
            case "break_block" -> "Ага, сейчас сломаю.";
            case "survey_terrain" -> "Осмотрюсь.";
            case "recall_death" -> "";
            case "sleep" -> "Поищу кровать.";
            case "eat_food", "drop_items", "set_home", "take_items" -> actions.size() == 1 ? "" : "Окей.";
            case "guide_landmark", "guide_death" -> "Проверю, смогу ли провести.";
            case "find_cave_exit" -> "Попробую вспомнить, как мы сюда спустились.";
            // The server says what really happens: the stairs, the blocks missing, or why not.
            case "lift_player" -> "";
            case "row_boat" -> "Ищу берег для переправы.";
            case "drink_potion" -> actions.size() == 1 ? "" : "Окей.";
            case "wander" -> "Ладно, прогуляюсь. Я недалеко.";
            // The server answers at once, by what really happens: «сыграю» promised here came before «тут неспокойно» (stream С(47)), and
            // «сыграю другую» over the same recording.
            case "campfire_song" -> "";
            case "remember_place" -> actions.size() == 1 ? "" : "Попробую запомнить место «" + actions.getFirst().item() + "».";
            case "go_to_place" -> PlannedAction.LEAD.equals(actions.getFirst().slot()) ? "Пошли, провожу. Не отставай."
                    : "Ага, иду к метке «" + actions.getFirst().item() + "».";
            case "follow" -> "Буду держаться рядом.";
            case "come" -> "Попробую подойти.";
            case "enter_room" -> "Попробую зайти к тебе.";
            case "enter_portal" -> "Попробую зайти в портал.";
            case "walk_heading" -> "Веду " + dev.aicompanion.entity.CompanionCourse.where(actions.getFirst().item()) + ". Не отставай.";
            case "wait" -> "Ладно, жду здесь.";
            case "protect" -> CompanionPostSpeech.said(actions.getFirst().item(), "Держись рядом, я прикрою, если смогу добраться.");
            case "hunt_mobs" -> "Окей, разберусь с монстрами поблизости.";
            case "smelt_items" -> "Ага, растоплю печь.";
            case "mine_ore" -> "Ага, возьму кирку и поищу руду.";
            case "hunt_animals" -> "Ага, пойду поохочусь.";
            case "build_pen" -> "Окей, займусь загоном.";
            case "breed_animals" -> "Ага, займусь разведением.";
            case "scout_traders" -> "Ага, схожу посмотрю, что у торговцев.";
            case "trade_items" -> "Ага, схожу обменяюсь.";
            case "farm_crops" -> "Ага, сделаю грядки у воды.";
            case "harvest_crops" -> "Ага, пойду соберу урожай.";
            case "use_bone_meal" -> "sapling".equals(actions.getFirst().item()) ? "Ага, посыплю саженец костной мукой." : "Ага, посыплю грядки костной мукой.";
            case "obtain_item" -> dev.aicompanion.entity.CompanionLeaves.isFamily(actions.getFirst().item())
                    ? "Ага, добуду " + actions.getFirst().count() + " " + CompanionStepReport.leavesWord(actions.getFirst().count()) + "."
                    : "Ага, добуду.";
            case "pick_up" -> dev.aicompanion.entity.CompanionPickUp.OWN_THINGS.equals(actions.getFirst().item()) ? "Сейчас заберу." : "Ага, подберу, что лежит рядом.";
            case "repair_item" -> "Сейчас сложу две в одну.";
            case "disenchant_item" -> "Ага, сниму чары на точиле.";
            case "upgrade_gear" -> "Ага, улучшу на кузнечном столе.";
            case "compost_items" -> "Ага, займусь компостером.";
            case "brew_potions" -> "Ага, займусь зельем.";
            case "fish" -> "Ага, пойду порыбачу.";
            case "pursue_goal" -> "defeat_ender_dragon".equals(actions.getFirst().item()) ? "" : "Дело долгое. Прикину, докуда смогу дойти."; // the fight or the goal: the server's answer comes at once
            default -> "Окей.";
        };
        // The count belongs to the walk wherever the steps start: a remembered place or a placed block is said once, then the route.
        return text + routeRepeat(actions, repeat);
    }

    /** «Маршрут «дом» → «дача» → «дом» — 2 раза.»: every written leg in order, and the count in the player's own word. */
    private static String routeRepeat(List<PlannedAction> actions, int repeat) {
        if (repeat <= 1) return "";
        String route = actions.stream().filter(action -> "go_to_place".equals(action.type()))
                .map(action -> "«" + action.item() + "»").collect(java.util.stream.Collectors.joining(" → "));
        if (route.isBlank()) return "";
        return " Маршрут " + route + " — " + repeat + " " + times(repeat) + ".";
    }

    /** «2 раза», «5 раз», «11 раз», «21 раз», «22 раза»: how a Russian player says the count. */
    public static String times(int count) {
        int lastTwo = count % 100;
        int last = count % 10;
        if (lastTwo >= 11 && lastTwo <= 14) return "раз";
        return last >= 2 && last <= 4 ? "раза" : "раз";
    }

    /** The note of a sorting that an order ended while he carried things (CompanionSorting): said whatever step of the plan it came with. */
    public static final String BAG_NOTE = "Часть вещей у меня в сумке.";

    /**
     * What the chat says of a finished plan: a local order with nothing to report says its acknowledgement, and the bag note goes after
     * it («стой» → «Ладно, жду здесь. Часть вещей…»), unless the player heard it just now from the stop itself (review round 3, M2).
     */
    public static String heard(List<PlannedAction> actions, String spoken, boolean local, boolean noteSaidLately) {
        String bare = spoken.replace(" " + BAG_NOTE, "").replace(BAG_NOTE, "").strip();
        if (local && bare.isBlank()) bare = acknowledge(actions);
        return spoken.contains(BAG_NOTE) && !noteSaidLately ? (bare + " " + BAG_NOTE).strip() : bare;
    }

    /** Engine report line listing plan steps that were not started after a stop. */
    public static final String SKIPPED_PREFIX = "Не выполнено: ";
    /** Engine report line: one «get it» order failed for good, yet the rest of the plan went on. */
    public static final String PARTIAL_PREFIX = "Часть не вышла: ";

    public static String describe(PlannedAction action) {
        return switch (action.type()) {
            // The smelt a «стой» left in the furnace, as the rest of a plan put aside names it.
            case "collect_smelt" -> action.item().contains(":") ? "забрать из печи «" + itemName(action.item()) + "»" : "забрать плавку из печи";
            case "gather_wood" -> {
                var wood = dev.aicompanion.entity.CompanionWoodKind.of(action.item());
                yield "нарубить брёвна " + (wood == null ? "" : wood.genitive() + " ") + "(" + action.count() + " шт.)";
            }
            case "gather_dirt" -> "накопать землю (" + action.count() + " шт.)";
            case "gather_loose" -> "накопать " + looseWord(action) + " (" + action.count() + " шт.)";
            case "gather_stone" -> "добыть камень (" + action.count() + " шт.)";
            case "mine_ore" -> {
                var kind = dev.aicompanion.entity.CompanionOre.Kind.of(action.item());
                yield "добыть " + (kind == null ? "руду" : kind.word) + (action.count() == PlannedAction.ALL_CARRIED ? " (всё, что вижу)" : " (" + action.count() + " бл. руды)");
            }
            case "hunt_animals" -> {
                var game = dev.aicompanion.entity.CompanionGame.Kind.of(action.item());
                yield game == null ? "поохотиться (" + action.count() + " животн.)" : "добыть " + game.count(action.count());
            }
            case "build_pen" -> {
                if (action.item() != null && action.item().startsWith(dev.aicompanion.entity.CompanionPenHerding.INTO)) yield "загнать животных в загон (до " + action.count() + ")";
                var animal = dev.aicompanion.entity.CompanionGame.Kind.of(action.item());
                yield "построить загон" + (animal == null ? "" : " для " + animal.many) + " (держать до " + action.count() + ")";
            }
            case "breed_animals" -> {
                var animal = dev.aicompanion.entity.CompanionGame.Kind.of(action.item());
                yield "развести " + (animal == null ? "животных" : animal.many) + " (пар: " + action.count() + ")";
            }
            case "scout_traders" -> "обойти торговцев и узнать их сделки";
            case "trade_items" -> "обменяться с торговцем";
            case "farm_crops" -> {
                var crop = dev.aicompanion.entity.CompanionCrops.Kind.of(action.item());
                yield "посадить " + (crop != null ? crop.plant : "seeds".equals(action.item()) ? "все семена" : "all".equals(action.item()) ? "всё" : "культуру")
                        + (action.count() == PlannedAction.ALL_CARRIED ? " (сколько есть в сумке)" : " (грядок: " + action.count() + ")");
            }
            case "harvest_crops" -> "собрать урожай";
            case "use_bone_meal" -> "sapling".equals(action.item()) ? "вырастить дерево костной мукой" : "удобрить грядки костной мукой";
            case "obtain_item" -> "добыть «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "pick_up" -> "подобрать «" + itemName(action.item()) + "» (до " + action.count() + " шт.)";
            case "repair_item" -> "починить «" + dev.aicompanion.entity.CompanionGrinding.label(action.item()) + "»";
            case "disenchant_item" -> "снять чары: «" + dev.aicompanion.entity.CompanionGrinding.label(action.item()) + "», на точиле";
            case "upgrade_gear" -> "улучшить на кузнечном столе: " + dev.aicompanion.entity.CompanionSmithing.label(action.item());
            case "compost_items" -> "scrap".equals(action.item()) ? "сделать костную муку в компостере" + (action.count() > 0 ? " (" + action.count() + " шт.)" : "")
                    : "положить в компостер: " + switch (action.item()) { case "saplings" -> "саженцы"; case "seeds" -> "семена"; case "leaves" -> "листву"; default -> "«" + itemName(action.item()) + "»"; }
                    + (action.count() > 0 ? " (" + action.count() + " шт.)" : ", всё");
            case "verify_item" -> "проверить, что «" + itemName(action.item()) + "» у меня";
            case "fill_bucket" -> action.count() == PlannedAction.ALL_CARRIED ? "набрать воды во все пустые вёдра" : "набрать воды в ведро (" + action.count() + " шт.)";
            case "mine_obsidian" -> "добыть обсидиан (" + action.count() + " шт.)";
            case "gather_block" -> "собрать «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "compost_meal" -> "сделать костную муку в компостере (" + action.count() + " шт.)";
            case "hunt_drop" -> "добыть с монстров «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "shear_sheep" -> "настричь с овец «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "milk_animal" -> "надоить молока (" + action.count() + " шт.)";
            case "collect_eggs" -> "подобрать яйца (" + action.count() + " шт.)";
            case "harvest_hive" -> "собрать с улья «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "scoop_block" -> "набрать ведром «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "nether_go" -> "сходить в Незер через портал у " + action.item();
            case "nether_back" -> "вернуться из Незера через портал";
            case "scoop_mob" -> "зачерпнуть ведром «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "fish" -> "порыбачить" + (action.count() > 0 ? " (" + action.count() + " шт.)" : "");
            case "strip_log" -> "обтесать топором: «" + itemName(action.item()) + "» (" + action.count() + " шт.)";
            case "craft_item" -> "сделать «" + itemName(action.item()) + "»" + (action.count() == PlannedAction.ALL_CARRIED ? " из всего, что есть" : "");
            case "place_block" -> "поставить «" + itemName(action.item()) + "»";
            case "break_block" -> "сломать «" + itemName(action.item()) + "»" + ("give".equals(action.slot()) ? " и отдать тебе" : "");
            case CompanionBlockOrder.ACTION -> "сломать указанный блок и подобрать дроп";
            case "equip_item" -> "взять «" + itemName(action.item()) + "»";
            case "unequip_item" -> "убрать предмет из руки";
            case "store_items" -> CompanionMoveCommands.moves(action) ? "перенести вещи" : "home".equals(action.location()) ? "отнести вещи домой" : "сложить вещи " + CompanionContainers.into(action.location());
            case "sort_chests" -> "разложить по сундукам";
            case "take_items" -> "забрать вещи " + CompanionContainers.from(action.location());
            case "build_house" -> "построить дом";
            case CompanionFoundationOrder.ACTION -> CompanionFoundationOrder.title(action);
            case "build_portal" -> "построить портал в Незер";
            case "open_end_portal" -> "вставить очи в портал Края";
            case "build_cobble_gen" -> "построить генератор булыжника";
            case "brew_potions" -> dev.aicompanion.entity.CompanionPotion.byId(action.item()) == null ? "сварить зелье"
                    : "сварить зелья " + dev.aicompanion.entity.CompanionPotion.byId(action.item()).genitive() + " (" + Math.min(action.count(), 3) + " шт.)";
            case "build_golem" -> "snow".equals(action.item()) ? "слепить снеговика" : "сделать железного голема";
            case "hunt_mobs" -> "разобраться с монстрами";
            case "give_wood" -> "отдать тебе дерево";
            case "drop_items" -> "выбросить вещи";
            case CompanionSampleOrder.ACTION -> "принести «" + itemName(action.item()) + "» ×" + action.count();
            case "give_items" -> "all".equals(action.item()) ? "отдать тебе все вещи из сумки"
                    : "отдать тебе " + (action.count() == PlannedAction.ALL_CARRIED ? "всё: " : "") + gift(action.item());
            case "smelt_items" -> dev.aicompanion.entity.CompanionGame.ANY_MEAT.equals(action.item()) ? "пожарить мясо" : "переплавить «" + itemName(action.item()) + "» ("
                    + (action.count() <= PlannedAction.ALL_CARRIED ? "всё, что есть" : action.count() + " шт.") + ")";
            case "tame_horse" -> "найти и приручить " + dev.aicompanion.entity.CompanionMount.spoken(action.item());
            case "ride_horse" -> "llama".equals(action.item()) ? "взять ламу на поводок" : "сесть на " + dev.aicompanion.entity.CompanionMount.spoken(action.item()) + " и ехать за тобой";
            case "dismount_horse" -> "слезть";
            case "come" -> "подойти к тебе";
            case "enter_room" -> "зайти к тебе и закрыть дверь";
            case "set_home" -> "запомнить наш дом";
            case "remember_place" -> "запомнить место «" + action.item() + "»";
            case "go_to_place" -> "дойти до метки «" + action.item() + "»";
            case "enter_portal" -> "зайти в портал";
            case "survey_terrain" -> "осмотреть местность";
            case "sleep" -> "лечь спать";
            case "eat_food" -> "поесть";
            case "drink_potion" -> "выпить зелье";
            case "recall_landmark" -> "вспомнить, где видел находку";
            case "guide_landmark" -> "провести к знакомому месту";
            case "guide_death" -> "провести к месту смерти";
            case "find_cave_exit" -> "вывести тебя из пещеры";
            case "lift_player" -> "построить тебе ступеньки";
            case "row_boat" -> "переплыть на лодке";
            case "walk_heading" -> "провести тебя " + dev.aicompanion.entity.CompanionCourse.where(action.item());
            case "follow" -> "идти за тобой";
            case "wait" -> "подождать";
            case "protect" -> CompanionPostSpeech.described(action.item(), "прикрывать тебя");
            case "stop_protect" -> "закончить охрану";
            case "wander" -> "прогуляться";
            case "campfire_song" -> "сыграть на гитаре";
            case "pursue_goal" -> {
                var book = dev.aicompanion.entity.CompanionPlaybooks.of(action.item(), action.count());
                if (book != null && "find_diamonds".equals(book.id())) yield "сходить в шахту за алмазами (" + book.tier() + ")";
                yield "взяться за долгую цель" + (book == null ? "" : ": " + book.title());
            }
            case "goal_pickaxes" -> "сделать каменные кирки для вас обоих";
            case "goal_resume" -> "продолжить сохранённую цель";
            case "goal_cancel" -> "отменить цель";
            case "goal_defer" -> "отложить цель";
            case "goal_status" -> "проверить сохранённую цель";
            case "autonomy" -> "on".equals(action.item()) ? "заняться полезными делами" : "закончить самостоятельную работу";
            case "stop" -> "остановиться";
            default -> dev.aicompanion.entity.CompanionPet.describe(action.type());
        };
    }

    /**
     * Steps not done, said once each (game log 23.10: «сложить вещи в сундук» four times — one store step per tool). Storing
     * named items is one phrase: «сложить в сундук «Каменная кирка», «Каменный топор»».
     */
    public static String describeAll(List<PlannedAction> steps) {
        List<String> parts = new java.util.ArrayList<>();
        List<String> stored = new java.util.ArrayList<>();
        int storeAt = -1;
        String kinds = CompanionOreReport.allKinds(steps);
        for (PlannedAction step : steps) {
            if ("store_items".equals(step.type()) && step.item().contains(":")) {
                if (storeAt < 0) { storeAt = parts.size(); parts.add(""); }
                String name = "«" + itemName(step.item()) + "»";
                if (!stored.contains(name)) stored.add(name);
                continue;
            }
            String said = kinds != null && CompanionOreReport.forAll(step) ? kinds : describe(step);
            if (!parts.contains(said)) parts.add(said);
        }
        if (storeAt >= 0) parts.set(storeAt, "сложить в сундук " + String.join(", ", stored));
        return String.join(", ", parts);
    }

    /** «кирку» for a kind of thing, «Каменная кирка» in quotes for one thing. */
    private static String gift(String item) {
        String kind = dev.aicompanion.entity.CompanionGiftKind.accusative(item);
        return kind != null ? kind : "«" + itemName(item) + "»";
    }

    public static String itemName(String id) {
        if ("food".equals(id) || "logs".equals(id)) return "food".equals(id) ? "еда" : "дрова";
        // «Всё, что лежит» has no item of its own in the registry: its name is the word, not the raw id.
        if (dev.aicompanion.entity.CompanionPickUp.ANY_ITEM.equals(id)) return "вещи";
        if (dev.aicompanion.entity.CompanionPickUp.OWN_THINGS.equals(id)) return "свои вещи";
        if (dev.aicompanion.entity.CompanionPickUp.EMPTY_BUCKET.equals(id)) return "пустое ведро";
        if (id.startsWith(dev.aicompanion.entity.CompanionPickUp.ONLY)) return itemName(id.substring(dev.aicompanion.entity.CompanionPickUp.ONLY.length()));
        // «Всё, кроме …»: the things left lying are named as the game names them.
        String allBut = dev.aicompanion.entity.CompanionPickUp.ANY_ITEM + dev.aicompanion.entity.CompanionPickUp.EXCEPT;
        if (id.startsWith(allBut)) return "вещи, кроме " + java.util.Arrays.stream(id.substring(allBut.length()).split(","))
                .map(CompanionDialogue::itemName).collect(java.util.stream.Collectors.joining(", "));
        // «Листва» is the family word of the orders until the world names the tree's own leaf block.
        if (dev.aicompanion.entity.CompanionLeaves.isFamily(id)) return "листва";
        if (dev.aicompanion.entity.CompanionBeds.ANY.equals(id)) return "кровать";
        // A kind («#minecraft:fences») is said by the player's own word for it: the member is not known before the world is.
        if (id != null && id.startsWith("#")) {
            String word = dev.aicompanion.entity.CompanionItemLookup.kindWord(id);
            return word != null ? word : id.substring(1);
        }
        var key = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (key == null) return id;
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key)
                .map(item -> new net.minecraft.world.item.ItemStack(item).getHoverName().getString()).orElse(id);
    }

    public static String summarize(List<PlannedAction> actions, String report) {
        String spoken = CompanionShortOrder.spoken(actions, report);
        // Review round 3, finding 1: the note came with the step that ended the sorting («стоп», «за мной»), the plan ended with another one.
        return CompanionStepReport.withRaw(report, CompanionStepReport.takes(actions, report, report != null && report.contains(BAG_NOTE) && !spoken.contains("у меня в сумке") ? (spoken + " " + BAG_NOTE).strip() : spoken));
    }

    public static String summarize(List<PlannedAction> actions, String report, String catalogueKey) {
        String spoken = summarize(actions, report);
        if (actions.size() != 1 || !"build_house".equals(actions.getFirst().type())
                || !spoken.startsWith("Не нашёл ровную свободную площадку ")) return spoken;
        return spoken + (catalogueKey.isEmpty()
                ? " Другую постройку можно выбрать в разделе «Постройки» в задачах компаньона."
                : " В игре нажми " + catalogueKey + " и выбери другой вариант в каталоге «Постройки».");
    }

    static String summarizeReport(List<PlannedAction> actions, String report) {
        if (report != null && actions.size() == 1 && (CompanionSampleOrder.ACTION.equals(actions.getFirst().type())
                || CompanionFoundationOrder.ACTION.equals(actions.getFirst().type()))) {
            String prefix = "План остановлен: ";
            return speakable(report.startsWith(prefix) ? report.substring(prefix.length()) : report);
        }
        if (actions.size() == 1 && "drink_potion".equals(actions.getFirst().type()) && report != null && !report.isBlank()) return report.replace("План остановлен: ", "").strip();
        if (report == null || report.isBlank()) return "";
        if (!actions.isEmpty() && CompanionMoveCommands.moves(actions.getFirst())) return speakable(report.replace("План остановлен: ", ""));
        if (actions.size() == 1 && "store_items".equals(actions.getFirst().type())
                && actions.getFirst().location().startsWith(CompanionContainers.MARKER))
            return speakable(report.replaceFirst("^План остановлен: ", ""));
        if (actions.size() == 1 && java.util.Set.of("survey_terrain", "recall_landmark", "guide_landmark", "guide_death", "find_cave_exit", "row_boat", "eat_food", "drop_items").contains(actions.getFirst().type()))
            // A boat made for the crossing answers with its craft: the recipe chain and the whole bag are not read out.
            return report.replace("План остановлен: ", "").split(" Цепочка:| В сумке:", 2)[0].strip();
        // The guitar's answer is the server's own line, built from the recording that really started: it names that recording by
        // its mood number and its file name, and nothing else. Said as it is, not through the generic step summary.
        if (actions.stream().allMatch(action -> "campfire_song".equals(action.type()))) return speakable(report);
        // A leaf order answers with what it brought; the step that wears the shears at its end is bookkeeping, not the answer.
        if (isLeafOrder(actions)) return leafReport(actions, report);
        // The equip step of a plan is bookkeeping too: «Уже экипирован» answers a standalone order, not a plan that did other work.
        // With nothing else done than a part given up, the hand that took the tool is the only thing that happened: it is said.
        if (actions.size() > 1 && !onlyEquipmentHappened(report)) report = withoutEquipmentLines(report);
        if (actions.size() == 1 && "pet_location".equals(actions.getFirst().type()))
            return report.replace("План остановлен: ", "").strip();
        String skipped = "";
        int marker = report.lastIndexOf(SKIPPED_PREFIX);
        if (marker >= 0 && (marker == 0 || report.charAt(marker - 1) == '\n')) {
            skipped = report.substring(marker + SKIPPED_PREFIX.length()).trim();
            report = report.substring(0, marker).trim();
        }
        String failed = actions.stream().anyMatch(CompanionDialogue::isGoalAction) ? "" : failedParts(report);
        if (!failed.isEmpty()) {
            // What really happened besides the parts given up: the tool taken in hand after them, when that is all there was.
            String did = speakable(String.join("\n", equipmentLines(report)));
            String lead = did.isEmpty() ? "" : did + " ";
            // Parts given up while the rest went on: the player hears what was not made and why, once, not the steps that went with it.
            if (!report.contains("План остановлен:")) return did.isEmpty() ? "Остальное сделал. " + failed : lead + failed;
            // The plan stopped on the last part given up (same reason on the line before the stop): it is one «Не вышло», said once.
            if (stoppedOnLastPart(report)) return lead + failed;
            String lower = report.toLowerCase(java.util.Locale.ROOT);
            String stopped = summarizeSteps(actions, report);
            return lead + (lower.contains("отменён") || lower.contains("остановки") ? stopped : stopped + " " + failed);
        }
        String spoken = summarizeSteps(actions, report);
        // Unstarted steps remain visible in Tasks. Reading them aloud turns one problem into a roll call.
        return spoken.isBlank() && !skipped.isEmpty() ? "Пока получилось выполнить только часть поручения." : spoken;
    }

    /** Whether the plan is only a leaf order and its bookkeeping (the shears at its end, the bag check). */
    private static boolean isLeafOrder(List<PlannedAction> actions) {
        boolean leaf = false;
        for (PlannedAction action : actions) {
            if ("obtain_item".equals(action.type()) && dev.aicompanion.entity.CompanionLeaves.isFamily(action.item())) leaf = true;
            else if (!isBookkeeping(action)) return false;
        }
        return leaf;
    }

    private static boolean isBookkeeping(PlannedAction action) {
        return "equip_item".equals(action.type()) || "unequip_item".equals(action.type()) || "verify_item".equals(action.type());
    }

    /**
     * What a leaf order brought: the count that really landed in the bag, not the step that wore the shears. The bag check's
     * own line («Готово: «…» у меня, N шт.») is what the bag holds after the order — carried and gathered together, so ten
     * carried and six cut answer for sixteen of sixteen, and an order the bag already met answers with that count alone.
     * A part of the count is said with it («Собрал 6 из 16 — больше рядом нет»), and an order short of what the bag holds names
     * that count («У меня 15 из 16 — рядом листвы не вижу»): the numbers are never hidden behind a flat refusal.
     */
    private static String leafReport(List<PlannedAction> actions, String report) {
        int requested = requestedLeaves(actions);
        int got = 0;
        String tail = "";
        var gather = Pattern.compile("Собрал: «[^»]*», (\\d+) шт\\.").matcher(report);
        while (gather.find()) got += Integer.parseInt(gather.group(1));
        var partial = Pattern.compile("Собрал «[^»]*»: (\\d+) из (\\d+), ([^.]*)\\.").matcher(report);
        while (partial.find()) { got += Integer.parseInt(partial.group(1)); tail = partial.group(3); }
        var checked = Pattern.compile("Готово: «[^»]*» у меня, (\\d+) шт\\.").matcher(report);
        String bagLine = null;
        int inBag = 0;
        while (checked.find()) {
            int held = Integer.parseInt(checked.group(1));
            if (held >= inBag) { inBag = held; bagLine = checked.group(); }
        }
        if (got > 0) {
            int total = Math.max(got, inBag);
            if (requested <= 0 || total >= requested) return "Собрал " + total + " " + CompanionStepReport.leavesWord(total) + ".";
            return "Собрал " + total + " из " + requested + (tail.isEmpty() ? "" : " — " + tail) + ".";
        }
        if (bagLine != null) return bagLine;
        // An order short of its count answers with what the bag holds, as the refusal itself named it.
        String failure = dev.aicompanion.CompanionFailureMessages.primary(report);
        if (COUNTED_REFUSAL.matcher(failure).find()) return speakable(failure);
        if (report.contains("даже со столбом")) return "До листвы не достану даже со столбом.";
        if (report.contains("До листвы не достану")) return "До листвы не достану — дай земли.";
        if (report.contains("Рядом листвы не вижу")) return "Рядом листвы не вижу.";
        if (failure.contains("не нашёл") || failure.contains("не вижу")) return "Листвы рядом не нашёл.";
        return report.contains("План остановлен:") ? speakable(failure) : "Листвы рядом не нашёл.";
    }

    /** «У меня 15 из 16 — …»: a refusal that already carries the count of the order and what the bag holds. */
    private static final Pattern COUNTED_REFUSAL = Pattern.compile("^У меня \\d+ из \\d+ — ");
    /** «Не хватает «Уголь»: нужно ещё 4, у меня 1.»: what a craft that became «добудь» lacked and how many are still to get (CompanionPlanRunner.lackLine). */
    private static final Pattern LACK = Pattern.compile("^Не хватает(?: (?:брёвен|булыжника|«[^»]+»)(?:: нужно ещё \\d+(?:, у меня \\d+)?)?|" + CompanionCraftStock.LIST + ")\\.");
    /** The craft's own refusal inside a chain, with the item it lacked named: «Не могу сделать «Факел»: не хватает «Уголь».» */
    private static final Pattern CRAFT_LACK = Pattern.compile("^Не могу сделать «[^»]+»: (?:для него нужен верстак, а )?не хватает «[^»]+»\\.");
    /** The general lines that say nothing more than the lack itself does. */
    static final List<String> GENERAL = List.of("На всё пока не хватает материалов.", "Пока не хватает материалов, чтобы закончить.", "С этим пока не справился.");

    /** The count the leaf order asked for; 0 when it asked for everything carried. A long order is carried in steps of a stack, its last step the whole count. */
    private static int requestedLeaves(List<PlannedAction> actions) {
        return actions.stream().filter(action -> "obtain_item".equals(action.type()) && dev.aicompanion.entity.CompanionLeaves.isFamily(action.item()))
                .mapToInt(PlannedAction::count).max().orElse(0);
    }

    /** The success lines of an equip step: «Уже экипирован», «Взял в правую руку», «Надел», «Убрал в сумку». */
    private static boolean isEquipmentLine(String line) {
        return line.startsWith("Уже экипирован: ") || line.startsWith("Взял в ") || line.startsWith("Надел: ") || line.startsWith("Убрал в сумку: ");
    }

    private static List<String> equipmentLines(String report) {
        return java.util.Arrays.stream(report.split("\n")).filter(CompanionDialogue::isEquipmentLine).toList();
    }

    /**
     * Whether nothing but the hand taking a tool happened after a part was given up: every other line is a part given up, a stop
     * or a step not started. Such a plan says the tool it took — the one thing that came of it — instead of leaving it out.
     */
    private static boolean onlyEquipmentHappened(String report) {
        boolean equipment = false, gaveUp = false;
        for (String line : report.split("\n")) {
            if (line.isBlank()) continue;
            if (isEquipmentLine(line)) { equipment = true; continue; }
            if (!line.startsWith(PARTIAL_PREFIX) && !line.startsWith("План остановлен:") && !line.startsWith(SKIPPED_PREFIX)) return false;
            gaveUp = true;
        }
        return equipment && gaveUp;
    }

    private static String withoutEquipmentLines(String report) {
        return java.util.Arrays.stream(report.split("\n"))
                .filter(line -> !isEquipmentLine(line))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private static boolean stoppedOnLastPart(String report) {
        String[] lines = report.split("\n");
        for (int i = lines.length - 1; i > 0; i--) {
            if (!lines[i].startsWith("План остановлен:")) continue;
            String part = lines[i - 1];
            String rest = part.startsWith(PARTIAL_PREFIX) ? part.substring(PARTIAL_PREFIX.length()) : "";
            int end = rest.startsWith("«") ? rest.indexOf("»: ") : -1;
            return end > 0 && rest.substring(end + 3).strip().equals(lines[i].substring("План остановлен:".length()).strip());
        }
        return false;
    }

    /** «Не вышло: «A», «B» — причина.» from the give-up lines of the report; empty if there are none. */
    private static String failedParts(String report) {
        List<String> names = new java.util.ArrayList<>(), whys = new java.util.ArrayList<>();
        for (String line : report.split("\n")) {
            if (!line.startsWith(PARTIAL_PREFIX)) continue;
            String rest = dev.aicompanion.entity.CompanionLookAround.without(line.substring(PARTIAL_PREFIX.length()));
            int end = rest.startsWith("«") ? rest.indexOf("»: ") : -1;
            if (end > 0) { String name = rest.substring(0, end + 1); if (!names.contains(name)) names.add(name); rest = rest.substring(end + 3); }
            // Only ore digging speaks of ore: an unsafe route to it is said as ore out of reach, not as a lost way (game 27.10).
            String why = dev.aicompanion.CompanionFailureMessages.explain(rest.contains("руд") ? "mine_ore" : "", rest);
            // The engine's own words for a reason that has no kind (a planner's refusal, «Два раза подряд ничего не прибавилось.»), if short.
            String own = dev.aicompanion.CompanionFailureMessages.primary(rest);
            if (dev.aicompanion.CompanionFailureMessages.kind(rest) == dev.aicompanion.CompanionFailureMessages.Kind.OTHER && !own.isEmpty() && own.length() <= 100) why = own;
            // What a craft lacked is the reason as the runner wrote it.
            var lack = LACK.matcher(rest);
            if (lack.find()) why = lack.group();
            // Two reasons at most: four parts with three reasons ran over two hundred characters.
            if (!whys.contains(why = speakable(why)) && whys.size() < 2) whys.add(why);
        }
        if (whys.isEmpty()) return "";
        if (names.isEmpty()) return "Часть не вышла: " + String.join(" ", whys);
        // A reason that carries a dash of its own («У меня 15 из 16 — рядом листвы не вижу») takes a comma after the part:
        // one dash in a sentence, not two (round 3).
        // A list of what is lacked keeps its own dashes: they join a thing to its number.
        String why = whys.stream().map(one -> one.startsWith("Не хватает: ") ? one : one.replace(" — ", ", ")).collect(java.util.stream.Collectors.joining(" "));
        return "Не вышло: " + String.join(", ", names) + " — " + Character.toLowerCase(why.charAt(0)) + why.substring(1);
    }

    /** The lines a pickup step wrote: what was taken, or what really lies around instead (its honest answer). */
    private static boolean isPickUpLine(String line) {
        return line.startsWith("Подобрал ") || line.startsWith("Не достал ") || line.startsWith("Не смог подобрать ")
                || line.startsWith("Не успел подобрать ") || line.startsWith("Рядом нет ") || line.contains("Лежит рядом:");
    }

    /** How the refusals of the sorting itself begin (CompanionSorting); any other stop of a plan with sorting in it goes the usual way. */
    private static final List<String> SORT_OWN = List.of("Рядом с тобой сундуков", "Не смог дойти до", "Не получилось разложить", "Сумка забита, сначала", "Пропустил",
            "Не успел закончить работу");

    /** The reply of a goal order is said whole: its summary names what he cannot yet, and a cut sentence would not. */
    private static boolean isGoalAction(PlannedAction action) {
        return action.type().startsWith("goal_") || "pursue_goal".equals(action.type());
    }

    static String summarizeSteps(List<PlannedAction> actions, String report) {
        if (report.isBlank()) return "";
        if (actions.stream().anyMatch(CompanionDialogue::isGoalAction)) return report.replace("План остановлен: ", "");
        // «Подбери» says its own facts: what was taken, or what really lies around instead (the honest answer). A plan
        // that goes on after the pickup keeps them, said before the rest: the player hears both, not the last step alone.
        if (actions.stream().anyMatch(action -> "pick_up".equals(action.type()))) {
            List<String> picked = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
            for (String line : report.split("\n")) {
                if (line.startsWith("План остановлен: ")) line = line.substring("План остановлен: ".length());
                (isPickUpLine(line) ? picked : rest).add(line);
            }
            String said = speakable(String.join("\n", picked));
            List<PlannedAction> later = actions.stream().filter(action -> !"pick_up".equals(action.type())).toList();
            String tail = later.isEmpty() ? "" : summarizeSteps(later, String.join("\n", rest));
            // A step that says nothing by itself («подождать») still has its own line in the report: it is said.
            if (tail.isBlank() && !later.isEmpty()) tail = speakable(String.join("\n", rest));
            return (said + " " + tail).strip();
        }
        String lower = report.toLowerCase(java.util.Locale.ROOT);
        boolean building = actions.stream().anyMatch(action -> "build_house".equals(action.type()));
        if (building && report.contains(CompanionBuildPlacement.PAUSED)) return "Окей, стройка пока на паузе.";
        if (lower.contains("такое поручение уже выполняется")) return "Я уже занимаюсь этим поручением.";
        boolean sorting = actions.stream().anyMatch(action -> "sort_chests".equals(action.type()));
        // A stop in the middle of sorting: the server's note that things are in his bag is part of the answer (game rule: nothing lost silently).
        if (sorting && lower.contains("работа прервана")) return "Ладно, остановился." + (lower.contains("в сумке") ? " Часть вещей у меня в сумке." : "");
        if (lower.contains("отменён") || lower.contains("остановки")) return "Ладно, остановился.";
        int stoppedAt = report.lastIndexOf("План остановлен:");
        // A haul whose way back failed: the things are home all the same, and both are said.
        if (stoppedAt >= 0 && actions.stream().anyMatch(action -> "come".equals(action.type())) && actions.stream().anyMatch(action -> "home".equals(action.location()))) {
            var stored = report.substring(0, stoppedAt).lines().filter(line -> line.startsWith("Сложил ")).findFirst();
            if (stored.isPresent()) return stored.get().strip() + " А вернуться не вышло: " + dev.aicompanion.CompanionFailureMessages.primary(report.substring(stoppedAt));
        }
        String last = stoppedAt >= 0 ? report.substring(stoppedAt) : report.substring(report.lastIndexOf('\n') + 1);
        // Smelting can finish even when someone else took part of the product. Keep the counts and that reason together.
        String lastLine = last.lines().findFirst().orElse("");
        if (lastLine.contains("Остальное забрали из печи до меня.")
                && actions.stream().anyMatch(action -> "smelt_items".equals(action.type()) || "collect_smelt".equals(action.type()))) {
            String receipt = dev.aicompanion.CompanionFailureMessages.primary(lastLine);
            if (receipt.startsWith("Переплавил ")) return speakable(receipt);
        }
        // «Всё» cut short part way: how much is smelt and how much is left, with the server's own reason beside it. With nothing
        // smelt there is no count, and the reason is said below.
        var tally = Pattern.compile("Переплавил всего \\d+ из \\d+[^.]*\\.(?: \\d+ ушло на растопку\\.)?").matcher(lastLine);
        if (tally.find()) {
            String receipt = dev.aicompanion.CompanionFailureMessages.primary(lastLine);
            // The smelt's own report starts with the count and goes on with why; any other starts with why.
            return speakable(receipt.startsWith("Переплавил всего ") ? receipt : receipt.split("(?<=[.!?]) ", 2)[0] + " " + tally.group());
        }
        // Sorting words its own refusals («Рядом с тобой сундуков не вижу.», «…Что не разложил — у меня в сумке.»): they are said as they are; the raw line of another step of the plan is not.
        if (sorting && last.contains("План остановлен:")) {
            String own = last.substring(last.indexOf("План остановлен:") + "План остановлен:".length()).strip();
            if (SORT_OWN.stream().anyMatch(own::startsWith)) return own;
        }
        if (last.contains("План остановлен:")) {
            String failure = dev.aicompanion.CompanionFailureMessages.primary(last);
            // What a craft lacked comes first, then the engine's own reason unless that is a general line or its fallback about the crafted item.
            var lack = LACK.matcher(failure);
            if (lack.find()) {
                String reason = failure.substring(lack.end()).strip();
                String why = reason.isEmpty() || reason.startsWith("Не знаю, ") ? "" : summarizeSteps(actions, "План остановлен: " + reason);
                return GENERAL.contains(why) || CRAFT_LACK.matcher(why).find() ? lack.group() : (lack.group() + " " + why).strip();
            }
            // «Погоди, доделаю …» names the work that turned the order away: the lines below would say «не нашёл камня» while he digs it.
            if (failure.startsWith("Погоди, ")) return speakable(failure);
            // A hand-over with nothing to give is said as it is: «нет дерева» below reads as a felling that found no tree.
            if (!actions.isEmpty() && "give_items".equals(actions.getLast().type()) && (failure.startsWith("У меня нет ") || failure.startsWith("Лишнего "))) return speakable(failure);
            // A withdrawal says why the items stayed where they were. A zero in the work receipt is not a spoken confirmation.
            if (actions.size() == 1 && "take_items".equals(actions.getFirst().type()))
                return speakable(failure.replaceFirst("^Забрал 0 (?:из \\d+|предметов)\\. ", ""));
            if (failure.startsWith("Ты разбираешь дом,")) return cleanReply(failure);
            // Keep the building, progress, shopping list and resume instruction together, even over the short speech limit.
            if (building && (failure.startsWith("Построил всё, что смог: ") || failure.startsWith("Не могу подойти к оставшимся блокам дома") || failure.startsWith("Простой дом 5×5 у нас уже стоит")))
                return cleanReply(failure);
            // The End portal's eyes: how many he put in and how many are missing is the answer, not «не хватает материалов».
            if (actions.stream().anyMatch(action -> "open_end_portal".equals(action.type()))) return speakable(failure);
            // The hunt's and the grindstone's lines are written for the player and said whole: a longer one was heard as «не справился» (game 03.12).
            if (actions.stream().anyMatch(action -> "hunt_mobs".equals(action.type())) || actions.stream().anyMatch(action -> action.type().equals("repair_item") || action.type().equals("disenchant_item"))
                    && (failure.contains("чар") || actions.stream().allMatch(action -> action.type().equals("repair_item") || action.type().equals("disenchant_item")))) return speakable(failure);
            // What the smithing table lacks is the answer, not «не хватает материалов».
            if (failure.contains("кузнечн") || actions.stream().anyMatch(action -> "upgrade_gear".equals(action.type()))) return speakable(failure);
            if (actions.size() == 1 && dev.aicompanion.entity.CompanionPet.forTamingAction(actions.getFirst().type()) != null)
                return speakable(failure);
            // A pen or a breeding order says its own facts (what stands, who is inside, what is missing), not a general excuse.
            if (actions.stream().anyMatch(action -> "build_pen".equals(action.type()) || "breed_animals".equals(action.type()) || "scout_traders".equals(action.type()) || "trade_items".equals(action.type()))) return speakable(failure);
            // The stairs for the player say why not and what to do about it.
            if (actions.stream().anyMatch(action -> dev.aicompanion.entity.CompanionLift.ACTION.equals(action.type()))) return speakable(failure);
            // A field sown in part says its count first: the materials and wood lines below would take its reason for the whole answer.
            if (failure.startsWith("Посадил ") && actions.stream().anyMatch(action -> "farm_crops".equals(action.type()))) return speakable(failure);
            // «Всю руду» names no kind: the last one that gave nothing is not the whole answer.
            if (CompanionOreReport.toldByKind(actions, report) && failure.startsWith("Добыл 0 блоков «")) return CompanionOreReport.ofAll(report);
            String partial = partialGather(actions, report, failure);
            if (partial != null) return partial;
            if (failure.contains(dev.aicompanion.entity.CompanionLookAround.SEARCHED) || failure.contains("лёд растает")) return speakable(failure);
            if (failure.contains("Для подъёма не хватает земли")) return "До верхушки без опоры не достану. Дай мне немного земли.";
            if (failure.contains("сумке нет места") || failure.contains("сумка заполнена")) return "Бля, сумка забита. Нужно освободить место.";
            // A place that would not take a thing («…безопасное место…», «…не хватает свободного места»): said as the place,
            // before the materials line its «не хватает» would otherwise take.
            if (dev.aicompanion.CompanionFailureMessages.kind(failure) == dev.aicompanion.CompanionFailureMessages.Kind.PLACE)
                return dev.aicompanion.CompanionFailureMessages.explain(actions.isEmpty() ? "" : actions.getFirst().type(), failure);
            // A bench with no wood for a new one says the bench, not the materials its «не хватает» would name.
            if (dev.aicompanion.CompanionFailureMessages.benchWithoutWood(failure))
                return dev.aicompanion.CompanionFailureMessages.explain(actions.isEmpty() ? "" : actions.getFirst().type(), failure);
            // A craft inside a chain that names what it lacked says so; a bare «не хватает материалов» stays the general line.
            if (CRAFT_LACK.matcher(failure).find()) return speakable(failure);
            if (failure.contains("недостаточно") || failure.contains("не хватает") || failure.contains("Не хватает")) return "На всё пока не хватает материалов.";
            if (failure.contains("дерев") || failure.contains("брёвен")) return CompanionStepReport.woodCutShort(actions, report) + "Доступного дерева больше не нашёл. Давай поищем в другом месте.";
            // The farm's own words carry what is missing and why: no water, no seeds, no ripe crops.
            if (actions.stream().anyMatch(action -> "farm_crops".equals(action.type()) || "harvest_crops".equals(action.type()) || "use_bone_meal".equals(action.type()))) return speakable(failure);
            // The engine's own words for a reason that has no kind, if short, as in failedParts (game 29.10: «Не нашёл ровную свободную
            // площадку 7×7 рядом…» for a house was heard as «С этим пока не справился»): its first line, spoken without IDs or
            // coordinates; a receipt with Latin letters besides known item IDs («предмета «sword»», an unknown ID) is not said.
            String first = failure.lines().findFirst().orElse(""), own = speakable(first);
            String raw = ID.matcher(first).replaceAll(id -> itemName(id.group()).equals(id.group()) ? java.util.regex.Matcher.quoteReplacement(id.group()) : "");
            if (dev.aicompanion.CompanionFailureMessages.kind(first) == dev.aicompanion.CompanionFailureMessages.Kind.OTHER && !own.isEmpty()
                    && own.length() <= 100 && !raw.matches("(?s).*[A-Za-z].*")) return Character.toUpperCase(own.charAt(0)) + own.substring(1);
            return dev.aicompanion.CompanionFailureMessages.explain(actions.isEmpty() ? "" : actions.getFirst().type(), failure);
        }
        if (building && report.contains("Починил дом 5×5")) return "Починил дом 5×5: чего не хватало, вернул на место.";
        var crafted = actions.stream().filter(action -> "craft_item".equals(action.type())).toList();
        if (building && report.lines().anyMatch(line -> line.startsWith("Построил: ") || line.startsWith("Дом готов.")
                || line.equals("Дом построен."))) return dev.aicompanion.entity.CompanionVillageBuildings.ready(report) + ", заебись! Пойдём посмотрим.";
        String refused = CompanionStepReport.refusedCrafts(actions, report, CompanionDialogue::summarizeSteps);
        if (refused != null) return refused;
        // Made and handed over: «посмотри в сумке» would send the player to a bag the things already left (PR #29, the armour order).
        if (!crafted.isEmpty() && actions.stream().anyMatch(action -> "give_items".equals(action.type()) || "give_wood".equals(action.type())))
            return actions.stream().anyMatch(action -> "equip_item".equals(action.type())) ? "Готово: сделал, своё надел, твоё отдал." : "Готово, сделал и отдал тебе.";
        long tools = crafted.stream().filter(action -> action.item().matches(".*_(sword|pickaxe|axe|shovel|hoe)")).count();
        if (tools > 1) return "Готово, инструменты сделал.";
        if (!crafted.isEmpty()) {
            // A craft of «всё» tells its numbers (CompanionWholeStock).
            String every = CompanionWholeStockOrder.told(report);
            if (!every.isEmpty()) return speakable(every);
            String item = crafted.getLast().item();
            if (item.endsWith("crafting_table")) return "Верстак готов.";
            if (item.endsWith("_sword")) return "Меч готов.";
            if (item.endsWith("_pickaxe")) return "Кирка готова.";
            return "Готово, сделал. Можешь посмотреть в сумке.";
        }
        // «Портал готов» or «Рядом уже есть портал», as the server says it.
        if (actions.stream().anyMatch(action -> "build_portal".equals(action.type()))) return speakable(last);
        if (actions.stream().anyMatch(action -> "obtain_item".equals(action.type()) || "give_items".equals(action.type()) && action.count() < 0)) return speakable(last);
        if (actions.stream().anyMatch(action -> "hunt_animals".equals(action.type()))) {
            String got = CompanionStepReport.hunted(report), of = CompanionStepReport.huntedOf(actions, report);
            boolean cooked = actions.stream().anyMatch(action -> "smelt_items".equals(action.type()));
            return (got.isEmpty() ? "С охотой закончил" : (of.isEmpty() ? "Готово, добыл " : "Добыл ") + got + of) + (cooked ? " и пожарил мясо." : ".");
        }
        if (actions.stream().anyMatch(action -> "smelt_items".equals(action.type()))) {
            // Raw material that was its own fuel is part of what became of his «всё»: said, not only written in the report.
            // So is a thing of his «всё» he had none of, the others smelted.
            var said = Pattern.compile("\\d+ ушло на растопку\\.|У меня нет (?:«[^»]*» для печи|сырого мяса, жарить нечего)\\.").matcher(report);
            return "Готово, переплавил и забрал из печи." + said.results().map(found -> " " + found.group()).distinct().collect(java.util.stream.Collectors.joining());
        }
        // Game log 22.10: «+1 «Рудное железо»» after every order sounded like a machine. A friend says what he dug.
        if (actions.stream().anyMatch(action -> "mine_ore".equals(action.type()))) return CompanionOreReport.ofAll(report);
        if (actions.stream().anyMatch(action -> "gather_wood".equals(action.type()))) {
            int logs = CompanionStepReport.felled(report);
            return logs > 0 ? "Набрал " + CompanionStepReport.logs(logs) + ". Возвращаюсь." : "С деревом закончил, возвращаюсь.";
        }
        if (actions.stream().anyMatch(action -> "gather_dirt".equals(action.type()))) return "Землю накопал, возвращаюсь.";
        if (actions.stream().anyMatch(action -> "gather_loose".equals(action.type()))) {
            // The order is met only when that many of the item are in the bag, so the ordered counts are what he dug; a large one is several steps.
            var dug = new java.util.LinkedHashMap<String, Integer>();
            for (var action : actions) if ("gather_loose".equals(action.type())) dug.merge(looseGenitive(action), action.count(), Integer::sum);
            return "Готово, накопал " + dug.entrySet().stream().map(of -> of.getKey() + ": " + of.getValue()).collect(java.util.stream.Collectors.joining(", ")) + ". Возвращаюсь.";
        }
        if (actions.stream().anyMatch(action -> "gather_stone".equals(action.type()))) {
            int stone = Pattern.compile("Добыл (\\d+) блоков камня").matcher(report).results().mapToInt(match -> Integer.parseInt(match.group(1))).sum();
            return (stone > 0 ? "Готово, накопал камня: " + stone + "." : "Камень добыл, он у меня.")
                    + (report.contains("наверх пока не выбрался") ? " Я пока внизу, на своей лестнице." : "");
        }
        if (actions.stream().anyMatch(action -> "sort_chests".equals(action.type()))) return last.strip();
        if (actions.stream().anyMatch(action -> "store_items".equals(action.type()))) return storedReply(actions, actions.stream().anyMatch(step -> "home".equals(step.location())) ? report
                // The store's own line: a step after it («…и иди ко мне») has the last one.
                : report.lines().filter(line -> line.startsWith("Сложил ") || line.contains("Лишних вещей")).reduce((first, then) -> then).orElse(last));
        // «Всё» of one thing is told with its number and what stayed, several things each by name.
        String several = CompanionWholeStockOrder.told(actions, report, CompanionDialogue::itemName);
        if (!several.isEmpty()) return speakable(several);
        if (actions.stream().anyMatch(action -> "take_items".equals(action.type()) && action.count() == PlannedAction.ALL_CARRIED)) return speakable(last);
        if (actions.stream().anyMatch(action -> "take_items".equals(action.type()))) return "Забрал вещи, они у меня в сумке.";
        if (actions.stream().anyMatch(action -> "place_block".equals(action.type()) && "minecraft:chest".equals(action.item()))) {
            int placed = Pattern.compile("Поставил сундуков: (\\d+)").matcher(report).results().mapToInt(match -> Integer.parseInt(match.group(1))).sum();
            return placed > 0 ? "Готово, сундуков поставлено: " + placed + "." : speakable(last);
        }
        if (actions.stream().anyMatch(action -> "come".equals(action.type()))) return speakable(last);
        if (actions.stream().anyMatch(action -> "hunt_mobs".equals(action.type()))) return speakable(last);
        if (actions.stream().allMatch(action -> List.of("follow", "wait", "protect", "stop_protect", "wander", "campfire_song").contains(action.type()))) return "";
        return speakable(last);
    }

    /** «Добыл 1 из 5» for ore or stone, said like a person: how many, of how many, and the plain reason. */
    /** The outcome of a store order, in the words of the container it named. */
    private static String storedReply(List<PlannedAction> actions, String last) {
        if (last.startsWith("Сложил дома ") || actions.stream().anyMatch(step -> "home".equals(step.location()))) return speakable(last);
        String place = actions.stream().filter(action -> "store_items".equals(action.type())).findFirst().orElseThrow().location();
        String kept = last.contains(" Нужное для цели") ? last.substring(last.indexOf(" Нужное для цели")) : "";
        return (last.contains("Лишних вещей") ? "Лишних вещей для " + CompanionContainers.nameOf(place) + " сейчас нет." : "Сложил вещи " + CompanionContainers.into(place) + ".") + kept;
    }

    private static String partialGather(List<PlannedAction> actions, String report, String failure) {
        String last = CompanionStepReport.whole(actions, report, failure);
        if (actions.stream().anyMatch(action -> "hunt_animals".equals(action.type()))
                && (last.contains(dev.aicompanion.entity.CompanionWork.NOTHING_HUNTED) || !CompanionStepReport.hunted(last).isEmpty())) {
            String got = CompanionStepReport.hunted(report);
            String why = last.contains(dev.aicompanion.entity.CompanionGame.PENNED) ? "остальные в загоне. Открой калитку, если их можно брать" : last.contains("детёныш") ? "остальные — детёныши"
                    : last.contains("чьи-то") ? "остальные чьи-то, с именем или на поводке" : last.contains("не нашёл пути") ? "до остальных не добраться" : "больше рядом не нашёл";
            return got.isEmpty() ? "Никого не добыл — " + why + "." : "Добыл только " + got + " — " + why + ".";
        }
        // Broken but not picked up (CompanionOreMining.finishOre): never «накопал».
        if (last.contains("Выпавшее не достал")) return "Руду сломал, но выпавшее не достал.";
        var loose = actions.stream().filter(action -> "gather_loose".equals(action.type())).findFirst();
        if (loose.isPresent() && CompanionPlanCodec.FLINT.equals(loose.get().item())) {
            var dropped = Pattern.compile("Выпало (\\d+) из (\\d+) кремня(?:: (.*))?").matcher(last);
            if (dropped.find()) {
                String why = dropped.group(3) == null || dropped.group(3).isBlank() ? "." : ": " + dropped.group(3).strip();
                return dropped.group(1).equals("0") ? "Кремень так и не выпал" + why
                        : "Кремня выпало только " + dropped.group(1) + " из " + dropped.group(2) + why;
            }
        }
        if (loose.isPresent() && last.contains(looseGenitive(loose.get()))) {
            var found = Pattern.compile("(?:Добыл|Нашёл только) (\\d+) из (\\d+)").matcher(last);
            if (found.find()) return found.group(1).equals("0")
                    ? "Не добыл " + looseGenitive(loose.get()) + " — не нашёл открытого безопасного участка рядом."
                    : "Накопал только " + found.group(1) + " из " + found.group(2) + " " + looseGenitive(loose.get()) + " — больше безопасного участка рядом не нашёл.";
        }
        // An order for all has no «из»: it fails short of the whole only with nothing mined.
        var counts = Pattern.compile("Добыл (?:(\\d+) из (\\d+)|0 (?=блоков «))").matcher(last);
        if (!counts.find()) return null;
        String got = counts.group(1) == null ? "0" : counts.group(1), wanted = counts.group(2);
        var ore = actions.stream().filter(action -> "mine_ore".equals(action.type())).findFirst();
        // obtain_item expands on the server. The original request may only mention armour, while its failed step mined ore.
        if (last.contains("руд")) {
            // The ore the failed step names first: with two ore steps the first of the plan may not be the one that stopped.
            var kind = java.util.Arrays.stream(dev.aicompanion.entity.CompanionOre.Kind.values())
                    .filter(value -> last.contains("«" + value.oreName + "»")).findFirst()
                    .orElse(ore.isPresent() ? dev.aicompanion.entity.CompanionOre.Kind.of(ore.get().item()) : null);
            String what = kind == null ? "руды" : kind.genitive;
            String why = CompanionOreReport.why(last, kind), other = CompanionStepReport.otherOre(actions, report, kind);
            if (!got.equals("0")) return (other.isEmpty() ? "Накопал только " : other + ", а " + what + " только ") + got + " из " + wanted + " — " + why + ".";
            // Nothing got: «у остальной» of a spring would speak of an «остальное» there is none of.
            return (other.isEmpty() ? "" : other + ". ") + (why.startsWith("больше") ? "Не нашёл " + what + " поблизости." : "Руду нашёл, но " + why.replace("у остальной рядом родник, а", "рядом родник, а") + ".");
        }
        if (actions.stream().anyMatch(action -> "gather_stone".equals(action.type())) && last.contains("камн"))
            return got.equals("0") ? "Камня не добыл — не нашёл, как безопасно к нему подобраться." : "Накопал только " + got + " из " + wanted + " камня — больше безопасного камня рядом не нашёл.";
        return null;
    }

    /** «песок» for an ordered loose item; the plan codec allows nothing else for gather_loose. */
    private static String looseWord(PlannedAction action) {
        if (CompanionPlanCodec.FLINT.equals(action.item())) return "кремень";
        var ground = dev.aicompanion.entity.CompanionGround.of(action.item());
        return ground == null ? "сыпучие блоки" : ground.accusative();
    }

    static String looseGenitive(PlannedAction action) {
        if (CompanionPlanCodec.FLINT.equals(action.item())) return "кремня";
        var ground = dev.aicompanion.entity.CompanionGround.of(action.item());
        return ground == null ? "сыпучих блоков" : ground.genitive();
    }

    static String blocks(int count) {
        int last = count % 10, tens = count % 100;
        return count + (last == 1 && tens != 11 ? " блок" : last >= 2 && last <= 4 && (tens < 12 || tens > 14) ? " блока" : " блоков");
    }

    /** Fewer flints than ordered: a craft made of flint cannot go on, and its own failure would hide the honest flint report. */
    private static boolean needsMissingFlint(PlannedAction gather, PlannedAction next) {
        return CompanionPlanCodec.FLINT.equals(gather.item()) && java.util.Set.of("minecraft:flint_and_steel", "minecraft:arrow", "minecraft:fletching_table").contains(next.item());
    }

    public static boolean continueAfterPartialGather(PlannedAction action, List<PlannedAction> later, boolean success) {
        return continueAfterPartialGather(action, later, success, "");
    }

    public static boolean continueAfterPartialGather(PlannedAction action, List<PlannedAction> later, boolean success, String report) {
        return success || (("gather_wood".equals(action.type()) || "gather_dirt".equals(action.type()) || "gather_loose".equals(action.type()))
                && !later.isEmpty() && "craft_item".equals(later.getFirst().type()) && !needsMissingFlint(action, later.getFirst()))
                // Fewer animals than asked: what was taken still goes into the furnace. Nothing taken: the hunt's own reason is
                // the answer (game log 22.10: «У меня нет сырого мяса, жарить нечего» hid «nobody within reach»).
                || "hunt_animals".equals(action.type()) && !later.isEmpty() && "smelt_items".equals(later.getFirst().type())
                && !report.startsWith(dev.aicompanion.entity.CompanionWork.NOTHING_HUNTED);
    }
}
