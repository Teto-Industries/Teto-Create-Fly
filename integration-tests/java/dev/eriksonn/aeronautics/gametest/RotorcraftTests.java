package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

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
            helper.runAfterDelay(5, () -> {
                var marker = Vec3.atCenterOf(pivot);
                double start = body.logicalPose().transformPosition(marker).y;
                engine.inventory.slot.setStack(new ItemStack(AllItems.BLAZE_CAKE));
                rotor.setAssembleNextTick(true);
                helper.runAfterDelay(60, () -> {
                    double rise = body.logicalPose().transformPosition(marker).y - start;
                    if (body.isRemoved() || !rotor.isActive() || rotor.totalSailPower != 12 || engine.getCurrentBurnTime() <= 0
                            || !(rise > 1 && body.latestLinearVelocity.y > 0) || !body.latestLinearVelocity.isFinite()) {
                        throw helper.assertionException("Rotor speed=" + rotor.getSpeed() + ", rotation=" + rotor.getRotationSpeed()
                                + ", thrust=" + rotor.getThrust() + ", sails=" + rotor.totalSailPower + ", rise=" + rise);
                    }
                    helper.succeed();
                });
            });
        });
    }
}
