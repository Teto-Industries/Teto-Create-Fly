package com.zurrtum.create.foundation.fluid;

import com.zurrtum.create.AllTransfer;
import com.zurrtum.create.foundation.InventoryVersion;
import com.zurrtum.create.infrastructure.fluids.FluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidInventoryProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

public class FluidInventoryCache implements Supplier<@Nullable FluidInventory> {
    public final ServerLevel world;
    public final Direction direction;
    public final BlockPos pos;
    private InventoryVersion version;
    public boolean cached;
    public @Nullable FluidInventory inventory;
    public @Nullable Supplier<@Nullable FluidInventory> getter = this::refresh;

    public FluidInventoryCache(ServerLevel world, BlockPos pos, Direction direction) {
        this.world = world;
        this.direction = direction;
        this.pos = pos.immutable();
        version = InventoryVersion.at(this.pos);
    }

    @Override
    @Nullable
    public FluidInventory get() {
        if (!world.isLoaded(pos)) {
            invalidate();
            return null;
        }
        if (!version.isValid()) {
            invalidate();
            version = InventoryVersion.at(pos);
        }
        if (cached) {
            return inventory;
        }
        return inventory = getter.get();
    }

    public void invalidate() {
        cached = false;
        inventory = null;
        getter = this::refresh;
    }

    @Nullable
    private FluidInventory refresh() {
        cached = true;
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof FluidInventoryProvider<?> provider) {
            return provider.getFluidInventory(state, world, pos, null, direction);
        }
        getter = AllTransfer.getCacheFluidInventory(world, pos, direction);
        if (getter == null) {
            return null;
        }
        cached = false;
        return getter.get();
    }
}

