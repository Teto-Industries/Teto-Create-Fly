package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;

import java.util.List;

public final class SailPhysicsTests {
    @GameTest(maxTicks = 100)
    public void createSailLiftReversesWithFacing(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 4, release -> createSailLiftReversesWithFacing(helper, release));
    }

    private static void createSailLiftReversesWithFacing(GameTestHelper helper, Runnable release) {
        final BlockPos origin = new BlockPos(72, 90, 19);
        final BlockState sail = AllBlocks.SAIL.white().defaultBlockState();
        // Wool shares the sails' mass class. Create's own sail frame is also a SailBlock.
        final ServerSubLevel control = launch(helper, origin, Blocks.WOOL.white().defaultBlockState());
        final ServerSubLevel upright = launch(helper, origin.above(3), sail.setValue(BlockStateProperties.FACING, Direction.UP));
        final ServerSubLevel inverted = launch(helper, origin.below(3), sail.setValue(BlockStateProperties.FACING, Direction.DOWN));
        helper.runAfterDelay(6, () -> {
            try {
                final double fall = heightChange(control, origin);
                final double up = heightChange(upright, origin.above(3));
                final double down = heightChange(inverted, origin.below(3));
                if (!(fall < 0 && up > fall + 0.1 && down < fall - 0.1)) {
                    throw helper.assertionException("Expected opposite sail lift: upright=" + up
                            + ", wool=" + fall + ", inverted=" + down);
                }
                for (final ServerSubLevel wing : List.of(upright, inverted)) {
                    final double center = wing.getMassTracker().getCenterOfMass().y() - wing.getPlot().getCenterBlock().getY();
                    if (Math.abs(center - 0.5) > 1e-6) {
                        throw helper.assertionException("Sail mass follows the offset collision shape: y=" + center);
                    }
                }
            } finally {
                control.markRemoved();
                upright.markRemoved();
                inverted.markRemoved();
                release.run();
            }
            helper.succeed();
        });
    }

    private static ServerSubLevel launch(final GameTestHelper helper, final BlockPos center, final BlockState state) {
        final var level = helper.getLevel();
        final var span = List.of(center.west(), center, center.east());
        for (final BlockPos pos : span) {
            level.setBlockAndUpdate(pos, state);
        }
        final ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(level, center, span,
                new BoundingBox3i(center.west(), center.east()));
        RigidBodyHandle.of(body).addLinearAndAngularVelocity(new Vector3d(0, 0, 20), new Vector3d());
        return body;
    }

    private static double heightChange(final ServerSubLevel body, final BlockPos origin) {
        return body.logicalPose().position().y() - (origin.getY() + 0.5);
    }
}
