package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.fluids.pump.PumpBlockEntity;
import com.zurrtum.create.content.fluids.tank.FluidTankBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.logistics.depot.DepotBlockEntity;
import com.zurrtum.create.infrastructure.fluids.BucketFluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

public final class DockingMachineTests {
    private static final int BUCKET = BucketFluidInventory.CAPACITY;
    private static final int CHUNK = 42;
    private static final BlockPos SHORE = new BlockPos(CHUNK * 16 + 1, 80, 18);

    @GameTest(maxTicks = 340)
    public void dockingConnectorTransfersOnlyWhileLocked(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, CHUNK, fixture -> {
            var level = helper.getLevel();
            fixture.clearOnCleanup(SHORE, SHORE.offset(13, 8, 11));
            MachineTemplate.place(level, SHORE, "/assets/simulated/ponder/docking_connector.nbt", 245, 42);
            BeltBlock.initBelt(level, SHORE.offset(3, 2, 4));
            BeltBlock.initBelt(level, SHORE.offset(9, 2, 5));
            var plot = assembleCart(helper, fixture);

            // The scene cuts off the shore cog's driver and the receiving end of the belt.
            var drive = SHORE.offset(13, 0, 8);
            level.setBlockAndUpdate(drive, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.WEST));
            motor(level, drive).generatedSpeed.setValue(-64);
            motor(level, plot.offset(3, 4, 7)).generatedSpeed.setValue(-32);
            level.setBlockAndUpdate(SHORE.offset(12, 2, 5), AllBlocks.DEPOT.defaultBlockState());
            // A side funnel lets rejected cargo pass. Stop it on the last cart segment.
            level.setBlockAndUpdate(plot.offset(6, 2, 4), Blocks.STONE.defaultBlockState());
            var rig = new Rig(helper, level, plot);
            rig.toggleCart();
            helper.runAfterDelay(18, () -> {
                rig.checkLink(false);
                var lever = SHORE.offset(8, 2, 4);
                toggle(level, lever);
                level.updateNeighborsAt(lever.south(), Blocks.LEVER);
            });
            helper.runAfterDelay(50, () -> {
                rig.checkLink(true);
                rig.load(16, 2 * BUCKET);
            });
            helper.runAfterDelay(166, () -> {
                rig.checkLink(true);
                rig.checkCargo(0, 0);
                rig.toggleCart();
            });
            helper.runAfterDelay(182, () -> {
                rig.checkLink(false);
                // Fresh inputs exercise cached handlers without stopping either motor.
                rig.load(1, BUCKET);
            });
            helper.runAfterDelay(252, () -> {
                rig.checkLink(false);
                rig.checkCargo(1, BUCKET);
                helper.succeed();
            });
        });
    }

    private static BlockPos assembleCart(GameTestHelper helper, PhysicsTestChunk fixture) {
        var level = helper.getLevel();
        // Assemble only the cart section. The fixed crane and its swivel remain on shore.
        var min = SHORE.offset(2, 1, 3);
        var max = SHORE.offset(5, 4, 7);
        var parts = BlockPos.betweenClosedStream(min, max).filter(pos -> !level.isEmptyBlock(pos))
                .map(BlockPos::immutable).toList();
        var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, SHORE.offset(2, 3, 5), parts,
                new BoundingBox3i(min, max)));
        var plot = body.getPlot().getCenterBlock().offset(-2, -3, -5);
        BeltBlock.initBelt(level, plot.offset(3, 2, 4));
        return plot;
    }

    private static CreativeMotorBlockEntity motor(ServerLevel level, BlockPos pos) {
        return (CreativeMotorBlockEntity) level.getBlockEntity(pos);
    }

    private static void toggle(ServerLevel level, BlockPos lever) {
        level.setBlockAndUpdate(lever, level.getBlockState(lever).cycle(BlockStateProperties.POWERED));
    }

    private record Rig(GameTestHelper helper, ServerLevel level, BlockPos plot) {
        void toggleCart() {
            toggle(level, plot.offset(4, 3, 5));
        }

        void checkLink(boolean locked) {
            var cart = connector(plot.offset(5, 3, 5));
            var shore = connector(SHORE.offset(8, 3, 5));
            if (cart.isLocked() != locked || shore.isLocked() != locked
                    || (locked ? cart.getOtherConnector() != shore || shore.getOtherConnector() != cart
                               : cart.hasOtherConnector() || shore.hasOtherConnector())) {
                throw helper.assertionException("Expected dock locked=" + locked + ", cart=" + cart.isLocked()
                        + ", shore=" + shore.isLocked() + ", powered=" + cart.powered + "/" + shore.powered);
            }
            checkDrive(plot.offset(3, 2, 4), plot.offset(4, 3, 6));
            checkDrive(SHORE.offset(9, 2, 5), SHORE.offset(9, 3, 6));
        }

        void checkDrive(BlockPos beltPos, BlockPos pumpPos) {
            var belt = (BeltBlockEntity) level.getBlockEntity(beltPos);
            var pump = (PumpBlockEntity) level.getBlockEntity(pumpPos);
            if (belt.getSpeed() != -64 || Math.abs(pump.getSpeed()) != 64) {
                throw helper.assertionException("Drive at " + beltPos + ": belt=" + belt.getSpeed()
                        + ", pump=" + pump.getSpeed());
            }
        }

        void load(int iron, int water) {
            chest().setItem(0, new ItemStack(Items.IRON_INGOT, iron));
            var tank = tank(SHORE.offset(11, 1, 4)).getTankInventory();
            tank.setFluid(new FluidStack(Fluids.WATER, water));
            tank.markDirty();
        }

        void checkCargo(int blockedIron, int blockedWater) {
            var depot = (DepotBlockEntity) level.getBlockEntity(SHORE.offset(12, 2, 5));
            int delivered = depot.getHeldItem() == null ? 0 : iron(depot.getHeldItem().stack);
            int outbound = beltIron(plot.offset(3, 2, 4));
            int inbound = beltIron(SHORE.offset(9, 2, 5));
            var cart = connector(plot.offset(5, 3, 5));
            var shore = connector(SHORE.offset(8, 3, 5));
            // Count physical buffers, not the combined view exposed to the funnels.
            int buffered = iron(cart.inventory.getItem(0)) + iron(shore.inventory.getItem(0));
            int loose = looseIron(SHORE) + looseIron(plot);
            int source = water(SHORE.offset(11, 1, 4));
            int received = water(plot.offset(2, 3, 6));
            long stored = cart.tank.amount + shore.tank.amount;
            if (!chest().isEmpty() || outbound != blockedIron || inbound != 0 || buffered != 0 || loose != 0
                    || delivered != 16 || source != blockedWater || received != 2 * BUCKET || stored != 0) {
                throw helper.assertionException("Dock cargo: chest=" + chest().getItem(0) + ", belts=" + outbound
                        + "/" + inbound + ", connectors=" + buffered + ", loose=" + loose + ", depot=" + delivered
                        + ", water source/buffer/received=" + source + "/" + stored + "/" + received + ", pump=" + level.getBlockState(plot.offset(4, 3, 6)));
            }
        }

        int looseIron(BlockPos origin) {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).expandTowards(13, 8, 11).inflate(2))
                    .stream().mapToInt(drop -> iron(drop.getItem())).sum();
        }

        int beltIron(BlockPos pos) {
            var belt = (BeltBlockEntity) level.getBlockEntity(pos);
            return belt.getInventory().getTransportedItems().stream().mapToInt(item -> iron(item.stack)).sum();
        }

        int iron(ItemStack stack) {
            return stack.is(Items.IRON_INGOT) ? stack.getCount() : 0;
        }

        int water(BlockPos pos) {
            var fluid = tank(pos).getTankInventory().getFluid();
            if (!fluid.isEmpty() && fluid.getFluid() != Fluids.WATER) {
                throw helper.assertionException("Unexpected fluid at " + pos + ": " + fluid);
            }
            return fluid.getAmount();
        }

        ChestBlockEntity chest() {
            return (ChestBlockEntity) level.getBlockEntity(plot.offset(2, 3, 4));
        }

        FluidTankBlockEntity tank(BlockPos pos) {
            return (FluidTankBlockEntity) level.getBlockEntity(pos);
        }

        DockingConnectorBlockEntity connector(BlockPos pos) {
            return (DockingConnectorBlockEntity) level.getBlockEntity(pos);
        }
    }
}
