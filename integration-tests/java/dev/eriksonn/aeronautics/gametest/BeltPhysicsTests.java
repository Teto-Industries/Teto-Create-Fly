package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.kinetics.belt.BeltSlope;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;

public final class BeltPhysicsTests {
    @GameTest(maxTicks = 240)
    public void treadsStartAndReverse(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 1, release -> treadsStartAndReverse(helper, release));
    }

    private static void treadsStartAndReverse(GameTestHelper helper, Runnable release) {
        var level = helper.getLevel();
        var floor = new BlockPos(20, 70, 20);
        for (var pos : BlockPos.betweenClosed(floor.offset(-4, 0, -2), floor.offset(9, 0, 7))) {
            level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
        }
        var motor = floor.offset(2, 1, 0);
        placeMotor(level, motor, Direction.SOUTH);
        var parts = new ArrayList<BlockPos>();
        parts.add(motor);
        for (int i = 1; i <= 3; i++) parts.addAll(belt(level, motor.south(i), Direction.EAST, 3));
        var body = SubLevelAssemblyHelper.assembleBlocks(level, motor, parts,
                new BoundingBox3i(motor, motor.offset(2, 0, 3)));
        var drive = body.getPlot().getCenterBlock();
        var source = (CreativeMotorBlockEntity) level.getBlockEntity(drive);
        var tread = (BeltBlockEntity) level.getBlockEntity(drive.south(2).east());
        var pose = body.logicalPose();
        helper.runAfterDelay(20, () -> {
            double rest = pose.position().x();
            helper.runAfterDelay(60, () -> {
                if (tread.getSpeed() != 0 || Math.abs(pose.position().x() - rest) > 0.05) {
                    throw helper.assertionException("Stopped treads drifted or still powered: " + tread.getSpeed() + ", rest=" + rest + ", pose=" + pose);
                }
                source.generatedSpeed.setValue(48);
                helper.runAfterDelay(30, () -> {
                    double turn = pose.position().x();
                    checkTravel(helper, tread, 48, rest - turn);
                    source.generatedSpeed.setValue(-48);
                    helper.runAfterDelay(42, () -> {
                        try {
                            checkTravel(helper, tread, -48, pose.position().x() - turn);
                            helper.succeed();
                        } finally {
                            body.markRemoved();
                            release.run();
                        }
                    });
                });
            });
        });
    }

    @GameTest(maxTicks = 200)
    public void conveyorStartsUnderRestingCargo(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 2, release -> conveyorStartsUnderRestingCargo(helper, release));
    }

    private static void conveyorStartsUnderRestingCargo(GameTestHelper helper, Runnable release) {
        var level = helper.getLevel();
        var start = new BlockPos(38, 70, 20);
        placeMotor(level, start.west(), Direction.EAST);
        belt(level, start, Direction.SOUTH, 5);
        var cargo = start.above().south();
        level.setBlockAndUpdate(cargo, Blocks.STONE.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, cargo, List.of(cargo), new BoundingBox3i(cargo, cargo));
        helper.runAfterDelay(80, () -> {
            double rest = body.logicalPose().position().z();
            ((CreativeMotorBlockEntity) level.getBlockEntity(start.west())).generatedSpeed.setValue(48);
            helper.runAfterDelay(22, () -> {
                try {
                    checkTravel(helper, (BeltBlockEntity) level.getBlockEntity(start.south()), 48,
                            body.logicalPose().position().z() - rest);
                    helper.succeed();
                } finally {
                    body.markRemoved();
                    release.run();
                }
            });
        });
    }

    private static void checkTravel(GameTestHelper helper, BeltBlockEntity belt, int rpm, double travel) {
        if (belt.getSpeed() != rpm || !(travel > 1.5)) {
            throw helper.assertionException("Expected >1.5 blocks at " + rpm + " RPM, got " + travel + " at " + belt.getSpeed());
        }
    }

    private static void placeMotor(ServerLevel level, BlockPos pos, Direction facing) {
        level.setBlockAndUpdate(pos, AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, facing));
        ((CreativeMotorBlockEntity) level.getBlockEntity(pos)).generatedSpeed.setValue(0);
    }

    private static List<BlockPos> belt(ServerLevel level, BlockPos start, Direction facing, int length) {
        var belt = AllBlocks.BELT.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                .setValue(BeltBlock.SLOPE, BeltSlope.HORIZONTAL);
        var parts = new ArrayList<BlockPos>();
        for (int i = 0; i < length; i++) {
            var part = i == 0 ? BeltPart.START : i == length - 1 ? BeltPart.END : BeltPart.MIDDLE;
            var pos = start.relative(facing, i);
            level.setBlockAndUpdate(pos, belt.setValue(BeltBlock.PART, part));
            parts.add(pos);
        }
        BeltBlock.initBelt(level, start);
        return parts;
    }
}
