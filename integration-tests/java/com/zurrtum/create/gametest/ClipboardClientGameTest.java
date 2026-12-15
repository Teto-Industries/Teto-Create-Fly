package com.zurrtum.create.gametest;

import com.zurrtum.create.client.content.equipment.clipboard.ClipboardScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.core.component.DataComponentMap;

import java.util.List;

public final class ClipboardClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            context.runOnClient(client -> {
                var distant = client.player.blockPosition().east(32);
                var screen = new ClipboardScreen(0, DataComponentMap.EMPTY, distant);
                client.gui.setScreen(screen);
                var composition = new PreeditEvent("あ", 1, List.of("あ"), 0);
                if (!screen.preeditUpdated(composition) || !screen.preeditUpdated(null)) {
                    throw new AssertionError("Clipboard rejected IME composition or cancellation");
                }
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
