package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionCaveTrail;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class CompanionCaveExitSettingsScreen extends Screen {
    private final Screen parent;
    private Button interval;
    private PointLimitSlider limit;

    CompanionCaveExitSettingsScreen(Screen parent) {
        super(Component.literal("Выход из пещеры"));
        this.parent = parent;
    }

    @Override protected void init() {
        int rowWidth = Math.min(300, width - 16);
        int left = (width - rowWidth) / 2;
        int top = Math.max(32, (height - 80) / 2);
        addRenderableWidget(Button.builder(enabledLabel(), button -> {
            boolean enabled = !OpenRouterConfig.CAVE_EXIT.get();
            OpenRouterConfig.CAVE_EXIT.set(enabled);
            OpenRouterConfig.CAVE_EXIT.save();
            button.setMessage(enabledLabel());
            interval.active = limit.active = enabled;
            CompanionPreferences.sync();
        }).bounds(left, top, rowWidth, 20).tooltip(Tooltip.create(Component.literal(
                "При выключении Олег забудет записанный путь и перестанет вести тебя к выходу."))).build());
        interval = addRenderableWidget(Button.builder(intervalLabel(), button -> {
            int next = OpenRouterConfig.CAVE_TRAIL_SAMPLE_TICKS.get() + 5;
            OpenRouterConfig.CAVE_TRAIL_SAMPLE_TICKS.set(next > 20 ? 5 : next);
            OpenRouterConfig.CAVE_TRAIL_SAMPLE_TICKS.save();
            button.setMessage(intervalLabel());
            CompanionPreferences.sync();
        }).bounds(left, top + 24, rowWidth, 20).tooltip(Tooltip.create(Component.literal(
                "Как часто Олег запоминает, где вы прошли. Меньший интервал точнее сохраняет повороты."))).build());
        limit = addRenderableWidget(new PointLimitSlider(left, top + 48, rowWidth));
        interval.active = limit.active = OpenRouterConfig.CAVE_EXIT.get();
        addRenderableWidget(Button.builder(Component.literal("Назад"), button -> onClose())
                .bounds(width / 2 - 50, height - 35, 100, 20).build());
    }

    private static Component enabledLabel() {
        return Component.literal("Поиск выхода: " + (OpenRouterConfig.CAVE_EXIT.get() ? "вкл." : "выкл."));
    }

    private static Component intervalLabel() {
        double seconds = (double) OpenRouterConfig.CAVE_TRAIL_SAMPLE_TICKS.get() / SharedConstants.TICKS_PER_SECOND;
        String interval = java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("ru")).format(seconds);
        return Component.literal("Запоминать путь раз в " + interval + " с");
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 18, 0xFFFFFF);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }

    private static final class PointLimitSlider extends AbstractSliderButton {
        private static final int STEP = 64;
        private static final int MIN = CompanionCaveTrail.MIN_POINTS;
        private static final int SPAN = CompanionCaveTrail.MAX_POINTS - MIN;
        private boolean dragging;

        PointLimitSlider(int x, int y, int width) {
            super(x, y, width, 20, Component.empty(), fraction(OpenRouterConfig.CAVE_TRAIL_MAX_POINTS.get()));
            updateMessage();
            setTooltip(Tooltip.create(Component.literal("По умолчанию — " + CompanionCaveTrail.DEFAULT_POINTS
                    + " точки. При уменьшении лимита Олег сохранит вход и самые свежие точки пути.")));
        }

        private static double fraction(int points) { return (points - MIN) / (double) SPAN; }
        private int points() { return MIN + (int) Math.round(value * SPAN); }

        @Override protected void updateMessage() {
            setMessage(Component.literal("Лимит точек маршрута: " + points()));
        }

        // Mouse movement previews a snapped value. Saving during a drag would trim the route before the player lets go.
        @Override protected void applyValue() {
            value = fraction(MIN + (int) Math.round(value * SPAN / STEP) * STEP);
        }

        @Override public void onClick(double mouseX, double mouseY) {
            dragging = true;
            super.onClick(mouseX, mouseY);
        }

        @Override public void onRelease(double mouseX, double mouseY) {
            if (!dragging) return;
            dragging = false;
            saveSelection();
            super.onRelease(mouseX, mouseY);
        }

        @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            int before = points();
            if (!active || dragging || !super.keyPressed(keyCode, scanCode, modifiers)) return false;
            if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
                int target = keyCode == GLFW.GLFW_KEY_RIGHT ? (before / STEP + 1) * STEP : (before - 1) / STEP * STEP;
                value = fraction(Math.clamp(target, MIN, CompanionCaveTrail.MAX_POINTS));
                updateMessage();
                saveSelection();
            }
            return true;
        }

        private void saveSelection() {
            int points = points();
            if (points == OpenRouterConfig.CAVE_TRAIL_MAX_POINTS.get()) return;
            OpenRouterConfig.CAVE_TRAIL_MAX_POINTS.set(points);
            OpenRouterConfig.CAVE_TRAIL_MAX_POINTS.save();
            CompanionPreferences.sync();
        }
    }
}
