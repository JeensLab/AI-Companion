package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.settings.CompanionMenuPage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/**
 * «Выбрать» next to «Модель»: the verified models first, then OpenRouter's live list once it arrives. A click writes the
 * ID into the model setting and returns to the settings page, which reads it back; typing an ID by hand stays there.
 */
public final class CompanionModelPickerScreen extends CompanionMenuPage {
    private static final int TOP = 12, ROW = 22, BOTTOM = 40;
    private List<CompanionModelChoices.Choice> live;
    private int page;

    public CompanionModelPickerScreen(Screen parent) {
        this(parent, CompanionModelChoices.client());
    }

    public CompanionModelPickerScreen(Screen parent, ModelCatalogueClient catalogue) {
        super(parent, "Выбор модели");
        // The field «minecraft» is set only by init(): the reply is handed to the client thread through the instance.
        catalogue.fetch().thenAccept(list -> net.minecraft.client.Minecraft.getInstance().execute(() -> {
            live = list;
            if (net.minecraft.client.Minecraft.getInstance().screen == this) rebuildWidgets();
        }));
    }

    private int perPage() { return Math.max(1, (frame.height() - TOP - BOTTOM - 14) / ROW); }

    @Override protected void init() {
        super.init();
        List<CompanionModelChoices.Choice> all = CompanionModelChoices.displayedWith(live);
        int pages = Math.max(1, (all.size() + perPage() - 1) / perPage());
        page = Math.clamp(page, 0, pages - 1);
        int rowWidth = frame.cardsWidth(), x = frame.cardsX();
        String current = OpenRouterConfig.MODEL.get().trim();
        for (int i = page * perPage(), y = frame.y() + TOP; i < all.size() && i < (page + 1) * perPage(); i++, y += ROW) {
            CompanionModelChoices.Choice choice = all.get(i);
            String text = (choice.id().equals(current) ? "▶ " : "") + choice.id() + " — " + choice.note();
            card(x, y, rowWidth, 20, text, choice.id() + "\n" + choice.note(), -1, () -> {
                OpenRouterConfig.MODEL.set(choice.id());
                OpenRouterConfig.MODEL.save();
                onClose();
            });
        }
        int buttonWidth = Math.min(100, rowWidth);
        addBackButton();
        if (pages > 1) card(x + (rowWidth - buttonWidth) / 2, frame.footerY(), buttonWidth, 20,
                "Ещё (" + (page + 1) + "/" + pages + ")", "", -1, () -> {
            page = (page + 1) % pages;
            rebuildWidgets();
        });
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        String status = !OpenRouterConfig.API_URL.get().isBlank()
                ? "Список — модели OpenRouter. Для своего сервера впиши ID вручную."
                : live == null ? "Загружаю свежие модели OpenRouter…"
                : live.isEmpty() ? "Свежий список не загрузился — показаны проверенные."
                : "Ниже проверенных — свежие модели OpenRouter: мы их не проверяли, планы могут не работать.";
        graphics.drawCenteredString(font, font.plainSubstrByWidth(status, frame.cardsWidth()), frame.cardsX() + frame.cardsWidth() / 2, frame.y() + frame.height() - BOTTOM - 10, 0xB8C3D1);
    }

}
