package dev.aicompanion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** The slate and paper face outwards from the easel. A text backdrop has no normal for directional lighting. */
record CompanionBuildInk(PoseStack.Pose face, MultiBufferSource.BufferSource buffers, int light) {
    static final RenderType SURFACE = RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/misc/white.png"));

    void rect(float x, float y, float w, float h, float z, int color) {
        VertexConsumer out = buffers.getBuffer(SURFACE);
        vertex(out, x, y + h, z, color, 0, 1);
        vertex(out, x + w, y + h, z, color, 1, 1);
        vertex(out, x + w, y, z, color, 1, 0);
        vertex(out, x, y, z, color, 0, 0);
    }

    private void vertex(VertexConsumer out, float x, float y, float z, int color, float u, float v) {
        out.addVertex(face, x, y, z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(face, 0, 0, 1);
    }

    void text(String label, float x, float y, int color) {
        Minecraft.getInstance().font.drawInBatch(label, x, y, color, false, face.pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
    }

    void centered(String label, float center, float y, int color) {
        text(label, center - Minecraft.getInstance().font.width(label) / 2F, y, color);
    }
}
