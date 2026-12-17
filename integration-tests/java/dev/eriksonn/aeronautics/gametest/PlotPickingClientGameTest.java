package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllEntityTypes;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.client.content.kinetics.chainConveyor.ChainConveyorInteractionHandler;
import com.zurrtum.create.client.content.kinetics.chainConveyor.ChainPackageInteractionHandler;
import com.zurrtum.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity;
import com.zurrtum.create.content.kinetics.chainConveyor.ChainConveyorPackage;
import com.zurrtum.create.content.logistics.box.PackageItem;
import com.zurrtum.create.client.content.contraptions.ContraptionHandlerClient;
import com.zurrtum.create.client.content.schematics.client.SchematicAndQuillHandler;
import com.zurrtum.create.client.foundation.block.BigOutlines;
import com.zurrtum.create.client.foundation.utility.RaycastHelper;
import com.zurrtum.create.content.contraptions.ControlledContraptionEntity;
import com.zurrtum.create.content.contraptions.bearing.BearingContraption;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinhelpers.camera.new_camera_types.SableCameraTypes;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.LevelPoseProviderExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.List;

public final class PlotPickingClientGameTest implements FabricClientGameTest {
    private static final BlockPos STAND = new BlockPos(8, -56, 8);

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            Vec3 feet = Vec3.atBottomCenterOf(STAND);
            var plots = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(STAND.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
                return List.of(conveyor(level, 2), conveyor(level, 4));
            });
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.001 && mc.player.onGround()
                    && plots.stream().allMatch(pos -> mc.level.getBlockState(pos).is(AllBlocks.CHAIN_CONVEYOR)));
            context.waitTicks(4);
            context.runOnClient(mc -> {
                mc.player.setXRot(0);
                mc.player.setYRot(0);
                var selection = new SchematicAndQuillHandler();
                selection.firstPos = STAND;
                selection.secondPos = STAND.above(2);
                if (selection.pickSelectionFace(mc.player) != Direction.SOUTH) {
                    throw new AssertionError("Unrelated plot reversed world selection exit face");
                }
                selection.firstPos = selection.secondPos = plots.getLast();
                if (selection.pickSelectionFace(mc.player) != Direction.EAST) {
                    throw new AssertionError("Expected rotated plot selection entry face");
                }
                checkParcel(mc, plots.getLast());
                check(mc, plots.getFirst(), plots.getLast(), 0, 0, Direction.NORTH);
                check(mc, plots.getFirst(), plots.getLast(), Math.PI / 2, 0, Direction.EAST);
                check(mc, plots.getFirst(), plots.getLast(), 0, 0.4, Direction.NORTH);
                checkScaledObstruction(mc, plots.getFirst());
                checkRider(mc, plots.getLast());
            });
            context.waitFor(mc -> mc.level.getBlockEntity(plots.getLast()) instanceof ChainConveyorBlockEntity chain
                    && chain.getLoopingPackages().isEmpty());
        }
    }

    private static void checkParcel(Minecraft mc, BlockPos lift) {
        var chain = (ChainConveyorBlockEntity) mc.level.getBlockEntity(lift);
        var pose = Sable.HELPER.getContaining(mc.level, lift).logicalPose();
        var hit = mc.hitResult;
        try {
            mc.hitResult = null;
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AllItems.PACKAGE_FROGPORT));
            // Aim over the nearer loop into the top of the rotated one.
            Vec3 eye = mc.player.getEyePosition();
            Vec3 aim = pose.transformPosition(Vec3.atBottomCenterOf(lift).add(0, 0.475, 0)).subtract(eye);
            mc.player.setXRot((float) Math.toDegrees(-Math.atan2(aim.y, aim.z)));
            ChainConveyorInteractionHandler.clientTick(mc);
            if (!lift.equals(ChainConveyorInteractionHandler.selectedLift)) {
                throw new AssertionError("Missed rotated chain: " + ChainConveyorInteractionHandler.selectedLift);
            }
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ChainConveyorInteractionHandler.clientTick(mc);
            Vec3 box = pose.transformPosition(chain.getPackagePosition(0, null).subtract(0, 9 / 16.0, 0)).subtract(eye);
            mc.player.setYRot((float) Math.toDegrees(-Math.atan2(box.x, box.z)));
            mc.player.setXRot((float) Math.toDegrees(-Math.atan2(box.y, box.horizontalDistance())));
            if (!ChainPackageInteractionHandler.onUse(mc)) throw new AssertionError("Missed hanging parcel");
        } finally {
            mc.hitResult = hit;
            mc.player.setXRot(0);
            mc.player.setYRot(0);
        }
    }

    private static BlockPos conveyor(ServerLevel level, int distance) {
        BlockPos pos = STAND.above().south(distance);
        level.setBlockAndUpdate(pos, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), new BoundingBox3i(pos, pos));
        if (distance == 4) {
            var chain = (ChainConveyorBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
            chain.addLoopingPackage(new ChainConveyorPackage(0, PackageItem.containing(List.of(new ItemStack(Items.EMERALD)))));
            var pose = body.logicalPose();
            pose.orientation().rotationY(Math.PI / 2);
            SubLevelPhysicsSystem.get(level).getPipeline().teleport(body, pose.position(), pose.orientation());
            body.updateLastPose();
            body.updateBoundingBox();
        }
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        return body.getPlot().getCenterBlock();
    }

    private static void checkScaledObstruction(Minecraft mc, BlockPos near) {
        var provider = (LevelPoseProviderExtension) mc.level;
        var body = Sable.HELPER.getContaining(mc.level, near);
        var worldCell = STAND.above().south(3);
        var eye = mc.player.getEyePosition();
        var pose = new Pose3d(body.logicalPose());
        pose.rotationPoint().set(near.getX() + 0.5, near.getY() + 0.5, near.getZ() + 0.5);
        pose.orientation().identity();
        pose.scale().set(0.4);
        pose.position().set(eye.x, eye.y, eye.z + 2.9);
        provider.sable$pushPoseSupplier(grid -> grid == body ? pose : ((dev.ryanhcode.sable.sublevel.SubLevel) grid).logicalPose());
        try {
            // World entry 2.5 precedes plot entry 2.7 despite the plot's closer center.
            var cells = List.of(near, worldCell);
            var first = RaycastHelper.rayTraceUntil(mc.player, 5, cells::contains);
            if (first == null || !worldCell.equals(first.getPos()) || first.getFacing() != Direction.NORTH) {
                throw new AssertionError("Expected first cell entry, not closest center");
            }
            mc.level.setBlockAndUpdate(worldCell, Blocks.STONE.defaultBlockState());
            mc.level.setBlockAndUpdate(near, Blocks.STONE.defaultBlockState());
            pose.position().set(eye.x, eye.y, eye.z + 2.2);
            var hit = RaycastHelper.rayTraceRange(mc.level, mc.player, 5);
            if (!near.equals(hit.getBlockPos()) || hit.getDirection() != Direction.NORTH
                    || pose.transformPosition(hit.getLocation()).distanceTo(eye.add(0, 0, 2)) > 0.001) {
                throw new AssertionError("Lost scaled solid obstruction: " + hit.getBlockPos() + " at " + hit.getLocation());
            }
        } finally {
            provider.sable$popPoseSupplier();
        }
    }

    private static void checkRider(Minecraft mc, BlockPos far) {
        var rider = mc.player;
        var vehicle = new ArmorStand(mc.level, far.getX(), far.getY(), far.getZ());
        var body = (ClientSubLevel) Sable.HELPER.getContaining(mc.level, far);
        var previousMode = mc.options.getCameraType();
        var previousPose = new Pose3d(body.logicalPose());
        if (!rider.startRiding(vehicle, true, false)) throw new AssertionError("Could not seat rider");
        try {
            mc.options.setCameraType(SableCameraTypes.SUB_LEVEL_VIEW_UNLOCKED);
            rider.setXRot(0);
            rider.setYRot(0);
            Vec3 forward = new Vec3(0, 0, 4);
            var unlocked = RaycastHelper.getTraceTarget(rider, 4, Vec3.ZERO);
            if (unlocked.distanceTo(forward) > 0.001) throw new AssertionError("Unlocked ray: " + unlocked);

            mc.options.setCameraType(SableCameraTypes.SUB_LEVEL_VIEW);
            rider.setYRot(0);
            body.logicalPose().orientation().rotationY(Math.PI / 4);
            body.renderPose(-1); // Invalidate the cached pose for this frame's partial tick.
            Vec3 expected = body.renderPose().transformNormal(forward);
            var locked = RaycastHelper.getTraceTarget(rider, 4, Vec3.ZERO);
            if (locked.distanceTo(expected) > 0.001) throw new AssertionError("Locked ray: " + locked + " vs " + expected);
        } finally {
            rider.stopRiding();
            mc.options.setCameraType(previousMode);
            body.logicalPose().set(previousPose);
            body.renderPose(-1);
            body.renderPose();
        }
    }

    private static void check(Minecraft mc, BlockPos near, BlockPos far, double yaw, double pitch, Direction face) {
        var provider = (LevelPoseProviderExtension) mc.level;
        var body = Sable.HELPER.getContaining(mc.level, near);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(0, 0, 5);
        var pose = new Pose3d(body.logicalPose());
        pose.rotationPoint().set(near.getX() + 0.5, near.getY() + 0.5, near.getZ() + 0.5);
        pose.position().set(eye.x, eye.y, eye.z + 2);
        pose.orientation().rotationY(yaw).rotateX(pitch);
        pose.scale().set(0.4); // local distance 5; must beat world distance 3 and far plot distance 4
        var previous = mc.hitResult;
        provider.sable$pushPoseSupplier(grid -> grid == body ? pose : ((dev.ryanhcode.sable.sublevel.SubLevel) grid).logicalPose());
        try {
            var worldCell = STAND.above().south(3);
            var all = List.of(near, far, worldCell);
            var first = RaycastHelper.rayTraceUntil(mc.player, 5, all::contains);
            var local = RaycastHelper.rayTraceUntil(eye, end, all::contains);
            if (first == null || !near.equals(first.getPos()) || first.getFacing() != face
                    || local == null || !worldCell.equals(local.getPos())) {
                throw new AssertionError("Expected nearest plot " + near + " " + face + " and world-only " + worldCell);
            }
            mc.hitResult = null;
            BigOutlines.pick(mc);
            if (!(mc.hitResult instanceof BlockHitResult hit) || !near.equals(hit.getBlockPos())
                    || hit.getDirection() != (pitch == 0 ? face : Direction.DOWN) || !new AABB(near).inflate(0.50001).contains(hit.getLocation())) {
                throw new AssertionError("Expected clamped local conveyor hit at " + near + " " + face + ", got "
                        + (mc.hitResult instanceof BlockHitResult actual ? actual.getBlockPos() + " " + actual.getDirection()
                        + " " + actual.getLocation() : mc.hitResult));
            }
            var obstruction = new BlockHitResult(pose.transformPositionInverse(eye.add(0, 0, 1)), face, near, false);
            mc.hitResult = obstruction;
            BigOutlines.pick(mc);
            Vec3 target = ContraptionHandlerClient.getRayInputs(mc, mc.player).getSecond();
            if (mc.hitResult != obstruction || Math.abs(target.distanceTo(eye) - 1) > 0.001) {
                throw new AssertionError("Projected obstruction lost: " + mc.hitResult + ", target " + target);
            }
            mc.hitResult = null;
            pickContraptions(mc, near, far, worldCell, eye, end, face);
        } finally {
            provider.sable$popPoseSupplier();
            mc.hitResult = previous;
        }
    }

    private static void pickContraptions(Minecraft mc, BlockPos near, BlockPos far, BlockPos worldCell,
                                          Vec3 eye, Vec3 end, Direction face) {
        var plotEntity = new PickTarget(mc, near);
        var worldEntity = new PickTarget(mc, worldCell);
        plotEntity.setId(-101);
        worldEntity.setId(-102);
        for (var grid : List.of(near, far)) {
            var source = Sable.HELPER.getContaining(mc.level, grid);
            var pose = ((LevelPoseProviderExtension) mc.level).sable$getPose(source);
            var hit = ContraptionHandlerClient.rayTraceContraption(pose.transformPositionInverse(eye),
                    pose.transformPositionInverse(end), plotEntity);
            if (hit == null || !BlockPos.ZERO.equals(hit.getBlockPos()) || hit.getDirection() != face) {
                throw new AssertionError("Wrong contraption hit from " + grid + ": " + hit);
            }
        }
        var loaded = ContraptionHandlerClient.loadedContraptions.get(mc.level);
        loaded.put(plotEntity.getId(), new WeakReference<>(plotEntity));
        loaded.put(worldEntity.getId(), new WeakReference<>(worldEntity));
        try {
            if (!ContraptionHandlerClient.rightClickingOnContraptionsGetsHandledLocally(mc, InteractionHand.MAIN_HAND)
                    || plotEntity.picked != face || worldEntity.picked != null) {
                throw new AssertionError("Expected nearest plot interaction, got " + plotEntity.picked + "/" + worldEntity.picked);
            }
        } finally {
            loaded.remove(plotEntity.getId());
            loaded.remove(worldEntity.getId());
        }
    }

    private static final class PickTarget extends ControlledContraptionEntity {
        private Direction picked;

        PickTarget(Minecraft mc, BlockPos anchor) {
            super(AllEntityTypes.CONTROLLED_CONTRAPTION, mc.level);
            var rotor = new BearingContraption(false, Direction.UP);
            rotor.entity = this;
            rotor.bounds = new AABB(BlockPos.ZERO);
            rotor.getBlocks().put(BlockPos.ZERO, new StructureBlockInfo(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), null));
            setContraption(rotor);
            setPos(anchor.getX(), anchor.getY(), anchor.getZ());
        }

        @Override
        public boolean handlePlayerInteraction(Player player, BlockPos pos, Direction side, InteractionHand hand) {
            if (!BlockPos.ZERO.equals(pos)) throw new AssertionError("Expected contraption-local interaction: " + pos);
            picked = side;
            return false; // Record Create's dispatch without sending packets for a client-only fixture.
        }
    }
}
