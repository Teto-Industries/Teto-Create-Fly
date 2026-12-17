package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.AllBlockEntityTypes;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.catnip.animation.LerpedFloat;
import com.zurrtum.create.content.fluids.tank.FluidTankBlockEntity;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.PlotBlockEntities;
import dev.ryanhcode.sable.sublevel.render.PlotEntityCandidates;
import dev.ryanhcode.sable.sublevel.render.SubLevelBatchedTerrainRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Sample complete frames of the locked, rotated airship. Local edits keep the same client chunk alive. */
final class PlotEntityPassTest implements PlotBlockEntities.Observer {
    private static final int BREAKER = -971;
    private static PlotEntityPassTest sampling;
    private final ClientSubLevel body;
    private final BlockPos tank, shaft, lamp, slot;
    private final String shadows = System.getProperty("teto.beShadows", "false");
    private final Set<Event> remaining = new HashSet<>();
    private boolean started;
    private final Matrix4f parent = new Matrix4f();

    private record Event(boolean shadow, boolean submission, BlockPos pos, BlockEntityType<?> type) {}

    private PlotEntityPassTest(ClientSubLevel body, BlockPos plot) {
        this.body = body;
        tank = plot.above(48);
        shaft = plot.offset(10, 4, 3);
        lamp = plot.offset(1, 5, 4);
        slot = plot.offset(3, 5, 4);
    }

    static void check(ClientGameTestContext context, UUID id, BlockPos plot) {
        var test = context.computeOnClient(client -> new PlotEntityPassTest(
                (ClientSubLevel) SubLevelContainer.getContainer(client.level).getSubLevel(id), plot));
        context.runOnClient(client -> {
            var level = client.level;
            level.setBlockAndUpdate(test.tank, AllBlocks.FLUID_TANK.defaultBlockState());
            var tank = (FluidTankBlockEntity) level.getBlockEntity(test.tank);
            var inventory = tank.getTankInventory();
            inventory.setFluid(new FluidStack(Fluids.WATER, inventory.getMaxAmountPerStack()));
            tank.setFluidLevel(LerpedFloat.linear().startWithValue(1));
            level.destroyBlockProgress(BREAKER, test.shaft, 6);
            level.setBlockAndUpdate(test.lamp, Blocks.ENDER_CHEST.defaultBlockState());
            level.setBlockAndUpdate(test.slot, Blocks.CHEST.defaultBlockState());
        });
        try {
            test.frame(context, "warm", BlockEntityTypes.CHEST);
            context.runOnClient(client -> client.level.setBlockAndUpdate(test.slot, Blocks.TRAPPED_CHEST.defaultBlockState()));
            test.frame(context, "replace", BlockEntityTypes.TRAPPED_CHEST);
            context.runOnClient(client -> client.level.setBlockAndUpdate(test.slot, Blocks.AIR.defaultBlockState()));
            test.frame(context, "remove", null);
            context.runOnClient(client -> client.level.setBlockAndUpdate(test.slot, Blocks.CHEST.defaultBlockState()));
            test.frame(context, "re-add", BlockEntityTypes.CHEST);
            context.runOnClient(client -> {
                var dispatcher = client.getBlockEntityRenderDispatcher();
                var chunk = (PlotEntityCandidates.Owner) client.level.getChunkAt(test.slot);
                var warm = chunk.sable$candidates(dispatcher);
                dispatcher.onResourceManagerReload(client.getResourceManager());
                if (warm.current()) throw new AssertionError("Renderer reload retained BE index");
            });
            test.frame(context, "renderer-reload", BlockEntityTypes.CHEST);
        } finally {
            context.runOnClient(client -> {
                PlotBlockEntities.observe(null);
                sampling = null;
                client.level.destroyBlockProgress(BREAKER, test.shaft, -1);
                for (var pos : Set.of(test.tank, test.lamp, test.slot)) {
                    client.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                }
            });
        }
    }

