package com.zurrtum.create.client.content.kinetics.turntable;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.turntable.TurntableBlockEntity;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

public class TurntableHandler {
    public static void gameRenderFrame(Minecraft mc, DeltaTracker delta) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (mc.gameMode == null || level == null || player == null || !player.onGround() || mc.isPaused()
            || level.tickRateManager().isFrozen()) {
            return;
        }
        BlockPos pos = player.getOnPos();
        if (!level.getBlockState(pos).is(AllBlocks.TURNTABLE)) {
            return;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof TurntableBlockEntity turnTable)) {
            return;
        }
        float tickSpeed = level.tickRateManager().tickrate() / 20;
        float speed = turnTable.getSpeed() * (2 / 3f) * tickSpeed * delta.getRealtimeDeltaTicks();
        if (speed == 0) {
            return;
        }
        double radius = player.position().distanceTo(Vec3.atCenterOf(pos));
        if (radius > 0.25) {
            speed *= (float) Mth.clamp((0.5 - radius) * 2, 0, 1);
        }
        player.setYRot(player.getYRot() - speed);
        player.yBodyRot -= speed;
    }
}
