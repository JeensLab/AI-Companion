package dev.aicompanion;

import dev.aicompanion.client.CompanionSwitchLayout;

/**
 * The settings' fields that cannot refuse — the name, the key, the model and its address — are written BEFORE the search
 * distance, which may refuse: an edit of the name is never lost because the distance was mistyped, and the buttons that leave
 * the settings screen save it first (the judge, 30.11). Outside the screen and the client preferences so the order is proved by
 * a GameTest: a dedicated server cannot load a Screen, and it chokes on the client classes of CompanionPreferences.
 */
public final class CompanionSettingsSave {
    private CompanionSettingsSave() { }

    /** Where the fields go: the config in the game, a recorder in a GameTest. */
    public interface Fields { void write(String name, String key, String model, String url); }

    /** False: the distance was refused and the screen must stay with its red field. */
    public static boolean saveAll(Fields out, String name, String key, String model, String url, String radiusText,
                                  java.util.function.IntConsumer saveRadius) {
        out.write(name, key, model, url);
        int radius = CompanionSwitchLayout.typedSearchRadius(radiusText);
        if (radius < 0) return false;
        saveRadius.accept(radius);
        return true;
    }

    /** The config-backed writer of {@link #saveAll}: the fields that cannot refuse. */
    public static void writeFields(String name, String key, String model, String url) {
        OpenRouterConfig.COMPANION_NAME.set(CompanionIdentity.cleanName(name));
        OpenRouterConfig.COMPANION_NAME.save();
        OpenRouterConfig.API_KEY.set(key.trim());
        OpenRouterConfig.API_KEY.save();
        OpenRouterConfig.MODEL.set(model.trim());
        OpenRouterConfig.MODEL.save();
        OpenRouterConfig.API_URL.set(url.trim());
        OpenRouterConfig.API_URL.save();
    }
}
