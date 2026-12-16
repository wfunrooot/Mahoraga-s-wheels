package com.example.mahoragaswheels.mixin;

import com.example.mahoragaswheels.client.ItadoriClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class ItadoriAttackMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void itadori$attack(CallbackInfoReturnable<Boolean> ci) {
        if (ItadoriClient.attack((Minecraft)(Object)this)) ci.setReturnValue(true);
    }
}
