package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.flywheel.api.backend.BackendManager;
import com.zurrtum.create.client.flywheel.backend.Backends;
import com.zurrtum.create.client.flywheel.backend.compile.IndirectPrograms;
import com.zurrtum.create.client.flywheel.backend.engine.indirect.DepthPyramid;
import com.zurrtum.create.client.flywheel.backend.gl.GlStateTracker;
import com.zurrtum.create.client.flywheel.lib.util.ShadersModHelper;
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
                if (BackendManager.currentBackend() != (shaders ? BackendManager.offBackend() : Backends.INDIRECT)) {
                    throw new AssertionError("Expected indirect rendering unless shaders are active");
                }
                if (!shaders) checkReduction();
                System.out.println("TETO_SHAFT backend=" + (shaders ? "shaders" : "flywheel:indirect"));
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
