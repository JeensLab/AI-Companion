package dev.aicompanion.client.settings;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

import static dev.aicompanion.client.settings.CompanionMenuStyle.INPUT_ERROR;
import static dev.aicompanion.client.settings.CompanionMenuStyle.INPUT_TEXT;

/**
 * A settings row for a number: its label with the setting's range on the left, a narrow field on the right. A whole number
 * in range is saved as it is typed and {@code saved} runs; anything else turns the text red and brings back the value the
 * screen opened with.
 * The row itself takes no clicks: the list positions its editable field alongside the label.
 */
final class CompanionNumberRow extends AbstractWidget {
    private static final int FIELD_WIDTH = 44;
    final EditBox field;
    private final Font font;

    CompanionNumberRow(Font font, int x, int width, int height, String label, ModConfigSpec.IntValue setting, String tooltip, Runnable saved) {
        super(x, 0, width, height, Component.literal(label + " (" + CompanionNumberInput.min(setting) + "–" + CompanionNumberInput.max(setting) + "):"));
        this.font = font;
        active = false;
        field = new EditBox(font, x + width - FIELD_WIDTH, 0, FIELD_WIDTH, height, Component.literal(label));
        field.setMaxLength(9);
        int opened = setting.get();
        field.setValue(Integer.toString(opened));
        field.setResponder(text -> {
            field.setTextColor(CompanionNumberInput.parse(text, setting).isPresent() ? INPUT_TEXT : INPUT_ERROR);
            int value = CompanionNumberInput.kept(text, setting, opened);
            if (value == setting.get()) return;
            setting.set(value);
            setting.save();
            saved.run();
        });
        if (tooltip != null) { setTooltip(Tooltip.create(Component.literal(tooltip))); field.setTooltip(Tooltip.create(Component.literal(tooltip))); }
    }

    @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.drawString(font, font.plainSubstrByWidth(getMessage().getString(), getWidth() - FIELD_WIDTH - 10), getX() + 4, getY() + (height - 8) / 2, INPUT_TEXT);
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
