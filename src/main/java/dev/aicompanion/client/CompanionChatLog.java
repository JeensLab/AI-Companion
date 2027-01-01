package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;

/** The diagnostic rows of the chat: the words of the player, voice transcripts and the replies of Oleg with their source. */
final class CompanionChatLog {
    private CompanionChatLog() { }

    static void playerMessage(String trace, String source, String text) {
        CompanionDiagnostics.event(trace, "player_message", "source", source, "text", text);
    }

    static void companionReply(String trace, String source, String text) {
        CompanionDiagnostics.event(trace, "companion_reply", "source", source, "text", text);
    }
}
