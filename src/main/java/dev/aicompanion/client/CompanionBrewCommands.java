package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionPotion;

import java.util.regex.Pattern;

/**
 * «Свари 3 зелья лечения», «сделай зелье силы» without the model (issue 83). The whole phrase is the order: a «не», a question or a
 * word too many is the model's. A potion of the game he cannot brew goes on too, and the server says what he can.
 */
final class CompanionBrewCommands {
    private static final Pattern ORDER = Pattern.compile("(?U)^(?:(?:а|ну|давай) )?(?:свари|приготовь|сделай|навари)(?: (?:мне|нам|себе))?(?: пожалуйста)?"
            + "(?: (\\d{1,2}|[а-я]+))? (зелье|зелья|зелий|зельев) (лечения|исцеления|огнестойкости|огнеупорности|силы"
            + "|невидимости|скорости|прыгучести|ночного зрения|подводного дыхания|водного дыхания|отравления|яда|регенерации|слабости"
            + "|замедления|медлительности|вреда|урона|медленного падения|черепашьей мощи|удачи)(?: пожалуйста)?$");

    private CompanionBrewCommands() { }

    /** Whether brewing is on in the settings; on where the client's settings are not loaded (a test server). */
    static boolean on() { return !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.BREWING.get(); }

    /** "companion work brew_potions N potion", or null when the words are no plain brew order. */
    static String route(String text, String name) {
        var order = ORDER.matcher(CompanionWorkCommands.plain(text.replaceAll("[!.\\s]+$", ""), name).replaceAll("[,\\s]+", " ").strip());
        if (!order.matches()) return null;
        // «Свари зелья силы» with no number is as many as one brew gives.
        int count = "зелье".equals(order.group(2)) ? 1 : CompanionPotion.MAX;
        if (order.group(1) != null) {
            var said = CompanionNumbers.parse(order.group(1));
            if (!said.rest().isBlank() || said.count() < 1) return null;
            count = Math.min(said.count(), 64);
        }
        String potion = switch (order.group(3)) {
            case "лечения", "исцеления" -> CompanionPotion.HEALING.id();
            case "огнестойкости", "огнеупорности" -> CompanionPotion.FIRE_RESISTANCE.id();
            case "силы" -> CompanionPotion.STRENGTH.id();
            default -> "other";
        };
        return "companion work brew_potions " + count + " " + potion;
    }
}
