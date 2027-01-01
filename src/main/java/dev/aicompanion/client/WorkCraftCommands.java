package dev.aicompanion.client;

import java.util.regex.Pattern;

/** Smelting, crafting, hunting, placing and handing things over, and container orders. */
final class WorkCraftCommands {
    private WorkCraftCommands() { }

    private static final Pattern SMELT = Pattern.compile("^(?:переплавь|расплавь|переплави|пережги)(?: мне| нам| себе)?(?:\\s+(?:всю|весь))?\\s+(железо|железа|золото|золота|медь|меди|песок|песка|булыжник|булыжника)(?:\\s+(?:в печи|в печке))?$");
    private static final Pattern STONE_PICKAXE = Pattern.compile("^(?:сделай|скрафти|создай)(?: нам| себе)? каменную кирку$");
    private static final Pattern BED = Pattern.compile("^(?:сделай|скрафти|создай)(?: мне| нам| себе)? кровать$");
    private static final Pattern IRON_TOOL = Pattern.compile("^(?:сделай|скрафти|создай)(?: себе)? (железную кирку|железный топор|железный меч|железную лопату|железную мотыгу)$");
    private static final Pattern HUNT_MOBS = Pattern.compile("^(?:убей|перебей|уничтожь|поубивай|убивай)(?: всех)?(?: ближайших| враждебных)? (?:мобов|монстров)(?: рядом| поблизости| вокруг)?$");
    private static final Pattern PLACE_CHEST = Pattern.compile("^(?:поставь|установи)(?: мне| нам| себе)? сундук(?: рядом)?$");
    private static final Pattern PLACE_CHESTS = Pattern.compile("^(?:поставь|установи)(?: мне| нам| себе)? (\\d+) сундук(?:а|ов)?(?: здесь| рядом| здесь рядом)?$");
    private static final Pattern GIVE_ALL = Pattern.compile("^(?:отдай|дай|передай|скинь)(?: мне)? все(?: (?:свои|твои))? (?:вещи|предметы)$");

    static PlannedAction recognize(WorkPhrases p) {
        String value = p.value, bare = p.bare;
        CompanionNumbers.Said said = p.said;
        // «Сплавить всё железо»: whole phrases of a kind are handled before the model (CompanionWholeWork).
        var smelt = SMELT.matcher(bare);
        if (smelt.matches()) {
            String raw = switch (smelt.group(1)) {
                case "железо", "железа" -> "minecraft:raw_iron";
                case "золото", "золота" -> "minecraft:raw_gold";
                case "медь", "меди" -> "minecraft:raw_copper";
                case "песок", "песка" -> "minecraft:sand";
                default -> "minecraft:cobblestone";
            };
            if (said.count() <= 0) return new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, raw);
            return said.count() <= 64 ? new PlannedAction("smelt_items", 0, said.count(), raw) : null;
        }
        if (STONE_PICKAXE.matcher(value).matches()) return new PlannedAction("craft_item", 0, 1, "minecraft:stone_pickaxe");
        // «Сделай кровать» (BEDCR): got by the chain from the bag, of the colour of the bag's wool (CompanionBeds).
        if (BED.matcher(value).matches()) return new PlannedAction("obtain_item", 0, 1, dev.aicompanion.entity.CompanionBeds.ANY);
        var iron = IRON_TOOL.matcher(value);
        if (iron.matches()) return new PlannedAction("craft_item", 0, 1, switch (iron.group(1)) {
            case "железную кирку" -> "minecraft:iron_pickaxe";
            case "железный топор" -> "minecraft:iron_axe";
            case "железный меч" -> "minecraft:iron_sword";
            case "железную лопату" -> "minecraft:iron_shovel";
            default -> "minecraft:iron_hoe";
        });
        if (HUNT_MOBS.matcher(value).matches()) return new PlannedAction("hunt_mobs", 0, 1);
        if (PLACE_CHEST.matcher(value).matches()) return new PlannedAction("place_block", 0, 1, "minecraft:chest");
        var chests = PLACE_CHESTS.matcher(value);
        if (chests.matches()) {
            try {
                int count = Integer.parseInt(chests.group(1));
                return count >= 1 && count <= 64 ? new PlannedAction("place_block", 0, count, "minecraft:chest") : null;
            } catch (NumberFormatException ignored) { return null; }
        }
        // «Отдай мне все свои вещи» (issue 128): the whole bag to the player's feet; the model took it for a chest. A bare «дай мне всё»
        // after «сколько у тебя железа?» is all of the iron, and «ресурсы» are without the tools: the model reads those with the talk.
        if (GIVE_ALL.matcher(value).matches()) return new PlannedAction("give_items", 0, 1, "all");
        // Store and take orders, with the container they name («в бочку», «из печи»; «в сундук» as it always was).
        return CompanionContainerCommands.parse(value, CompanionMarkerView.names());
    }
}