    private void frame(ClientGameTestContext context, String stage, BlockEntityType<?> slotType) {
        context.runOnClient(client -> {
            expect(tank, AllBlockEntityTypes.FLUID_TANK);
            expect(shaft, AllBlockEntityTypes.BRACKETED_KINETIC);
            expect(lamp, BlockEntityTypes.ENDER_CHEST);
            if (slotType != null) expect(slot, slotType);
            started = false;
            sampling = this;
        });
        context.waitFor(client -> sampling == null);
        context.runOnClient(client -> {
            for (var be : instanced) {
                var stats = VisualizationManagerImpl.sceneStats(body.getLevel(), be);
                if (!stats.active() || !stats.skip()) throw new AssertionError(stage + " missing visual: " + be);
            }
            instanced.clear();
            if (!remaining.isEmpty()) throw new AssertionError(stage + " missing BE events: " + remaining);
            System.out.println("TETO_GPU plotBE frame=" + stage + " shadows=" + shadows);
        });
    }

    private final java.util.List<BlockEntity> instanced = new java.util.ArrayList<>();

    private void expect(BlockPos pos, BlockEntityType<?> type) {
        var level = body.getLevel();
        var be = level.getBlockEntity(pos);
        if (be == null || be.getType() != type) throw new AssertionError("Missing fixture at " + pos);
        boolean chest = pos.equals(lamp) || pos.equals(slot);
        if (chest && VisualizationManagerImpl.get(level) != null) {
            // Ownership commits at extraction, after this frame's fixture mutation.
            // The observer rejects duplicate BER events; check admission at END_MAIN.
            instanced.add(be);
        } else {
            remaining.add(new Event(false, false, pos, type));
            remaining.add(new Event(false, true, pos, type));
        }
        if (shadows.equals("false")) return;
        // Iris extracts inside the gate, then filters states by emission before submission.
        remaining.add(new Event(true, false, pos, type));
        if (shadows.equals("true") || pos.equals(lamp)) remaining.add(new Event(true, true, pos, type));
    }

    static void endFrame() {
        if (sampling == null) return;
        if (!sampling.started) {
            sampling.started = true;
            PlotBlockEntities.observe(sampling);
        } else {
            PlotBlockEntities.observe(null);
            sampling = null;
        }
    }

    private boolean watched(BlockPos pos) {
        return pos.equals(slot) || pos.equals(tank) || pos.equals(shaft) || pos.equals(lamp);
    }

    private void record(boolean shadow, boolean submission, BlockEntityRenderState state) {
        var event = new Event(shadow, submission, state.blockPos, state.blockEntityType);
        if (!remaining.remove(event)) throw new AssertionError("Unexpected or duplicate BE event: " + event);
    }

    @Override
    public void extracted(boolean shadow, BlockEntity entity, BlockEntityRenderState state, boolean offScreen) {
        var pos = entity.getBlockPos();
        if (!watched(pos)) return;
        var client = Minecraft.getInstance();
        if (entity != client.level.getBlockEntity(pos) || !pos.equals(state.blockPos)) {
            throw new AssertionError("Stale plot BE: " + pos);
        }
        if (pos.equals(tank)) {
            var bounds = SubLevelBatchedTerrainRenderer.sectionBounds(body.renderPose(), ChunkPos.containing(pos), pos.getY() & ~15);
            if (!offScreen || client.gameRenderer.mainCamera().getCullFrustum().isVisible(bounds.inflate(1))) {
                throw new AssertionError("Tank must bypass section frustum: " + bounds);
            }
        }
        record(shadow, false, state);
    }

    @Override
    public void translating(boolean shadow, BlockEntityRenderState state, PoseStack.Pose pose) {
        if (watched(state.blockPos)) parent.set(pose.pose());
    }

    @Override
    public void submitting(boolean shadow, BlockEntityRenderState state, PoseStack.Pose pose) {
        var pos = state.blockPos;
        if (!watched(pos)) return;
        record(shadow, true, state);
        var eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
        var expected = body.renderPose().transformPosition(Vec3.atLowerCornerOf(pos)).subtract(eye);
        // Iris starts the stack with its light view. Check in camera-relative
        // space, including the overlay, independently of the shadow projection.
        var matrix = parent.invert().mul(pose.pose());
        if (expected.distanceToSqr(matrix.m30(), matrix.m31(), matrix.m32()) > 1e-6) {
            throw new AssertionError("Wrong camera-relative BE transform at " + pos + ": " + matrix + " expected " + expected);
        }
        var cracks = state.breakProgress;
        if (pos.equals(shaft) ? cracks == null || cracks.progress() != 6 || !matrix.equals(cracks.cameraPose().pose(), 1e-5f)
                : cracks != null) throw new AssertionError("Wrong plot BE cracks at " + pos);
    }
}
