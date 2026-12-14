package com.zurrtum.create.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.zurrtum.create.client.AllKeys;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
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
    }
}
