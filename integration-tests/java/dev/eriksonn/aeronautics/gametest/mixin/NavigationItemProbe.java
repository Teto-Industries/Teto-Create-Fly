package dev.eriksonn.aeronautics.gametest.mixin;

import dev.eriksonn.aeronautics.gametest.LateJoinClientGameTest;
import dev.simulated_team.simulated.content.blocks.nav_table.NavTableRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStackRenderState.class)
abstract class NavigationItemProbe {
    @Inject(method = "submit", at = @At("RETURN"))
    private void checkNavigationItem(CallbackInfo ci) {
        if (LateJoinClientGameTest.watchingCompass && !((ItemStackRenderState) (Object) this).isEmpty()
                && StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                        frame.getClassName().equals(NavTableRenderer.class.getName())))) {
            LateJoinClientGameTest.watchingCompass = false;
        }
    }
}
