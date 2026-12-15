package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.ControlledContraptionEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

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
                var body = SubLevelAssemblyHelper.assembleBlocks(level, HUB, blocks,
                        new BoundingBox3i(motor.west(9), HUB.east(9)));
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
                if (rotor.getContraption().getBlocks().size() != 19) {
                    throw new AssertionError("Expected two nine-block blades, got " + rotor.getContraption().getBlocks().size());
                }
            });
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
        }
    }
}
