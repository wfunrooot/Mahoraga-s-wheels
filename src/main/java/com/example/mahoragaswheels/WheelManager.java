package com.example.mahoragaswheels;

import com.example.mahoragaswheels.boss.CompanionShadows;
import com.example.mahoragaswheels.boss.MahoragaCompanion;
import eu.pb4.trinkets.api.TrinketsApi;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Основная логика: поиск колеса, сопротивление, подсчёт урона, уведомления. */
public final class WheelManager {
    private WheelManager() {}

    /** Колесо работает только когда надето в слот Trinkets (голова / колесо Махораги). */
    @Nullable
    public static ItemStack findWheel(Player player) {
        return TrinketsApi.getAttachment(player).findFirst(MahoragasWheels.WHEEL)
                .map(eu.pb4.trinkets.api.TrinketSlotAccess::get).orElse(null);
    }
    public static ItemStack findActiveWheel(ServerPlayer player) {
        return com.example.mahoragaswheels.itadori.ItadoriProgress.owns(player) ? null : findWheel(player);
    }

    /** Уменьшает входящий урон по выбранному в меню этапу адаптации. */
    public static float reduceDamage(ServerPlayer player, DamageSource source, float amount) {
        if (source.is(com.example.mahoragaswheels.boss.WorldSlash.DAMAGE_TYPE) || amount <= 0.0f) {
            return amount;
        }
        ItemStack wheel = findActiveWheel(player);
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

    public static float limitRetaliation(ServerPlayer player, DamageSource source, float healthDamage) {
        if ((source.is(DamageTypes.MOB_ATTACK) || source.is(com.example.mahoragaswheels.boss.MahoragaBossEntity.RAM_IMPACT))
                && source.getEntity() instanceof MahoragaCompanion companion) {
            return companion.limitRetaliation(player, healthDamage);
        }
        return healthDamage;
    }

    /** Засчитывает реально потерянное здоровье (после сопротивления колеса). */
    public static void recordDamage(ServerPlayer player, DamageSource source, float lost) {
        if (lost <= 0.0f) {
            return;
        }
        if ((source.is(DamageTypes.MOB_ATTACK) || source.is(com.example.mahoragaswheels.boss.MahoragaBossEntity.RAM_IMPACT))
                && source.getEntity() instanceof MahoragaCompanion companion) {
            companion.recordRetaliation(player, lost);
        } else if (!source.is(DamageTypes.THORNS) && source.getEntity() instanceof ServerPlayer attacker) {
            CompanionShadows.recordOwnerDamage(player, attacker, lost);
        }
        ItemStack wheel = findActiveWheel(player);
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

    private static void notifyStage(ServerPlayer player, DamageCategory.Result r, int stage) {
        int percent = Math.round(MahoragasWheels.CONFIG.resistance(stage) * 100.0f);
        Component title;
        if (stage >= WheelData.MAX_STAGE) {
            title = Component.literal("Адаптация к " + r.phrase() + " завершена!")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        } else if (stage == WheelData.MAIN_STAGES) {
            title = Component.literal("Пройден этап " + stage + "/" + WheelData.MAIN_STAGES
                    + " адаптации к " + r.phrase() + ". Колесо сделало полный оборот!")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        } else {
            title = Component.literal("Пройден этап " + stage + "/" + WheelData.MAIN_STAGES
                    + " адаптации к " + r.phrase())
                    .withStyle(ChatFormatting.GOLD);
        }
        if (MahoragasWheels.CONFIG.sendChatMessages) {
            player.sendSystemMessage(title);
            player.sendSystemMessage(Component.literal("Сопротивление: " + percent + "%").withStyle(ChatFormatting.YELLOW));
        }
        int fromPercent = Math.round(MahoragasWheels.CONFIG.resistance(stage - 1) * 100.0f);
        WheelNetworking.sendStageNotice(player, r.phrase(), stage, fromPercent, percent);

        // Остальные игроки рядом слышат поворот колеса (сам владелец слышит его в уведомлении).
        // Громкость выше 1.0 расширяет радиус: 16 блоков на каждую единицу.
        float radius = MahoragasWheels.CONFIG.wheelSoundRadius;
        if (radius > 0.0F) {
            player.level().playSound(player, player.getX(), player.getY() + 1.0, player.getZ(),
                    stage >= WheelData.MAX_STAGE ? MahoragasWheels.WHEEL_TURN_FINAL_WORLD
                            : MahoragasWheels.WHEEL_TURN_WORLD,
                    SoundSource.PLAYERS, Math.max(1.0F, radius / 16.0F), 1.0F);
        }
    }
}
