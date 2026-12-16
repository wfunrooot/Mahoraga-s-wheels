package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelNetworking;
import com.example.mahoragaswheels.boss.CompanionAdaptation;
import com.mojang.blaze3d.platform.InputConstants;
import eu.pb4.trinkets.api.client.TrinketRendererRegistry;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.item.Items;

public class MahoragasWheelsClient implements ClientModInitializer {
    static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(net.minecraft.resources.Identifier.fromNamespaceAndPath("mahoragas_wheels", "controls"));
    public static KeyMapping OPEN_KEY;

    @Override
    public void onInitializeClient() {
        ItadoriClient.register();
        // Колесо над головой
        TrinketRendererRegistry.registerRenderer(MahoragasWheels.WHEEL, new WheelTrinketRenderer());
        TrinketRendererRegistry.registerRenderer(Items.ELYTRA, ElytraTrinketRenderer::new);

        ClientPlayNetworking.registerGlobalReceiver(WheelNetworking.TURN, (payload, context) -> {
            var client = context.client();
            var buf = payload.reader();
            int entityId = buf.readVarInt();
            int eighths = buf.readVarInt();
            client.execute(() -> WheelClientState.setEighths(entityId, eighths));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WheelClientState.clear());

        // Уведомление о пройденном этапе
        HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("mahoragas_wheels", "stage"), StageNotification::render);
        ClientPlayNetworking.registerGlobalReceiver(WheelNetworking.STAGE_NOTICE, (payload, context) -> {
            var client = context.client();
            var buf = payload.reader();
            String phrase = buf.readUtf(256);
            int stage = buf.readVarInt();
            int from = buf.readVarInt();
            int to = buf.readVarInt();
            client.execute(() -> StageNotification.show(phrase, stage, from, to));
        });

        // Меню
        OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.mahoragas_wheels.open_menu",

                InputConstants.KEY_G,
                MahoragasWheelsClient.CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_KEY.consumeClick()) {
                if (client.player != null && client.gui.screen() == null) {
                    ClientPlayNetworking.send(WheelPacket.finish(WheelNetworking.OPEN_REQUEST, WheelPacket.buffer()));
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(WheelNetworking.SYNC, (payload, context) -> {
            var client = context.client();
            var buf = payload.reader();
            boolean open = buf.readBoolean();
            List<WheelNetworking.EntryView> list = WheelNetworking.readEntries(buf);
            client.execute(() -> {
                if (client.gui.screen() instanceof WheelScreen screen) {
                    screen.update(list);
                } else if (open) {
                    client.gui.setScreen(new WheelScreen(list));
                }
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(CompanionAdaptation.SYNC, (payload, context) -> {
            var client = context.client();
            var buf = payload.reader();
            CompanionAdaptation.View view = CompanionAdaptation.readView(buf);
            client.execute(() -> {
                if (client.gui.screen() instanceof WheelScreen screen) {
                    screen.updateCompanion(view);
                }
            });
        });
    }
}
