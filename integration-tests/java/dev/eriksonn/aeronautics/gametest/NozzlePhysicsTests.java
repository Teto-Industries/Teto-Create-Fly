package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.mixinterface.compatibility.create.NozzleBlockEntityExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.EnumSet;
import java.util.List;

public final class NozzlePhysicsTests {
    @GameTest(maxTicks = 110)
    public void downwardNozzleLiftsAndPushesAnotherBodyDown(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 340, fixture -> {
            var level = helper.getLevel();
            var nozzle = new BlockPos(340 * 16 + 4, 100, 24);
            var fan = nozzle.above();
            var motor = fan.above();
            fixture.clearOnCleanup(nozzle, motor);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.DOWN));
            level.setBlockAndUpdate(fan, AllBlocks.ENCASED_FAN.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.DOWN));
            level.setBlockAndUpdate(nozzle, AllBlocks.NOZZLE.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.DOWN));
            var owner = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, fan, List.of(nozzle, fan, motor),
                    new BoundingBox3i(nozzle, motor)));
            var target = fallingStone(level, fixture, nozzle.below(3));
            var control = fallingStone(level, fixture, nozzle.below(3).east(8));
            var center = owner.getPlot().getCenterBlock();
            var drive = (EncasedFanBlockEntity) level.getBlockEntity(center);
            ((CreativeMotorBlockEntity) level.getBlockEntity(center.above())).generatedSpeed.setValue(256);

            helper.runAfterDelay(10, () -> {
                var outlet = (NozzleBlockEntityExtension) level.getBlockEntity(center.below());
                if (outlet == null || !outlet.sable$getValidDirections().equals(EnumSet.complementOf(EnumSet.of(Direction.UP)))
                        || drive.getSpeed() != -256 || ((BlockEntityPropeller) drive).isActive()) {
                    throw helper.assertionException("Expected a powered nozzle with only its fan side blocked");
                }
                // Subtract free fall: the owner and the struck body must separate without contact.
                double freeFall = control.latestLinearVelocity.y;
                double lift = owner.latestLinearVelocity.y - freeFall;
                double reaction = target.latestLinearVelocity.y - freeFall;
                if (owner.isRemoved() || target.isRemoved() || control.isRemoved()
                        || !(freeFall < 0 && lift > 0.05 && reaction < -0.05)) {
                    throw helper.assertionException("Nozzle velocities: free fall=" + freeFall
                            + ", lift delta=" + lift + ", target delta=" + reaction);
                }
                helper.succeed();
            });
        });
    }

    private static ServerSubLevel fallingStone(ServerLevel level, PhysicsTestChunk fixture, BlockPos pos) {
        fixture.clearOnCleanup(pos, pos);
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        return fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), new BoundingBox3i(pos, pos)));
    }
}
