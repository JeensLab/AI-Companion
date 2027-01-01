package dev.aicompanion.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildSummary;
import dev.aicompanion.entity.CompanionFoundation;
import dev.aicompanion.entity.CompanionBuildSummary.Who;
import dev.aicompanion.entity.CompanionVillageBuildings;
import dev.aicompanion.entity.CompanionVillageBuildings.Building;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static dev.aicompanion.client.settings.CompanionMenuStyle.*;

/** One catalogue for cursor selection and the in-world placement HUD. */
final class CompanionBuildingsScreen extends Screen {
    private static final int HEADER = 19, MATERIAL_HEADER = 25, ROW = 14;
    private static final int BACKGROUND = FastColor.ARGB32.color(213, PANEL);
    private static final int PLAYER_MATERIAL = 0xffffca73;
    private static final Map<String, String> KIND_NAMES = Map.of("дом", "Стандартные дома", "кузница", "Кузницы", "храм", "Храмы", "башня", "Башни", "стена", "Стены", "сарай", "Сараи", "мостик", "Мосты");
    private final List<Line> entries;
    private final List<String> buildings;
    private final ListPane catalogue;
    private final ListPane materials = new ListPane("Материалы", List.of(), false);
    private final CompanionClientSession session;
    private String chosen;
    private boolean requesting;
    private int summaryDelay, panelWidth, panelBottom, divider;
    private Button narrower, wider, shorter, longer, material;

    CompanionBuildingsScreen(String name, CompanionClientSession session) {
        super(Component.literal("Стройка"));
        this.session = session;
        entries = catalogueLines(OpenRouterConfig.BUILD_FOUNDATION.get(), name);
        buildings = entries.stream().map(Line::name).filter(Objects::nonNull).toList();
        catalogue = new ListPane("Постройки", entries, true);
        chosen = name != null && buildings.contains(name) ? name : buildings.stream().filter(building -> !isFoundation(building)).findFirst().orElseThrow();
    }

    private static boolean isFoundation(String name) { return CompanionFoundation.NAME.equals(name); }
    String chosen() { return chosen; }
    int panelWidth() { return panelWidth; }

    @Override protected void init() {
        addRenderableWidget(catalogue);
        addRenderableWidget(materials);
        narrower = dimensionButton("−", "Уменьшить ширину", true, -1);
        wider = dimensionButton("+", "Увеличить ширину", true, 1);
        shorter = dimensionButton("−", "Уменьшить глубину", false, -1);
        longer = dimensionButton("+", "Увеличить глубину", false, 1);
        material = addWidget(new FoundationButton(60, "", CompanionGhostPlacement::changeFoundationMaterial));
        layout(width, height);
        revealChosen();
    }

    private Button dimensionButton(String sign, String hint, boolean width, int by) {
        var button = new FoundationButton(16, sign, () -> CompanionGhostPlacement.adjustFoundation(width, by));
        button.setTooltip(Tooltip.create(Component.literal(hint)));
        return addWidget(button);
    }

