package dev.aicompanion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** The one specification builder every settings domain defines its fields on. */
final class SettingsSpec {
    static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private SettingsSpec() {}
}
