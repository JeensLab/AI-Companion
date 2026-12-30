package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionSmithing;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * «Улучши броню до незерита», «улучши кирку», «сделай себе незеритовую броню»: the smithing table without the model. The whole
 * phrase, or nothing: a question, a «не», a number or a tail is left to the model. One netherite piece («сделай незеритовый
 * нагрудник») is a craft like any other (CompanionCraftOrder).
 */
final class CompanionSmithOrder {
    private static final String TO = "(?: (?:до|в) незерита?| незеритом| на кузнечном столе| на кузнечном столике)*";
    private static final Pattern BETTER = Pattern.compile("(?U)^(?:улучши|улучшай|прокачай|апгрейдни)"
            + "(?: (себе|свой|свою|свои|мне|мой|мою|мои))?(?: алмазн\\w+)? (\\w+|все снаряжение)" + TO + "$");
    private static final Pattern SET = Pattern.compile("(?U)^(?:сделай|скрафти|собери|скуй)(?: себе)?(?: (?:весь|полный|всю))?"
            + " (?:незеритов\\w+ (?:броню|доспехи|доспех|сет|комплект)|(?:сет|комплект) незеритов\\w+ брони)$");
    /** The word as the order says it (accusative), and the kind it names. */
    private static final Map<String, String> KINDS = Map.ofEntries(Map.entry("броню", CompanionSmithing.ARMOR), Map.entry("доспехи", CompanionSmithing.ARMOR),
            Map.entry("снаряжение", CompanionSmithing.ALL), Map.entry("все снаряжение", CompanionSmithing.ALL), Map.entry("экипировку", CompanionSmithing.ALL),
            Map.entry("шлем", "helmet"), Map.entry("нагрудник", "chestplate"), Map.entry("поножи", "leggings"), Map.entry("штаны", "leggings"),
            Map.entry("ботинки", "boots"), Map.entry("сапоги", "boots"), Map.entry("меч", "sword"), Map.entry("кирку", "pickaxe"), Map.entry("топор", "axe"),
            Map.entry("лопату", "shovel"), Map.entry("мотыгу", "hoe"), Map.entry("тяпку", "hoe"));

    private CompanionSmithOrder() { }

    /** Whether upgrading is on in the settings; on where the client's settings are not loaded (a test server). */
    static boolean on() { return !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.NETHERITE_UPGRADE.get(); }

    static String route(String text, String name) {
        String said = CompanionWorkCommands.plain(text, name).replaceAll("\\s+", " ");
        if (SET.matcher(said).matches()) return "companion work " + CompanionSmithing.ACTION + " 1 " + CompanionSmithing.ARMOR;
        var better = BETTER.matcher(said);
        String kind = better.matches() ? KINDS.get(better.group(2)) : null;
        if (kind == null) return null;
        if (better.group(1) == null || !better.group(1).startsWith("м")) return "companion work " + CompanionSmithing.ACTION + " 1 " + kind;
        // The player's own piece, put in his bag for it: made of what is not on him and handed back, as a craft for the player is.
        return CompanionSmithing.ARMOR.equals(kind) || CompanionSmithing.ALL.equals(kind) ? null : "companion work craft_item 1 minecraft:netherite_" + kind + " give";
    }
}
