package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.api.behaviour.BlockEntityBehaviour;
import com.zurrtum.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.zurrtum.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.zurrtum.create.content.kinetics.fan.processing.AllFanProcessingTypes;
import com.zurrtum.create.content.logistics.chute.ChuteBlockEntity;
import com.zurrtum.create.content.logistics.packager.PackagerBlockEntity;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.VersionedInventoryTrackerBehaviour;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class GridMachineryTests {
    @GameTest(maxTicks = 120)
    public void rolledChuteAndPackagerTransferOnlyToAlignedFuelSlots(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 380, fixture -> {
            var level = helper.getLevel();
            var body = platform(helper, fixture, 380);
            var plot = body.getPlot().getCenterBlock();
            var outlet = plot.east();
            level.setBlockAndUpdate(outlet.above(), AllBlocks.CHUTE.defaultBlockState());
            level.setBlockAndUpdate(outlet.south().above(), AllBlocks.PACKAGER.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            var chute = (ChuteBlockEntity) level.getBlockEntity(outlet.above());
            var packager = (PackagerBlockEntity) level.getBlockEntity(outlet.south().above());
            var pose = body.logicalPose();
            pose.orientation().rotationZ(Math.PI / 2);
            var first = BlockPos.containing(pose.transformPosition(Vec3.atCenterOf(outlet)));
            fixture.clearOnCleanup(first, first.south(3));
            level.setBlockAndUpdate(first, Blocks.FURNACE.defaultBlockState());
            level.setBlockAndUpdate(first.south(), Blocks.FURNACE.defaultBlockState());
            level.setBlockAndUpdate(first.south(3), Blocks.FURNACE.defaultBlockState());
            var furnace = (Container) level.getBlockEntity(first);
            var second = (Container) level.getBlockEntity(first.south());
            var next = (Container) level.getBlockEntity(first.south(3));
            chute.setItem(new ItemStack(Items.COAL, 3), 0);
            chute.tick();
            var inventory = packager.targetInventory;
            inventory.findNewCapability();
            if (!chute.getItem().isEmpty() || furnace.getItem(1).getCount() != 3
                    || inventory.getTargetSide() != Direction.WEST
                    || !inventory.insert(new ItemStack(Items.COAL, 2)).isEmpty() || second.getItem(1).getCount() != 2) {
                throw helper.assertionException("Rolled outputs must insert through the furnace's west fuel face");
            }
            pose.position().add(0, 0, 3);
            chute.setItem(new ItemStack(Items.COAL), 0);
            chute.tick();
            inventory.tick();
            if (inventory.hasInventory() || inventory.insert(new ItemStack(Items.COAL)).isEmpty()
                    || furnace.getItem(1).getCount() != 3 || second.getItem(1).getCount() != 2
                    || next.getItem(1).getCount() != 1 || !chute.getItem().isEmpty()) {
                throw helper.assertionException("Transfer retained a separated furnace or missed the new one");
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void plotFanProcessesThroughWorldWaterAndFindsChute(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 381, fixture -> {
            var level = helper.getLevel();
            var body = platform(helper, fixture, 381);
            var plot = body.getPlot().getCenterBlock().above();
            level.setBlockAndUpdate(plot, AllBlocks.ENCASED_FAN.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.EAST));
            var fan = (EncasedFanBlockEntity) level.getBlockEntity(plot);
            var water = BlockPos.containing(body.logicalPose().transformPosition(Vec3.atCenterOf(plot.east())));
            fixture.clearOnCleanup(water, water.east());
            level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(water.east(), AllBlocks.CHUTE.defaultBlockState());
            var chute = (ChuteBlockEntity) level.getBlockEntity(water.east());
            fan.setSpeed(256);
            fan.airCurrent.rebuild();
            var target = plot.east(2);
            var input = BlockEntityBehaviour.get(level, target, DirectBeltInputBehaviour.TYPE);
            if (fan.airCurrent.getTypeAt(1.5f) != AllFanProcessingTypes.SPLASHING
                    || input == null || input != chute.getBehaviour(DirectBeltInputBehaviour.TYPE)
                    || BlockEntityBehaviour.get(level, target, VersionedInventoryTrackerBehaviour.TYPE) != null) {
                throw helper.assertionException("Expected washing airflow and only the permitted chute behaviour");
            }
            body.logicalPose().position().add(0, 0, 3);
            fan.airCurrent.rebuild();
            if (fan.airCurrent.getTypeAt(1.5f) != null
                    || BlockEntityBehaviour.get(level, target, DirectBeltInputBehaviour.TYPE) != null) {
                throw helper.assertionException("Separated fan retained world water or chute");
            }
            helper.succeed();
        });
    }

    private static ServerSubLevel platform(GameTestHelper helper, PhysicsTestChunk fixture, int chunk) {
        var level = helper.getLevel();
        var origin = new BlockPos(chunk * 16 + 8, 90, 24);
        fixture.clearOnCleanup(origin, origin);
        level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
        return fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin),
                new BoundingBox3i(origin, origin)));
    }
}
