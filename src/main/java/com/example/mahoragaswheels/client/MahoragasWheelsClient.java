package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelNetworking;
import com.example.mahoragaswheels.boss.CompanionAdaptation;
import dev.emi.trinkets.api.client.TrinketRendererRegistry;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.Items;
import org.lwjgl.glfw.GLFW;

public class MahoragasWheelsClient implements ClientModInitializer {
    public static KeyBinding OPEN_KEY;

    @Override
    public void onInitializeClient() {
        // Колесо над головой
        TrinketRendererRegistry.registerRenderer(MahoragasWheels.WHEEL, new WheelTrinketRenderer());
        TrinketRendererRegistry.registerRenderer(Items.ELYTRA, new ElytraTrinketRenderer());

        ClientPlayNetworking.registerGlobalReceiver(WheelNetworking.TURN, (client, handler, buf, sender) -> {
            int entityId = buf.readVarInt();
            int eighths = buf.readVarInt();
            client.execute(() -> WheelClientState.setEighths(entityId, eighths));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WheelClientState.clear());

        // Уведомление о пройденном этапе
        HudRenderCallback.EVENT.register(StageNotification::render);
        ClientPlayNetworking.registerGlobalReceiver(WheelNetworking.STAGE_NOTICE, (client, handler, buf, sender) -> {
            String phrase = buf.readString(256);
            int stage = buf.readVarInt();
            int from = buf.readVarInt();
            int to = buf.readVarInt();
            client.execute(() -> StageNotification.show(phrase, stage, from, to));
        });

        // Меню
        OPEN_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mahoragas_wheels.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                "key.categories.mahoragas_wheels"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_KEY.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    ClientPlayNetworking.send(WheelNetworking.OPEN_REQUEST, PacketByteBufs.create());
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(WheelNetworking.SYNC, (client, handler, buf, sender) -> {
            boolean open = buf.readBoolean();
            List<WheelNetworking.EntryView> list = WheelNetworking.readEntries(buf);
            client.execute(() -> {
                if (client.currentScreen instanceof WheelScreen screen) {
                    screen.update(list);
                } else if (open) {
                    client.setScreen(new WheelScreen(list));
                }
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(CompanionAdaptation.SYNC, (client, handler, buf, sender) -> {
            CompanionAdaptation.View view = CompanionAdaptation.readView(buf);
            client.execute(() -> {
                if (client.currentScreen instanceof WheelScreen screen) {
                    screen.updateCompanion(view);
                }
            });
        });
    }
}
