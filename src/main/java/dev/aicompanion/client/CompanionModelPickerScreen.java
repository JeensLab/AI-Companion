package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * «Выбрать» next to «Модель»: the verified models first, then OpenRouter's live list once it arrives. A click writes the
 * ID into the model setting and returns to the settings page, which reads it back; typing an ID by hand stays there.
 */
final class CompanionModelPickerScreen extends Screen {
    private static final int TOP = 30, ROW = 22, BOTTOM = 40;
    private final Screen parent;
    private List<CompanionModelChoices.Choice> live;
    private int page;

    CompanionModelPickerScreen(Screen parent) {
        super(Component.literal("Выбор модели"));
        this.parent = parent;
        // The field «minecraft» is set only by init(): the reply is handed to the client thread through the instance.
        CompanionModelChoices.fetch().thenAccept(list -> net.minecraft.client.Minecraft.getInstance().execute(() -> {
            live = list;
            if (net.minecraft.client.Minecraft.getInstance().screen == this) rebuildWidgets();
        }));
    }

    private int perPage() { return Math.max(1, (height - TOP - BOTTOM - 14) / ROW); }

    @Override protected void init() {
        List<CompanionModelChoices.Choice> all = new ArrayList<>(CompanionModelChoices.VERIFIED);
        if (live != null) all.addAll(live);
        int pages = Math.max(1, (all.size() + perPage() - 1) / perPage());
        page = Math.clamp(page, 0, pages - 1);
        int rowWidth = Math.min(340, width - 40), x = (width - rowWidth) / 2;
        String current = OpenRouterConfig.MODEL.get().trim();
        for (int i = page * perPage(), y = TOP; i < all.size() && i < (page + 1) * perPage(); i++, y += ROW) {
            CompanionModelChoices.Choice choice = all.get(i);
            String text = (choice.id().equals(current) ? "▶ " : "") + choice.id() + " — " + choice.note();
            addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(text, rowWidth - 8)), b -> {
                OpenRouterConfig.MODEL.set(choice.id());
                OpenRouterConfig.MODEL.save();
                onClose();
            }).bounds(x, y, rowWidth, 20).tooltip(Tooltip.create(Component.literal(choice.id() + "\n" + choice.note()))).build());
        }
        int buttons = pages > 1 ? 2 : 1, buttonWidth = 100, left = width / 2 - (buttons * buttonWidth + (buttons - 1) * 8) / 2;
        addRenderableWidget(Button.builder(Component.literal("Назад"), b -> onClose())
                .bounds(left, height - 30, buttonWidth, 20).build());
        if (pages > 1) addRenderableWidget(Button.builder(Component.literal("Ещё (" + (page + 1) + "/" + pages + ")"), b -> {
            page = (page + 1) % pages;
            rebuildWidgets();
        }).bounds(left + buttonWidth + 8, height - 30, buttonWidth, 20).build());
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        String status = !OpenRouterConfig.API_URL.get().isBlank()
                ? "Список — модели OpenRouter. Для своего сервера впиши ID вручную."
                : live == null ? "Загружаю свежие модели OpenRouter…"
                : live.isEmpty() ? "Свежий список не загрузился — показаны проверенные."
                : "Ниже проверенных — свежие модели OpenRouter: мы их не проверяли, планы могут не работать.";
        graphics.drawCenteredString(font, font.plainSubstrByWidth(status, width - 8), width / 2, height - BOTTOM - 10, 0xB8C3D1);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
