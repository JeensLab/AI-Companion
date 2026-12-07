package dev.aicompanion.client.settings;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FastColor;

/** Shared colors for companion settings controls, in Minecraft's ARGB format. */
public final class CompanionMenuStyle {
    public static final int INPUT_TEXT = 0xffe0e0e0, INPUT_ERROR = 0xffff5555;
    public static final int INK = 0xffeff2e7, MUTED = 0xffb7c3b6, ACCENT = 0xffbed99e;
    static final int TOGGLE_OFF = 0xffffada6;
    static final int READY_OUTLINE = 0xff79ec57;
    public static final int PANEL = 0xff1b2421, LINE = 0xff546259;
    static final int SURFACE = 0xff2d3731, HOVERED_SURFACE = 0xff425444;

    private CompanionMenuStyle() {}

    public static void drawSurface(GuiGraphics graphics, int x, int y, int width, int height, boolean focused) {
        drawSurface(graphics, x, y, width, height, focused, 255);
    }

    public static void drawSurface(GuiGraphics graphics, int x, int y, int width, int height, boolean focused, int opacity) {
        graphics.renderOutline(x, y, width, height, focused ? ACCENT : FastColor.ARGB32.color(opacity, LINE));
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1,
                FastColor.ARGB32.color(opacity, focused ? HOVERED_SURFACE : SURFACE));
    }
}
