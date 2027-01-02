package dev.aicompanion.client.settings;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

import static dev.aicompanion.OpenRouterConfig.*;
import static dev.aicompanion.client.settings.CompanionSettingsCatalog.*;

/** Compares the registered config with the controls reachable from «Все настройки» (all settings). */
public final class SettingsMenuCoverage {
    public static void main(String[] args) throws Exception {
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
        dev.aicompanion.client.ChatWindowCheck.run();
        checkWorldCommentsSwitch();
        checkFoeCallSwitch();
        checkBuildingCallSwitch();
        checkKeyClash();
        checkActionRegistry();
        dev.aicompanion.client.OutfitFilesCheck.run();
        dev.aicompanion.client.SessionCleanupCheck.run();
        SettingsTransferCheck.run();
    }

    /** Every catalog link action has a handler in the screen's registry. */
    private static void checkActionRegistry() {
        new CompanionSettingsActions();
    }

    /** The keys page names what else answers to a key of the mod in the world, and no key that is free there. */
    private static void checkKeyClash() {
        KeyMapping ours = key("ours", KeyConflictContext.IN_GAME, GLFW.GLFW_KEY_B, dev.aicompanion.client.AICompanionClient.KEY_CATEGORY);
        KeyMapping waypoint = key("waypoint", KeyConflictContext.UNIVERSAL, GLFW.GLFW_KEY_B, "key.categories.map");
        KeyMapping[] all = {ours, waypoint,
                key("other_key", KeyConflictContext.IN_GAME, GLFW.GLFW_KEY_J, "key.categories.map"),
                key("in_a_screen", KeyConflictContext.GUI, GLFW.GLFW_KEY_B, "key.categories.map"),
                key("creative_toolbar", KeyConflictContext.UNIVERSAL, GLFW.GLFW_KEY_B, KeyMapping.CATEGORY_CREATIVE),
                new KeyMapping("with_ctrl", KeyConflictContext.IN_GAME, KeyModifier.CONTROL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.map")};
        String named = CompanionKeyClash.with(ours, all);
        if (!named.equals("waypoint")) throw new AssertionError("On the same key as ours: «" + named + "» instead of the waypoint alone");
        ours.setKey(InputConstants.UNKNOWN);
        waypoint.setKey(InputConstants.UNKNOWN);
        if (!CompanionKeyClash.with(ours, all).isEmpty()) throw new AssertionError("Two actions without a key are named as a clash");
    }

    private static KeyMapping key(String name, KeyConflictContext where, int code, String category) {
        return new KeyMapping(name, where, InputConstants.Type.KEYSYM, code, category);
    }

    /** The switch for his words on the weather and a blast sits in the group of «he speaks on his own», found by a search for «погод». */
    private static void checkWorldCommentsSwitch() {
        for (Section section : SECTIONS) for (Group group : section.groups()) {
            boolean beside = group.entries().stream().anyMatch(e -> e instanceof Toggle t && t.setting() == AUTONOMOUS_SPEECH);
            for (Entry entry : group.entries()) if (beside && entry instanceof Toggle t && t.setting() == WORLD_COMMENTS
                    && (t.label() + " " + t.hint()).toLowerCase(java.util.Locale.ROOT).contains("погод")) return;
        }
        throw new AssertionError("The weather and blast switch is not by «speaks on his own» or not found by a search for «погод»");
    }

    /** The switch for the name of a monster newly seen sits in the group of «he speaks on his own», with its pause, and a search for «монстр» finds both. */
    private static void checkFoeCallSwitch() {
        int found = 0;
        for (Section section : SECTIONS) for (Group group : section.groups()) {
            boolean beside = group.entries().stream().anyMatch(e -> e instanceof Toggle t && t.setting() == AUTONOMOUS_SPEECH);
            for (Entry entry : group.entries()) {
                boolean foe = entry instanceof Toggle t && t.setting() == FOE_CALL || entry instanceof NumberOption n && n.setting() == FOE_CALL_SECONDS;
                if (!foe) continue;
                String keywords = section.title() + " " + group.title() + " " + entry.label() + " " + entry.hint();
                if (!beside || !keywords.toLowerCase(java.util.Locale.ROOT).contains("монстр"))
                    throw new AssertionError("The monster-name setting «" + entry.label() + "» is not by «speaks on his own» or not found by a search for «монстр»");
                found++;
            }
        }
        if (found != 2) throw new AssertionError("The monster-name switch and its pause must both be in CompanionSettingsCatalog, found " + found);
    }

    /** The switch for his word on a building sits in the group of «he speaks on his own», found by a search for «постройк». */
    private static void checkBuildingCallSwitch() {
        for (Section section : SECTIONS) for (Group group : section.groups()) {
            boolean beside = group.entries().stream().anyMatch(e -> e instanceof Toggle t && t.setting() == AUTONOMOUS_SPEECH);
            for (Entry entry : group.entries()) if (beside && entry instanceof Toggle t && t.setting() == BUILDING_CALL
                    && (t.label() + " " + t.hint()).toLowerCase(java.util.Locale.ROOT).contains("постройк")) return;
        }
        throw new AssertionError("The building switch is not by «speaks on his own» or not found by a search for «постройк»");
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
