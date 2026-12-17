package dev.eriksonn.aeronautics.gametest.mixin;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Fabric's client test runner hosts a dedicated server in the client JVM. Unlike a real
 * dedicated server it inherits the client's Fabric event bus. DH 3.4.1's client proxy
 * assumes every multiplayer block use is on a ClientLevel and casts before returning PASS.
 * Keep its client notification on the logical client; the real server interaction must run.
 */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.fabric.FabricClientProxy", remap = false)
abstract class DedicatedClientEventIsolation {
    @ModifyArg(method = "registerEvents", at = @At(value = "INVOKE",
            target = "Lnet/fabricmc/fabric/api/event/Event;register(Ljava/lang/Object;)V"))
    private Object clientListener(Object listener) {
        if (!(listener instanceof UseBlockCallback use)) return listener;
        return (UseBlockCallback) (player, level, hand, hit) -> level.isClientSide()
                ? use.interact(player, level, hand, hit) : InteractionResult.PASS;
    }
}
