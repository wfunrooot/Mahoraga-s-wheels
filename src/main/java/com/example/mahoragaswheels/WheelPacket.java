package com.example.mahoragaswheels;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Each channel keeps its own bounded play payload codec. */
public record WheelPacket(Type<WheelPacket> type, byte[] data) implements CustomPacketPayload {
    public static Type<WheelPacket> channel(String name, boolean clientbound) {
        Type<WheelPacket> type = new Type<>(Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, name));
        int limit = clientbound ? 1024 * 1024 : 512;
        (clientbound ? PayloadTypeRegistry.clientboundPlay() : PayloadTypeRegistry.serverboundPlay()).register(type,
                StreamCodec.of((buf, payload) -> buf.writeByteArray(payload.data), buf -> new WheelPacket(type, buf.readByteArray(limit))));
        return type;
    }

    public static FriendlyByteBuf buffer() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    public static WheelPacket finish(Type<WheelPacket> type, FriendlyByteBuf buf) {
        try {
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            return new WheelPacket(type, data);
        } finally {
            buf.release();
        }
    }

    public FriendlyByteBuf reader() {
        return new FriendlyByteBuf(Unpooled.unreleasableBuffer(Unpooled.wrappedBuffer(data)));
    }
}
