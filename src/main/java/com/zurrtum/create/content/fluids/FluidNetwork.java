package com.zurrtum.create.content.fluids;

import com.zurrtum.create.api.behaviour.BlockEntityBehaviour;
import com.zurrtum.create.catnip.data.Iterate;
import com.zurrtum.create.catnip.data.Pair;
import com.zurrtum.create.catnip.math.BlockFace;
import com.zurrtum.create.content.contraptions.actors.psi.PortableFluidInterfaceBlockEntity.InterfaceFluidHandler;
import com.zurrtum.create.content.fluids.PipeConnection.Flow;
import com.zurrtum.create.infrastructure.fluids.FluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.Supplier;

public class FluidNetwork {

    private static final int CYCLES_PER_TICK = 16;

    Level world;
    BlockFace start;

    Supplier<@Nullable FluidInventory> sourceSupplier;
    int transferSpeed;

    int pauseBeforePropagation;
    List<BlockFace> queued;
    Set<Pair<BlockFace, PipeConnection>> frontier;
    Set<BlockPos> visited;
    FluidStack fluid;
    FluidStack pending = FluidStack.EMPTY;
    List<Pair<BlockFace, FlowSource>> targets;
    Map<BlockPos, WeakReference<FluidTransportBehaviour>> cache;

    public FluidNetwork(Level world, BlockFace location, Supplier<@Nullable FluidInventory> sourceSupplier) {
        this.world = world;
        start = location;
        this.sourceSupplier = sourceSupplier;
        fluid = FluidStack.EMPTY;
        frontier = new HashSet<>();
        visited = new HashSet<>();
        targets = new ArrayList<>();
        cache = new HashMap<>();
        queued = new ArrayList<>();
        reset();
    }

    public void tick() {
        if (pauseBeforePropagation > 0) {
            pauseBeforePropagation--;
            return;
        }

        for (int cycle = 0; cycle < CYCLES_PER_TICK; cycle++) {
            boolean shouldContinue = false;
            for (Iterator<BlockFace> iterator = queued.iterator(); iterator.hasNext(); ) {
                BlockFace blockFace = iterator.next();
                if (!isPresent(blockFace)) {
                    continue;
                }
                PipeConnection pipeConnection = get(blockFace);
                if (pipeConnection != null) {
                    if (blockFace.equals(start)) {
                        transferSpeed = (int) Math.max(1, pipeConnection.pressure.get(true) / 2.0f) * 81;
                    }
                    frontier.add(Pair.of(blockFace, pipeConnection));
                }
                iterator.remove();
            }

            //			drawDebugOutlines();

            for (Iterator<Pair<BlockFace, PipeConnection>> iterator = frontier.iterator(); iterator.hasNext(); ) {
                Pair<BlockFace, PipeConnection> pair = iterator.next();
                BlockFace blockFace = pair.getFirst();
                PipeConnection pipeConnection = pair.getSecond();

                if (!pipeConnection.hasFlow()) {
                    continue;
                }

                Flow flow = pipeConnection.flow.get();
                if (!fluid.isEmpty() && !FluidStack.areFluidsAndComponentsEqualIgnoreCapacity(flow.fluid, fluid)) {
                    iterator.remove();
                    continue;
                }
                if (!flow.inbound) {
                    if (pipeConnection.comparePressure() >= 0) {
                        iterator.remove();
                    }
                    continue;
                }
                if (!flow.complete) {
                    continue;
                }

                if (fluid.isEmpty()) {
                    fluid = flow.fluid;
                }

                boolean canRemove = true;
                for (Direction side : Iterate.directions) {
                    if (side == blockFace.getFace()) {
                        continue;
                    }
                    BlockFace adjacentLocation = new BlockFace(blockFace.getPos(), side);
                    PipeConnection adjacent = get(adjacentLocation);
                    if (adjacent == null) {
                        continue;
                    }
                    if (!adjacent.hasFlow()) {
                        // Branch could potentially still appear
                        if (adjacent.hasPressure() && adjacent.pressure.getSecond() > 0) {
                            canRemove = false;
                        }
                        continue;
                    }
                    Flow outFlow = adjacent.flow.get();
                    if (outFlow.inbound) {
                        if (adjacent.comparePressure() > 0) {
                            canRemove = false;
                        }
                        continue;
                    }
                    if (!outFlow.complete) {
                        canRemove = false;
                        continue;
                    }

                    // Give pipe end a chance to init connections
                    if (adjacent.source.isEmpty() && !adjacent.determineSource(world, blockFace.getPos())) {
                        canRemove = false;
                        continue;
                    }

                    if (adjacent.source.isPresent() && adjacent.source.get().isEndpoint()) {
                        targets.add(Pair.of(adjacentLocation, adjacent.source.get()));
                        continue;
                    }

                    if (visited.add(adjacentLocation.getConnectedPos())) {
                        queued.add(adjacentLocation.getOpposite());
                        shouldContinue = true;
                    }
                }
                if (canRemove) {
                    iterator.remove();
                }
            }
            if (!shouldContinue) {
                break;
            }
        }

        //		drawDebugOutlines();

        FluidInventory source = sourceSupplier.get();
        if (source != null) {
            keepPortableFluidInterfaceEngaged(source);
        } else if (pending.isEmpty()) {
            return;
        }

        if (targets.isEmpty()) {
            return;
        }
        for (var iterator = targets.iterator(); iterator.hasNext(); ) {
            var target = iterator.next();
            BlockFace face = target.getFirst();
            PipeConnection pipe = get(face);
            FlowSource endpoint = pipe == null ? null : pipe.source.orElse(null);
            if (endpoint == null || !endpoint.isEndpoint() || !world.isLoaded(face.getConnectedPos())) {
                iterator.remove();
                continue;
            }
            target.setSecond(endpoint);
        }

        distribute(source);
    }

