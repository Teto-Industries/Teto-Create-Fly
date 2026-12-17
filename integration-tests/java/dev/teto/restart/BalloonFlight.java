package dev.teto.restart;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.fluids.tank.BoilerData;
import com.zurrtum.create.content.fluids.tank.FluidTankBlockEntity;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import dev.eriksonn.aeronautics.content.blocks.hot_air.BlockEntityLiftingGasProvider;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.map.BalloonMap;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Two dedicated JVMs, same forced chunks. No scripted movement or edits to gas or heat. */
final class BalloonFlight {
    private final Rig air = new Rig(new BlockPos(7, 120, 7), false);
    private final Rig steam = new Rig(new BlockPos(23, 120, 7), true);
    private int ticks;
    private int ready;
    private boolean cooling;

    void register(String phase) {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var level = server.overworld();
            if (++ticks == 1) {
                level.setChunkForced(0, 0, true);
                level.setChunkForced(1, 0, true);
            }
            if (ticks > 1200) throw new AssertionError("Balloon flight timed out: " + phase);
            if (!level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(air.site))
                    || !level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(steam.site))) return;
            try {
                if (step(level, phase.equals("heat"))) {
                    System.out.println("TETO_RESTART_OK " + phase);
                    server.halt(false);
                }
            } catch (Exception e) {
                throw new IllegalStateException("Balloon flight: " + phase, e);
            }
        });
    }

    private boolean step(ServerLevel level, boolean heat) throws Exception {
        ready++;
        if (heat) {
            if (ready == 1) {
                air.build(level);
                steam.build(level);
            }
            if (ready == 30) {
                air.assemble(level);
                steam.assemble(level);
            }
            if (ready < 50) return false;
            if (ready == 50) {
                air.power(level, true);
                steam.power(level, true);
            }
        } else if (ready == 1) {
            air.read();
            steam.read();
        }
        var container = SubLevelContainer.getContainer(level);
        if (container.getSubLevel(air.id) == null || container.getSubLevel(steam.id) == null) return false;
        if (container.getAllSubLevels().size() != 2) throw new AssertionError("Duplicate balloon body");
        if (!cooling) steam.feedWater(level);
        air.sample(level, ready, cooling);
        steam.sample(level, ready, cooling);
        if (cooling) {
            if (!air.descending() || !steam.descending()) return false;
            air.log("descended", ready);
            steam.log("descended", ready);
        } else {
            if (!air.flying() || !steam.flying()) return false;
            if (heat) {
                air.save(ready);
                steam.save(ready);
            } else {
                air.power(level, false);
                steam.power(level, false);
                cooling = true;
                return false;
            }
        }
        var map = BalloonMap.MAP.get(level);
        int count = 0;
        for (var balloon : map.getBalloons()) count++;
        if (count != 2 || !map.getUnloadedBalloons().isEmpty() || air.balloon == steam.balloon) {
            throw new AssertionError("Expected two distinct balloons, active=" + count + ", saved=" + map.getUnloadedBalloons().size());
        }
        return true;
    }

    private static final class Rig {
        final BlockPos site;
        final boolean steam;
        final Path record;
        UUID id;
        BlockPos plot;
        ServerBalloon balloon;
        double y;
        double peak;
        double savedGas;
        double cutoffGas;

        Rig(BlockPos site, boolean steam) {
            this.site = site;
            this.steam = steam;
            record = Path.of(steam ? "steam.txt" : "air.txt");
        }

        void build(ServerLevel level) {
            for (var p : BlockPos.betweenClosed(site.offset(-3, -6, -3), site.offset(3, -6, 3))) {
                level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            }
            for (var p : BlockPos.betweenClosed(site.offset(-1, -5, -1), site.offset(1, -5, 1))) {
                level.setBlockAndUpdate(p, Blocks.OAK_PLANKS.defaultBlockState());
            }
            if (steam) level.setBlockAndUpdate(site.below(5), Blocks.MAGMA_BLOCK.defaultBlockState());
            for (int h = 4; h > 0; h--) {
                level.setBlockAndUpdate(site.below(h), (steam ? AllBlocks.FLUID_TANK : Blocks.OAK_LOG).defaultBlockState());
            }
            level.setBlockAndUpdate(site, steam ? AeroBlocks.STEAM_VENT.getDefaultState() : AeroBlocks.HOT_AIR_BURNER.getDefaultState());
            for (int side : new int[]{-1, 1}) {
                for (int x = 1; x <= 3; x++) level.setBlockAndUpdate(site.offset(side * x, 0, 0), Blocks.OAK_PLANKS.defaultBlockState());
                level.setBlockAndUpdate(site.offset(side * 3, 1, 0), Blocks.OAK_PLANKS.defaultBlockState());
            }
            // Same open-bottom envelope as VisualParityClientTest, now with connected gondola.
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    for (int h = 2; h <= 8; h++) {
                        if (h == 8 || Math.abs(x) == 3 || Math.abs(z) == 3) {
                            level.setBlockAndUpdate(site.offset(x, h, z), AeroBlocks.WHITE_ENVELOPE_BLOCK.getDefaultState());
                        }
                    }
                }
            }
        }

        void assemble(ServerLevel level) throws Exception {
            var span = SuperGlueEntity.span(site.offset(-3, -5, -3), site.offset(3, 8, 3));
            if (!level.addFreshEntity(new SuperGlueEntity(level, span))) throw new AssertionError("Missing glue");
            var result = SimAssemblyHelper.assembleFromSingleBlock(level, site, site, true, true);
            if (result == null) throw new AssertionError("Cannot assemble " + site);
            id = result.subLevel().getUniqueId();
            plot = site.offset(result.offset());
        }

        void feedWater(ServerLevel level) {
            // Meter a single boiler level through the normal pipe-facing inventory.
            var tank = (FluidTankBlockEntity) level.getBlockEntity(plot.below(4));
            int rate = BoilerData.waterSupplyPerLevel;
            if (tank.getTotalTankSize() != 4 || !tank.boiler.isActive()
                    || tank.fluidCapability.insert(new FluidStack(Fluids.WATER, rate)) != rate) {
                throw new AssertionError("Vent boiler not accepting water at " + plot);
            }
        }

        void power(ServerLevel level, boolean on) {
            if (!on) cutoffGas = balloon.getTotalFilledVolume();
            for (var p : new BlockPos[]{plot.east(), plot.west()}) {
                level.setBlockAndUpdate(p, (on ? Blocks.REDSTONE_BLOCK : Blocks.OAK_PLANKS).defaultBlockState());
            }
        }

        void sample(ServerLevel level, int tick, boolean cooling) {
            var body = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(id);
            y = body.logicalPose().transformPosition(Vec3.atCenterOf(plot)).y;
            peak = Math.max(peak, y);
            var heater = (BlockEntityLiftingGasProvider) level.getBlockEntity(plot);
            if (!cooling && heater.getBalloon() instanceof ServerBalloon active && active.getTotalFilledVolume() > 0) {
                if (balloon != null && balloon != active) throw new AssertionError("Recreated balloon " + id);
                balloon = active;
                if (savedGas > 0) {
                    log("restored", tick);
                    if (Math.abs(active.getTotalFilledVolume() - savedGas) > 0.1 * savedGas) {
                        throw new AssertionError("Gas reset or duplicated; expected near " + savedGas);
                    }
                    savedGas = 0;
                }
            }
            if (tick % 50 == 0) log(cooling ? "cooling" : "heating", tick);
            if (cooling && heater.canOutputGas()) throw new AssertionError("Still powered: " + plot);
            if (balloon == null || cooling) return;
            var gases = balloon.getLiftingGasHolders();
            if (balloon.getCapacity() != 150 || gases.size() != 1 || gases.getFirst().type() != heater.getLiftingGasType()
                    || heater.getBalloon() != balloon || balloon.getHeaters().size() != 1 || !heater.canOutputGas()) {
                throw new AssertionError("Invalid envelope or gas supply " + id + " capacity=" + balloon.getCapacity());
            }
        }

        boolean flying() {
            return balloon != null && y > site.getY() + 5.5 && balloon.getTotalLift() > 0;
        }

        boolean descending() {
            return y < peak - 3 && balloon.getTotalTargetVolume() == 0 && balloon.getTotalFilledVolume() < cutoffGas * 0.75;
        }

        void log(String phase, int tick) {
            System.out.println("TETO_BALLOON " + record + " " + phase + " tick=" + tick + " id=" + id + " y=" + y
                    + " peak=" + peak + " gas=" + (balloon == null ? 0 : balloon.getTotalFilledVolume())
                    + " lift=" + (balloon == null ? 0 : balloon.getTotalLift()));
        }

        void save(int tick) throws Exception {
            log("saving", tick);
            Files.writeString(record, id + "\n" + plot.asLong() + "\n" + balloon.getTotalFilledVolume());
        }

        void read() throws Exception {
            var lines = Files.readAllLines(record);
            id = UUID.fromString(lines.getFirst());
            plot = BlockPos.of(Long.parseLong(lines.get(1)));
            savedGas = Double.parseDouble(lines.getLast());
        }
    }
}
