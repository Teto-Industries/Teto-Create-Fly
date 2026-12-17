package dev.teto.pair.mixin;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.PlotSectionMesh;
import dev.teto.pair.PairClient;
import net.minecraft.world.level.chunk.LevelChunkSection;
import dev.ryanhcode.sable.sublevel.render.PlotMeshCompiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlotMeshCompiler.class)
abstract class PlotTerrainProbe {
    @Inject(method = "start", at = @At("RETURN"))
    private static void teto$plotSection(ClientSubLevel body, long node, LevelChunkSection section,
            PlotSectionMesh.Layout layout, CallbackInfoReturnable<PlotMeshCompiler> cir) {
        if (cir.getReturnValue() != null) PairClient.onPlotSection(node, section);
    }
}
