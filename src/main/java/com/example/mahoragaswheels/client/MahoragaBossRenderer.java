package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.boss.MahoragaBossEntity;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Placeholder humanoid model with the synchronized sweep pose. */
final class MahoragaBossRenderer extends MobEntityRenderer<MahoragaBossEntity, BipedEntityModel<MahoragaBossEntity>> {
    private static final Identifier TEXTURE = new Identifier("minecraft", "textures/entity/zombie/husk.png");

    MahoragaBossRenderer(EntityRendererFactory.Context context) {
        super(context, new BossModel(context.getPart(EntityModelLayers.ZOMBIE)), 0.65f);
    }

    @Override
    protected void scale(MahoragaBossEntity entity, MatrixStack matrices, float tickDelta) {
        matrices.scale(1.75f, 1.75f, 1.75f);
    }

    @Override
    public Identifier getTexture(MahoragaBossEntity entity) {
        return TEXTURE;
    }

    private static final class BossModel extends BipedEntityModel<MahoragaBossEntity> {
        private BossModel(ModelPart root) {
            super(root);
        }

        @Override
        public void setAngles(MahoragaBossEntity entity, float limbAngle, float limbDistance,
                              float animationProgress, float headYaw, float headPitch) {
            body.yaw = 0.0f;
            super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
            float sweepYaw = entity.getWideSweepYaw(animationProgress);
            if (!Float.isNaN(sweepYaw)) {
                rightArm.pitch = -1.32f;
                rightArm.yaw = sweepYaw;
                rightArm.roll = 0.30f;
                body.yaw = sweepYaw * 0.30f;
            }
        }
    }
}
