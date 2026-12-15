package com.zurrtum.create.foundation;

import com.google.common.collect.MapMaker;
import net.minecraft.core.BlockPos;

import java.util.concurrent.ConcurrentMap;

/** A position can have many independent consumers. Never retain their levels or handlers here. */
public final class InventoryVersion {
    private static final ConcurrentMap<BlockPos, InventoryVersion> VERSIONS = new MapMaker().weakValues().makeMap();
    private volatile boolean valid = true;

    private InventoryVersion() {
    }

    public static InventoryVersion at(BlockPos pos) {
        return VERSIONS.computeIfAbsent(pos.immutable(), ignored -> new InventoryVersion());
    }

    public static void invalidate(BlockPos pos) {
        InventoryVersion version = VERSIONS.remove(pos);
        if (version != null) {
            version.valid = false;
        }
    }

    public boolean isValid() {
        return valid;
    }
}
