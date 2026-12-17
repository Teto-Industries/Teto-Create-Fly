package dev.teto.pair;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.index.SimClickInteractions;
import dev.simulated_team.simulated.util.hold_interaction.HoldInteractionManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.util.UUID;

import static dev.teto.pair.Pair.*;

public final class PairClient implements ClientModInitializer {
    private static final int STABLE_TICKS = 5;
    private Phase phase;
    private Pair pair;
    private int stable;
    private int waiting;
    private Phase input;
    private WeakReference<?> unsubmitted;
    private boolean sawPropeller;
    private Pair aircraft;
    private int flightStage;
    private static final PairFlights flights = new PairFlights();
    private static Pair observedPair;
    private static int fullChunks;
    private static boolean parentReplaced;
    private static int lightUpdates;
    private static BlockPos piston;
    private static int extensions;

    public static void onPistonExtension(BlockPos pos) {
        if (pos.equals(piston)) extensions++;
    }
    private static final int[] changes = new int[2];
    private static BlockPos edited;
    private static Block submitted;
    private static BlockPos chest;
    private static boolean submittedChest;

    public static void onBlockEntity(BlockPos pos, PoseStack pose) {
        if (chest == null || !chest.equals(pos)) return;
        var matrix = pose.last().pose();
        if (Math.abs(matrix.m30()) < 10 && Math.abs(matrix.m31()) < 10 && Math.abs(matrix.m32()) < 10) {
            submittedChest = true;
        }
    }

    public static void onPlotSection(long node, LevelChunkSection section) {
        if (edited != null && SectionPos.asLong(edited) == node) {
            submitted = section.getBlockState(edited.getX() & 15, edited.getY() & 15, edited.getZ() & 15).getBlock();
        }
    }

    public interface FlightOwner {
        void teto$setOwner(UUID id);
    }

    public static void onFlightSnapshot(UUID id, int tick, double altitude) {
        if (FLEET) flights.receive(id, tick, altitude);
    }

    private static boolean inChunk(BlockPos pos, int x, int z) {
        return pos.getX() >> 4 == x && pos.getZ() >> 4 == z;
    }

    public static void onFullChunk(int x, int z) {
        if (CONVOY) ConvoyClient.snapshot(x, z);
        if (observedPair != null && inChunk(SITE, x, z)) parentReplaced = true;
        if (observedPair != null && (inChunk(observedPair.plot(), x, z)
                || inChunk(observedPair.plot().east(SPAN), x, z))) fullChunks++;
    }

    public static void onBlockLight(int x, int z) {
        if (observedPair != null && inChunk(observedPair.plot(), x, z)) lightUpdates++;
    }

    // The render loop may process two alternating server updates before a single client tick.
    public static void onPlotPacket(ClientLevel level, BlockPos changed) {
        if (observedPair == null) return;
        for (int i = 0; i < changes.length; i++) {
            var pos = observedPair.plot().east(i == 0 ? 1 : SPAN - 1);
            if (!pos.equals(changed)) continue;
            var next = (changes[i] & 1) == 0 ? Blocks.GOLD_BLOCK : Blocks.IRON_BLOCK;
            if (level.getBlockState(pos).is(next)) changes[i]++;
        }
    }

