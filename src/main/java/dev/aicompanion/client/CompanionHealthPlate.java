package dev.aicompanion.client;

import dev.aicompanion.CompanionHealth;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * His health and armor over his head while the crosshair is on him: a bar with numbers, or hearts and chestplates like the
 * player's own (the owner's pick of 30.12 out of six). Only its place comes from the world. It is drawn on the screen, in whole
 * pixels: drawn in the world, the letters came out with rows of different height and could hardly be read.
 */
final class CompanionHealthPlate {
    private static final ResourceLocation HEART = hud("heart/full"), HALF_HEART = hud("heart/half"), NO_HEART = hud("heart/container"),
            ARMOR = hud("armor_full"), HALF_ARMOR = hud("armor_half"), NO_ARMOR = hud("armor_empty");
    private static final int FRAME = 0xFF101316, EMPTY = 0xFF30343A, SHINE = 0x40FFFFFF, HALF = 23;

    /** Where he was drawn this frame, in the space of his name; the plate stands {@link #BELOW} it. */
    private static CompanionEntity aimed;
    private static Matrix4f anchor;
    private static final float BELOW = 9.0F;
    /** The bottom middle of the plate on the screen, in pixels; null while there is nothing to show. */
    private static Vector4f foot;

    static void over(CompanionEntity companion, Matrix4f pose) {
        aimed = companion;
        anchor = new Matrix4f(pose);
    }

    static void place(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        foot = null;
        if (anchor == null) return;
        var at = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).mul(anchor).transform(new Vector4f(0.0F, BELOW, 0.0F, 1.0F));
        anchor = null;
        if (at.w <= 0.0F) return; // behind the camera
        var window = Minecraft.getInstance().getWindow();
        foot = at.set((at.x / at.w + 1.0F) / 2.0F * window.getWidth(), (1.0F - at.y / at.w) / 2.0F * window.getHeight(), 0.0F, 1.0F);
    }

    static void draw(RenderGuiEvent.Pre event) {
        var client = Minecraft.getInstance();
        var at = foot;
        var companion = aimed;
        foot = null;
        aimed = null;
        if (at == null || companion == null || client.options.hideGui || companion.level() != client.level) return;
        var graphics = event.getGuiGraphics();
        float gui = (float) client.getWindow().getGuiScale();
        // The same size at any distance: a whole number of pixels to a dot, two on a Full HD screen and four on a 4K one.
        int dot = Math.max(2, Math.round(client.getWindow().getHeight() / 540.0F));
        var pose = graphics.pose();
        pose.pushPose();
        pose.scale(1.0F / gui, 1.0F / gui, 1.0F);
        pose.translate(Math.round(at.x), Math.round(at.y), 0.0F);
        pose.scale(dot, dot, 1.0F);
        float health = CompanionHealth.share(companion.getHealth(), companion.getMaxHealth());
        float armor = CompanionHealth.share(companion.getArmorValue(), CompanionHealth.ARMOR_BAR_CEILING);
        if (OpenRouterConfig.HEALTH_HEARTS.get()) {
            row(graphics, -11, CompanionHealth.halves(health), HEART, HALF_HEART, NO_HEART);
            if (armor > 0.0F) row(graphics, -21, CompanionHealth.halves(armor), ARMOR, HALF_ARMOR, NO_ARMOR);
        } else {
            graphics.fill(-HALF - 1, armor > 0.0F ? -17 : -13, HALF + 1, 0, FRAME);
            if (armor > 0.0F) bar(graphics, -16, -13, armor, 0xFFB8C2CE, 1);
            bar(graphics, -12, -1, health, CompanionHealth.colour(health), 2);
            outlined(graphics, client, CompanionHealth.health(companion.getHealth(), companion.getMaxHealth()));
        }
        pose.popPose();
    }

    private static void bar(GuiGraphics graphics, int top, int bottom, float share, int colour, int shine) {
        int end = -HALF + Math.round(2 * HALF * share);
        graphics.fill(-HALF, top, HALF, bottom, EMPTY);
        graphics.fill(-HALF, top, end, bottom, colour);
        graphics.fill(-HALF, top, end, top + shine, SHINE);
    }

    /** Ten in a row, a point to each half, as the player's own are. */
    private static void row(GuiGraphics graphics, int y, int halves, ResourceLocation full, ResourceLocation half, ResourceLocation none) {
        for (int i = 0; i < 10; i++) {
            int x = -41 + i * 8;
            graphics.blitSprite(none, x, y, 9, 9);
            if (halves > 2 * i) graphics.blitSprite(halves > 2 * i + 1 ? full : half, x, y, 9, 9);
        }
    }

    private static void outlined(GuiGraphics graphics, Minecraft client, String text) {
        int x = -(client.font.width(text) - 1) / 2, y = -10;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
            if (dx != 0 || dy != 0) graphics.drawString(client.font, text, x + dx, y + dy, FRAME, false);
        }
        graphics.drawString(client.font, text, x, y, 0xFFFFFFFF, false);
    }

    private static ResourceLocation hud(String path) { return ResourceLocation.withDefaultNamespace("hud/" + path); }

    private CompanionHealthPlate() { }
}
