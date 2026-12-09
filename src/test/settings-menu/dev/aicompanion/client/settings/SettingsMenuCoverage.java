package dev.aicompanion.client.settings;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

import static dev.aicompanion.OpenRouterConfig.*;
import static dev.aicompanion.client.settings.CompanionSettingsCatalog.*;

/** Compares the registered config with the controls reachable from «Все настройки» (all settings). */
public final class SettingsMenuCoverage {
    public static void main(String[] args) {
        Set<ConfigValue<?>> editable = new HashSet<>();
        for (Section section : SECTIONS) {
            for (Group group : section.groups()) {
                for (Entry entry : group.entries()) {
                    editable.addAll(settingsEditedBy(entry));
                }
            }
        }
        Set<String> missing = new TreeSet<>();
        findMissing(SPEC.getValues(), editable, missing);
        if (!missing.isEmpty()) {
            throw new AssertionError("Add a control to CompanionSettingsCatalog for: " + String.join(", ", missing));
        }
    }

    private static Set<ConfigValue<?>> settingsEditedBy(Entry entry) {
        return switch (entry) {
            case Toggle toggle -> Set.of(toggle.setting());
            case NumberOption number -> Set.of(number.setting());
            case Text text -> Set.of(text.setting());
            // Some settings have custom controls behind a catalog link.
            case Link link -> switch (link.action()) {
                case PROVIDER -> Set.of(SPEECH_PROVIDER);
                case SAMPLING -> Set.of(THINKING, TEMPERATURE, TOP_P);
                case AUTONOMY, PICK_MODEL, JOKES_FILE, MARKER_LIST, DEATH_LIST, KEYS, MICROPHONE_KEY -> Set.of();
            };
        };
    }

    private static void findMissing(UnmodifiableConfig section, Set<ConfigValue<?>> editable, Set<String> missing) {
        for (var item : section.entrySet()) {
            Object entry = item.getValue();
            if (entry instanceof UnmodifiableConfig child) {
                findMissing(child, editable, missing);
            } else if (entry instanceof ConfigValue<?> setting && !editable.contains(setting)) {
                missing.add(String.join(".", setting.getPath()));
            }
        }
    }
}
