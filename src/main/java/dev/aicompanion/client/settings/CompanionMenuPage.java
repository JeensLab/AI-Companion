package dev.aicompanion.client.settings;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionExpression;
import dev.aicompanion.client.CompanionRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

import static dev.aicompanion.client.settings.CompanionMenuStyle.*;

public abstract class CompanionMenuPage extends Screen {
    static final CompanionExpression PORTRAIT_EXPRESSION = CompanionExpression.PLEASED;
    static final ResourceLocation VALLEY = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "textures/gui/settings_valley.png");
    private static final ResourceLocation SUNSET = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "textures/gui/settings_sunset.png");
    private static final Component BRAND = Component.empty()
            .append(Component.literal("Олег").withStyle(ChatFormatting.BOLD)).append(" ")
            .append(Component.literal("AI-Companion").withStyle(style ->
                    style.withFont(ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "settings_title"))));
    private static final String PROJECT_URL = "https://github.com/JeensLab/AI-Companion";
    private static final Component CREDIT = Component.literal("by JeensLab").withColor(MUTED & 0xffffff);

    protected final Screen parent;
    private CompanionMenuPortrait portrait;
    private CompanionSettingsLayout panel;
    private int brandScale;
    protected CompanionSettingsLayout frame;

    protected CompanionMenuPage(Screen parent, String title) {
        super(Component.literal(title));
        this.parent = parent;
    }

    @Override protected void init() {
        panel = CompanionSettingsLayout.fit(width, height);
        frame = panel.contentFrame();
        if (portrait == null) portrait = parent instanceof CompanionMenuPage page && page.portrait != null
                ? page.portrait : new CompanionMenuPortrait();
        int brandWidth = font.width(BRAND);
        int left = panel.x() + 8;
        brandScale = left + 2 * brandWidth + 8 <= frame.cardsX() ? 2 : 1;
        int centerY = (panel.y() + frame.y()) / 2;
        int creditWidth = font.width(CREDIT);
        int creditX = panel.x() + panel.width() - 8 - creditWidth;
        if (showTitleInHeader()) {
            int titleX = Math.max(frame.cardsX(), left + brandWidth * brandScale + 8);
            var path = CompanionBreadcrumbs.layout(this, font, titleX, centerY, creditX - 8 - titleX,
                    page -> {
                        portrait.reactToPress();
                        if (page != this) minecraft.setScreen(page);
                    });
            path.forEach(this::addRenderableWidget);
        }
        var credit = addRenderableWidget(new PlainTextButton(creditX,
                centerY - font.lineHeight / 2, creditWidth, font.lineHeight + 2,
                CREDIT, button -> confirmLink(PROJECT_URL), font));
        credit.setTooltip(Tooltip.create(Component.literal("Открыть репозиторий AI-Companion на GitHub")));
        credit.setTabOrderGroup(1);
    }

    protected final void addBackButton() {
        card(frame.split(), frame.backY(), 65, CompanionSettingsLayout.OUTER_BUTTON_HEIGHT, "Назад", "", -1, this::onClose);
    }

    protected boolean showTitleInHeader() { return true; }

    final Runnable withPressReaction(Runnable action) {
        return () -> {
            portrait.reactToPress();
            action.run();
        };
    }

    final void confirmLink(String url) {
        portrait.reactToPress();
        minecraft.pushGuiLayer(new ConfirmLinkScreen(open -> {
            minecraft.popGuiLayer();
            if (open) Util.getPlatform().openUri(url);
        }, url, false));
    }

    @Override public final void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.blit(SUNSET, 0, 0, width, height, 0, 0, 512, 256, 512, 256);
        int sunSize = Math.clamp(height / 14, 14, 50);
        int sunX = width * 79 / 100 - sunSize / 2;
        int sunY = Math.min(height / 6 - sunSize / 2, panel.y() - sunSize - 6);
        // Sample the smiling front of the head atlas and wash it with the light of the sunset.
        g.setColor(1F, 1F, .62F, 1F);
        g.blit(CompanionRenderer.texture(PORTRAIT_EXPRESSION), sunX, sunY, sunSize, sunSize,
                206, 190, 157, 175, 1254, 1254);
        g.setColor(1F, 1F, 1F, 1F);
        g.fill(sunX, sunY, sunX + sunSize, sunY + sunSize, 0x91fff3b7);
        g.fill(panel.x(), panel.y(), panel.x() + panel.width(), panel.y() + panel.height(), PANEL);
        g.fill(panel.x(), panel.y(), panel.x() + panel.width(), panel.y() + 1, ACCENT);
        portrait.render(g, frame, mx, my);
        g.fill(frame.split() - 1, frame.y() + 1, frame.split(), frame.y() + frame.height(), LINE);
        drawHeader(g);
    }

    private void drawHeader(GuiGraphics g) {
        int left = panel.x() + 8;
        int centerY = (panel.y() + frame.y()) / 2;
        g.pose().pushPose();
        g.pose().translate(left, centerY - (font.lineHeight / 2) * brandScale, 0);
        g.pose().scale(brandScale, brandScale, 1);
        g.drawString(font, BRAND, 0, 0, INK, false);
        g.pose().popPose();
        g.fill(panel.x(), frame.y() - 1, panel.x() + panel.width(), frame.y(), LINE);
    }

    protected final Button card(int x, int y, int w, int h, String label, String hint, int icon, Runnable action) {
        return addRenderableWidget(menuButton(x, y, w, h, label, hint, icon, action));
    }

    CompanionMenuButton menuButton(int x, int y, int w, int h, String label, String hint, int icon, Runnable action) {
        CompanionMenuButton button = new CompanionMenuButton(font, x, y, w, h, label, icon, withPressReaction(action));
        if (!hint.isBlank()) button.setTooltip(Tooltip.create(Component.literal(hint)));
        return button;
    }

    protected final Button configToggle(int x, int y, int width, int height, String label, String hint,
                                        ModConfigSpec.BooleanValue setting, Runnable changed) {
        return addRenderableWidget(toggleButton(x, y, width, height, label, hint, setting, changed));
    }

    CompanionMenuButton toggleButton(int x, int y, int width, int height, String label, String hint,
                                     ModConfigSpec.BooleanValue setting, Runnable changed) {
        CompanionMenuButton button = menuButton(x, y, width, height, label, hint, -1, () -> {
            setting.set(!setting.get());
            setting.save();
            changed.run();
        });
        button.bindToggle(setting::get);
        return button;
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
