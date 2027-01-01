package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;

/**
 * The diagnostic rows of the chat carry metadata only: the words of the player, voice transcripts and the replies of
 * Oleg never enter the journal. Length and source keep the events useful for debugging.
 */
final class CompanionChatLog {
    private CompanionChatLog() { }

    static void playerMessage(String trace, String source, String text) {
        CompanionDiagnostics.event(trace, "player_message", "source", source, "textLength", text == null ? 0 : text.length());
    }

    static void companionReply(String trace, String source, String text) {
        CompanionDiagnostics.event(trace, "companion_reply", "source", source, "textLength", text == null ? 0 : text.length());
    }
}
