package dev.aicompanion.client;

import dev.aicompanion.client.CompanionBuildList.Line;

import java.util.List;

/**
 * The arithmetic of a build list pane: line heights, scroll bounds, the scrollbar thumb, dragging and the row under
 * the mouse. No widgets or fonts, so the GameTest checks it directly.
 */
final class CompanionBuildListModel {
    static final int ROW = 14;
    static final int BUILDING_ROW = 24;
    private static final int THUMB_MIN_HEIGHT = 8;
    private final boolean choosing;
    private List<Line> lines;
    private int height;
    private double scroll, dragOffset;
    private boolean draggingBar;

    CompanionBuildListModel(List<Line> lines, boolean choosing) {
        this.lines = lines;
        this.choosing = choosing;
    }

    void setLines(List<Line> updated, boolean reset) {
        lines = updated;
        if (reset) scroll = 0;
        scrollBy(0);
    }

    void setHeight(int value) {
        height = value;
        scrollBy(0);
    }

    int height() { return height; }

    List<Line> lines() { return lines; }

    int lineHeight(Line line) { return line.name() != null ? BUILDING_ROW : ROW; }

    int top(int index) {
        if (!choosing) return index * ROW;
        int y = 0;
        for (int i = 0; i < index; i++) y += lineHeight(lines.get(i));
        return y;
    }

    int maxScroll() { return Math.max(0, top(lines.size()) - height); }

    boolean hasBar() { return maxScroll() > 0; }

    int thumbHeight() { return Math.min(height, Math.max(THUMB_MIN_HEIGHT, height * height / top(lines.size()))); }

    int thumbTop() { return (int) Math.round((height - thumbHeight()) * scroll / maxScroll()); }

    int offset() { return choosing ? (int) Math.round(scroll) : (int) Math.round(scroll / ROW) * ROW; }

    void scrollBy(double amount) { scroll = Math.clamp(scroll + amount, 0, maxScroll()); }

    double scroll() { return scroll; }

    int indexOf(String name) {
        for (int i = 0; i < lines.size(); i++) if (name.equals(lines.get(i).name())) return i;
        return -1;
    }

    void reveal(String name) {
        int index = indexOf(name);
        if (index < 0) return;
        int top = top(index), bottom = top + lineHeight(lines.get(index));
        if (top < scroll) scrollBy(top - scroll);
        else if (bottom > scroll + height) scrollBy(bottom - (scroll + height));
    }

    /** The line a click at {@code localY} inside the pane takes, or null over a heading or past the list. */
    Line rowAt(double localY) {
        double local = offset() + localY;
        for (Line line : lines) {
            local -= lineHeight(line);
            if (local >= 0) continue;
            return line;
        }
        return null;
    }

    void startDrag(double relativeY) {
        int top = thumbTop(), size = thumbHeight();
        draggingBar = true;
        dragOffset = relativeY >= top && relativeY < top + size ? relativeY - top : size / 2.0;
        dragTo(relativeY);
    }

    void dragTo(double relativeY) {
        scroll = Math.clamp((relativeY - dragOffset) * maxScroll() / Math.max(1, height - thumbHeight()), 0, maxScroll());
    }

    boolean draggingBar() { return draggingBar; }

    boolean stopDrag() {
        boolean dragged = draggingBar;
        draggingBar = false;
        return dragged;
    }
}
