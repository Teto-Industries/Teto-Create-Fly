package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.blocks.torsion_spring.TorsionSpringBlockEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public final class TorsionSpringClientGameTest implements FabricClientGameTest {
    private static final BlockPos SPRING = new BlockPos(8, -56, 8);
    private static final BlockPos VIEW = SPRING.south(3).below();

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            Vec3 feet = Vec3.atBottomCenterOf(VIEW);
            world.getServer().runOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(VIEW.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
                level.setBlockAndUpdate(SPRING, SimBlocks.TORSION_SPRING.getDefaultState()
                        .setValue(BlockStateProperties.FACING, Direction.UP));
            });
            context.waitFor(client -> client.player.position().distanceToSqr(feet) < 0.01
                    && client.level.getBlockEntity(SPRING) instanceof TorsionSpringBlockEntity);
            context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SPRING)));
            context.waitTicks(55);
            context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SPRING)));
            context.waitTicks(5);
            checkCoil(context.takeScreenshot("torsion-spring"));

            var plot = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                var body = SubLevelAssemblyHelper.assembleBlocks(level, SPRING, List.of(SPRING),
                        new BoundingBox3i(SPRING, SPRING));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            context.waitFor(client -> client.level.isEmptyBlock(SPRING)
                    && client.level.getBlockEntity(plot) instanceof TorsionSpringBlockEntity);
            context.waitTicks(25);
            checkCoil(context.takeScreenshot("plot-coil"));
        }
    }

    // At default FOV these strips are above the casing and outside the narrow shaft.
    // Compare each side of the metal coil with the sky beside it on the same scanline.
    private static void checkCoil(Path screenshot) {
        try {
            var image = ImageIO.read(screenshot.toFile());
            int h = image.getHeight(), center = image.getWidth() / 2;
            for (int side : new int[]{-1, 1}) {
                int visible = 0, samples = 0;
                for (int y = h / 2 - h / 20; y < h / 2 - h / 50; y++) {
                    for (int x = h / 18; x < h / 13; x++) {
                        int sky = brightness(image.getRGB(center + side * (x + h / 8), y));
                        int coil = brightness(image.getRGB(center + side * x, y));
                        if (coil < sky * 0.8) visible++;
                        samples++;
                    }
                }
                if (visible < samples * 0.8) {
                    throw new AssertionError("Expected a metal coil, found " + visible + "/" + samples + " pixels in " + screenshot);
                }
            }
        } catch (IOException e) {
            throw new AssertionError("Could not read " + screenshot, e);
        }
    }

    private static int brightness(int rgb) {
        return (rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255);
    }
}
