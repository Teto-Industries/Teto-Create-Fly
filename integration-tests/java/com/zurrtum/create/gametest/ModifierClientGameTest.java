package com.zurrtum.create.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.AllKeys;
import com.zurrtum.create.client.content.kinetics.turntable.TurntableHandler;
import com.zurrtum.create.content.kinetics.turntable.TurntableBlockEntity;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;

public final class ModifierClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        context.runOnClient(client -> {
            var sneak = client.options.keyShift;
            var shift = AllKeys.SHIFT_MODIFIER;
            var original = InputConstants.getKey(shift.saveString());
            var shared = InputConstants.getKey(sneak.saveString());
            try {
                shift.setKey(shared);
                KeyMapping.resetMapping();
                KeyMapping.set(shared, true);
                if (!shift.isDown() || !sneak.isDown()) {
                    throw new AssertionError("Create and sneak did not share the same key");
                }
                KeyMapping.set(shared, false);
                shift.setKey(InputConstants.UNKNOWN);
                KeyMapping.resetMapping();
                KeyMapping.set(shared, true);
                if (!sneak.isDown() || shift.isDown() || AllKeys.shiftDown()) {
                    throw new AssertionError("Unbinding the modifier interfered with sneak");
                }
            } finally {
                KeyMapping.set(shared, false);
                shift.setKey(original);
                KeyMapping.resetMapping();
            }
        });
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            context.runOnClient(client -> {
                var player = client.player;
                var pos = player.blockPosition();
                client.level.setBlockAndUpdate(pos, AllBlocks.TURNTABLE.defaultBlockState());
                var table = (TurntableBlockEntity) client.level.getBlockEntity(pos);
                table.setSpeed(30);
                player.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                player.setOnGround(true);
                float yaw = player.getYRot();
                float body = player.yBodyRot;
                TurntableHandler.gameRenderFrame(client, DeltaTracker.ONE);
                if (Math.abs(player.getYRot() - yaw + 20) > 0.001f || Math.abs(player.yBodyRot - body + 20) > 0.001f) {
                    throw new AssertionError("Turntable yaw/body deltas: " + (player.getYRot() - yaw)
                            + "/" + (player.yBodyRot - body));
                }
                for (int fps : new int[]{20, 60}) {
                    var timer = new DeltaTracker.Timer(20, 0, ms -> ms);
                    player.setYRot(0);
                    player.yBodyRot = 0;
                    for (int frame = 1; frame <= fps; frame++) {
                        long now = frame * 1000L / fps;
                        timer.advanceGameTime(now);
                        timer.advanceRealTime(now);
                        TurntableHandler.gameRenderFrame(client, timer);
                    }
                    if (Math.abs(player.getYRot() + 400) > 0.001f || Math.abs(player.yBodyRot + 400) > 0.001f) {
                        throw new AssertionError("One second at " + fps + " FPS rotated by " + player.getYRot());
                    }
                }
                var ticks = client.level.tickRateManager();
                ticks.setFrozen(true);
                try {
                    float frozenYaw = player.getYRot();
                    TurntableHandler.gameRenderFrame(client, DeltaTracker.ONE);
                    if (player.getYRot() != frozenYaw) {
                        throw new AssertionError("Frozen turntable rotated the player");
                    }
                } finally {
                    ticks.setFrozen(false);
                }
                player.setYRot(yaw - 20);
                player.yBodyRot = body - 20;
                player.setPos(player.getX() + 0.375, player.getY(), player.getZ());
                TurntableHandler.gameRenderFrame(client, DeltaTracker.ONE);
                if (Math.abs(player.getYRot() - yaw + 25) > 0.001f) {
                    throw new AssertionError("Turntable did not attenuate rotation near the edge");
                }
                player.setOnGround(false);
                TurntableHandler.gameRenderFrame(client, DeltaTracker.ONE);
                if (Math.abs(player.getYRot() - yaw + 25) > 0.001f) {
                    throw new AssertionError("Turntable rotated an airborne player");
                }
            });
        }
    }
}
