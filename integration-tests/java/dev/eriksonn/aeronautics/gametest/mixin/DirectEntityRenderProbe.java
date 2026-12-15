package dev.eriksonn.aeronautics.gametest.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.eriksonn.aeronautics.gametest.DirectEntityRenderGameTest;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class DirectEntityRenderProbe {
    @Inject(method = "submit", at = @At("RETURN"))
    private void teto$submitted(EntityRenderState state, CameraRenderState camera, double x, double y, double z,
                                PoseStack poses, SubmitNodeCollector collector, CallbackInfo ci) {
        if (state == DirectEntityRenderGameTest.pending) DirectEntityRenderGameTest.pending = null;
    }
}
