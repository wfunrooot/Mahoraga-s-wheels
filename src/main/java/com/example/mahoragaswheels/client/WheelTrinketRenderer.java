package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.client.TrinketRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Рисует колесо-нимб над головой. Пока это плоская модель предмета с толщиной в один пиксель,
 * позже заменим на настоящую 3D-модель из Blockbench.
 */
public class WheelTrinketRenderer implements TrinketRenderer {
    @Override
    public void submit(ItemStack stack, TrinketSlotAccess slot, EntityModel<? extends LivingEntityRenderState> contextModel,
                       PoseStack matrices, SubmitNodeCollector collector, int light, LivingEntityRenderState state,
                       float headYaw, float headPitch) {
        if (!MahoragasWheels.CONFIG.showWheel || state.isInvisible || !(contextModel instanceof PlayerModel model)
                || !(state instanceof AvatarRenderState player)) return;
        float angle = WheelClientState.currentAngle(player.id, WheelData.getEighths(stack));
        float height = MahoragasWheels.CONFIG.wheelHeight;
        float forward = MahoragasWheels.CONFIG.wheelShiftForward;

        matrices.pushPose();
        boolean bodyHorizontal = player.isVisuallySwimming || player.isFallFlying;
        if (MahoragasWheels.CONFIG.wheelFollowHeadTilt || bodyHorizontal) {
            // Как у обычных аксессуаров: система координат лица (с наклоном головы).
            // В ней ось Y направлена вниз, поэтому «вверх» это минус.
            TrinketRenderer.translateToFace(matrices, model, player, headYaw, headPitch);
            matrices.translate(0.0F, -height, 0.3F - forward);
        } else {
            // Нимб над центром головы: следуем за её положением, но не наклоняемся вместе с ней.
            if (player.isCrouching && !player.isPassenger) {
                matrices.translate(0.0F, 0.25F, 0.0F);
            }
            matrices.rotate(Axis.YP.rotationDegrees(headYaw));
            matrices.rotate(Axis.XP.rotationDegrees(headPitch));
            matrices.translate(0.0F, -0.25F, 0.0F);                 // центр головы
            matrices.rotate(Axis.XP.rotationDegrees(-headPitch)); // убираем наклон
            matrices.translate(0.0F, -height, -forward);            // прямо вверх
        }

        matrices.scale(MahoragasWheels.CONFIG.wheelDiameter, MahoragasWheels.CONFIG.wheelDiameter,
                MahoragasWheels.CONFIG.wheelDiameter);
        // Кладём диск горизонтально, как нимб
        matrices.rotate(Axis.XP.rotationDegrees(90.0F));
        // Вращение вокруг оси диска: по часовой стрелке, если смотреть сверху
        float direction = MahoragasWheels.CONFIG.wheelClockwise ? -1.0F : 1.0F;
        matrices.rotate(Axis.ZP.rotationDegrees(direction * angle));

        var item = new net.minecraft.client.renderer.item.ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForLiving(item, stack, ItemDisplayContext.NONE, slot.inventory().getAttachment().getEntity());
        item.submit(matrices, collector, 0xF000F0, OverlayTexture.NO_OVERLAY, state.outlineColor);
        matrices.popPose();
    }
}
