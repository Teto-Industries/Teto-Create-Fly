package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import dev.ryanhcode.sable.util.BoundedBitVolume3i;
import dev.simulated_team.simulated.content.navigation_targets.lodestone_compass_compatability.ClientLodestonePositions;
import dev.simulated_team.simulated.index.SimDataComponents;
import dev.simulated_team.simulated.util.hold_interaction.BlockHoldInteraction;
import dev.simulated_team.simulated.util.hold_interaction.HoldInteractionManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.properties.numeric.CompassAngleState;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class GameplayParityClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.level != null && mc.player.connection.hasClientLoaded());
            context.waitTicks(10);
            context.runOnClient(GameplayParityClientTest::freeze);
            context.runOnClient(GameplayParityClientTest::hold);
            context.runOnClient(GameplayParityClientTest::compass);
            context.runOnClient(GameplayParityClientTest::water);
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

    private static void compass(Minecraft mc) {
        var id = UUID.randomUUID();
        var positions = ClientLodestonePositions.clientPositions.get(mc.level).CLIENT_LODESTONE_MAP;
        var angle = new CompassAngleState(false, CompassAngleState.CompassTarget.LODESTONE);
        var origin = mc.player.blockPosition();
        var tracked = Items.COMPASS.getDefaultInstance();
        tracked.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(
                Optional.of(GlobalPos.of(mc.level.dimension(), origin.north(40))), true));
        tracked.set(SimDataComponents.LODESTONE_COMPASS_SUBLEVEL_TRACKER, id);
        try {
            for (var pos : List.of(origin.east(40), origin.west(40))) {
                positions.put(id, new Vector3d(pos.getX(), pos.getY(), pos.getZ()));
                var control = Items.COMPASS.getDefaultInstance();
                control.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(
                        Optional.of(GlobalPos.of(mc.level.dimension(), pos)), true));
                float expected = angle.get(control, mc.level, mc.player, 0);
                float actual = angle.get(tracked, mc.level, mc.player, 0);
                if (expected != actual) {
                    throw new AssertionError("Moving lodestone at " + pos + ": expected " + expected + ", got " + actual);
                }
            }
        } finally {
            positions.remove(id);
        }
    }

    private static void water(Minecraft mc) {
        var level = mc.level;
        var camera = mc.gameRenderer.mainCamera();
        var pos = camera.blockPosition().immutable();
        var original = level.getBlockState(pos);
        var above = level.getBlockState(pos.above());
        var regions = WaterOcclusionContainer.getContainer(level);
        if (regions == null) throw new AssertionError("No client water occlusion container");
        try {
            level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.WATER.defaultBlockState());
            var cabin = regions.addRegion(BoundedBitVolume3i.fromBlocks(Set.of(pos)));
            try {
                if (camera.getFluidInCamera() != FogType.NONE) throw new AssertionError("Underwater fog in cabin");
            } finally {
                regions.removeRegion(cabin);
            }
            if (camera.getFluidInCamera() != FogType.WATER) throw new AssertionError("No fog after flooding");
        } finally {
            level.setBlockAndUpdate(pos, original);
            level.setBlockAndUpdate(pos.above(), above);
        }
    }
}
