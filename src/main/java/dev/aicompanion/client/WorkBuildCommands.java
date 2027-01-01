package dev.aicompanion.client;

import java.util.regex.Pattern;

/** Building, home, sorting, portals and long goals: the orders about the place and what stands in it. */
final class WorkBuildCommands {
    private WorkBuildCommands() { }

    private static final Pattern RESUME = Pattern.compile("^(?:(дострой|достраивай)|продолжи|продолжай)(?: мне| нам| себе)?(?: (.+?))?(?: рядом)?$");
    private static final Pattern RESUME_BUILDING = Pattern.compile("^(?:построй|сделай)(?: мне| нам| себе)? (.+?)(?: рядом)?$");
    private static final Pattern PLAIN_HOUSE = Pattern.compile("^(?:построй|сделай)(?: мне| нам| себе)? (?:небольшой |маленький )?(?:деревянный )?(?:дом|домик)"
            + "(?:\\s+\\d+\\s*[×xх]\\s*\\d+)?(?: из дерева| из бревен| из досок)?(?: рядом)?$");
    private static final Pattern HOME_HERE = Pattern.compile("^(?:(?:это|вот|здесь|тут)(?: и есть| теперь| будет)? (?:наш|мой) дом|наш дом (?:здесь|тут)|(?:здесь|тут) (?:будет|теперь)(?: наш)? дом|запомни(?:,)? (?:где наш дом|(?:здесь|тут) наш дом|(?:это|этот дом|это место) как (?:наш )?дом))$");
    private static final Pattern SORT_CHESTS = Pattern.compile("^(?:разложи|отсортируй|рассортируй)(?: мне| нам)?(?: (?:все )?(?:вещи|предметы))?(?: (?:по|в) сундук(?:ам|ах)| сундуки)$|^наведи порядок в сундук(?:ах|е)$");
    private static final Pattern BUILD_PORTAL = Pattern.compile("^(?:(?:не хочу (?:идти|туда)|не пойду|не надо)[, ]+)?(?:построй|сделай|поставь)(?: мне| нам| себе)?(?: (?:новый|другой|еще один))? портал"
            + "(?: в (?:незер|ад|нижний мир))?(?: из обсидиана)?(?: (?:рядом|здесь|тут|возле меня|рядом со мной))?$");
    private static final Pattern OPEN_END_PORTAL = Pattern.compile("^(?:открой|активируй|зажги|запусти|включи)(?: мне| нам)? портал (?:края|в край|в энд|в эндер|энда)$"
            + "|^(?:вставь|поставь|вложи|положи)(?: свои| все)? (?:очи|око|глаза)(?: края| эндера)?(?: в (?:портал|рамки|рамку|рамки портала)(?: края)?)?$");
    private static final Pattern FIGHT_DRAGON = Pattern.compile("^(?:(?:давай|теперь)[ ,]+)?(?:(?:сбей|сбивай|разбей|разбивай|бей|убей|убивай|добей|добивай|атакуй|руби|собьем|убьем|бьем)(?: по)?|стреляй (?:по|в))(?: все| эти| остальные| остальным)? "
            + "(?:кристалл(?:ы|ам?)?|дракон[ау])(?: (?:края|энда))?(?: (?:на|с) (?:колонн|столб|баш)\\p{L}+)?(?: из лука)?$");
    private static final Pattern DEFEAT_DRAGON = Pattern.compile("^(?:(?:(?:давай|продолжай|теперь)[ ,]+)?(?:победи|убей|одолей|победим|убьем|одолеем)|(?:пошли|пойдем|идем|погнали|продолжай|давай)[ ,]+(?:побеждать|убивать)) (?:эндер[ -]?)?дракона(?: (?:края|энда))?$");
    private static final Pattern PREPARE_NETHER = Pattern.compile("^(?:давай[ ,]+)?подготовься к (?:незеру|аду|нижнему миру|походу в (?:незер|ад|нижний мир))$");
    private static final Pattern BARE_PORTAL = Pattern.compile("^(?:открой|активируй|зажги|запусти|включи)(?: мне| нам)? портал$");
    private static final Pattern LIGHT_PORTAL = Pattern.compile("^(?:открой|активируй|зажги|разожги|подожги|запусти|включи)(?: мне| нам)? (?:этот )?портал(?: в (?:незер|ад|нижний мир))?$");
    private static final Pattern COBBLE_GEN = Pattern.compile("^(?:построй|сделай|сооруди)(?: мне| нам| себе)? (?:(?:каменный|булыжниковый) генератор|генератор (?:булыжника|булыжников|булыжник|камня|камней))"
            + "(?: рядом| здесь| тут)?$");
    private static final Pattern GOLEM = Pattern.compile("^(?:построй|сделай|создай|собери|слепи)(?: мне| нам| себе)? (?:(?:железного |снежного )?голема|снеговика)(?: рядом| здесь| тут)?$");

