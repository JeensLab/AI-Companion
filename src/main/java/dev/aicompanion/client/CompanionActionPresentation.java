package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionContainers;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The player-facing words of every plan action, in one catalog keyed by the action type: the acknowledgement said
 * before the work starts and the description of a plan step. {@link CompanionDialogue} keeps the generic formatting
 * around it, so a new or renamed action touches one table here instead of the switches that used to live in it.
 */
final class CompanionActionPresentation {
    /** Both texts of one action; null when the action has no words of its own and the default applies. */
    private record Presenter(Function<PlannedAction, String> describe, Function<List<PlannedAction>, String> acknowledge) {
        Presenter(Function<PlannedAction, String> describe) { this(describe, null); }
    }

    private static final Map<String, Presenter> PRESENTERS = catalogue();

    private CompanionActionPresentation() { }

    private static Map<String, Presenter> catalogue() {
        Map<String, Presenter> p = new HashMap<>();
        describeCatalogue(p);
        acknowledgeCatalogue(p);
        return Map.copyOf(p);
    }

    /** The description of a plan step, grouped by what he does: work, places, movement and long goals. */
    private static void describeCatalogue(Map<String, Presenter> p) {
        // Work: gathering, farming, hunting, crafting and the items in his hands.
        describe(p, "collect_smelt", action -> action.item().contains(":") ? "забрать из печи «" + CompanionDialogue.itemName(action.item()) + "»" : "забрать плавку из печи");
        describe(p, "gather_wood", action -> {
            var wood = dev.aicompanion.entity.CompanionWoodKind.of(action.item());
            return "нарубить брёвна " + (wood == null ? "" : wood.genitive() + " ") + "(" + action.count() + " шт.)";
        });
        describe(p, "gather_dirt", action -> "накопать землю (" + action.count() + " шт.)");
        describe(p, "gather_loose", action -> "накопать " + CompanionDialogue.looseWord(action) + " (" + action.count() + " шт.)");
        describe(p, "gather_stone", action -> "добыть камень (" + action.count() + " шт.)");
        describe(p, "mine_ore", action -> {
            var kind = dev.aicompanion.entity.CompanionOre.Kind.of(action.item());
            return "добыть " + (kind == null ? "руду" : kind.word) + (action.count() == PlannedAction.ALL_CARRIED ? " (всё, что вижу)" : " (" + action.count() + " бл. руды)");
        });
        describe(p, "hunt_animals", action -> {
            var game = dev.aicompanion.entity.CompanionGame.Kind.of(action.item());
            return game == null ? "поохотиться (" + action.count() + " животн.)" : "добыть " + game.count(action.count());
        });
        describe(p, "build_pen", action -> {
            if (action.item() != null && action.item().startsWith(dev.aicompanion.entity.CompanionPenHerding.INTO)) return "загнать животных в загон (до " + action.count() + ")";
            var animal = dev.aicompanion.entity.CompanionGame.Kind.of(action.item());
            return "построить загон" + (animal == null ? "" : " для " + animal.many) + " (держать до " + action.count() + ")";
        });
        describe(p, "breed_animals", action -> {
            var animal = dev.aicompanion.entity.CompanionGame.Kind.of(action.item());
            return "развести " + (animal == null ? "животных" : animal.many) + " (пар: " + action.count() + ")";
        });
        describe(p, "scout_traders", action -> "обойти торговцев и узнать их сделки");
        describe(p, "trade_items", action -> "обменяться с торговцем");
        describe(p, "farm_crops", action -> {
            var crop = dev.aicompanion.entity.CompanionCrops.Kind.of(action.item());
            return "посадить " + (crop != null ? crop.plant : "seeds".equals(action.item()) ? "все семена" : "all".equals(action.item()) ? "всё" : "культуру")
                    + (action.count() == PlannedAction.ALL_CARRIED ? " (сколько есть в сумке)" : " (грядок: " + action.count() + ")");
        });
        describe(p, "harvest_crops", action -> "собрать урожай");
        describe(p, "use_bone_meal", action -> "sapling".equals(action.item()) ? "вырастить дерево костной мукой" : "удобрить грядки костной мукой");
        describe(p, "obtain_item", action -> "добыть «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "pick_up", action -> "подобрать «" + CompanionDialogue.itemName(action.item()) + "» (до " + action.count() + " шт.)");
        describe(p, "repair_item", action -> "починить «" + dev.aicompanion.entity.CompanionGrinding.label(action.item()) + "»");
        describe(p, "disenchant_item", action -> "снять чары: «" + dev.aicompanion.entity.CompanionGrinding.label(action.item()) + "», на точиле");
        describe(p, "upgrade_gear", action -> "улучшить на кузнечном столе: " + dev.aicompanion.entity.CompanionSmithing.label(action.item()));
        describe(p, "compost_items", action -> "scrap".equals(action.item()) ? "сделать костную муку в компостере" + (action.count() > 0 ? " (" + action.count() + " шт.)" : "")
                : "положить в компостер: " + switch (action.item()) { case "saplings" -> "саженцы"; case "seeds" -> "семена"; case "leaves" -> "листву"; default -> "«" + CompanionDialogue.itemName(action.item()) + "»"; }
                + (action.count() > 0 ? " (" + action.count() + " шт.)" : ", всё"));
        describe(p, "verify_item", action -> "проверить, что «" + CompanionDialogue.itemName(action.item()) + "» у меня");
        describe(p, "fill_bucket", action -> action.count() == PlannedAction.ALL_CARRIED ? "набрать воды во все пустые вёдра" : "набрать воды в ведро (" + action.count() + " шт.)");
        describe(p, "mine_obsidian", action -> "добыть обсидиан (" + action.count() + " шт.)");
        describe(p, "gather_block", action -> "собрать «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "compost_meal", action -> "сделать костную муку в компостере (" + action.count() + " шт.)");
        describe(p, "hunt_drop", action -> "добыть с монстров «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "shear_sheep", action -> "настричь с овец «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "milk_animal", action -> "надоить молока (" + action.count() + " шт.)");
        describe(p, "collect_eggs", action -> "подобрать яйца (" + action.count() + " шт.)");
        describe(p, "harvest_hive", action -> "собрать с улья «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "scoop_block", action -> "набрать ведром «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "scoop_mob", action -> "зачерпнуть ведром «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "fish", action -> "порыбачить" + (action.count() > 0 ? " (" + action.count() + " шт.)" : ""));
        describe(p, "strip_log", action -> "обтесать топором: «" + CompanionDialogue.itemName(action.item()) + "» (" + action.count() + " шт.)");
        describe(p, "craft_item", action -> "сделать «" + CompanionDialogue.itemName(action.item()) + "»" + (action.count() == PlannedAction.ALL_CARRIED ? " из всего, что есть" : ""));
        describe(p, "equip_item", action -> "взять «" + CompanionDialogue.itemName(action.item()) + "»");
        describe(p, "unequip_item", action -> "убрать предмет из руки");
        describe(p, "brew_potions", action -> dev.aicompanion.entity.CompanionPotion.byId(action.item()) == null ? "сварить зелье"
                : "сварить зелья " + dev.aicompanion.entity.CompanionPotion.byId(action.item()).genitive() + " (" + Math.min(action.count(), 3) + " шт.)");
        describe(p, "build_golem", action -> "snow".equals(action.item()) ? "слепить снеговика" : "сделать железного голема");
        describe(p, "hunt_mobs", action -> "разобраться с монстрами");
        describe(p, "give_wood", action -> "отдать тебе дерево");
        describe(p, "drop_items", action -> "выбросить вещи");
        describe(p, CompanionSampleOrder.ACTION, action -> "принести «" + CompanionDialogue.itemName(action.item()) + "» ×" + action.count());
        describe(p, "give_items", action -> "all".equals(action.item()) ? "отдать тебе все вещи из сумки"
                : "отдать тебе " + (action.count() == PlannedAction.ALL_CARRIED ? "всё: " : "") + CompanionDialogue.gift(action.item()));
        describe(p, "smelt_items", action -> dev.aicompanion.entity.CompanionGame.ANY_MEAT.equals(action.item()) ? "пожарить мясо" : "переплавить «" + CompanionDialogue.itemName(action.item()) + "» ("
                + (action.count() <= PlannedAction.ALL_CARRIED ? "всё, что есть" : action.count() + " шт.") + ")");

        // Places: blocks, containers, home and buildings.
        describe(p, "place_block", action -> "поставить «" + CompanionDialogue.itemName(action.item()) + "»");
        describe(p, "break_block", action -> "сломать «" + CompanionDialogue.itemName(action.item()) + "»" + ("give".equals(action.slot()) ? " и отдать тебе" : ""));
        describe(p, CompanionBlockOrder.ACTION, action -> "сломать указанный блок и подобрать дроп");
        describe(p, "store_items", action -> CompanionMoveCommands.moves(action) ? "перенести вещи" : "home".equals(action.location()) ? "отнести вещи домой" : "сложить вещи " + CompanionContainers.into(action.location()));
        describe(p, "sort_chests", action -> "разложить по сундукам");
        describe(p, "take_items", action -> "забрать вещи " + CompanionContainers.from(action.location()));
        describe(p, "build_house", action -> "построить дом");
        describe(p, CompanionFoundationOrder.ACTION, CompanionFoundationOrder::title);
        describe(p, "build_portal", action -> "построить портал в Незер");
        describe(p, "open_end_portal", action -> "вставить очи в портал Края");
        describe(p, "build_cobble_gen", action -> "построить генератор булыжника");

        // Movement: travel, portals, rest and company.
        describe(p, "nether_go", action -> "сходить в Незер через портал у " + action.item());
        describe(p, "nether_back", action -> "вернуться из Незера через портал");
        describe(p, "tame_horse", action -> "найти и приручить " + dev.aicompanion.entity.CompanionMount.spoken(action.item()));
        describe(p, "ride_horse", action -> "llama".equals(action.item()) ? "взять ламу на поводок" : "сесть на " + dev.aicompanion.entity.CompanionMount.spoken(action.item()) + " и ехать за тобой");
        describe(p, "dismount_horse", action -> "слезть");
        describe(p, "come", action -> "подойти к тебе");
        describe(p, "enter_room", action -> "зайти к тебе и закрыть дверь");
        describe(p, "set_home", action -> "запомнить наш дом");
        describe(p, "remember_place", action -> "запомнить место «" + action.item() + "»");
        describe(p, "go_to_place", action -> "дойти до метки «" + action.item() + "»");
        describe(p, "enter_portal", action -> "зайти в портал");
        describe(p, "survey_terrain", action -> "осмотреть местность");
        describe(p, "sleep", action -> "лечь спать");
        describe(p, "eat_food", action -> "поесть");
        describe(p, "drink_potion", action -> "выпить зелье");
        describe(p, "recall_landmark", action -> "вспомнить, где видел находку");
        describe(p, "guide_landmark", action -> "провести к знакомому месту");
        describe(p, "guide_death", action -> "провести к месту смерти");
        describe(p, "find_cave_exit", action -> "вывести тебя из пещеры");
        describe(p, "row_boat", action -> "переплыть на лодке");
        describe(p, "walk_heading", action -> "провести тебя " + dev.aicompanion.entity.CompanionCourse.where(action.item()));
        describe(p, "follow", action -> "идти за тобой");
        describe(p, "wait", action -> "подождать");
        describe(p, "protect", action -> CompanionPostSpeech.described(action.item(), "прикрывать тебя"));
        describe(p, "stop_protect", action -> "закончить охрану");
        describe(p, "wander", action -> "прогуляться");
        describe(p, "campfire_song", action -> "сыграть на гитаре");

        // Goals: long goals, autonomy and stopping.
        describe(p, "pursue_goal", action -> {
            var book = dev.aicompanion.entity.CompanionPlaybooks.of(action.item(), action.count());
            if (book != null && "find_diamonds".equals(book.id())) return "сходить в шахту за алмазами (" + book.tier() + ")";
            return "взяться за долгую цель" + (book == null ? "" : ": " + book.title());
        });
        describe(p, "goal_pickaxes", action -> "сделать каменные кирки для вас обоих");
        describe(p, "goal_resume", action -> "продолжить сохранённую цель");
        describe(p, "goal_cancel", action -> "отменить цель");
        describe(p, "goal_defer", action -> "отложить цель");
        describe(p, "goal_status", action -> "проверить сохранённую цель");
        describe(p, "autonomy", action -> "on".equals(action.item()) ? "заняться полезными делами" : "закончить самостоятельную работу");
        describe(p, "stop", action -> "остановиться");
    }

    /** The acknowledgement said before the work starts, grouped by the same families. */
    private static void acknowledgeCatalogue(Map<String, Presenter> p) {
        // Work: gathering, farming, hunting, crafting and the items in his hands.
        acknowledge(p, "gather_dirt", actions -> "Окей, накопаю земли.");
        acknowledge(p, "gather_loose", actions -> "Ладно, возьму лопату и накопаю " + CompanionDialogue.looseWord(actions.getFirst()) + ".");
        acknowledge(p, "gather_stone", actions -> "Ладно, возьму кирку и пойду за камнем.");
        acknowledge(p, "craft_item", actions -> "Сейчас сделаю.");
        acknowledge(p, "equip_item", actions -> "Сейчас возьму.");
        acknowledge(p, "unequip_item", actions -> "Ага, уберу.");
        acknowledge(p, "hunt_mobs", actions -> "Окей, разберусь с монстрами поблизости.");
        acknowledge(p, "smelt_items", actions -> "Ага, растоплю печь.");
        acknowledge(p, "mine_ore", actions -> "Ага, возьму кирку и поищу руду.");
        acknowledge(p, "hunt_animals", actions -> "Ага, пойду поохочусь.");
        acknowledge(p, "build_pen", actions -> "Окей, займусь загоном.");
        acknowledge(p, "breed_animals", actions -> "Ага, займусь разведением.");
        acknowledge(p, "scout_traders", actions -> "Ага, схожу посмотрю, что у торговцев.");
        acknowledge(p, "trade_items", actions -> "Ага, схожу обменяюсь.");
        acknowledge(p, "farm_crops", actions -> "Ага, сделаю грядки у воды.");
        acknowledge(p, "harvest_crops", actions -> "Ага, пойду соберу урожай.");
        acknowledge(p, "use_bone_meal", actions -> "sapling".equals(actions.getFirst().item()) ? "Ага, посыплю саженец костной мукой." : "Ага, посыплю грядки костной мукой.");
        acknowledge(p, "obtain_item", actions -> dev.aicompanion.entity.CompanionLeaves.isFamily(actions.getFirst().item())
                ? "Ага, добуду " + actions.getFirst().count() + " " + CompanionStepReport.leavesWord(actions.getFirst().count()) + "."
                : "Ага, добуду.");
        acknowledge(p, "pick_up", actions -> dev.aicompanion.entity.CompanionPickUp.OWN_THINGS.equals(actions.getFirst().item()) ? "Сейчас заберу." : "Ага, подберу, что лежит рядом.");
        acknowledge(p, "repair_item", actions -> "Сейчас сложу две в одну.");
        acknowledge(p, "disenchant_item", actions -> "Ага, сниму чары на точиле.");
        acknowledge(p, "upgrade_gear", actions -> "Ага, улучшу на кузнечном столе.");
        acknowledge(p, "compost_items", actions -> "Ага, займусь компостером.");
        acknowledge(p, "brew_potions", actions -> "Ага, займусь зельем.");
        acknowledge(p, "fish", actions -> "Ага, пойду порыбачу.");

        // Places: blocks, containers, home and buildings.
        acknowledge(p, "store_items", actions -> actions.getFirst().location().startsWith(CompanionContainers.MARKER) || CompanionMoveCommands.moves(actions.getFirst())
                ? "" : "Сейчас сложу " + CompanionContainers.into(actions.getFirst().location()) + ".");
        acknowledge(p, "build_portal", actions -> "Окей, займусь порталом в Незер.");
        acknowledge(p, "open_end_portal", actions -> "Окей, вставлю очи в портал Края.");
        acknowledge(p, "build_cobble_gen", actions -> "Окей, сделаю генератор булыжника.");
        acknowledge(p, "build_golem", actions -> "snow".equals(actions.getFirst().item()) ? "Окей, слеплю снеговика." : "Окей, сделаю железного голема.");
        acknowledge(p, "place_block", actions -> "Поставлю вот тут.");
        acknowledge(p, "break_block", actions -> "Ага, сейчас сломаю.");
        acknowledge(p, "take_items", actions -> actions.size() == 1 ? "" : "Окей.");

        // Movement: travel, portals, rest and company.
        acknowledge(p, "survey_terrain", actions -> "Осмотрюсь.");
        acknowledge(p, "recall_death", actions -> "");
        acknowledge(p, "sleep", actions -> "Поищу кровать.");
        acknowledge(p, "eat_food", actions -> actions.size() == 1 ? "" : "Окей.");
        acknowledge(p, "drop_items", actions -> actions.size() == 1 ? "" : "Окей.");
        acknowledge(p, "set_home", actions -> actions.size() == 1 ? "" : "Окей.");
        acknowledge(p, "guide_landmark", actions -> "Проверю, смогу ли провести.");
        acknowledge(p, "guide_death", actions -> "Проверю, смогу ли провести.");
        acknowledge(p, "find_cave_exit", actions -> "Попробую вспомнить, как мы сюда спустились.");
        acknowledge(p, "row_boat", actions -> "Ищу берег для переправы.");
        acknowledge(p, "drink_potion", actions -> actions.size() == 1 ? "" : "Окей.");
        acknowledge(p, "wander", actions -> "Ладно, прогуляюсь. Я недалеко.");
        // The server answers at once, by what really happens: «сыграю» promised here came before «тут неспокойно» (stream С(47)), and
        // «сыграю другую» over the same recording.
        acknowledge(p, "campfire_song", actions -> "");
        acknowledge(p, "remember_place", actions -> "Запомнил это место как «" + actions.getFirst().item() + "».");
        acknowledge(p, "go_to_place", actions -> PlannedAction.LEAD.equals(actions.getFirst().slot()) ? "Пошли, провожу. Не отставай."
                : "Ага, иду к метке «" + actions.getFirst().item() + "».");
        acknowledge(p, "follow", actions -> "Буду держаться рядом.");
        acknowledge(p, "come", actions -> "Попробую подойти.");
        acknowledge(p, "enter_room", actions -> "Попробую зайти к тебе.");
        acknowledge(p, "enter_portal", actions -> "Попробую зайти в портал.");
        acknowledge(p, "walk_heading", actions -> "Веду " + dev.aicompanion.entity.CompanionCourse.where(actions.getFirst().item()) + ". Не отставай.");
        acknowledge(p, "wait", actions -> "Ладно, жду здесь.");
        acknowledge(p, "protect", actions -> CompanionPostSpeech.said(actions.getFirst().item(), "Держись рядом, я прикрою, если смогу добраться."));

        // Goals: long goals, autonomy and stopping.
        acknowledge(p, "pursue_goal", actions -> "defeat_ender_dragon".equals(actions.getFirst().item()) ? "" : "Дело долгое. Прикину, докуда смогу дойти."); // the fight or the goal: the server's answer comes at once
    }


    private static void describe(Map<String, Presenter> p, String type, Function<PlannedAction, String> describe) {
        p.merge(type, new Presenter(describe), (old, added) -> new Presenter(added.describe(), old.acknowledge()));
    }

    private static void acknowledge(Map<String, Presenter> p, String type, Function<List<PlannedAction>, String> acknowledge) {
        p.merge(type, new Presenter(null, acknowledge), (old, added) -> new Presenter(old.describe(), added.acknowledge()));
    }

    static String describe(PlannedAction action) {
        Presenter presenter = PRESENTERS.get(action.type());
        return presenter == null || presenter.describe() == null ? dev.aicompanion.entity.CompanionPet.describe(action.type()) : presenter.describe().apply(action);
    }

    static String acknowledge(List<PlannedAction> actions) {
        Presenter presenter = PRESENTERS.get(actions.getFirst().type());
        return presenter == null || presenter.acknowledge() == null ? "Окей." : presenter.acknowledge().apply(actions);
    }
}
