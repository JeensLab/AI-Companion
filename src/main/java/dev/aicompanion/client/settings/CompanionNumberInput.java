package dev.aicompanion.client.settings;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.OptionalInt;

/** What a number field of the settings keeps: a whole number of plain digits inside the setting's own range of the config. */
public final class CompanionNumberInput {
    private CompanionNumberInput() {}

    public static int min(ModConfigSpec.IntValue setting) { return setting.getSpec().<Integer>getRange().getMin(); }
    public static int max(ModConfigSpec.IntValue setting) { return setting.getSpec().<Integer>getRange().getMax(); }

    /** The number typed, or empty when it is not plain ASCII digits, too long for an int or outside the range. */
    public static OptionalInt parse(String text, ModConfigSpec.IntValue setting) {
        if (text.isEmpty() || text.length() > 9 || !text.chars().allMatch(ch -> ch >= '0' && ch <= '9')) return OptionalInt.empty();
        int value = Integer.parseInt(text);
        return value < min(setting) || value > max(setting) ? OptionalInt.empty() : OptionalInt.of(value);
    }

    /**
     * The value to keep while the field reads {@code text}: the number typed, or the one the screen opened with when the text
     * is wrong. Saved key by key, «93» passes through a valid «9»; a wrong whole must not leave that half in the config.
     */
    public static int kept(String text, ModConfigSpec.IntValue setting, int opened) { return parse(text, setting).orElse(opened); }
}
