package com.example.mahoragaswheels;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/**
 * Хранение прогресса на самом предмете (NBT).
 * MahoragaWheel.Adaptations.&lt;ключ&gt; = {Stage, Active, Progress, Name}
 * Stage  = максимально достигнутый этап (0..9)
 * Active = выбранный в меню этап (0..Stage); если поля нет, равен Stage
 */
public final class WheelData {
    public static final int MAIN_STAGES = 8;
    /** Количество пройденных этапов, при котором адаптация полностью завершена. */
    public static final int MAX_STAGE = 9;

    private static final String ROOT = "MahoragaWheel";
    private static final String ADAPT = "Adaptations";

    private WheelData() {}

    public record Entry(String key, int stage, int active, float progress, String name) {}

    private static NbtCompound entryOrNull(ItemStack stack, String key) {
        NbtCompound root = stack.getSubNbt(ROOT);
        if (root == null || !root.contains(ADAPT, NbtElement.COMPOUND_TYPE)) {
            return null;
        }
        NbtCompound all = root.getCompound(ADAPT);
        return all.contains(key, NbtElement.COMPOUND_TYPE) ? all.getCompound(key) : null;
    }

    private static int activeOf(NbtCompound e) {
        int stage = e.getInt("Stage");
        if (!e.contains("Active", NbtElement.INT_TYPE)) {
            return stage;
        }
        return Math.max(0, Math.min(stage, e.getInt("Active")));
    }

    public static int getStage(ItemStack stack, String key) {
        NbtCompound e = entryOrNull(stack, key);
        return e == null ? 0 : e.getInt("Stage");
    }

    public static int getActive(ItemStack stack, String key) {
        NbtCompound e = entryOrNull(stack, key);
        return e == null ? 0 : activeOf(e);
    }

    public static float getProgress(ItemStack stack, String key) {
        NbtCompound e = entryOrNull(stack, key);
        return e == null ? 0.0f : e.getFloat("Progress");
    }

    /** Записывает достигнутый этап и прогресс. Выбранный этап следует за максимумом, если был на нём. */
    public static void set(ItemStack stack, String key, String name, int stage, float progress) {
        int prevStage = getStage(stack, key);
        int prevActive = getActive(stack, key);
        int active = (prevActive == prevStage) ? stage : Math.min(prevActive, stage);

        NbtCompound root = stack.getOrCreateSubNbt(ROOT);
        if (!root.contains(ADAPT, NbtElement.COMPOUND_TYPE)) {
            root.put(ADAPT, new NbtCompound());
        }
        NbtCompound all = root.getCompound(ADAPT);
        NbtCompound e = new NbtCompound();
        e.putInt("Stage", stage);
        if (active != stage) {
            e.putInt("Active", active);
        }
        e.putFloat("Progress", progress);
        if (name != null) {
            e.putString("Name", name);
        }
        all.put(key, e);
    }

    /** Выбор этапа в меню (0..достигнутый максимум). */
    public static void setActive(ItemStack stack, String key, int active) {
        NbtCompound e = entryOrNull(stack, key);
        if (e == null) {
            return;
        }
        int stage = e.getInt("Stage");
        int a = Math.max(0, Math.min(stage, active));
        if (a == stage) {
            e.remove("Active");
        } else {
            e.putInt("Active", a);
        }
    }

    /** Сколько восьмых долей оборота сделало колесо (по 1 за основной этап, 8 за финальный). */
    public static int getEighths(ItemStack stack) {
        NbtCompound root = stack.getSubNbt(ROOT);
        return root == null ? 0 : root.getInt("Eighths");
    }

    public static void addEighths(ItemStack stack, int n) {
        NbtCompound root = stack.getOrCreateSubNbt(ROOT);
        root.putInt("Eighths", root.getInt("Eighths") + n);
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
            list.add(new Entry(key, e.getInt("Stage"), activeOf(e), e.getFloat("Progress"), e.getString("Name")));
        }
        return list;
    }
}
