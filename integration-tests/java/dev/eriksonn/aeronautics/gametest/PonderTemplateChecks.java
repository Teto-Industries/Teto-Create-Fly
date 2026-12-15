package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.ponder.foundation.registration.PonderSceneRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;

final class PonderTemplateChecks {
    private static final Set<String> MODULES = Set.of("aeronautics", "simulated", "offroad");
    private static final Identifier BOREHEAD = Identifier.parse("offroad:ponder/borehead_bearing.nbt");
    private static final Identifier ASSEMBLER = Identifier.parse("simulated:ponder/physics_assembler/intro.nbt");

    static void checkAll(ResourceManager resources) {
        var templates = resources.listResources("ponder", id -> MODULES.contains(id.getNamespace())
                && id.getPath().endsWith(".nbt"));
        if (templates.size() != 57 || !templates.containsKey(BOREHEAD) || !templates.containsKey(ASSEMBLER)) {
            throw new AssertionError("Expected all 57 Ponder templates, got " + templates.keySet());
        }
        for (var id : templates.keySet()) {
            var schematic = id.withPath(path -> path.substring("ponder/".length(), path.length() - ".nbt".length()));
            var saved = PonderSceneRegistry.loadSchematic(resources, schematic).save(new CompoundTag());
            if (saved.getListOrEmpty("palette").compoundStream()
                    .allMatch(state -> NbtUtils.readBlockState(BuiltInRegistries.BLOCK, state).isAir())) {
                throw new AssertionError(id + " has no non-air palette entries");
            }
            checkStates(id, saved);
            if (id.equals(BOREHEAD)) {
                long iron = saved.getListOrEmpty("blocks").compoundStream()
                        .filter(block -> block.getCompoundOrEmpty("nbt").read("Material", BlockState.CODEC)
                                .filter(state -> state.is(AllBlocks.INDUSTRIAL_IRON_BLOCK)).isPresent()).count();
                if (iron != 12) {
                    throw new AssertionError(id + " expected 12 industrial iron Copycat materials, got " + iron);
                }
            }
        }
        checkUnversionedAssembler(resources);
    }

    private static void checkStates(Identifier id, Tag tag) {
        if (tag instanceof CompoundTag compound) {
            if (compound.contains("Name") || compound.contains("Properties")) {
                throw new AssertionError(id + " retained legacy state " + compound);
            }
            compound.values().forEach(child -> checkStates(id, child));
        } else if (tag instanceof ListTag list) {
            list.forEach(child -> checkStates(id, child));
        }
    }

    private static void checkUnversionedAssembler(ResourceManager resources) {
        try (var input = resources.open(ASSEMBLER)) {
            var raw = NbtIo.readCompressed(input, NbtAccounter.create(1 << 20));
            raw.remove("DataVersion");
            var bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(raw, bytes);
            var template = PonderSceneRegistry.loadSchematic(new ByteArrayInputStream(bytes.toByteArray()));
            var palette = template.save(new CompoundTag()).getListOrEmpty("palette");
            if (palette.compoundStream().noneMatch(state -> "simulated:physics_assembler".equals(state.getStringOr("id", ""))
                    && "east".equals(state.getCompoundOrEmpty("properties").getStringOr("facing", "")))) {
                throw new AssertionError("Unversioned assembler lost its block or facing");
            }
        } catch (IOException e) {
            throw new AssertionError(ASSEMBLER.toString(), e);
        }
    }
}
