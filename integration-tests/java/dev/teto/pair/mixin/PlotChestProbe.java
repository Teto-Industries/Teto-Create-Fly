package dev.teto.pair.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.teto.pair.PairClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class PlotChestProbe {
    @Inject(method = "submit", at = @At("RETURN"))
    private void teto$plotChest(BlockEntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                CameraRenderState camera, CallbackInfo ci) {
        PairClient.onBlockEntity(state.blockPos, pose);
    }
}
