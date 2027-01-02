package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The chat window: widgets, the rendered list and key/mouse input. The conversation, its state and the whole pipeline
 * belong to the {@link CompanionChatController} this screen delegates to.
 */
public final class CompanionChatScreen extends Screen {
    private final CompanionChatController controller;
    private CompanionChatRows rows;
    private EditBox input;
    private int scrollOffset, ticks;

    public CompanionChatScreen() {
        this(CompanionChat.controller());
    }

    CompanionChatScreen(CompanionChatController controller) {
        super(Component.literal(CompanionChat.companionName()));
        this.controller = controller;
        controller.session().greet(CompanionChat.companionName());
    }

    private CompanionChatSession session() { return controller.session(); }

    @Override
    protected void init() {
        rows = new CompanionChatRows(); // a resize or reloaded resources (another font) wraps it anew
        int panelWidth = Math.min(420, this.width - 32);
        int left = (this.width - panelWidth) / 2;
        int inputY = this.height - 42;
        String previousInput = input == null ? "" : input.getValue();
        CompanionNavigation.tabs(this, "Чат", left, 31, panelWidth, this::addRenderableWidget);
        input = addRenderableWidget(new EditBox(this.font, left, inputY, panelWidth - 86, 20,
                Component.literal("Напиши сообщение...")));
        input.setMaxLength(1000);
        input.setValue(previousInput);
        addRenderableWidget(Button.builder(Component.literal("Отправить"), button -> sendMessage())
                .bounds(left + panelWidth - 80, inputY, 80, 20)
                .build());
        setInitialFocus(input);
    }

    @Override public void tick() { if (++ticks % 10 == 0) CompanionNavigation.refreshInventoryTab(this); }

    boolean typing() { return input != null && !input.getValue().isBlank(); }

    void resetScroll() { scrollOffset = 0; }

    private void sendMessage() {
        String text = input.getValue().trim();
        if (text.isEmpty()) return;
        input.setValue("");
        scrollOffset = 0;
        controller.send(text);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // This screen draws its own dim overlay and panel. Skipping Screen's default
        // background also prevents its blur pass from being drawn over the chat text.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0x50000000);
        int panelWidth = Math.min(420, this.width - 32);
        int left = (this.width - panelWidth) / 2;
        int top = 62;
        int bottom = this.height - 52;
        graphics.fill(left - 8, top - 14, left + panelWidth + 8, bottom + 4, 0xEE10131A);
        graphics.drawCenteredString(font, title, this.width / 2, 14, 0xFFFFFF);

        int y = bottom - 8;
        List<Component> conversation = session().lines();
        List<FormattedCharSequence> wrappedLines = rows.of(conversation, panelWidth, font::split);
        int visibleRows = Math.max(1, (bottom - top - 8) / font.lineHeight);
        int end = Math.max(0, wrappedLines.size() - scrollOffset);
        int start = Math.max(0, end - visibleRows);
        for (int i = end - 1; i >= start; i--) {
            y -= font.lineHeight;
            graphics.drawString(font, wrappedLines.get(i), left, y, 0xFFFFFF);
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int wrappedRows = rows.of(session().lines(), Math.min(420, width - 32), font::split).size();
        int visibleRows = Math.max(1, (height - 122) / font.lineHeight);
        int maximum = Math.max(0, wrappedRows - visibleRows);
        scrollOffset = Math.max(0, Math.min(maximum, scrollOffset + (int) Math.signum(scrollY) * 3));
        return true;
    }

    /** A clicked button takes the focus after its press; the next letters are for the field, as in the normal chat. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean taken = super.mouseClicked(mouseX, mouseY, button);
        setFocused(input);
        return taken;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            sendMessage();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (input != null && input.isFocused() && (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN)) {
            String current = input.getValue();
            String recalled = session().inputHistory().navigate(current, keyCode == GLFW.GLFW_KEY_UP ? -1 : 1,
                    OpenRouterConfig.CHAT_INPUT_HISTORY.get());
            if (recalled != null) {
                if (!recalled.equals(current)) input.setValue(recalled);
                return true;
            }
        }
        if (input != null && input.keyPressed(keyCode, scanCode, modifiers)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return input != null && input.charTyped(codePoint, modifiers) || super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
