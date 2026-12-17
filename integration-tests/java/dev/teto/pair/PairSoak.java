package dev.teto.pair;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/** Continuous edits in both plot chunks with two observers. Excludes the TPS limiter. */
public final class PairSoak {
    private static ChunkPos firstChunk, secondChunk;
    private static int snapshots;
    private static ChunkPos clockChunk;
    private static int clockSnapshots;

    public static void onSnapshot(ChunkPos pos) {
        if (pos.equals(clockChunk)) clockSnapshots++;
        if (pos.equals(firstChunk) || pos.equals(secondChunk)) snapshots++;
    }

    static final int WARMUP = Pair.SOAK ? 2400 : 20;
    static final int SAMPLES = Pair.SOAK ? 6000 : 100;
    private final long[] work = new long[SAMPLES];
    private final PairFleet fleet = Pair.FLEET ? new PairFleet() : null;
    private final PairAirship airship = Boolean.getBoolean("teto.airship") ? new PairAirship() : null;
    private final AtomicLong bytes = new AtomicLong();
    private long initialBytes;
    private int tick = -WARMUP;
    private long start;

    boolean finished(MinecraftServer server, Pair pair, long tickStart) throws Exception {
        var level = server.overworld();
        if (tick == -WARMUP && airship != null && !airship.ready(level)) return false;
        if (tick == -WARMUP) {
            if (airship != null) clockChunk = airship.clockChunk();
            for (Connection connection : server.getConnection().getConnections()) countBytes(connection, bytes);
            firstChunk = ChunkPos.containing(pair.plot().east());
            secondChunk = ChunkPos.containing(pair.plot().east(Pair.SPAN - 1));
            System.out.println("TETO_PAIR_SOAK warmup");
        }
        if (tick == 0) {
            initialBytes = bytes.get();
            start = tickStart;
        }
        if (tick == work.length) {
            if (airship != null) {
                System.out.println("TETO_PAIR_CLOCK_SNAPSHOTS " + clockSnapshots);
                if (clockSnapshots != 0) throw new AssertionError("Airship clock resent its chunk");
                airship.remove(level);
            }
            System.out.println("TETO_PAIR_SNAPSHOTS " + snapshots);
            if (snapshots != 0) throw new AssertionError("Expected no plot resends, got " + snapshots);
            if (fleet != null) {
                fleet.checkGround(level);
                fleet.peaks.publish();
            }
            double seconds = (tickStart - start) / 1e9;
            long sent = bytes.get() - initialBytes;
            if (sent == 0) throw new AssertionError("No outbound traffic recorded");
            Arrays.sort(work);
            System.out.printf(Locale.ROOT,
                    "TETO_PAIR_SOAK ticks=%d seconds=%.3f tps=%.2f p50=%.3f p95=%.3f p99=%.3f max=%.3f over50ms=%d outbound_Bps=%.0f%n",
                    work.length, seconds, work.length / seconds, ms(50), ms(95), ms(99), ms(100),
                    Arrays.stream(work).filter(n -> n > 50_000_000L).count(), sent / seconds);
            if (Pair.SOAK && ms(95) > 50) throw new AssertionError("p95 exceeded one tick");
            return true;
        }
        if (airship != null) airship.fly(level);
        if (fleet != null) fleet.tick(level, tick + WARMUP);
        var body = (ServerSubLevel) Sable.HELPER.getContaining(level, pair.plot());
        if (body.getTrackingPlayers().size() != 2) throw new AssertionError("Lost observer at " + tick);
        var state = ((tick & 1) == 0 ? Blocks.GOLD_BLOCK : Blocks.IRON_BLOCK).defaultBlockState();
        if (!level.setBlockAndUpdate(pair.plot().east(), state)
                || !level.setBlockAndUpdate(pair.plot().east(Pair.SPAN - 1), state)) {
            throw new AssertionError("Plot edit failed at " + tick);
        }
        if (tick % 1200 == 0) {
            System.out.printf("TETO_PAIR_SOAK tick=%d chunks=%d plotChunks=%d bytes=%d%n", tick,
                    level.getChunkSource().getLoadedChunksCount(), body.getPlot().getLoadedChunks().size(), bytes.get() - initialBytes);
        }
        if (tick >= 0) work[tick] = System.nanoTime() - tickStart;
        tick++;
        return false;
    }

    private double ms(int percentile) {
        return work[work.length * percentile / 100 - 1] / 1e6;
    }

    // At the head of the outbound pipeline we see framed, compressed TCP payloads, not packet objects.
    static void countBytes(Connection connection, AtomicLong bytes) throws ReflectiveOperationException {
        var field = Connection.class.getDeclaredField("channel");
        field.setAccessible(true);
        var channel = (Channel) field.get(connection);
        channel.pipeline().addFirst("teto-measure", new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
                if (message instanceof ByteBuf buffer) bytes.addAndGet(buffer.readableBytes());
                context.write(message, promise);
            }
        });
    }
}
