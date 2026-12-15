package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

public final class GameplayParityTests {
    @GameTest
    public void thunderRollSkipsPlotChunks(GameTestHelper helper) {
        var level = helper.getLevel();
        var plots = SubLevelContainer.getContainer(level);
        var origin = plots.getOrigin();
        var plot = new ChunkPos(origin.x << plots.getLogPlotSize(), origin.y << plots.getLogPlotSize());
        var storage = new LevelChunk(level, plot);
        var terrain = (LevelChunk) level.getChunk(helper.absolutePos(net.minecraft.core.BlockPos.ZERO));
        float rain = level.getRainLevel(1);
        level.setRainLevel(1);
        float thunder = level.getThunderLevel(1);
        var random = level.getRandom();
        long resume = random.nextLong();
        try {
            level.setThunderLevel(1);
            // Detect the 1/100000 lightning roll directly rather than waiting for a strike.
            random.setSeed(42);
            int first = random.nextInt();
            random.setSeed(42);
            level.tickThunder(storage);
            if (random.nextInt() != first) throw helper.assertionException("Plot rolled for lightning");
            random.setSeed(42);
            level.tickThunder(terrain);
            if (random.nextInt() == first) throw helper.assertionException("Terrain skipped lightning");
        } finally {
            random.setSeed(resume);
            level.setThunderLevel(thunder);
            level.setRainLevel(rain);
        }
        helper.succeed();
    }
}
