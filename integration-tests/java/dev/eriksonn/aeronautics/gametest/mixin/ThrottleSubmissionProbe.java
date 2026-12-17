package dev.eriksonn.aeronautics.gametest.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.eriksonn.aeronautics.gametest.MixedPlotTest;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverRenderer;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ThrottleLeverRenderer.class)
abstract class ThrottleSubmissionProbe {
    // Supply a plot hit only to the sampled renderer, without changing global picking state.
    @ModifyExpressionValue(method = "renderSafe", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;hitResult:Lnet/minecraft/world/phys/HitResult;"))
    private HitResult teto$hover(HitResult hit) {
        return MixedPlotTest.hoverLever(hit);
    }

    @Inject(method = "renderSafe", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/zurrtum/create/client/catnip/render/SuperByteBuffer;submit(Lnet/minecraft/client/renderer/rendertype/RenderType;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;)V"))
    private void teto$countPart(CallbackInfo ci) {
        MixedPlotTest.leverPartSubmitted();
    }

    @Inject(method = "renderOutline", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitShapeOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/client/renderer/rendertype/RenderType;IFZ)V"))
    private static void teto$countOutline(CallbackInfo ci) {
        MixedPlotTest.leverOutlineSubmitted();
    }
}
