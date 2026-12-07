package dev.aicompanion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

final class CompanionOutfitLayer extends RenderLayer<CompanionEntity, PlayerModel<CompanionEntity>> {
    private final CompanionSkin skin;

    CompanionOutfitLayer(CompanionRenderer parent, CompanionSkin skin) {
        super(parent);
        this.skin = skin;
    }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, CompanionEntity oleg,
            float limbSwing, float limbAmount, float partialTick, float age, float yaw, float pitch) {
        if (!CompanionOutfit.active()) return;
        var client = Minecraft.getInstance();
        var texture = CompanionOutfit.TEXTURE;
        RenderType type = RenderType.entityTranslucent(texture);
        int color = -1;
        if (oleg.isInvisible()) {
            if (!oleg.isInvisibleTo(client.player)) {
                type = RenderType.itemEntityTranslucentCull(texture);
                color = 0x26ffffff;
            } else if (client.shouldEntityAppearGlowing(oleg)) {
                type = RenderType.outline(texture);
            } else {
                return;
            }
        }
        skin.renderOutfit(pose, buffers.getBuffer(type), light, LivingEntityRenderer.getOverlayCoords(oleg, 0), color);
    }
}
