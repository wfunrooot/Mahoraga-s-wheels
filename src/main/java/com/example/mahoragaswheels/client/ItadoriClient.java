package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.itadori.Itadori;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.HitResult;
import java.util.HashMap;
import java.util.Map;

public final class ItadoriClient {
    private static boolean stance, pressed;
    private static final Map<Integer, Pose> poses = new HashMap<>();
    private record Pose(Itadori.Motion motion, long start) {}

    static void register() {
        KeyMapping special = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mahoragas_wheels.itadori_special",
                InputConstants.KEY_R, MahoragasWheelsClient.CATEGORY));
        ClientPlayNetworking.registerGlobalReceiver(Itadori.STATE, (packet, ctx) -> {
            stance = packet.data().length == 1 && packet.data()[0] == 1;
            if (!stance) pressed = false;
        });
        ClientPlayNetworking.registerGlobalReceiver(Itadori.MOTION, (packet, ctx) -> {
            if (ctx.client().level == null) return;
            var buf = packet.reader();
            int id = buf.readVarInt(), action = buf.readUnsignedByte();
            if (action < Itadori.Motion.values().length) poses.put(id, new Pose(Itadori.Motion.values()[action], ctx.client().level.getGameTime()));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            stance = false;
            pressed = false;
            poses.clear();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != null && !poses.isEmpty()) {
                long now = client.level.getGameTime();
                poses.values().removeIf(p -> now < p.start || now - p.start >= 10);
            }
            boolean click = false;
            while (special.consumeClick()) click = true;
            if (!ready(client)) {
                if (pressed) send(Itadori.Input.CANCEL);
                pressed = false;
                return;
            }
            if (click && !pressed) {
                pressed = true;
                send(Itadori.Input.PRESS);
            }
            if (pressed && !special.isDown()) {
                pressed = false;
                send(Itadori.Input.RELEASE);
            }
        });
    }

    private static boolean ready(Minecraft mc) {
        return stance && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator()
                && mc.player.getMainHandItem().isEmpty() && !mc.player.isUsingItem() && mc.gui.screen() == null;
    }

    private static void send(Itadori.Input action) {
        if (ClientPlayNetworking.canSend(Itadori.INPUT))
            ClientPlayNetworking.send(new WheelPacket(Itadori.INPUT, new byte[]{(byte)action.ordinal()}));
    }

    public static boolean attack(Minecraft mc) {
        if (!ready(mc) || mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.BLOCK) return false;
        send(Itadori.Input.LIGHT);
        return true;
    }

    public static void pose(PlayerModel model, AvatarRenderState state) {
        Pose pose = poses.get(state.id);
        var mc = Minecraft.getInstance();
        if (pose == null || mc.level == null) return;
        float age = mc.level.getGameTime() - pose.start + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float weight = (float)Math.sin(Math.PI * Math.clamp(age / 8f, 0, 1));
        boolean right = state.mainArm == HumanoidArm.RIGHT;
        var lead = right ? model.rightArm : model.leftArm;
        var rear = right ? model.leftArm : model.rightArm;
        float side = right ? 1 : -1;
        switch (pose.motion) {
            case JAB, DIVERGENT -> lead.xRot -= 1.4f * weight;
            case HOOK -> { rear.xRot -= 1.3f * weight; rear.yRot -= side * weight; model.body.yRot += side * 0.4f * weight; }
            case KICK -> { (right ? model.rightLeg : model.leftLeg).xRot -= 1.4f * weight; model.body.xRot -= 0.25f * weight; }
            case STRAIGHT -> { lead.xRot -= 1.8f * weight; model.body.xRot += 0.32f * weight; model.body.yRot -= side * 0.35f * weight; }
        }
    }

    private ItadoriClient() {}
}