    void distribute(@Nullable FluidInventory source) {
        Direction inlet = start.getFace().getOpposite();
        // Drain the inlet's outstanding balance before touching the external source again.
        if (!pending.isEmpty()) {
            if (!FluidStack.areFluidsAndComponentsEqualIgnoreCapacity(pending, fluid)) {
                return;
            }
            source = null;
        }
        int amount = source == null ? Math.min(transferSpeed, pending.getAmount()) : source.count(fluid, transferSpeed, inlet);
        if (amount == 0) {
            return;
        }
        List<Pair<BlockFace, FlowSource>> availableOutputs = new ArrayList<>(targets);
        while (!availableOutputs.isEmpty() && amount > 0) {
            int dividedTransfer = amount / availableOutputs.size();
            int remainder = amount % availableOutputs.size();
            for (Iterator<Pair<BlockFace, FlowSource>> iterator = availableOutputs.iterator(); amount > 0 && iterator.hasNext(); ) {
                Pair<BlockFace, FlowSource> pair = iterator.next();
                int toTransfer = dividedTransfer;
                if (remainder > 0) {
                    toTransfer++;
                    remainder--;
                }
                FluidInventory targetHandlerProvider = pair.getSecond().provideHandler();
                if (targetHandlerProvider == null) {
                    iterator.remove();
                    continue;
                }
                Direction outlet = pair.getFirst().getFace().getOpposite();
                int space = Math.min(toTransfer, targetHandlerProvider.countSpace(fluid, toTransfer, outlet));
                if (space <= 0) {
                    iterator.remove();
                    continue;
                }
                int fill;
                if (source == null) {
                    fill = targetHandlerProvider.insert(fluid, space, outlet);
                    pending.decrement(fill);
                } else {
                    // A moving intake may disappear after preview. Only deliver actual withdrawals.
                    int drawn = source.extract(fluid, space, inlet);
                    fill = drawn > 0 ? targetHandlerProvider.insert(fluid, drawn, outlet) : 0;
                    if (fill < drawn) {
                        int rejected = drawn - fill;
                        int refunded = source.insert(fluid, rejected, inlet);
                        if (refunded < rejected) {
                            // Directional sources cannot always take a refund. Retry before drawing again.
                            pending = fluid.copyWithAmount(rejected - refunded);
                            return;
                        }
                    }
                }
                amount -= fill;
                if (fill < toTransfer) {
                    iterator.remove();
                }
            }
        }
    }

    //	private void drawDebugOutlines() {
    //		FluidPropagator.showBlockFace(start)
    //			.lineWidth(1 / 8f)
    //			.colored(0xff0000);
    //		for (Pair<BlockFace, LazyOptional<IFluidHandler>> pair : targets)
    //			FluidPropagator.showBlockFace(pair.getFirst())
    //				.lineWidth(1 / 8f)
    //				.colored(0x00ff00);
    //		for (Pair<BlockFace, PipeConnection> pair : frontier)
    //			FluidPropagator.showBlockFace(pair.getFirst())
    //				.lineWidth(1 / 4f)
    //				.colored(0xfaaa33);
    //	}

    private void keepPortableFluidInterfaceEngaged(FluidInventory source) {
        if (!(source instanceof InterfaceFluidHandler)) {
            return;
        }
        if (frontier.isEmpty()) {
            return;
        }
        source.markDirty();
    }

    public void reset() {
        frontier.clear();
        visited.clear();
        targets.clear();
        queued.clear();
        fluid = FluidStack.EMPTY;
        queued.add(start);
        pauseBeforePropagation = 2;
    }

    @Nullable
    private PipeConnection get(BlockFace location) {
        if (!isPresent(location)) {
            return null;
        }
        BlockPos pos = location.getPos();
        FluidTransportBehaviour fluidTransfer = getFluidTransfer(pos);
        if (fluidTransfer == null) {
            return null;
        }
        return fluidTransfer.getConnection(location.getFace());
    }

    private boolean isPresent(BlockFace location) {
        return world.isLoaded(location.getPos());
    }

    @Nullable
    private FluidTransportBehaviour getFluidTransfer(BlockPos pos) {
        WeakReference<FluidTransportBehaviour> weakReference = cache.get(pos);
        FluidTransportBehaviour behaviour = weakReference != null ? weakReference.get() : null;
        if (behaviour != null && behaviour.blockEntity.isRemoved()) {
            behaviour = null;
        }
        if (behaviour == null) {
            behaviour = BlockEntityBehaviour.get(world, pos, FluidTransportBehaviour.TYPE);
            if (behaviour != null) {
                cache.put(pos, new WeakReference<>(behaviour));
            }
        }
        return behaviour;
    }

}
