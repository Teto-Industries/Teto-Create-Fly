package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.client.catnip.gui.ScreenOpener;
import com.zurrtum.create.client.ponder.foundation.ui.PonderUI;
import dev.ryanhcode.offroad.index.OffroadBlocks;
import dev.simulated_team.simulated.index.SimBlocks;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public final class AssemblerPonderClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            context.runOnClient(client -> PonderTemplateChecks.checkAll(client.getResourceManager()));
            checkIntro(context, SimBlocks.PHYSICS_ASSEMBLER.get(), new BlockPos(3, 2, 1), "physics-assembler-ponder");
            checkIntro(context, OffroadBlocks.BOREHEAD_BEARING_BLOCK.get(), new BlockPos(2, 2, 3), "borehead-bearing-ponder");
        }
    }

    private static void checkIntro(ClientGameTestContext context, Block expected, BlockPos pos, String name) {
        context.runOnClient(client -> ScreenOpener.transitionTo(PonderUI.of(new ItemStack(expected))));
        context.waitFor(client -> client.gui.screen() instanceof PonderUI);
        try {
            // Both intros reveal the target by tick 40 and show the first caption by tick 46.
            context.waitFor(client -> client.gui.screen() instanceof PonderUI ui
                    && ui.getActiveScene().getCurrentTime() >= 65);
            var screenshot = context.takeScreenshot(name);
            context.runOnClient(client -> {
                var scene = ((PonderUI) client.gui.screen()).getActiveScene();
                var state = scene.getLevel().getBlockState(pos);
                if (!state.is(expected)) {
                    throw new AssertionError(scene.getId() + " expected " + expected + ", got " + state + " in " + screenshot);
                }
            });
        } finally {
            context.runOnClient(client -> client.gui.setScreen(null));
        }
    }
}
