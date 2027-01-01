package dev.aicompanion.client.settings;

import dev.aicompanion.client.CompanionAmbientClient;
import dev.aicompanion.client.CompanionClientSession;
import dev.aicompanion.client.CompanionPreferences;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static dev.aicompanion.client.settings.CompanionMenuStyle.INK;

/** The same settings hub opens from the mod list, chat and tasks. */
public final class CompanionSettingsScreen extends CompanionMenuPage {
    private final CompanionClientSession session;

    public CompanionSettingsScreen(Screen parent, CompanionClientSession session) {
        super(parent, "Настройки компаньона");
        this.session = session;
    }

    @Override protected boolean showTitleInHeader() { return false; }

    @Override protected void init() {
        super.init();
        addRenderableWidget(new CompanionOutfitButton(frame.x() + CompanionSettingsLayout.GAP, frame.cardsTop(),
                withPressReaction(CompanionOutfitButton::choose)));
        int x = frame.cardsX(), w = frame.cardsWidth();
        int wLeft = frame.startCardWidth();
        int rightX = x + wLeft + CompanionSettingsLayout.GAP, wRight = x + w - rightX;
        addRenderableWidget(new CompanionStartCard(font, x, frame.cardsTop(), wLeft, frame.startCardHeight(),
                CompanionStartCard.Mode.QUICK_START,
                withPressReaction(() -> minecraft.setScreen(CompanionSettingsPage.quickStart(this, session)))));
        addRenderableWidget(new CompanionStartCard(font, rightX, frame.cardsTop(), wRight, frame.startCardHeight(),
                CompanionStartCard.Mode.ADVANCED_SETTINGS,
                withPressReaction(() -> minecraft.setScreen(new CompanionAdvancedSettingsScreen(this, session)))));
        String guide = font.width("Умения и экраны") + 15 <= wLeft ? "Умения и экраны" : "Умения";
        card(x, frame.footerY(), wLeft, CompanionSettingsLayout.SHORTCUT_HEIGHT, guide, "Умения Олега и игровые экраны", -1,
                () -> minecraft.setScreen(CompanionSettingsPage.guide(this, session)));
        card(rightX, frame.footerY(), wRight, CompanionSettingsLayout.SHORTCUT_HEIGHT, "Поиск", "Найти настройку", -1,
                () -> minecraft.setScreen(CompanionSettingsPage.search(this, session)));
        int footer = frame.backY();
        card(frame.x(), footer, 56, CompanionSettingsLayout.OUTER_BUTTON_HEIGHT, "Назад", "", -1, this::onClose);
        String label = "Сбросить по умолчанию";
        int resetWidth = font.width(label) + 18;
        card(frame.x() + frame.width() - resetWidth, footer, resetWidth, CompanionSettingsLayout.OUTER_BUTTON_HEIGHT, label,
                "Восстановить настройки Олега, сохранив подключение к модели и голосу.", -1, () -> minecraft.setScreen(new ResetPage(this, session)));
    }

    private static final class ResetPage extends CompanionMenuPage {
        private final CompanionClientSession session;

        ResetPage(Screen parent, CompanionClientSession session) {
            super(parent, "Сбросить настройки Олега?");
            this.session = session;
        }

        @Override protected void init() {
            super.init();
            int x = frame.cardsX(), y = frame.footerY();
            card(x, y, 75, 19, "Отмена", "", -1, this::onClose);
            card(x + frame.cardsWidth() - 75, y, 75, 19, "Сбросить", "", -1, () -> {
                CompanionSettingsCatalog.resetPreferences();
                CompanionAmbientClient.resetFishingInvitations();
                CompanionPreferences.sync(session);
                onClose();
            });
        }

        @Override public void render(GuiGraphics g, int mx, int my, float delta) {
            super.render(g, mx, my, delta);
            g.drawWordWrap(font, Component.literal("Имя, характер, поведение и отображение вернутся к значениям по умолчанию. Ключи, адрес, модель и выбранный голос сохранятся."),
                    frame.cardsX(), frame.cardsTop(), frame.cardsWidth(), INK);
        }
    }
}
