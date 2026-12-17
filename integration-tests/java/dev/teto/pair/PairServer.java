package dev.teto.pair;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

import static dev.teto.pair.Pair.*;

public final class PairServer implements DedicatedServerModInitializer {
    private final Set<String> joined = new HashSet<>();
    private Phase phase;
    private Pair pair;
    private ClientboundLevelChunkWithLightPacket unlitParent;
    private boolean done;
    private final PairSoak soak = new PairSoak();
    private long tickStart;
    private PairRide ride;

    @Override
    public void onInitializeServer() {
        if (CONVOY) {
            new ConvoyServer().register();
            return;
        }
        ServerTickEvents.START_SERVER_TICK.register(server -> tickStart = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            try {
                if (!done) tick(server);
            } catch (Exception e) {
                throw new IllegalStateException("Pair failed at " + phase, e);
            }
        });
    }

    private void tick(MinecraftServer server) throws Exception {
        var level = server.overworld();
        if (phase == null) {
            level.setChunkForced(0, 0, true);
            level.setBlockAndUpdate(SITE.below(), Blocks.SLIME_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(SITE, Blocks.BARREL.defaultBlockState());
            for (int x : new int[]{-1, 1}) {
                level.setBlockAndUpdate(SITE.offset(x, -3, 3), Blocks.STONE.defaultBlockState());
            }
            expect(Phase.TERRAIN);
            return;
        }
        var players = server.getPlayerList().getPlayers();
        for (var player : players) {
            String name = player.getGameProfile().name();
            if (joined.add(name)) {
                if (!name.equals("PairFirst") && !name.equals("PairLate")) throw new AssertionError(name);
                var view = SITE.offset(name.equals("PairFirst") ? -1 : 1, -2, 3);
                player.teleportTo(view.getX() + 0.5, view.getY(), view.getZ() + 0.5);
            }
        }
        if (joined.size() != players.size()) throw new AssertionError("Disconnect at " + phase);
        boolean both = phase.bothObservers();
        if (players.size() != (both ? 2 : 1) || !Files.exists(SYNC.resolve("PairFirst-" + phase))
                || (both && !Files.exists(SYNC.resolve("PairLate-" + phase)))) return;
        if (ride == null && !Pair.matches(level, phase, pair)) throw new AssertionError("Server mismatch at " + phase);
        switch (phase) {
            case TERRAIN -> assemble(level);
            case ASSEMBLED -> expect(Phase.BOTH);
            case BOTH -> {
                unlitParent = new ClientboundLevelChunkWithLightPacket(level.getChunkAt(SITE), level.getLightEngine(), null, null);
                level.setBlockAndUpdate(pair.plot().above(), Blocks.GOLD_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(pair.plot().west(), Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(pair.plot().above(2), Blocks.TORCH.defaultBlockState());
                expect(Phase.ADDED);
            }
            case ADDED -> {
                // Reinitialize terrain light without changing the plot, its pose or the torch.
                for (var player : players) player.connection.send(unlitParent);
                unlitParent = null;
                expect(Phase.REINITIALIZED);
            }
            case REINITIALIZED, DARK -> {
                boolean enabled = phase == Phase.DARK;
                SableConfig.SUB_LEVEL_DYNAMIC_LIGHTS.set(enabled);
                SableConfig.DYNAMIC_LIGHT_MOVEMENT_INTERVAL.set(enabled ? 2 : 5);
                SableConfig.SUB_LEVEL_DYNAMIC_LIGHTS.save();
                expect(enabled ? Phase.RELIT : Phase.DARK);
            }
            case RELIT -> {
                level.removeBlock(pair.plot().above(2), false);
                // Direct writes during relocation skip Level.sendBlockUpdated.
                level.getChunkAt(pair.plot()).setBlockState(pair.plot().above(), Blocks.DIAMOND_BLOCK.defaultBlockState(), 0);
                expect(Phase.REPLACED);
            }
            case REPLACED -> {
                // Stay in the same terrain chunk but outside vanilla's 64-block event radius.
                level.setBlockAndUpdate(DISTANT.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayerByName("PairLate").teleportTo(
                        DISTANT.getX() + 0.5, DISTANT.getY(), DISTANT.getZ() + 0.5);
                level.setBlockAndUpdate(pair.plot().above(2), Blocks.PISTON.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.UP));
                expect(Phase.PISTON);
            }
            case PISTON -> {
                level.setBlockAndUpdate(pair.plot().above(2).east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                expect(Phase.POWERED);
            }
            case POWERED -> {
                level.removeBlock(pair.plot().above(2), false);
                level.removeBlock(pair.plot().above(2).east(), false);
                var view = SITE.offset(1, -2, 3);
                server.getPlayerList().getPlayerByName("PairLate").teleportTo(
                        view.getX() + 0.5, view.getY(), view.getZ() + 0.5);
                level.removeBlock(DISTANT.below(), false);
                var plot = Sable.HELPER.getContaining(level, pair.plot()).getPlot();
                int chunks = plot.getLoadedChunks().size();
                for (int i = 1; i <= SPAN; i++) {
                    level.setBlockAndUpdate(pair.plot().below().east(i), Blocks.SLIME_BLOCK.defaultBlockState());
                }
                level.setBlockAndUpdate(pair.plot().east(SPAN), Blocks.EMERALD_BLOCK.defaultBlockState());
                if (plot.getLoadedChunks().size() <= chunks) throw new AssertionError("No plot growth");
                expect(Phase.EXTENDED);
            }
            case EXTENDED -> {
                level.setBlockAndUpdate(REMOTE.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayerByName("PairLate").teleportTo(
                        REMOTE.getX() + 0.5, REMOTE.getY(), REMOTE.getZ() + 0.5);
                expect(Phase.AWAY);
            }
            case AWAY -> {
                level.setBlockAndUpdate(pair.plot().east(SPAN), Blocks.BARREL.defaultBlockState());
                expect(Phase.EDITED);
            }
            case EDITED -> {
                var view = SITE.offset(1, -2, 3);
                server.getPlayerList().getPlayerByName("PairLate").teleportTo(
                        view.getX() + 0.5, view.getY(), view.getZ() + 0.5);
                expect(Phase.RETURNED);
            }
            case RETURNED -> {
                level.setBlockAndUpdate(pair.plot().below().west(), Blocks.SLIME_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(pair.plot().west(), SimBlocks.STEERING_WHEEL.getDefaultState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
                level.setBlockAndUpdate(pair.plot().east(), SimBlocks.THROTTLE_LEVER.getDefaultState()
                        .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
                expect(Phase.CONTROLS);
            }
            case CONTROLS -> expect(Phase.RIGHT);
            case RIGHT -> {
                if (!atAngle(level, 45)) return;
                expect(Phase.LEFT);
            }
            case LEFT -> {
                if (!atAngle(level, -45)) return;
                expect(Phase.DRIVE);
            }
            case DRIVE -> {
                if (!soak.finished(server, pair, tickStart)) return;
                expect(Phase.SAMPLED);
            }
            case SAMPLED -> {
                var body = Sable.HELPER.getContaining(level, pair.plot());
                SimAssemblyHelper.disassembleSubLevel(level, body, pair.plot(), SITE, Rotation.NONE, false);
                expect(Phase.RESTORED);
            }
            case RESTORED -> {
                if (ride == null) checkUnloaded(level);
                if (RIDE) {
                    if (ride == null) ride = new PairRide();
                    if (!ride.finished(level)) return;
                }
                done = true;
                System.out.println("TETO_PAIR_OK " + joined + " " + pair);
                Files.createFile(SYNC.resolve("done"));
                server.halt(false);
            }
        }
    }

    private boolean atAngle(ServerLevel level, int angle) {
        var wheel = (SteeringWheelBlockEntity) level.getBlockEntity(pair.plot().west());
        return Math.abs(wheel.getAngle() - angle) < 0.01 && wheel.getGeneratedSpeed() == 0 && !wheel.held;
    }

    private void assemble(ServerLevel level) throws Exception {
        var result = SimAssemblyHelper.assembleFromSingleBlock(level, SITE, SITE.below(), true, true);
        if (result == null || !(result.subLevel() instanceof ServerSubLevel body)) {
            throw new AssertionError("Assembly failed");
        }
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        pair = new Pair(body.getUniqueId(), SITE.offset(result.offset()));
        pair.publish();
        expect(Phase.ASSEMBLED);
    }

    private void expect(Phase next) throws IOException {
        phase = next;
        System.out.println("TETO_PAIR_WAIT " + phase + " " + pair);
        Files.createFile(SYNC.resolve(phase.name()));
    }
}
