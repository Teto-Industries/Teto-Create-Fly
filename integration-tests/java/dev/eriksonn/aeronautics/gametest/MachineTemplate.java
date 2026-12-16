package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.content.schematics.SchematicBlockStates;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;

final class MachineTemplate {
    static void place(ServerLevel level, BlockPos origin, String resource, int blocks, int blockEntities) {
        try (var input = MachineTemplate.class.getResourceAsStream(resource)) {
            if (input == null) throw new IllegalStateException("Missing machine " + resource);
            var raw = NbtIo.readCompressed(input, NbtAccounter.create(8 << 20));
            int current = SharedConstants.getCurrentVersion().dataVersion().version();
            int version = NbtUtils.getDataVersion(raw, current);
            var data = DataFixTypes.STRUCTURE.update(DataFixers.getDataFixer(), raw, version, current);
            SchematicBlockStates.upgrade(data);
            var template = new StructureTemplate();
            template.load(BuiltInRegistries.BLOCK, data);
            // Scene entities (including display items) are not part of the working vehicle.
            place(level, origin, template, false, blocks, blockEntities);
        } catch (IOException e) {
            throw new UncheckedIOException(resource, e);
        }
    }

    static void place(ServerLevel level, BlockPos origin, StructureTemplate template, boolean entities,
                      int blocks, int blockEntities) {
        var settings = new StructurePlaceSettings().setKnownShape(true).setIgnoreEntities(!entities);
        // Same update flags as TestInstanceBlockEntity: do not run machinery in a half-built scene.
        if (!template.placeInWorld(level, origin, origin, settings, level.getRandom(), 818)) {
            throw new IllegalStateException("Could not place machine at " + origin);
        }
        var saved = template.save(new CompoundTag());
        int placed = 0;
        int loaded = 0;
        for (var entry : saved.getListOrEmpty("blocks").compoundStream().toList()) {
            var xyz = entry.getListOrEmpty("pos");
            var pos = origin.offset(xyz.getIntOr(0, 0), xyz.getIntOr(1, 0), xyz.getIntOr(2, 0));
            if (!level.isEmptyBlock(pos)) placed++;
            if (entry.contains("nbt") && level.getBlockEntity(pos) != null) loaded++;
        }
        if (placed != blocks || loaded != blockEntities) {
            throw new IllegalStateException("Placed " + placed + "/" + blocks + " blocks and " + loaded + "/"
                    + blockEntities + " block entities at " + origin);
        }
    }
}
