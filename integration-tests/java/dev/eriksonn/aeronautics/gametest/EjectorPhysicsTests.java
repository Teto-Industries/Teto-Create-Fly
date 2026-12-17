package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.logistics.depot.EjectorBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;

import java.util.List;

public final class EjectorPhysicsTests {
    @GameTest(maxTicks = 120)
    public void movingEjectorLaunchesRotatedBodyAndRecoils(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 327, fixture -> {
            var level = helper.getLevel();
            var pad = new BlockPos(5238, 120, 24);
            var motor = pad.north();
            var cargo = pad.above();
            fixture.clearOnCleanup(motor, cargo);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            level.setBlockAndUpdate(pad, AllBlocks.WEIGHTED_EJECTOR.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
            var source = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, pad,
                    List.of(pad, motor), new BoundingBox3i(motor, pad)));
            var plot = source.getPlot().getCenterBlock();
            ((CreativeMotorBlockEntity) level.getBlockEntity(plot.north())).generatedSpeed.setValue(256);
            var ejector = (EjectorBlockEntity) level.getBlockEntity(plot);
            ejector.setTarget(2, 1);

            // Both bodies fall freely. Leave clearance above the 13/16 lid but inside its scan ray.
            level.setBlockAndUpdate(cargo, Blocks.STONE.defaultBlockState());
            var target = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, cargo,
                    List.of(cargo), new BoundingBox3i(cargo, cargo)));
            var physics = SubLevelPhysicsSystem.get(level);
            var pose = target.logicalPose();
            pose.position().add(0, -0.08, 0);
            pose.orientation().rotateY(Math.PI / 2);
            physics.getPipeline().teleport(target, pose.position(), pose.orientation());
            target.updateLastPose();
            target.updateBoundingBox();

            helper.runAfterDelay(5, () -> {
                if (Math.abs(physics.getPhysicsHandle(target).getLinearVelocity(new Vector3d()).x) > 0.001) {
                    throw helper.assertionException("Ejector launched before four consecutive scans");
                }
            });
            helper.runAfterDelay(14, () -> {
                var launch = physics.getPhysicsHandle(target).getLinearVelocity(new Vector3d());
                var recoil = physics.getPhysicsHandle(source).getLinearVelocity(new Vector3d());
                double forward = launch.x * target.getMassTracker().getMass();
                double backward = recoil.x * source.getMassTracker().getMass();
                if (!(Math.abs(forward - 3) < 0.3 && Math.abs(backward + 3) < 0.3 && launch.y > recoil.y)) {
                    throw helper.assertionException("Expected opposite east/west impulses and upward separation: launch="
                            + launch + ", recoil=" + recoil + ", x momenta=" + forward + ", " + backward
                            + ", state=" + ejector.getState() + ", speed=" + ejector.getSpeed());
                }
                helper.succeed();
            });
        });
    }
}