    private final class FoundationButton extends Button {
        FoundationButton(int width, String label, Runnable action) {
            super(0, 0, width, ROW, Component.literal(label), button -> action.run(), DEFAULT_NARRATION);
        }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean focused = active && isHoveredOrFocused();
            drawSurface(graphics, getX(), getY(), getWidth(), getHeight(), focused, focused ? 175 : 68);
            String label = font.plainSubstrByWidth(getMessage().getString(), getWidth() - 4);
            graphics.drawCenteredString(font, label, getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2,
                    !active ? MUTED : focused ? ACCENT : INK);
        }
    }

    @Override protected void setInitialFocus() { setInitialFocus(catalogue); }

    private void layout(int screenWidth, int screenHeight) {
        panelWidth = Math.min(160, screenWidth * 2 / 5);
        panelBottom = screenHeight - (panelWidth > screenWidth / 2 - 94 ? 51 : 0);
        int rows = (panelBottom - HEADER - MATERIAL_HEADER - 4) / ROW;
        divider = HEADER + (rows + 1) / 2 * ROW + 2;
        boolean foundation = isFoundation(chosen);
        if (foundation) divider = Math.min(divider, panelBottom - 66);
        boolean sizing = foundation && !CompanionGhostPlacement.foundationLinked();
        narrower.visible = wider.visible = shorter.visible = longer.visible = sizing;
        material.visible = foundation;
        materials.visible = !foundation;
        narrower.setPosition(6, divider + 12);
        wider.setPosition(panelWidth - 22, divider + 12);
        shorter.setPosition(6, divider + 28);
        longer.setPosition(panelWidth - 22, divider + 28);
        material.setPosition(6, divider + (sizing ? 44 : 26));
        material.setWidth(panelWidth - 12);
        catalogue.place(HEADER, divider);
        materials.place(divider + MATERIAL_HEADER, panelBottom);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }
    @Override public void onClose() { CompanionGhostPlacement.cancelOrder(); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderPanel(graphics, mouseX, mouseY, partialTick);
        CompanionGhostPanel.hints(graphics, this);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        return CompanionGhostPlacement.wheel(dy, x < panelWidth);
    }

    void cycle(int steps) {
        int next = buildings.indexOf(chosen) - steps;
        select(buildings.get(Math.floorMod(next, buildings.size())), false);
        revealChosen();
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (x >= panelWidth && (button == 0 || button == 1) && CompanionBuildSites.clickButton(session)) return true;
        if (button != 0 || x < panelWidth) return super.mouseClicked(x, y, button);
        CompanionGhostPlacement.aim();
        return true;
    }

    void renderHud(GuiGraphics graphics) {
        layout(graphics.guiWidth(), graphics.guiHeight());
        renderPanel(graphics, -1, -1, 0);
    }

    private void renderPanel(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, panelWidth, panelBottom, BACKGROUND);
        // On a narrow window keep the strip alongside the hotbar without covering its slots.
        if (panelBottom < graphics.guiHeight())
            graphics.fill(0, panelBottom, graphics.guiWidth() / 2 - 94, graphics.guiHeight(), BACKGROUND);
        graphics.fill(0, 0, panelWidth, 1, ACCENT);
        graphics.fill(panelWidth - 1, 1, panelWidth, panelBottom, LINE);
        graphics.fill(0, divider, panelWidth, divider + 1, LINE);
        graphics.fill(0, panelBottom - 1, panelWidth, panelBottom, LINE);
        graphics.drawString(font, title, 7, 5, INK, false);

        String key = CompanionGhostPlacement.keyName(CompanionGhostPlacement.OPEN);
        int keyWidth = Math.min(font.width(key) + 8, panelWidth / 3);
        String action = minecraft.screen == this ? "Закрыть" : "Курсор";
        int actionX = panelWidth - keyWidth - 10 - font.width(action);
        if (actionX > font.width(title) + 12) graphics.drawString(font, action, actionX, 5, MUTED, false);
        drawSurface(graphics, panelWidth - keyWidth - 5, 3, keyWidth, 13, true, 160);
        graphics.drawCenteredString(font, font.plainSubstrByWidth(key, keyWidth - 4), panelWidth - keyWidth / 2 - 5, 6, ACCENT);
        catalogue.render(graphics, mouseX, mouseY, partialTick);

        if (isFoundation(chosen)) { renderFoundation(graphics, mouseX, mouseY, partialTick); return; }
        graphics.drawString(font, "Материалы", 7, divider + 4, ACCENT, false);
        String counts = "В сумке / нужно";
        if (font.width(counts) + font.width("Материалы") + 20 > panelWidth) counts = "Есть / надо";
        int countWidth = Math.min(font.width(counts), panelWidth - font.width("Материалы") - 22);
        drawLabel(graphics, counts, panelWidth - countWidth - 10, divider + 4, countWidth, MUTED);
        graphics.drawString(font, fit(display(chosen), panelWidth - 14), 7, divider + 15, MUTED, false);
        materials.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderFoundation(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int width = CompanionGhostPlacement.foundationWidth(), depth = CompanionGhostPlacement.foundationDepth();
        int cost = CompanionGhostPlacement.foundationEstimate();
        String estimate = cost == -2 ? "считаю…" : cost < 0 ? "место не загружено" : "блоков: " + cost;
        drawLabel(graphics, width + "×" + depth + "×1 · " + estimate, 7, divider + 3, panelWidth - 14, ACCENT);
        if (!CompanionGhostPlacement.foundationLinked()) {
            drawLabel(graphics, "Ширина " + width, 26, divider + 15, panelWidth - 50, INK);
            drawLabel(graphics, "Глубина " + depth, 26, divider + 31, panelWidth - 50, INK);
            narrower.render(graphics, mouseX, mouseY, partialTick);
            wider.render(graphics, mouseX, mouseY, partialTick);
            shorter.render(graphics, mouseX, mouseY, partialTick);
            longer.render(graphics, mouseX, mouseY, partialTick);
        } else drawLabel(graphics, "Под выбранный дом", 7, divider + 16, panelWidth - 14, INK);
        material.setMessage(Component.literal(CompanionGhostPlacement.foundationMaterial().label()));
        material.render(graphics, mouseX, mouseY, partialTick);
    }

    void revealChosen() { catalogue.reveal(chosen); }

    void refreshMaterials() {
        if (isFoundation(chosen) || requesting || summaryDelay-- > 0) return;
        String name = chosen;
        requesting = true;
        boolean sent = CompanionGhostPlacement.onServer(player -> CompanionBuildPlacement.summary(player, name), answer -> {
            requesting = false;
            if (!CompanionGhostPlacement.isOpen(this) || !name.equals(chosen)) return;
            summaryDelay = 20;
            materials.replace(materialLines(answer == null ? null : answer.rows(), OpenRouterConfig.BUILD_SITE_CHEST.get()), false);
        });
        if (!sent) {
            requesting = false;
            summaryDelay = 20;
            materials.replace(materialLines(null, false), false);
        }
    }

    private void select(String name, boolean aim) {
        if (!name.equals(chosen)) {
            chosen = name;
            summaryDelay = 0;
            materials.replace(List.of(Line.heading("Читаю материалы…", MUTED)), true);
            CompanionGhostPlacement.choose(name);
            layout(width, height);
            refreshMaterials();
        }
        if (aim && !isFoundation(name)) CompanionGhostPlacement.aim();
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (CompanionGhostPlacement.OPEN.matches(key, scan) && CompanionGhostPlacement.OPEN.getKeyModifier().isActive(null)) {
            // Pass through to keyInput, which distinguishes a fresh press from auto-repeat.
            return false;
        }
        if (CompanionGhostPlacement.previewKey(key, scan)) return true;
        if (isFoundation(chosen) && getFocused() instanceof Button && super.keyPressed(key, scan, modifiers)) return true;
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
            CompanionGhostPlacement.aim();
            return true;
        }
        if (getFocused() != materials) {
            switch (key) {
                case InputConstants.KEY_LEFT -> { cycle(1); return true; }
                case InputConstants.KEY_RIGHT -> { cycle(-1); return true; }
                case InputConstants.KEY_HOME -> { select(buildings.getFirst(), false); revealChosen(); return true; }
                case InputConstants.KEY_END -> { select(buildings.getLast(), false); revealChosen(); return true; }
            }
        }
        switch (key) {
            case InputConstants.KEY_PAGEUP -> { materials.scrollBy(-materials.getHeight()); return true; }
            case InputConstants.KEY_PAGEDOWN -> { materials.scrollBy(materials.getHeight()); return true; }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    record Line(String name, String label, String value, ItemStack icon, int color, String hint) {
        static Line heading(String label, int color) { return new Line(null, label, "", ItemStack.EMPTY, color, ""); }
        static Line dimensionsHeading(String label) { return new Line(null, label, "Ш×Г×В", ItemStack.EMPTY, ACCENT, ""); }
    }

    private static List<Line> catalogueLines(boolean foundationEnabled, String asked) {
        List<Line> lines = new ArrayList<>();
        String group = "";
        for (String name : CompanionVillageBuildings.menu(foundationEnabled, asked)) {
            if (isFoundation(name)) {
                lines.add(Line.heading("Конструкции", ACCENT));
                lines.add(new Line(name, "Фундамент", "", ItemStack.EMPTY, INK, ""));
                continue;
            }
            Building building = CompanionVillageBuildings.find(name);
            int tier = CompanionVillageBuildings.HOMES.indexOf(building) + 1;
            if (tier == 1) lines.add(Line.dimensionsHeading("Дома по уровням"));
            if (tier == 0 && !group.equals(building.kind())) {
                group = building.kind();
                String heading = KIND_NAMES.getOrDefault(group, display(group));
                lines.add("дом".equals(group) ? Line.dimensionsHeading(heading) : Line.heading(heading, ACCENT));
            }
            String label = (tier == 0 ? "" : tier + ". ") + display(name);
            lines.add(new Line(name, label, dimensions(building), ItemStack.EMPTY, INK, ""));
        }
        return List.copyOf(lines);
    }

    static List<Line> materialLines(List<CompanionBuildSummary.Row> rows, boolean chest) {
        if (rows == null) return List.of(Line.heading("Материалы недоступны", MUTED));
        List<Line> lines = new ArrayList<>();
        String companion = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get());
        String destination = CompanionIdentity.DEFAULT_NAME.equalsIgnoreCase(companion)
                ? "Положи в сумку Олега" : "Положи в сумку компаньона";
        addMaterials(lines, rows, Who.PLAYER, chest ? "В сундук или в сумку" : destination, PLAYER_MATERIAL, companion, chest);
        addMaterials(lines, rows, Who.COMPANION, companion + " добудет", ACCENT, companion, chest);
        addMaterials(lines, rows, Who.COVERED, chest ? "Уже есть" : "Уже в сумке", MUTED, companion, chest);
        return List.copyOf(lines);
    }

    private static void addMaterials(List<Line> lines, List<CompanionBuildSummary.Row> rows, Who who, String label, int color, String companion, boolean chest) {
        var group = rows.stream().filter(row -> row.who() == who).toList();
        if (group.isEmpty()) return;
        lines.add(Line.heading(label, color));
        for (var row : group) {
            ItemStack icon = new ItemStack(row.item());
            lines.add(new Line(null, icon.getHoverName().getString(), row.have() + " / " + row.need(), icon, INK, row.hint(companion, chest)));
        }
    }

    static String dimensions(Building building) {
        return building.width() + "×" + building.depth() + "×" + building.height();
    }

    static String display(String name) { return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1); }

    private void drawLabel(GuiGraphics graphics, String label, int x, int y, int room, int color) {
        int width = font.width(label);
        if (width <= room) {
            graphics.drawString(font, label, x, y, color, false);
            return;
        }
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale((float) room / width, 1, 1);
        graphics.drawString(font, label, 0, 0, color, false);
        pose.popPose();
    }

    /** Where a name goes to its second line: at the space or the hyphen that leaves the longer line shortest, never after «4.»; 0 for none. */
    private int split(String label) {
        int best = 0, shortest = Integer.MAX_VALUE;
        for (int i = 1; i < label.length(); i++) {
            if (label.charAt(i - 1) != '-' && (label.charAt(i) != ' ' || label.charAt(i - 1) == '.')) continue;
            int longer = Math.max(font.width(label.substring(0, i)), font.width(label.substring(i).strip()));
            if (longer < shortest) { shortest = longer; best = i; }
        }
        return best;
    }

    private String fit(String label, int room) {
        if (font.width(label) <= room) return label;
        // The trailing number distinguishes otherwise identical building names on narrow screens.
        int lastWord = label.lastIndexOf(' ');
        String end = lastWord >= 0 && lastWord + 1 < label.length() && Character.isDigit(label.charAt(lastWord + 1))
                ? "…" + label.substring(lastWord) : "…";
        return font.plainSubstrByWidth(label, Math.max(0, room - font.width(end))) + end;
    }

    private final class ListPane extends AbstractWidget {
        private static final int SCROLLBAR = 7, BUILDING_ROW = 24;
        private List<Line> lines;
        private final boolean choosing;
        private double scroll, dragOffset;
        private boolean draggingBar;

        ListPane(String title, List<Line> lines, boolean choosing) {
            super(0, 0, 0, 0, Component.literal(title));
            this.lines = lines;
            this.choosing = choosing;
        }

        void place(int top, int bottom) {
            setX(4);
            setY(top);
            setWidth(panelWidth - 8);
            setHeight(Math.max(ROW, choosing ? bottom - top - 2 : (bottom - top - 2) / ROW * ROW));
            scrollBy(0);
        }

        void replace(List<Line> updated, boolean reset) {
            lines = updated;
            if (reset) scroll = 0;
            scrollBy(0);
        }

        private int lineHeight(Line line) { return line.name() != null ? BUILDING_ROW : ROW; }
        private int top(int index) {
            if (!choosing) return index * ROW;
            int y = 0;
            for (int i = 0; i < index; i++) y += lineHeight(lines.get(i));
            return y;
        }

        private int maxScroll() { return Math.max(0, top(lines.size()) - height); }
        private int barX() { return getX() + width - (hasBar() ? SCROLLBAR : 0); }
        private boolean hasBar() { return maxScroll() > 0; }
        private int thumbHeight() { return Math.min(height, Math.max(8, height * height / top(lines.size()))); }
        private int thumbTop() { return (int) Math.round((height - thumbHeight()) * scroll / maxScroll()); }
        private int offset() { return choosing ? (int) Math.round(scroll) : (int) Math.round(scroll / ROW) * ROW; }

        void scrollBy(double amount) { scroll = Math.clamp(scroll + amount, 0, maxScroll()); }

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

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int right = barX() - 2;
            String tooltip = null;
            graphics.enableScissor(getX(), getY(), getX() + width, getY() + height);
            int next = getY() - offset();
            for (Line line : lines) {
                int y = next, row = lineHeight(line);
                if (y >= getY() + height) break;
                next += row;
                if (next <= getY()) continue;
                boolean hovered = isMouseOver(mouseX, mouseY) && mouseX < right && mouseY >= y && mouseY < next;
                boolean selected = choosing && chosen.equals(line.name());
                boolean item = !line.icon().isEmpty();
                if (choosing && line.name() != null || item) {
                    boolean focused = selected || choosing && hovered;
                    drawSurface(graphics, getX(), y, right - getX(), row, focused, focused ? 175 : 68);
                }
                if (line.name() != null && !item) {
                    CompanionBuildThumbnails.draw(graphics, line.name(), getX() + 2, y + 1, row - 2);
                } else if (item) {
                    var pose = graphics.pose();
                    pose.pushPose();
                    pose.translate(getX() + 3, y + 1, 0);
                    pose.scale(.75F, .75F, 1);
                    graphics.renderItem(line.icon(), 0, 0);
                    pose.popPose();
                }
                String value = line.value();
                int valueX = right - font.width(value) - 4;
                int textX = getX() + (line.name() != null ? BUILDING_ROW + 2 : item ? 18 : 4);
                int room = value.isEmpty() ? right - textX : valueX - textX - 4;
                int textY = y + (row - 8) / 2;
                if (!choosing && !item) {
                    drawLabel(graphics, line.label(), textX, textY, room, line.color());
                    continue;
                }
                String label = fit(line.label(), room);
                int split = split(line.label());
                if (line.name() != null && split > 0 && !label.equals(line.label())) {
                    drawLabel(graphics, line.label().substring(0, split), textX, y + 3, room, INK);
                    drawLabel(graphics, line.label().substring(split).strip(), textX, y + 13, room, INK);
                } else if (line.name() != null) drawLabel(graphics, line.label(), textX, textY, room, line.color());
                else graphics.drawString(font, label, textX, textY, line.color(), false);
                graphics.drawString(font, value, valueX, textY, choosing ? ACCENT : INK, false);
                if (hovered && item && !line.hint().isEmpty()) tooltip = line.label() + " · " + line.hint();
            }
            if (hasBar()) {
                int y = getY() + thumbTop();
                graphics.fill(barX() + 2, getY(), barX() + 5, getY() + height, LINE);
                graphics.fill(barX() + 2, y, barX() + 5, y + thumbHeight(), ACCENT);
            }
            graphics.disableScissor();
            if (tooltip != null) graphics.renderTooltip(font, Component.literal(tooltip), mouseX, mouseY);
        }

        @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0 || !isMouseOver(mouseX, mouseY)) return false;
            if (mouseX >= barX() && hasBar()) {
                int top = thumbTop(), size = thumbHeight();
                double relative = mouseY - getY();
                draggingBar = true;
                dragOffset = relative >= top && relative < top + size ? relative - top : size / 2.0;
                dragTo(relative);
            } else if (choosing && mouseX < barX()) {
                double local = offset() + mouseY - getY();
                for (Line line : lines) {
                    local -= lineHeight(line);
                    if (local >= 0) continue;
                    if (line.name() != null) select(line.name(), true);
                    break;
                }
            }
            return true;
        }

        private void dragTo(double relative) {
            scroll = Math.clamp((relative - dragOffset) * maxScroll() / Math.max(1, height - thumbHeight()), 0, maxScroll());
        }

        @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
            if (button != 0 || !draggingBar || !hasBar()) return false;
            dragTo(mouseY - getY());
            return true;
        }

        @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
            boolean dragged = draggingBar;
            draggingBar = false;
            return dragged;
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, choosing ? Component.literal("Постройки, выбрано: " + display(chosen)) : getMessage());
        }
    }
}
