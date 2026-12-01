package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.boss.MahoragaRitual;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class MahoragaBossClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(MahoragaRitual.BOSS, MahoragaBossRenderer::new);
    }
}
