package com.example.mahoragaswheels.client;

import java.util.List;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.phys.AABB;

final class MahoragaRenderState extends LivingEntityRenderState {
    PartPose[] bones = {};
    final ItemStackRenderState wheel = new ItemStackRenderState();
    final ItemStackRenderState held = new ItemStackRenderState();
    float bodyScale;
    float defeatAge = -1;
    boolean gold;
    List<AABB> shadow = List.of();
}
