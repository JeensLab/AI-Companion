package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;

import java.util.Locale;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * The local answers of the chat/text path that need no client: «что ты умеешь» and «расскажи 10 умений» are built here
 * from the code's registry and recorded as his turn in the model's history, exactly as the other local answers are
 * recorded. The screen shows the returned line through its usual reply path. Kept out of the screen so a GameTest can
 * walk this path on a dedicated server, where the screen itself (a client class) cannot be loaded.
 */
public final class CompanionLocalAnswers {
    /**
     * The reply a routed action carries, or null when the action is not a local answer. The player's phrase and his
     * answer become the model's history, so the next request sees what the player was told.
     */
    public static String answer(String action, String text, String trace, boolean caveExitEnabled) {
        return answer(action, text, trace, caveExitEnabled, true, true, true, true, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled, boolean breakTargetEnabled,
                         boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled, horseEnabled, boatCrossingEnabled, true, true, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled, boolean breakTargetEnabled,
                                boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled, boolean activityOffersEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, playerBlocksEnabled, siteChestEnabled, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled, boolean breakTargetEnabled,
                                boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled, boolean activityOffersEnabled,
                                boolean playerBlocksEnabled, boolean siteChestEnabled, boolean foundationEnabled) {
        if (action == null || !action.startsWith("companion abilities")) return null;
        return record(text, trace, CompanionAbilities.answer(action, java.util.concurrent.ThreadLocalRandom.current(), caveExitEnabled, sampleOrderEnabled,
                breakTargetEnabled, deathPlacesEnabled, horseEnabled, boatCrossingEnabled, activityOffersEnabled, playerBlocksEnabled, siteChestEnabled, foundationEnabled));
    }

    /** The same reply from a given source, so a test can hold the draw still. */
    public static String answer(String action, String text, String trace, Random random, boolean caveExitEnabled, boolean sampleOrderEnabled, boolean boatCrossingEnabled) {
        if (action == null || !action.startsWith("companion abilities")) return null;
        return record(text, trace, CompanionAbilities.answer(action, random, caveExitEnabled, sampleOrderEnabled, true, true, true, boatCrossingEnabled, true, true, true));
    }

    /** The actual controls come from the client. No model, action or open offer is needed to explain them. */
    public static String buildHelp(String text, String name, String buildKey) {
        String words = text.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
        String address = name == null ? "" : name.toLowerCase(Locale.ROOT).replace('ё', 'е').strip();
        words = words.replaceFirst("(?U)^(?:(?:а|ну|слушай|эй|скажи ка|привет|олежа|" + Pattern.quote(address) + ") )+", "");
        String buildings = buildHint(buildKey);
        if (words.matches("(?:(?:ты )?(?:вообще )?умеешь (?:ли ты )?(?:строить|построить)(?: дом| дома| домик| здания)?"
                + "|(?:что|какие (?:дома|здания|постройки)) (?:ты )?(?:умеешь|можешь) (?:по)?строить"
                + "|(?:можно (?:ли )?(?:выбрать |построить )?другой дом|другой дом можно(?: выбрать| построить)?|есть (?:еще )?другие дома)"
                + "|(?:ты )?только (?:этот|один|такой) дом (?:умеешь|можешь) (?:по)?строить)"))
            return "Могу построить дом 5×5, дом с двориком, кузницу, храм, сарай или мостик. " + buildings;
        if (words.matches("(?:(?:подскажи|скажи) )?(?:где|как|какой кнопкой|на какую кнопку|покажи)(?: (?:мне|у тебя|тут|у нас|найти|открыть|посмотреть|твое|это|войти в|попасть в|находится|можно))*"
                + " (?:меню|интерфейс|окно|список|каталог) (?:построек|строительства|постройки|зданий)"))
            return buildings;
        return null;
    }

    public static String buildHint(String key) {
        return key.isBlank() ? "Открой «Задачи» → «Постройки»." : "Нажми " + key + ", чтобы открыть «Постройки» и выбрать здание.";
    }

    public static String buildRefusal(String report, String spoken, String key) {
        if (!report.contains("План остановлен:") || report.contains("Построил всё, что смог")) return spoken;
        if (report.contains("Не нашёл ровную свободную площадку") || report.contains("Выбери место заново")
                || dev.aicompanion.CompanionFailureMessages.kind(report) == dev.aicompanion.CompanionFailureMessages.Kind.PLACE)
            return spoken + " " + buildHint(key);
        return spoken;
    }

    private static String record(String text, String trace, String answer) {
        CompanionDiagnostics.event(trace, "message_route", "route", "local_abilities");
        OpenRouterClient.recordLocalExchange(text, answer);
        return answer;
    }

    private CompanionLocalAnswers() { }
}
