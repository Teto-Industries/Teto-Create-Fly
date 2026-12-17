package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.catnip.math.AngleHelper;
import com.zurrtum.create.client.catnip.outliner.ChasingAABBOutline;
import com.zurrtum.create.client.content.kinetics.belt.BeltRenderer.BeltRenderState;
import com.zurrtum.create.client.content.logistics.depot.DepotRenderer;
import com.zurrtum.create.client.content.processing.basin.BasinRenderer.BasinRenderState;
import com.zurrtum.create.client.content.processing.burner.BlazeBurnerRenderer;
import com.zurrtum.create.client.foundation.blockEntity.behaviour.ValueBox;
import com.zurrtum.create.client.foundation.blockEntity.renderer.LinkBlockEntityRenderer.LinkBlockEntityRenderState;
import com.zurrtum.create.client.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.transport.TransportedItemStack;
import com.zurrtum.create.content.processing.basin.BasinBlockEntity;
import com.zurrtum.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.zurrtum.create.foundation.blockEntity.behaviour.filtering.ServerFilteringBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.PlotBlockEntities;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.List;

public final class PlotCameraClientGameTest implements FabricClientGameTest {
    private static final BlockPos SITE = new BlockPos(8, 24, 8);

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var feet = Vec3.atBottomCenterOf(SITE.south(5));
            var plot = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(SITE.south(5).below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
                level.setBlockAndUpdate(SITE, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(SITE.above(), AllBlocks.REDSTONE_LINK.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.UP));
                level.setBlockAndUpdate(SITE.east(), AllBlocks.BASIN.defaultBlockState());
                level.setBlockAndUpdate(SITE.west(), AllBlocks.DEPOT.defaultBlockState());
                var body = SubLevelAssemblyHelper.assembleBlocks(level, SITE,
                        List.of(SITE, SITE.above(), SITE.east(), SITE.west()), new BoundingBox3i(SITE.west(), SITE.east().above()));
                var pose = body.logicalPose();
                pose.orientation().rotationY(Math.PI / 2).rotateX(0.55);
                SubLevelPhysicsSystem.get(level).getPipeline().teleport(body, pose.position(), pose.orientation());
                body.updateLastPose();
                body.updateBoundingBox();
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.01
                    && mc.level.getBlockEntity(plot.east()) instanceof BasinBlockEntity);
            context.runOnClient(mc -> {
                mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SITE));
            });
            context.waitTicks(16);
            context.runOnClient(mc -> {
                var body = (ClientSubLevel) Sable.HELPER.getContaining(mc.level, plot);
                if (Math.abs(body.logicalPose().orientation().y()) < 0.5) throw new AssertionError("Fixture lost yaw");
                checkRenderPass(mc, body, plot);
                checkBurner(mc, SITE, mc.player.getEyePosition());
                checkBurner(mc, plot, body.logicalPose().transformPositionInverse(mc.player.getEyePosition()));
                checkOutlines(mc, body, plot);
            });
        }
    }

    private static void checkRenderPass(Minecraft mc, ClientSubLevel body, BlockPos plot) {
        var camera = mc.gameRenderer.mainCamera();
        var local = body.renderPose(1).transformPositionInverse(camera.position());
        // Sample a full BER pass without changing main-pass Flywheel ownership. Supply a loaded controller
        // for this frame only so the belt inventory can't move between setup and extraction.
        var pos = plot.south();
        mc.level.setBlockAndUpdate(pos, AllBlocks.BELT.defaultBlockState());
        try {
            var belt = (BeltBlockEntity) mc.level.getBlockEntity(pos);
            belt.setController(pos);
            belt.beltLength = 2;
            belt.getInventory().getTransportedItems().add(new TransportedItemStack(new ItemStack(Items.POTION, 4)));
            var basin = (BasinBlockEntity) mc.level.getBlockEntity(plot.east());
            var filter = basin.getBehaviour(ServerFilteringBehaviour.TYPE);
            if (!filter.setFilter(new ItemStack(Items.DIAMOND))) throw new AssertionError("Invalid recipe filter");
            var pass = new PlotBlockEntities(true);
            var frame = new LevelRenderState();
            frame.cameraRenderState.pos = camera.position();
            pass.collect(camera, 1, camera.getCullFrustum(), frame);
            var states = frame.blockEntityRenderStates;
            if (states.stream().noneMatch(s -> s instanceof BeltRenderState b && local.distanceToSqr(b.camera) < 1e-8
                    && b.items != null && b.items.length == 1)) throw new AssertionError("Belt billboard/stack camera: " + states);
            if (states.stream().noneMatch(s -> s instanceof BasinRenderState b && b.filter != null))
                throw new AssertionError("Nearby basin filter culled: " + filter.getFilter() + ", states=" + states);
            if (states.stream().noneMatch(s -> s instanceof LinkBlockEntityRenderState l && l.link != null))
                throw new AssertionError("Nearby link frequencies culled");
            var depot = states.stream().filter(s -> s instanceof DepotRenderer.DepotRenderState).findFirst().orElseThrow();
            var center = Vec3.atCenterOf(depot.blockPos);
            var expected = billboard(Vec3.atCenterOf(SITE), Vec3.atCenterOf(SITE).add(local.subtract(center)));
            var actual = new Matrix4f();
            pass.submit(mc.getBlockEntityRenderDispatcher(), depot, new PoseStack(), null, frame.cameraRenderState, args -> {
                actual.set(billboard(center, frame.cameraRenderState.pos));
                return null;
            });
            if (!actual.equals(expected, 0.0001f) || !camera.position().equals(frame.cameraRenderState.pos))
                throw new AssertionError("Depot billboard used a world or double-projected camera");
            checkScaledCutoffs(mc, body, basin);
        } finally {
            mc.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }

    private static void checkScaledCutoffs(Minecraft mc, ClientSubLevel body, BasinBlockEntity basin) {
        var camera = mc.gameRenderer.mainCamera();
        var pose = body.logicalPose();
        var saved = new Pose3d(pose);
        var hit = mc.hitResult;
        var pos = basin.getBlockPos();
        var center = Vec3.atCenterOf(pos);
        var forward = Vec3.atCenterOf(SITE).subtract(camera.position()).normalize();
        try {
            pose.scale().set(0.4);
            for (int distance : new int[]{5, 11}) {
                var target = camera.position().add(forward.scale(distance));
                var shift = target.subtract(pose.transformPosition(center));
                pose.position().add(shift.x, shift.y, shift.z);
                body.renderPose(0); // Invalidate the cached end-of-tick pose between samples.
                var frame = new LevelRenderState();
                frame.cameraRenderState.pos = camera.position();
                new PlotBlockEntities(true).collect(camera, 1, camera.getCullFrustum(), frame);
                var states = frame.blockEntityRenderStates;
                var belt = states.stream().filter(BeltRenderState.class::isInstance).map(BeltRenderState.class::cast)
                        .findFirst().orElseThrow();
                var eye = belt.camera;
                if (pose.transformPosition(eye).distanceTo(camera.position()) > 1e-5
                        || Math.abs(eye.distanceTo(center) - distance) > 1e-5)
                    throw new AssertionError("Scaled belt camera lost local billboard or physical stack distance");
                // An empty basin outside the filter cutoff emits no state at all. Inspect extraction directly.
                var renderer = mc.getBlockEntityRenderDispatcher().<BasinBlockEntity, BasinRenderState>getRenderer(basin);
                var state = renderer.createRenderState();
                renderer.extractRenderState(basin, state, 1, eye, null);
                if ((state.filter != null) != (distance < 10))
                    throw new AssertionError("Scaled basin/filter cutoff at " + distance + " blocks");
                for (int offset : new int[]{100, 200}) {
                    var label = pos.east(offset);
                    mc.hitResult = new BlockHitResult(Vec3.atCenterOf(label), Direction.UP, label, false);
                    var name = SmartBlockEntityRenderer.getNameplateRenderState(basin, label, eye, Component.empty(), 0, 0);
                    if ((name != null) != (offset == 100)) throw new AssertionError("Scaled nameplate cutoff: " + offset);
                }
            }
        } finally {
            mc.hitResult = hit;
            pose.set(saved);
            body.renderPose(0);
            body.renderPose(1);
        }
    }

    private static Matrix4f billboard(Vec3 center, Vec3 eye) {
        var result = new Matrix4f();
        var item = new ItemStackRenderState() {
            @Override
            public void submit(PoseStack stack, SubmitNodeCollector queue, int light, int overlay, int seed) {
                result.set(stack.last().pose());
            }
        };
        DepotRenderer.renderItem(null, new PoseStack(), 0, item, 0, true, false, 0, null, center, eye, false);
        return result;
    }

    private static void checkBurner(Minecraft mc, BlockPos pos, Vec3 eye) {
        var burner = new BlazeBurnerBlockEntity(pos, AllBlocks.BLAZE_BURNER.defaultBlockState());
        burner.setLevel(mc.level);
        BlazeBurnerRenderer.tickAnimation(burner);
        var delta = eye.subtract(Vec3.atCenterOf(pos));
        float expected = AngleHelper.deg(-Mth.atan2(delta.z, delta.x)) - 90;
        if (Math.abs(AngleHelper.getShortestAngleDiff(expected, burner.headAngle.getChaseTarget())) > 0.01f)
            throw new AssertionError("Burner not looking at eye in its own grid");
    }

    private static void checkOutlines(Minecraft mc, ClientSubLevel body, BlockPos plot) {
        var outline = new ChasingAABBOutline(new AABB(SITE));
        outline.target(new AABB(SITE.east(100)));
        outline.tick();
        if (!outline.getBounds().equals(new AABB(SITE.east(50)))) throw new AssertionError("Short lerp snapped");
        outline.target(new AABB(plot));
        outline.tick();
        if (!outline.getBounds().equals(new AABB(plot))) throw new AssertionError("Interpolated between grids");

        var camera = mc.gameRenderer.mainCamera().position();
        var submitted = new Matrix4f();
        var box = new ValueBox(Component.empty(), new AABB(BlockPos.ZERO), plot) {
            @Override
            public void submitContents(Minecraft client, PoseStack stack, SubmitNodeCollector queue, int color) {
                submitted.set(stack.last().pose());
            }
        };
        box.passive(true);
        var saved = new Pose3d(body.logicalPose());
        try {
            body.logicalPose().orientation().rotateX(0.7);
            body.logicalPose().scale().set(1.5);
            var pose = new Pose3d();
            body.interpolateRenderPose(0.375f, pose);
            var origin = pose.transformPosition(Vec3.atLowerCornerOf(plot)).subtract(camera);
            var expected = new Matrix4f().translation(origin.toVector3f()).rotate(new Quaternionf(pose.orientation()))
                    .scale((float) pose.scale().x(), (float) pose.scale().y(), (float) pose.scale().z()).scale(-1 / 64f);
            box.submit(mc, new PoseStack(), null, camera, 0.375f);
            if (!submitted.equals(expected, 0.00001f)) throw new AssertionError("Value box did not receive exactly one pose");
        } finally {
            body.logicalPose().set(saved);
            body.renderPose(1);
        }
    }
}
