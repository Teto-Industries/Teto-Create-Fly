package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.content.contraptions.AssemblyException;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.render.SubLevelDynamicLights;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class ServerPerfSyncTests {
    @GameTest
    public void stationaryPlotLightFollowsEdits(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final var source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, Blocks.STONE.defaultBlockState());
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected a moving block");
        }
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        final var plot = source.offset(assembly.offset());
        // Warm the empty cache first; neither edit needs to change the bounds.
        helper.runAfterDelay(3, () -> level.setBlockAndUpdate(plot, Blocks.GLOWSTONE.defaultBlockState()));
        helper.runAfterDelay(6, () -> {
            final var world = BlockPos.containing(body.logicalPose().transformPosition(Vec3.atCenterOf(plot)));
            if (SubLevelDynamicLights.getOwnLightMask(level.getLightEngine(), body).upperBound(world.asLong()) != 15) {
                body.markRemoved();
                throw helper.assertionException("Stationary plot missed the new light");
            }
            level.setBlockAndUpdate(plot, Blocks.STONE.defaultBlockState());
            helper.runAfterDelay(3, () -> {
                try {
                    if (SubLevelDynamicLights.getOwnLightMask(level.getLightEngine(), body).upperBound(world.asLong()) != 0) {
                        throw helper.assertionException("Stationary plot kept the old light");
                    }
                    helper.succeed();
                } finally {
                    body.markRemoved();
                }
            });
        });
    }

    @GameTest
    public void roundedRotationCrossesVoxelBoundary(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final var source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, Blocks.GLOWSTONE.defaultBlockState());
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected a moving lamp");
        }
        try {
            final var plot = source.offset(assembly.offset());
            final var pose = body.logicalPose();
            pose.rotationPoint().set(plot.getX() - 3.5, plot.getY() + 0.5, plot.getZ() + 0.5);
            pose.position().set(source.getX() - 3.5, source.getY() + 0.5, source.getZ() + 0.001);
            pose.orientation().identity();
            SubLevelDynamicLights.tick(level);
            if (SubLevelDynamicLights.getOwnLightMask(level.getLightEngine(), body).upperBound(source.asLong()) != 15) {
                throw helper.assertionException("Missing initial lamp");
            }
            // cos(0.0002) rounds to 1 in a float packet. The raw dot with identity is still 1.
            pose.orientation().set(0, 0.0002f, 0, 1);
            SubLevelDynamicLights.tick(level);
            SubLevelDynamicLights.tick(level);
            if (SubLevelDynamicLights.getOwnLightMask(level.getLightEngine(), body).upperBound(source.north().asLong()) != 15) {
                throw helper.assertionException("Float rotation left the lamp in the previous voxel");
            }
            helper.succeed();
        } finally {
            body.markRemoved();
        }
    }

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
                var pending = pendingBroadcasts(level.getChunkSource());
                if (!pending.contains(holder)) throw helper.assertionException("Holder never entered broadcast queue");
                SubLevelContainer.getContainer(level).removeSubLevel(body, SubLevelRemovalReason.REMOVED);
                if (pending.contains(holder)) throw helper.assertionException("Removed plot still queued for broadcast");
                helper.succeed();
            } finally {
                body.markRemoved();
            }
        });
    }

    private static java.util.Set<?> pendingBroadcasts(ServerChunkCache cache) {
        try {
            var field = ServerChunkCache.class.getDeclaredField("chunkHoldersToBroadcast");
            field.setAccessible(true);
            return (java.util.Set<?>) field.get(cache);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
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
