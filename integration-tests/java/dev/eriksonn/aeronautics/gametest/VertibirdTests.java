package dev.eriksonn.aeronautics.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.decoration.copycat.CopycatBlockEntity;
import com.zurrtum.create.content.schematics.SchematicBlockStates;
import com.zurrtum.create.content.schematics.SchematicItem;
import com.zurrtum.create.foundation.utility.CreatePaths;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterBlockEntity;
import dev.simulated_team.simulated.content.entities.diagram.DiagramEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.index.SimEntityTypes;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Set;

public final class VertibirdTests {
    @GameTest(maxTicks = 80)
    public void importVertibird(GameTestHelper helper) throws IOException {
        var template = upload(helper.getLevel());
        var level = helper.getLevel();
        PhysicsTestChunk.whenEntitiesReady(helper, 60, fixture -> {
            var origin = new BlockPos(960, 80, 14);
            var max = origin.offset(14, 8, 18);
            var bounds = new AABB(origin).minmax(new AABB(max)).inflate(1);
            fixture.clearOnCleanup(origin, max);
            fixture.onCleanup(() -> {
                level.getEntitiesOfClass(HoneyGlueEntity.class, bounds).forEach(Entity::discard);
                level.getEntitiesOfClass(DiagramEntity.class, bounds).forEach(Entity::discard);
            });
            MachineTemplate.place(level, origin, template, true, 269, 140);
            verifyImport(level, origin, template);
            var keyboard = (LinkedTypewriterBlockEntity) level.getBlockEntity(origin.offset(13, 2, 9));
            int bindings = keyboard.getTypewriterEntries().getSize();
            int throttle = level.getSignal(origin.offset(8, 6, 9), Direction.EAST);
            if (bindings != 10 || throttle != 15) {
                throw helper.assertionException("VB-01 imported controls: keys=" + bindings + "/10, accumulator=" + throttle + "/15");
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 260)
    public void poweredTakeoff(GameTestHelper helper) {
        VertibirdFlight.run(helper);
    }

    @GameTest(maxTicks = 580)
    public void pilotedMission(GameTestHelper helper) {
        VertibirdFlight.mission(helper);
    }

    static void verifyImport(ServerLevel level, BlockPos origin, StructureTemplate template) {
        // LastKnownPosition names the old plot until the placed link saves its new address.
        var source = new BlockPos(20481023, 124, 20483075);
        int links = 0;
        int wool = 0;
        int glass = 0;
        for (var entry : template.save(new CompoundTag()).getListOrEmpty("blocks").compoundStream().toList()) {
            var relative = MachineTemplate.relativePos(entry);
            var data = entry.getCompoundOrEmpty("nbt");
            if (data.contains("LastKnownPosition")) {
                var decoded = data.read("LastKnownPosition", BlockPos.CODEC).orElseThrow();
                if (!decoded.equals(source.offset(relative))) {
                    throw new IllegalStateException("VB-01 link at " + relative + " decoded as " + decoded);
                }
                links++;
            }
            if (level.getBlockEntity(origin.offset(relative)) instanceof CopycatBlockEntity panel) {
                if (relative.getX() == 13) {
                    if (!panel.getMaterial().is(AllBlocks.TILED_GLASS)) throw new IllegalStateException("Missing glass at " + relative);
                    glass++;
                } else {
                    if (!panel.getMaterial().is(Blocks.WOOL.gray())) throw new IllegalStateException("Missing wool at " + relative);
                    wool++;
                }
            }
        }
        if (links != 19 || wool != 27 || glass != 4) {
            throw new IllegalStateException("VB-01 links=" + links + ", gray wool=" + wool + ", tiled glass=" + glass);
        }
        var bounds = AABB.encapsulatingFullBlocks(origin, origin.offset(14, 8, 18));
        var diagrams = level.getEntitiesOfClass(DiagramEntity.class, bounds);
        if (diagrams.size() != 2
                || diagrams.stream().noneMatch(d -> d.getPos().equals(origin.offset(13, 5, 9)) && d.getDirection() == Direction.EAST)
                || diagrams.stream().noneMatch(d -> d.getPos().equals(origin.offset(12, 4, 9)) && d.getDirection() == Direction.WEST)) {
            throw new IllegalStateException("Wrong VB-01 diagram anchors: " + diagrams);
        }
        verifyGlue(level, origin);
    }

    static void verifyGlue(ServerLevel level, BlockPos origin) {
        var expected = Set.of(new AABB(9, 2, 3, 11, 9, 5), new AABB(9, 2, 14, 11, 9, 16),
                new AABB(6, 8, 3, 13, 9, 4), new AABB(6, 8, 15, 13, 9, 16),
                new AABB(9, 8, 0, 10, 9, 7), new AABB(9, 8, 12, 10, 9, 19));
        var bounds = AABB.encapsulatingFullBlocks(origin, origin.offset(14, 8, 18));
        var actual = level.getEntitiesOfClass(HoneyGlueEntity.class, bounds).stream()
                .map(glue -> glue.getBoundingBox().move(origin.multiply(-1))).toList();
        if (actual.size() != expected.size() || !actual.containsAll(expected)) {
            throw new IllegalStateException("Wrong VB-01 Honey Glue at " + origin + ": " + actual);
        }
    }

    @GameTest
    public void verticalDiagramOrientation(GameTestHelper helper) {
        var level = helper.getLevel();
        var anchor = helper.absolutePos(BlockPos.ZERO.above(3));
        var tag = new CompoundTag();
        tag.store("Pos", Vec3.CODEC, Vec3.atCenterOf(anchor.east()));
        tag.store("block_pos", BlockPos.CODEC, anchor);
        tag.putInt("TileX", 100);
        tag.putInt("TileY", 100);
        tag.putInt("TileZ", 100);
        tag.putInt("Size", 2);
        for (var facing : new Direction[]{Direction.UP, Direction.DOWN}) {
            tag.putByte("Facing", (byte) facing.get3DDataValue());
            if (facing == Direction.DOWN) tag.putByte("Orientation", (byte) Direction.UP.get3DDataValue());
            var diagram = DiagramEntity.create(SimEntityTypes.CONTRAPTION_DIAGRAM.get(), level);
            diagram.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
            if (!diagram.getPos().equals(anchor) || diagram.getDirection() != facing || diagram.getWidth() != 32) {
                throw helper.assertionException("Vertical diagram lost modern anchor, direction or size");
            }
            diagram.survives();
        }
        helper.succeed();
    }

    @GameTest
    public void schematicMigrationPreservesModernData(GameTestHelper helper) throws CommandSyntaxException {
        var data = TagParser.parseCompoundFully("""
                {palette:[{id:'minecraft:oak_log',properties:{axis:'z'}}],blocks:[
                  {nbt:{id:'create:copycat',Material:{Name:'minecraft:oak_log',Properties:{axis:'x'},properties:{axis:'y'}}}},
                  {nbt:{id:'create:redstone_link'}},
                  {nbt:{id:'other:machine',LastKnownPosition:42L,Material:{Name:'example'}}},
                  {nbt:{id:'simulated:modulating_linked_receiver',LastKnownPosition:[I;-1,2,-3]}}
                ]}
                """);
        var negative = new BlockPos(-20000001, -48, -253);
        data.getListOrEmpty("blocks").getCompoundOrEmpty(1).getCompoundOrEmpty("nbt")
                .putLong("LastKnownPosition", negative.asLong());
        var expected = data.copy();
        var expectedBlocks = expected.getListOrEmpty("blocks");
        expectedBlocks.getCompoundOrEmpty(0).getCompoundOrEmpty("nbt").put("Material",
                TagParser.parseCompoundFully("{id:'minecraft:oak_log',properties:{axis:'y'}}"));
        expectedBlocks.getCompoundOrEmpty(1).getCompoundOrEmpty("nbt").store("LastKnownPosition", BlockPos.CODEC, negative);
        SchematicBlockStates.upgrade(data);
        if (!expected.equals(data)) throw helper.assertionException("Incorrect schematic migration: " + data);
        SchematicBlockStates.upgrade(data);
        if (!expected.equals(data)) throw helper.assertionException("Changed modern schematic: " + data);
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
