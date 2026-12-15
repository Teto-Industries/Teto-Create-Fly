package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.simulated_team.simulated.util.hold_interaction.BlockHoldInteraction;
import dev.simulated_team.simulated.util.hold_interaction.HoldInteractionManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public final class GameplayParityClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.level != null && mc.player.connection.hasClientLoaded());
            context.waitTicks(10);
            context.runOnClient(GameplayParityClientTest::freeze);
            context.runOnClient(GameplayParityClientTest::hold);
        }
    }

    private static void freeze(Minecraft mc) {
        var player = mc.player;
        var plots = SubLevelContainer.getContainer(mc.level);
        var deck = (ClientSubLevel) plots.allocateNewSubLevel(new Pose3d());
        var freeze = (PlayerFreezeExtension) player;
        var start = player.position();
        var target = start.add(0, 3, 0);
        try {
            var center = deck.getPlot().getCenterBlock();
            deck.logicalPose().position().set(target.x, target.y, target.z);
            deck.logicalPose().rotationPoint().set(center.getX(), center.getY(), center.getZ());
            deck.updateLastPose();
            freeze.sable$freezeTo(deck.getUniqueId(), new Vector3d(center.getX(), center.getY(), center.getZ()));
            player.setDeltaMovement(0, -0.5, 0);
            int ticks = player.tickCount;
            player.tick();
            if (player.tickCount != ticks || !player.position().equals(start)
                    || !deck.getUniqueId().equals(freeze.sable$getFrozenToSubLevel())) {
                throw new AssertionError("Player ticked before deck finalized");
            }
            player.setDeltaMovement(Vec3.ZERO);
            deck.setFinalized();
            player.tick();
            if (freeze.sable$getFrozenToSubLevel() != null || player.position().distanceTo(target) > 0.1) {
                throw new AssertionError("Player did not rejoin deck at " + target + ": " + player.position());
            }
        } finally {
            freeze.sable$freezeTo(null, null);
            ((EntityMovementExtension) player).sable$setTrackingSubLevel(null);
            player.setPos(start);
            player.setDeltaMovement(Vec3.ZERO);
            plots.removeSubLevel(deck, SubLevelRemovalReason.REMOVED);
        }
    }

    private static void hold(Minecraft mc) {
        var player = mc.player;
        var original = player.input.keyPresses;
        try {
            player.input.keyPresses = new Input(true, false, false, false, false, true, false);
            HoldInteractionManager.start(new BlockHoldInteraction() {
                @Override public int getCrouchBlockingTicks() { return 1; }
            });
            HoldInteractionManager.tick(mc.level, player);
            player.sendChanges();
            if (player.isShiftKeyDown() || player.getLastSentInput().shift()
                    || !player.getLastSentInput().forward() || !HoldInteractionManager.unblockedShift()) {
                throw new AssertionError("Cockpit Shift leaked to crouch or control input was lost");
            }
            HoldInteractionManager.stop();
            HoldInteractionManager.tick(mc.level, player);
            player.sendChanges();
            if (!player.isShiftKeyDown() || !player.getLastSentInput().shift()) {
                throw new AssertionError("Shift did not resume after release");
            }
        } finally {
            HoldInteractionManager.stop();
            player.input.keyPresses = original;
            HoldInteractionManager.tick(mc.level, player);
            player.sendChanges();
        }
    }
}
