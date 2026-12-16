package com.example.mahoragaswheels.itadori;

import com.example.mahoragaswheels.MahoragasWheels;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import java.util.UUID;

public final class ItadoriProgress extends SavedData {
    static final int REQUIRED = 8;
    private static final SavedDataType<ItadoriProgress> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "itadori"), ItadoriProgress::new,
            CompoundTag.CODEC.xmap(ItadoriProgress::load, ItadoriProgress::save), null);
    private UUID owner;
    private int series;
    private boolean stance;

    static ItadoriProgress get(ServerPlayer player) {
        return player.level().getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public static boolean owns(ServerPlayer player) {
        return player.getUUID().equals(get(player).owner);
    }

    static boolean ready(ServerPlayer player) {
        return owns(player) && get(player).stance && player.isAlive() && !player.isSpectator()
                && player.getMainHandItem().isEmpty() && !player.isUsingItem();
    }

    boolean claim(ServerPlayer player) {
        if (owner != null) return false;
        owner = player.getUUID();
        series = 0;
        stance = true;
        setDirty();
        return true;
    }

    void release() {
        owner = null;
        series = 0;
        stance = false;
        setDirty();
    }

    boolean toggle() {
        stance = !stance;
        setDirty();
        return stance;
    }

    boolean stance() { return stance; }
    int series() { return series; }

    void complete() {
        if (series < REQUIRED) {
            series++;
            setDirty();
        }
    }

    private static CompoundTag save(ItadoriProgress progress) {
        CompoundTag tag = new CompoundTag();
        if (progress.owner != null) tag.store("Owner", UUIDUtil.CODEC, progress.owner);
        tag.putInt("Series", progress.series);
        tag.putBoolean("Stance", progress.stance);
        return tag;
    }

    private static ItadoriProgress load(CompoundTag tag) {
        var progress = new ItadoriProgress();
        progress.owner = tag.read("Owner", UUIDUtil.CODEC).orElse(null);
        progress.series = Math.clamp(tag.getIntOr("Series", 0), 0, REQUIRED);
        progress.stance = tag.getBooleanOr("Stance", true);
        return progress;
    }
}