    @Override
    public void onInitializeClient() {
        if (CONVOY) {
            ClientTickEvents.END_CLIENT_TICK.register(new ConvoyClient()::tick);
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                tick(client);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private void fly(Minecraft client, String name) throws IOException {
        if (aircraft == null) aircraft = Pair.read();
        var body = SubLevelContainer.getContainer(client.level).getSubLevel(aircraft.id());
        if (body == null || client.level.players().size() != 2 || flightStage == 2) return;
        for (var player : client.level.players()) {
            if (!PairRide.aboard(body, aircraft.plot(), player)) return;
        }
        double y = body.logicalPose().transformPosition(Vec3.atCenterOf(aircraft.plot())).y;
        if (flightStage == 1 && y < 165) return;
        if (name.equals("PairFirst")) {
            var throttle = SimClickInteractions.THROTTLE_LEVER_MANAGER;
            throttle.startHold(client.level, client.player, aircraft.plot());
            throttle.activeOnMouseMove(0, flightStage == 0 ? -180 : 180);
            HoldInteractionManager.stop();
        }
        System.out.println("TETO_PAIR_RIDER " + name + " stage=" + flightStage + " y=" + y);
        if (++flightStage == 2) Files.createFile(SYNC.resolve(name + "-flight"));
    }

    private void tick(Minecraft client) throws IOException {
        if (Files.exists(SYNC.resolve("done"))) {
            client.stop();
            return;
        }
        if (client.level == null || client.player == null) return;
        var name = client.player.getGameProfile().name();
        if (phase == null) phase = name.equals("PairFirst") ? Phase.TERRAIN : Phase.BOTH;
        if (RIDE && phase == Phase.RESTORED && stable == STABLE_TICKS && Files.exists(SYNC.resolve("boarded"))) {
            fly(client, name);
            return;
        }
        if (FLEET && phase == Phase.SAMPLED) {
            if (!sawPropeller) {
                sawPropeller = client.level.getGloballyRenderedBlockEntities().stream().anyMatch(entity ->
                        !entity.isRemoved() && entity instanceof dev.eriksonn.aeronautics.content.blocks.propeller.small.BasePropellerBlockEntity);
            }
            var container = SubLevelContainer.getContainer(client.level);
            double pointer = container.getInterpolation().getTickPointer();
            for (var body : container.getAllSubLevels()) {
                if (body.getUniqueId().equals(pair.id())) continue;
                flights.sample(body, pointer);
            }
        }
        if (!Files.exists(SYNC.resolve(phase.name())) || stable == STABLE_TICKS) return;
        if (pair == null && phase != Phase.TERRAIN) pair = Pair.read();
        if ((phase == Phase.RIGHT || phase == Phase.LEFT) && input != phase && name.equals("PairFirst")) {
            input = phase;
            var wheel = SimClickInteractions.STEERING_WHEEL_MANAGER;
            wheel.startHold(client.level, client.player, pair.plot().west());
            var entity = (SteeringWheelBlockEntity) client.level.getBlockEntity(pair.plot().west());
            float current = entity.getInteractionAngle(client.getDeltaTracker().getGameTimeDeltaTicks());
            int desired = phase == Phase.RIGHT ? 45 : -45;
            wheel.activeOnMouseMove(10 * (desired - current), 0);
            wheel.activeTick(client.level, client.player);
            HoldInteractionManager.stop();
            var throttle = SimClickInteractions.THROTTLE_LEVER_MANAGER;
            throttle.startHold(client.level, client.player, pair.plot().east());
            throttle.activeOnMouseMove(0, phase == Phase.RIGHT ? -144 : 108);
            HoldInteractionManager.stop();
        }
        client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SITE));
        var target = phase.barrel(pair);
        boolean away = phase.separated() && name.equals("PairLate");
        boolean distant = (phase == Phase.PISTON || phase == Phase.POWERED) && name.equals("PairLate");
        boolean inPosition = distant ? client.player.blockPosition().equals(DISTANT)
                : client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && hit.getBlockPos().equals(target);
        boolean observed = away
                ? client.player.blockPosition().equals(REMOTE) && SubLevelContainer.getContainer(client.level).getAllSubLevels().isEmpty()
                : inPosition && (phase != Phase.REINITIALIZED || parentReplaced) && Pair.matches(client.level, phase, pair);
        int expectedPlayers = phase.bothObservers() && !phase.separated() ? 2 : 1;
        if (!observed || client.level.players().size() != expectedPlayers) {
            stable = 0;
            if (++waiting % 100 == 0) {
                if (phase.ordinal() >= Phase.ADDED.ordinal() && phase.ordinal() <= Phase.RELIT.ordinal()) {
                    throw new AssertionError("Projection did not settle at " + phase + " enabled="
                            + SableConfig.SUB_LEVEL_DYNAMIC_LIGHTS.getAsBoolean()
                            + " parent=" + client.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, SITE.above(3)));
                }
                System.out.println("TETO_PAIR_PENDING " + name + " " + phase + " players=" + client.level.players().size()
                        + " hit=" + client.hitResult + " expected=" + target + " blocks=" + client.level.getBlockState(target)
                        + " / " + client.level.getBlockState(target.above()) + " end=" + client.level.getBlockState(target.east(SPAN))
                        + " position=" + client.player.blockPosition());
            }
            return;
        }
        if (phase == Phase.BOTH) chest = target.west();
        if (stable == 0 && phase == Phase.BOTH && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium")) {
            edited = target.above();
        }
        if (++stable < STABLE_TICKS) return;
        if (edited != null && (phase == Phase.ADDED || phase == Phase.REPLACED)) {
            var expected = phase == Phase.ADDED ? Blocks.GOLD_BLOCK : Blocks.DIAMOND_BLOCK;
            if (submitted != expected) throw new AssertionError("Expected plot submission " + expected + ", got " + submitted);
            System.out.println("TETO_PAIR_TERRAIN " + name + " " + submitted);
            if (phase == Phase.REPLACED) edited = null;
        }
        if (phase == Phase.BOTH) observedPair = pair;
        if (phase == Phase.ADDED || phase == Phase.REPLACED) {
            System.out.println("TETO_PAIR_LIGHT " + name + " " + phase + " packets=" + lightUpdates);
            if (lightUpdates == 0 || fullChunks != 0) throw new AssertionError("Expected incremental torch update");
            lightUpdates = 0;
        }
        if (phase == Phase.REPLACED) {
            observedPair = null;
            if (!submittedChest) throw new AssertionError("No nearby plot chest submitted for " + name);
            chest = null;
        }
        if (phase == Phase.PISTON) piston = target.above(2);
        if (phase == Phase.POWERED) {
            System.out.println("TETO_PAIR_PISTON " + name + " extensions=" + extensions);
            if (extensions != 1) throw new AssertionError("Expected one piston extension packet for " + name);
            piston = null;
        }
        if (phase == Phase.DRIVE) {
            observedPair = pair;
            // Extract without submitting, as for a culled entity. Do not retain it in the test.
            unsubmitted = new WeakReference<>(client.getEntityRenderDispatcher().extractEntity(client.player, 0));
        }
        if (phase == Phase.SAMPLED) {
            observedPair = null;
            System.out.println("TETO_PAIR_RESENDS " + name + " " + fullChunks);
            if (fullChunks != 0) throw new AssertionError("Unexpected plot chunk resends: " + fullChunks);
            int expected = PairSoak.WARMUP + PairSoak.SAMPLES;
            if (FLEET) flights.verify(name, expected / PairFleet.PERIOD * PairFleet.SIZE);
            System.out.println("TETO_PAIR_CHANGES " + name + " " + changes[0] + "/" + changes[1]);
            if (changes[0] != expected || changes[1] != expected) {
                throw new AssertionError("Expected " + expected + " transitions per chunk for " + name);
            }
        }
        if (phase == Phase.RESTORED) {
            // Outside the timed workload, in the dedicated test JVM only.
            for (int attempt = 0; attempt < 3 && !unsubmitted.refersTo(null); attempt++) System.gc();
            System.out.println("TETO_PAIR_RENDER_RELEASED " + unsubmitted.refersTo(null));
            if (!unsubmitted.refersTo(null)) throw new AssertionError("Retained unsubmitted entity render state");
        }
        if (phase == Phase.RESTORED && FLEET) {
            if (!sawPropeller) throw new AssertionError("No live global propeller");
            var global = client.level.getGloballyRenderedBlockEntities();
            long stale = global.stream().filter(entity -> entity.isRemoved()).count();
            System.out.println("TETO_PAIR_REMOVED_GLOBALS " + stale);
            if (stale != 0) throw new AssertionError("Still rendering " + stale + " removed block entities");
        }
        if (phase == Phase.RESTORED || (away && phase == Phase.AWAY)) checkUnloaded(client.level);
        System.out.println("TETO_PAIR_SEEN " + name + " " + phase + " " + pair);
        Files.createFile(SYNC.resolve(name + "-" + phase));
        if (phase != Phase.RESTORED) {
            waiting = 0;
            phase = Phase.values()[phase.ordinal() + 1];
            stable = 0;
        }
    }
}
