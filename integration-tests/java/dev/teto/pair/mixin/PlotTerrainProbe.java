package dev.teto.pair.mixin;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.PlotSectionMesh;
import dev.teto.pair.PairClient;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlotSectionMesh.class)
abstract class PlotTerrainProbe {
    @Inject(method = "compile", at = @At("RETURN"))
    private static void teto$plotSection(ClientSubLevel body, long node, LevelChunkSection section, int revision,
            Vec3 eye, CallbackInfoReturnable<PlotSectionMesh> cir) {
        PairClient.onPlotSection(node, section);
    }
}
