package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.client.content.redstone.link.LinkBehaviour;
import dev.simulated_team.simulated.content.blocks.redstone.AbstractLinkedReceiverBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public final class ReceiverClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.level != null);
            BlockPos pos = context.computeOnClient(client -> client.player.blockPosition().east(2));
            world.getServer().runOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos, SimBlocks.DIRECTIONAL_LINKED_RECEIVER.get().defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.UP));
            });
            context.waitFor(client -> client.level.getBlockEntity(pos) instanceof AbstractLinkedReceiverBlockEntity);
            context.waitTicks(10);
            context.runOnClient(client -> {
                var receiver = (AbstractLinkedReceiverBlockEntity) client.level.getBlockEntity(pos);
                var link = receiver.getBehaviour(LinkBehaviour.TYPE);
                var lower = Vec3.atLowerCornerOf(pos).add(11 / 16d, 2.5 / 16d, 3 / 16d);
                var upper = lower.add(0, 0, 10 / 16d);
                if (link == null || !link.testHit(true, upper) || !link.testHit(false, lower)
                        || link.testHit(true, lower) || link.testHit(false, upper)) {
                    throw new AssertionError("Directional receiver frequency slots not independently targetable: "
                            + receiver.getBlockState() + ", link=" + link + (link == null ? "" : ", hits="
                            + link.testHit(true, upper) + "/" + link.testHit(false, lower) + "/"
                            + link.testHit(true, lower) + "/" + link.testHit(false, upper)));
                }
            });
        }
    }
}
