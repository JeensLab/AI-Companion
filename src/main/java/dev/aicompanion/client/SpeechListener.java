package dev.aicompanion.client;

/** Who turns the microphone into text. Pure, so a GameTest checks the rule without a client or a network. */
public enum SpeechListener {
    INWORLD, ELEVENLABS, OPENROUTER, NONE;

    /**
     * The selected voice service when its key is set; otherwise the OpenRouter key of the dialogue, so talking to the
     * companion needs no second service. {@code openRouterKey} is blank when the dialogue goes to another server;
     * {@code openRouterAllowed} is the «Микрофон через OpenRouter» switch.
     */
    public static SpeechListener choose(SpeechProvider provider, String speechKey, String openRouterKey, boolean openRouterAllowed) {
        if (!speechKey.isBlank()) return switch (provider) {
            case INWORLD -> INWORLD;
            case ELEVENLABS -> ELEVENLABS;
        };
        return !openRouterAllowed || openRouterKey.isBlank() ? NONE : OPENROUTER;
    }
}
