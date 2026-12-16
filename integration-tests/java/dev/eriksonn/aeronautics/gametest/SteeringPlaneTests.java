package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.zurrtum.create.content.redstone.analogLever.AnalogLeverBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.content.blocks.symmetric_sail.SymmetricSailBlock;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;

public final class SteeringPlaneTests {
    private static final String SCENE = "/assets/simulated/ponder/symmetric_sail/main.nbt";

    @GameTest(maxTicks = 150)
    public void steeringPlaneAcceleratesLiftsAndTurns(GameTestHelper helper) {
        // Keep both outer flight lanes ticking during the fixture's warmup too.
        var chunks = helper.getLevel().getChunkSource();
        var center = new ChunkPos(40, 1);
        chunks.addTicketWithRadius(TicketType.PORTAL, center, 4);
        PhysicsTestChunk.listen(helper).onCleanup(() -> chunks.removeTicketWithRadius(TicketType.PORTAL, center, 4));
        PhysicsTestChunk.run(helper, 40, fixture -> {
            var left = assemble(helper, fixture, 12, false);
            var right = assemble(helper, fixture, 36, false);
            var control = assemble(helper, fixture, 24, true);
            // Measure free flight, not suspension or runway contact. No engine is fueled yet.
            left.launch(-20);
            right.launch(-20);
            control.launch(-20);
            helper.runAfterDelay(6, () -> {
                double wool = control.body.latestLinearVelocity.y;
                double up = left.body.latestLinearVelocity.y;
                if (!(wool < 0 && up > wool + 0.1 && right.body.latestLinearVelocity.y > wool + 0.1)) {
                    throw helper.assertionException("Unpowered vertical speeds: wool=" + wool + ", wings="
                            + up + "/" + right.body.latestLinearVelocity.y);
                }
                left.fuel();
                right.fuel();
                control.launch(0);
                helper.runAfterDelay(12, () -> {
                    left.checkDrive(helper);
                    right.checkDrive(helper);
                    if (!(Math.abs(control.body.latestLinearVelocity.x) < 0.01)) {
                        throw helper.assertionException("Unpowered plane accelerated: " + control.body.latestLinearVelocity);
                    }
                    // Identical airspeed and attitude; change only the wheel input.
                    left.steer(45);
                    right.steer(-45);
                    helper.runAfterDelay(12, () -> {
                        double a = left.yawRate(helper, 45);
                        double b = right.yawRate(helper, -45);
                        if (!(a * b < 0 && Math.min(Math.abs(a), Math.abs(b)) > 0.005)) {
                            throw helper.assertionException("Opposite rudders did not reverse hull yaw: " + a + "/" + b);
                        }
                        helper.succeed();
                    });
                });
            });
        });
    }

