package dev.aicompanion.client.settings;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Entry;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Group;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Section;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The settings page's decisions without a screen: quick-start readiness, search and a changed row's effects. */
public final class CompanionSettingsPageRules {
    public record Match(Section section, Group group, Entry entry) {}

    /** The resets a changed row can run. */
    public record Effects(Runnable fishing, Runnable activity, Runnable bet, Runnable sync) {}

    private CompanionSettingsPageRules() {}

    public static boolean quickStartReady(boolean hasChatKey, String apiUrl, String apiKey, String model) {
        if (!hasChatKey) return false;
        try {
            var endpoint = OpenRouterClient.endpoint(apiUrl);
            String key = apiKey == null ? "" : apiKey.trim();
            return OpenRouterClient.missingKeyNote(endpoint, key).isEmpty()
                    && OpenRouterClient.withheldKeyNote(endpoint, key).isEmpty()
                    && OpenRouterClient.modelNote(endpoint, model).isEmpty();
        } catch (IllegalStateException invalidAddress) {
            return false;
        }
    }

    /** Every entry whose section, group, label and hint match the words, on the platform's rows only. */
    public static List<Match> search(String query, boolean macOs, boolean windows) {
        String term = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) return List.of();
        List<Match> matches = new ArrayList<>();
        for (Section section : CompanionSettingsCatalog.SECTIONS)
            for (Group group : section.groups())
                for (Entry entry : group.entries()) {
                    if (!entry.supportedOnPlatform(macOs, windows)) continue;
                    String keywords = section.title() + " " + group.title() + " " + entry.label() + " " + entry.hint();
                    if (keywords.toLowerCase(Locale.ROOT).contains(term)) matches.add(new Match(section, group, entry));
                }
        return matches;
    }

    /** What a changed row resets or syncs, in the order the page runs it. */
    public static void changed(ModConfigSpec.ConfigValue<?> setting, Effects effects) {
        if (setting == OpenRouterConfig.FISHING_INVITATIONS || setting == OpenRouterConfig.FISHING_INVITE_MINUTES) {
            effects.fishing().run();
            return;
        }
        // A changed switch or pause of the offers starts their timing afresh, as the old behaviour screen did.
        if (setting == OpenRouterConfig.ACTIVITY_OFFERS || setting == OpenRouterConfig.ACTIVITY_OFFER_MINUTES
                || setting == OpenRouterConfig.AUTONOMOUS_SPEECH) effects.activity().run();
        if (setting == OpenRouterConfig.UNDERWATER_BET || setting == OpenRouterConfig.UNDERWATER_BET_MINUTES) effects.bet().run();
        effects.sync().run();
    }
}
