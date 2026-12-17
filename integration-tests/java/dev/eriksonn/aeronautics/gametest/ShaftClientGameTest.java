package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllBlockEntityTypes;
import com.zurrtum.create.client.flywheel.api.instance.Instance;
import com.zurrtum.create.client.flywheel.api.visual.BlockEntityVisual;
import com.zurrtum.create.client.flywheel.api.visual.LightUpdatedVisual;
import com.zurrtum.create.client.flywheel.api.visualization.SceneProvider;
import com.zurrtum.create.client.flywheel.impl.visualization.storage.Action;
import com.zurrtum.create.client.flywheel.impl.visualization.storage.BlockEntityStorage;
import com.zurrtum.create.client.flywheel.impl.visualization.storage.Transaction;
import com.zurrtum.create.client.flywheel.api.visualization.BlockEntityVisualizer;
import com.zurrtum.create.client.flywheel.api.visualization.VisualizationContext;
import com.zurrtum.create.client.flywheel.api.visualization.VisualizerRegistry;
import com.zurrtum.create.content.kinetics.simpleRelays.BracketedKineticBlockEntity;
import com.zurrtum.create.client.flywheel.api.backend.BackendManager;
import com.zurrtum.create.client.flywheel.backend.Backends;
import com.zurrtum.create.client.flywheel.backend.compile.ContextShader;
import com.zurrtum.create.client.flywheel.backend.compile.IndirectPrograms;
import com.zurrtum.create.client.flywheel.backend.compile.InstancingPrograms;
import com.zurrtum.create.client.flywheel.backend.compile.PipelineCompiler;
import com.zurrtum.create.client.flywheel.lib.material.CutoutShaders;
import com.zurrtum.create.client.flywheel.lib.material.FogShaders;
import com.zurrtum.create.client.flywheel.lib.material.LightShaders;
import com.zurrtum.create.client.flywheel.lib.material.SimpleMaterial;
import com.zurrtum.create.client.flywheel.backend.engine.InstanceHandleImpl;
import com.zurrtum.create.client.flywheel.backend.engine.embed.EmbeddedEnvironment;
import com.zurrtum.create.client.flywheel.backend.engine.embed.EnvironmentStorage;
import com.zurrtum.create.client.flywheel.backend.engine.indirect.BufferBindings;
import com.zurrtum.create.client.flywheel.backend.engine.indirect.DepthPyramid;
import com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl;
import com.zurrtum.create.client.flywheel.backend.gl.GlStateTracker;
import com.zurrtum.create.client.flywheel.lib.util.ShadersModHelper;
import com.zurrtum.create.client.foundation.render.AllInstanceTypes;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL46;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public final class ShaftClientGameTest implements FabricClientGameTest {
    private static final BlockPos HUB = new BlockPos(8, 24, 8);
    private static final BlockPos VIEW = HUB.south(10).below(4);
    private static final List<BlockPos> ROWS = List.of(HUB.above(), HUB.below());

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            Vec3 feet = Vec3.atBottomCenterOf(VIEW);
            var plot = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(VIEW.below(), Blocks.STONE.defaultBlockState());
                var player = server.getPlayerList().getPlayers().getFirst();
                player.setGameMode(GameType.SPECTATOR); // no hand or hotbar over edge pixels
                player.teleportTo(feet.x, feet.y, feet.z);
                // More than one 32-instance page, even without the moving row.
                for (var row : ROWS) {
                    for (int x = -17; x <= 17; x++) {
                        level.setBlockAndUpdate(row.east(x), AllBlocks.SHAFT.defaultBlockState()
                                .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
                    }
                    var motor = row.west(18);
                    level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                            .setValue(BlockStateProperties.FACING, Direction.EAST));
                    ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(32);
                }
                var from = HUB.above().west(18);
                var to = HUB.above().east(17);
                var body = SubLevelAssemblyHelper.assembleBlocks(level, HUB.above(),
                        BlockPos.betweenClosedStream(from, to).map(BlockPos::immutable).toList(), new BoundingBox3i(from, to));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.01
                    && mc.level.getBlockEntity(plot) instanceof KineticBlockEntity upper && upper.getSpeed() != 0
                    && mc.level.getBlockEntity(HUB.below()) instanceof KineticBlockEntity lower && lower.getSpeed() != 0);
            context.waitTicks(55);
            context.runOnClient(mc -> {
                boolean shaders = ShadersModHelper.isShaderPackInUse();
                boolean instancing = Boolean.getBoolean("teto.instancing");
                var expected = instancing ? Backends.INSTANCING : Backends.INDIRECT;
                if (BackendManager.currentBackend() != (shaders ? BackendManager.offBackend() : expected)) {
                    throw new AssertionError("Unexpected Flywheel backend");
                }
                if (!shaders && Boolean.getBoolean("teto.gpu")) checkShaders(instancing);
                if (!shaders) {
                    var engine = VisualizationManagerImpl.getOrThrow(mc.level).getEngineImpl();
                    var embedding = new EmbeddedEnvironment(engine, BlockPos.ZERO);
                    var pose = edgePose(5.9f);
                    embedding.transforms(pose, pose.normal(new org.joml.Matrix3f()));
                    var sphere = new org.joml.Vector4f(0, 0, 0, 1);
                    embedding.projectSphere(sphere);
                    if (sphere.x - sphere.w > 4 || Math.abs(sphere.w - 2) > 1e-5) throw new AssertionError(sphere);
                }
                if (!shaders && !instancing) {
                    checkDrawCountBinding();
                    checkReduction();
                }
                System.out.println("TETO_SHAFT backend=" + (shaders ? "shaders" : instancing ? "flywheel:instancing" : "flywheel:indirect"));
            });
            int frame = 0;
            for (var target : List.of(HUB, HUB.east(11), HUB.east(20), HUB.west(11), HUB.west(20),
                    HUB.above(5), HUB.below(4), HUB)) {
                context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target)));
                context.waitTicks(8);
                var projection = context.computeOnClient(mc -> {
                    var camera = mc.gameRenderer.mainCamera();
                    return camera.getViewRotationProjectionMatrix(new Matrix4f()).translate(camera.position().reverse().toVector3f());
                });
                checkRows(context.takeScreenshot("shafts-" + frame++), projection);
            }
            if (context.computeOnClient(c -> BackendManager.isBackendOn())) checkFactoryFailure(context, plot);
        }
    }

    private static void checkFactoryFailure(ClientGameTestContext context, BlockPos plot) {
        var type = AllBlockEntityTypes.BRACKETED_KINETIC;
        var original = VisualizerRegistry.getVisualizer(type);
        var manager = context.computeOnClient(c -> VisualizationManagerImpl.getOrThrow(c.level));
        var storage = manager.blockEntities().getStorage();
        var stationary = context.computeOnClient(c -> storage.visualAtPos(HUB.below().asLong()));
        var factory = new BlockEntityVisualizer<BracketedKineticBlockEntity>() {
            int attempts;
            Instance allocated;

            @Override
            public BlockEntityVisual<? super BracketedKineticBlockEntity> createVisual(VisualizationContext ctx,
                    BracketedKineticBlockEntity be, float tick) {
                if (!be.getBlockPos().equals(plot)) return original.createVisual(ctx, be, tick);
                attempts++;
                var child = ctx.createEmbedding(ctx.renderOrigin());
                original.createVisual(child, be, tick).collectCrumblingInstances(i -> allocated = i);
                throw new IllegalStateException("Intentional plot factory failure after allocation");
            }

            @Override
            public boolean skipVanillaRender(BracketedKineticBlockEntity be) {
                return original.skipVanillaRender(be);
            }
        };
        try {
            context.runOnClient(c -> {
                VisualizerRegistry.setVisualizer(type, factory);
                manager.blockEntities().queueRemove(c.level.getBlockEntity(plot));
            });
            context.waitTicks(8);
            var projection = context.computeOnClient(c -> {
                if (manager != VisualizationManagerImpl.get(c.level) || stationary == null
                        || stationary != storage.visualAtPos(HUB.below().asLong()) || storage.visualAtPos(plot.asLong()) != null
                        || factory.attempts != 1 || factory.allocated == null
                        || !(((InstanceHandleImpl<?>) factory.allocated.handle()).state instanceof InstanceHandleImpl.Deleted<?>)
                        || manager.getEngineImpl().environmentStorage().size() != 1) {
                    throw new AssertionError("Factory failure escaped isolation, attempts=" + factory.attempts);
                }
                var camera = c.gameRenderer.mainCamera();
                return camera.getViewRotationProjectionMatrix(new Matrix4f()).translate(camera.position().reverse().toVector3f());
            });
            checkRows(context.takeScreenshot("shafts-factory-failure"), projection);
            context.runOnClient(c -> checkCallbackFailures(c.level, plot, manager.getEngineImpl().createVisualizationContext()));
        } finally {
            context.runOnClient(c -> VisualizerRegistry.setVisualizer(type, original));
        }
    }

    private static void checkCallbackFailures(net.minecraft.client.multiplayer.ClientLevel level, BlockPos plot,
                                              VisualizationContext root) {
        var chunk = net.minecraft.world.level.ChunkPos.containing(plot);
        var generation = java.util.UUID.randomUUID();
        var target = level.getBlockEntity(plot);
        var neighbor = level.getBlockEntity(plot.east());
        var provider = new SceneProvider() {
            public boolean contains(net.minecraft.world.level.Level l, BlockPos pos) { return true; }
            public boolean fallbackActive() { return false; }
            public List<Scene> capture(net.minecraft.client.multiplayer.ClientLevel l, Vec3 eye, float sky) {
                return List.of(new Scene(1, generation, plot, chunk, sky, true, new org.joml.Matrix4d(),
                        chunk, chunk, List.of(chunk.pack()), List.of(target, neighbor)));
            }
        };
        for (String phase : List.of("update", "relight", "skip")) {
            var storage = new BlockEntityStorage(provider);
            class Probe implements BlockEntityVisual<BracketedKineticBlockEntity>, LightUpdatedVisual {
                boolean armed;
                int deletes;
                void check(String call) {
                    if (armed && phase.equals(call)) throw new IllegalStateException("Intentional plot " + call);
                }
                public void update(float tick) { check("update"); }
                public void updateLight(float tick) { check("relight"); }
                public void setSectionCollector(SectionCollector collector) {}
                public void collectCrumblingInstances(java.util.function.Consumer<Instance> consumer) {}
                public void delete() { deletes++; }
            }
            var probe = new Probe();
            var factory = new BlockEntityVisualizer<BracketedKineticBlockEntity>() {
                int attempts;
                public BlockEntityVisual<BracketedKineticBlockEntity> createVisual(VisualizationContext ctx,
                        BracketedKineticBlockEntity be, float tick) {
                    if (be != target) return new Probe();
                    attempts++;
                    return probe;
                }
                public boolean skipVanillaRender(BracketedKineticBlockEntity be) {
                    if (be == target) probe.check("skip");
                    return true;
                }
            };
            VisualizerRegistry.setVisualizer(AllBlockEntityTypes.BRACKETED_KINETIC, factory);
            try {
                storage.prepare(root, provider.capture(level, Vec3.ZERO, 1), 0);
                probe.armed = true;
                storage.defer(new Transaction<>(target, Action.UPDATE));
                for (int frame = 0; frame < 2; frame++) {
                    var owned = storage.prepare(root, provider.capture(level, Vec3.ZERO, 0), 0);
                    if (owned.size() != 1 || !Boolean.TRUE.equals(owned.get(neighbor)) || probe.deletes != 1
                            || factory.attempts != 1 || storage.visualAtPos(plot.asLong()) != null
                            || storage.stats(target, 0).members() != 1) throw new AssertionError(phase);
                }
            } finally {
                storage.invalidate();
            }
        }
    }

    private static void checkShaders(boolean instancing) {
        int count = 0;
        try (var ignored = GlStateTracker.getRestoreState()) {
            var type = AllInstanceTypes.ROTATING;
            for (var context : ContextShader.values()) {
                for (var oit : PipelineCompiler.OitMode.values()) {
                    for (var light : List.of(LightShaders.FLAT, LightShaders.SMOOTH, LightShaders.SMOOTH_WHEN_EMBEDDED)) {
                        for (var fog : List.of(FogShaders.NONE, FogShaders.LINEAR, FogShaders.LINEAR_FADE)) {
                            for (var cutout : List.of(CutoutShaders.OFF, CutoutShaders.HALF)) {
                                var material = SimpleMaterial.builder().light(light).fog(fog).cutout(cutout).build();
                                var program = instancing ? InstancingPrograms.get().get(type, context, material, oit)
                                        : IndirectPrograms.get().getIndirectProgram(type, context, material, oit);
                                if (program == null) throw new AssertionError("Missing " + context + " / " + oit);
                                count++;
                            }
                        }
                    }
                }
            }
            var fullscreen = instancing ? InstancingPrograms.get().oitPrograms() : IndirectPrograms.get().oitPrograms();
            fullscreen.getOitDepthProgram();
            fullscreen.getOitCompositeProgram();
            if (!instancing) IndirectPrograms.get().getCullingProgram(type);
        }
        System.out.println("TETO_SHAFT shader combinations=" + count);
    }

    private static void checkDrawCountBinding() {
        var caps = org.lwjgl.opengl.GL.getCapabilities();
        if (!caps.OpenGL46 && !caps.GL_ARB_indirect_parameters) return;
        int previous = GL46.glGetInteger(GL46.GL_PARAMETER_BUFFER_BINDING);
        int counts = GL46.glCreateBuffers();
        try {
            GL46.glNamedBufferData(counts, new int[]{0}, GL46.GL_STATIC_DRAW);
            GL46.glBindBuffer(GL46.GL_PARAMETER_BUFFER, counts);
            try (var ignored = GlStateTracker.suspendDrawCount()) {
                if (GL46.glGetInteger(GL46.GL_PARAMETER_BUFFER_BINDING) != 0) {
                    throw new AssertionError("Inherited a foreign indirect draw count");
                }
            }
            if (GL46.glGetInteger(GL46.GL_PARAMETER_BUFFER_BINDING) != counts) {
                throw new AssertionError("Lost the previous renderer's draw count");
            }
        } finally {
            GL46.glBindBuffer(GL46.GL_PARAMETER_BUFFER, previous);
            GL46.glDeleteBuffers(counts);
        }
    }

    // A sky-only view can pass even if the backend never rejects an occluded sphere.
    // Force a mixed tile and a solid control through both compute passes and the second batch of mips.
    private static void checkReduction() {
        var pyramid = new DepthPyramid(IndirectPrograms.get());
        var target = new TextureTarget("Shaft occlusion test", 300, 160, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        try (var ignored = GlStateTracker.getRestoreState()) {
            int depth = ((GlTexture) target.getDepthTexture()).glId();
            GL46.glClearTexImage(depth, 0, GL46.GL_DEPTH_COMPONENT, GL46.GL_FLOAT, new float[]{0.75f});
            GL46.glClearTexSubImage(depth, 0, 73, 51, 0, 1, 1, 1, GL46.GL_DEPTH_COMPONENT, GL46.GL_FLOAT, new float[]{0.125f});
            pyramid.generate(target);
            checkCull(pyramid);
            GL46.glMemoryBarrier(GL46.GL_TEXTURE_UPDATE_BARRIER_BIT);
            float[] tiles = new float[2]; // 256 x 128 at mip zero, 2 x 1 at mip seven
            GL46.glGetTextureImage(pyramid.pyramidTextureId, 7, GL46.GL_RED, GL46.GL_FLOAT, tiles);
            if (tiles[0] != 0.125f || tiles[1] != 0.75f) {
                throw new AssertionError("Expected farthest depth per tile, got " + tiles[0] + ", " + tiles[1]);
            }
        } finally {
            pyramid.delete();
            target.destroyBuffers();
        }
    }

    private static void checkCull(DepthPyramid pyramid) {
        var projection = new Matrix4f().m22(0).m23(-1).m32(1).m33(0);
        var bobbed = new Matrix4f(projection).translate(0.04f, 0, 0).rotateZ(0.03f);
        if (!DepthPyramid.supportsProjection(projection) || DepthPyramid.supportsProjection(bobbed)
                || DepthPyramid.supportsProjection(new Matrix4f(projection).rotateX(0.01f))
                || DepthPyramid.supportsProjection(new Matrix4f(projection).m01(0.01f))) {
            throw new AssertionError("Expected depth culling only for pure reversed perspective");
        }
        int previous = GL46.glGetIntegeri(GL46.GL_SAMPLER_BINDING, 0);
        int sampler = GL46.glGenSamplers();
        int[] buffers = new int[6];
        GL46.glCreateBuffers(buffers);
        try {
            GL46.glSamplerParameteri(sampler, GL46.GL_TEXTURE_MIN_FILTER, GL46.GL_NEAREST);
            GL46.glBindSampler(0, sampler);
            // One rotating instance, one model, matrix index zero. These spheres span >64 pixels
            // and fit entirely in opposite tiles of mip 7. Both centers see solid depth at mip 0.
            GL46.glNamedBufferData(buffers[0], new int[]{0, 1}, GL46.GL_STATIC_DRAW);
            GL46.glNamedBufferData(buffers[2], 4L, GL46.GL_STREAM_DRAW);
            for (int i = 0; i < 4; i++) GL46.glBindBufferBase(GL46.GL_SHADER_STORAGE_BUFFER, i, buffers[i]);
            GL46.glBindBufferBase(GL46.GL_UNIFORM_BUFFER, 0, buffers[4]);
            try (var ignored = pyramid.bindForCull()) {
                if (GL46.glGetIntegeri(GL46.GL_SAMPLER_BINDING, 0) != 0
                        || GL46.glGetTextureParameteri(pyramid.pyramidTextureId, GL46.GL_TEXTURE_MIN_FILTER)
                        != GL46.GL_NEAREST_MIPMAP_NEAREST) throw new AssertionError("Mip sampler overridden");
                dispatch(buffers, projection, -2, 1);
                dispatch(buffers, projection, 2, 0);
            }
            if (GL46.glGetIntegeri(GL46.GL_SAMPLER_BINDING, 0) != sampler) throw new AssertionError("Sampler leaked");
            dispatch(buffers, bobbed, 2, 1);
            dispatch(buffers, bobbed, 10, 0); // frustum still rejects
            GL46.glBindBufferBase(GL46.GL_SHADER_STORAGE_BUFFER, BufferBindings.MATRICES, buffers[5]);
            // Radius 1.1 stretches to 2.2, not sqrt(2.5) * 1.1. Plane x = 4.
            dispatch(buffers, bobbed, 0, 1, edgePose(6.1f));
            dispatch(buffers, bobbed, 0, 0, edgePose(6.3f));
            dispatch(buffers, bobbed, 0, 0, edgePose(0), true);
        } finally {
            GL46.glBindSampler(0, previous);
            GL46.glDeleteSamplers(sampler);
            GL46.glDeleteBuffers(buffers);
        }
    }

    private static void dispatch(int[] buffers, Matrix4f projection, float x, int expected) {
        dispatch(buffers, projection, x, expected, null);
    }

    private static Matrix4f edgePose(float x) {
        return new Matrix4f().translation(x, 0, 0).scale(2, 1, 1).rotateZ((float) Math.PI / 4);
    }

    private static void dispatch(int[] buffers, Matrix4f projection, float x, int expected, Matrix4f pose) {
        dispatch(buffers, projection, x, expected, pose, false);
    }

    private static void dispatch(int[] buffers, Matrix4f projection, float x, int expected, Matrix4f pose, boolean hidden) {
        int index = pose == null ? 0 : 1;
        if (pose != null) {
            int stride = EnvironmentStorage.MATRIX_SIZE_BYTES / Float.BYTES;
            float[] matrices = new float[stride * 2];
            pose.get(matrices, stride);
            matrices[stride + 120 / Float.BYTES] = Float.intBitsToFloat(hidden ? 1 : 0);
            GL46.glNamedBufferData(buffers[5], matrices, GL46.GL_STREAM_DRAW);
        }
        // frame.glsl: packed planes (only x <= 4 is restrictive), cull data, then matrices.
        float[] frame = new float[256];
        frame[1] = -1;
        frame[13] = 4;
        System.arraycopy(new float[]{1, 100, 1, 1, 256, 128, Float.intBitsToFloat(7), Float.intBitsToFloat(1)},
                0, frame, 24, 8);
        new Matrix4f().get(frame, 32);
        projection.get(frame, 80);
        GL46.glNamedBufferData(buffers[4], frame, GL46.GL_STREAM_DRAW);
        float[] instance = new float[13];
        instance[7] = x - 0.5f;
        instance[8] = -0.5f;
        instance[9] = -4.5f;
        GL46.glNamedBufferData(buffers[1], instance, GL46.GL_STREAM_DRAW);
        GL46.glNamedBufferData(buffers[3], new float[]{0, 0, Float.intBitsToFloat(index), 0.5f, 0.5f, 0.5f, 1.1f}, GL46.GL_STREAM_DRAW);
        var program = IndirectPrograms.get().getCullingProgram(AllInstanceTypes.ROTATING);
        program.bind();
        program.setBool("_flw_useDepthPyramid", DepthPyramid.supportsProjection(projection));
        GL46.glDispatchCompute(1, 1, 1);
        GL46.glMemoryBarrier(GL46.GL_BUFFER_UPDATE_BARRIER_BIT);
        int[] count = new int[1];
        GL46.glGetNamedBufferSubData(buffers[3], 0, count);
        if (count[0] != expected) throw new AssertionError("Cull count " + count[0] + " at x=" + x + ", expected " + expected);
    }

    private static void checkRows(Path path, Matrix4f projection) {
        try {
            var image = ImageIO.read(path.toFile());
            int w = image.getWidth(), h = image.getHeight();
            for (var row : ROWS) {
                int checked = 0;
                for (int x = -17; x <= 17; x++) {
                    var center = Vec3.atCenterOf(row.east(x)).toVector3f();
                    var sky = projection.transformProject(new Vector3f(center).add(0, 0.55f, 0));
                    projection.transformProject(center);
                    if (Math.abs(center.x) >= 0.97 || Math.abs(center.y) >= 0.95 || Math.abs(sky.y) >= 0.99) continue;
                    int px = Math.round((1 + center.x) * w / 2);
                    int py = Math.round((1 - center.y) * h / 2);
                    int background = image.getRGB(px, Math.round((1 - sky.y) * h / 2)) & 255;
                    int dark = 0;
                    for (int dy = -2; dy <= 2; dy++) {
                        if ((image.getRGB(px, py + dy) & 255) < background * 0.85) dark++;
                    }
                    if (dark < 3) throw new AssertionError("Missing shaft at " + row.east(x) + " in " + path);
                    checked++;
                }
                if (checked == 0) throw new AssertionError("No in-frame shafts on " + row + " in " + path);
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
