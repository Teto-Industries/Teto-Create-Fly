package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import dev.ryanhcode.offroad.content.entities.BoreheadContraptionEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ExcavatorClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var origin = new BlockPos(3, 24, 1);
            var viewer = origin.offset(10, 4, 3);
            var feet = Vec3.atBottomCenterOf(viewer);
            var rig = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(viewer.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
                var machine = ExcavatorTests.place(level, origin);
                PhysicsStaffServerHandler.get(level).toggleLock(machine.body().getUniqueId());
                return machine;
            });
            try {
                var plot = rig.plot();
                context.waitTicks(25);
                world.getServer().runOnServer(server -> {
                    rig.start();
                    // Clear the face for an unobstructed view of all four wheels.
                    for (var pos : BlockPos.betweenClosed(origin.offset(0, 1, 0), origin.offset(8, 8, 7))) {
                        server.overworld().removeBlock(pos.immutable(), false);
                    }
                });
                var head = new AABB(plot.offset(4, 3, 8)).inflate(1);
                context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.01
                        && !mc.level.getEntitiesOfClass(BoreheadContraptionEntity.class, head).isEmpty());
                context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                        Vec3.atCenterOf(origin.offset(4, 2, 9))));
                context.waitTicks(45);
                var rotor = context.computeOnClient(mc -> mc.level.getEntitiesOfClass(BoreheadContraptionEntity.class, head).getFirst());
                float start = context.computeOnClient(mc -> {
                    if (rotor.getContraption().getBlocks().size() != 5) throw new AssertionError("Incomplete cutter head");
                    for (int x : new int[]{3, 5}) {
                        for (int z = 8; z <= 12; z++) {
                            if (!(mc.level.getBlockEntity(plot.offset(x, 1, z)) instanceof BeltBlockEntity belt)
                                    || belt.getSpeed() == 0) throw new AssertionError("Missing or stopped tread");
                        }
                    }
                    return rotor.getAngle(1);
                });
                context.takeScreenshot("excavator");
                context.waitTicks(9);
                float end = context.computeOnClient(mc -> {
                    if (!rotor.isAlive() || mc.level.getEntity(rotor.getId()) != rotor) throw new AssertionError("Lost borehead");
                    return rotor.getAngle(1);
                });
                if (!(Math.abs(end - start) > 3)) throw new AssertionError("Borehead stayed at " + start);
                context.takeScreenshot("excavator-turned");
            } finally {
                world.getServer().runOnServer(server -> rig.close());
            }
        }
    }
}
