package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.kinetics.turntable.TurntableBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class PlotTurntableClientGameTest implements FabricClientGameTest {
    private static final BlockPos TABLE = new BlockPos(8, -56, 8);
    private static final BlockPos MOTOR = TABLE.below();

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            var staging = TABLE.south(3);
            Vec3 start = Vec3.atBottomCenterOf(staging);
            world.getServer().runOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(staging.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(start.x, start.y, start.z);
                level.setBlockAndUpdate(MOTOR, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.UP));
                level.setBlockAndUpdate(TABLE, AllBlocks.TURNTABLE.defaultBlockState());
            });
            context.waitFor(client -> client.player.position().distanceToSqr(start) < 0.01
                    && client.level.getBlockEntity(TABLE) instanceof TurntableBlockEntity table
                    && table.getSpeed() == CreativeMotorBlockEntity.DEFAULT_SPEED);

            var plotTable = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                var body = SubLevelAssemblyHelper.assembleBlocks(level, TABLE, List.of(MOTOR, TABLE),
                        new BoundingBox3i(MOTOR, TABLE));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            context.waitFor(client -> client.level.isEmptyBlock(TABLE) && client.level.isEmptyBlock(MOTOR)
                    && client.level.getBlockState(plotTable.below()).is(AllBlocks.CREATIVE_MOTOR)
                    && client.level.getBlockEntity(plotTable) instanceof TurntableBlockEntity table
                    && table.getSpeed() == CreativeMotorBlockEntity.DEFAULT_SPEED);

            // The locked plot keeps the half-height tabletop at its original world position.
            Vec3 feet = Vec3.atCenterOf(TABLE);
            world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst()
                    .teleportTo(feet.x, feet.y + 1, feet.z));
            context.waitFor(client -> client.player.onGround() && client.player.position().distanceToSqr(feet) < 0.01);
            float yaw = context.computeOnClient(client -> client.player.getYRot());
            context.waitTicks(3);
            context.runOnClient(client -> {
                float delta = Mth.wrapDegrees(client.player.getYRot() - yaw);
                if (!client.player.onGround() || client.player.position().distanceToSqr(feet) >= 0.01
                        || !(delta > -90 && delta < -5)) {
                    throw new AssertionError("Expected negative yaw on plot turntable over three ticks, got " + delta);
                }
            });
        }
    }
}
