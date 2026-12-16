package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.ControlledContraptionEntity;
import com.zurrtum.create.content.contraptions.IControlContraption.RotationMode;
import com.zurrtum.create.foundation.blockEntity.behaviour.scrollValue.ServerScrollValueBehaviour;
import com.zurrtum.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.KinematicContraption;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.List;

public final class ContraptionPhysicsTests {
    @GameTest(maxTicks = 100)
    public void bearingTransfersSailMassAndLift(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 47, fixture -> {
            var level = helper.getLevel();
            var base = new BlockPos(760, 90, 24);
            var tip = base.above().east();
            fixture.clearOnCleanup(base, tip);
            var sail = AllBlocks.SAIL.white().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
            level.setBlockAndUpdate(base, AllBlocks.MECHANICAL_BEARING.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            level.setBlockAndUpdate(base.above(), sail);
            level.setBlockAndUpdate(tip, sail);
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, base,
                    List.of(base, base.above(), tip), new BoundingBox3i(base, tip)));
            var plot = body.getPlot();
            var pivot = plot.getCenterBlock();
            var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(pivot);
            fixture.onCleanup(() -> {
                if (bearing.getMovedContraption() != null) bearing.getMovedContraption().discard();
            });
            helper.runAfterDelay(5, () -> {
                double original = body.getMassTracker().getMass();
                bearing.getBehaviour(ServerScrollValueBehaviour.TYPE).setValue(RotationMode.ROTATE_NEVER_PLACE.ordinal());
                bearing.assemble();
                if (bearing.getMovedContraption() == null) throw helper.assertionException("Assembly: " + bearing.getLastAssemblyException());
                helper.runAfterDelay(5, () -> {
                    var rotor = bearing.getMovedContraption();
                    if (!(rotor instanceof KinematicContraption child) || !child.sable$isValid()
                            || plot.getContraptions().size() != 1 || !plot.getContraptions().contains(child)) {
                        throw helper.assertionException("Expected one child: " + rotor + "/" + plot.getContraptions());
                    }
                    var lift = child.sable$liftProviders();
                    var outer = lift.get(BlockPos.ZERO.east());
                    if (lift.size() != 2 || outer == null || !outer.dir().equals(new Vec3(0, -1, 0))) {
                        throw helper.assertionException("Missing local sail normals: " + lift);
                    }
                    double moved = child.sable$getMassTracker().getMass();
                    if (!(moved > 0 && Math.abs(original - body.getSelfMassTracker().getMass() - moved) < 1e-6
                            && Math.abs(original - body.getMassTracker().getMass()) < 1e-6)) {
                        throw helper.assertionException("Bearing changed merged mass: original=" + original
                                + ", child=" + moved + ", merged=" + body.getMassTracker().getMass());
                    }

                    // The two equal sails' center is half a block east of the bearing axis before rotation.
                    rotor.setAngle(90);
                    var center = child.sable$getPosition(1);
                    var east = child.sable$getOrientation(1).transform(new Vector3d(1, 0, 0));
                    if (!(center.distance(pivot.getX() + 0.5, pivot.getY() + 1.5, pivot.getZ()) < 1e-5
                            && east.distance(0, 0, -1) < 1e-5)) {
                        throw helper.assertionException("Wrong plot-local quarter turn: center=" + center + ", east=" + east);
                    }
                    rotor.setAngle(0);
                    checkLiveEdit(helper, rotor, child, () -> {
                        if (plot.getContraptions().size() != 1 || !plot.getContraptions().contains(child)
                                || !(Math.abs(original - body.getMassTracker().getMass()) < 1e-6)) {
                            throw helper.assertionException("Edited rotor lost its parent or duplicated mass");
                        }
                        bearing.disassemble();
                        helper.runAfterDelay(3, () -> {
                            if (child.sable$isValid() || !plot.getContraptions().isEmpty()
                                    || !level.getBlockState(pivot.above().east()).equals(sail)
                                    || !(Math.abs(original - body.getMassTracker().getMass()) < 1e-6)) {
                                throw helper.assertionException("Bearing did not return both sails and release child mass");
                            }
                            helper.succeed();
                        });
                    });
                });
            });
        });
    }

    private static void checkLiveEdit(GameTestHelper helper, ControlledContraptionEntity rotor,
                                      KinematicContraption child, Runnable done) {
        var tip = BlockPos.ZERO.east();
        var saved = rotor.getContraption().getBlocks().get(tip);
        var original = child.sable$getMassTracker();
        // Use the same state-change path as a moving door, with a measurable change in bounds.
        rotor.setBlock(tip, new StructureBlockInfo(tip, Blocks.AIR.defaultBlockState(), null));
        helper.runAfterDelay(3, () -> {
            var bounds = new BoundingBox3i();
            child.sable$getLocalBounds(bounds);
            var reduced = child.sable$getMassTracker();
            if (bounds.maxX() != 0 || child.sable$liftProviders().size() != 1
                    || !(Math.abs(2 * reduced.getMass() - original.getMass()) < 1e-6)) {
                throw helper.assertionException("Removed sail still affects contraption physics");
            }
            helper.runAfterDelay(2, () -> {
                if (child.sable$getMassTracker() != reduced) {
                    throw helper.assertionException("Unchanged contraption rebuilt its physics");
                }
                rotor.setBlock(tip, saved);
                helper.runAfterDelay(3, () -> {
                    child.sable$getLocalBounds(bounds);
                    if (bounds.maxX() != 1 || !child.sable$liftProviders().containsKey(tip)) {
                        throw helper.assertionException("Restored sail missing from contraption physics");
                    }
                    done.run();
                });
            });
        });
    }
}
