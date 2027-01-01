package dev.aicompanion.client.settings;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.function.BooleanSupplier;

import static dev.aicompanion.client.settings.CompanionMenuStyle.*;

final class CompanionMenuButton extends Button {
    private static final int[][] ICONS = {
        {126,255,215,255,254,120,48,32}, {120,252,30,27,49,96,192,128},
        {16,56,56,124,84,214,254,16}, {255,129,189,165,129,255,24,60}
    };
    private final Font font;
    private final int icon;
    private BooleanSupplier toggleState;
    private boolean readyOutline;
    private boolean labelFirst;
    private String value = "";
    private int valueColor = ACCENT;

    CompanionMenuButton(Font font, int x, int y, int w, int h, String label, int icon, Runnable action) {
        super(x, y, w, h, Component.literal(label), b -> action.run(), DEFAULT_NARRATION);
        this.font = font;
        this.icon = icon;
    }

    void setValue(String text) {
        value = text;
        valueColor = ACCENT;
    }

    void setReadyOutline(boolean ready) {
        readyOutline = ready;
    }

    void prioritizeLabel() {
        labelFirst = true;
    }

    void setToggle(boolean enabled) {
        value = enabled ? "Вкл." : "Выкл.";
        valueColor = enabled ? ACCENT : TOGGLE_OFF;
    }

    void bindToggle(BooleanSupplier state) {
        toggleState = state;
        setToggle(state.getAsBoolean());
    }

    @Override public void onPress() {
        super.onPress();
        if (toggleState != null) setToggle(toggleState.getAsBoolean());
    }

    @Override protected MutableComponent createNarrationMessage() {
        var message = super.createNarrationMessage();
        return value.isEmpty() ? message : message.append(", ").append(value);
    }

    static void drawSurface(GuiGraphics g, int x, int y, int w, int h, boolean focus) {
        g.fill(x, y, x + w, y + h, focus ? ACCENT : LINE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, focus ? HOVERED_SURFACE : SURFACE);
    }

    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        drawSurface(g, x, y, w, h, active && isHoveredOrFocused());
        if (readyOutline) g.renderOutline(x - 2, y - 2, w + 4, h + 4, READY_OUTLINE);
        int tx = x + 7;
        if (icon >= 0) {
            int scale = h >= 28 ? 2 : 1;
            int ty = y + (h - 8 * scale) / 2;
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
                if ((ICONS[icon][r] & (128 >> c)) != 0)
                    g.fill(tx + c * scale, ty + r * scale, tx + (c + 1) * scale, ty + (r + 1) * scale, ACCENT);
            }
            tx += 8 * scale + 7;
        }
        int room = x + w - tx - 8;
        if (labelFirst && font.width(getMessage()) + 12 + font.width(value) > room) {
            // The action hint is redundant on narrow buttons. Keep the label aligned with its neighbours.
            room = x + w - tx - 4;
        } else if (!value.isEmpty()) {
            String display = font.plainSubstrByWidth(value, Math.max(Math.min(130, room / 3), room - 12 - font.width(getMessage())));
            int valueWidth = font.width(display);
            g.drawString(font, display, x + w - 7 - valueWidth, y + (h - 8) / 2, active ? valueColor : MUTED, false);
            room -= valueWidth + 12;
        }
        int labelY = y + (h - 8) / 2;
        g.drawString(font, font.plainSubstrByWidth(getMessage().getString(), room), tx, labelY, active ? INK : MUTED, false);
    }
}
