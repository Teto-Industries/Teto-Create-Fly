package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.object.rope.RopePhysicsObject;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundRopeSyncPacket;
import dev.simulated_team.simulated.content.blocks.rope.rope_connector.RopeConnectorBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.rope_winch.RopeWinchBlock;
import dev.simulated_team.simulated.content.blocks.rope.rope_winch.RopeWinchBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeTrackingSystem;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.network.packets.rope.ClientboundRopeDataPacket;
import dev.simulated_team.simulated.network.packets.rope.ClientboundRopeStoppedPacket;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

public final class RopeTransportTests {
    @GameTest(maxTicks = 220)
    public void poweredWinchHoistsAndLowersLoad(GameTestHelper helper) {
        final int chunk = 429;
        PhysicsTestChunk.run(helper, chunk, fixture -> {
            var level = helper.getLevel();
            var load = new BlockPos(chunk * 16 + 8, 70, 24);
            var drum = load.above(9);
            fixture.clearOnCleanup(load.below().north().west(), drum.south().east());
            for (var pos : BlockPos.betweenClosed(load.below().north().west(), load.below().south().east())) {
                level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(drum, SimBlocks.ROPE_WINCH.getDefaultState()
                    .setValue(RopeWinchBlock.FACING, Direction.DOWN)
                    .setValue(RopeWinchBlock.AXIS_ALONG_FIRST_COORDINATE, true));
            level.setBlockAndUpdate(load, Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(load.above(), SimBlocks.ROPE_CONNECTOR.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, load, List.of(load, load.above()),
                    new BoundingBox3i(load, load.above())));
            var plot = body.getPlot().getCenterBlock();
            var winch = (RopeWinchBlockEntity) level.getBlockEntity(drum);
            var owner = winch.getRopeHolder();
            var connector = (RopeConnectorBlockEntity) level.getBlockEntity(plot.above());
            if (!owner.createRope(connector.getRopeHolder(), false)) {
                throw helper.assertionException("Winch failed to couple to the assembled load");
            }
            fixture.onCleanup(() -> owner.destroyRope(null, null, false));
            var strand = owner.getOwnedStrand();
            var center = Vec3.atCenterOf(plot);
            helper.runAfterDelay(20, () -> {
                double rest = body.logicalPose().transformPosition(center).y;
                int points = checkHoist(helper, winch, connector, strand, 0);
                level.setBlockAndUpdate(drum.west(), AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.EAST));
                var motor = (CreativeMotorBlockEntity) level.getBlockEntity(drum.west());
                motor.generatedSpeed.setValue(-32);
                helper.runAfterDelay(64, () -> {
                    int wound = checkHoist(helper, winch, connector, strand, -32);
                    double raised = body.logicalPose().transformPosition(center).y;
                    if (wound >= points || !(raised - rest > 2)) {
                        throw helper.assertionException("Winch failed to lift: y=" + rest + " -> " + raised
                                + ", points=" + points + " -> " + wound);
                    }
                    motor.generatedSpeed.setValue(32);
                    helper.runAfterDelay(52, () -> {
                        int paidOut = checkHoist(helper, winch, connector, strand, 32);
                        double lowered = body.logicalPose().transformPosition(center).y;
                        if (body.isRemoved() || !level.getBlockState(plot).is(Blocks.OAK_PLANKS)
                                || paidOut <= wound || !(raised - lowered > 1.5 && lowered > rest - 0.25)) {
                            throw helper.assertionException("Winch failed to lower intact load: y=" + raised + " -> "
                                    + lowered + ", points=" + wound + " -> " + paidOut);
                        }
                        helper.succeed();
                    });
                });
            });
        });
    }

    private static int checkHoist(GameTestHelper helper, RopeWinchBlockEntity winch, RopeConnectorBlockEntity connector,
                                  ServerRopeStrand strand, int rpm) {
        if (winch.isRemoved() || connector.isRemoved() || winch.getSpeed() != rpm || !strand.isActive()
                || winch.getRopeHolder().getOwnedStrand() != strand || connector.getRopeHolder().getAttachedStrand() != strand) {
            throw helper.assertionException("Expected live coupled winch at " + rpm + " RPM, got " + winch.getSpeed()
                    + ", active=" + strand.isActive());
        }
        return strand.getPoints().size();
    }

