package dev.teto.restart;

import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Dedicated-server churn probe. Timings include the assembly work, not the TPS limiter. */
final class AssemblyChurn {
    private static final int COUNT = 10;
    private static final int PERIOD = 24;
    private static final int WAVE = PERIOD * 10;
    private final long[] nanos = new long[WAVE];
    private final List<Load> loads = new ArrayList<>();
    private int tick;
    private long start;

    void register() {
        ServerTickEvents.START_SERVER_TICK.register(server -> start = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var level = server.overworld();
            if (tick == 0) level.setChunkForced(0, 0, true);
            if (tick == 20) prepare(level);
            int elapsed = tick++ - 40;
            if (elapsed < 0) return;
            try {
                switch (elapsed % PERIOD) {
                    case 0 -> assemble(level);
                    case 18 -> disassemble(level);
                    case PERIOD - 1 -> checkCount(level, 0);
                }
            } catch (Exception e) {
                throw new IllegalStateException("Assembly churn at tick " + elapsed, e);
            }
            nanos[elapsed % WAVE] = System.nanoTime() - start;
            if ((elapsed + 1) % WAVE != 0) return;
            int batch = (elapsed + 1) / WAVE;
            Arrays.sort(nanos);
            System.out.printf(Locale.ROOT,
                    "TETO_CHURN batch=%d cycles=%d p50=%.3f p95=%.3f p99=%.3f max=%.3f over50ms=%d chunks=%d%n",
                    batch, batch * COUNT * WAVE / PERIOD, ms(50), ms(95), ms(99), ms(100),
                    Arrays.stream(nanos).filter(n -> n > 50_000_000L).count(), level.getChunkSource().getLoadedChunksCount());
            if (batch == 3) {
                System.out.println("TETO_RESTART_OK churn");
                server.halt(false);
            }
        });
    }

    private double ms(int percentile) {
        return nanos[(WAVE * percentile + 99) / 100 - 1] / 1e6;
    }

    private static BlockPos source(int index) {
        return new BlockPos(1 + 3 * (index % 5), 300, 5 + 5 * (index / 5));
    }

    private static void prepare(ServerLevel level) {
        for (int i = 0; i < COUNT; i++) {
            BlockPos pos = source(i);
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.OAK_PLANKS.defaultBlockState());
            ((BarrelBlockEntity) level.getBlockEntity(pos)).setItem(7, cargo(i));
            level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(pos, pos.above())));
        }
    }

    private void assemble(ServerLevel level) throws Exception {
        for (int i = 0; i < COUNT; i++) {
            BlockPos pos = source(i);
            var result = SimAssemblyHelper.assembleFromSingleBlock(level, pos, pos, true, true);
            if (result == null || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())) {
                throw new AssertionError("Assembly failed at " + pos);
            }
            loads.add(new Load((ServerSubLevel) result.subLevel(), pos.offset(result.offset())));
        }
    }

    private void disassemble(ServerLevel level) {
        checkCount(level, COUNT);
        for (int i = 0; i < COUNT; i++) {
            Load load = loads.get(i);
            check(level, load.plot, i);
            SimAssemblyHelper.disassembleSubLevel(level, load.body, load.plot, source(i), Rotation.NONE, false);
            check(level, source(i), i);
            if (!level.isEmptyBlock(load.plot) || !level.isEmptyBlock(load.plot.above())) {
                throw new AssertionError("Duplicate in plot " + load.plot);
            }
        }
        loads.clear();
    }

    private static ItemStack cargo(int index) {
        return new ItemStack(AllItems.ANDESITE_ALLOY, index + 1);
    }

    private static void check(ServerLevel level, BlockPos pos, int index) {
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                || !ItemStack.matches(barrel.getItem(7), cargo(index))
                || !level.getBlockState(pos.above()).is(Blocks.OAK_PLANKS)
                || !SuperGlueEntity.isGlued(level, pos, Direction.UP, null)) {
            throw new AssertionError("Lost load " + index + " at " + pos);
        }
    }

    private static void checkCount(ServerLevel level, int expected) {
        int count = SubLevelContainer.getContainer(level).getAllSubLevels().size();
        if (count != expected) throw new AssertionError("Expected " + expected + " bodies, found " + count);
    }

    private record Load(ServerSubLevel body, BlockPos plot) {}
}
