package com.example.mahoragaswheels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Пакеты меню:
 *  C2S open_request: клиент просит открыть меню
 *  C2S set_stage:    клиент выбирает этап (ключ + число)
 *  S2C sync:         сервер присылает актуальный список (open = открыть окно)
 */
public final class WheelNetworking {
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> OPEN_REQUEST = WheelPacket.channel("open_request", false);
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> SET_STAGE = WheelPacket.channel("set_stage", false);
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> SYNC = WheelPacket.channel("sync", true);
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> TURN = WheelPacket.channel("turn", true);
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> STAGE_NOTICE = WheelPacket.channel("stage_notice", true);

    private WheelNetworking() {}

    public record EntryView(String key, String label, int stage, int active, int percent, int progressPercent) {}

    public static void registerServer() {
        ServerPlayNetworking.registerGlobalReceiver(OPEN_REQUEST, (payload, context) -> {
            var player = context.player();
            if (WheelManager.findWheel(player) == null) {
                player.sendOverlayMessage(Component.literal("Надень Колесо Махораги, чтобы открыть меню"));
                return;
            }
            sendSync(player, true);
        });

        ServerPlayNetworking.registerGlobalReceiver(SET_STAGE, (payload, context) -> {
            var server = context.server();
            var player = context.player();
            var buf = payload.reader();
            String key = buf.readUtf(128);
            int target = buf.readVarInt();
            server.execute(() -> {
                ItemStack wheel = WheelManager.findWheel(player);
                if (wheel == null) {
                    return;
                }
                int stage = WheelData.getStage(wheel, key);
                if (stage <= 0) {
                    return;
                }
                WheelData.setActive(wheel, key, Math.max(0, Math.min(stage, target)));
                sendSync(player, false);
            });
        });
    }

    public static void sendSync(ServerPlayer player, boolean open) {
        ItemStack wheel = WheelManager.findWheel(player);
        List<EntryView> list = wheel == null ? List.of() : buildEntries(wheel);
        FriendlyByteBuf buf = WheelPacket.buffer();
        buf.writeBoolean(open);
        buf.writeVarInt(list.size());
        for (EntryView e : list) {
            buf.writeUtf(e.key());
            buf.writeUtf(e.label());
            buf.writeVarInt(e.stage());
            buf.writeVarInt(e.active());
            buf.writeVarInt(e.percent());
        }
        // Keep the original entry layout readable by older clients.
        for (EntryView e : list) {
            buf.writeByte(e.progressPercent());
        }
        ServerPlayNetworking.send(player, WheelPacket.finish(SYNC, buf));
    }

    /** Сообщает владельцу и всем, кто его видит, сколько восьмых долей оборота сделало колесо. */
    public static void sendTurn(ServerPlayer wearer) {
        ItemStack wheel = WheelManager.findWheel(wearer);
        if (wheel == null) {
            return;
        }
        int eighths = WheelData.getEighths(wheel);
        ServerPlayNetworking.send(wearer, WheelPacket.finish(TURN, turnPacket(wearer.getId(), eighths)));
        for (ServerPlayer other : PlayerLookup.tracking(wearer)) {
            ServerPlayNetworking.send(other, WheelPacket.finish(TURN, turnPacket(wearer.getId(), eighths)));
        }
    }

    private static FriendlyByteBuf turnPacket(int entityId, int eighths) {
        FriendlyByteBuf buf = WheelPacket.buffer();
        buf.writeVarInt(entityId);
        buf.writeVarInt(eighths);
        return buf;
    }

    /** Уведомление на экран: фраза («огню»), достигнутый этап и сопротивление было и стало (%). */
    public static void sendStageNotice(ServerPlayer player, String phrase, int stage, int fromPercent, int toPercent) {
        FriendlyByteBuf buf = WheelPacket.buffer();
        buf.writeUtf(phrase);
        buf.writeVarInt(stage);
        buf.writeVarInt(fromPercent);
        buf.writeVarInt(toPercent);
        ServerPlayNetworking.send(player, WheelPacket.finish(STAGE_NOTICE, buf));
    }

    private static List<EntryView> buildEntries(ItemStack wheel) {
        List<EntryView> list = new ArrayList<>();
        for (WheelData.Entry e : WheelData.entries(wheel)) {
            if (e.stage() <= 0 && e.progress() <= 0.0f) {
                continue;
            }
            String idPart = e.key().contains(":") ? e.key().substring(0, e.key().indexOf(':')) : e.key();
            DamageCategory cat = DamageCategory.byId(idPart);
            if (cat == null) {
                continue;
            }
            String label = "К " + (e.name().isEmpty() ? cat.phrase : cat.phrase + " " + e.name());
            int percent = Math.round(MahoragasWheels.CONFIG.resistance(e.active()) * 100.0f);
            int progress = 100;
            if (e.stage() < WheelData.MAX_STAGE) {
                float fraction = e.progress() / MahoragasWheels.CONFIG.requirement(e.stage());
                progress = (int) (100.0f * Math.max(0.0f, Math.min(1.0f, fraction)));
            }
            list.add(new EntryView(e.key(), label, e.stage(), e.active(), percent, progress));
        }
        list.sort(Comparator.comparing(EntryView::label));
        return list;
    }

    /** Читается на клиенте (вызывать до client.execute, пока буфер не освобождён). */
    public static List<EntryView> readEntries(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > buf.readableBytes() / 6) throw new IllegalArgumentException("Invalid wheel entry count");
        List<EntryView> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new EntryView(buf.readUtf(128), buf.readUtf(256),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), -1));
        }
        // Older servers send no progress data.
        if (n > 0 && buf.readableBytes() == n) {
            for (int i = 0; i < n; i++) {
                EntryView e = list.get(i);
                list.set(i, new EntryView(e.key(), e.label(), e.stage(), e.active(), e.percent(),
                        buf.readUnsignedByte()));
            }
        }
        return list;
    }
}
