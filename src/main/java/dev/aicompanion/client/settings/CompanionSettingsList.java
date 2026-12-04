package dev.aicompanion.client.settings;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;

final class CompanionSettingsList extends ContainerObjectSelectionList<CompanionSettingsList.Row> {
    private static final int GUTTER = 7;

    CompanionSettingsList(Minecraft minecraft, int x, int y, int width, int height, int step) {
        super(minecraft, width + 2 * GUTTER, height, y, step);
        setX(x - GUTTER);
    }

    @Override public int getRowWidth() { return getWidth() - 2 * GUTTER; }
    @Override protected int getScrollbarPosition() { return getRight() - SCROLLBAR_WIDTH; }
    @Override protected void renderListBackground(GuiGraphics graphics) { }
    @Override protected void renderListSeparators(GuiGraphics graphics) { }

    void addRow(AbstractWidget... widgets) {
        addEntry(new Row(List.of(widgets), 0));
    }

    void addGuide(List<AbstractWidget> lines, int panelBottom, Consumer<AbstractWidget> addWidget) {
        int lineStep = itemHeight / 2;
        int guideHeight = (lines.size() - 1) * lineStep + lines.getLast().getHeight();
        int nextRowY = getRowTop(getItemCount());
        if (nextRowY + guideHeight <= getBottom()) {
            int settingsBottom = getRowTop(getItemCount() - 1) + children().getLast().children().getFirst().getHeight();
            int y = settingsBottom + (panelBottom - settingsBottom - guideHeight) / 2;
            setHeight(nextRowY - getY());
            for (var line : lines) {
                line.setY(y);
                addWidget.accept(line);
                y += lineStep;
            }
            return;
        }
        // Two lines of guide text occupy the same scroll distance as one setting.
        for (int i = 0; i < lines.size(); i += 2) {
            addEntry(new Row(List.copyOf(lines.subList(i, Math.min(i + 2, lines.size()))), lineStep));
        }
    }

    void clearRows() {
        setFocused(null);
        clearEntries();
    }

    void restoreButtonFocus(String label) {
        for (Row row : children()) {
            for (var widget : row.children()) {
                if (widget.active && widget.getMessage().getString().equals(label)) {
                    setFocused(row);
                    row.setFocused(widget);
                    return;
                }
            }
        }
    }

    static final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private final List<AbstractWidget> widgets;

        private final int lineStep;

        Row(List<AbstractWidget> widgets, int lineStep) {
            this.widgets = widgets;
            this.lineStep = lineStep;
        }

        @Override public List<AbstractWidget> children() {
            // A number's label only draws text; keyboard navigation should land on its field.
            return widgets.getFirst() instanceof CompanionNumberRow ? List.of(widgets.getLast()) : widgets;
        }

        @Override public List<AbstractWidget> narratables() { return children(); }

        @Override public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                                     int mouseX, int mouseY, boolean hovered, float delta) {
            for (var widget : widgets) {
                widget.setY(top);
                widget.render(graphics, hovered ? mouseX : Integer.MIN_VALUE, mouseY, delta);
                top += lineStep;
            }
        }
    }
}