    /** The building, home, sorting, portal and goal phrases in the order they have always been read. */
    static PlannedAction recognize(WorkPhrases p, WorkContext context) {
        String value = p.value, order = p.order;
        // «Дострой», «достраивай кузницу», «продолжи стройку»: what is left unfinished goes on where it stands. A name or kind said with it never starts another building.
        // «Давай построй дом» is the same order: the word of encouragement stands before the verb.
        var resume = RESUME.matcher(order);
        if (resume.matches()) {
            String said = resume.group(2);
            // «Дострой», «продолжи стройку»: what was worked on last. «Дострой дом»: the plain house first. A name or kind said goes with the word: only that building.
            if (said == null ? resume.group(1) != null : said.matches("стройку|строительство(?: дома)?|строить(?: (?:небольшой |маленький )?(?:деревянный )?(?:дом|домик))?"))
                return new PlannedAction("build_house", 0, 1, "resume");
            if (said != null && said.matches("(?:небольшой |маленький )?(?:деревянный )?(?:дом|домик)(?: из дерева| из бревен| из досок)?")) return new PlannedAction("build_house", 0, 1, "resume дом");
            String kind = said == null ? null : dev.aicompanion.entity.CompanionVillageBuildings.named(said, true);
            if (kind != null) return new PlannedAction("build_house", 0, 1, "resume " + kind);
        }
        // «Построй деревенский дом», «построй кузницу»: a building of the catalogue by its name, or a kind of it (the server picks the one for the place); any other name stays the model's.
        var named = RESUME_BUILDING.matcher(order);
        String building = named.matches() ? dev.aicompanion.entity.CompanionVillageBuildings.named(named.group(1), true) : null;
        if (building != null) return new PlannedAction("build_house", 0, 1, building);
        // «Построй дом 7×7»: the size of the plot named after the house is the same plain house, which picks its own 7×7 spot.
        if (PLAIN_HOUSE.matcher(order).matches()) return new PlannedAction("build_house", 0, 1, "");
        // Said of the place the player stands on. A question («это наш дом?») keeps its mark and stays talk for the model.
        if (HOME_HERE.matcher(value).matches()) return new PlannedAction("set_home", 0, 1);
        // Sorting the chests by group: «разложи сундуки», not «сложи вещи в сундук» (that one is store_items).
        if (SORT_CHESTS.matcher(value).matches()) return new PlannedAction("sort_chests", 0, 1);
        // «Построй портал (в Незер)»: the frame without its corners near the player, lit; more said is the model's.
        // «Новый», «не хочу идти»: built though a portal stands near; «здесь», «возле меня»: built here, not led to one.
        if (BUILD_PORTAL.matcher(value).matches()) {
            return new PlannedAction("build_portal", 0, 1, portalMode(value));
        }
        // «Открой портал Края», «вставь очи»: his eyes of ender into the empty frames near him.
        if (OPEN_END_PORTAL.matcher(value).matches()) return new PlannedAction("open_end_portal", 0, 1);
        // «Сбей кристаллы», «бей дракона» in the fight itself: the server takes the dragon's goal for the fight there (CompanionEndCrystals.ordered). Elsewhere the model's.
        if (FIGHT_DRAGON.matcher(value).matches() && context.dragonFight().getAsBoolean())
            return new PlannedAction("pursue_goal", 0, 1, "defeat_ender_dragon");
        // The long goals he tells the player to ask for («Скажи «победи дракона», и займусь»): the bare order, with anything more it is the model's.
        // One that stands is taken up again by it («продолжай, победи дракона» went to the model, and that to hunting what was near).
        if (DEFEAT_DRAGON.matcher(value).matches()) return new PlannedAction("pursue_goal", 0, 1, "defeat_ender_dragon");
        if (PREPARE_NETHER.matcher(value).matches()) return new PlannedAction("pursue_goal", 0, 1, "prepare_nether");
        // A bare «активируй портал» by a frame of the End near the player is the same: the model saw no frames and refused;
        // with none near it is the Nether's: the frame that stands here is lit, and none is begun for it.
        if (BARE_PORTAL.matcher(value).matches() && context.endFrameNear().getAsBoolean())
            return new PlannedAction("open_end_portal", 0, 1);
        if (LIGHT_PORTAL.matcher(value).matches()) return new PlannedAction("build_portal", 0, 1, "light");
        // «Сделай генератор булыжника»: lava, stone and water set in a dug channel from his buckets; the buckets are not got by it.
        if (COBBLE_GEN.matcher(value).matches()) return new PlannedAction("build_cobble_gen", 0, 1);
        // «Сделай железного голема», «слепи снеговика»: one golem, iron unless snow is said; a number is the model's.
        if (GOLEM.matcher(value).matches()) return new PlannedAction("build_golem", 0, 1, golemMaterial(value));
        return null;
    }

    /** Where a «построй портал» goes: a new one, one here, or the usual portal near the player. */
    private static String portalMode(String value) {
        if (value.matches(".*(?:новый|другой|еще один|не хочу|не пойду|не надо).*")) return "new";
        if (value.matches(".*(?:здесь|тут|возле меня|рядом со мной).*")) return "here";
        return "";
    }

    /** The golem's material: snow when the phrase names a snowman, iron otherwise. */
    private static String golemMaterial(String value) {
        return value.matches(".*(?:снежного|снеговика).*") ? "snow" : "iron";
    }
}
