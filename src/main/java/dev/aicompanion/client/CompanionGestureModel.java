package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionGestures.Kind;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;

/** Draws what he shows at the player's word (entity/CompanionGestures) over the game's own pose; called after it, each frame. */
final class CompanionGestureModel {
    /** From the neck to the hips and from the neck to the shoulders, in the model's pixels. */
    private static final float BACK = 12, SHOULDER = 2;

    static void pose(PlayerModel<CompanionEntity> model, CompanionEntity entity, float partialTick) {
        // The game never puts these back itself.
        model.head.z = model.hat.z = model.body.z = model.jacket.z = model.head.zRot = model.hat.zRot = 0;
        Kind kind = entity.gestures().kind();
        if (kind == Kind.NONE) return;
        float age = entity.gestures().age() + partialTick;
        // Up in the first moments and down in the last.
        float raised = Math.min(1, Math.min(age, kind.ticks - age) / 6);
        switch (kind) {
            case NONE, JUMP, SIT -> { }
            case WAVE -> {
                // The left hand: the right one may be at work.
                model.leftArm.xRot = Mth.lerp(raised, model.leftArm.xRot, -Mth.PI);
                model.leftArm.yRot = Mth.lerp(raised, model.leftArm.yRot, 0);
                model.leftArm.zRot = Mth.lerp(raised, model.leftArm.zRot, .55F + Mth.sin(age * .7F) * .35F);
            }
            case BOW -> {
                float bend = Mth.sin(Mth.clamp(age / kind.ticks, 0, 1) * Mth.PI) * 1.05F;
                float down = BACK * (1 - Mth.cos(bend)), ahead = -BACK * Mth.sin(bend);
                model.body.xRot = bend; model.body.y = down; model.body.z = ahead;
                model.head.y = down; model.head.z = ahead; model.head.xRot = bend * .8F; model.head.yRot = 0;
                model.rightArm.y = model.leftArm.y = down + SHOULDER * Mth.cos(bend);
                model.rightArm.z = model.leftArm.z = ahead + SHOULDER * Mth.sin(bend);
                // The right hand to the chest, the left behind.
                model.rightArm.xRot = -.6F * bend; model.rightArm.yRot = -.8F * bend; model.leftArm.xRot = bend * 1.2F;
            }
            case DANCE -> {
                float beat = age * .45F, swing = Mth.sin(beat), quick = Mth.sin(beat * 2);
                // Two figures in turn: the arms up and swaying, then thrown from side to side.
                boolean up = (int) (age / 60) % 2 == 0;
                model.rightArm.xRot = Mth.lerp(raised, model.rightArm.xRot, up ? -2.6F + quick * .35F : -1.4F + swing * .5F);
                model.leftArm.xRot = Mth.lerp(raised, model.leftArm.xRot, up ? -2.6F - quick * .35F : -1.4F - swing * .5F);
                model.rightArm.zRot = raised * (up ? -.35F + swing * .3F : swing * 1.1F);
                model.leftArm.zRot = raised * (up ? .35F + swing * .3F : swing * 1.1F);
                model.rightArm.yRot = model.leftArm.yRot = 0;
                model.rightLeg.xRot = raised * Math.max(0, swing) * -.7F;
                model.leftLeg.xRot = raised * Math.max(0, -swing) * -.7F;
                model.head.zRot = raised * swing * .18F;
            }
        }
        model.hat.copyFrom(model.head); model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm); model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg); model.leftPants.copyFrom(model.leftLeg);
    }

    /** What is in this hand is put away for the while: a shield in the dance covers his face. */
    static boolean empties(CompanionEntity entity, net.minecraft.world.entity.HumanoidArm arm) {
        return entity.gestures().sits() || switch (entity.gestures().kind()) {
            case NONE, JUMP, SIT -> false;
            case WAVE -> arm == net.minecraft.world.entity.HumanoidArm.LEFT;
            case BOW, DANCE -> true;
        };
    }

    /** The whole body in the dance: it bobs on the beat, sways, and makes a full turn between the figures. */
    static void body(com.mojang.blaze3d.vertex.PoseStack pose, CompanionEntity entity, float partialTick) {
        if (entity.gestures().kind() != Kind.DANCE) return;
        float age = entity.gestures().age() + partialTick, turn = age % 60;
        pose.translate(0, Math.abs(Mth.sin(age * .45F)) * .08F, 0);
        float sway = Mth.sin(age * .45F) * 14;
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(turn > 44 ? sway + (turn - 44) / 16 * 360 : sway));
    }

    private CompanionGestureModel() { }
}
