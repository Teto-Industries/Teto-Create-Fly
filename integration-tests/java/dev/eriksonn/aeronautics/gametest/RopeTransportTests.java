package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.physics.object.rope.RopePhysicsObject;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundRopeSyncPacket;
import dev.simulated_team.simulated.content.blocks.rope.rope_connector.RopeConnectorBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeTrackingSystem;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.network.packets.rope.ClientboundRopeDataPacket;
import dev.simulated_team.simulated.network.packets.rope.ClientboundRopeStoppedPacket;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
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
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

public final class RopeTransportTests {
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
