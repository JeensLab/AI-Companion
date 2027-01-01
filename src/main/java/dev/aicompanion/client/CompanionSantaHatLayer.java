package dev.aicompanion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionNewYear;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * His New Year hat, drawn only: nothing is put in his bag or armor. In season and with no helmet on. The geometry and the
 * texture (red above, white below) are the mod's own; the model is built once, the clock is read once in ten seconds.
 */
public final class CompanionSantaHatLayer extends RenderLayer<CompanionEntity, PlayerModel<CompanionEntity>> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "textures/entity/santa_hat.png");
    private static final ModelPart HAT = model();
    /** How much higher what is written over his head goes with the hat on, in blocks: the name stood in the hat (game 29.12). */
    private static final double RISE = .25;
    private static long checkedAt;
    private static boolean inSeason;

    CompanionSantaHatLayer(RenderLayerParent<CompanionEntity, PlayerModel<CompanionEntity>> parent) { super(parent); }

    /** In the head's own pixels: y goes down, the crown of the head is at -8, the face looks to -z. */
    private static ModelPart model() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("brim", CubeListBuilder.create().texOffs(0, 16).addBox(-4.5F, -8.6F, -4.5F, 9, 2, 9, new CubeDeformation(.2F)), PartPose.ZERO);
        root.addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 0).addBox(-3.5F, -10.8F, -3.5F, 7, 2, 7), PartPose.ZERO);
        root.addOrReplaceChild("middle", CubeListBuilder.create().texOffs(0, 0).addBox(-2.5F, -12.6F, -2F, 5, 2, 5), PartPose.ZERO);
        root.addOrReplaceChild("tip", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -13.6F, 1F, 3, 2, 4), PartPose.ZERO);
        root.addOrReplaceChild("pompom", CubeListBuilder.create().texOffs(40, 16).addBox(-1.5F, -12.8F, 4.6F, 3, 3, 3), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32).bakeRoot();
    }

    /** In season and switched on: the portrait in the settings wears it too. */
    public static boolean inSeason() {
        long now = System.currentTimeMillis();
        if (now - checkedAt > 10_000) { checkedAt = now; inSeason = CompanionNewYear.hatSeason(java.time.LocalDate.now()); }
        return inSeason && OpenRouterConfig.NEW_YEAR.get();
    }

    private static boolean worn(CompanionEntity entity) {
        return inSeason() && !entity.isInvisible() && entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
    }

    static double rise(CompanionEntity entity) { return worn(entity) ? RISE : 0; }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, CompanionEntity entity, float limbSwing, float limbAmount,
            float partialTicks, float age, float yaw, float pitch) {
        if (!worn(entity)) return;
        draw(pose, buffers, light, getParentModel().head);
    }

    public static void draw(PoseStack pose, MultiBufferSource buffers, int light, ModelPart head) {
        pose.pushPose();
        head.translateAndRotate(pose);
        HAT.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
