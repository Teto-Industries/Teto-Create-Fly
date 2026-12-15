package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.content.contraptions.AssemblyException;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class ServerPerfSyncTests {
    @GameTest
    public void directPlotWriteQueuesVanillaBroadcast(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final var source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, Blocks.STONE.defaultBlockState());
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected a moving block");
        }
        final var plot = source.offset(assembly.offset());
        final var holder = SubLevelContainer.getContainer(level).getChunkHolder(ChunkPos.containing(plot));
        helper.runAfterDelay(3, () -> {
            try {
                if (holder.hasChangesToBroadcast()) throw helper.assertionException("Assembly didn't drain");
                holder.getChunk().setBlockState(plot.above(), Blocks.GLOWSTONE.defaultBlockState(), 0);
                if (!holder.hasChangesToBroadcast()) throw helper.assertionException("Direct plot edit not queued");
                helper.succeed();
            } finally {
                body.markRemoved();
            }
        });
    }

    @GameTest
    public void submergedPlankRises(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        // Random GameTest origins can be beyond single-precision half-block resolution.
        final var source = new BlockPos(8, 160, 8);
        final boolean forced = level.setChunkForced(0, 0, true);
        level.setBlockAndUpdate(source, Blocks.OAK_PLANKS.defaultBlockState());
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected a moving plank");
        }
        final var center = Vec3.atCenterOf(source.offset(assembly.offset()));
        // Contain the water and leave the disposable server world dry after the test.
        final var min = source.offset(-2, -3, -2);
        final var max = source.offset(2, 2, 2);
        for (var pos : BlockPos.betweenClosed(min, max)) {
            boolean wall = pos.getY() == min.getY() || Math.abs(pos.getX() - source.getX()) == 2
                    || Math.abs(pos.getZ() - source.getZ()) == 2;
            level.setBlockAndUpdate(pos.immutable(), (wall ? Blocks.GLASS : Blocks.WATER).defaultBlockState());
        }
        helper.runAfterDelay(12, () -> {
            try {
                double rise = body.logicalPose().transformPosition(center).y - source.getY() - 0.5;
                if (body.isRemoved() || !(rise > 0.1 && rise < 4)) {
                    throw helper.assertionException("Expected buoyant rise without launch, got " + rise);
                }
                helper.succeed();
            } finally {
                body.markRemoved();
                for (var pos : BlockPos.betweenClosed(min, max)) {
                    level.setBlockAndUpdate(pos.immutable(), Blocks.AIR.defaultBlockState());
                }
                if (forced) level.setChunkForced(0, 0, false);
            }
        });
    }
}
