package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.boss.MahoragaRitual;
import com.mojang.blaze3d.platform.InputConstants;
import com.example.mahoragaswheels.boss.CompanionShadows;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

public final class MahoragaBossClient implements ClientModInitializer {
    private static <T extends net.minecraft.world.entity.Entity> void registerRenderer(
            net.minecraft.world.entity.EntityType<T> type, net.minecraft.client.renderer.entity.EntityRendererProvider<T> provider) {
        var key = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.ENTITY_RENDERER, key, provider);
    }

    @Override
    public void onInitializeClient() {
        CompanionBlockThrowClient.register();
        ModelLayerRegistry.registerModelLayer(MahoragaModel.LAYER, MahoragaModel::modelData);
        registerRenderer(MahoragaRitual.BOSS, context -> new MahoragaBossRenderer<>(context, 1.40f));
        registerRenderer(MahoragaRitual.COMPANION,
                context -> new MahoragaBossRenderer<>(context, 1.0f));
        registerRenderer(MahoragaRitual.THROWN_BLOCK,
                context -> new ThrownItemRenderer<>(context, 1.85f, false));

        KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.mahoragas_wheels.companion",  InputConstants.KEY_H,
                MahoragasWheelsClient.CATEGORY));
        KeyMapping worldSlash = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.mahoragas_wheels.world_slash",  InputConstants.KEY_J,
                MahoragasWheelsClient.CATEGORY));
        WorldSlashClient.register(worldSlash);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (toggle.consumeClick() && client.player != null && client.gui.screen() == null
                    && ClientPlayNetworking.canSend(CompanionShadows.TOGGLE)) {
                ClientPlayNetworking.send(WheelPacket.finish(CompanionShadows.TOGGLE, WheelPacket.buffer()));
            }

        });
    }
}
