package com.zurrtum.create.content.fluids;

import com.zurrtum.create.catnip.data.Pair;
import com.zurrtum.create.catnip.math.BlockFace;
import com.zurrtum.create.foundation.fluid.FluidTank;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.material.Fluids;

public final class DetachedPipeTest {
    public static void checkShortDraw(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var source = new FluidTank(1000) {
            @Override
            public int count(FluidStack fluid, int limit, Direction side) {
                return limit; // Simulate an intake becoming unavailable after preview.
            }
        };
        source.setStack(0, new FluidStack(Fluids.WATER, 37));
        var output = new FluidTank(1000);
        var face = new BlockFace(pos, Direction.SOUTH);
        var endpoint = new FlowSource.FluidHandler(face);
        endpoint.fluidHandlerCache = () -> output;
        var network = new FluidNetwork(helper.getLevel(), face.getOpposite(), () -> source);
        network.transferSpeed = 81;
        network.fluid = new FluidStack(Fluids.WATER, 1);
        network.targets.add(Pair.of(face, endpoint));
        network.distribute(source);
        network.distribute(source);
        if (!source.isEmpty() || output.getFluid().getAmount() != 37) {
            throw helper.assertionException("Short and empty withdrawals delivered " + output.getFluid());
        }
    }

    public static void check(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var source = new FluidTank(1000);
        var output = new FluidTank(1000);
        var water = new FluidStack(Fluids.WATER, 1000);
        source.setStack(0, water);
        var network = new FluidNetwork(level, new BlockFace(pos, Direction.NORTH), () -> source);
        network.pauseBeforePropagation = 0;
        network.transferSpeed = 81;
        network.fluid = water.copyWithAmount(1);
        // The output storage survives, but its connecting pipe is gone.
        var face = new BlockFace(pos, Direction.SOUTH);
        var stale = new FlowSource.FluidHandler(face);
        stale.fluidHandlerCache = () -> output;
        network.targets.add(Pair.of(face, stale));
        network.tick();
        if (!output.isEmpty() || source.getStack(0).getAmount() != 1000) {
            throw helper.assertionException("Fluid crossed a missing output pipe");
        }
    }
}
