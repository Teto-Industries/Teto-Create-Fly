package dev.teto.pair.mixin;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.network.client.SubLevelSnapshotInterpolator;
import dev.teto.pair.PairClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(SubLevelSnapshotInterpolator.class)
abstract class FlightSnapshotProbe implements PairClient.FlightOwner {
    @Unique private UUID teto$owner;

    @Override
    public void teto$setOwner(UUID id) {
        teto$owner = id;
    }

    // Inside Sable's duplicate-tick guard, including the two initial tracking snapshots.
    @Inject(method = "receiveSnapshot", at = @At(value = "NEW",
            target = "dev/ryanhcode/sable/network/client/SubLevelSnapshotInterpolator$Snapshot"))
    private void teto$accepted(int tick, Pose3dc pose, CallbackInfo ci) {
        PairClient.onFlightSnapshot(teto$owner, tick, pose.position().y());
    }
}
