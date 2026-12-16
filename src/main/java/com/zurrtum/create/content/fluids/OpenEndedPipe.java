package com.zurrtum.create.content.fluids;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.zurrtum.create.AllAdvancements;
import com.zurrtum.create.AllFluids;
import com.zurrtum.create.api.effect.OpenPipeEffectHandler;
import com.zurrtum.create.catnip.math.BlockFace;
import com.zurrtum.create.content.fluids.pipes.VanillaFluidTargets;
import com.zurrtum.create.foundation.advancement.AdvancementBehaviour;
import com.zurrtum.create.foundation.fluid.FluidHelper;
import com.zurrtum.create.infrastructure.config.AllConfigs;
import com.zurrtum.create.infrastructure.fluids.BucketFluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import com.zurrtum.create.infrastructure.fluids.SidedFluidInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Util;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Predicate;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

public class OpenEndedPipe extends FlowSource {
    private static final Function<BlockPos, Codec<OpenEndedPipe>> CODEC = Util.memoize(pos -> RecordCodecBuilder.create(
        instance -> instance.group(
            FluidStack.OPTIONAL_CODEC.fieldOf("Fluid").forGetter(i -> i.fluidHandler.stack),
            Codec.BOOL.fieldOf("Pulling").forGetter(i -> i.wasPulling),
            Direction.CODEC.fieldOf("Direction").forGetter(i -> i.location.getFace())
        ).apply(instance, (stack, wasPulling, direction) -> new OpenEndedPipe(stack, wasPulling, pos, direction))));

    public static Codec<OpenEndedPipe> codec(BlockPos pos) {
        return CODEC.apply(pos);
    }

    private @Nullable Level world;
    private final BlockPos pos;
    private AABB aoe;

    private final OpenEndFluidHandler fluidHandler;
    private final BlockPos outputPos;
    private boolean wasPulling;

    public OpenEndedPipe(BlockFace face) {
        super(face);
        fluidHandler = new OpenEndFluidHandler();
        outputPos = face.getConnectedPos();
        pos = face.getPos();
        aoe = new AABB(outputPos).expandTowards(0, -1, 0);
        if (face.getFace() == Direction.DOWN) {
            aoe = aoe.expandTowards(0, -1, 0);
        }
    }

    private OpenEndedPipe(FluidStack stack, boolean wasPulling, BlockPos pos, Direction direction) {
        this(new BlockFace(pos, direction));
        fluidHandler.stack = stack;
        this.wasPulling = wasPulling;
    }

    public Level getWorld() {
        return world;
    }

    public BlockPos getPos() {
        return pos;
    }

    public BlockPos getOutputPos() {
        return outputPos;
    }

    public AABB getAOE() {
        return aoe;
    }

    @Override
    public void manageSource(Level world, BlockEntity networkBE) {
        this.world = world;
    }

    @Override
    @Nullable
    public FluidInventory provideHandler() {
        return fluidHandler;
    }

    @Override
    public boolean isEndpoint() {
        return true;
    }

    @Override
    public FluidStack provideFluid(Predicate<FluidStack> extractionPredicate) {
        return fluidHandler.count(extractionPredicate, 1);
    }

    private FluidStack removeFluidFromSpace(boolean simulate) {
        if (world == null) {
            return FluidStack.EMPTY;
        }
        BlockPos intake = outputPos;
        if (!world.isLoaded(intake)) {
            return FluidStack.EMPTY;
        }

        BlockState state = world.getBlockState(intake);
        FluidState fluidState = state.getFluidState();
        boolean waterlog = state.hasProperty(WATERLOGGED);

        FluidStack drainBlock = VanillaFluidTargets.drainBlock(world, intake, state, simulate);
        if (!drainBlock.isEmpty()) {
            if (!simulate && state.hasProperty(BlockStateProperties.LEVEL_HONEY) && drainBlock.getFluid() == AllFluids.HONEY) {
                AdvancementBehaviour.tryAward(world, pos, AllAdvancements.HONEY_DRAIN);
            }
            return drainBlock;
        }

        if (!waterlog && !state.canBeReplaced()) {
            return FluidStack.EMPTY;
        }
        if (fluidState.isEmpty() || !fluidState.isSource()) {
            return FluidStack.EMPTY;
        }

        // getNewLiquid inspects adjacent cells. At a chunk edge, preview and drain
        // must both wait until the source regeneration check is safe.
        int x = intake.getX();
        int z = intake.getZ();
        if (!waterlog && ((x & 15) == 0 && !world.hasChunk((x - 1) >> 4, z >> 4)
                || (x & 15) == 15 && !world.hasChunk((x + 1) >> 4, z >> 4)
                || (z & 15) == 0 && !world.hasChunk(x >> 4, (z - 1) >> 4)
                || (z & 15) == 15 && !world.hasChunk(x >> 4, (z + 1) >> 4))) {
            return FluidStack.EMPTY;
        }

        FluidStack stack = new FluidStack(fluidState.getType(), BucketFluidInventory.CAPACITY);

        if (simulate) {
            return stack;
        }

        if (FluidHelper.isWater(stack.getFluid())) {
            AdvancementBehaviour.tryAward(world, pos, AllAdvancements.WATER_SUPPLY);
        }

        if (waterlog) {
            if (!world.setBlock(intake, state.setValue(WATERLOGGED, false), Block.UPDATE_ALL)) {
                return FluidStack.EMPTY;
            }
            world.scheduleTick(intake, Fluids.WATER, 1);
        } else {
            var newState = fluidState.createLegacyBlock().setValue(LiquidBlock.LEVEL, 14);

            var newFluidState = newState.getFluidState();

            if (newFluidState.getType() instanceof FlowingFluid flowing && world instanceof ServerLevel serverWorld) {
                var potentiallyFilled = flowing.getNewLiquid(serverWorld, intake, newState);

                // Check if we'd immediately become the same fluid again.
                if (potentiallyFilled.equals(fluidState)) {
                    // If so, no need to update the block state.
                    return stack;
                }
            }

            if (!world.setBlock(intake, newState, Block.UPDATE_ALL)) {
                return FluidStack.EMPTY;
            }
        }

        return stack;
    }

