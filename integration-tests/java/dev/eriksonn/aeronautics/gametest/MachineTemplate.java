package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.content.decoration.copycat.CopycatBlockEntity;
import com.zurrtum.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.zurrtum.create.content.redstone.link.ServerLinkBehaviour;
import com.zurrtum.create.content.schematics.SchematicBlockStates;
import com.zurrtum.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.state.BlockState;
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
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        int placed = 0;
        int loaded = 0;
        for (var entry : saved.getListOrEmpty("blocks").compoundStream().toList()) {
            var pos = origin.offset(relativePos(entry));
            if (!level.isEmptyBlock(pos)) placed++;
            if (!entry.contains("nbt")) continue;
            var entity = level.getBlockEntity(pos);
            if (entity == null) throw new IllegalStateException("Missing block entity at " + pos);
            loaded++;
            var data = entry.getCompoundOrEmpty("nbt");
            if (data.contains("Material") && entity instanceof CopycatBlockEntity panel
                    && !data.read("Material", BlockState.CODEC).orElseThrow().equals(panel.getMaterial())) {
                throw new IllegalStateException("Copycat lost its material at " + pos);
            }
            if (data.contains("LastKnownPosition")) {
                var link = entity instanceof SmartBlockEntity smart ? smart.getBehaviour(ServerLinkBehaviour.TYPE) : null;
                if (link == null
                        || !data.read("FrequencyFirst", Frequency.CODEC, ops).orElseThrow().equals(link.frequencyFirst)
                        || !data.read("FrequencyLast", Frequency.CODEC, ops).orElseThrow().equals(link.frequencyLast)) {
                    throw new IllegalStateException("Link lost its frequencies at " + pos);
                }
            }
        }
        if (placed != blocks || loaded != blockEntities) {
            throw new IllegalStateException("Placed " + placed + "/" + blocks + " blocks and " + loaded + "/"
                    + blockEntities + " block entities at " + origin);
        }
    }

    static BlockPos relativePos(CompoundTag entry) {
        var xyz = entry.getListOrEmpty("pos");
        return new BlockPos(xyz.getInt(0).orElseThrow(), xyz.getInt(1).orElseThrow(), xyz.getInt(2).orElseThrow());
    }
}
