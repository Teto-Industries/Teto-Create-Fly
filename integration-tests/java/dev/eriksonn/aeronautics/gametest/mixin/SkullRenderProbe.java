package dev.eriksonn.aeronautics.gametest.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.eriksonn.aeronautics.gametest.ClientSkullRenderGameTest;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.blockentity.state.SkullBlockRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class SkullRenderProbe {
    @Inject(method = "submit", at = @At("RETURN"))
    private void teto$recordHead(BlockEntityRenderState state, PoseStack poses, SubmitNodeCollector collector,
                                 CameraRenderState camera, CallbackInfo ci) {
        if (ClientSkullRenderGameTest.observing && state instanceof SkullBlockRenderState) {
            ClientSkullRenderGameTest.submittedHeads.add(state.blockPos.immutable());
        }
    }
}
