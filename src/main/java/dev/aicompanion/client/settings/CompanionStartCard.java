package dev.aicompanion.client.settings;

import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.components.Tooltip;

import static dev.aicompanion.client.settings.CompanionMenuStyle.*;

final class CompanionStartCard extends Button {
    enum Mode {
        QUICK_START("Быстрый старт", "Подключить модель, настроить голос и начать разговор",
                new int[]{64, 96, 112, 120, 120, 112, 96, 64}),
        ADVANCED_SETTINGS("Все настройки", "Четыре раздела настроек Олега, поиск, экспорт и импорт",
                new int[]{32, 255, 32, 0, 8, 255, 8, 0});

        final String title;
        final String hint;
        final int[] icon;

        Mode(String title, String hint, int[] icon) {
            this.title = title;
            this.hint = hint;
            this.icon = icon;
        }
    }

    private final Font font;
    private final Mode mode;
    private final float scale;
    private final String[] heading;

    CompanionStartCard(Font font, int x, int y, int width, int height, Mode mode, Runnable open) {
        super(x, y, width, height, Component.literal(mode.title.toUpperCase(Locale.ROOT)), b -> open.run(), DEFAULT_NARRATION);
        this.font = font;
        this.mode = mode;
        int inner = width - 12;
        String longestTitle = Mode.ADVANCED_SETTINGS.title.toUpperCase(Locale.ROOT);
        boolean oneLine = inner >= 2 * font.width(longestTitle);
        heading = oneLine ? new String[]{getMessage().getString()} : getMessage().getString().split(" ");
        int longestWord = Math.max(font.width("ADVANCED"), font.width("SETTINGS"));
        scale = oneLine || inner >= 2 * longestWord ? 2F : inner >= 1.5F * longestWord ? 1.5F : 1F;
        setTooltip(Tooltip.create(Component.literal(mode.hint)));
    }

    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
        CompanionMenuButton.drawSurface(g, getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused());
        int center = getX() + getWidth() / 2;
        int pixel = scale == 2F ? 3 : 2;
        int blockHeight = 8 * pixel + 10 + Math.round(heading.length * font.lineHeight * scale);
        int y = getY() + (getHeight() - blockHeight) / 2;
        for (int r = 0; r < mode.icon.length; r++) {
            for (int c = 0; c < 8; c++) {
                if ((mode.icon[r] & (128 >> c)) != 0) {
                    int x = center + (c - 4) * pixel, top = y + r * pixel;
                    g.fill(x, top, x + pixel, top + pixel, ACCENT);
                }
            }
        }
        y += 8 * pixel + 10;
        g.pose().pushPose();
        g.pose().translate(center, y, 0);
        g.pose().scale(scale, scale, 1);
        int textY = 0;
        for (var line : heading) {
            g.drawString(font, line, -font.width(line) / 2, textY, INK, false);
            textY += font.lineHeight;
        }
        g.pose().popPose();
    }
}
