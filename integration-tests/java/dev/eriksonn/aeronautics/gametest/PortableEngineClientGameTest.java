package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.client.flywheel.api.backend.BackendManager;
import com.zurrtum.create.client.flywheel.backend.Backends;
import com.zurrtum.create.client.flywheel.lib.util.ShadersModHelper;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class PortableEngineClientGameTest implements FabricClientGameTest {
    private static final BlockPos RED = new BlockPos(8, 100, 8);

    @Override
    public void runTest(ClientGameTestContext context) {
        var colors = new ArrayList<>(List.of(DyeColor.values()));
        colors.remove(DyeColor.RED);
        colors.addFirst(DyeColor.RED);
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var target = Vec3.atCenterOf(RED).add(0.5, 0, 0);
            var feet = target.add(0, -1.52, 1.65);
            var plot = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                var player = server.getPlayerList().getPlayers().getFirst();
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(feet.x, feet.y, feet.z);
                List<BlockPos> row = new ArrayList<>();
                for (int i = 0; i < colors.size(); i++) {
                    var state = SimBlocks.PORTABLE_ENGINES.get(colors.get(i)).defaultBlockState()
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
                    level.setBlockAndUpdate(RED.west(i), state);
                    var pos = RED.east(i + 1);
                    level.setBlockAndUpdate(pos, state);
                    row.add(pos);
                }
                var body = SubLevelAssemblyHelper.assembleBlocks(level, row.getFirst(), row,
                        new BoundingBox3i(row.getFirst(), row.getLast()));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            var engines = new ArrayList<BlockPos>();
            for (int i = 0; i < colors.size(); i++) {
                engines.add(RED.west(i));
                engines.add(plot.east(i));
            }
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.01 && ready(mc.level, engines, false));
            context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, target));
            context.waitTicks(35);
            var projection = projection(context);
            checkHatches(context.takeScreenshot("engine-idle"), projection, false);
            for (boolean lit : List.of(true, false)) {
                world.getServer().runOnServer(server -> {
                    for (var pos : engines) {
                        var engine = (PortableEngineBlockEntity) server.overworld().getBlockEntity(pos);
                        engine.setCurrentBurnTime(lit ? 1200 : 0);
                        engine.sendData();
                    }
                });
                context.waitFor(mc -> ready(mc.level, engines, lit));
                context.waitTicks(8);
                context.takeScreenshot(lit ? "engine-start" : "engine-stop");
                context.waitTicks(lit ? 180 : 90);
                checkHatches(context.takeScreenshot(lit ? "engine-hot" : "engine-cold"), projection, lit);
                if (lit) {
                    // Iris can resolve the grate up close but lose its overlay at distance.
                    var far = target.add(0, -1.52, 14.6);
                    for (var view : List.of(far, feet)) {
                        world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst()
                                .teleportTo(view.x, view.y, view.z));
                        context.waitFor(mc -> mc.player.position().distanceToSqr(view) < 0.01);
                        context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, target));
                        context.waitTicks(25);
                        if (view.equals(far)) checkRow(context.takeScreenshot("engine-row-hot"), projection(context));
                    }
                }
            }
        }
    }

    private static boolean ready(ClientLevel level, List<BlockPos> engines, boolean lit) {
        return engines.stream().allMatch(pos -> level.getBlockEntity(pos) instanceof PortableEngineBlockEntity engine
                && engine.getBlockState().getValue(BlockStateProperties.LIT) == lit && (engine.getSpeed() != 0) == lit);
    }

    private static Matrix4f projection(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            boolean shaders = ShadersModHelper.isShaderPackInUse();
            System.out.println("ENGINE shaders=" + shaders + " indirect=" + (BackendManager.currentBackend() == Backends.INDIRECT));
            if (Boolean.getBoolean("teto.requireShaders") && !shaders) throw new AssertionError("Inactive shader pack");
            var camera = mc.gameRenderer.mainCamera();
            return camera.getViewRotationProjectionMatrix(new Matrix4f()).translate(camera.position().reverse().toVector3f());
        });
    }

    private static int hotPixels(java.awt.image.BufferedImage image, int px, int py, int rx, int ry) {
        int hot = 0;
        for (int dy = -ry; dy <= ry; dy++) {
            for (int dx = -rx; dx <= rx; dx++) {
                int pixel = image.getRGB(px + dx, py + dy);
                int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
                if (r > 175 && g > 110 && r - b > 70 && g - b > 25) hot++;
            }
        }
        return hot;
    }

    private static void checkRow(Path path, Matrix4f projection) {
        try {
            var image = ImageIO.read(path.toFile());
            int count = DyeColor.values().length;
            for (int i = 1 - count; i <= count; i++) {
                var hatch = Vec3.atLowerCornerOf(RED.east(i)).add(0.5, 7.25 / 16, 15.72 / 16);
                var center = projection.transformProject(hatch.toVector3f());
                int px = Math.round((1 + center.x) * image.getWidth() / 2);
                int py = Math.round((1 - center.y) * image.getHeight() / 2);
                if (hotPixels(image, px, py, 4, 1) < 5) throw new AssertionError("Dark engine " + i + " in " + path);
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void checkHatches(Path path, Matrix4f projection, boolean lit) {
        try {
            var image = ImageIO.read(path.toFile());
            for (var pos : List.of(RED, RED.east())) {
                // The upper hatch slopes 22.5 degrees. Sample inside each of its three slots,
                // not the surrounding metal or the transient flame particles under the grate.
                for (int x : List.of(6, 8, 10)) {
                    var slot = Vec3.atLowerCornerOf(pos).add(x / 16.0, 7.25 / 16, 15.72 / 16);
                    var center = projection.transformProject(slot.toVector3f());
                    int px = Math.round((1 + center.x) * image.getWidth() / 2);
                    int py = Math.round((1 - center.y) * image.getHeight() / 2);
                    int hot = hotPixels(image, px, py, 3, 8);
                    if (lit ? hot < 107 : hot > 12) {
                        throw new AssertionError("Unexpected hatch at " + pos + " slot " + x + ": " + hot + "/119 hot pixels in " + path);
                    }
                }
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
