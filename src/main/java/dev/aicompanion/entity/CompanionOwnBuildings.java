package dev.aicompanion.entity;

import java.util.regex.Pattern;

/**
 * The mod's own simple buildings of the catalogue beside the shed: the watchtower and the wall of a given length (each a template of the
 * mod, structure/plains/watchtower and wall_2 … wall_16), and how a player words them. What is not matched whole stays as said.
 */
final class CompanionOwnBuildings {
    /** «стена 8», «стену из 12 блоков», «стенку длиной 5», «стену в 10 блоков длиной». */
    private static final Pattern WALL = Pattern.compile("(?:стена|стену|стенку)(?: длиной)?(?: в| из)? (\\d{1,2})(?: блок(?:а|ов)?)?(?: длиной| в длину)?");
    /** Words that promise nothing the building is not: the tower is for looking out, it and the shed are small. */
    private static final Pattern TOWER = Pattern.compile("(?:(?:небольшую|маленькую|сторожевую|дозорную|смотровую) )*(?:башню|башенку|вышку)");
    private static final Pattern SHED = Pattern.compile("(?:небольшой|маленький) сарай");

    private CompanionOwnBuildings() { }

    /** The wall named «стена N» for a length of 2 to 16, or null. */
    static CompanionVillageBuildings.Building wall(String name) {
        return name.matches("стена (?:[2-9]|1[0-6])") ? wall(Integer.parseInt(name.substring("стена ".length()))) : null;
    }

    static CompanionVillageBuildings.Building wall(int length) {
        return new CompanionVillageBuildings.Building("стена " + length, "стена", "aicompanion:plains/wall_" + length, length, 1, 4);
    }

    /** The catalogue's word for what the player said (lower case, one space); what is none of these comes back as it was. */
    static String spoken(String said) {
        var wall = WALL.matcher(said);
        if (wall.matches()) return "стена " + wall.group(1);
        if (TOWER.matcher(said).matches()) return "башня";
        return SHED.matcher(said).matches() ? "сарай" : said;
    }
}
