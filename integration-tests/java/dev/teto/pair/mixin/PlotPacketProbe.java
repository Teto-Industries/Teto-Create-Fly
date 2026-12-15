package dev.teto.pair.mixin;

import dev.teto.pair.PairClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class PlotPacketProbe {
    @Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
    private void teto$afterChunk(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        PairClient.onFullChunk(packet.x(), packet.z());
    }

    @Inject(method = "handleBlockEvent", at = @At("RETURN"))
    private void teto$afterEvent(ClientboundBlockEventPacket packet, CallbackInfo ci) {
        if (packet.getBlock() == Blocks.PISTON && packet.getB0() == 0) PairClient.onPistonExtension(packet.getPos());
    }

    @Inject(method = "handleBlockUpdate", at = @At("RETURN"))
    private void teto$afterBlock(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        PairClient.onPlotPacket(Minecraft.getInstance().level, packet.getPos());
    }

    @Inject(method = "handleChunkBlocksUpdate", at = @At("RETURN"))
    private void teto$afterSection(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        packet.runUpdates((pos, state) -> PairClient.onPlotPacket(level, pos));
    }

    @Inject(method = "handleLightUpdatePacket", at = @At("RETURN"))
    private void teto$afterLight(ClientboundLightUpdatePacket packet, CallbackInfo ci) {
        if (!packet.lightData().blockYMask().isEmpty() || !packet.lightData().emptyBlockYMask().isEmpty()) {
            PairClient.onBlockLight(packet.x(), packet.z());
        }
    }
}
