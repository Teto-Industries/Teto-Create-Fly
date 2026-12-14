package dev.teto.pair.mixin;

import dev.teto.pair.PairClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class PlotPacketProbe {
    @Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
    private void teto$afterChunk(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        PairClient.onPlotPacket(Minecraft.getInstance().level, packet.x(), packet.z());
    }
}
