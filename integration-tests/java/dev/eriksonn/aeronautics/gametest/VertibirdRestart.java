package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** A clean stop after landing; no in-memory state or GameTest world crosses the restart. */
public final class VertibirdRestart {
    private static final BlockPos ORIGIN = new BlockPos(2560, 80, 14);
    private static final Path RECORD = Path.of("vb01.txt");
    private final Map<Integer, Runnable> actions = new HashMap<>();
    private final Map<BlockPos, Block> inventory = new HashMap<>();
    private int tick;

    public static void register(String phase) {
        var probe = new VertibirdRestart();
        ServerTickEvents.END_SERVER_TICK.register(server -> probe.advance(server.overworld(), phase));
    }

    private void after(int delay, Runnable action) {
        if (actions.putIfAbsent(tick + delay, action) != null) throw new IllegalStateException("Duplicate VB-01 action");
    }

    private void advance(ServerLevel level, String phase) {
        if (++tick == 1) {
            level.setChunkForced(160, 1, true);
            after(1, () -> prepare(level, phase));
        }
        if (tick > 1000) throw new IllegalStateException("VB-01 timeout: " + phase);
        var action = actions.remove(tick);
        if (action != null) action.run();
    }

    private void prepare(ServerLevel level, String phase) {
        if (!level.areEntitiesActuallyLoadedAndTicking(new ChunkPos(160, 1))) {
            after(1, () -> prepare(level, phase));
            return;
        }
        var rig = new VertibirdFlight(level, ORIGIN);
        if (phase.equals("fly")) {
            after(15, () -> {
                for (var pos : BlockPos.betweenClosed(ORIGIN.offset(-9, -1, -7), ORIGIN.offset(23, -1, 25))) {
                    level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
                }
                rig.launch(this::after, inventory, () -> {
                    var record = new ArrayList<>(rig.identity());
                    inventory.forEach((pos, block) -> record.add(pos.asLong() + " " + BuiltInRegistries.BLOCK.getKey(block)));
                    try {
                        Files.write(RECORD, record);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    System.out.println("TETO_VB01 landed assembled: " + rig.identity());
                    finish(level, phase);
                });
            });
        } else {
            after(80, () -> {
                try {
                    var record = Files.readAllLines(RECORD);
                    rig.recover(record.subList(0, 6));
                    for (String line : record.subList(6, record.size())) {
                        var pair = line.split(" ");
                        inventory.put(BlockPos.of(Long.parseLong(pair[0])), BuiltInRegistries.BLOCK.getValue(Identifier.parse(pair[1])));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                if (inventory.size() != 270) throw new IllegalStateException("Unexpected VB-01 inventory: " + inventory.size());
                rig.unpack(this::after, inventory, () -> {
                    if (!SubLevelContainer.getContainer(level).getAllSubLevels().isEmpty()) {
                        throw new IllegalStateException("Orphan VB-01 bodies after recovery");
                    }
                    finish(level, phase);
                });
            });
        }
    }

    private static void finish(ServerLevel level, String phase) {
        System.out.println("TETO_RESTART_OK " + phase);
        level.getServer().halt(false);
    }
}
