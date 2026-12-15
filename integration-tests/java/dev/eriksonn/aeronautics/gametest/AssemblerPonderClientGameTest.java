package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.client.catnip.gui.ScreenOpener;
import com.zurrtum.create.client.ponder.foundation.ui.PonderUI;
import dev.simulated_team.simulated.index.SimBlocks;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;

public final class AssemblerPonderClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            context.runOnClient(client -> ScreenOpener.transitionTo(PonderUI.of(SimBlocks.PHYSICS_ASSEMBLER.asStack())));
            context.waitFor(client -> client.gui.screen() instanceof PonderUI);
            try {
                // The intro merges the structure at tick 40 and shows its first caption at 45.
                context.waitFor(client -> client.gui.screen() instanceof PonderUI ui
                        && ui.getActiveScene().getCurrentTime() >= 65);
                var screenshot = context.takeScreenshot("physics-assembler-ponder");
                context.runOnClient(client -> {
                    var scene = ((PonderUI) client.gui.screen()).getActiveScene();
                    var assembler = scene.getLevel().getBlockState(new BlockPos(3, 2, 1));
                    if (!assembler.is(SimBlocks.PHYSICS_ASSEMBLER.get())) {
                        throw new AssertionError(scene.getId() + " expected assembler, got " + assembler + " in " + screenshot);
                    }
                });
            } finally {
                context.runOnClient(client -> client.gui.setScreen(null));
            }
        }
    }
}
