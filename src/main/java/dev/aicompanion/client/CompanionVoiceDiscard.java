package dev.aicompanion.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.Optional;

/**
 * A voice transcript dropped because the session changed («Забудь всё»): the phrase is not shown, and the player is told
 * about it only in the same world it was heard in. Leaving the world stays silent.
 */
final class CompanionVoiceDiscard {
    static final String OUTCOME_TEXT = "text", OUTCOME_ERROR = "error";

    /** {@code outcome}: what was dropped, the recognised text or the transcription error, as the journal names it. */
    record Discarded(String outcome, Optional<Component> notice) { }

    private CompanionVoiceDiscard() { }

    static Discarded sessionChanged(Object heardWorld, Object currentWorld, Throwable error) {
        String outcome = error == null ? OUTCOME_TEXT : OUTCOME_ERROR;
        boolean sameWorld = heardWorld != null && currentWorld == heardWorld;
        return new Discarded(outcome, sameWorld ? Optional.of(Component.literal(
                "Фразу, сказанную вместе с просьбой забыть всё, я пропустил. Если она нужна — повтори.").withStyle(ChatFormatting.GRAY))
                : Optional.empty());
    }
}
