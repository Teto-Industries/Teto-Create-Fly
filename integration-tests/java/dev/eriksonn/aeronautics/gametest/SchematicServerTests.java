package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.zurrtum.create.content.schematics.SchematicPrinter;
import dev.ryanhcode.sable.api.schematic.SubLevelSchematicSerializationContext;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.compatibility.create.schematics.SchematicPlacement;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.teto.restart.SchematicFile;
import dev.teto.restart.SchematicRig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

import java.util.BitSet;
import java.util.List;

final class SchematicServerTests {
    static void roundTrip(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 300, fixture -> {
            var level = helper.getLevel();
            var rig = assemble(level, fixture, 300);
            helper.runAfterDelay(10, () -> {
                try (var file = rig.export(level)) {
                    trackAllocations(level, fixture, () -> rig.printCopies(level, file));
                }
                helper.runAfterDelay(20, () -> {
                    var ids = rig.check(level);
                    rig.disassemble(level);
                    helper.runAfterDelay(10, () -> {
                        var container = SubLevelContainer.getContainer(level);
                        for (var id : ids) {
                            if (container.getSubLevel(id) != null) throw helper.assertionException("Orphan plot " + id);
                        }
                        rig.verify(level);
                        helper.succeed();
                    });
                });
            });
        });
    }

    static void rejection(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 310, fixture -> {
            var level = helper.getLevel();
            var rig = assemble(level, fixture, 310);
            helper.runAfterDelay(10, () -> {
                var target = rig.origin().south(5);
                SchematicDataTests.entityFrames(level, rig);
                try (var file = rig.export(level)) {
                    trackAllocations(level, fixture, () -> {
                        reject(level, file.load(level, target, Rotation.NONE, Mirror.FRONT_BACK), 0);
                        rejectCannon(level, file, target);
                        SchematicDataTests.mixedVersions(level, file, target);
                        SchematicDataTests.invalidPalette(level, file, target);
                        exhaustPlots(level, file.load(level, target, Rotation.NONE, Mirror.NONE));
                        reject(level, file.load(level, target, Rotation.NONE, Mirror.NONE), 2);
                        var raw = file.read();
                        var child = raw.getListOrEmpty("sub_levels").getCompound(0).orElseThrow();
                        child.put("sub_levels", new net.minecraft.nbt.ListTag());
                        file.write(raw);
                        reject(level, file.load(level, target, Rotation.NONE, Mirror.NONE), 0);
                        child.remove("sub_levels");
                        file.write(raw);
                        file.duplicateChildId();
                        reject(level, file.load(level, target, Rotation.NONE, Mirror.NONE), 0);
                        child.getListOrEmpty("size").set(0, net.minecraft.nbt.IntTag.valueOf(Integer.MAX_VALUE));
                        file.write(raw);
                        reject(level, file.load(level, target, Rotation.NONE, Mirror.NONE), 0);
                    });
                }
                // A failed print must leave both the saved source and allocator usable.
                try (var file = rig.export(level)) {
                    trackAllocations(level, fixture, () -> rig.printCopies(level, file));
                    var original = rig.check(level);
                    reject(level, file.load(level, target, Rotation.NONE, Mirror.NONE), 0);
                    var fresh = rig.origin().south(3);
                    level.setBlockAndUpdate(fresh.east(5), Blocks.BEDROCK.defaultBlockState());
                    reject(level, file.load(level, fresh, Rotation.NONE, Mirror.NONE), 0);
                    if (!level.getBlockState(fresh.east(5)).is(Blocks.BEDROCK) || !rig.check(level).equals(original)) {
                        throw new AssertionError("Rejected print changed an existing link or blocked pivot");
                    }
                }
                helper.succeed();
            });
        });
    }

    private static void rejectCannon(ServerLevel level, SchematicFile file, BlockPos target) {
        var pos = target.east(8);
        level.setBlockAndUpdate(pos, AllBlocks.SCHEMATICANNON.defaultBlockState());
        var cannon = (SchematicannonBlockEntity) level.getBlockEntity(pos);
        var item = file.blueprint(level, target, Rotation.NONE, Mirror.NONE);
        cannon.inventory.setItem(0, item);
        cannon.state = SchematicannonBlockEntity.State.RUNNING;
        cannon.tick();
        cannon.tick();
        if (cannon.state != SchematicannonBlockEntity.State.STOPPED || cannon.printer.isLoaded()
                || !cannon.statusMsg.equals("subLevelsUnsupported") || cannon.inventory.getItem(0).isEmpty()
                || !level.isEmptyBlock(target)) throw new AssertionError("Cannon accepted or consumed a nested schematic");
        cannon.inventory.clearContent();
    }

    private static void exhaustPlots(ServerLevel level, SchematicPrinter printer) {
        var container = SubLevelContainer.getContainer(level);
        var occupancy = container.getOccupancy();
        var original = (BitSet) occupancy.clone();
        if (printer.isErrored()) throw new AssertionError("Cannot exercise allocation with invalid input");
        // Reserve all but one free slot synchronously: the real allocator fails on the second child.
        try {
            occupancy.set(original.nextClearBit(0) + 1, 1 << (2 * container.getLogSideLength()));
            reject(level, printer, 1);
        } finally {
            occupancy.clear();
            occupancy.or(original);
        }
    }

    static void reject(ServerLevel level, SchematicPrinter printer, int expectedAllocations) {
        var container = SubLevelContainer.getContainer(level);
        var counter = new SubLevelObserver() {
            int additions;
            @Override public void onSubLevelAdded(SubLevel body) { additions++; }
        };
        container.addObserver(counter);
        try {
            checkRejection(level, printer, expectedAllocations == 2);
        } finally {
            container.removeObserver(counter);
        }
        if (counter.additions != expectedAllocations) {
            throw new AssertionError("Expected " + expectedAllocations + " allocations, saw " + counter.additions);
        }
    }

    private static void checkRejection(ServerLevel level, SchematicPrinter printer, boolean failRoot) {
        var container = SubLevelContainer.getContainer(level);
        var plots = List.copyOf(container.getAllSubLevels());
        var occupancy = container.getOccupancy().clone();
        var anchor = printer.getAnchor();
        var state = level.getBlockState(anchor);
        var entity = level.getBlockEntity(anchor);
        boolean[] entered = {false};
        boolean placed = SchematicPlacement.place(level, printer, false, () -> {
            entered[0] = true;
            if (!failRoot) throw new AssertionError("Rejected schematic reached root print");
            var context = SubLevelSchematicSerializationContext.getCurrentContext();
            if (context == null || context.getType() != SubLevelSchematicSerializationContext.Type.PLACE
                    || context.getMappings().size() != 2 || container.getAllSubLevels().size() != plots.size() + 2) {
                throw new AssertionError("Missing fully allocated PLACE context at root print");
            }
            throw new IllegalStateException("Injected root print failure");
        });
        SchematicFile.checkContext();
        if (placed || entered[0] != failRoot || !plots.equals(container.getAllSubLevels())
                || !occupancy.equals(container.getOccupancy()) || level.getBlockState(anchor) != state
                || level.getBlockEntity(anchor) != entity) {
            throw new AssertionError("Failed schematic changed root or plot allocation");
        }
    }

    private static SchematicRig assemble(ServerLevel level, PhysicsTestChunk fixture, int chunk) {
        var start = new BlockPos(chunk * 16 + 2, 270, 18);
        var end = start.offset(12, 3, 13);
        fixture.clearOnCleanup(start, end);
        fixture.onCleanup(() -> level.getEntitiesOfClass(SuperGlueEntity.class, new AABB(start).expandTowards(12, 3, 13))
                .forEach(SuperGlueEntity::discard));
        var rig = new SchematicRig(start);
        trackAllocations(level, fixture, () -> rig.assemble(level));
        return rig;
    }

    // Only track allocations made synchronously here, never those of concurrently ticking tests.
    private static void trackAllocations(ServerLevel level, PhysicsTestChunk fixture, Runnable action) {
        var container = SubLevelContainer.getContainer(level);
        var before = List.copyOf(container.getAllSubLevels());
        try {
            action.run();
        } finally {
            for (var body : container.getAllSubLevels()) {
                if (!before.contains(body)) fixture.track(body);
            }
        }
    }

    static void ordinary(GameTestHelper helper) {
        var level = helper.getLevel();
        var start = helper.absolutePos(new BlockPos(1, 2, 1));
        var target = start.south(2).east();
        level.setBlockAndUpdate(start, Blocks.GOLD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(start.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var container = SubLevelContainer.getContainer(level);
        var before = List.copyOf(container.getAllSubLevels());
        try (var file = SchematicFile.save(level, start, start.east())) {
            if (file.read().contains("sub_levels")) throw helper.assertionException("Unexpected child metadata");
            file.print(level, target, Rotation.NONE, Mirror.FRONT_BACK);
        }
        if (!level.getBlockState(target).is(Blocks.GOLD_BLOCK) || !level.getBlockState(target.west()).is(Blocks.IRON_BLOCK)
                || !before.equals(container.getAllSubLevels())) {
            throw helper.assertionException("Ordinary mirrored schematic changed");
        }
        helper.succeed();
    }
}
