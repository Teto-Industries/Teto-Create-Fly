package com.zurrtum.create.content.schematics;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.state.StateHolder;

public final class SchematicBlockStates {
    private SchematicBlockStates() {}

    public static void upgrade(CompoundTag nbt) {
        // Unversioned structures can use either palette format. Don't invent a DFU source version.
        nbt.getList("palette").ifPresent(SchematicBlockStates::upgradePalette);
        for (var palette : nbt.getListOrEmpty("palettes")) {
            if (palette instanceof ListTag states) {
                upgradePalette(states);
            }
        }
        // Structure DFU doesn't know about modded block entity payloads. Limit renames to
        // known block states: Name and Properties also occur in unrelated NBT (e.g. profiles).
        nbt.getListOrEmpty("blocks").compoundStream().forEach(block ->
            block.getCompound("nbt").ifPresent(SchematicBlockStates::upgradeBlockEntity));
    }

    private static void upgradeBlockEntity(CompoundTag data) {
        switch (data.getStringOr("id", "")) {
            case "create:redstone_link", "simulated:directional_linked_receiver", "simulated:modulating_linked_receiver" -> {
                if (data.get("LastKnownPosition") instanceof LongTag packed) {
                    data.store("LastKnownPosition", BlockPos.CODEC, BlockPos.of(packed.longValue()));
                }
            }
            case "create:copycat", "create:water_wheel", "create:large_water_wheel" ->
                data.getCompound("Material").ifPresent(SchematicBlockStates::upgradeBlockState);
            case "simulated:steering_wheel" -> {
                data.getCompound("Material").ifPresent(SchematicBlockStates::upgradeBlockState);
                data.getCompound("simulated_legacy_data").flatMap(legacy -> legacy.getCompound("Material"))
                    .ifPresent(SchematicBlockStates::upgradeBlockState);
            }
        }
    }

    private static void upgradePalette(ListTag palette) {
        palette.compoundStream().forEach(SchematicBlockStates::upgradeBlockState);
    }

    private static void upgradeBlockState(CompoundTag state) {
        if (state.contains(StateHolder.ID_TAG) || state.getString(NbtUtils.LEGACY_BLOCK_STATE_ID_TAG).isEmpty()) {
            return;
        }
        state.put(StateHolder.ID_TAG, state.remove(NbtUtils.LEGACY_BLOCK_STATE_ID_TAG));
        state.getCompound(NbtUtils.LEGACY_BLOCKSTATE_PROPERTY_TAG).ifPresent(properties -> {
            state.remove(NbtUtils.LEGACY_BLOCKSTATE_PROPERTY_TAG);
            if (!state.contains(StateHolder.PROPERTIES_TAG)) {
                state.put(StateHolder.PROPERTIES_TAG, properties);
            }
        });
    }
}
