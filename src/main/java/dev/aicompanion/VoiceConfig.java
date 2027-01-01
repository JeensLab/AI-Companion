package dev.aicompanion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Voice playback and thinking-sound settings. Defined on the single specification builder. */
public final class VoiceConfig {
    private static final ModConfigSpec.Builder BUILDER = SettingsSpec.BUILDER;

    public static final ModConfigSpec.IntValue VOICE_DISTANCE = BUILDER.defineInRange("voiceDistance", 32, 8, 64);

    public static final ModConfigSpec.BooleanValue WINDOWS_VOICE = BUILDER
            .comment("Without a key for the selected speech provider, speak with an installed Russian Windows voice.")
            .define("windowsVoice", true);

    public static final ModConfigSpec.BooleanValue MACOS_VOICE = BUILDER
            .comment("Without a key for the selected speech provider, speak with an installed Russian macOS voice.")
            .define("macosVoice", true);

    public static final ModConfigSpec.BooleanValue THINKING_SOUND = BUILDER
            .comment("While the model is slow to answer (over 0.7 s), he says a short «Хм.» or «Так…» in his own voice, never over his speech. With a cloud voice each of the four lines is synthesized once per game, one after another; after an error not again until the voice or key changes, or 10 minutes pass.")
            .translation("config.aicompanion.thinking_sound")
            .define("thinkingSound", true);

    /** Whether his words also show in a bubble beside his head. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SPEECH_BUBBLE = BUILDER
            .comment("Show the companion's words in a bubble beside his head while his voice sounds, or for 2 to 8 seconds without one; the chat is as before.")
            .translation("config.aicompanion.speech_bubble")
            .define("speechBubble", true);

    private VoiceConfig() {}
}
