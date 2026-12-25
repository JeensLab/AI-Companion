package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;

import java.util.List;
import java.util.regex.Pattern;

/**
 * «Отнеси ресурсы домой», «сложи всё дома», «разгрузись дома»: the loot goes into the chests of the home and he comes back (ticket 62).
 * Only the whole phrase counts: a «не», a question, another name or a second order leaves it to the model.
 */
public final class CompanionHaulCommands {
    private static final Pattern HOME = Pattern.compile("(?U)\\s*\\b(?:к нам домой|домой|дома|по домашним сундукам|в домашни[ей] сундуки?|в сундуки? дома)\\b");
    // «Это» and «мои вещи» may mean one thing in the hand or the player's own: no whole unload for them, the model reads those.
    private static final String LOOT = "(?!эти вещи)(?:(?:все|всю|весь|эти|эту|этот|свои|свою|наши|нашу) ){0,2}(?:ресурсы|ресы|добычу|лут|вещи|добро|барахло|хлам|трофеи)|все это|это все|все";
    private static final String THINGS = "(?: (?:(?<loot>" + LOOT + ")|(?<logs>(?:(?:все|всю) )?(?:дерево|дрова|бревна|бревен))"
            + "|(?<stone>(?:(?:все|весь) )?(?:камень|булыжник))|(?<dirt>(?:всю )?землю)|(?<iron>(?:все )?железо)|(?<diamonds>(?:все )?алмазы)))";
    private static final String GO = "(?:(?:сходи|иди|пойди|сбегай)(?: и)? )?";
    private static final Pattern CARRY = Pattern.compile(GO + "(?:отнеси|отнесите|занеси|унеси|оттащи|утащи|перенеси|неси)" + THINGS + "?");
    private static final Pattern STORE = Pattern.compile(GO + "(?:сложи|положи|выгрузи|разложи|сгрузи|скинь)" + THINGS);
    private static final Pattern UNLOAD = Pattern.compile("(?:(?:иди|сходи|сбегай)(?: и)? )?разгрузись");

    private CompanionHaulCommands() { }

    /** Whether the order is on in the settings; on where the client's settings are not loaded (a test server). */
    static boolean on() { return !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.CARRY_HOME.get(); }

    /** The local command of the phrase, or null when it is none or the setting is off. */
    public static String route(String text, String companionName, boolean enabled) {
        if (!enabled) return null;
        String value = CompanionWorkCommands.plain(text, companionName).replaceAll("[\\s,]+", " ").strip()
                .replaceAll("(?U)-ка\\b| (?:пожалуйста|плиз)\\b", "").replaceFirst("^(?:(?:а|ну|давай|теперь) )+", "")
                // «…и возвращайся»: he comes back after a haul anyway. «И возвращайся домой» does not end so, and stays the model's.
                .replaceFirst("(?: (?:и|а потом|потом))? (?:возвращайся|вернись)(?: назад| обратно| ко мне)?$| и (?:обратно|назад)$", "");
        var home = HOME.matcher(value);
        if (!home.find()) return null;
        String order = (value.substring(0, home.start()) + value.substring(home.end())).strip().replaceFirst(" (?:в|по) сундук(?:и|ам)?$", "");
        // Home said twice is no order of this kind.
        if (HOME.matcher(order).find()) return null;
        if (UNLOAD.matcher(order).matches()) return command("resources");
        var words = CARRY.matcher(order);
        if (!words.matches()) words = STORE.matcher(order);
        if (!words.matches()) return null;
        return command(words.group("logs") != null ? "logs" : words.group("stone") != null ? "stone" : words.group("dirt") != null ? "minecraft:dirt"
                : words.group("iron") != null ? "iron" : words.group("diamonds") != null ? "minecraft:diamond" : "resources");
    }

    private static String command(String item) { return "companion work store_items 1 " + item + " home"; }

    /** The plan of a store into the home: he stores, then comes back; as two steps, «стой» keeps the rest for «продолжай». Null for another step. */
    static List<PlannedAction> plan(PlannedAction step) {
        return "store_items".equals(step.type()) && "home".equals(step.location()) ? List.of(step, new PlannedAction("come", 0, 1)) : null;
    }
}
