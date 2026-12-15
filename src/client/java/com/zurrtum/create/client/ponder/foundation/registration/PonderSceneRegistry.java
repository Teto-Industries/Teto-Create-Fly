package com.zurrtum.create.client.ponder.foundation.registration;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.zurrtum.create.client.ponder.Ponder;
import com.zurrtum.create.client.ponder.api.level.PonderLevel;
import com.zurrtum.create.client.ponder.api.registration.SceneRegistryAccess;
import com.zurrtum.create.client.ponder.api.registration.StoryBoardEntry;
import com.zurrtum.create.client.ponder.api.scene.SceneBuilder;
import com.zurrtum.create.client.ponder.foundation.PonderIndex;
import com.zurrtum.create.client.ponder.foundation.PonderScene;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.zip.GZIPInputStream;

public class PonderSceneRegistry implements SceneRegistryAccess {

    private final PonderLocalization localization;
    private final Multimap<Identifier, StoryBoardEntry> scenes;

    private boolean allowRegistration = true;

    public PonderSceneRegistry(PonderLocalization localization) {
        this.localization = localization;
        scenes = LinkedHashMultimap.create();
    }

    public void clearRegistry() {
        scenes.clear();
        allowRegistration = true;
    }

    //

    public void addStoryBoard(StoryBoardEntry entry) {
        if (!allowRegistration) {
            throw new IllegalStateException("Registration Phase has already ended!");
        }

        scenes.put(entry.getComponent(), entry);
    }

    //

    @Override
    public Collection<Map.Entry<Identifier, StoryBoardEntry>> getRegisteredEntries() {
        return scenes.entries();
    }

    @Override
    public boolean doScenesExistForId(Identifier id) {
        return scenes.containsKey(id);
    }

    //

    @Override
    public List<PonderScene> compile(Identifier id) {
        if (PonderIndex.editingModeActive()) {
            PonderIndex.reload();
        }

        Collection<StoryBoardEntry> entries = scenes.get(id);

        if (entries.isEmpty()) {
            return Collections.emptyList();
        }

        return compile(entries);

    }

    @Override
    public List<PonderScene> compile(Collection<StoryBoardEntry> entries) {
        if (PonderIndex.editingModeActive()) {
            localization.clearShared();
            PonderIndex.gatherSharedText();
        }

        List<PonderScene> scenes = new ArrayList<>();

        Minecraft mc = Minecraft.getInstance();
        ClientLevel clientLevel = mc.level;
        ParticleResources particleResources = mc.particleEngine.resourceManager;
        for (StoryBoardEntry storyBoard : entries) {
            StructureTemplate activeTemplate = loadSchematic(storyBoard.getSchematicLocation());
            PonderLevel level = new PonderLevel(BlockPos.ZERO, clientLevel, particleResources);
            activeTemplate.placeInWorld(
                level,
                BlockPos.ZERO,
                BlockPos.ZERO,
                new StructurePlaceSettings(),
                level.getRandom(),
                Block.UPDATE_CLIENTS
            );
            level.createBackup();
            PonderScene scene = compileScene(localization, storyBoard, level);
            scene.begin();
            scenes.add(scene);
        }

        return scenes;
    }

    public static PonderScene compileScene(
        PonderLocalization localization,
        StoryBoardEntry sb,
        @Nullable PonderLevel level
    ) {
        PonderScene scene = new PonderScene(
            level,
            localization,
            sb.getNamespace(),
            sb.getComponent(),
            sb.getTags(),
            sb.getOrderingEntries()
        );
        SceneBuilder builder = scene.builder();
        sb.getBoard().program(builder, scene.getSceneBuildingUtil());
        return scene;
    }

    public static StructureTemplate loadSchematic(Identifier location) {
        return loadSchematic(Minecraft.getInstance().getResourceManager(), location);
    }

    public static StructureTemplate loadSchematic(ResourceManager resourceManager, Identifier location) {
        String namespace = location.getNamespace();
        String path = "ponder/" + location.getPath() + ".nbt";
        Identifier location1 = Identifier.fromNamespaceAndPath(namespace, path);

        Optional<Resource> optionalResource = resourceManager.getResource(location1);
        if (optionalResource.isEmpty()) {
            Ponder.LOGGER.error("Ponder schematic missing: " + location1);

            return new StructureTemplate();
        }

        Resource resource = optionalResource.get();
        try (InputStream inputStream = resource.open()) {
            return loadSchematic(inputStream);
        } catch (IOException | RuntimeException e) {
            Ponder.LOGGER.error("Failed to read or migrate Ponder schematic: " + location1, e);
        }

        return new StructureTemplate();
    }

    public static StructureTemplate loadSchematic(InputStream resourceStream) throws IOException {
        StructureTemplate t = new StructureTemplate();
        DataInputStream stream = new DataInputStream(new BufferedInputStream(new GZIPInputStream(resourceStream)));
        CompoundTag nbt = NbtIo.read(stream, NbtAccounter.create(0x20000000L));
        int currentVersion = SharedConstants.getCurrentVersion().dataVersion().version();
        int version = NbtUtils.getDataVersion(nbt, currentVersion);
        if (version < currentVersion) {
            nbt = DataFixTypes.STRUCTURE.update(DataFixers.getDataFixer(), nbt, version, currentVersion);
        }
        // Unversioned structures can use either palette format. Don't invent a DFU source version.
        nbt.getList("palette").ifPresent(PonderSceneRegistry::upgradePalette);
        for (var palette : nbt.getListOrEmpty("palettes")) {
            if (palette instanceof ListTag states) {
                upgradePalette(states);
            }
        }
        // Structure DFU doesn't know about modded block entity payloads. Limit renames to
        // known block states: Name and Properties also occur in unrelated NBT (e.g. profiles).
        nbt.getListOrEmpty("blocks").compoundStream().forEach(block -> block.getCompound("nbt").ifPresent(data -> {
            data.getCompound("Material").ifPresent(PonderSceneRegistry::upgradeBlockState);
            data.getCompound("simulated_legacy_data").flatMap(legacy -> legacy.getCompound("Material"))
                .ifPresent(PonderSceneRegistry::upgradeBlockState);
        }));
        t.load(BuiltInRegistries.BLOCK, nbt);
        return t;
    }

    private static void upgradePalette(ListTag palette) {
        palette.compoundStream().forEach(PonderSceneRegistry::upgradeBlockState);
    }

    private static void upgradeBlockState(CompoundTag state) {
        if (state.contains(StateHolder.ID_TAG) || state.getString(NbtUtils.LEGACY_BLOCK_STATE_ID_TAG).isEmpty()) {
            return;
        }
        state.put(StateHolder.ID_TAG, state.remove(NbtUtils.LEGACY_BLOCK_STATE_ID_TAG));
        state.getCompound(NbtUtils.LEGACY_BLOCKSTATE_PROPERTY_TAG).ifPresent(properties -> {
            state.remove(NbtUtils.LEGACY_BLOCKSTATE_PROPERTY_TAG);
            state.put(StateHolder.PROPERTIES_TAG, properties);
        });
    }
}
