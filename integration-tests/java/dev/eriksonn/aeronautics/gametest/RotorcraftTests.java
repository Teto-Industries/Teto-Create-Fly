package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.chassis.StickerBlockEntity;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.mixinterface.compatibility.create.StickerBlockEntityExtension;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class RotorcraftTests {
    @GameTest(maxTicks = 150)
    public void helicopter(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 55, fixture -> {
            var level = helper.getLevel();
            var origin = new BlockPos(883, 80, 19);
            var max = origin.offset(8, 5, 8);
            fixture.clearOnCleanup(origin, max);
            MachineTemplate.place(level, origin, "/assets/aeronautics/ponder/gyroscopic_propeller_bearing/helicopter.nbt", 135, 15);
            // PropellerScenes swaps these bearings under the same rotor. Remove the demonstration motor.
            var hub = origin.offset(4, 4, 4);
            var gyro = level.getBlockState(hub.east());
            level.removeBlock(hub.east(), false);
            level.removeBlock(hub.east().below(), false);
            level.setBlockAndUpdate(hub, gyro);

            var parts = BlockPos.betweenClosedStream(origin.above(), max).filter(pos -> !level.isEmptyBlock(pos))
                    .map(BlockPos::immutable).toList();
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, origin.offset(4, 3, 3), parts,
                    new BoundingBox3i(origin.above(), max)));
            var pivot = body.getPlot().getCenterBlock();
            var axle = pivot.above().south();
            var glue = new SuperGlueEntity(level, SuperGlueEntity.span(axle.offset(-3, 1, -3), axle.offset(3, 1, 3)));
            level.addFreshEntity(glue);
            fixture.onCleanup(glue::discard);
            var engine = (PortableEngineBlockEntity) level.getBlockEntity(pivot.west().south());
            var rotor = (PropellerBearingBlockEntity) level.getBlockEntity(axle);
            fixture.onCleanup(rotor::disassemble);
            // The four downward-facing feet sit on the scene's stationary pad.
            var center = axle.below(3);
            var feet = List.of(center.offset(-2, 0, -2), center.offset(-2, 0, 2),
                    center.offset(2, 0, -2), center.offset(2, 0, 2));
            var marker = Vec3.atCenterOf(pivot);
            double parked = body.logicalPose().transformPosition(marker).y;
            pulseFeet(helper, feet, center);
            helper.runAfterDelay(5, () -> {
                var clamps = feet.stream().map(pos -> Clamp.capture(helper, pos)).toList();
                engine.inventory.slot.setStack(new ItemStack(AllItems.BLAZE_CAKE));
                rotor.setAssembleNextTick(true);
                helper.runAfterDelay(30, () -> {
                    var blades = rotor.getMovedContraption();
                    Runnable checkDrive = () -> {
                        if (body.isRemoved() || rotor.isRemoved() || level.getBlockEntity(axle) != rotor
                                || engine.isRemoved() || level.getBlockEntity(engine.getBlockPos()) != engine
                                || blades == null || !blades.isAlive() || rotor.getMovedContraption() != blades
                                || level.getEntity(blades.getId()) != blades) {
                            throw helper.assertionException("Lost helicopter body, drivetrain or original rotor entity");
                        }
                        if (!Float.isFinite(rotor.getSpeed()) || rotor.getSpeed() == 0 || !rotor.isActive()
                                || rotor.totalSailPower != 12 || engine.getCurrentBurnTime() <= 0) {
                            throw helper.assertionException("Rotor input=" + rotor.getSpeed() + ", rotation="
                                    + rotor.getRotationSpeed() + ", thrust=" + rotor.getThrust() + ", sails=" + rotor.totalSailPower);
                        }
                    };
                    checkDrive.run();
                    clamps.forEach(clamp -> clamp.check(helper, true));
                    double start = body.logicalPose().transformPosition(marker).y;
                    if (!(Math.abs(start - parked) <= 0.1)) {
                        throw helper.assertionException("Helicopter moved while clamped: dy=" + (start - parked));
                    }
                    pulseFeet(helper, feet, center);
                    class Climb {
                        double previousRise;

                        void sample(int ticks) {
                            checkDrive.run();
                            clamps.forEach(clamp -> clamp.check(helper, false));
                            double rise = body.logicalPose().transformPosition(marker).y - start;
                            if (!Double.isFinite(rise) || !(rise > previousRise && body.latestLinearVelocity.y > 0)
                                    || !body.latestLinearVelocity.isFinite() || (ticks == 60 && rise <= 1)) {
                                throw helper.assertionException("Climb at +" + ticks + ": rise=" + rise + ", previous="
                                        + previousRise + ", velocity=" + body.latestLinearVelocity + ", rpm=" + rotor.getSpeed());
                            }
                            previousRise = rise;
                            if (ticks == 60) helper.succeed();
                            else helper.runAfterDelay(20, () -> sample(ticks + 20));
                        }
                    }
                    helper.runAfterDelay(20, () -> new Climb().sample(20));
                });
            });
        });
    }

    private static void pulseFeet(GameTestHelper helper, List<BlockPos> feet, BlockPos center) {
        var level = helper.getLevel();
        for (var foot : feet) {
            var power = foot.getX() < center.getX() ? foot.east() : foot.west();
            level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState());
            level.removeBlock(power, false);
        }
    }

    private record Clamp(BlockPos pos, FixedConstraintHandle handle) {
        static Clamp capture(GameTestHelper helper, BlockPos pos) {
            if (!(helper.getLevel().getBlockEntity(pos) instanceof StickerBlockEntityExtension sticker)
                    || sticker.sable$getConstraint() == null) {
                throw helper.assertionException("No sticker constraint at " + pos);
            }
            var clamp = new Clamp(pos, sticker.sable$getConstraint());
            clamp.check(helper, true);
            return clamp;
        }

        void check(GameTestHelper helper, boolean held) {
            if (!(helper.getLevel().getBlockEntity(pos) instanceof StickerBlockEntity sticker)
                    || sticker.isBlockStateExtended() != held || handle.isValid() != held
                    || ((StickerBlockEntityExtension) sticker).sable$getConstraint() != (held ? handle : null)) {
                throw helper.assertionException("Expected sticker at " + pos + (held ? " to hold" : " to release"));
            }
        }
    }
}
