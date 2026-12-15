package dev.eriksonn.aeronautics.gametest.mixin;

import dev.eriksonn.aeronautics.gametest.LateJoinClientGameTest;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SubLevelTrackingSystem.class)
abstract class PlotTrackingProbe {
    @Inject(method = "*", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/sublevel/plot/LevelPlot;getLoadedChunks()Ljava/util/Collection;"))
    private void teto$countPlotScan(CallbackInfo ci) {
        LateJoinClientGameTest.trackingScans++;
    }
}
