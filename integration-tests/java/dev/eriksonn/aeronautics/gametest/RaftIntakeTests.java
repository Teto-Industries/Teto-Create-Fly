package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.catnip.math.BlockFace;
import com.zurrtum.create.content.fluids.OpenEndedPipe;
import com.zurrtum.create.content.fluids.hosePulley.HosePulleyBlockEntity;
import com.zurrtum.create.content.fluids.pump.PumpBlockEntity;
import com.zurrtum.create.content.fluids.tank.FluidTankBlockEntity;
import com.zurrtum.create.content.fluids.transfer.FluidDrainingBehaviour;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.infrastructure.fluids.BucketFluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class RaftIntakeTests {
    @GameTest(maxTicks = 80)
    public void pipeLeavesWorldIntakeBehind(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 65, fixture -> {
            var level = helper.getLevel();
            var pipe = new BlockPos(1046, 90, 24);
            var water = pipe.below();
            var dry = water.east(3);
            fixture.clearOnCleanup(water.west(), dry.above());
            level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(dry, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pipe.west(), Blocks.SPRUCE_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(pipe, AllBlocks.FLUID_PIPE.defaultBlockState());
            var raft = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, pipe, List.of(pipe, pipe.west()),
                    new BoundingBox3i(pipe.west(), pipe)));
            var plot = raft.getPlot().getCenterBlock();
            var intake = new OpenEndedPipe(new BlockFace(plot, Direction.DOWN));
            intake.manageSource(level, level.getBlockEntity(plot));
            var handler = intake.provideHandler();
            int bucket = BucketFluidInventory.CAPACITY;
            var request = new FluidStack(Fluids.WATER, bucket);
            if (handler.countAny(81).getAmount() != 81 || handler.count(request, bucket) != bucket
                    || !level.getFluidState(water).isSource() || !handler.getStack(0).isEmpty()) {
                throw helper.assertionException("Preview must see one intact world source");
            }
            int taken = handler.extract(request, bucket);
            if (taken != bucket || level.getFluidState(water).isSource() || handler.count(request, bucket) != 0) {
                throw helper.assertionException("World intake did not consume exactly one bucket: " + taken
                        + ", source=" + level.getFluidState(water) + ", buffer=" + handler.getStack(0));
            }
            raft.logicalPose().position().add(3, 0, 0);
            raft.updateBoundingBox();
            level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            if (!handler.countAny().isEmpty() || handler.count(request, bucket) != 0
                    || handler.extract(request, bucket) != 0 || !level.getFluidState(water).isSource()
                    || !level.getBlockState(dry).is(Blocks.STONE) || !level.isEmptyBlock(plot.below())) {
                throw helper.assertionException("Retained intake touched the old source or spilled on the plot");
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 80)
    public void hosePulleySwitchesFluidWithinOneBlock(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 76, fixture -> {
            var level = helper.getLevel();
            var water = new BlockPos(1222, 92, 24);
            var lava = water.above();
            fixture.clearOnCleanup(water.west(), lava);
            level.setBlockAndUpdate(water.west(), Blocks.SPRUCE_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(water, AllBlocks.HOSE_PULLEY.defaultBlockState());
            var raft = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, water, List.of(water, water.west()),
                    new BoundingBox3i(water.west(), water)));
            var hose = (HosePulleyBlockEntity) level.getBlockEntity(raft.getPlot().getCenterBlock());
            var drainer = hose.getBehaviour(FluidDrainingBehaviour.TYPE);
            // At zero offset the tip projects to the pulley itself. Prime the search without taking water.
            level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(lava, Blocks.LAVA.defaultBlockState());
            hose.handler.getStack(1);
            drainer.tick();
            raft.logicalPose().position().add(0, 1, 0);
            raft.updateBoundingBox();
            // Advance just the drain search, before either liquid can flow.
            for (int i = 0; i < 4 && hose.handler.getStack(0).isEmpty(); i++) {
                hose.handler.getStack(1);
                drainer.tick();
            }
            var bucket = hose.handler.getStack(0);
            if (bucket.getFluid() != Fluids.LAVA || bucket.getAmount() != BucketFluidInventory.CAPACITY
                    || !level.getFluidState(water).isSourceOfType(Fluids.WATER) || !level.isEmptyBlock(lava)) {
                throw helper.assertionException("Hose should leave water and take only lava: " + bucket);
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 280)
    public void hosePulleyLeavesWorldIntakeBehind(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 72, fixture -> {
            var level = helper.getLevel();
            var pulley = new BlockPos(1158, 92, 24);
            var water = pulley.below(2);
            var dry = water.east(4);
            fixture.clearOnCleanup(water.offset(-1, -1, -1), dry.offset(0, 3, 1));
            for (var side : Direction.values()) {
                if (side != Direction.UP) level.setBlockAndUpdate(water.relative(side), Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(dry.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pulley, AllBlocks.HOSE_PULLEY.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
            level.setBlockAndUpdate(pulley.east(), AllBlocks.MECHANICAL_PUMP.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.EAST));
            level.setBlockAndUpdate(pulley.east(2), AllBlocks.FLUID_TANK.defaultBlockState());
            var raft = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, pulley,
                    List.of(pulley, pulley.east(), pulley.east(2)), new BoundingBox3i(pulley, pulley.east(2))));
            var staff = PhysicsStaffServerHandler.get(level);
            staff.toggleLock(raft.getUniqueId());
            fixture.onCleanup(() -> staff.removeLock(raft));
            var plot = raft.getPlot().getCenterBlock();
            var motor = AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
            level.setBlockAndUpdate(plot.west(), motor);
            ((CreativeMotorBlockEntity) level.getBlockEntity(plot.west())).generatedSpeed.setValue(64);
            level.setBlockAndUpdate(plot.east().above(), AllBlocks.COGWHEEL.defaultBlockState()
                    .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
            level.setBlockAndUpdate(plot.above(), motor);
            ((CreativeMotorBlockEntity) level.getBlockEntity(plot.above())).generatedSpeed.setValue(-32);

            helper.runAfterDelay(130, () -> {
                checkHoseBucket(helper, plot);
                if (!level.isEmptyBlock(water)) throw helper.assertionException("Hose left the world source intact");
                staff.removeLock(raft);
                var pose = raft.logicalPose();
                pose.position().add(4, 0, 0);
                SubLevelPhysicsSystem.get(level).getPipeline().teleport(raft, pose.position(), pose.orientation());
                raft.updateLastPose();
                raft.updateBoundingBox();
                staff.toggleLock(raft.getUniqueId());
                // Refill only after moving. Leave both drives running for another full transfer window.
                level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
                helper.runAfterDelay(100, () -> {
                    checkHoseBucket(helper, plot);
                    var tip = BlockPos.containing(raft.logicalPose().transformPosition(Vec3.atCenterOf(plot.below(2))));
                    if (!tip.equals(dry) || !level.getFluidState(water).isSource() || !level.getBlockState(dry).isAir()
                            || !level.getBlockState(dry.below()).is(Blocks.STONE)) {
                        throw helper.assertionException("Expected dry hose at " + dry + " and intact old source; tip=" + tip);
                    }
                    helper.succeed();
                });
            });
        });
    }

    private static void checkHoseBucket(GameTestHelper helper, BlockPos plot) {
        var level = helper.getLevel();
        var hose = (HosePulleyBlockEntity) level.getBlockEntity(plot);
        var pump = (PumpBlockEntity) level.getBlockEntity(plot.east());
        var fluid = ((FluidTankBlockEntity) level.getBlockEntity(plot.east(2))).getTankInventory().getFluid();
        if (hose.getInterpolatedOffset(1) != 2 || pump.getSpeed() != 32 || !hose.handler.getStack(0).isEmpty()
                || fluid.getFluid() != Fluids.WATER || fluid.getAmount() != BucketFluidInventory.CAPACITY) {
            throw helper.assertionException("Expected one bucket at 32 RPM: depth=" + hose.getInterpolatedOffset(1)
                    + ", pump=" + pump.getSpeed() + ", buffer=" + hose.handler.getStack(0) + ", tank=" + fluid);
        }
    }
}
