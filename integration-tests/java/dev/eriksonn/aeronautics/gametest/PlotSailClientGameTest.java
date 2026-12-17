package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.content.contraptions.ContraptionHandlerClient;
import com.zurrtum.create.client.content.contraptions.render.ContraptionEntityRenderer.AbstractContraptionState;
import com.zurrtum.create.content.contraptions.ControlledContraptionEntity;
import com.zurrtum.create.content.contraptions.StructureTransform;
import com.zurrtum.create.content.contraptions.IControlContraption;
import com.zurrtum.create.content.contraptions.pulley.PulleyContraption;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;

public final class PlotSailClientGameTest implements FabricClientGameTest {
    private static final BlockPos HUB = new BlockPos(8, 24, 8);
    private static final BlockPos VIEW = HUB.south(10).below();

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var feet = Vec3.atBottomCenterOf(VIEW);
            var plotHub = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(VIEW.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
                var blocks = new ArrayList<BlockPos>();
                var motor = HUB.north(2);
                level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.SOUTH));
                ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(2);
                blocks.add(motor);
                level.setBlockAndUpdate(HUB.north(), AllBlocks.MECHANICAL_BEARING.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.SOUTH));
                blocks.add(HUB.north());
                for (int x = -9; x <= 9; x++) {
                    level.setBlockAndUpdate(HUB.east(x), x == 0 ? Blocks.SLIME_BLOCK.defaultBlockState()
                            : AllBlocks.SAIL.red().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
                    blocks.add(HUB.east(x));
                }
                // Wall signs have no Flywheel visual. Keep the light in the physical world.
                level.setBlockAndUpdate(HUB.south(), Blocks.WARPED_WALL_SIGN.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
                blocks.add(HUB.south());
                level.setBlockAndUpdate(HUB.south(2), Blocks.LIGHT.defaultBlockState());
                var body = SubLevelAssemblyHelper.assembleBlocks(level, HUB, blocks,
                        new BoundingBox3i(motor.west(9), HUB.east(9).south()));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.01
                    && !mc.level.getEntitiesOfClass(ControlledContraptionEntity.class, new AABB(plotHub)).isEmpty());
            var rotor = context.computeOnClient(mc -> mc.level
                    .getEntitiesOfClass(ControlledContraptionEntity.class, new AABB(plotHub)).getFirst());
            context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(HUB)));
            context.waitTicks(55);
            context.runOnClient(mc -> {
                if (rotor.getContraption().getBlocks().size() != 20) {
                    throw new AssertionError("Expected two nine-block blades, hub and sign, got " + rotor.getContraption().getBlocks().size());
                }
                var state = (AbstractContraptionState) mc.getEntityRenderDispatcher().extractEntity(rotor, 1);
                var children = state.blockEntity;
                if (children == null || children.states().size() != 1) {
                    throw new AssertionError("Immediate-mode sign missing from plot bearing");
                }
                var sign = children.states().getFirst();
                int light = LightCoordsUtil.block(sign.lightCoords);
                if (!sign.blockPos.equals(BlockPos.ZERO.south()) || light != 14) {
                    throw new AssertionError("Expected sign one block from physical light, got " + sign.blockPos + " light=" + light);
                }
            });
            float start = context.computeOnClient(mc -> rotor.getAngle(1));
            checkRed(context.takeScreenshot("plot-sail"), false);
            context.waitTicks(16);
            if (Math.abs(context.computeOnClient(mc -> rotor.getAngle(1)) - start) < 3) {
                throw new AssertionError("Plot bearing did not rotate");
            }
            context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(HUB.east(60))));
            context.waitTicks(8);
            context.runOnClient(mc -> {
                var camera = mc.gameRenderer.mainCamera();
                var frustum = camera.getCullFrustum();
                var pos = camera.position();
                if (frustum.isVisible(new AABB(HUB).inflate(2)) || !frustum.isVisible(new AABB(HUB.east(9)))) {
                    throw new AssertionError("Expected only the blade tip in view");
                }
                if (!mc.getEntityRenderDispatcher().getRenderer(rotor).shouldRender(rotor, frustum, pos.x, pos.y, pos.z, 1)) {
                    throw new AssertionError("Plot rotor culled with blade tip in frame");
                }
            });
            context.waitFor(mc -> Math.abs(Math.cos(Math.toRadians(rotor.getAngle(1)))) > 0.97, 400);
            checkRed(context.takeScreenshot("plot-sail-tip"), true);

            // The local player runs a separate collision pass in Create Fly. Exercise that
            // pass on the solid hub, then the client half of a quarter-turn disassembly.
            context.runOnClient(mc -> {
                var pose = Sable.HELPER.getContaining(rotor).logicalPose();
                rotor.prevAngle = 0;
                rotor.setAngle(0);
                var stand = pose.transformPosition(Vec3.atCenterOf(plotHub).add(.15, .51, 0));
                mc.player.setPos(stand);
                mc.player.setDeltaMovement(0, -.05, 0);
                ContraptionHandlerClient.tick(mc.level);
                if (!rotor.collidingEntities.containsKey(mc.player)) {
                    throw new AssertionError("Player fell through the plot rotor at " + stand);
                }
                var relative = pose.transformPositionInverse(mc.player.position()).subtract(Vec3.atCenterOf(plotHub));
                var expected = pose.transformPosition(Vec3.atCenterOf(plotHub).add(relative.z, relative.y + 1.0 / 16, -relative.x));
                rotor.moveCollidedEntitiesOnDisassembly(new StructureTransform(plotHub, 0, 90, 0));
                if (mc.player.position().distanceTo(expected) > 1e-4) {
                    throw new AssertionError("Client deck disassembly: " + mc.player.position() + " != " + expected);
                }
                checkSafetyLock(mc, plotHub);
            });
        }
    }

    private static void checkSafetyLock(Minecraft mc, BlockPos hub) {
        var deck = new PulleyContraption();
        deck.bounds = new AABB(BlockPos.ZERO);
        deck.getBlocks().put(BlockPos.ZERO, new StructureBlockInfo(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), null));
        var lift = ControlledContraptionEntity.create(mc.level, (IControlContraption) mc.level.getBlockEntity(hub.north()), deck);
        lift.setId(-103);
        deck.entity = lift;
        deck.invalidateColliders();
        lift.setPos(Vec3.atLowerCornerOf(hub.south(5)));
        var parent = Sable.HELPER.getContaining(lift);
        var pose = parent.logicalPose();
        parent.updateLastPose();
        var top = lift.position().add(.5, 1, .5);
        ContraptionHandlerClient.addSpawnedContraptionsToCollisionList(lift, mc.level);
        try {
            mc.player.setPos(pose.transformPosition(top).add(0, .01, 0));
            mc.player.setDeltaMovement(0, -.05, 0);
            ContraptionHandlerClient.tick(mc.level);
            if (!lift.collidingEntities.containsKey(mc.player) || !mc.player.onGround()) {
                throw new AssertionError("Player missed the pulley deck");
            }
            // Exclude ordinary penetration resolution: only the acquired lock can lift the player.
            mc.player.noPhysics = true;
            mc.player.setDeltaMovement(Vec3.ZERO);
            pose.position().add(0, .5, 0);
            ContraptionHandlerClient.tick(mc.level);
            if (mc.player.position().distanceTo(pose.transformPosition(top)) > .001) {
                throw new AssertionError("Safety lock missed the rising deck: " + mc.player.position());
            }
        } finally {
            mc.player.noPhysics = false;
            pose.position().set(parent.lastPose().position());
            ContraptionHandlerClient.loadedContraptions.get(mc.level).remove(lift.getId());
        }
    }

    private static void checkRed(Path path, boolean tip) {
        try {
            var image = ImageIO.read(path.toFile());
            int w = image.getWidth(), h = image.getHeight();
            int red = 0;
            // Look only at the left edge for the tip, excluding HUD and player hand.
            for (int y = h / 5; y < 4 * h / 5; y++) {
                for (int x = tip ? 0 : w / 4; x < (tip ? w / 4 : 3 * w / 4); x++) {
                    int rgb = image.getRGB(x, y);
                    int r = rgb >> 16 & 255;
                    if (r > 65 && r > 2 * (rgb >> 8 & 255) && r > 2 * (rgb & 255)) red++;
                }
            }
            if (red < h * h * 0.002) throw new AssertionError("Missing red sails in " + path);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
