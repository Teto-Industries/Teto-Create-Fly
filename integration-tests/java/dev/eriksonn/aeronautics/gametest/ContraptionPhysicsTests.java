package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.CollisionTestDriver;
import com.zurrtum.create.content.contraptions.actors.seat.SeatEntity;
import com.zurrtum.create.content.contraptions.ControlledContraptionEntity;
import com.zurrtum.create.content.contraptions.OrientedContraptionEntity;
import com.zurrtum.create.content.contraptions.mounted.MountedContraption;
import com.zurrtum.create.content.contraptions.IControlContraption.RotationMode;
import com.zurrtum.create.foundation.blockEntity.behaviour.scrollValue.ServerScrollValueBehaviour;
import com.zurrtum.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.KinematicContraption;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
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

    @GameTest(maxTicks = 120)
    public void movingDeckCarriesCargoAndSavesSeatedPlayer(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 193, fixture -> {
            var level = helper.getLevel();
            var base = new BlockPos(193 * 16 + 8, 95, 24);
            var hub = base.above();
            fixture.clearOnCleanup(base.west(2).north(2), hub.east(2).south(2));
            level.setBlockAndUpdate(base, AllBlocks.MECHANICAL_BEARING.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            level.setBlockAndUpdate(hub, Blocks.SLIME_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(hub.west(), AllBlocks.SEAT.red().defaultBlockState());
            level.setBlockAndUpdate(hub.east(), Blocks.ICE.defaultBlockState());

            var worldBearing = (MechanicalBearingBlockEntity) level.getBlockEntity(base);
            var worldRotor = assembleDeck(helper, fixture, worldBearing);
            var worldCargo = collideCargo(helper, fixture, worldRotor, null);
            worldCargo.discard();
            worldRotor.collidingEntities.clear();
            worldBearing.disassemble();

            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, base,
                    List.of(base, hub, hub.west(), hub.east()), new BoundingBox3i(base.west(), hub.east())));
            var pivot = body.getPlot().getCenterBlock();
            var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(pivot);
            var rotor = assembleDeck(helper, fixture, bearing);
            var pose = body.logicalPose();
            checkOrientedCollision(helper, body);
            var parentSlope = slideOnIce(helper, rotor, body, 22.5f, 0);
            var childSlope = slideOnIce(helper, rotor, body, 0, 22.5f);
            var cancelled = slideOnIce(helper, rotor, body, 22.5f, -22.5f);
            var flat = slideOnIce(helper, rotor, body, 0, 0);
            if (Math.abs(childSlope.z) < .001 || parentSlope.distanceTo(childSlope) > 1e-4
                    || cancelled.distanceTo(flat) > 1e-4) {
                throw helper.assertionException("Ice velocities: parent=" + parentSlope + ", child=" + childSlope
                        + ", cancelled=" + cancelled + ", flat=" + flat);
            }
            collideCargo(helper, fixture, rotor, body).discard();
            rotor.collidingEntities.clear();
            pose.orientation().rotationY(Math.PI / 2);
            var cargo = collideCargo(helper, fixture, rotor, body);

            var pilot = helper.makeMockServerPlayerInLevel();
            fixture.onCleanup(() -> {
                var seat = pilot.getVehicle();
                pilot.stopRiding();
                if (seat instanceof SeatEntity) seat.discard();
                level.getServer().getPlayerList().remove(pilot);
            });
            pilot.setPos(pose.transformPosition(Vec3.atCenterOf(pivot.above().west())));
            rotor.addSittingPassenger(pilot, 0);
            rotor.positionRider(pilot);
            Vec3 seated = pilot.position();
            rotor.saveWithoutId(TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess()));
            if (pilot.getVehicle() != rotor || !pilot.position().equals(seated)
                    || seated.distanceTo(pose.transformPosition(Vec3.atCenterOf(pivot.above().west()))) > 2) {
                throw helper.assertionException("Saving moved seated player: " + seated + " -> " + pilot.position());
            }

            // Move the deck onto a slope before snapping the child to a quarter turn.
            var local = pose.transformPositionInverse(cargo.position());
            pose.orientation().rotateX(0.35);
            cargo.setPos(pose.transformPosition(local));
            var center = Vec3.atCenterOf(pivot.above());
            var offset = local.subtract(center);
            var expected = pose.transformPosition(center.add(offset.z, offset.y + 1.0 / 16, -offset.x));
            rotor.setAngle(90);
            // Restoring deck blocks updates mass and reads the authoritative pose back from Rapier.
            dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(level).getPipeline()
                    .teleport(body, pose.position(), pose.orientation());
            bearing.disassemble();
            if (!(pilot.getVehicle() instanceof SeatEntity) || cargo.position().distanceTo(expected) > 0.001) {
                throw helper.assertionException("Deck disassembly: seat=" + pilot.getVehicle()
                        + ", cargo=" + cargo.position() + ", expected=" + expected);
            }
            helper.succeed();
        });
    }

    private static ControlledContraptionEntity assembleDeck(GameTestHelper helper, PhysicsTestChunk fixture,
                                                            MechanicalBearingBlockEntity bearing) {
        bearing.assemble();
        var rotor = bearing.getMovedContraption();
        if (rotor == null) throw helper.assertionException("Deck assembly: " + bearing.getLastAssemblyException());
        fixture.onCleanup(() -> {
            if (!rotor.isRemoved()) rotor.discard();
        });
        if (rotor.getContraption().getSeats().size() != 1 || rotor.getContraption().getBlocks().size() != 3) {
            throw helper.assertionException("Incomplete bearing deck");
        }
        return rotor;
    }

    private static void checkOrientedCollision(GameTestHelper helper, ServerSubLevel body) {
        var level = helper.getLevel();
        var deck = new MountedContraption();
        var tip = BlockPos.ZERO.east(3);
        deck.bounds = new AABB(BlockPos.ZERO).inflate(4);
        deck.getBlocks().put(tip, new StructureBlockInfo(tip, Blocks.STONE.defaultBlockState(), null));
        var child = OrientedContraptionEntity.create(level, deck, Direction.SOUTH);
        child.setPos(Vec3.atBottomCenterOf(body.getPlot().getCenterBlock()));
        child.prevPitch = child.pitch = 45;
        child.prevYaw = child.yaw = 90;
        var pose = body.logicalPose();
        pose.orientation().rotationZ(.35).rotateX(.5);
        body.updateLastPose();
        body.updateBoundingBox();

        // Penetrate only the tip's top face. The resolved box center must be one projected radius above it.
        var top = Vec3.atBottomCenterOf(tip.above());
        var center = pose.transformPosition(child.toGlobalVector(top.add(0, .1, 0), 1));
        var up = pose.transformNormal(child.applyRotation(new Vec3(0, 1, 0), 1));
        var cargo = new ItemEntity(level, center.x, center.y - .125, center.z, new ItemStack(Items.DIAMOND));
        cargo.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(cargo);
        try {
            CollisionTestDriver.collide(child);
            var local = child.toLocalVector(pose.transformPositionInverse(cargo.getBoundingBox().getCenter()), 1);
            var expected = top.add(0, .125 * (Math.abs(up.x) + Math.abs(up.y) + Math.abs(up.z)), 0);
            if (local.distanceTo(expected) > .001) {
                throw helper.assertionException("Oriented tip collision: " + local + " != " + expected);
            }
        } finally {
            cargo.discard();
        }
    }

    private static Vec3 slideOnIce(GameTestHelper helper, ControlledContraptionEntity rotor, ServerSubLevel body,
                                   float parentPitch, float childPitch) {
        rotor.setRotationAxis(childPitch == 0 ? Direction.Axis.Y : Direction.Axis.X);
        rotor.prevAngle = childPitch;
        rotor.setAngle(childPitch);
        var pose = body.logicalPose();
        pose.orientation().rotationX(Math.toRadians(parentPitch));
        body.updateLastPose();
        body.updateBoundingBox();
        var top = pose.transformPosition(rotor.toGlobalVector(new Vec3(1.5, 1, .5), 1));
        var cargo = new ItemEntity(helper.getLevel(), top.x, top.y + .01, top.z, new ItemStack(Items.DIAMOND));
        cargo.setDeltaMovement(0, -.05, 0);
        helper.getLevel().addFreshEntity(cargo);
        try {
            CollisionTestDriver.collide(rotor);
            if (!rotor.collidingEntities.containsKey(cargo)) throw helper.assertionException("Missed ice deck at " + top);
            return cargo.getDeltaMovement();
        } finally {
            rotor.collidingEntities.remove(cargo);
            cargo.discard();
        }
    }

    private static ItemEntity collideCargo(GameTestHelper helper, PhysicsTestChunk fixture,
                                            ControlledContraptionEntity rotor, ServerSubLevel body) {
        var level = helper.getLevel();
        Vec3 start = rotor.getAnchorVec().add(1.5, 1.01, .5);
        if (body != null) {
            body.updateLastPose();
            body.logicalPose().position().add(.25, 0, 0);
            body.updateBoundingBox();
            start = body.logicalPose().transformPosition(start);
        }
        var cargo = new ItemEntity(level, start.x, start.y, start.z, new ItemStack(Items.DIAMOND));
        fixture.onCleanup(cargo::discard);
        cargo.setDeltaMovement(0, -.05, 0);
        level.addFreshEntity(cargo);
        CollisionTestDriver.collide(rotor);
        var shift = cargo.position().subtract(start);
        if (!rotor.collidingEntities.containsKey(cargo) || Math.abs(shift.x - (body == null ? 0 : .25)) > 1e-4
                || Math.abs(shift.z) > 1e-4) {
            throw helper.assertionException("Deck contact at " + start + ": displacement=" + shift);
        }
        // A unit-elastic bounce reflects the velocity relative to the moving surface.
        cargo.setDeltaMovement(-1, 0, 0);
        if (!com.zurrtum.create.content.contraptions.ContraptionCollider.bounceEntity(cargo, new Vec3(1, 0, 0), rotor, 1)
                || Math.abs(cargo.getDeltaMovement().x - (body == null ? 1 : 1.5)) > 1e-4) {
            throw helper.assertionException("Wrong deck bounce " + cargo.getDeltaMovement());
        }
        return cargo;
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
