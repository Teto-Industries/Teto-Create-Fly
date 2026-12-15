package dev.teto.pair.mixin;

import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.teto.pair.PairClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientSubLevelContainer.class)
abstract class FlightOwnerProbe {
    @Inject(method = "createSubLevel", at = @At("RETURN"))
    private void teto$bindFlight(CallbackInfoReturnable<SubLevel> cir) {
        var body = (ClientSubLevel) cir.getReturnValue();
        ((PairClient.FlightOwner) body.getInterpolator()).teto$setOwner(body.getUniqueId());
    }
}
