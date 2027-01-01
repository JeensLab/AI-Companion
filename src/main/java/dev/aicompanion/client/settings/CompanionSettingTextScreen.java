package dev.aicompanion.client.settings;

import dev.aicompanion.client.CompanionClientSession;
import dev.aicompanion.client.CompanionPreferences;
import dev.aicompanion.CompanionIdentity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import static dev.aicompanion.OpenRouterConfig.COMPANION_NAME;
import static dev.aicompanion.OpenRouterConfig.PERSONALITY;
import static dev.aicompanion.client.settings.CompanionMenuStyle.MUTED;

final class CompanionSettingTextScreen extends CompanionMenuPage {
    private final CompanionSettingsCatalog.Text option;
    private final CompanionClientSession session;
    private String draft;
    private boolean reveal;

    CompanionSettingTextScreen(Screen parent, CompanionSettingsCatalog.Text option, CompanionClientSession session) {
        super(parent, option.label());
        this.option = option;
        this.session = session;
        draft = option.setting().get();
    }

    @Override protected void init() {
        super.init();
        int x = frame.cardsX(), y = frame.cardsTop(), w = frame.cardsWidth();
        if (option.setting() == PERSONALITY) {
            int fieldY = y + font.split(Component.literal(option.hint()), w).size() * font.lineHeight + 4;
            int fieldHeight = frame.footerY() - fieldY - font.lineHeight - 8;
            var input = addRenderableWidget(new MultiLineEditBox(font, x, fieldY, w - 6, fieldHeight,
                    Component.empty(), title));
            input.setCharacterLimit(2000);
            input.setValue(draft);
            input.setValueListener(text -> draft = text);
            setInitialFocus(input);
        } else {
            addSingleLineInput(x, y, w);
        }
        card(x, frame.footerY(), 72, 19, "Отмена", "", -1, this::onClose);
        card(x + w - 86, frame.footerY(), 86, 19, "Сохранить", "", -1, () -> {
            option.setting().set(option.setting() == COMPANION_NAME ? CompanionIdentity.cleanName(draft) : draft.trim());
            option.setting().save();
            if (option.setting() == COMPANION_NAME) CompanionPreferences.sync(session);
            onClose();
        });
    }

    private void addSingleLineInput(int x, int y, int w) {
        EditBox input = addRenderableWidget(new EditBox(font, x, y, w, 20, title));
        input.setMaxLength(option.secret() ? 512 : option.setting() == COMPANION_NAME ? 24 : 2000);
        input.setValue(draft);
        input.setResponder(text -> draft = text);
        if (option.secret()) {
            input.setFormatter((text, cursor) -> FormattedCharSequence.forward(reveal ? text : "•".repeat(text.length()), Style.EMPTY));
            card(x, y + 24, 100, 20, reveal ? "Скрыть ключ" : "Показать ключ", "", -1, () -> {
                reveal = !reveal;
                rebuildWidgets();
            });
        }
        setInitialFocus(input);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        int y = frame.cardsTop();
        if (option.setting() != PERSONALITY) y += option.secret() ? 53 : 29;
        for (var line : font.split(Component.literal(option.hint()), frame.cardsWidth())) {
            g.drawString(font, line, frame.cardsX(), y, MUTED, false);
            y += option.setting() == PERSONALITY ? font.lineHeight : 11;
        }
    }
}
