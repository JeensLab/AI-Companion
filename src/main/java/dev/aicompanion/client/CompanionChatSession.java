package dev.aicompanion.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * The state of one client chat session: the lines of the window, the input history, the world they belong to and the
 * death places the last answer was about. A controller owns it, so two sessions do not share lines through static fields.
 */
public final class CompanionChatSession {
    private static final int MAX_HISTORY_LINES = 200;
    private final List<Component> conversation = new ArrayList<>();
    private final CompanionShownWorld shownWorld = new CompanionShownWorld();
    private final CompanionChatInputHistory inputHistory = new CompanionChatInputHistory();
    record DiscussedDeaths(WeakReference<LocalPlayer> player, WeakReference<ClientLevel> world, List<GlobalPos> places,
                           GlobalPos offeredRoute) { }
    private DiscussedDeaths discussedDeaths;
    private long deathConversationTurn;
    /** {@code sight} of the voice message on its way to the model. */
    private String voiceSight = "auto";
    private long helmPauseGeneration;
    /** When the chat last said the bag note of a stopped sorting. */
    private long bagNoteAt;

    /** Opens the screen: the arrow keys start from the newest line, and a fresh session greets the player once. */
    synchronized void greet(String companionName) {
        inputHistory.resetNavigation();
        if (conversation.isEmpty()) conversation.add(Component.literal(companionName + ": Привет!").withStyle(ChatFormatting.AQUA));
    }

    /** The lines as the window draws them. */
    List<Component> lines() { return conversation; }

    CompanionChatInputHistory inputHistory() { return inputHistory; }

    synchronized void appendHistory(Component line) {
        conversation.add(line);
        while (conversation.size() > MAX_HISTORY_LINES) conversation.removeFirst();
    }

    /**
     * The oldest «...» belongs to this reply: requests are answered in order. Only the last line was checked before, so a
     * message typed while waiting («забудь всё», a second request) left a grey «...» for good (review of PR #19).
     */
    synchronized void dropThinkingLine() {
        for (var it = conversation.iterator(); it.hasNext(); ) {
            if (it.next().getString().equals("...")) { it.remove(); return; }
        }
    }

    synchronized void enterWorld(String world) {
        shownWorld.enter(world, conversation);
    }

    DiscussedDeaths discussedDeaths() { return discussedDeaths; }

    void discussedDeaths(DiscussedDeaths value) { discussedDeaths = value; }

    long deathConversationTurn() { return deathConversationTurn; }

    void nextDeathConversationTurn() { deathConversationTurn++; }

    String voiceSight() { return voiceSight; }

    void voiceSight(String value) { voiceSight = value; }

    long helmPauseGeneration() { return helmPauseGeneration; }

    void helmPaused() { helmPauseGeneration++; }

    long bagNoteAt() { return bagNoteAt; }

    void bagNoteAt(long value) { bagNoteAt = value; }
}
