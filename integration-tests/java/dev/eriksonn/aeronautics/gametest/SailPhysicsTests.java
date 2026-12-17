package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;

import java.util.List;

public final class SailPhysicsTests {
    @GameTest
    public void disconnectedSailsAccumulateForcesSeparately(GameTestHelper helper) {
        var sail = AllBlocks.SAIL.white().defaultBlockState();
        var providers = java.util.stream.IntStream.range(0, 1024)
                .mapToObj(i -> new BlockSubLevelLiftProvider.LiftProviderContext(
                        new BlockPos(i / 2 * 3, 0, i % 2), sail, Vec3.ZERO)).toList();
        var groups = BlockSubLevelLiftProvider.groupLiftProviders(providers);
        var index = BlockSubLevelLiftProvider.indexGroups(groups);
        if (groups.size() != 512 || index.size() != providers.size()) throw helper.assertionException("Lost sails");
        for (var provider : providers) {
            var group = index.get(provider.pos());
            if (group == null || group.positions().size() != 2 || !group.positions().contains(provider.pos())) {
                throw helper.assertionException("Wrong lift group at " + provider.pos());
            }
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 100)
    public void createSailLiftReversesWithFacing(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 4, fixture -> createSailLiftReversesWithFacing(helper, fixture));
    }

    private static void createSailLiftReversesWithFacing(GameTestHelper helper, PhysicsTestChunk fixture) {
        final BlockPos origin = new BlockPos(72, 90, 19);
        final BlockState sail = AllBlocks.SAIL.white().defaultBlockState();
        // Wool shares the sails' mass class. Create's own sail frame is also a SailBlock.
        final ServerSubLevel control = launch(helper, fixture, origin, Blocks.WOOL.white().defaultBlockState());
        final ServerSubLevel upright = launch(helper, fixture, origin.above(3), sail.setValue(BlockStateProperties.FACING, Direction.UP));
        final ServerSubLevel inverted = launch(helper, fixture, origin.below(3), sail.setValue(BlockStateProperties.FACING, Direction.DOWN));
        helper.runAfterDelay(6, () -> {
            final double fall = heightChange(control, origin);
            final double up = heightChange(upright, origin.above(3));
            final double down = heightChange(inverted, origin.below(3));
            if (!Double.isFinite(fall) || !Double.isFinite(up) || !Double.isFinite(down)
                    || !(fall < 0 && up > fall + 0.1 && down < fall - 0.1)) {
                throw helper.assertionException("Expected opposite sail lift: upright=" + up
                        + ", wool=" + fall + ", inverted=" + down);
            }
            for (final ServerSubLevel wing : List.of(upright, inverted)) {
                final double center = wing.getMassTracker().getCenterOfMass().y() - wing.getPlot().getCenterBlock().getY();
                if (!Double.isFinite(center) || Math.abs(center - 0.5) > 1e-6) {
                    throw helper.assertionException("Sail mass follows the offset collision shape: y=" + center);
                }
            }
            helper.succeed();
        });
    }

    private static ServerSubLevel launch(GameTestHelper helper, PhysicsTestChunk fixture,
                                         BlockPos center, BlockState state) {
        final var level = helper.getLevel();
        fixture.clearOnCleanup(center.west(), center.east());
        final var span = List.of(center.west(), center, center.east());
        for (final BlockPos pos : span) {
            level.setBlockAndUpdate(pos, state);
        }
        final ServerSubLevel body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, center, span,
                new BoundingBox3i(center.west(), center.east())));
        RigidBodyHandle.of(body).addLinearAndAngularVelocity(new Vector3d(0, 0, 20), new Vector3d());
        return body;
    }

    private static double heightChange(final ServerSubLevel body, final BlockPos origin) {
        return body.logicalPose().position().y() - (origin.getY() + 0.5);
    }
}
