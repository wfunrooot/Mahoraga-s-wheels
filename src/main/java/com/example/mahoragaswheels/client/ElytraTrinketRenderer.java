package com.example.mahoragaswheels.client;

import com.mojang.blaze3d.vertex.PoseStack;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.client.TrinketRenderer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.equipment.ElytraModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ElytraTrinketRenderer implements TrinketRenderer {
    private final ElytraModel wings;
    private final EquipmentLayerRenderer equipment;

    ElytraTrinketRenderer(EntityRendererProvider.Context context) {
        wings = new ElytraModel(context.bakeLayer(ModelLayers.ELYTRA));
        equipment = context.getEquipmentRenderer();
    }

    @Override
    public void submit(ItemStack stack, TrinketSlotAccess slot, EntityModel<? extends LivingEntityRenderState> model,
                       PoseStack poses, SubmitNodeCollector collector, int light, LivingEntityRenderState state,
                       float yaw, float pitch) {
        if (!(state instanceof HumanoidRenderState wearer) || state.isInvisible || wearer.chestEquipment.is(Items.ELYTRA)) return;
        var component = stack.get(DataComponents.EQUIPPABLE);
        if (component == null || component.assetId().isEmpty()) return;
        poses.pushPose();
        poses.translate(0, 0, 0.125f);
        equipment.renderLayers(EquipmentClientInfo.LayerType.WINGS, component.assetId().get(), wings, wearer,
                stack, poses, collector, light, state.outlineColor);
        poses.popPose();
    }
}
