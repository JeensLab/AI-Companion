package dev.aicompanion;

import dev.aicompanion.client.SpeechProvider;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Connection, model, sampling and speech-provider settings. Defined on the single specification builder. */
public final class ConnectionConfig {
    private static final ModConfigSpec.Builder BUILDER = SettingsSpec.BUILDER;

    public static final ModConfigSpec.ConfigValue<String> API_KEY = BUILDER
            .comment("Your provider's API key: OpenRouter or direct OpenAI; usually not needed for a local server. Stored in the local Minecraft config folder.")
            .translation("config.aicompanion.api_key")
            .define("apiKey", "");

    public static final ModConfigSpec.ConfigValue<String> MODEL = BUILDER
            .comment("Model ID: an OpenRouter model such as deepseek/deepseek-v4.1-flash, or openrouter/auto to let OpenRouter choose; gpt-6-luna or gpt-6.1-terra for direct OpenAI; a loaded model name for a local server.")
            .translation("config.aicompanion.model")
            .define("model", "deepseek/deepseek-v4.1-flash");

    public static final ModConfigSpec.ConfigValue<String> API_URL = BUILDER
            .comment("Empty means OpenRouter. https://api.openai.com/v1 uses Responses API directly; compatible/local servers keep Chat Completions, e.g. http://localhost:11434/v1 for Ollama or http://localhost:1234/v1 for LM Studio.")
            .translation("config.aicompanion.api_url")
            .define("apiUrl", "");

    /** Off by default: on a full prompt the model spent 2263 hidden reasoning tokens and 100 s before the plan. */
    public static final ModConfigSpec.BooleanValue THINKING = BUILDER
            .comment("Let the model reason before answering. Off: the same prompt is answered in seconds instead of minutes. On: the server's own default — slower, and sometimes a more careful choice of materials.")
            .translation("config.aicompanion.model_thinking")
            .define("thinking", false);

    /** Empty means «не задавать»: the server's own sampling, unchanged. The mod imposes no range: models differ. */
    public static final ModConfigSpec.ConfigValue<String> TEMPERATURE = BUILDER
            .comment("Sampling temperature, sent as typed (dot or comma, negative too); the acceptable range depends on your model, and a value it rejects comes back as its own error. Empty keeps the model server's own default.")
            .translation("config.aicompanion.temperature")
            .define("temperature", "");

    /** Empty means «не задавать»: the server's own sampling, unchanged. The mod imposes no range: models differ. */
    public static final ModConfigSpec.ConfigValue<String> TOP_P = BUILDER
            .comment("Nucleus sampling top_p, sent as typed (dot or comma, negative too); the acceptable range depends on your model, and a value it rejects comes back as its own error. Empty keeps the model server's own default.")
            .translation("config.aicompanion.top_p")
            .define("topP", "");

    public static final ModConfigSpec.EnumValue<SpeechProvider> SPEECH_PROVIDER = BUILDER
            .comment("Cloud provider for microphone transcription and voice synthesis.")
            .translation("config.aicompanion.speech_provider")
            .defineEnum("speechProvider", SpeechProvider.INWORLD);

    public static final ModConfigSpec.ConfigValue<String> INWORLD_API_KEY = BUILDER
            .comment("Inworld Basic credential copied from the Inworld portal.")
            .translation("config.aicompanion.inworld_api_key")
            .define("inworldApiKey", "");

    public static final ModConfigSpec.ConfigValue<String> INWORLD_VOICE_ID = BUILDER
            .comment("Inworld voice ID used for the companion's speech.")
            .translation("config.aicompanion.inworld_voice_id")
            .define("inworldVoiceId", "Ashley");

    public static final ModConfigSpec.ConfigValue<String> ELEVENLABS_API_KEY = BUILDER
            .comment("Your ElevenLabs API key. Stored locally in the Minecraft config folder.")
            .translation("config.aicompanion.elevenlabs_api_key")
            .define("elevenLabsApiKey", "");

    public static final ModConfigSpec.ConfigValue<String> ELEVENLABS_VOICE_ID = BUILDER
            .comment("ElevenLabs voice ID used for the companion's speech.")
            .translation("config.aicompanion.elevenlabs_voice_id")
            .define("elevenLabsVoiceId", "");

    /** Whether the microphone may go to OpenRouter when the selected voice service has no key. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue OPENROUTER_MICROPHONE = BUILDER
            .comment("Without a key for the selected speech provider, the push-to-talk recording is transcribed by an OpenRouter model with the dialogue's OpenRouter key; OpenRouter and the model's provider receive the audio. Off: the microphone needs the voice service's key, as before.")
            .translation("config.aicompanion.openrouter_microphone")
            .define("openRouterMicrophone", true);

    public static ModConfigSpec.ConfigValue<String> speechKey(SpeechProvider provider) {
        return switch (provider) {
            case INWORLD -> INWORLD_API_KEY;
            case ELEVENLABS -> ELEVENLABS_API_KEY;
        };
    }

    public static ModConfigSpec.ConfigValue<String> speechVoiceId(SpeechProvider provider) {
        return switch (provider) {
            case INWORLD -> INWORLD_VOICE_ID;
            case ELEVENLABS -> ELEVENLABS_VOICE_ID;
        };
    }

    private ConnectionConfig() {}
}
