package dev.aicompanion.client;

import java.util.regex.Pattern;

/**
 * «Выпей зелье лечения / огнестойкости / силы» without the model (issue 312). The whole phrase is the order: a «не», a question,
 * another potion or a word too many is the model's.
 */
public final class CompanionDrinkCommands {
    private static final Pattern ORDER = Pattern.compile("(?U)^(?:(?:а|ну|давай) )?(?:выпей|попей)(?: пожалуйста)? (?:зелье|зелья|зельку) "
            + "(лечения|исцеления|огнестойкости|огнеупорности|силы)(?: пожалуйста)?$");
    private static final Pattern ASKS = Pattern.compile("(?sU)(?<!\\bне )(?<!\\bни )\\b(?:выпей|попей)\\b[^.!?]{0,20}\\bзел");

    private CompanionDrinkCommands() { }

    /** A meal or a drink: done beside whatever runs, never in the queue and never replacing it. */
    static boolean sideAct(String type) { return "eat_food".equals(type) || "drink_potion".equals(type); }

    /** The phrase asks him to drink a potion, with whatever else: for the model to be made to plan it. */
    static boolean asks(String text) { return !text.contains("?") && ASKS.matcher(text).find(); }

    /** "companion drink potion:…", or null when the words are no plain order to drink. */
    static String route(String text, String name) {
        if (text.contains("?")) return null;
        var order = ORDER.matcher(CompanionWorkCommands.plain(text.replaceAll("[!.\\s]+$", ""), name).replaceAll("[,\\s]+", " ").strip());
        if (!order.matches()) return null;
        return "companion drink potion:" + switch (order.group(1)) {
            case "лечения", "исцеления" -> "healing";
            case "силы" -> "strength";
            default -> "fire_resistance";
        };
    }
}
