package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import static dev.aicompanion.client.CompanionGhostPlacement.*;
import static dev.aicompanion.client.settings.CompanionMenuStyle.*;

/** During placement the catalogue keeps drawing as a HUD, with the mouse returned to the world. */
final class CompanionGhostPanel {
    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "ghost_panel");

    private CompanionGhostPanel() { }

    static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        var panel = menu();
        if (panel == null || minecraft.screen != null || minecraft.level == null
                || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()) return;
        panel.renderHud(graphics);
        hints(graphics, panel);
    }

    static void hints(GuiGraphics graphics, CompanionBuildingsScreen panel) {
        Minecraft minecraft = Minecraft.getInstance();
        MutableComponent line = Component.empty();
        if (confirming()) {
            line.append("Проверяю место…");
        } else {
            if (foundationSelected()) {
                if (minecraft.screen != panel) hint(line, keyName(OPEN), "Параметры");
            } else {
                hint(line, "Колесо", "Выбор");
                hint(line, Minecraft.ON_OSX ? "Cmd+колесо" : "Ctrl+колесо", "Поворот");
            }
            if (!foundationLinked()) hint(line, keyName(RAISE) + "/" + keyName(LOWER), "Высота");
            if (minecraft.screen == panel) hint(line, "ЛКМ", "Навести");
            else hint(line, keyName(CONFIRM), foundationSelected() ? "Подготовить фундамент" : "Строить");
            hint(line, "Esc", "Отмена");
        }
        int width = graphics.guiWidth();
        int available = width - panel.panelWidth() - 12;
        int textWidth = minecraft.font.width(line);
        float scale = Math.min(.85F, (float) available / textWidth);
        int boxWidth = (int) Math.ceil(textWidth * scale) + 8;
        int x = Math.max((width - boxWidth) / 2, panel.panelWidth() + 2);
        int y = graphics.guiHeight() - Math.max(minecraft.gui.leftHeight, minecraft.gui.rightHeight) - 12;
        graphics.fill(x, y, x + boxWidth, y + 12, PANEL);
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + 4, y + (12 - minecraft.font.lineHeight * scale) / 2, 0);
        pose.scale(scale, scale, 1);
        graphics.drawString(minecraft.font, line, 0, 0, INK, false);
        pose.popPose();
    }

    private static void hint(MutableComponent line, String key, String action) {
        if (!line.getSiblings().isEmpty()) line.append("    ");
        line.append(key + " ");
        line.append(Component.literal(action).withColor(ACCENT & 0xffffff));
    }
}
