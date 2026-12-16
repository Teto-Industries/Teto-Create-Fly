package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.catnip.math.BlockFace;
import com.zurrtum.create.content.fluids.OpenEndedPipe;
import com.zurrtum.create.infrastructure.fluids.BucketFluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;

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
}
