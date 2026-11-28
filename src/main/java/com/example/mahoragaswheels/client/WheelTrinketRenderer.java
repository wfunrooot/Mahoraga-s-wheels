package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.client.TrinketRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RotationAxis;

/**
 * Рисует колесо над головой. Пока это плоская модель предмета с толщиной в один пиксель,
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

        float angle = WheelClientState.currentAngle(entity.getId(), WheelData.getEighths(stack));

        matrices.push();
        // Начало координат в центре лица, с поворотом и наклоном головы
        TrinketRenderer.translateToFace(matrices, (PlayerEntityModel<AbstractClientPlayerEntity>) contextModel,
                player, headYaw, headPitch);
        // В этой системе ось Y направлена вниз, поэтому «вверх» это минус
        matrices.translate(0.0F, -MahoragasWheels.CONFIG.wheelHeight, MahoragasWheels.CONFIG.wheelOffsetBack);
        matrices.scale(MahoragasWheels.CONFIG.wheelDiameter, MahoragasWheels.CONFIG.wheelDiameter,
                MahoragasWheels.CONFIG.wheelDiameter);
        // Кладём диск горизонтально, как нимб над головой
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90.0F));
        // Вращение вокруг оси диска: по часовой стрелке, если смотреть сверху
        float direction = MahoragasWheels.CONFIG.wheelClockwise ? -1.0F : 1.0F;
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(direction * angle));

        MinecraftClient.getInstance().getItemRenderer().renderItem(stack, ModelTransformationMode.NONE,
                0xF000F0, OverlayTexture.DEFAULT_UV, matrices, vertexConsumers, entity.getWorld(), entity.getId());
        matrices.pop();
    }
}
