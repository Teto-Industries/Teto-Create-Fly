package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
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

    @GameTest
    public void submergedCabinFloodsOnBreach(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final var floor = helper.absolutePos(new BlockPos(2, 1, 2));
        var shell = new java.util.ArrayList<BlockPos>();
        for (var pos : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 3, 1))) {
            if (!pos.equals(floor.above()) && !pos.equals(floor.above(2))) {
                shell.add(pos.immutable());
                level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
            }
        }
        var body = SubLevelAssemblyHelper.assembleBlocks(level, floor, shell,
                new BoundingBox3i(floor.offset(-1, 0, -1), floor.offset(1, 3, 1)));
        try {
            var plot = body.getPlot().getCenterBlock();
            body.updateBoundingBox();
            for (var pos : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 3, 1))) {
                level.setBlock(pos.immutable(), Blocks.WATER.defaultBlockState(), 2);
            }
            final var passenger = new ArmorStand(level, floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
            final var hatch = plot.above().east();
            for (boolean open : new boolean[]{false, true, false}) {
                level.setBlockAndUpdate(hatch, (open ? Blocks.AIR : Blocks.STONE).defaultBlockState());
                // Vanilla remembers the previous eye sample for isUnderWater().
                passenger.baseTick();
                passenger.baseTick();
                if (passenger.isInWater() != open || passenger.isUnderWater() != open) {
                    throw helper.assertionException("Cabin hatch open=" + open + ", wet=" + passenger.isInWater()
                            + ", submerged=" + passenger.isUnderWater());
                }
            }
        } finally {
            body.markRemoved();
        }
        helper.succeed();
    }
}