    private static Plane assemble(GameTestHelper helper, PhysicsTestChunk fixture, int z, boolean control) {
        var level = helper.getLevel();
        var origin = new BlockPos(557, 80, z - 4);
        fixture.clearOnCleanup(origin, origin.offset(96, 4, 8));
        MachineTemplate.place(level, origin, SCENE, 1489, 18);

        // The scene's honey-glue volume covers the plane, not the sign or runway. Both
        // invisible barriers in front of the fans are scenery, not part of the drive.
        var min = origin.offset(86, 1, 1);
        var max = origin.offset(96, 4, 7);
        var hull = new ArrayList<BlockPos>();
        int wings = 0;
        int rudder = 0;
        for (var pos : BlockPos.betweenClosed(min, max)) {
            var state = level.getBlockState(pos);
            if (state.isAir() || state.is(Blocks.BARRIER)) continue;
            if (state.is(AllBlocks.SAIL.white())) wings++;
            if (state.getBlock() instanceof SymmetricSailBlock) rudder++;
            hull.add(pos.immutable());
        }
        if (hull.size() != 55 || wings != 28 || rudder != 5) {
            throw helper.assertionException("Unexpected plane: blocks=" + hull.size() + ", wings=" + wings + ", rudder=" + rudder);
        }
        if (control) {
            // Wool has the same mass class as the sails but contributes no aerodynamic forces.
            for (var pos : hull) {
                var state = level.getBlockState(pos);
                if (state.is(AllBlocks.SAIL.white()) || state.getBlock() instanceof SymmetricSailBlock) {
                    level.setBlockAndUpdate(pos, Blocks.WOOL.white().defaultBlockState());
                }
            }
        }
        var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, origin.offset(88, 3, 4), hull,
                new BoundingBox3i(min, max)));
        var plot = body.getPlot().getCenterBlock().offset(-88, -3, -4);
        var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(plot.offset(94, 3, 4));
        if (!control) {
            // Recreate the omitted super-glue entity joining the wool pivot to the first panel.
            var pivot = plot.offset(94, 2, 4);
            var glue = new SuperGlueEntity(level, SuperGlueEntity.span(pivot, pivot.east()));
            level.addFreshEntity(glue);
            fixture.onCleanup(() -> {
                if (bearing.getMovedContraption() != null) bearing.getMovedContraption().discard();
                glue.discard();
            });
        }
        var throttle = (AnalogLeverBlockEntity) level.getBlockEntity(plot.offset(93, 1, 4));
        if (throttle.getState() != 11) throw helper.assertionException("Lost saved throttle: " + throttle.getState());
        return new Plane(body, z, (PortableEngineBlockEntity) level.getBlockEntity(plot.offset(92, 3, 4)),
                (EncasedFanBlockEntity) level.getBlockEntity(plot.offset(94, 2, 3)),
                (EncasedFanBlockEntity) level.getBlockEntity(plot.offset(94, 2, 5)),
                (SteeringWheelBlockEntity) level.getBlockEntity(plot.offset(94, 4, 4)), bearing);
    }

    private record Plane(ServerSubLevel body, int z, PortableEngineBlockEntity engine, EncasedFanBlockEntity north,
                         EncasedFanBlockEntity south, SteeringWheelBlockEntity wheel, MechanicalBearingBlockEntity bearing) {
        void launch(double speed) {
            var handle = RigidBodyHandle.of(body);
            handle.teleport(new Vector3d(650, 120, z), new Quaterniond());
            body.updateLastPose();
            body.updateBoundingBox();
            handle.addLinearAndAngularVelocity(new Vector3d(speed, 0, 0).sub(handle.getLinearVelocity(new Vector3d())),
                    handle.getAngularVelocity(new Vector3d()).negate());
        }

        void fuel() {
            launch(0);
            engine.inventory.setItem(0, new ItemStack(Items.COAL));
        }

        void checkDrive(GameTestHelper helper) {
            if (body.isRemoved() || engine.getCurrentBurnTime() <= 0 || !engine.inventory.isEmpty()
                    || !(north.getSpeed() > 0 && north.getSpeed() == south.getSpeed() && body.latestLinearVelocity.x < -0.05)) {
                throw helper.assertionException("Plane from rest: burn=" + engine.getCurrentBurnTime() + ", rpm="
                        + engine.getSpeed() + " -> " + north.getSpeed() + "/" + south.getSpeed() + ", v=" + body.latestLinearVelocity);
            }
        }

        void steer(int degrees) {
            launch(-20);
            wheel.targetAngleToUpdate = degrees;
        }

        double yawRate(GameTestHelper helper, int degrees) {
            var tail = bearing.getMovedContraption();
            if (body.isRemoved() || tail == null || tail.isRemoved() || tail.getContraption().getBlocks().size() != 6
                    || !(Math.abs(wheel.getAngle() - degrees) < 1 && Math.abs(tail.getAngle(1) + degrees) < 5)) {
                throw helper.assertionException("Rudder target=" + degrees + ", wheel=" + wheel.getAngle() + ", bearing="
                        + bearing.getInterpolatedAngle(1) + ", assembly=" + bearing.getLastAssemblyException());
            }
            return body.latestAngularVelocity.y;
        }
    }
}
