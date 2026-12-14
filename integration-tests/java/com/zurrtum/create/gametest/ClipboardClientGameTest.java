package com.zurrtum.create.gametest;

import com.zurrtum.create.client.content.equipment.clipboard.ClipboardScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.component.DataComponentMap;

public final class ClipboardClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            context.runOnClient(client -> {
                var distant = client.player.blockPosition().east(32);
                var screen = new ClipboardScreen(0, DataComponentMap.EMPTY, distant);
                client.gui.setScreen(screen);
                screen.tick();
                if (client.gui.screen() == screen) {
                    throw new AssertionError("Out-of-range clipboard stayed open after removal");
                }
                if (screen.content == null) {
                    throw new AssertionError("Sending an empty clipboard erased the editor state");
                }
            });
        }
    }
}