    private boolean provideFluidToSpace(FluidStack fluid, boolean simulate) {
        if (world == null) {
            return false;
        }
        if (!world.isLoaded(outputPos)) {
            return false;
        }

        BlockState state = world.getBlockState(outputPos);
        FluidState fluidState = state.getFluidState();
        boolean waterlog = state.hasProperty(WATERLOGGED);

        if (!waterlog && !state.canBeReplaced()) {
            return false;
        }
        if (fluid.isEmpty()) {
            return false;
        }
        if (!(fluid.getFluid() instanceof FlowingFluid)) {
            return false;
        }
        if (!FluidHelper.hasBlockState(fluid.getFluid())) {
            return true;
        }

        if (!fluidState.isEmpty() && FluidHelper.convertToStill(fluidState.getType()) != fluid.getFluid()) {
            FluidReactions.handlePipeSpillCollision(world, outputPos, fluid.getFluid(), fluidState);
            return false;
        }

        if (fluidState.isSource()) {
            return false;
        }
        if (waterlog && fluid.getFluid() != Fluids.WATER) {
            return false;
        }
        if (simulate) {
            return true;
        }

        if (!AllConfigs.server().fluids.pipesPlaceFluidSourceBlocks.get()) {
            return true;
        }

        if (world.environmentAttributes()
            .getValue(EnvironmentAttributes.WATER_EVAPORATES, outputPos) && FluidHelper.isTag(fluid, FluidTags.WATER)) {
            int i = outputPos.getX();
            int j = outputPos.getY();
            int k = outputPos.getZ();
            world.playSound(
                null,
                i,
                j,
                k,
                SoundEvents.FIRE_EXTINGUISH,
                SoundSource.BLOCKS,
                0.5F,
                2.6F + (world.getRandom().nextFloat() - world.getRandom().nextFloat()) * 0.8F
            );
            return true;
        }

        if (waterlog) {
            world.setBlock(outputPos, state.setValue(WATERLOGGED, true), Block.UPDATE_ALL);
            world.scheduleTick(outputPos, Fluids.WATER, 1);
            return true;
        }

        world.setBlock(outputPos, fluid.getFluid().defaultFluidState().createLegacyBlock(), Block.UPDATE_ALL);
        return true;
    }

    private class OpenEndFluidHandler implements SidedFluidInventory {
        private static final int[] SLOTS = {0, 1};
        private FluidStack stack = FluidStack.EMPTY;
        private int previousAmount;

        @Override
        public FluidStack onExtract(FluidStack stack) {
            return removeMaxSize(stack, BucketFluidInventory.CAPACITY);
        }

        @Override
        public int getMaxAmountPerStack() {
            return BucketFluidInventory.CAPACITY;
        }

        @Override
        public int size() {
            return 2;
        }

        @Override
        public int[] getAvailableSlots(@Nullable Direction side) {
            return SLOTS;
        }

        @Override
        public FluidStack getStack(int slot) {
            // Slot 1 is a view, not a second physical buffer. Reading a flow for
            // discovery, filtering or iteration must never pick up a source.
            if (slot == 0) {
                return stack;
            }
            return slot == 1 && stack.isEmpty() ? removeFluidFromSpace(true) : FluidStack.EMPTY;
        }

        @Override
        public FluidStack countAny(int maxAmount) {
            return countAny(maxAmount, null);
        }

        @Override
        public FluidStack countAny(@Nullable Direction side) {
            return countAny(Integer.MAX_VALUE, side);
        }

        @Override
        public FluidStack countAny(int maxAmount, @Nullable Direction side) {
            return count(fluid -> true, maxAmount, side);
        }

