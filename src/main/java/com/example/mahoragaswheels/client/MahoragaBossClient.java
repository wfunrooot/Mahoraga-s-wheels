package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.boss.MahoragaRitual;
import com.example.mahoragaswheels.boss.CompanionShadows;
import com.example.mahoragaswheels.boss.WorldSlash;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.render.entity.FlyingItemEntityRenderer;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public final class MahoragaBossClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CompanionBlockThrowClient.register();
        EntityRendererRegistry.register(MahoragaRitual.BOSS, context -> new MahoragaBossRenderer<>(context, 1.75f));
        EntityRendererRegistry.register(MahoragaRitual.COMPANION,
                context -> new MahoragaBossRenderer<>(context, 1.33f));
        EntityRendererRegistry.register(MahoragaRitual.THROWN_BLOCK,
                context -> new FlyingItemEntityRenderer<>(context, 1.85f, false));

        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mahoragas_wheels.companion", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H,
                "key.categories.mahoragas_wheels"));
        KeyBinding worldSlash = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mahoragas_wheels.world_slash", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J,
                "key.categories.mahoragas_wheels"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (toggle.wasPressed() && client.player != null && client.currentScreen == null
                    && ClientPlayNetworking.canSend(CompanionShadows.TOGGLE)) {
                ClientPlayNetworking.send(CompanionShadows.TOGGLE, PacketByteBufs.create());
            }
            if (worldSlash.wasPressed() && client.player != null && client.currentScreen == null
                    && ClientPlayNetworking.canSend(WorldSlash.ACTIVATE)) {
                var buffer = PacketByteBufs.create();
                buffer.writeFloat(client.player.getPitch());
                buffer.writeFloat(client.player.getYaw());
                ClientPlayNetworking.send(WorldSlash.ACTIVATE, buffer);
            }
        });
    }
}
