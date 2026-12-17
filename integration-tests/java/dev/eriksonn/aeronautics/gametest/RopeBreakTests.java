package dev.eriksonn.aeronautics.gametest;

import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachment;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachmentPoint;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerLevelRopeManager;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.network.packets.RopeBreakPacket;
import foundry.veil.api.network.handler.ServerPacketContext;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Vector3d;

import java.util.List;
import java.util.UUID;

public final class RopeBreakTests {
    @GameTest(maxTicks = 300)
    public void delayedBreakDoesNotReloadOwner(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = helper.absolutePos(new BlockPos(1024, 2, 2));
        var old = level.getBlockState(owner);
        level.setBlockAndUpdate(owner, SimBlocks.ROPE_CONNECTOR.getDefaultState());
        var start = new Vector3d(owner.getX(), owner.getY(), owner.getZ());
        var strand = new ServerRopeStrand(UUID.randomUUID(), List.of(start, new Vector3d(start).add(0, 1, 0)));
        strand.addAttachment(level, RopeAttachmentPoint.START, new RopeAttachment(RopeAttachmentPoint.START, null, owner));
        var manager = ServerLevelRopeManager.getOrCreate(level);
        manager.addStrand(strand);
        var packet = new RopeBreakPacket(strand.getUUID());
        helper.runAfterDelay(100, () -> {
            var player = helper.makeMockServerPlayerInLevel();
            try {
                if (level.isLoaded(owner)) throw helper.assertionException("Owner chunk never unloaded");
                packet.handle(new ServerPacketContext() {
                    public ServerPlayer player() { return player; }
                    public Packet<?> createPacket(CustomPacketPayload payload) { throw new AssertionError(payload); }
                    public void sendPacket(Packet<?> value, PacketSendListener callback) { throw new AssertionError(value); }
                    public void disconnect(Component reason) { throw new AssertionError(reason); }
                });
                if (level.isLoaded(owner) || manager.getStrand(packet.uuid()) != strand) {
                    throw helper.assertionException("Delayed break loaded or removed an unavailable owner");
                }
            } finally {
                manager.removeStrand(packet.uuid());
                level.getServer().getPlayerList().remove(player);
                level.setBlockAndUpdate(owner, old);
            }
            helper.succeed();
        });
    }
}
