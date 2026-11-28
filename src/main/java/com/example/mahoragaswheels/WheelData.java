package com.example.mahoragaswheels;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/**
 * Хранение прогресса на самом предмете (NBT).
 * Структура: MahoragaWheel.Adaptations.&lt;ключ&gt; = {Stage, Progress, Name}
 */
public final class WheelData {
    public static final int MAIN_STAGES = 8;
    /** Количество пройденных этапов, при котором адаптация полностью завершена. */
    public static final int MAX_STAGE = 9;

    private static final String ROOT = "MahoragaWheel";
    private static final String ADAPT = "Adaptations";

    private WheelData() {}

    public record Entry(String key, int stage, float progress, String name) {}

    private static NbtCompound entryOrNull(ItemStack stack, String key) {
        NbtCompound root = stack.getSubNbt(ROOT);
        if (root == null || !root.contains(ADAPT, NbtElement.COMPOUND_TYPE)) {
            return null;
        }
        NbtCompound all = root.getCompound(ADAPT);
        return all.contains(key, NbtElement.COMPOUND_TYPE) ? all.getCompound(key) : null;
    }

    public static int getStage(ItemStack stack, String key) {
        NbtCompound e = entryOrNull(stack, key);
        return e == null ? 0 : e.getInt("Stage");
    }

    public static float getProgress(ItemStack stack, String key) {
        NbtCompound e = entryOrNull(stack, key);
        return e == null ? 0.0f : e.getFloat("Progress");
    }

    public static void set(ItemStack stack, String key, String name, int stage, float progress) {
        NbtCompound root = stack.getOrCreateSubNbt(ROOT);
        if (!root.contains(ADAPT, NbtElement.COMPOUND_TYPE)) {
            root.put(ADAPT, new NbtCompound());
        }
        NbtCompound all = root.getCompound(ADAPT);
        NbtCompound e = new NbtCompound();
        e.putInt("Stage", stage);
        e.putFloat("Progress", progress);
        if (name != null) {
            e.putString("Name", name);
        }
        all.put(key, e);
    }

    public static List<Entry> entries(ItemStack stack) {
        List<Entry> list = new ArrayList<>();
        NbtCompound root = stack.getSubNbt(ROOT);
        if (root == null || !root.contains(ADAPT, NbtElement.COMPOUND_TYPE)) {
            return list;
        }
        NbtCompound all = root.getCompound(ADAPT);
        for (String key : all.getKeys()) {
            NbtCompound e = all.getCompound(key);
            list.add(new Entry(key, e.getInt("Stage"), e.getFloat("Progress"), e.getString("Name")));
        }
        return list;
    }
}
