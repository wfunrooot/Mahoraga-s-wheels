package com.example.mahoragaswheels;

import com.example.mahoragaswheels.boss.CompanionShadows;
import com.example.mahoragaswheels.boss.MahoragaCompanion;
import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.TrinketComponent;
import dev.emi.trinkets.api.TrinketsApi;
import java.util.List;
import java.util.Optional;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Pair;
import org.jetbrains.annotations.Nullable;

/** Основная логика: поиск колеса, сопротивление, подсчёт урона, уведомления. */
public final class WheelManager {
    private WheelManager() {}

    /** Колесо работает только когда надето в слот Trinkets (голова / колесо Махораги). */
    @Nullable
    public static ItemStack findWheel(PlayerEntity player) {
        Optional<TrinketComponent> component = TrinketsApi.getTrinketComponent(player);
        if (component.isEmpty()) {
            return null;
        }
        List<Pair<SlotReference, ItemStack>> equipped = component.get().getEquipped(MahoragasWheels.WHEEL);
        if (equipped.isEmpty()) {
            return null;
        }
        return equipped.get(0).getRight();
    }

    /** Уменьшает входящий урон по выбранному в меню этапу адаптации. */
    public static float reduceDamage(ServerPlayerEntity player, DamageSource source, float amount) {
        if (amount <= 0.0f) {
            return amount;
        }
        ItemStack wheel = findWheel(player);
        if (wheel == null) {
            return amount;
        }
        DamageCategory.Result r = DamageCategory.classify(source);
        if (r == null) {
            return amount;
        }
        int active = WheelData.getActive(wheel, r.key());
        return amount * (1.0f - MahoragasWheels.CONFIG.resistance(active));
    }

    public static float limitRetaliation(ServerPlayerEntity player, DamageSource source, float healthDamage) {
        if (source.isOf(DamageTypes.MOB_ATTACK) && source.getAttacker() instanceof MahoragaCompanion companion) {
            return companion.limitRetaliation(player, healthDamage);
        }
        return healthDamage;
    }

    /** Засчитывает реально потерянное здоровье (после сопротивления колеса). */
    public static void recordDamage(ServerPlayerEntity player, DamageSource source, float lost) {
        if (lost <= 0.0f) {
            return;
        }
        if (source.isOf(DamageTypes.MOB_ATTACK) && source.getAttacker() instanceof MahoragaCompanion companion) {
            companion.recordRetaliation(player, lost);
        } else if (!source.isOf(DamageTypes.THORNS) && source.getAttacker() instanceof ServerPlayerEntity attacker) {
            CompanionShadows.recordOwnerDamage(player, attacker, lost);
        }
        ItemStack wheel = findWheel(player);
        if (wheel == null) {
            return;
        }
        DamageCategory.Result r = DamageCategory.classify(source);
        if (r == null) {
            return;
        }

        String key = r.key();
        int stage = WheelData.getStage(wheel, key);
        if (stage >= WheelData.MAX_STAGE) {
            return;
        }
        // Пока выбран этап ниже достигнутого, прогресс стоит на месте (если не включено в конфиге)
        int active = WheelData.getActive(wheel, key);
        if (active < stage && !MahoragasWheels.CONFIG.countProgressWhenLowered) {
            return;
        }

        float need = MahoragasWheels.CONFIG.requirement(stage);
        float progress = WheelData.getProgress(wheel, key) + lost;

        if (progress >= need) {
            progress -= need;
            stage++;
            WheelData.set(wheel, key, r.name(), stage, stage >= WheelData.MAX_STAGE ? 0.0f : progress);
            WheelData.addEighths(wheel, stage >= WheelData.MAX_STAGE ? WheelData.MAIN_STAGES : 1);
            if (stage == 1 || stage == WheelData.MAX_STAGE) {
                WheelAdvancements.syncFromWheel(player, wheel);
            }
            notifyStage(player, r, stage);
            WheelNetworking.sendTurn(player);
        } else {
            WheelData.set(wheel, key, r.name(), stage, progress);
        }
    }

    private static void notifyStage(ServerPlayerEntity player, DamageCategory.Result r, int stage) {
        int percent = Math.round(MahoragasWheels.CONFIG.resistance(stage) * 100.0f);
        Text title;
        if (stage >= WheelData.MAX_STAGE) {
            title = Text.literal("Адаптация к " + r.phrase() + " завершена!")
                    .formatted(Formatting.GOLD, Formatting.BOLD);
        } else if (stage == WheelData.MAIN_STAGES) {
            title = Text.literal("Пройден этап " + stage + "/" + WheelData.MAIN_STAGES
                    + " адаптации к " + r.phrase() + ". Колесо сделало полный оборот!")
                    .formatted(Formatting.GOLD, Formatting.BOLD);
        } else {
            title = Text.literal("Пройден этап " + stage + "/" + WheelData.MAIN_STAGES
                    + " адаптации к " + r.phrase())
                    .formatted(Formatting.GOLD);
        }
        if (MahoragasWheels.CONFIG.sendChatMessages) {
            player.sendMessage(title, false);
            player.sendMessage(Text.literal("Сопротивление: " + percent + "%").formatted(Formatting.YELLOW), false);
        }
        int fromPercent = Math.round(MahoragasWheels.CONFIG.resistance(stage - 1) * 100.0f);
        WheelNetworking.sendStageNotice(player, r.phrase(), stage, fromPercent, percent);

        // Остальные игроки рядом слышат поворот колеса (сам владелец слышит его в уведомлении).
        // Громкость выше 1.0 расширяет радиус: 16 блоков на каждую единицу.
        float radius = MahoragasWheels.CONFIG.wheelSoundRadius;
        if (radius > 0.0F) {
            player.getWorld().playSound(player, player.getX(), player.getY() + 1.0, player.getZ(),
                    stage >= WheelData.MAX_STAGE ? MahoragasWheels.WHEEL_TURN_FINAL_WORLD
                            : MahoragasWheels.WHEEL_TURN_WORLD,
                    SoundCategory.PLAYERS, Math.max(1.0F, radius / 16.0F), 1.0F);
        }
    }
}
