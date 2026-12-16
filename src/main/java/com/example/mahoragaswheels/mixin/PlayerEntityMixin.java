package com.example.mahoragaswheels.mixin;

import com.example.mahoragaswheels.WheelManager;
import com.example.mahoragaswheels.boss.GrappleHold;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerEntityMixin implements GrappleHold {
    @Unique private GrappleHold.Holder mahoraga$holder;

    @Override
    public void mahoragaHold(GrappleHold.Holder boss) {
        mahoraga$holder = boss;
    }

    @Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
    private void mahoraga$pinPose(CallbackInfo ci) {
        if (mahoraga$holder == null) return;
        Player player = (Player)(Object)this;
        if (mahoraga$holder.holds(player)) {
            player.setPose(Pose.SWIMMING);
            ci.cancel();
        } else mahoraga$holder = null;
    }

    @Unique
    private float mahoraga$healthBefore = -1.0F;

    // 1) Перед применением урона запоминаем здоровье
    @Inject(method = "actuallyHurt", at = @At("HEAD"))
    private void mahoraga$before(ServerLevel world, DamageSource source, float amount, CallbackInfo ci) {
        this.mahoraga$healthBefore = ((Player) (Object) this).getHealth();
    }

    // 2) Уменьшаем входящий урон по текущему этапу адаптации
    @ModifyVariable(method = "actuallyHurt", at = @At("HEAD"), argsOnly = true)
    private float mahoraga$reduce(float amount, ServerLevel world, DamageSource source, float incoming) {
        if ((Object) this instanceof ServerPlayer player) {
            return WheelManager.reduceDamage(player, source, amount);
        }
        return amount;
    }

    // Cap retaliation after shields, armor and absorption have been accounted for.
    @ModifyVariable(method = "actuallyHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getCombatTracker()Lnet/minecraft/world/damagesource/CombatTracker;"), argsOnly = true, ordinal = 0,
            require = 1)
    private float mahoraga$limitRetaliation(float healthDamage, ServerLevel world, DamageSource source, float incoming) {
        if ((Object) this instanceof ServerPlayer player) {
            return WheelManager.limitRetaliation(player, source, healthDamage);
        }
        return healthDamage;
    }

    // После применения считаем, сколько здоровья реально потеряно
    @Inject(method = "actuallyHurt", at = @At("RETURN"))
    private void mahoraga$after(ServerLevel world, DamageSource source, float amount, CallbackInfo ci) {
        if (this.mahoraga$healthBefore < 0.0F) {
            return;
        }
        Player self = (Player) (Object) this;
        float lost = this.mahoraga$healthBefore - self.getHealth();
        this.mahoraga$healthBefore = -1.0F;
        if (lost > 0.0F && self instanceof ServerPlayer player) {
            WheelManager.recordDamage(player, source, lost);
        }
    }
}
