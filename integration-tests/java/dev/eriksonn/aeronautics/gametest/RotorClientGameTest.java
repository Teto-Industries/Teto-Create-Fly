package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.ControlledContraptionEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.contraption.PropellerBearingContraptionEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;

// Run once with Flywheel enabled and once with the backend disabled.
public final class RotorClientGameTest implements FabricClientGameTest {
    private static final BlockPos HUB = new BlockPos(8, -56, 8);
    private static final BlockPos VIEW = HUB.south(6).east(3).below();

    @Override
    public void runTest(ClientGameTestContext context) {
        checkRotation(context, PropellerBearingContraptionEntity.class, "rotor");
        checkRotation(context, ControlledContraptionEntity.class, "sail");
        new PlotSailClientGameTest().runTest(context);
    }

    private static void checkRotation(ClientGameTestContext context, Class<? extends ControlledContraptionEntity> type,
                                      String name) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            Vec3 eyeBase = Vec3.atBottomCenterOf(VIEW);
            world.getServer().runOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(VIEW.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(eyeBase.x, eyeBase.y, eyeBase.z);
                buildRotor(level, type == ControlledContraptionEntity.class);
            });
            context.waitFor(client -> client.player.position().distanceToSqr(eyeBase) < 0.01
                    && client.level.isEmptyBlock(HUB.east()) && client.level.isEmptyBlock(HUB.west())
                    && !client.level.getEntitiesOfClass(type, new AABB(HUB)).isEmpty());
            context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(HUB)));
            context.waitTicks(55);
            context.runOnClient(client -> {
                client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(HUB));
                System.out.println("TETO_ROTOR viewer=" + client.player.position() + " hub=" + HUB
                        + " rotor=" + rotorAngle(client.level, type));
            });
            context.waitTicks(5);
            float angle = context.computeOnClient(client -> rotorAngle(client.level, type));
            double[] first = redBlade(context.takeScreenshot(name + "-start"));
            context.waitTicks(16);
            float turned = context.computeOnClient(client -> rotorAngle(client.level, type));
            if (Math.abs(turned - angle) < 10) {
                throw new AssertionError("Motor did not turn the client rotor: " + angle + " -> " + turned);
            }
            double[] second = redBlade(context.takeScreenshot(name + "-turned"));
            if (Math.hypot(first[0] - second[0], first[1] - second[1]) < 0.06) {
                throw new AssertionError("Entity angle changed but the rendered red blade stayed still");
            }
        }
    }

    private static float rotorAngle(ClientLevel level, Class<? extends ControlledContraptionEntity> type) {
        var rotor = level.getEntitiesOfClass(type, new AABB(HUB)).getFirst();
        if (rotor.getContraption() == null || rotor.getContraption().getBlocks().size() != 3) {
            throw new AssertionError("Expected the hub and both blades on the client rotor");
        }
        return rotor.getAngle(1);
    }

    private static void buildRotor(ServerLevel level, boolean sails) {
        BlockPos bearing = HUB.north();
        BlockPos motor = bearing.north();
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.SOUTH));
        ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(8);
        level.setBlockAndUpdate(HUB, Blocks.SLIME_BLOCK.defaultBlockState());
        if (sails) {
            level.setBlockAndUpdate(bearing, AllBlocks.MECHANICAL_BEARING.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            level.setBlockAndUpdate(HUB.east(), AllBlocks.SAIL.red().defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            level.setBlockAndUpdate(HUB.west(), AllBlocks.SAIL.white().defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            return;
        }
        level.setBlockAndUpdate(bearing, AeroBlocks.PROPELLER_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(HUB.east(), Blocks.WOOL.red().defaultBlockState());
        level.setBlockAndUpdate(HUB.west(), Blocks.WOOL.white().defaultBlockState());
        ((PropellerBearingBlockEntity) level.getBlockEntity(bearing)).setAssembleNextTick(true);
    }

    // Measure the actual frame, not just the entity angle: an identity renderer also gets a spinning entity.
    private static double[] redBlade(Path screenshot) {
        try {
            var image = ImageIO.read(screenshot.toFile());
            int h = image.getHeight(), w = image.getWidth();
            double sumX = 0, sumY = 0;
            int count = 0;
            for (int y = h / 4; y < 3 * h / 4; y++) {
                for (int x = w / 2 - h / 4; x < w / 2 + h / 4; x++) {
                    int rgb = image.getRGB(x, y);
                    int red = rgb >> 16 & 255;
                    if (red > 65 && red > 2 * (rgb >> 8 & 255) && red > 2 * (rgb & 255)) {
                        sumX += x;
                        sumY += y;
                        count++;
                    }
                }
            }
            if (count < h * h * 0.002) {
                throw new AssertionError("No visible red blade in " + screenshot);
            }
            return new double[]{sumX / count / h, sumY / count / h};
        } catch (IOException e) {
            throw new AssertionError("Could not read " + screenshot, e);
        }
    }
}
