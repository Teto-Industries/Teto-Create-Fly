package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.schematics.SchematicItem;
import com.zurrtum.create.foundation.utility.CreatePaths;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.nio.file.Files;

public final class VertibirdTests {
    @GameTest
    public void importVertibird(GameTestHelper helper) throws IOException {
        var template = upload(helper.getLevel());
        var saved = template.save(new CompoundTag());
        var blocks = saved.getListOrEmpty("blocks");
        long materials = blocks.compoundStream().filter(block -> block.getCompoundOrEmpty("nbt")
                .getCompoundOrEmpty("Material").contains("id")).count();
        if (materials != 31) throw helper.assertionException("Expected 31 upgraded Copycat materials, got " + materials);
        helper.succeed();
    }

    static StructureTemplate upload(ServerLevel level) throws IOException {
        var dir = Files.createDirectories(CreatePaths.UPLOADED_SCHEMATICS_DIR);
        var owner = Files.createTempDirectory(dir, "vb01-").getFileName().toString();
        var file = "vertibird.nbt";
        try (var input = VertibirdTests.class.getResourceAsStream("/schematics/vb01/" + file)) {
            Files.copy(input, dir.resolve(owner).resolve(file));
            var blueprint = AllItems.SCHEMATIC.getDefaultInstance();
            blueprint.set(AllDataComponents.SCHEMATIC_OWNER, owner);
            blueprint.set(AllDataComponents.SCHEMATIC_FILE, file);
            return SchematicItem.loadSchematic(level, blueprint);
        } finally {
            for (var root : java.util.List.of(dir, CreatePaths.UPLOADED_SCHEMATICS_BACKUPS_DIR)) {
                Files.deleteIfExists(root.resolve(owner).resolve(file));
                Files.deleteIfExists(root.resolve(owner));
            }
        }
    }
}
