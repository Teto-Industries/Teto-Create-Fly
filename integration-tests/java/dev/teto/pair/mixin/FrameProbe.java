package dev.teto.pair.mixin;

import dev.teto.pair.ConvoyClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class FrameProbe {
    @Inject(method = "renderFrame(Z)V", at = @At("RETURN"))
    private void teto$frame(boolean tick, CallbackInfo ci) {
        ConvoyClient.frame();
    }
}
