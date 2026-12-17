package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.function.Consumer;

/** GameTestServer can put the grid millions of blocks away, beyond sub-block precision in Rapier. */
final class PhysicsTestChunk implements GameTestListener {
    private final ServerLevel level;
    private Runnable cleanup = () -> {};

    private PhysicsTestChunk(ServerLevel level) {
        this.level = level;
    }

    static PhysicsTestChunk listen(GameTestHelper helper) {
        var fixture = new PhysicsTestChunk(helper.getLevel());
        // GameTestHelper has no completion hook. Listen on the actual attempt so timeouts
        // and failures in any scheduled callback release resources outside the test grid.
        try {
            var field = GameTestHelper.class.getDeclaredField("testInfo");
            field.setAccessible(true);
            ((GameTestInfo) field.get(helper)).addListener(fixture);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot register physics fixture cleanup", e);
        }
        return fixture;
    }

    static void run(GameTestHelper helper, int x, Consumer<PhysicsTestChunk> test) {
        // Physics scenes also need terrain colliders to settle after entity ticking starts.
        whenEntitiesReady(helper, x, fixture -> helper.runAfterDelay(10, () -> test.accept(fixture)));
    }

    static void whenEntitiesReady(GameTestHelper helper, int x, Consumer<PhysicsTestChunk> test) {
        var fixture = listen(helper);
        var level = helper.getLevel();
        var chunk = new ChunkPos(x, 1);
        var chunks = level.getChunkSource();
        // A temporary ticket survives GameTest grid resets and expires after 300 ticks.
        chunks.addTicketWithRadius(TicketType.PORTAL, chunk, 2);
        fixture.onCleanup(() -> chunks.removeTicketWithRadius(TicketType.PORTAL, chunk, 2));
        // Entity ticking requires the full two-chunk border, not just the center column.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) level.getChunk(x + dx, 1 + dz);
        }
        whenTicking(helper, chunk, () -> test.accept(fixture));
    }

    private static void whenTicking(GameTestHelper helper, ChunkPos chunk, Runnable start) {
        if (helper.getLevel().areEntitiesActuallyLoadedAndTicking(chunk)) start.run();
        else helper.runAfterDelay(1, () -> whenTicking(helper, chunk, start));
    }

    ServerSubLevel track(ServerSubLevel body) {
        onCleanup(() -> {
            if (!body.isRemoved()) body.markRemoved();
        });
        return body;
    }

    void clearOnCleanup(BlockPos from, BlockPos to) {
        onCleanup(() -> {
            for (var pos : BlockPos.betweenClosed(from, to)) level.removeBlock(pos.immutable(), true);
        });
    }

    void onCleanup(Runnable action) {
        var previous = cleanup;
        cleanup = () -> {
            try {
                action.run();
            } finally {
                previous.run();
            }
        };
    }

    private void finish() {
        var actions = cleanup;
        cleanup = () -> {};
        actions.run();
    }

    @Override
    public void testPassed(GameTestInfo info, GameTestRunner runner) {
        finish();
    }

    @Override
    public void testFailed(GameTestInfo info, GameTestRunner runner) {
        finish();
    }

    @Override
    public void testStructureLoaded(GameTestInfo info) {}

    @Override
    public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo info, GameTestRunner runner) {}
}
