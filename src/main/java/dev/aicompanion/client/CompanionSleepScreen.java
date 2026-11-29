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
            int minutes = OpenRouterConfig.SLEEP_RETRY_MINUTES.get();
            OpenRouterConfig.SLEEP_RETRY_MINUTES.set((minutes + 1) % 11);
            OpenRouterConfig.SLEEP_RETRY_MINUTES.save();
            b.setMessage(autoSleepLabel());
            CompanionPreferences.sync();
        }).bounds(left, top + 30, rowWidth, 20).tooltip(Tooltip.create(Component.literal(
                "Олег ищет кровать, когда ты уже лёг, а он рядом и свободен. Если сразу не получилось, ждёт заданную паузу. Нажми, чтобы изменить паузу или выключить автосон."))).build();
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
        int minutes = OpenRouterConfig.SLEEP_RETRY_MINUTES.get();
        return Component.literal("Сон вместе с тобой: " + (minutes == 0 ? "выкл." : "пауза " + minutes + " мин."));
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 18, 0xFFFFFF);
    }

    @Override public void onClose() {
        minecraft.setScreen(parent);
    }
}
