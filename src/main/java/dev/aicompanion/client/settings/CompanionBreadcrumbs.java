package dev.aicompanion.client.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static dev.aicompanion.client.settings.CompanionMenuStyle.ACCENT;
import static dev.aicompanion.client.settings.CompanionMenuStyle.HOVERED_SURFACE;
import static dev.aicompanion.client.settings.CompanionMenuStyle.INK;
import static dev.aicompanion.client.settings.CompanionMenuStyle.MUTED;

final class CompanionBreadcrumbs {
    private static final String SEPARATOR = " / ";

    static List<AbstractWidget> layout(CompanionMenuPage current, Font font, int x, int centerY, int width,
                                       Consumer<CompanionMenuPage> open) {
        var pages = new ArrayList<CompanionMenuPage>();
        Screen screen = current;
        while (screen instanceof CompanionMenuPage page && page.showTitleInHeader()) {
            pages.addFirst(page);
            screen = page.parent;
        }
        var widgets = new ArrayList<AbstractWidget>();
        if (screen instanceof CompanionSettingsScreen hub) {
            var home = new HomeButton(x, centerY, button -> open.accept(hub));
            widgets.add(home);
            int inset = home.getWidth() + 3;
            x += inset;
            width -= inset;
        }
        var titles = pages.stream().map(page -> page.getTitle().getString()).toList();
        String fullPath = String.join(SEPARATOR, titles);
        int total = font.width(fullPath);
        int split = pages.size();
        if (total > width) {
            // Prefer a line break between pages before shortening any label.
            int prefix = 0, best = total;
            for (int i = 1; i < pages.size(); i++) {
                prefix += font.width(titles.get(i - 1)) + font.width(SEPARATOR);
                int longerRow = Math.max(prefix, total - prefix);
                if (longerRow < best) {
                    best = longerRow;
                    split = i;
                }
            }
        }

        int rowHeight = font.lineHeight + 1;
        int y = centerY - font.lineHeight / 2;
        if (split < pages.size()) y -= rowHeight / 2;
        int start = 0;
        while (start < pages.size()) {
            int end = start == 0 ? split : pages.size();
            int separators = end - start - (end == pages.size() ? 1 : 0);
            int budget = width - separators * font.width(SEPARATOR);
            int[] lengths = titles.subList(start, end).stream().mapToInt(font::width).sorted().toArray();
            int cap = labelWidthLimit(lengths, budget);
            int left = x;
            for (int i = start; i < end; i++) {
                String title = titles.get(i);
                boolean clipped = font.width(title) > cap;
                String label = clipped ? font.plainSubstrByWidth(title, Math.max(0, cap - font.width("…"))) + "…" : title;
                var target = pages.get(i);
                var text = Component.literal(label).withColor((target == current ? INK : MUTED) & 0xffffff);
                int w = font.width(text);
                var link = new PlainTextButton(left, y, w, rowHeight, text, b -> open.accept(target), font);
                link.setTabOrderGroup(1);
                if (clipped) link.setTooltip(Tooltip.create(Component.literal(fullPath), target.getTitle()));
                widgets.add(link);
                left += w;
                if (i + 1 < pages.size()) {
                    var separator = new StringWidget(Component.literal(SEPARATOR), font).setColor(MUTED);
                    separator.setPosition(left, y);
                    widgets.add(separator);
                    left += separator.getWidth();
                }
            }
            start = end;
            y += rowHeight;
        }
        return widgets;
    }

    // Short names keep their natural width. Longer names share the remaining space.
    private static int labelWidthLimit(int[] sortedWidths, int available) {
        for (int i = 0; i < sortedWidths.length; i++) {
            int share = available / (sortedWidths.length - i);
            if (sortedWidths[i] >= share) return share;
            available -= sortedWidths[i];
        }
        return sortedWidths[sortedWidths.length - 1];
    }

    private CompanionBreadcrumbs() {}

    private static final class HomeButton extends Button {
        private static final int SIZE = 16;
        private static final Component LABEL = Component.literal("Главный экран настроек");

        HomeButton(int x, int centerY, OnPress open) {
            super(x, centerY - SIZE / 2, SIZE, SIZE, LABEL, open, DEFAULT_NARRATION);
            setTooltip(Tooltip.create(LABEL));
            setTabOrderGroup(1);
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            boolean highlighted = isHoveredOrFocused();
            if (highlighted) g.fill(getX(), getY(), getRight(), getBottom(), HOVERED_SURFACE);
            int color = highlighted ? ACCENT : MUTED;
            int peakX = getX() + SIZE / 2;
            int top = getY() + 3;
            for (int row = 0; row <= 5; row++) {
                g.fill(peakX - row, top + row, peakX + row + 1, top + row + 1, color);
            }
            g.fill(peakX - 4, top + 6, peakX + 5, top + 7, color);
            g.fill(peakX - 4, top + 7, peakX - 1, top + 10, color);
            g.fill(peakX + 2, top + 7, peakX + 5, top + 10, color);
        }
    }
}
