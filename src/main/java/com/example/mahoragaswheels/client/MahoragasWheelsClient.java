package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelNetworking;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class MahoragasWheelsClient implements ClientModInitializer {
    public static KeyBinding OPEN_KEY;

    @Override
    public void onInitializeClient() {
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
    }
}
