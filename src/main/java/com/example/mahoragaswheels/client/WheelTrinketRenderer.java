package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.client.TrinketRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RotationAxis;

/**
 * Рисует колесо-нимб над головой. Пока это плоская модель предмета с толщиной в один пиксель,
 * позже заменим на настоящую 3D-модель из Blockbench.
 */
public class WheelTrinketRenderer implements TrinketRenderer {
    @SuppressWarnings("unchecked")
    @Override
    public void render(ItemStack stack, SlotReference slotReference, EntityModel<? extends LivingEntity> contextModel,
                       MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, LivingEntity entity,
                       float limbAngle, float limbDistance, float tickDelta, float animationProgress,
                       float headYaw, float headPitch) {
        if (!MahoragasWheels.CONFIG.showWheel || entity.isInvisible()) {
            return;
        }
        if (!(contextModel instanceof PlayerEntityModel<?>) || !(entity instanceof AbstractClientPlayerEntity player)) {
            return;
        }
        PlayerEntityModel<AbstractClientPlayerEntity> model = (PlayerEntityModel<AbstractClientPlayerEntity>) contextModel;

        float angle = WheelClientState.currentAngle(entity.getId(), WheelData.getEighths(stack));
        float height = MahoragasWheels.CONFIG.wheelHeight;
        float forward = MahoragasWheels.CONFIG.wheelShiftForward;

        matrices.push();
        boolean bodyHorizontal = player.isInSwimmingPose() || player.isFallFlying();
        if (MahoragasWheels.CONFIG.wheelFollowHeadTilt || bodyHorizontal) {
            // Как у обычных аксессуаров: система координат лица (с наклоном головы).
            // В ней ось Y направлена вниз, поэтому «вверх» это минус.
            TrinketRenderer.translateToFace(matrices, model, player, headYaw, headPitch);
            matrices.translate(0.0F, -height, 0.3F - forward);
        } else {
            // Нимб над центром головы: следуем за её положением, но не наклоняемся вместе с ней.
            if (player.isInSneakingPose() && !model.riding) {
                matrices.translate(0.0F, 0.25F, 0.0F);
            }
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(headYaw));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(headPitch));
            matrices.translate(0.0F, -0.25F, 0.0F);                 // центр головы
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-headPitch)); // убираем наклон
            matrices.translate(0.0F, -height, -forward);            // прямо вверх
        }

        matrices.scale(MahoragasWheels.CONFIG.wheelDiameter, MahoragasWheels.CONFIG.wheelDiameter,
                MahoragasWheels.CONFIG.wheelDiameter);
        // Кладём диск горизонтально, как нимб
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90.0F));
        // Вращение вокруг оси диска: по часовой стрелке, если смотреть сверху
        float direction = MahoragasWheels.CONFIG.wheelClockwise ? -1.0F : 1.0F;
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(direction * angle));

        MinecraftClient.getInstance().getItemRenderer().renderItem(stack, ModelTransformationMode.NONE,
                0xF000F0, OverlayTexture.DEFAULT_UV, matrices, vertexConsumers, entity.getWorld(), entity.getId());
        matrices.pop();
    }
}
