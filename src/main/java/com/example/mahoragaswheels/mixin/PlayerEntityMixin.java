package com.example.mahoragaswheels.mixin;

import com.example.mahoragaswheels.WheelManager;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin {
    @Unique
    private float mahoraga$healthBefore = -1.0F;

    // 1) Перед применением урона запоминаем здоровье
    @Inject(method = "applyDamage", at = @At("HEAD"))
    private void mahoraga$before(DamageSource source, float amount, CallbackInfo ci) {
        this.mahoraga$healthBefore = ((PlayerEntity) (Object) this).getHealth();
    }

    // 2) Уменьшаем входящий урон по текущему этапу адаптации
    @ModifyVariable(method = "applyDamage", at = @At("HEAD"), argsOnly = true)
    private float mahoraga$reduce(float amount, DamageSource source) {
        if ((Object) this instanceof ServerPlayerEntity player) {
            return WheelManager.reduceDamage(player, source, amount);
        }
        return amount;
    }

    // applyDamage stores its amount three times: after armor, effects, and absorption.
    @ModifyVariable(method = "applyDamage", at = @At(value = "STORE", ordinal = 2), argsOnly = true, ordinal = 0,
            require = 1)
    private float mahoraga$limitRetaliation(float healthDamage, DamageSource source) {
        if ((Object) this instanceof ServerPlayerEntity player) {
            return WheelManager.limitRetaliation(player, source, healthDamage);
        }
        return healthDamage;
    }

    // После применения считаем, сколько здоровья реально потеряно
    @Inject(method = "applyDamage", at = @At("TAIL"))
    private void mahoraga$after(DamageSource source, float amount, CallbackInfo ci) {
        if (this.mahoraga$healthBefore < 0.0F) {
            return;
        }
        PlayerEntity self = (PlayerEntity) (Object) this;
        float lost = this.mahoraga$healthBefore - self.getHealth();
        this.mahoraga$healthBefore = -1.0F;
        if (lost > 0.0F && self instanceof ServerPlayerEntity player) {
            WheelManager.recordDamage(player, source, lost);
        }
    }
}
