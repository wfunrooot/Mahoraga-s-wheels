package com.example.mahoragaswheels.mixin;

import com.example.mahoragaswheels.client.ItadoriClient;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class ItadoriPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void itadori$pose(AvatarRenderState state, CallbackInfo ci) {
        ItadoriClient.pose((PlayerModel)(Object)this, state);
    }
}
