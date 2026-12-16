package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.drill.DrillBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.kinetics.saw.SawBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;

public final class DrillPhysicsTests {
    @GameTest(maxTicks = 180)
    public void mountedCuttersBreakTerrain(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 5, release -> mountedCuttersBreakTerrain(helper, release));
    }

    private static void mountedCuttersBreakTerrain(GameTestHelper helper, Runnable release) {
        final var level = helper.getLevel();
        final var motor = new BlockPos(86, 70, 24);
        final var drill = motor.east();
        final var saw = drill.south();
        final var drive = AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        level.setBlockAndUpdate(motor, drive);
        level.setBlockAndUpdate(motor.south(), drive);
        level.setBlockAndUpdate(drill, AllBlocks.MECHANICAL_DRILL.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        level.setBlockAndUpdate(saw, AllBlocks.MECHANICAL_SAW.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        final var body = SubLevelAssemblyHelper.assembleBlocks(level, motor, List.of(motor, motor.south(), drill, saw),
                new BoundingBox3i(motor, saw));
        final var staff = PhysicsStaffServerHandler.get(level);
        staff.toggleLock(body.getUniqueId());
        final var plotMotor = body.getPlot().getCenterBlock();
        ((CreativeMotorBlockEntity) level.getBlockEntity(plotMotor)).generatedSpeed.setValue(256);
        ((CreativeMotorBlockEntity) level.getBlockEntity(plotMotor.south())).generatedSpeed.setValue(256);

        // Only add the wall after assembly: neither cutter can start mining in the world before relocation.
        level.setBlockAndUpdate(drill.east(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(drill.east(2), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(saw.east(), Blocks.OAK_LOG.defaultBlockState());
        helper.runAfterDelay(80, () -> {
            try {
                final var drillEntity = (DrillBlockEntity) level.getBlockEntity(plotMotor.east());
                final var sawEntity = (SawBlockEntity) level.getBlockEntity(plotMotor.east().south());
                if (body.isRemoved() || drillEntity == null || sawEntity == null
                        || Math.abs(drillEntity.getSpeed()) != 256 || Math.abs(sawEntity.getSpeed()) != 256) {
                    throw helper.assertionException("The assembled drill and saw must still be driven at 256 RPM");
                }
                if (!level.isEmptyBlock(drill.east()) || !level.isEmptyBlock(saw.east())
                        || !level.getBlockState(drill.east(2)).is(Blocks.STONE)) {
                    throw helper.assertionException("Expected only the contacted wall layer to break: drill="
                            + level.getBlockState(drill.east()) + ", saw=" + level.getBlockState(saw.east())
                            + ", backstop=" + level.getBlockState(drill.east(2)));
                }
                helper.succeed();
            } finally {
                staff.toggleLock(body.getUniqueId());
                body.markRemoved();
                release.run();
            }
        });
    }
}
