package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class CompanionSleepScreen extends Screen {
    private final Screen parent;

    CompanionSleepScreen(Screen parent) {
        super(Component.literal("Сон Олега"));
        this.parent = parent;
    }

    @Override protected void init() {
        int rowWidth = Math.min(CompanionSwitchLayout.ROW_WIDTH, width - 20);
        int left = (width - rowWidth) / 2;
        int top = Math.max(34, height / 2 - 30);
        Button autoSleep = Button.builder(autoSleepLabel(), b -> {
            OpenRouterConfig.SLEEP_WITH_PLAYER.set(!OpenRouterConfig.SLEEP_WITH_PLAYER.get());
            OpenRouterConfig.SLEEP_WITH_PLAYER.save();
            b.setMessage(autoSleepLabel());
            CompanionPreferences.sync();
        }).bounds(left, top + 30, rowWidth, 20).tooltip(Tooltip.create(Component.literal(
                "Когда ты ложишься, Олег один раз пробует лечь рядом, если свободен."))).build();
        autoSleep.active = OpenRouterConfig.SLEEP.get();
        addRenderableWidget(Button.builder(sleepLabel(), b -> {
            boolean enabled = !OpenRouterConfig.SLEEP.get();
            OpenRouterConfig.SLEEP.set(enabled);
            OpenRouterConfig.SLEEP.save();
            b.setMessage(sleepLabel());
            autoSleep.active = enabled;
            CompanionPreferences.sync();
        }).bounds(left, top, rowWidth, 20).build());
        addRenderableWidget(autoSleep);
        addRenderableWidget(Button.builder(Component.literal("Назад"), b -> onClose())
                .bounds(width / 2 - 50, height - 35, 100, 20).build());
    }

    private static Component sleepLabel() {
        return Component.literal("Сон Олега: " + (OpenRouterConfig.SLEEP.get() ? "вкл." : "выкл."));
    }

    private static Component autoSleepLabel() {
        return Component.literal("Сон вместе с тобой: " + (OpenRouterConfig.SLEEP_WITH_PLAYER.get() ? "вкл." : "выкл."));
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 18, 0xFFFFFF);
    }

    @Override public void onClose() {
        minecraft.setScreen(parent);
    }
}
