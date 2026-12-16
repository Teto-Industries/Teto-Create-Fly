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
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

public final class BeltPhysicsTests {
    @GameTest(maxTicks = 240)
    public void treadsStartAndReverse(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 1, fixture -> checkTreads(helper, fixture, new BlockPos(22, 71, 20), Direction.EAST));
    }

    @GameTest(maxTicks = 240)
    public void treadsStartAndReverseAlongZ(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 18, fixture -> checkTreads(helper, fixture, new BlockPos(292, 71, 22), Direction.SOUTH));
    }

    private static void checkTreads(GameTestHelper helper, PhysicsTestChunk fixture, BlockPos motor, Direction run) {
        var level = helper.getLevel();
        var shaft = run == Direction.EAST ? Direction.SOUTH : Direction.EAST;
        var min = motor.below().relative(run, -6).relative(shaft, -2);
        var max = motor.below().relative(run, 7).relative(shaft, 7);
        fixture.clearOnCleanup(min, max.above());
        for (var pos : BlockPos.betweenClosed(min, max)) {
            level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
        }
        placeMotor(level, motor, shaft);
        var parts = new ArrayList<BlockPos>();
        parts.add(motor);
        for (int i = 1; i <= 3; i++) parts.addAll(belt(level, motor.relative(shaft, i), run, 3));
        var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, motor, parts,
                new BoundingBox3i(motor, motor.relative(run, 2).relative(shaft, 3))));
        var drive = body.getPlot().getCenterBlock();
        var source = (CreativeMotorBlockEntity) level.getBlockEntity(drive);
        var tread = (BeltBlockEntity) level.getBlockEntity(drive.relative(shaft, 2).relative(run));
        var pose = body.logicalPose();
        // Positive drive speed moves the treads toward -X or +Z, respectively.
        int sign = run == Direction.EAST ? -1 : 1;
        helper.runAfterDelay(20, () -> {
            var rest = new Vector3d(pose.position());
            helper.runAfterDelay(60, () -> {
                checkRest(helper, tread, rest.distance(pose.position()));
                source.generatedSpeed.setValue(48);
                helper.runAfterDelay(30, () -> {
                    var turn = new Vector3d(pose.position());
                    checkTravel(helper, tread, 48, sign * (run == Direction.EAST ? turn.x - rest.x : turn.z - rest.z));
                    source.generatedSpeed.setValue(-48);
                    helper.runAfterDelay(42, () -> {
                        var end = pose.position();
                        checkTravel(helper, tread, -48, sign * (run == Direction.EAST ? turn.x - end.x() : turn.z - end.z()));
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(maxTicks = 200)
    public void conveyorStartsUnderRestingCargo(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 2, fixture -> conveyorStartsUnderRestingCargo(helper, fixture));
    }

    private static void conveyorStartsUnderRestingCargo(GameTestHelper helper, PhysicsTestChunk fixture) {
        var level = helper.getLevel();
        var start = new BlockPos(38, 70, 20);
        fixture.clearOnCleanup(start.west(), start.south(4).above());
        placeMotor(level, start.west(), Direction.EAST);
        belt(level, start, Direction.SOUTH, 5);
        var cargo = start.above().south();
        level.setBlockAndUpdate(cargo, Blocks.STONE.defaultBlockState());
        var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, cargo, List.of(cargo),
                new BoundingBox3i(cargo, cargo)));
        var belt = (BeltBlockEntity) level.getBlockEntity(start.south());
        var pose = body.logicalPose();
        helper.runAfterDelay(20, () -> {
            var settled = new Vector3d(pose.position());
            helper.runAfterDelay(60, () -> {
                checkRest(helper, belt, settled.distance(pose.position()));
                double rest = pose.position().z();
                ((CreativeMotorBlockEntity) level.getBlockEntity(start.west())).generatedSpeed.setValue(48);
                helper.runAfterDelay(22, () -> {
                    checkTravel(helper, belt, 48, pose.position().z() - rest);
                    helper.succeed();
                });
            });
        });
    }

    private static void checkRest(GameTestHelper helper, BeltBlockEntity belt, double drift) {
        if (belt.getSpeed() != 0 || !Double.isFinite(drift) || drift > 0.05) {
            throw helper.assertionException("Expected stationary body at 0 RPM, got drift=" + drift + " at " + belt.getSpeed());
        }
    }

    private static void checkTravel(GameTestHelper helper, BeltBlockEntity belt, int rpm, double travel) {
        if (belt.getSpeed() != rpm || !Double.isFinite(travel) || travel <= 1.5) {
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
