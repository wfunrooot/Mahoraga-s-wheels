package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.DamageCategory;
import com.example.mahoragaswheels.WheelData;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.phys.Vec3;

public final class WorldSlash {
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> ACTIVATE = WheelPacket.channel("world_slash", false);
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> PREVIEW = WheelPacket.channel("world_slash_preview", true);
    public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, ACTIVATE.id());
    public enum Action { BEGIN, CONFIRM, CANCEL }
    record Selection(int id, Vec3 forward) {}
    static final int COOLDOWN_TICKS = 5 * 60 * 20;
    static final int WINDUP_TICKS = 10;
    static final int RECOVERY_TICKS = 12;
    static final double COMPANION_DISTANCE = 12;
    static final float DAMAGE = 600;

    private WorldSlash() {}

    static void register() {
        SlashWave.register();
        ServerPlayNetworking.registerGlobalReceiver(ACTIVATE, (payload, context) -> {
            var server = context.server();
            var player = context.player();
            var buffer = payload.reader();
            if (buffer.readableBytes() != 13) return;
            int action = buffer.readUnsignedByte(), id = buffer.readInt();
            float pitch = buffer.readFloat(), yaw = buffer.readFloat();
            if (action >= Action.values().length || !Float.isFinite(pitch) || !Float.isFinite(yaw)
                    || Math.abs(pitch) > 90) return;
            Vec3 look = Vec3.directionFromRotation(pitch, Mth.wrapDegrees(yaw));
            server.execute(() -> CompanionShadows.get(player.level())
                    .useWorldSlash(player, Action.values()[action], id, look));
        });
    }

    static boolean hasCompletedWheel(ToIntFunction<String> stageOf) {
        return DamageCategory.fixedCategories().stream()
                .allMatch(category -> stageOf.applyAsInt(category.id) >= WheelData.MAX_STAGE);
    }

    static Component message(String key, Object... args) {
        return Component.translatable("world_slash.mahoragas_wheels." + key, args);
    }

    static void sync(ServerPlayer player, int id, Selection selection) {
        if (!ServerPlayNetworking.canSend(player, PREVIEW)) return;
        var buf = WheelPacket.buffer();
        buf.writeInt(id).writeBoolean(selection != null);
        if (selection != null) {
            Vec3 f = selection.forward();
            // Retain the previous preview packet layout for clients during a rolling update.
            Vec3 marker = player.getEyePosition().add(f.scale(SlashShape.DEPTH));
            buf.writeDouble(marker.x).writeDouble(marker.y).writeDouble(marker.z);
            buf.writeDouble(f.x).writeDouble(f.y).writeDouble(f.z);
        }
        ServerPlayNetworking.send(player, WheelPacket.finish(PREVIEW, buf));
    }

}
