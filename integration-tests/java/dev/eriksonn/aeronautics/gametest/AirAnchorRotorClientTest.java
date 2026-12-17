package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.flywheel.api.backend.BackendManager;
import com.zurrtum.create.client.flywheel.impl.FabricFlwConfig;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.contraption.PropellerBearingContraptionEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** An entity at the bottom of a plot section with no terrain to compile. */
final class AirAnchorRotorClientTest {
    private static final BlockPos HUB = new BlockPos(8, 96, 8);

    static void run(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            String previous = context.computeOnClient(mc -> FabricFlwConfig.INSTANCE.client.backend.get());
            BlockPos hub;
            try {
                context.runOnClient(mc -> {
                    FabricFlwConfig.INSTANCE.client.backend.set("OFF");
                    mc.levelExtractor.allChanged();
                });
                var feet = Vec3.atBottomCenterOf(HUB.above(6));
                hub = world.getServer().computeOnServer(server -> {
                    var player = server.getPlayerList().getPlayers().getFirst();
                    player.setGameMode(GameType.SPECTATOR);
                    player.teleportTo(feet.x, feet.y, feet.z);
                    return assemble(server.overworld(), HUB);
                });
                context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.01
                        && !mc.level.getEntitiesOfClass(PropellerBearingContraptionEntity.class, new AABB(hub)).isEmpty());
                context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(HUB)));
                checkRotation(context, hub, "air-anchor");
                context.runOnClient(mc -> mc.levelExtractor.allChanged());
                checkRotation(context, hub, "air-anchor-reloaded");
            } finally {
                context.runOnClient(mc -> {
                    FabricFlwConfig.INSTANCE.client.backend.set(previous);
                    mc.levelExtractor.allChanged();
                });
            }
            context.waitTicks(5);
            if (context.computeOnClient(mc -> BackendManager.isBackendOn())) {
                checkPlotLight(context, world.getServer(), hub);
            }
        }
    }

    private static void checkPlotLight(ClientGameTestContext context, TestServerContext server, BlockPos dark) {
        var center = HUB.east(3);
        var eye = Vec3.atBottomCenterOf(center.above(9));
        var lit = server.computeOnServer(mc -> {
            var level = mc.overworld();
            mc.getPlayerList().getPlayers().getFirst().teleportTo(eye.x, eye.y, eye.z);
            var anchor = assemble(level, HUB.east(6));
            level.setBlockAndUpdate(anchor.below().south(), Blocks.GLOWSTONE.defaultBlockState());
            level.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 18000L);
            return anchor;
        });
        context.waitFor(c -> c.player.position().distanceToSqr(eye) < 0.01
                && !c.level.getEntitiesOfClass(PropellerBearingContraptionEntity.class, new AABB(lit)).isEmpty()
                && c.level.getBrightness(LightLayer.BLOCK, lit.above()) >= 12
                && c.level.getBrightness(LightLayer.BLOCK, dark.above()) == 0);
        context.runOnClient(c -> {
            c.player.setYRot(-90);
            c.player.setXRot(90);
        });
        context.waitTicks(55);
        // Looking straight down (yaw -90) puts east at the top. Compare only red wool, not the emitter.
        try {
            var image = ImageIO.read(context.takeScreenshot("rotor-plot-light").toFile());
            int h = image.getHeight(), w = image.getWidth();
            int[] count = new int[2];
            long[] sum = new long[2];
            for (int y = h / 8; y < 7 * h / 8; y++) {
                for (int x = w / 2 - h / 6; x < w / 2 + h / 6; x++) {
                    int rgb = image.getRGB(x, y);
                    int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
                    if (r > 2 * Math.max(g, b)) {
                        int half = y < h / 2 ? 0 : 1;
                        count[half]++;
                        sum[half] += r;
                    }
                }
            }
            if (Math.min(count[0], count[1]) < h * h * 0.001) {
                throw new AssertionError("Missing red rotor pixels: " + count[0] + ", " + count[1]);
            }
            double bright = (double) sum[0] / count[0], dim = (double) sum[1] / count[1];
            if (bright < dim + 15) throw new AssertionError("Rotor light leaked or missing: lit=" + bright + " dark=" + dim);
            System.out.println("TETO_GPU rotor-plot-light lit=" + bright + " dark=" + dim);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static BlockPos assemble(ServerLevel level, BlockPos hub) {
        // Neutral overhead light keeps sunrise grading from shifting blue wool to purple.
        level.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 6000L);
        var motor = hub.below(2);
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(16);
        level.setBlockAndUpdate(hub.below(), AeroBlocks.PROPELLER_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(hub, Blocks.SLIME_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(hub.east(), Blocks.WOOL.red().defaultBlockState());
        level.setBlockAndUpdate(hub.west(), Blocks.WOOL.blue().defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, hub,
                List.of(motor, hub.below(), hub, hub.east(), hub.west()), new BoundingBox3i(motor.west(), hub.east()));
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        var anchor = body.getPlot().getCenterBlock();
        ((PropellerBearingBlockEntity) level.getBlockEntity(anchor.below())).setAssembleNextTick(true);
        return anchor;
    }

    private static void checkRotation(ClientGameTestContext context, BlockPos hub, String name) {
        context.waitTicks(55);
        float start = context.computeOnClient(mc -> angle(mc.level, hub));
        var first = blades(context.takeScreenshot(name));
        context.waitTicks(16);
        float end = context.computeOnClient(mc -> angle(mc.level, hub));
        var second = blades(context.takeScreenshot(name + "-turned"));
        if (Math.abs(end - start) < 10 || first.red.distance(second.red) < 0.06 || first.blue.distance(second.blue) < 0.06) {
            throw new AssertionError(name + " stalled: " + start + " -> " + end + ", " + first + " -> " + second);
        }
        System.out.println("TETO_GPU " + name + " flywheel=off " + first + " -> " + second);
    }

    private static float angle(ClientLevel level, BlockPos hub) {
        if (BackendManager.isBackendOn()) throw new AssertionError("Expected non-instanced rotor extraction");
        var rotors = level.getEntitiesOfClass(PropellerBearingContraptionEntity.class, new AABB(hub));
        if (rotors.size() != 1 || !rotors.getFirst().blockPosition().equals(hub) || (hub.getY() & 15) != 0
                || !(level.getBlockEntity(hub.below()) instanceof PropellerBearingBlockEntity)
                || !(Sable.HELPER.getContaining(level, hub) instanceof ClientSubLevel body)) {
            throw new AssertionError("Expected a plot rotor one block above the Y=15 bearing at " + hub);
        }
        var plot = body.getPlot();
        var chunk = plot.getChunk(plot.toLocal(plot.getCenterChunk()));
        if (chunk == null || !chunk.getSections()[chunk.getSectionIndex(hub.getY())].hasOnlyAir()) {
            throw new AssertionError("Expected a loaded all-air anchor section at " + hub);
        }
        return rotors.getFirst().getAngle(1);
    }

    private record Point(double x, double y) {
        double distance(Point other) {
            return Math.hypot(x - other.x, y - other.y);
        }
    }

    private record Blades(Point red, Point blue) {}

    private static Blades blades(Path path) {
        try {
            var image = ImageIO.read(path.toFile());
            int h = image.getHeight(), w = image.getWidth();
            double rx = 0, ry = 0, bx = 0, by = 0;
            int red = 0, blue = 0;
            for (int y = h / 4; y < 3 * h / 4; y++) {
                for (int x = w / 2 - h / 4; x < w / 2 + h / 4; x++) {
                    int rgb = image.getRGB(x, y);
                    int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
                    if (r > 65 && r > 2 * Math.max(g, b)) {
                        rx += x;
                        ry += y;
                        red++;
                    }
                    if (b > 65 && b > 2 * Math.max(g, r)) {
                        bx += x;
                        by += y;
                        blue++;
                    }
                }
            }
            if (Math.min(red, blue) < h * h * 0.002) {
                throw new AssertionError("Missing blades in " + path + ": red=" + red + " blue=" + blue);
            }
            return new Blades(new Point(rx / red / h, ry / red / h), new Point(bx / blue / h, by / blue / h));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
