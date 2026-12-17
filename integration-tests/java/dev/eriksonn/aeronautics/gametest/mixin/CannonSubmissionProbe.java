package dev.eriksonn.aeronautics.gametest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.client.catnip.render.SuperByteBuffer;
import dev.eriksonn.aeronautics.content.blocks.mounted_potato_cannon.MountedPotatoCannonRenderer;
import dev.eriksonn.aeronautics.gametest.MixedPlotTest;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MountedPotatoCannonRenderer.class)
abstract class CannonSubmissionProbe {
    @WrapOperation(method = "renderComponents", at = @At(value = "INVOKE",
            target = "Lcom/zurrtum/create/client/catnip/render/SuperByteBuffer;submit(Lnet/minecraft/client/renderer/rendertype/RenderType;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;)V"))
    private void teto$countPart(SuperByteBuffer part, RenderType type, PoseStack stack,
                                OrderedSubmitNodeCollector collector, Operation<Void> original) {
        original.call(part, type, stack, collector);
        MixedPlotTest.cannonSubmitted(part);
    }
}
