package dev.eriksonn.aeronautics.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/** A mod may append a valid state without calling EntityRenderDispatcher.extractEntity. */
public final class DirectEntityRenderGameTest implements FabricClientGameTest {
    private static boolean requested;
    public static EntityRenderState pending;

    @Override
    public void runTest(ClientGameTestContext context) {
        LevelExtractionEvents.END_EXTRACTION.register(frame -> {
            var client = Minecraft.getInstance();
            if (!requested || client.player == null) return;
            var renderer = client.getEntityRenderDispatcher().getRenderer(client.player);
            pending = renderer.createRenderState(client.player, 1);
            frame.levelState().entityRenderStates.add(pending);
            requested = false;
        });
        try (var world = context.worldBuilder().create()) {
            context.runOnClient(client -> requested = true);
            context.waitFor(client -> !requested && pending == null);
        } finally {
            context.runOnClient(client -> {
                requested = false;
                pending = null;
            });
        }
    }
}
