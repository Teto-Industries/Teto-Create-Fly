package dev.teto.pair;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import static dev.teto.pair.Pair.SYNC;

public final class ConvoyClient {
    private static final Set<ChunkPos> chunks = new HashSet<>();
    private static int resends;
    private static final ArrayList<Long> frames = new ArrayList<>();
    private static long last;
    private int stable;
    private boolean done;

    static void snapshot(int x, int z) {
        var level = Minecraft.getInstance().level;
        var pos = new ChunkPos(x, z);
        if (level != null && SubLevelContainer.getContainer(level).inBounds(pos) && !chunks.add(pos)) resends++;
    }

    public static void frame() {
        if (last == 0) return;
        long now = System.nanoTime();
        frames.add(now - last);
        last = now;
    }

    void tick(Minecraft client) {
        if (done || client.player == null || client.level == null) return;
        try {
            var name = client.player.getGameProfile().name();
            var container = SubLevelContainer.getContainer(client.level);
            boolean returning = Boolean.getBoolean("teto.rejoin");
            if (container.getAllSubLevels().size() == 3 && ++stable == 40) {
                Files.createFile(SYNC.resolve(returning ? "rejoined" : name + "-seen"));
                System.out.println("TETO_CONVOY_SEEN " + name + " chunks=" + chunks.size());
            }
            if (stable >= 40 && last == 0 && Files.exists(SYNC.resolve("sample"))) last = System.nanoTime();
            boolean leave = !returning && name.equals("PairLate") && Files.exists(SYNC.resolve("leave"));
            if (!leave && !Files.exists(SYNC.resolve("landed"))) return;
            if (!leave) {
                if (!container.getAllSubLevels().isEmpty() || client.player.isPassenger()) return;
                for (int x : new int[]{-36, 0, 36}) {
                    if (!client.level.getBlockState(ConvoyServer.SITE.offset(x, 0, 0)).is(Blocks.OAK_PLANKS)) return;
                }
                Pair.checkUnloaded(client.level);
            }
            frames.sort(null);
            System.out.printf("TETO_CONVOY_FRAMES %s n=%d fps=%.2f p50=%.3f p95=%.3f p99=%.3f chunks=%d resends=%d%n",
                    name, frames.size(), 1e9 * frames.size() / frames.stream().mapToLong(Long::longValue).sum(),
                    ms(50), ms(95), ms(99), chunks.size(), resends);
            if (resends != 0 || chunks.isEmpty()) throw new AssertionError("Invalid plot sync");
            Files.createFile(SYNC.resolve(leave ? "left" : name + "-clean"));
            done = true;
            client.stop();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static double ms(int percentile) {
        return frames.get(frames.size() * percentile / 100) / 1e6;
    }
}
