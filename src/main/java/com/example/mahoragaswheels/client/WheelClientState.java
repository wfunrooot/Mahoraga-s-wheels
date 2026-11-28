package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.HashMap;
import java.util.Map;

/** Клиентская память: сколько восьмых долей оборота у колеса каждого игрока и плавный поворот. */
public final class WheelClientState {
    private static final Map<Integer, Integer> EIGHTHS = new HashMap<>();
    private static final Map<Integer, Spin> SPINS = new HashMap<>();

    private WheelClientState() {}

    private static final class Spin {
        float current;
        long lastNanos;

        Spin(float current, long lastNanos) {
            this.current = current;
            this.lastNanos = lastNanos;
        }
    }

    public static void setEighths(int entityId, int eighths) {
        EIGHTHS.put(entityId, eighths);
    }

    public static void clear() {
        EIGHTHS.clear();
        SPINS.clear();
    }

    /** Текущий угол колеса в градусах: плавно догоняет целевой. */
    public static float currentAngle(int entityId, int fallbackEighths) {
        float target = EIGHTHS.getOrDefault(entityId, fallbackEighths) * 45.0f;
        long now = System.nanoTime();
        Spin spin = SPINS.get(entityId);
        if (spin == null) {
            // Первый раз видим это колесо: ставим сразу, без прокрутки
            SPINS.put(entityId, new Spin(target, now));
            return target;
        }
        float dt = (now - spin.lastNanos) / 1.0e9f;
        spin.lastNanos = now;
        float step = Math.max(1.0f, MahoragasWheels.CONFIG.spinSpeedDegPerSecond) * dt;
        if (spin.current < target) {
            spin.current = Math.min(target, spin.current + step);
        } else if (spin.current > target) {
            spin.current = Math.max(target, spin.current - step);
        }
        return spin.current;
    }
}
