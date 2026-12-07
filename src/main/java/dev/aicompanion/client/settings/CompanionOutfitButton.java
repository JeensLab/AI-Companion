package dev.aicompanion.client.settings;

import com.mojang.blaze3d.platform.NativeImage;
import dev.aicompanion.client.CompanionOutfit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

final class CompanionOutfitButton extends Button {
    private static final int SIZE = 22;
    private static final int[] SHIRT = {
            0b0011001100, 0b0110110110, 0b1100000011, 0b1100000011, 0b0111001110,
            0b0010000100, 0b0010000100, 0b0010000100, 0b0010000100, 0b0011111100
    };
    private static final SystemToast.SystemToastId STATUS = new SystemToast.SystemToastId();
    private static boolean choosing;

    CompanionOutfitButton(int x, int y, Runnable action) {
        super(x, y, SIZE, SIZE, Component.literal("Сменить одежду Олега"), button -> action.run(), DEFAULT_NARRATION);
        setTooltip(Tooltip.create(Component.literal("Загрузить одежду Олега. " + CompanionOutfit.FORMATS
                + "\nShift + нажатие — вернуть исходную одежду.")));
    }

    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
        CompanionMenuButton.drawSurface(g, getX(), getY(), SIZE, SIZE, isHoveredOrFocused());
        int color = choosing ? CompanionMenuStyle.MUTED : CompanionMenuStyle.ACCENT;
        int left = getX() + (SIZE - 10) / 2, top = getY() + (SIZE - SHIRT.length) / 2;
        for (int row = 0; row < SHIRT.length; row++) {
            for (int col = 0; col < 10; col++) {
                if ((SHIRT[row] & (1 << (9 - col))) != 0) g.fill(left + col, top + row, left + col + 1, top + row + 1, color);
            }
        }
    }

    static void choose() {
        if (choosing) return;
        if (Screen.hasShiftDown()) {
            try {
                CompanionOutfit.restore();
                report("Исходная одежда восстановлена", "");
            } catch (IOException failure) {
                report("Не удалось восстановить одежду", "");
            }
            return;
        }
        var client = Minecraft.getInstance();
        Path folder = client.gameDirectory.toPath().toAbsolutePath().normalize();
        choosing = true;
        CompletableFuture.supplyAsync(() -> select(folder), Util.ioPool()).whenCompleteAsync((image, error) -> {
            choosing = false;
            if (error != null) {
                report("Не удалось загрузить одежду", CompanionOutfit.FORMATS);
            } else if (image != null) {
                CompanionOutfit.apply(image);
                report("Одежда Олега обновлена", "");
            }
        }, client);
    }

    private static NativeImage select(Path folder) {
        try (var stack = MemoryStack.stackPush()) {
            var filter = stack.pointers(stack.UTF8("*.png"));
            String path = TinyFileDialogs.tinyfd_openFileDialog("Выбрать одежду Олега", folder.resolve("skin.png").toString(),
                    filter, "PNG (*.png)", false);
            return path == null ? null : CompanionOutfit.importFile(Path.of(path));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void report(String title, String detail) {
        SystemToast.addOrUpdate(Minecraft.getInstance().getToasts(), STATUS, Component.literal(title),
                detail.isEmpty() ? null : Component.literal(detail));
    }
}
