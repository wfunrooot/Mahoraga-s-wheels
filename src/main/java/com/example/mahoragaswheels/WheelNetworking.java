package com.example.mahoragaswheels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Пакеты меню:
 *  C2S open_request: клиент просит открыть меню
 *  C2S set_stage:    клиент выбирает этап (ключ + число)
 *  S2C sync:         сервер присылает актуальный список (open = открыть окно)
 */
public final class WheelNetworking {
    public static final Identifier OPEN_REQUEST = new Identifier(MahoragasWheels.MOD_ID, "open_request");
    public static final Identifier SET_STAGE = new Identifier(MahoragasWheels.MOD_ID, "set_stage");
    public static final Identifier SYNC = new Identifier(MahoragasWheels.MOD_ID, "sync");
    public static final Identifier TURN = new Identifier(MahoragasWheels.MOD_ID, "turn");
    public static final Identifier STAGE_NOTICE = new Identifier(MahoragasWheels.MOD_ID, "stage_notice");

    private WheelNetworking() {}

    public record EntryView(String key, String label, int stage, int active, int percent, int progressPercent) {}

    public static void registerServer() {
        ServerPlayNetworking.registerGlobalReceiver(OPEN_REQUEST, (server, player, handler, buf, sender) ->
                server.execute(() -> {
                    if (WheelManager.findWheel(player) == null) {
                        player.sendMessage(Text.literal("Надень Колесо Махораги, чтобы открыть меню"), true);
                        return;
                    }
                    sendSync(player, true);
                }));

        ServerPlayNetworking.registerGlobalReceiver(SET_STAGE, (server, player, handler, buf, sender) -> {
            String key = buf.readString(128);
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

    public static void sendSync(ServerPlayerEntity player, boolean open) {
        ItemStack wheel = WheelManager.findWheel(player);
        List<EntryView> list = wheel == null ? List.of() : buildEntries(wheel);
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(open);
        buf.writeVarInt(list.size());
        for (EntryView e : list) {
            buf.writeString(e.key());
            buf.writeString(e.label());
            buf.writeVarInt(e.stage());
            buf.writeVarInt(e.active());
            buf.writeVarInt(e.percent());
        }
        // Keep the original entry layout readable by older clients.
        for (EntryView e : list) {
            buf.writeByte(e.progressPercent());
        }
        ServerPlayNetworking.send(player, SYNC, buf);
    }

    /** Сообщает владельцу и всем, кто его видит, сколько восьмых долей оборота сделало колесо. */
    public static void sendTurn(ServerPlayerEntity wearer) {
        ItemStack wheel = WheelManager.findWheel(wearer);
        if (wheel == null) {
            return;
        }
        int eighths = WheelData.getEighths(wheel);
        ServerPlayNetworking.send(wearer, TURN, turnPacket(wearer.getId(), eighths));
        for (ServerPlayerEntity other : PlayerLookup.tracking(wearer)) {
            ServerPlayNetworking.send(other, TURN, turnPacket(wearer.getId(), eighths));
        }
    }

    private static PacketByteBuf turnPacket(int entityId, int eighths) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(entityId);
        buf.writeVarInt(eighths);
        return buf;
    }

    /** Уведомление на экран: фраза («огню»), достигнутый этап и сопротивление было и стало (%). */
    public static void sendStageNotice(ServerPlayerEntity player, String phrase, int stage, int fromPercent, int toPercent) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(phrase);
        buf.writeVarInt(stage);
        buf.writeVarInt(fromPercent);
        buf.writeVarInt(toPercent);
        ServerPlayNetworking.send(player, STAGE_NOTICE, buf);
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
    public static List<EntryView> readEntries(PacketByteBuf buf) {
        int n = buf.readVarInt();
        List<EntryView> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new EntryView(buf.readString(128), buf.readString(256),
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
