package dev.eriksonn.aeronautics.gametest;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.content.components.TireLike;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class WheelGameTests {
    @GameTest
    public void minimumFrictionFloorsWheelDamping(final GameTestHelper helper) {
        final JsonObject data = new JsonObject();
        data.addProperty("radius", 0.75f);
        final TireLike legacy = TireLike.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow();
        if (legacy.minimumFriction() != 0.0f || WheelMountBlockEntity.dampingFriction(legacy, 0.0) != 0.1) {
            throw helper.assertionException("Tires without minimumFriction must retain the original low-grip response");
        }

        data.addProperty("minimumFriction", 0.75f);
        final TireLike grippy = TireLike.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow();
        if (WheelMountBlockEntity.dampingFriction(grippy, 0.0) != 0.75) {
            throw helper.assertionException("Tire minimum must apply after the surface friction adjustment");
        }
        if (WheelMountBlockEntity.dampingFriction(grippy, 1.25) != 1.25) {
            throw helper.assertionException("Tire minimum must not cap higher surface grip");
        }
        helper.succeed();
    }
}
