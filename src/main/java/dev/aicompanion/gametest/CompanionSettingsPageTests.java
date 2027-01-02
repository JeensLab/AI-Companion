package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.SpeechProvider;
import dev.aicompanion.client.settings.CompanionSettingsCatalog;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Action;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Entry;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Group;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Link;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.NumberOption;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Section;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Text;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Toggle;
import dev.aicompanion.client.settings.CompanionSettingsPageRules;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The settings page's decisions without a screen: quick-start readiness, search, platform filters and changes. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSettingsPageTests {
    /** Quick start is ready only with a chat key, a valid address, a usable key and a model. */
    @GameTest(template = "empty")
    public static void quickStartReadinessFollowsAddressKeyAndModel(GameTestHelper h) {
        String model = OpenRouterConfig.MODEL.getDefault();
        h.assertTrue(CompanionSettingsPageRules.quickStartReady(true, "", "sk-test", model),
                "The default OpenRouter address with a key and its model is not ready");
        h.assertTrue(!CompanionSettingsPageRules.quickStartReady(false, "", "sk-test", model),
                "No chat key still counts as ready");
        h.assertTrue(!CompanionSettingsPageRules.quickStartReady(true, "", "  ", model),
                "The OpenRouter address without a key counts as ready");
        h.assertTrue(!CompanionSettingsPageRules.quickStartReady(true, "not a server", "sk-test", model),
                "A broken address counts as ready");
        // A local server needs no key, but it must not carry the OpenRouter model name or an OpenRouter key.
        h.assertTrue(CompanionSettingsPageRules.quickStartReady(true, "http://localhost:11434/v1", "", "qwen"),
                "A local server without a key and with its own model is not ready");
        h.assertTrue(!CompanionSettingsPageRules.quickStartReady(true, "http://localhost:11434/v1", "sk-or-test", "qwen"),
                "The OpenRouter key is not withheld from another server");
        h.assertTrue(!CompanionSettingsPageRules.quickStartReady(true, "http://localhost:11434/v1", "", model),
                "The OpenRouter model name is accepted for a local server");
        h.assertTrue(!CompanionSettingsPageRules.quickStartReady(true, "http://localhost:11434/v1", "", ""),
                "An empty model name is accepted for a local server");
        h.succeed();
    }

    /** A search matches titles, hints and paths in any case, hides other-platform rows and finds nothing for blank. */
    @GameTest(template = "empty")
    public static void searchFindsRowsByWordsAndPlatform(GameTestHelper h) {
        h.assertTrue(CompanionSettingsPageRules.search("   ", false, false).isEmpty(), "A blank query found rows");
        h.assertTrue(CompanionSettingsPageRules.search("погод", false, false).stream()
                        .anyMatch(m -> m.entry() instanceof Toggle t && t.setting() == OpenRouterConfig.WORLD_COMMENTS),
                "«погод» does not find the weather switch");
        h.assertTrue(!CompanionSettingsPageRules.search("ПОГОД", false, false).isEmpty(), "The search is case-sensitive");
        h.assertTrue(CompanionSettingsPageRules.search("  микРОФон ", false, false).stream()
                        .anyMatch(m -> m.group().title().contains("Голос")),
                "A padded mixed-case query does not find the voice group");
        h.assertTrue(CompanionSettingsPageRules.search("системный голос macOS", true, false).stream()
                        .anyMatch(m -> m.entry() instanceof Toggle t && t.setting() == OpenRouterConfig.MACOS_VOICE),
                "The macOS voice switch is hidden on macOS");
        h.assertTrue(CompanionSettingsPageRules.search("системный голос macOS", false, false).stream()
                        .noneMatch(m -> m.entry() instanceof Toggle t && t.setting() == OpenRouterConfig.MACOS_VOICE),
                "The macOS voice switch is shown on another platform");
        h.assertTrue(CompanionSettingsPageRules.search("системный голос windows", false, true).stream()
                        .anyMatch(m -> m.entry() instanceof Toggle t && t.setting() == OpenRouterConfig.WINDOWS_VOICE),
                "The Windows voice switch is hidden on Windows");
        h.assertTrue(CompanionSettingsPageRules.search("системный голос windows", false, false).stream()
                        .noneMatch(m -> m.entry() instanceof Toggle t && t.setting() == OpenRouterConfig.WINDOWS_VOICE),
                "The Windows voice switch is shown on another platform");
        h.assertTrue(CompanionSettingsPageRules.search("абракадабра-ничего", false, false).isEmpty(),
                "A query matching no row still found rows");
        h.succeed();
    }

    /** A provider's own text fields are shown only for that provider; a key is always visible, even as the search target. */
    @GameTest(template = "empty")
    public static void providerRowsFollowTheSelectedSpeechProvider(GameTestHelper h) {
        Entry inworldKey = entry(OpenRouterConfig.INWORLD_API_KEY, h);
        Entry inworldVoice = entry(OpenRouterConfig.INWORLD_VOICE_ID, h);
        Entry elevenKey = entry(OpenRouterConfig.ELEVENLABS_API_KEY, h);
        Entry elevenVoice = entry(OpenRouterConfig.ELEVENLABS_VOICE_ID, h);
        Entry modelKey = entry(OpenRouterConfig.API_KEY, h);
        h.assertTrue(!inworldKey.relevant(null, SpeechProvider.ELEVENLABS, true, true), "Inworld key shows for ElevenLabs");
        h.assertTrue(!inworldVoice.relevant(null, SpeechProvider.ELEVENLABS, true, true), "Inworld voice shows for ElevenLabs");
        h.assertTrue(elevenKey.relevant(null, SpeechProvider.ELEVENLABS, true, true), "ElevenLabs key is hidden for ElevenLabs");
        h.assertTrue(elevenVoice.relevant(null, SpeechProvider.ELEVENLABS, true, true), "ElevenLabs voice is hidden for ElevenLabs");
        h.assertTrue(!elevenKey.relevant(null, SpeechProvider.INWORLD, true, true), "ElevenLabs key shows for Inworld");
        h.assertTrue(!elevenVoice.relevant(null, SpeechProvider.INWORLD, true, true), "ElevenLabs voice shows for Inworld");
        h.assertTrue(inworldKey.relevant(null, SpeechProvider.INWORLD, true, true), "Inworld key is hidden for Inworld");
        h.assertTrue(modelKey.relevant(null, SpeechProvider.INWORLD, true, true) && modelKey.relevant(null, SpeechProvider.ELEVENLABS, true, true),
                "The model key depends on the speech provider");
        // A found target stays visible even when its provider is not selected; the row opens and scrolls to it.
        h.assertTrue(inworldKey.relevant(inworldKey, SpeechProvider.ELEVENLABS, true, true) && inworldVoice.relevant(inworldVoice, SpeechProvider.ELEVENLABS, true, true),
                "A found provider field disappears in its group");
        h.assertTrue(elevenKey.relevant(elevenKey, SpeechProvider.INWORLD, true, true) && elevenVoice.relevant(elevenVoice, SpeechProvider.INWORLD, true, true),
                "A found ElevenLabs field disappears in its group");
        h.succeed();
    }

    /** A changed row resets the timer it starts and the key-clash group shows the mod's own bindings. */
    @GameTest(template = "empty")
    public static void changedRowsRunTheRightResets(GameTestHelper h) {
        int[] runs = new int[4];
        var effects = new CompanionSettingsPageRules.Effects(() -> runs[0]++, () -> runs[1]++, () -> runs[2]++, () -> runs[3]++);
        CompanionSettingsPageRules.changed(OpenRouterConfig.FISHING_INVITATIONS, effects);
        CompanionSettingsPageRules.changed(OpenRouterConfig.FISHING_INVITE_MINUTES, effects);
        h.assertTrue(runs[0] == 2 && runs[1] == 0 && runs[2] == 0 && runs[3] == 0,
                "Fishing settings must only reset fishing invitations: " + java.util.Arrays.toString(runs));
        CompanionSettingsPageRules.changed(OpenRouterConfig.ACTIVITY_OFFERS, effects);
        CompanionSettingsPageRules.changed(OpenRouterConfig.ACTIVITY_OFFER_MINUTES, effects);
        CompanionSettingsPageRules.changed(OpenRouterConfig.AUTONOMOUS_SPEECH, effects);
        h.assertTrue(runs[0] == 2 && runs[1] == 3 && runs[2] == 0 && runs[3] == 3,
                "Activity settings must reset offers and sync: " + java.util.Arrays.toString(runs));
        CompanionSettingsPageRules.changed(OpenRouterConfig.UNDERWATER_BET, effects);
        CompanionSettingsPageRules.changed(OpenRouterConfig.UNDERWATER_BET_MINUTES, effects);
        h.assertTrue(runs[0] == 2 && runs[1] == 3 && runs[2] == 2 && runs[3] == 5,
                "Bet settings must reset the bet and sync: " + java.util.Arrays.toString(runs));
        CompanionSettingsPageRules.changed(OpenRouterConfig.SEARCH_RADIUS, effects);
        h.assertTrue(runs[3] == 6 && runs[0] == 2 && runs[1] == 3 && runs[2] == 2,
                "An ordinary setting must only sync: " + java.util.Arrays.toString(runs));
        h.assertTrue(link(Action.KEYS, h).showsKeyClashes(), "The keys page does not show the mod's key clashes");
        h.assertTrue(!link(Action.PROVIDER, h).showsKeyClashes(), "A non-keys link shows key clashes");
        h.assertTrue(!entry(OpenRouterConfig.COMPANION_NAME, h).showsKeyClashes(), "A text row shows key clashes");
        h.succeed();
    }

    private static Entry entry(ModConfigSpec.ConfigValue<?> setting, GameTestHelper h) {
        for (Section section : CompanionSettingsCatalog.SECTIONS) for (Group group : section.groups()) for (Entry entry : group.entries()) {
            if (entry instanceof Toggle t && t.setting() == setting) return entry;
            if (entry instanceof NumberOption n && n.setting() == setting) return entry;
            if (entry instanceof Text t && t.setting() == setting) return entry;
        }
        throw new AssertionError("No catalog entry edits " + setting.getPath());
    }

    private static Link link(Action action, GameTestHelper h) {
        for (Section section : CompanionSettingsCatalog.SECTIONS) for (Group group : section.groups()) for (Entry entry : group.entries())
            if (entry instanceof Link l && l.action() == action) return l;
        throw new AssertionError("No catalog link opens " + action);
    }
}
