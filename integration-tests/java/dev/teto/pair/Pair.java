package dev.teto.pair;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.render.SubLevelDynamicLights;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import net.fabricmc.fabric.impl.event.lifecycle.LoadedChunksCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

// Files carry barriers and the expected identity only. All observations come from the local Level.
record Pair(UUID id, BlockPos plot) {
    static final BlockPos SITE = new BlockPos(8, 300, 8);
    static final BlockPos DISTANT = SITE.below(80);
    static final BlockPos REMOTE = SITE.east(512);
    static final int SPAN = 16;
    static final boolean CONVOY = Boolean.getBoolean("teto.convoy");
    static final boolean RIDE = Boolean.getBoolean("teto.ride");
    static final boolean FLEET = Boolean.getBoolean("teto.fleet");
    static final boolean SOAK = Boolean.getBoolean("teto.soak");
    static final Path SYNC = Path.of(System.getProperty("teto.pair"));

    enum Phase {
        TERRAIN, ASSEMBLED, BOTH, ADDED, REINITIALIZED, DARK, RELIT, REPLACED, PISTON, POWERED, EXTENDED, AWAY, EDITED, RETURNED, CONTROLS, RIGHT, LEFT, DRIVE, SAMPLED, RESTORED;

        boolean separated() {
            return this == AWAY || this == EDITED;
        }

        boolean bothObservers() {
            return this != TERRAIN && this != ASSEMBLED;
        }

        BlockPos barrel(Pair pair) {
            return this == TERRAIN || this == RESTORED ? SITE : pair.plot;
        }
    }

    void publish() throws IOException {
        Files.writeString(SYNC.resolve("body"), id + "\n" + plot.asLong());
    }

    static Pair read() throws IOException {
        var lines = Files.readAllLines(SYNC.resolve("body"));
        return new Pair(UUID.fromString(lines.getFirst()), BlockPos.of(Long.parseLong(lines.getLast())));
    }

    static void checkUnloaded(Level level) {
        var container = SubLevelContainer.getContainer(level);
        var loaded = ((LoadedChunksCache) level).fabric_getLoadedChunks();
        long stale = loaded.stream().filter(chunk -> container.inBounds(chunk.getPos())).count();
        System.out.println("TETO_PAIR_PLOT_CHUNKS " + stale);
        if (stale != 0) throw new AssertionError("Fabric retained " + stale + " plot chunks after disassembly");
    }

    static boolean matches(Level level, Phase phase, Pair pair) {
        var pos = phase.barrel(pair);
        if (!level.getBlockState(pos).is(Blocks.BARREL)
                || !(level.getBlockEntity(pos) instanceof BarrelBlockEntity)
                || !level.getBlockState(pos.below()).is(Blocks.SLIME_BLOCK)) return false;
        var edit = switch (phase) {
            case ADDED, REINITIALIZED, DARK, RELIT -> Blocks.GOLD_BLOCK;
            case REPLACED, PISTON, POWERED, EXTENDED, AWAY, EDITED, RETURNED, CONTROLS, RIGHT, LEFT, DRIVE, SAMPLED, RESTORED -> Blocks.DIAMOND_BLOCK;
            default -> Blocks.AIR;
        };
        if (!level.getBlockState(pos.above()).is(edit)) return false;
        if (phase.ordinal() >= Phase.ADDED.ordinal() && phase.ordinal() <= Phase.RELIT.ordinal()) {
            var lamp = SITE.above(2);
            var body = Sable.HELPER.getContaining(level, pos);
            boolean enabled = phase != Phase.DARK;
            if (body == null || SableConfig.SUB_LEVEL_DYNAMIC_LIGHTS.getAsBoolean() != enabled
                    || SableConfig.DYNAMIC_LIGHT_MOVEMENT_INTERVAL.getAsInt() != (enabled ? 2 : 5)
                    || SubLevelDynamicLights.getOwnLightMask(level.getLightEngine(), body).upperBound(lamp.asLong()) != (enabled ? 14 : 0)
                    || level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, lamp.above()) != (enabled ? 13 : 0)) return false;
        }
        if (phase == Phase.ADDED || phase == Phase.REPLACED) {
            boolean lit = phase == Phase.ADDED;
            if (level.getBlockState(pos.above(2)).is(Blocks.TORCH) != lit) return false;
            var engine = Sable.HELPER.getContaining(level, pos).getPlot().getLightEngine();
            int light = engine.getLayerListener(net.minecraft.world.level.LightLayer.BLOCK).getLightValue(pos.above(3));
            if (light != (lit ? 13 : 0)) return false;
        }
        if (phase == Phase.PISTON && !level.getBlockState(pos.above(2)).is(Blocks.PISTON)) return false;
        if (phase == Phase.POWERED && !level.getBlockState(pos.above(3)).is(Blocks.PISTON_HEAD)) return false;
        if (phase.ordinal() >= Phase.EXTENDED.ordinal()) {
            for (int i = 1; i <= SPAN; i++) {
                if (!level.getBlockState(pos.below().east(i)).is(Blocks.SLIME_BLOCK)) return false;
            }
            var end = pos.east(SPAN);
            if (phase == Phase.EXTENDED || phase == Phase.AWAY) {
                if (!level.getBlockState(end).is(Blocks.EMERALD_BLOCK)) return false;
            } else if (!level.getBlockState(end).is(Blocks.BARREL)
                    || !(level.getBlockEntity(end) instanceof BarrelBlockEntity)) return false;
        }
        if (phase == Phase.TERRAIN) return true;
        if (phase == Phase.CONTROLS || phase == Phase.RIGHT || phase == Phase.LEFT) {
            if (!(level.getBlockEntity(pos.west()) instanceof SteeringWheelBlockEntity wheel)
                    || !(level.getBlockEntity(pos.east()) instanceof ThrottleLeverBlockEntity throttle)) return false;
            int expected = phase == Phase.CONTROLS ? 0 : phase == Phase.RIGHT ? 45 : -45;
            int power = phase == Phase.CONTROLS ? 0 : phase == Phase.RIGHT ? 12 : 3;
            if (!(Math.abs(wheel.targetAngleToUpdate - expected) < 0.01) || throttle.getState() != power) return false;
        }
        var body = Sable.HELPER.getContaining(level, pair.plot);
        var container = SubLevelContainer.getContainer(level);
        if ((phase == Phase.SAMPLED || phase == Phase.RESTORED)
                && (!level.getBlockState(pos.east()).is(Blocks.IRON_BLOCK)
                || !level.getBlockState(pos.east(SPAN - 1)).is(Blocks.IRON_BLOCK))) return false;
        if (phase != Phase.RESTORED) {
            if (phase == Phase.ASSEMBLED && !((LoadedChunksCache) level).fabric_getLoadedChunks().contains(level.getChunkAt(pos))) {
                throw new AssertionError("Fabric did not see the active plot chunk");
            }
            return body != null && pair.id.equals(body.getUniqueId()) && container.getSubLevel(pair.id) == body
                    && level.isEmptyBlock(SITE) && level.isEmptyBlock(SITE.below()) && level.isEmptyBlock(SITE.above())
                    && level.getBlockEntity(SITE) == null;
        }
        return body == null && container.getAllSubLevels().isEmpty();
    }
}
