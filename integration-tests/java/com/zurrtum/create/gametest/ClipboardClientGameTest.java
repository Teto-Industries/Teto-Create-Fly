package com.zurrtum.create.gametest;

import com.zurrtum.create.client.content.equipment.clipboard.ClipboardScreen;
import com.zurrtum.create.client.content.logistics.AddressEditBox;
import com.zurrtum.create.client.content.logistics.stockTicker.StockKeeperRequestScreen.SearchSyncMode;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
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
                var address = new AddressEditBox(screen, client.font, 0, 0, 120, 12, false);
                address.setFocused(true);
                if (!address.preeditUpdated(composition) || !address.preeditUpdated(null) || !address.getValue().isEmpty()) {
                    throw new AssertionError("Address editor committed cancelled composition");
                }
                address.setFocused(false);
                var graphics = new GuiGraphicsExtractor(client, new GuiRenderState(), 0, 0) {
                    @Override
                    public void setPreeditOverlay(Renderable overlay) {
                        throw new AssertionError("Unfocused address editor replaced another widget's overlay");
                    }
                };
                address.extractWidgetRenderState(graphics, -1, -1, 0);
                if (address.preeditUpdated(composition) || address.preeditUpdated(null)) {
                    throw new AssertionError("Unfocused address editor consumed composition");
                }
                checkStockSearchModes();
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

    private static void checkStockSearchModes() {
        var mode = SearchSyncMode.SYNC_BOTH;
        for (int i = 0; i < 4; i++) {
            boolean fromViewer = mode.isBothOr(SearchSyncMode.SYNC_FROM_JEI);
            boolean fromKeeper = mode.isBothOr(SearchSyncMode.SYNC_FROM_STOCK_KEEPER);
            if (fromViewer != (i == 0 || i == 1) || fromKeeper != (i == 0 || i == 2)) {
                throw new AssertionError("Wrong search directions at step " + i + ": " + mode);
            }
            mode = mode.next();
        }
        if (mode != SearchSyncMode.SYNC_BOTH) {
            throw new AssertionError("Search mode did not wrap");
        }
    }
}
