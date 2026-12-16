package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;

public final class FanPhysicsTests {
    @GameTest(maxTicks = 110)
    public void encasedFanAcceleratesOnlyWithClearFront(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 3, release -> encasedFanAcceleratesOnlyWithClearFront(helper, release));
    }

    private static void encasedFanAcceleratesOnlyWithClearFront(GameTestHelper helper, Runnable release) {
        var level = helper.getLevel();
        var fanPos = new BlockPos(56, 90, 24);
        var motorPos = fanPos.east();
        var cover = fanPos.west();
        level.setBlockAndUpdate(motorPos, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.WEST));
        level.setBlockAndUpdate(fanPos, AllBlocks.ENCASED_FAN.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.WEST));
        level.setBlockAndUpdate(cover, Blocks.STONE.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, fanPos, List.of(cover, fanPos, motorPos),
                new BoundingBox3i(cover, motorPos));
        var center = body.getPlot().getCenterBlock();
        var fan = (EncasedFanBlockEntity) level.getBlockEntity(center);
        ((CreativeMotorBlockEntity) level.getBlockEntity(center.east())).generatedSpeed.setValue(256);

        helper.runAfterDelay(10, () -> {
            double blockedSpeed = body.latestLinearVelocity.x;
            if (fan.getSpeed() != -256 || !(Math.abs(blockedSpeed) < 0.01)) {
                body.markRemoved();
                throw helper.assertionException("Blocked fan: rpm=" + fan.getSpeed() + ", vx=" + blockedSpeed);
            }
            level.setBlockAndUpdate(center.west(), Blocks.AIR.defaultBlockState());
            helper.runAfterDelay(10, () -> {
                try {
                    double speed = body.latestLinearVelocity.x;
                    if (body.isRemoved() || fan.getSpeed() != -256 || !(speed > 0.1)) {
                        throw helper.assertionException("West-facing fan failed to accelerate east: rpm="
                                + fan.getSpeed() + ", vx=" + speed);
                    }
                    var propeller = (BlockEntityPropeller) fan;
                    if (!propeller.isActive() || !(Math.abs(propeller.getAirflow() - 23.04) < 0.0001)
                            || !(Math.abs(propeller.getThrust() - 69.12) < 0.0001)) {
                        throw helper.assertionException("Unexpected airflow=" + propeller.getAirflow()
                                + ", thrust=" + propeller.getThrust());
                    }
                    helper.succeed();
                } finally {
                    body.markRemoved();
                    release.run();
                }
            });
        });
    }
}
