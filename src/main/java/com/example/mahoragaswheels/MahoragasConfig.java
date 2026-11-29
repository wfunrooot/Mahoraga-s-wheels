package com.example.mahoragaswheels;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** JSON-конфиг: config/mahoragas_wheels.json */
public class MahoragasConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Сколько единиц здоровья (1 сердце = 2) нужно потерять для одного из 8 основных этапов. */
    public float stageDamage = 180.0f;
    /** Сколько нужно для финального этапа. */
    public float finalDamage = 300.0f;
    /** Сопротивление (%) для количества пройденных этапов 0..9 (9 = финал пройден). */
    public int[] resistancePercent = {0, 7, 14, 21, 28, 36, 42, 50, 90, 100};
    /** Считать ли урон в прогресс, пока в меню выбран этап ниже достигнутого. */
    public boolean countProgressWhenLowered = false;

    // --- Колесо над головой (клиент) ---
    /** Показывать колесо над головой игрока. */
    public boolean showWheel = true;
    /** Диаметр колеса в блоках. */
    public float wheelDiameter = 2.0f;
    /** Высота центра колеса над центром головы (блоки). */
    public float wheelHeight = 0.8f;
    /** Сдвиг нимба вперёд от центра головы (блоки), отрицательное значение назад. */
    public float wheelShiftForward = 0.0f;
    /** true: нимб наклоняется вместе с головой (как обычные аксессуары), false: остаётся горизонтальным. */
    public boolean wheelFollowHeadTilt = false;
    /** Скорость поворота колеса при смене этапа (градусов в секунду). */
    public float spinSpeedDegPerSecond = 120.0f;
    /** true: колесо крутится по часовой (вид сверху), false: против часовой. */
    public boolean wheelClockwise = true;

    // --- Уведомление о пройденном этапе ---
    /** Показывать на экране уведомление с колесом (клиент). */
    public boolean showStageNotification = true;
    /** Размер уведомления (клиент), от 0.5 до 2.0. */
    public float notificationScale = 1.0f;
    /** Дублировать сообщение о пройденном этапе в чат (сервер). */
    public boolean sendChatMessages = true;
    /** Радиус (в блоках), в котором другие игроки слышат поворот колеса. 0 = не слышат (сервер). */
    public float wheelSoundRadius = 32.0f;

    public float requirement(int completedStages) {
        if (completedStages < WheelData.MAIN_STAGES) {
            return stageDamage;
        }
        return finalDamage;
    }

    /** Доля поглощаемого урона от 0.0 до 1.0 */
    public float resistance(int completedStages) {
        int i = Math.max(0, Math.min(completedStages, resistancePercent.length - 1));
        return Math.max(0, Math.min(100, resistancePercent[i])) / 100.0f;
    }

    public static MahoragasConfig load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("mahoragas_wheels.json");
        try {
            if (Files.exists(path)) {
                MahoragasConfig cfg = GSON.fromJson(Files.readString(path), MahoragasConfig.class);
                if (cfg != null && cfg.resistancePercent != null && cfg.resistancePercent.length > 0) {
                    return cfg;
                }
            }
            MahoragasConfig cfg = new MahoragasConfig();
            Files.writeString(path, GSON.toJson(cfg));
            return cfg;
        } catch (IOException | RuntimeException e) {
            MahoragasWheels.LOGGER.error("Не удалось прочитать конфиг, используются значения по умолчанию", e);
            return new MahoragasConfig();
        }
    }
}
