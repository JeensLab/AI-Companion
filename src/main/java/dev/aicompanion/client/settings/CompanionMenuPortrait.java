package dev.aicompanion.client.settings;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import dev.aicompanion.CompanionExpression;
import dev.aicompanion.client.CompanionOutfit;
import dev.aicompanion.client.CompanionRenderer;
import dev.aicompanion.client.CompanionSantaHatLayer;
import dev.aicompanion.client.CompanionSkin;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

final class CompanionMenuPortrait {
    private static final float BODY_YAW = 16F, BODY_PITCH = -4F;
    private static final int SURPRISE_MILLIS = 220;
    private final CompanionSkin portrait;
    private long surprisedUntil;

    CompanionMenuPortrait() {
        portrait = CompanionSkin.bake(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER));
        portrait.root().getChild("left_arm").zRot = -.05F;
        portrait.root().getChild("right_arm").zRot = .05F;
    }

    void reactToPress() {
        surprisedUntil = Util.getMillis() + SURPRISE_MILLIS;
    }

    void render(GuiGraphics g, CompanionSettingsLayout frame, int mx, int my) {
        int x = frame.x(), y = frame.y(), h = frame.height();
        int w = frame.split() - x;
        g.blit(CompanionMenuPage.VALLEY, x, y + 1, w, h - 1, 28, 0, 310, 256, 512, 256);
        g.fillGradient(x, y + 1, x + w, y + h, 0x7a17251f, 0xe1111c19);
        // Render the same mesh and atlas as the companion, including before a level exists.
        boolean hat = CompanionSantaHatLayer.inSeason();
        // With the hat he is a sixth taller: smaller and lower, so that it stays inside the frame.
        float scale = frame.portraitScale() * (hat ? .85F : 1F);
        float centerX = x + w / 2F, centerY = y + h / 2F + (hat ? .17F * scale : 0F);
        lookAtCursor(mx, my, centerX + .07F * scale, centerY - .78F * scale, scale);
        g.flush();
        var pose = g.pose();
        pose.pushPose();
        pose.translate(centerX, centerY, 100);
        pose.scale(scale, scale, scale);
        var pitch = Axis.XP.rotationDegrees(BODY_PITCH);
        pose.mulPose(pitch);
        pose.mulPose(Axis.YP.rotationDegrees(BODY_YAW));
        pose.scale(1, 1, -1);
        pose.translate(0, -.5F, 0);
        Lighting.setupForEntityInInventory(pitch);
        boolean surprised = Util.getMillis() < surprisedUntil;
        var expression = surprised ? CompanionExpression.SURPRISED : CompanionMenuPage.PORTRAIT_EXPRESSION;
        portrait.animate(expression, surprised ? .45F : 0F, 0);
        var texture = CompanionRenderer.texture(expression);
        var buffer = g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(texture));
        portrait.root().render(pose, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (CompanionOutfit.active()) {
            var clothes = g.bufferSource().getBuffer(RenderType.entityTranslucent(CompanionOutfit.TEXTURE));
            portrait.renderOutfit(pose, clothes, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
        }
        if (hat) CompanionSantaHatLayer.draw(pose, g.bufferSource(), LightTexture.FULL_BRIGHT, portrait.root().getChild("head"));
        g.flush();
        Lighting.setupFor3DItems();
        pose.popPose();
    }

    private void lookAtCursor(int mouseX, int mouseY, float eyesX, float eyesY, float scale) {
        // The portrait's mirrored Z axis reverses local yaw. Compensate for the body's fixed pose.
        float yaw = BODY_YAW * Mth.DEG_TO_RAD - .52F * (float) Math.atan2(mouseX - eyesX, scale);
        float pitch = BODY_PITCH * Mth.DEG_TO_RAD + .32F * (float) Math.atan2(mouseY - eyesY, scale);
        float follow = 1F - (float) Math.exp(-.5F * Minecraft.getInstance().getTimer().getRealtimeDeltaTicks());
        var head = portrait.root().getChild("head");
        head.yRot = Mth.lerp(follow, head.yRot, yaw);
        head.xRot = Mth.lerp(follow, head.xRot, pitch);
    }
}
