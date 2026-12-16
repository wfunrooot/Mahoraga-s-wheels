package com.example.mahoragaswheels;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import java.util.function.Consumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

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

    private static CompoundTag root(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompoundOrEmpty(ROOT);
    }

    private static void updateRoot(ItemStack stack, Consumer<CompoundTag> change) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            CompoundTag root = tag.getCompoundOrEmpty(ROOT);
            change.accept(root);
            tag.put(ROOT, root);
        });
    }

    private static CompoundTag entryOrNull(ItemStack stack, String key) {
        CompoundTag root = root(stack);
        if (!root.contains(ADAPT)) {
            return null;
        }
        CompoundTag all = root.getCompoundOrEmpty(ADAPT);
        return all.contains(key) ? all.getCompoundOrEmpty(key) : null;
    }

    private static int activeOf(CompoundTag e) {
        int stage = e.getIntOr("Stage", 0);
        if (!e.contains("Active")) {
            return stage;
        }
        return Math.max(0, Math.min(stage, e.getIntOr("Active", 0)));
    }

    public static int getStage(ItemStack stack, String key) {
        CompoundTag e = entryOrNull(stack, key);
        return e == null ? 0 : e.getIntOr("Stage", 0);
    }

    public static int getActive(ItemStack stack, String key) {
        CompoundTag e = entryOrNull(stack, key);
        return e == null ? 0 : activeOf(e);
    }

    public static float getProgress(ItemStack stack, String key) {
        CompoundTag e = entryOrNull(stack, key);
        return e == null ? 0.0f : e.getFloatOr("Progress", 0f);
    }

    /** Записывает достигнутый этап и прогресс. Выбранный этап следует за максимумом, если был на нём. */
    public static void set(ItemStack stack, String key, String name, int stage, float progress) {
        updateRoot(stack, root -> {
            CompoundTag all = root.getCompoundOrEmpty(ADAPT);
            CompoundTag e = all.getCompoundOrEmpty(key);
            int prevStage = e.getIntOr("Stage", 0);
            int prevActive = activeOf(e);
            int active = prevActive == prevStage ? stage : Math.min(prevActive, stage);
            e.remove("Active");
            e.putInt("Stage", stage);
            if (active != stage) {
                e.putInt("Active", active);
            }
            e.putFloat("Progress", progress);
            if (name != null) {
                e.putString("Name", name);
            }
            all.put(key, e);
            root.put(ADAPT, all);
        });
    }

    /** Выбор этапа в меню (0..достигнутый максимум). */
    public static void setActive(ItemStack stack, String key, int active) {
        updateRoot(stack, root -> {
            CompoundTag all = root.getCompoundOrEmpty(ADAPT);
            all.getCompound(key).ifPresent(e -> {
                int stage = e.getIntOr("Stage", 0);
                int selected = Math.clamp(active, 0, stage);
                if (selected == stage) e.remove("Active");
                else e.putInt("Active", selected);
            });
        });
    }

    /** Сколько восьмых долей оборота сделало колесо (по 1 за основной этап, 8 за финальный). */
    public static int getEighths(ItemStack stack) {
        CompoundTag root = root(stack);
        return root.getIntOr("Eighths", 0);
    }

    public static void addEighths(ItemStack stack, int n) {
        updateRoot(stack, root -> root.putInt("Eighths", root.getIntOr("Eighths", 0) + n));
    }

    public static List<Entry> entries(ItemStack stack) {
        List<Entry> list = new ArrayList<>();
        CompoundTag root = root(stack);
        if (!root.contains(ADAPT)) {
            return list;
        }
        CompoundTag all = root.getCompoundOrEmpty(ADAPT);
        for (String key : all.keySet()) {
            CompoundTag e = all.getCompoundOrEmpty(key);
            list.add(new Entry(key, e.getIntOr("Stage", 0), activeOf(e), e.getFloatOr("Progress", 0f), e.getStringOr("Name", "")));
        }
        return list;
    }
}
