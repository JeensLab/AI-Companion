package dev.aicompanion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** On-screen display and local diagnostics settings. Defined on the single specification builder. */
public final class DisplayConfig {
    private static final ModConfigSpec.Builder BUILDER = SettingsSpec.BUILDER;

    public static final ModConfigSpec.BooleanValue COMPANION_MARKER = BUILDER
            .comment("Outline the companion through walls when he is out of sight, and mark him on the screen when he is too far to be seen (toggled with the key G).")
            .define("companionMarker", true);

    public static final ModConfigSpec.BooleanValue COMPANION_CAMERA = BUILDER
            .comment("Allow the camera key to toggle a first-person view through your companion's eyes. Off returns to your view.")
            .translation("config.aicompanion.companion_camera")
            .define("companionCamera", true);

    public static final ModConfigSpec.BooleanValue MOOD_PANEL = BUILDER
            .comment("Show the companion's mood, bond and character as a thin panel on the right of the screen (toggled with the key N).")
            .define("moodPanel", true);

    public static final ModConfigSpec.BooleanValue DAMAGE_NUMBERS = BUILDER
            .comment("Show above the companion, to his owner, the health he lost or regained and «блок» when his shield stopped a hit.")
            .define("damageNumbers", true);

    /** The owner's pick of 30.12: the bar with numbers, or hearts and chestplates like the player's own. */
    public static final ModConfigSpec.BooleanValue HEALTH_HEARTS = BUILDER
            .comment("Show the companion's health and armor over his head as hearts and chestplates, like the player's own; off: a bar with numbers.")
            .define("healthHearts", false);

    public static final ModConfigSpec.BooleanValue DIAGNOSTICS = BUILDER
            .comment("Write local diagnostic events, dialogue and game state to logs/aicompanion. May include private conversations and coordinates.")
            .define("diagnosticLogging", true);

    public static final ModConfigSpec.BooleanValue CHAT_INPUT_HISTORY = BUILDER
            .comment("Recall messages sent in the companion chat with Up and Down. Off: new messages are not recorded and recall is disabled.")
            .translation("config.aicompanion.chat_input_history")
            .define("chatInputHistory", true);

    private DisplayConfig() {}
}
