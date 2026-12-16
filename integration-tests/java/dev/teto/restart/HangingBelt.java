package dev.teto.restart;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.mixinterface.compatibility.create.StickerBlockEntityExtension;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.List;

record HangingBelt(BlockPos plot) {
    private static final BlockPos LOAD = new BlockPos(12, 300, 12);

    static HangingBelt assemble(ServerLevel level) {
        var start = LOAD.below().west();
        var motor = start.north();
        level.setBlockAndUpdate(LOAD, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.SOUTH));
        var belt = AllBlocks.BELT.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        level.setBlockAndUpdate(start, belt.setValue(BeltBlock.PART, BeltPart.START));
        level.setBlockAndUpdate(start.east(), belt.setValue(BeltBlock.PART, BeltPart.MIDDLE));
        level.setBlockAndUpdate(start.east(2), belt.setValue(BeltBlock.PART, BeltPart.END));
        BeltBlock.initBelt(level, start);
        var rig = SubLevelAssemblyHelper.assembleBlocks(level, LOAD,
                List.of(LOAD, motor, start, start.east(), start.east(2)), new BoundingBox3i(motor, LOAD.east()));
        var plot = rig.getPlot().getCenterBlock();
        ((CreativeMotorBlockEntity) level.getBlockEntity(plot.below().west().north())).generatedSpeed.setValue(48);
        level.setBlockAndUpdate(LOAD.above(), AllBlocks.STICKER.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        level.setBlockAndUpdate(LOAD.above(2), Blocks.REDSTONE_BLOCK.defaultBlockState());
        return new HangingBelt(plot);
    }

    private static void checkDrive(ServerLevel level, BlockPos center) {
        if (!(level.getBlockEntity(center) instanceof BeltBlockEntity belt) || belt.getSpeed() != 48
                || !center.west().equals(belt.getController())) {
            throw new AssertionError("Powered belt lost its drive or controller at " + center);
        }
    }

    String check(ServerLevel level) {
        var rig = Sable.HELPER.getContaining(level, plot);
        var sticker = level.getBlockEntity(LOAD.above());
        if (rig == null || !(sticker instanceof StickerBlockEntityExtension extension)
                || extension.sable$getConstraint() == null || !extension.sable$getConstraint().isValid()) {
            throw new AssertionError("Sticker did not hold the running belt");
        }
        var saved = sticker.saveWithFullMetadata(level.registryAccess()).getCompound("SableConstraint").orElseThrow();
        var target = saved.read("TargetId", UUIDUtil.CODEC).orElseThrow();
        var from = anchor(saved, "From");
        var to = anchor(saved, "To");
        if (!target.equals(rig.getUniqueId()) || saved.read("Facing", Direction.CODEC).orElseThrow() != Direction.DOWN
                || saved.read("TargetFace", Direction.CODEC).orElseThrow() != Direction.UP) {
            throw new AssertionError("Sticker saved the wrong body or faces: " + saved);
        }
        checkNear(from, Vec3.atCenterOf(LOAD).add(0, 0.5, 0));
        checkNear(to, Vec3.atCenterOf(plot).add(0, 0.5, 0));
        checkNear(from, rig.logicalPose().transformPosition(to));
        checkNear(Vec3.atCenterOf(LOAD), rig.logicalPose().transformPosition(Vec3.atCenterOf(plot)));
        checkDrive(level, plot.below());
        return target + ":" + from + ":" + to;
    }

    private static Vec3 anchor(CompoundTag saved, String key) {
        return new Vec3(saved.getDouble(key + "X").orElseThrow(), saved.getDouble(key + "Y").orElseThrow(),
                saved.getDouble(key + "Z").orElseThrow());
    }

    private static void checkNear(Vec3 expected, Vec3 actual) {
        double distance = expected.distanceTo(actual);
        if (!Double.isFinite(distance) || distance > 0.1) {
            throw new AssertionError("Sticker anchor mismatch: expected " + expected + ", got " + actual);
        }
    }

    void disassemble(ServerLevel level) {
        var sticker = (StickerBlockEntityExtension) level.getBlockEntity(LOAD.above());
        var handle = sticker.sable$getConstraint();
        level.removeBlock(LOAD.above(), false);
        if (handle.isValid() || sticker.sable$getConstraint() != null) {
            throw new AssertionError("Sticker retained its constraint after removal");
        }
        SimAssemblyHelper.disassembleSubLevel(level, Sable.HELPER.getContaining(level, plot), plot, LOAD, Rotation.NONE, false);
    }

    static void verify(ServerLevel level) {
        checkDrive(level, LOAD.below());
    }
}
