package dev.eriksonn.aeronautics.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.function.Consumer;

/** GameTestServer can put the grid millions of blocks away, beyond sub-block precision in Rapier. */
final class PhysicsTestChunk {
    static void run(GameTestHelper helper, int x, Consumer<Runnable> test) {
        var level = helper.getLevel();
        var chunk = new ChunkPos(x, 1);
        var chunks = level.getChunkSource();
        // A temporary ticket survives GameTest grid resets and expires after 300 ticks.
        chunks.addTicketWithRadius(TicketType.PORTAL, chunk, 2);
        // Entity ticking requires the full two-chunk border, not just the center column.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) level.getChunk(x + dx, 1 + dz);
        }
        whenTicking(helper, chunk, () -> test.accept(() -> chunks.removeTicketWithRadius(TicketType.PORTAL, chunk, 2)));
    }

    private static void whenTicking(GameTestHelper helper, ChunkPos chunk, Runnable start) {
        // A forced chunk may still lack block-entity ticks and terrain colliders.
        if (helper.getLevel().areEntitiesActuallyLoadedAndTicking(chunk)) helper.runAfterDelay(10, start);
        else helper.runAfterDelay(1, () -> whenTicking(helper, chunk, start));
    }
}