    @GameTest
    public void strandsUseTrackingAndLastNativeRopeClears(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, SimBlocks.ROPE_CONNECTOR.getDefaultState());
        level.setBlockAndUpdate(pos.east(3), SimBlocks.ROPE_CONNECTOR.getDefaultState());
        var owner = ((RopeConnectorBlockEntity) level.getBlockEntity(pos)).getRopeHolder();
        var end = ((RopeConnectorBlockEntity) level.getBlockEntity(pos.east(3))).getRopeHolder();
        if (!owner.createRope(end, false)) throw helper.assertionException("Failed to connect strand");
        var physics = owner.getPhysicsSystem();
        var strand = owner.getOwnedStrand();
        var point = new Vector3d(pos.getX(), pos.getY() + 2, pos.getZ());
        var nativeRope = new RopePhysicsObject(List.of(point, new Vector3d(point).add(1, 0, 0)), 0.125);
        var near = helper.makeMockServerPlayerInLevel();
        var late = helper.makeMockServerPlayerInLevel();
        var originalNear = near.connection;
        var originalLate = late.connection;
        var first = new Observer(near);
        var second = new Observer(late);
        Runnable cleanup = () -> {
            physics.removeObject(nativeRope);
            owner.destroyRope(null, null, false);
            near.connection = originalNear;
            late.connection = originalLate;
            level.getServer().getPlayerList().remove(near);
            level.getServer().getPlayerList().remove(late);
        };
        try {
            var view = ChunkTrackingView.of(ChunkPos.containing(pos), 2);
            near.setChunkTrackingView(view);
            late.setChunkTrackingView(ChunkTrackingView.EMPTY);
            physics.addObject(strand);
            owner.tick();
            var tracking = new ServerRopeTrackingSystem(level);
            tracking.sendTrackingData(1);
            tracking.sendTrackingData(2);
            tracking.sendTrackingData(3);
            if (first.updates != 2 || first.stops != 1 || second.updates != 0 || second.stops != 0) {
                throw helper.assertionException("Expected initial, changed and one stop only for the tracking player");
            }
            late.setChunkTrackingView(view);
            owner.tick();
            if (second.updates != 1 || first.updates != 2) throw helper.assertionException("Wrong late join recipients");
            strand.getPoints().get(1).add(0, 0.25, 0);
            tracking.sendTrackingData(4);
            if (first.updates != 3 || second.updates != 2) throw helper.assertionException("Strand did not resume");
            physics.addObject(nativeRope);
        } catch (Throwable failure) {
            cleanup.run();
            throw failure;
        }
        helper.runAfterDelay(3, () -> physics.removeObject(nativeRope));
        helper.runAfterDelay(6, () -> {
            try {
                for (var observer : List.of(first, second)) {
                    var packets = observer.snapshots;
                    if (packets.size() < 2 || !packets.getLast().ropes().isEmpty()) {
                        throw helper.assertionException("Missing final empty native snapshot");
                    }
                    for (var packet : packets.subList(0, packets.size() - 1)) {
                        if (packet.ropes().size() != 1 || !packet.ropes().getFirst().id().equals(nativeRope.getUUID())) {
                            throw helper.assertionException("Duplicate strand transport or repeated empty snapshot");
                        }
                    }
                }
            } finally {
                cleanup.run();
            }
            helper.succeed();
        });
    }

    private static final class Observer extends ServerGamePacketListenerImpl {
        final List<ClientboundRopeSyncPacket> snapshots = new ArrayList<>();
        int updates;
        int stops;

        Observer(ServerPlayer player) {
            super(player.level().getServer(), new Connection(PacketFlow.SERVERBOUND), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override
        public void send(Packet<?> packet) {
            if (!(packet instanceof ClientboundCustomPayloadPacket custom)) return;
            if (custom.payload() instanceof ClientboundRopeSyncPacket snapshot) snapshots.add(snapshot);
            if (custom.payload() instanceof ClientboundRopeDataPacket) updates++;
            if (custom.payload() instanceof ClientboundRopeStoppedPacket) stops++;
        }
    }
}
