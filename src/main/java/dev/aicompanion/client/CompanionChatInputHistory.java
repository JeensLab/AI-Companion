package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;

/** Sent text kept for the client session, with a draft saved while browsing. */
public final class CompanionChatInputHistory {
    private final List<String> messages = new ArrayList<>();
    private int position;
    private String draft = "";

    public void record(String text, boolean enabled) {
        if (enabled) messages.add(text);
        resetNavigation();
    }

    public void resetNavigation() {
        position = messages.size();
        draft = "";
    }

    /** Returns null if the arrow should keep its normal behavior. */
    public String navigate(String current, int offset, boolean enabled) {
        if (!enabled) return null;
        int next = Math.clamp(position + offset, 0, messages.size());
        if (next == position) return current;
        if (position == messages.size()) draft = current;
        position = next;
        return position == messages.size() ? draft : messages.get(position);
    }
}
