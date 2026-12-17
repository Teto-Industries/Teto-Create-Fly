package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.foundation.utility.CreatePaths;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.teto.restart.SchematicFile;
import dev.teto.restart.SchematicRig;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class SchematicDataTests {
    static void entityFrames(ServerLevel level, SchematicRig rig) {
        var bearing = (SwivelBearingBlockEntity) level.getBlockEntity(rig.origin());
        var pivot = bearing.getPlatePos();
        var child = Sable.HELPER.getContaining(level, pivot);
        var local = Vec3.atCenterOf(pivot.east());
        var world = child.logicalPose().transformPosition(local.add(0, 1, 0));
        var cargo = new ArmorStand(level, local.x, local.y, local.z);
        var rider = new ArmorStand(level, world.x, world.y, world.z);
        try {
            if (!level.addFreshEntity(cargo) || !level.addFreshEntity(rider)) {
                throw new AssertionError("Cannot populate schematic deck");
            }
            ((EntityMovementExtension) rider).sable$setTrackingSubLevel(child);
            try (var file = SchematicFile.save(level, rig.origin(), rig.origin().east(5).above(2))) {
                var root = file.read();
                var occupants = stands(root);
                var loads = root.getListOrEmpty("sub_levels").compoundStream().flatMap(tag -> stands(tag).stream()).toList();
                var expected = world.subtract(Vec3.atLowerCornerOf(rig.origin()));
                if (!occupants.equals(List.of(expected)) || !loads.equals(List.of(new Vec3(1.5, 0.5, 0.5)))
                        || file.load(level, rig.origin().south(5), Rotation.NONE, Mirror.NONE).isErrored()) {
                    throw new AssertionError("Mixed schematic entity grids: " + occupants + " / " + loads);
                }
            }
        } finally {
            cargo.discard();
            rider.discard();
        }
    }

    private static List<Vec3> stands(CompoundTag template) {
        return template.getListOrEmpty("entities").compoundStream()
                .filter(tag -> tag.getCompound("nbt").orElseThrow().getStringOr("id", "").equals("minecraft:armor_stand"))
                .map(tag -> tag.read("pos", Vec3.CODEC).orElseThrow()).toList();
    }

    static void invalidPalette(ServerLevel level, SchematicFile file, BlockPos target) {
        var original = file.read();
        var raw = original.copy();
        var child = raw.getListOrEmpty("sub_levels").getCompound(0).orElseThrow();
        var palette = child.getList("palette").orElseThrow();
        var stone = palette.compoundStream().filter(state -> "minecraft:stone".equals(state.getStringOr("id", "")))
                .findFirst().orElseThrow();
        var valid = palette.copy();
        try {
            // Corrupt the cap, not an attachment: the rest of the child can still print.
            stone.remove("id");
            file.write(raw);
            SchematicServerTests.reject(level, file.load(level, target, Rotation.NONE, Mirror.NONE), 0);

            var alternatives = new ListTag();
            alternatives.add(valid);
            stone.putString("id", "teto:missing_cap");
            alternatives.add(palette);
            child.remove("palette");
            child.put("palettes", alternatives);
            file.write(raw);
            SchematicServerTests.reject(level, file.load(level, target, Rotation.NONE, Mirror.NONE), 0);
        } finally {
            file.write(original);
        }
    }

    static void mixedVersions(ServerLevel level, SchematicFile file, BlockPos target) {
        var original = file.read();
        var raw = original.copy();
        int current = SharedConstants.getCurrentVersion().dataVersion().version();
        raw.putInt("DataVersion", current - 1);
        raw.putBoolean("SkipUpdate", true);
        var children = raw.getListOrEmpty("sub_levels");
        var old = children.getCompound(0).orElseThrow();
        old.putInt("DataVersion", current - 1);
        var future = children.getCompound(1).orElseThrow();
        future.putInt("DataVersion", current + 1);
        var backup = CreatePaths.UPLOADED_SCHEMATICS_BACKUPS_DIR.resolve(
                CreatePaths.UPLOADED_SCHEMATICS_DIR.relativize(file.path()));
        try (var saved = new SchematicFile(backup)) {
            file.write(raw);
            if (file.load(level, target, Rotation.NONE, Mirror.NONE).isErrored() || !saved.read().equals(raw)) {
                throw new AssertionError("Mixed-version schematic not backed up or loaded correctly");
            }
            var disk = file.read();
            var result = disk.getListOrEmpty("sub_levels");
            var upgraded = result.getCompound(0).orElseThrow();
            if (disk.getIntOr("DataVersion", -1) != current - 1 || !disk.getBooleanOr("SkipUpdate", false)
                    || upgraded.getIntOr("DataVersion", -1) != current || !future.equals(result.get(1))) {
                throw new AssertionError("Child upgrade changed a skipped root or newer sibling");
            }
            for (var key : List.of("uuid", "position", "orientation")) {
                if (!old.get(key).equals(upgraded.get(key))) throw new AssertionError("Upgrade changed " + key);
            }
        } finally {
            file.write(original);
        }
    }
}
