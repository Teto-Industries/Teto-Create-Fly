package com.zurrtum.create.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.client.catnip.render.EntityBlockLayer;
import com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import com.zurrtum.create.client.vanillin.VanillaVisuals;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityRenderDispatcherMixin {
    @WrapMethod(method = "submit")
    private void create$submitDamage(BlockEntityRenderState state, PoseStack stack, SubmitNodeCollector collector,
                                     CameraRenderState camera, Operation<Void> original) {
        if (state.breakProgress != null) {
            var manager = VisualizationManagerImpl.get(Minecraft.getInstance().level);
            // Live visuals already receive Flywheel crumbling. A full renderer owns its animated parts.
            if (manager == null || manager.blockEntities().getStorage().visualAtPos(state.blockPos.asLong()) == null) {
                ScopedValue.where(EntityBlockLayer.DAMAGE, state.breakProgress).run(() -> original.call(state, stack, collector, camera));
                return;
            }
        }
        original.call(state, stack, collector, camera);
    }

    @Inject(method = "onResourceManagerReload(Lnet/minecraft/server/packs/resources/ResourceManager;)V", at = @At("TAIL"))
    private void onReload(
        ResourceManager resourceManager,
        CallbackInfo ci,
        @Local BlockEntityRendererProvider.Context context
    ) {
        VanillaVisuals.onReloadModel(context.entityModelSet(), context.blockModelResolver());
    }
}
