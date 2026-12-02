package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.boss.MahoragaBossEntity;
import com.example.mahoragaswheels.boss.MahoragaCompanion;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Identifier;

/** Placeholder humanoid model with the synchronized sweep pose. */
final class MahoragaBossRenderer<T extends MobEntity> extends MobEntityRenderer<T, BipedEntityModel<T>> {
    private static final Identifier TEXTURE = new Identifier("minecraft", "textures/entity/zombie/husk.png");
    private final float scale;

    MahoragaBossRenderer(EntityRendererFactory.Context context, float scale) {
        super(context, new BossModel<>(context.getPart(EntityModelLayers.ZOMBIE)), 0.45f * scale);
        this.scale = scale;
    }

    @Override
    protected void scale(T entity, MatrixStack matrices, float tickDelta) {
        float bodyScale = entity instanceof MahoragaCompanion companion ? scale * companion.bodyScale() : scale;
        matrices.scale(bodyScale, bodyScale, bodyScale);
    }

    @Override
    public Identifier getTexture(T entity) {
        return TEXTURE;
    }

    private static final class BossModel<T extends MobEntity> extends BipedEntityModel<T> {
        private BossModel(ModelPart root) {
            super(root);
        }

        @Override
        public void setAngles(T entity, float limbAngle, float limbDistance,
                              float animationProgress, float headYaw, float headPitch) {
            body.yaw = 0.0f;
            super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
            float sweepYaw = entity instanceof MahoragaBossEntity boss ? boss.getWideSweepYaw(animationProgress)
                    : Float.NaN;
            if (!Float.isNaN(sweepYaw)) {
                rightArm.pitch = -1.32f;
                rightArm.yaw = sweepYaw;
                rightArm.roll = 0.30f;
                body.yaw = sweepYaw * 0.30f;
            }
        }
    }
}