        @Override
        public FluidStack count(Predicate<FluidStack> predicate, @Nullable Direction side) {
            return count(predicate, Integer.MAX_VALUE, side);
        }

        @Override
        public FluidStack count(Predicate<FluidStack> predicate, int limit, @Nullable Direction side) {
            FluidStack available = stack.isEmpty() ? getStack(1) : stack;
            if (limit <= 0 || available.isEmpty() || !predicate.test(available)) {
                return FluidStack.EMPTY;
            }
            return onExtract(available.directCopy(Math.min(limit, available.getAmount())));
        }

        @Override
        public int count(FluidStack target, int limit, @Nullable Direction side) {
            FluidStack available = stack.isEmpty() ? getStack(1) : stack;
            return matches(available, target) ? Math.min(limit, available.getAmount()) : 0;
        }

        @Override
        public int extract(FluidStack target, int limit, @Nullable Direction side) {
            return extract(fluid -> matches(fluid, target), limit, side).getAmount();
        }

        @Override
        public FluidStack extractAny() {
            return extractAny(Integer.MAX_VALUE);
        }

        @Override
        public FluidStack extractAny(int limit) {
            return extract(fluid -> true, limit);
        }

        @Override
        public FluidStack extract(Predicate<FluidStack> predicate, @Nullable Direction side) {
            return extract(predicate, Integer.MAX_VALUE, side);
        }

        @Override
        public FluidStack extract(Predicate<FluidStack> predicate, int limit, @Nullable Direction side) {
            return draw(count(predicate, limit, side));
        }

        @Override
        public boolean preciseExtract(FluidStack target, @Nullable Direction side) {
            return target.isEmpty() || !preciseExtract(fluid -> matches(fluid, target), target.getAmount(), side).isEmpty();
        }

        @Override
        public FluidStack preciseExtract(Predicate<FluidStack> predicate, int limit, @Nullable Direction side) {
            FluidStack request = count(predicate, limit, side);
            return request.getAmount() == limit ? draw(request) : FluidStack.EMPTY;
        }

        @Override
        public FluidStack removeStack(int slot) {
            return removeStack(slot, Integer.MAX_VALUE);
        }

        @Override
        public FluidStack removeStack(int slot, int amount) {
            return slot == (stack.isEmpty() ? 1 : 0) ? extractAny(amount) : FluidStack.EMPTY;
        }

        private FluidStack draw(FluidStack request) {
            if (request.isEmpty()) {
                return FluidStack.EMPTY;
            }
            if (stack.isEmpty()) {
                setStack(0, removeFluidFromSpace(false));
            }
            if (!matches(stack, request) || stack.getAmount() < request.getAmount()) {
                return FluidStack.EMPTY;
            }
            stack.decrement(request.getAmount());
            if (stack.isEmpty()) {
                stack = FluidStack.EMPTY;
            }
            // A partial draw increases the buffer, but it isn't an insertion:
            // don't fire discharge effects or spill the remainder back out.
            wasPulling = true;
            previousAmount = stack.getAmount();
            return request;
        }

        @Override
        public int getMaxAmount(FluidStack stack) {
            OpenPipeEffectHandler effectHandler = OpenPipeEffectHandler.REGISTRY.get(stack.getFluid());
            if (effectHandler != null && !FluidHelper.hasBlockState(stack.getFluid())) {
                return 81;
            }
            return SidedFluidInventory.super.getMaxAmount(stack);
        }

        @Override
        public boolean canInsert(int slot, FluidStack resource, @Nullable Direction dir) {
            if (slot != 0 || !provideFluidToSpace(resource, true)) {
                return false;
            }
            return stack.isEmpty() || matches(stack, resource);
        }

        @Override
        public boolean canExtract(int slot, FluidStack stack, @Nullable Direction dir) {
            FluidStack available = getStack(slot);
            return !available.isEmpty() && matches(available, stack);
        }

        @Override
        public void setStack(int slot, FluidStack stack) {
            if (slot != 0) {
                return;
            }
            if (stack != FluidStack.EMPTY) {
                setMaxSize(stack, BucketFluidInventory.CAPACITY);
            }
            this.stack = stack;
        }

        @Override
        public void markDirty() {
            int amount = stack.getAmount();
            if (amount > previousAmount) {
                Fluid fluid = stack.getFluid();
                OpenPipeEffectHandler effectHandler = OpenPipeEffectHandler.REGISTRY.get(fluid);
                if (effectHandler != null) {
                    effectHandler.apply(world, aoe, stack);
                }
                if (stack.getAmount() == BucketFluidInventory.CAPACITY || !FluidHelper.hasBlockState(fluid)) {
                    if (provideFluidToSpace(stack, false)) {
                        stack = FluidStack.EMPTY;
                    }
                }
                wasPulling = false;
            } else if (amount < previousAmount) {
                wasPulling = true;
            }
            previousAmount = stack.getAmount();
        }
    }
}
