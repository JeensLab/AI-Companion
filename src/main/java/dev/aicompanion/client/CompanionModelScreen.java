package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import net.minecraft.ChatFormatting;
import dev.aicompanion.client.settings.CompanionMenuPage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.FittingMultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

import static dev.aicompanion.client.settings.CompanionMenuStyle.INPUT_ERROR;
import static dev.aicompanion.client.settings.CompanionMenuStyle.INPUT_TEXT;

/**
 * The model options in the right-hand settings pane: whether it reasons before answering, the sampling
 * values, and what an answer costs in time and tokens. The config keys are the ones the behaviour screen used
 * (thinking, temperature, topP), so an existing config keeps working.
 */
public final class CompanionModelScreen extends CompanionMenuPage {
    public CompanionModelScreen(Screen parent) { super(parent, "Модель и ответы"); }

    @Override protected void init() {
        super.init();
        configToggle(frame.cardsX() + CompanionModelLayout.switchX(frame.cardsWidth()), frame.y() + CompanionModelLayout.thinkingY(frame.height()),
                CompanionModelLayout.switchWidth(frame.cardsWidth()), CompanionModelLayout.ROW_HEIGHT, "Размышление модели",
                "Выключено: модель отвечает сразу — замерено 4–12 с вместо 1,5–3 мин. Включено: модель думает перед ответом, это умнее, но медленнее.",
                OpenRouterConfig.THINKING, () -> {});
        int column = CompanionModelLayout.columnWidth(frame.cardsWidth()), fieldsY = frame.y() + CompanionModelLayout.fieldsY(frame.height());
        addSamplingField(frame.cardsX() + CompanionModelLayout.left(frame.cardsWidth()), fieldsY, column, OpenRouterConfig.TEMPERATURE);
        addSamplingField(frame.cardsX() + CompanionModelLayout.left(frame.cardsWidth()) + column + CompanionModelLayout.COLUMN_GAP, fieldsY, column, OpenRouterConfig.TOP_P);
        addBackButton();
        int y = frame.y() + CompanionModelLayout.referenceTop(frame.height());
        addRenderableWidget(new FittingMultiLineTextWidget(frame.cardsX(), y, frame.cardsWidth() - 6,
                frame.listBottom() - y, Component.literal(String.join("\n", CompanionModelLayout.REFERENCE)), font));
    }

    /**
     * A free-entry sampling field: any number the owner types is sent as is — dot or comma, negative too. The mod sets no
     * range of its own; a value the server rejects comes back as the server's own error. Empty means «не задавать».
     * The rule is drawn on the screen's own line under the fields: a hover box there would cover the red «не число» line
     * and the reference block under it.
     */
    private EditBox addSamplingField(int x, int y, int width, ModConfigSpec.ConfigValue<String> setting) {
        EditBox field = addRenderableWidget(new EditBox(font, x, y, width, CompanionModelLayout.FIELD_HEIGHT, Component.literal("")));
        field.setMaxLength(24);
        field.setHint(Component.literal("не задавать").withStyle(ChatFormatting.GRAY));
        field.setValue(setting.get() == null ? "" : setting.get());
        field.setResponder(text -> {
            setting.set(text.trim());
            setting.save();
            field.setTextColor(OpenRouterClient.samplingHint(text).isEmpty() ? INPUT_TEXT : INPUT_ERROR);
        });
        field.setTextColor(OpenRouterClient.samplingHint(setting.get()).isEmpty() ? INPUT_TEXT : INPUT_ERROR);
        field.setTooltip(Tooltip.create(Component.literal(
                "Допустимый диапазон зависит от твоей модели: мод значение не ограничивает и отправляет как есть.")));
        return field;
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = frame.cardsX() + CompanionModelLayout.left(frame.cardsWidth()), column = CompanionModelLayout.columnWidth(frame.cardsWidth());
        graphics.drawString(font, "Температура", left, frame.y() + CompanionModelLayout.labelsY(frame.height()), 0xFFFFFF);
        graphics.drawString(font, "top_p", left + column + CompanionModelLayout.COLUMN_GAP, frame.y() + CompanionModelLayout.labelsY(frame.height()), 0xFFFFFF);
        // A typed value that is not a number is not sent; say so visibly, the text itself stays as typed. The line wraps
        // into the two rows the layout keeps for it, so it fits a narrow GUI instead of running off its edge.
        String hint = OpenRouterClient.samplingHint(OpenRouterConfig.TEMPERATURE.get());
        boolean notANumber = !hint.isEmpty();
        if (notANumber) hint = "Температура — " + hint;
        else {
            hint = OpenRouterClient.samplingHint(OpenRouterConfig.TOP_P.get());
            notANumber = !hint.isEmpty();
            if (notANumber) hint = "top_p — " + hint;
        }
        if (!notANumber) hint = "Значение уходит как есть; допустимое решает сервер модели.";
        List<FormattedCharSequence> hintLines = font.split(Component.literal(hint), CompanionModelLayout.contentWidth(frame.cardsWidth()));
        for (int i = 0; i < hintLines.size() && i < CompanionModelLayout.HINT_LINES; i++) {
            graphics.drawString(font, hintLines.get(i), left, frame.y() + CompanionModelLayout.hintY(frame.height()) + i * CompanionModelLayout.LINE,
                    notANumber ? INPUT_ERROR : 0xB8C3D1);
        }
    }
    /** The temperature field would take the keyboard on opening; Tab reaches the fields and the switch alike. */
    @Override protected void setInitialFocus() { }
}
