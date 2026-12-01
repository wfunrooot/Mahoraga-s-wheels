package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.boss.MahoragaRitual;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.entity.FlyingItemEntityRenderer;

public final class MahoragaBossClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(MahoragaRitual.BOSS, MahoragaBossRenderer::new);
        EntityRendererRegistry.register(MahoragaRitual.THROWN_BLOCK,
                context -> new FlyingItemEntityRenderer<>(context, 1.85f, false));
    }
}
