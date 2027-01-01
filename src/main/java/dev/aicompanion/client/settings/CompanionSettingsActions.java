package dev.aicompanion.client.settings;

import dev.aicompanion.client.AICompanionClient;
import dev.aicompanion.client.CompanionDeathRecoveryScreen;
import dev.aicompanion.client.CompanionJokeScreen;
import dev.aicompanion.client.CompanionMarkersScreen;
import dev.aicompanion.client.CompanionModelPickerScreen;
import dev.aicompanion.client.CompanionModelScreen;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Action;
import dev.aicompanion.client.settings.CompanionSettingsCatalog.Link;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** The registry of link actions: every catalog action has one handler, checked when the screen is built. */
final class CompanionSettingsActions {
    private final Map<Action, BiConsumer<CompanionSettingsPage, Link>> handlers = new EnumMap<>(Action.class);

    CompanionSettingsActions() {
        handlers.put(Action.PROVIDER, (page, link) -> page.providerRow(link));
        handlers.put(Action.AUTONOMY, (page, link) -> page.autonomyRow(link));
        handlers.put(Action.SAMPLING, (page, link) -> page.tile(link.label(), link.hint(),
                () -> page.openScreen(new CompanionModelScreen(page))));
        handlers.put(Action.PICK_MODEL, (page, link) -> page.tile(link.label(), link.hint(),
                () -> page.openScreen(new CompanionModelPickerScreen(page))));
        handlers.put(Action.JOKES_FILE, (page, link) -> page.tile(link.label(), link.hint(),
                () -> page.openScreen(new CompanionJokeScreen(page))));
        handlers.put(Action.MARKER_LIST, (page, link) -> page.tile(link.label(), link.hint(),
                () -> page.openScreen(new CompanionMarkersScreen(page))));
        handlers.put(Action.DEATH_LIST, (page, link) -> page.tile(link.label(), link.hint(),
                () -> page.openScreen(new CompanionDeathRecoveryScreen(page))));
        handlers.put(Action.KEYS, (page, link) -> page.tile(link.label(), link.hint(), page::openKeyBinds));
        handlers.put(Action.MICROPHONE_KEY, (page, link) -> page.control(link.label(), link.hint(),
                AICompanionClient.microphoneKeyName().getString(), page::openKeyBinds));
        if (handlers.size() != Action.values().length) throw new IllegalStateException("Unhandled settings link action");
    }

    void open(Link link, CompanionSettingsPage page) {
        handlers.get(link.action()).accept(page, link);
    }
}
