package dev.teto.pair;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static dev.teto.pair.Pair.SYNC;

final class ConvoyServer {
    static final BlockPos SITE = new BlockPos(8, 268, -11);
    private final PairAirship[] ships = {new PairAirship(), new PairAirship(SITE.west(36)), new PairAirship(SITE.east(36))};
    private final Map<String, AtomicLong> bytes = new HashMap<>();
    private final Set<ServerPlayer> connected = new HashSet<>();
    private final long[] work = new long[Boolean.getBoolean("teto.shortFlight") ? 1200 : 3600];
    private long start, tickStart;
    private int age, sample;
    private boolean ready, boarded;

    void register() {
        ServerTickEvents.START_SERVER_TICK.register(server -> tickStart = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            try {
                tick(server);
            } catch (Exception e) {
                throw new IllegalStateException("Convoy at " + sample, e);
            }
        });
    }

    private void tick(MinecraftServer server) throws Exception {
        var level = server.overworld();
        if (++age == 1) {
            for (int x = -4; x <= 4; x++) {
                for (int z = -2; z <= 2; z++) level.setChunkForced(x, z, true);
            }
            return;
        }
        if (age < 60) return;
        if (Boolean.getBoolean("teto.verifyConvoy")) {
            verify(level);
            System.out.println("TETO_CONVOY_RESTART_OK");
            server.halt(false);
            return;
        }
        if (!ready) {
            boolean all = true;
            for (var ship : ships) all &= ship.ready(level);
            if (!all) return;
            // A live flush must complete with moving plots, not just after disassembly at shutdown.
            if (!server.saveEverything(true, true, false)) throw new AssertionError("Convoy flush failed");
            ready = true;
            Files.createFile(SYNC.resolve("airborne"));
        }
        if (sample >= work.length) {
            if (++sample == work.length + 20) {
                verify(level);
                Files.createFile(SYNC.resolve("landed"));
            }
            if (Files.exists(SYNC.resolve("PairFirst-clean")) && Files.exists(SYNC.resolve("PairLate-clean"))) {
                System.out.println("TETO_CONVOY_OK");
                server.halt(false);
            }
            return;
        }
        for (var ship : ships) ship.fly(level);
        var players = server.getPlayerList();
        connected.retainAll(players.getPlayers());
        for (var player : players.getPlayers()) {
            if (!connected.add(player)) continue;
            String name = player.getGameProfile().name();
            var connection = server.getConnection().getConnections().stream()
                    .filter(c -> c.getPacketListener() == player.connection).findFirst().orElseThrow();
            PairSoak.countBytes(connection, bytes.computeIfAbsent(name, key -> new AtomicLong()));
            level.setBlockAndUpdate(new BlockPos(8, 297, -44), Blocks.STONE.defaultBlockState());
            player.teleportTo(8.5, 298, -43.5);
            System.out.println("TETO_CONVOY_JOIN " + name + " tick=" + sample);
        }
        var pilot = players.getPlayerByName("PairFirst");
        if (!boarded) {
            if (pilot == null || !Files.exists(SYNC.resolve("PairFirst-seen"))) return;
            ships[0].board(level, pilot);
            boarded = true;
            return;
        }
        ships[0].checkPilot(pilot);
        if (sample == 0) {
            if (!Files.exists(SYNC.resolve("PairLate-seen"))) return;
            bytes.values().forEach(b -> b.set(0));
            start = tickStart;
            Files.createFile(SYNC.resolve("sample"));
        }
        if (sample % 600 == 0) {
            var runtime = Runtime.getRuntime();
            System.out.println("TETO_CONVOY tick=" + sample + " heap=" + (runtime.totalMemory() - runtime.freeMemory())
                    + " bytes=" + bytes + " players=" + connected.size());
        }
        if (sample == work.length / 3) Files.createFile(SYNC.resolve("leave"));
        work[sample++] = System.nanoTime() - tickStart;
        if (sample != work.length) return;
        double seconds = (System.nanoTime() - start) / 1e9;
        Arrays.sort(work);
        System.out.printf("TETO_CONVOY ticks=%d seconds=%.3f tps=%.2f p50=%.3f p95=%.3f p99=%.3f max=%.3f over50ms=%d%n",
                sample, seconds, sample / seconds, ms(50), ms(95), ms(99), ms(100),
                Arrays.stream(work).filter(n -> n > 50_000_000L).count());
        bytes.forEach((name, count) -> System.out.printf("TETO_CONVOY %s Bps=%.0f%n", name, count.get() / seconds));
        if (connected.size() != 2 || !Files.exists(SYNC.resolve("rejoined"))) throw new AssertionError("No rejoin");
        pilot.stopRiding();
        for (var ship : ships) ship.land(level);
    }

    private double ms(int percentile) {
        return work[work.length * percentile / 100 - 1] / 1e6;
    }

    private static void verify(ServerLevel level) {
        Pair.checkUnloaded(level);
        if (!SubLevelContainer.getContainer(level).getAllSubLevels().isEmpty()) throw new AssertionError("Orphan ship");
        if (level.players().stream().anyMatch(ServerPlayer::isPassenger)) throw new AssertionError("Stuck passenger");
        for (int x : new int[]{-36, 0, 36}) {
            if (!level.getBlockState(SITE.offset(x, 0, 0)).is(Blocks.OAK_PLANKS)) throw new AssertionError("Missing hull");
        }
    }
}
