package dev.aicompanion.client;

import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * The chat's history wrapped to the panel, kept from frame to frame: the whole of it (up to two hundred lines) was wrapped anew
 * every frame the chat was open. The font comes from outside, so the server's GameTest checks this without a client.
 */
public final class CompanionChatRows {
    private List<Component> wrapped = List.of();
    private List<FormattedCharSequence> rows = List.of();
    private int width = -1;

    /** The rows of these lines at this width: wrapped again only when a line came or went, or the panel changed its width. */
    public List<FormattedCharSequence> of(List<Component> lines, int panelWidth, BiFunction<Component, Integer, List<FormattedCharSequence>> split) {
        if (panelWidth == width && lines.equals(wrapped)) return rows;
        wrapped = List.copyOf(lines);
        width = panelWidth;
        rows = new ArrayList<>();
        for (Component line : wrapped) rows.addAll(split.apply(line, panelWidth));
        return rows;
    }
}
