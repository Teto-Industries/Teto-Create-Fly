package dev.teto.pair.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.sublevel.render.SubLevelMovingBlockRenderState;
import dev.teto.pair.PairClient;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SubmitNodeStorage.class)
abstract class PlotTerrainProbe {
    @Inject(method = "submitMovingBlock", at = @At("RETURN"))
    private void teto$plotBlock(PoseStack pose, MovingBlockRenderState state, int overlay, CallbackInfo ci) {
        if (state instanceof SubLevelMovingBlockRenderState) PairClient.onPlotBlock(state);
    }
}
