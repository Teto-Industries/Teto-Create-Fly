package dev.teto.restart;

import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.content.schematics.SchematicExport;
import com.zurrtum.create.content.schematics.SchematicItem;
import com.zurrtum.create.content.schematics.SchematicPrinter;
import com.zurrtum.create.AllHandle;
import com.zurrtum.create.foundation.utility.CreatePaths;
import dev.ryanhcode.sable.api.schematic.SubLevelSchematicSerializationContext;
import dev.ryanhcode.sable.compatibility.create.schematics.SchematicPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Exercise the on-disk upload format and the same privileged printer path as creative instant print. */
public record SchematicFile(Path path) implements AutoCloseable {
    private static final String OWNER = "teto-roundtrip";

    public static SchematicFile save(ServerLevel level, BlockPos from, BlockPos to) {
        var result = SchematicExport.saveSchematic(CreatePaths.UPLOADED_SCHEMATICS_DIR.resolve(OWNER),
                UUID.randomUUID().toString(), false, level, from, to);
        checkContext();
        if (result == null) throw new AssertionError("Schematic export failed at " + from);
        return new SchematicFile(result.file());
    }

    public CompoundTag read() {
        try (var input = Files.newInputStream(path)) {
            return NbtIo.readCompressed(input, NbtAccounter.create(8 << 20));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    List<UUID> childIds() {
        return read().getListOrEmpty("sub_levels").stream()
                .map(tag -> ((CompoundTag) tag).read("uuid", UUIDUtil.CODEC).orElseThrow()).toList();
    }

    public void duplicateChildId() {
        var raw = read();
        var children = raw.getListOrEmpty("sub_levels");
        var first = children.getCompound(0).orElseThrow();
        children.getCompound(1).orElseThrow().put("uuid", first.get("uuid").copy());
        write(raw);
    }

    public void write(CompoundTag raw) {
        try (var out = Files.newOutputStream(path)) {
            NbtIo.writeCompressed(raw, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public ItemStack blueprint(ServerLevel level, BlockPos anchor, Rotation rotation, Mirror mirror) {
        var item = SchematicItem.create(level, path.getFileName().toString(), OWNER);
        item.set(AllDataComponents.SCHEMATIC_DEPLOYED, true);
        item.set(AllDataComponents.SCHEMATIC_ANCHOR, anchor);
        item.set(AllDataComponents.SCHEMATIC_ROTATION, rotation);
        item.set(AllDataComponents.SCHEMATIC_MIRROR, mirror);
        return item;
    }

    public SchematicPrinter load(ServerLevel level, BlockPos anchor, Rotation rotation, Mirror mirror) {
        var item = blueprint(level, anchor, rotation, mirror);
        var printer = new SchematicPrinter();
        printer.loadSchematic(item, level, false);
        checkContext();
        if (!printer.isLoaded()) throw new AssertionError("Printer failed to load " + path);
        return printer;
    }

    public void print(ServerLevel level, BlockPos anchor, Rotation rotation, Mirror mirror) {
        var printer = load(level, anchor, rotation, mirror);
        if (printer.isErrored() || !SchematicPlacement.place(level, printer, false, () -> AllHandle.printSchematic(level, printer))) {
            throw new AssertionError("Placement failed at " + anchor);
        }
        checkContext();
    }

    public static void checkContext() {
        if (SubLevelSchematicSerializationContext.getCurrentContext() != null) {
            throw new AssertionError("Leaked schematic serialization context");
        }
    }

    @Override
    public void close() {
        try {
            Files.delete(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
