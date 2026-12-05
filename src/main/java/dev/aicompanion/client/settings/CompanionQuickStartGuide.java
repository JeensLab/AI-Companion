package dev.aicompanion.client.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import static dev.aicompanion.client.settings.CompanionMenuStyle.*;

final class CompanionQuickStartGuide {
    private static final String KEYS = "https://platform.openai.com/api-keys";
    private static final String BILLING = "https://platform.openai.com/settings/organization/billing/overview";

    private final Font font;
    private final int x, width;
    private final List<AbstractWidget> lines = new ArrayList<>();

    private CompanionQuickStartGuide(Font font, int x, int width) {
        this.font = font;
        this.x = x;
        this.width = width;
    }

    static List<AbstractWidget> lines(Font font, int x, int width, Component chatKey, Consumer<String> openLink) {
        var guide = new CompanionQuickStartGuide(font, x, width);
        guide.text(Component.literal("Первый разговор с Олегом через OpenAI").withStyle(ChatFormatting.BOLD).withColor(INK & 0xffffff));
        guide.text(Component.literal("API-ключ даёт Олегу доступ к модели. Храни его как пароль."));
        guide.text(Component.literal("1. Войди в OpenAI, нажми «Create new secret key» и скопируй ключ."));
        guide.link("Открыть страницу ключей", KEYS, openLink);
        guide.text(Component.literal("2. Проверь баланс API. Если он пуст, пополни его для оплаты ответов."));
        guide.link("Проверить баланс", BILLING, openLink);
        guide.text(Component.literal("3. Укажи адрес https://api.openai.com/v1 и модель gpt-6-luna."));
        guide.text(Component.literal("Вставь ключ в «Ключ API модели» и нажми «Сохранить»."));
        guide.text(Component.literal("4. В мире открой чат Олега (").append(chatKey).append(") и напиши «Привет, Олег!»."));
        guide.text(Component.literal("Хочешь общаться голосом? Открой «Голос и микрофон»."));
        return guide.lines;
    }

    private void text(Component paragraph) {
        for (var wrapped : font.getSplitter().splitLines(paragraph, width, Style.EMPTY)) {
            var label = Component.literal(wrapped.getString()).setStyle(paragraph.getStyle());
            var line = new StringWidget(label, font).setColor(MUTED);
            line.setX(x);
            lines.add(line);
        }
    }

    private void link(String label, String url, Consumer<String> openLink) {
        var message = Component.literal(label).withColor(ACCENT & 0xffffff);
        var button = new PlainTextButton(x, 0, font.width(message), font.lineHeight + 2, message,
                b -> openLink.accept(url), font);
        button.setTooltip(Tooltip.create(Component.literal(url)));
        lines.add(button);
    }
}
