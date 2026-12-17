package com.zurrtum.create.mixin;

import com.zurrtum.create.content.equipment.bell.HauntedBellPulser;
import com.zurrtum.create.content.redstone.link.controller.LinkedControllerServerHandler;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public class ServerPlayerMixin {
    @Inject(method = {"disconnect()V", "die(Lnet/minecraft/world/damagesource/DamageSource;)V"}, at = @At("HEAD"))
    private void releaseControllers(CallbackInfo ci) {
        LinkedControllerServerHandler.releaseAll((ServerPlayer) (Object) this);
    }

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void tickPost(CallbackInfo ci) {
        HauntedBellPulser.hauntedBellCreatesPulse((ServerPlayer) (Object) this);
    }
}
