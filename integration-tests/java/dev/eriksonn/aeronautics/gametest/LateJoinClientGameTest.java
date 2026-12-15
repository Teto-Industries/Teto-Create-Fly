package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.client.catnip.ghostblock.GhostBlocks;
import com.zurrtum.create.content.contraptions.AssemblyException;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.render.SubLevelDynamicLights;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import dev.simulated_team.simulated.content.blocks.nav_table.NavTableBlockEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("UnstableApiUsage")
public final class LateJoinClientGameTest implements FabricClientGameTest {
    public static volatile boolean watchingCompass;
    private static final BlockPos CARGO = new BlockPos(8, -58, 8);

    @Override
    public void runTest(final ClientGameTestContext context) {
        try (TestDedicatedServerContext dedicated = context.worldBuilder().createServer(serverProperties())) {
            final CargoBody cargo = dedicated.computeOnServer(server -> assemble(server.overworld()));
            System.out.println("AERONAUTICS_LATE_JOIN before connect: " + cargo);
            try (TestDedicatedServerConnection connection = dedicated.connect()) {
                final Vec3 view = Vec3.atBottomCenterOf(CARGO).add(0, -2, 3);
                dedicated.runOnServer(server -> server.getPlayerList().getPlayers().getFirst()
                        .teleportTo(view.x, view.y, view.z));
                context.waitFor(client -> client.player != null && client.player.position().distanceToSqr(view) < 0.01);
                context.waitFor(client -> {
                    final var body = Sable.HELPER.getContaining(client.level, cargo.plot());
                    return body != null && cargo.id().equals(body.getUniqueId())
                            && client.level.getBlockState(cargo.plot()).is(Blocks.BARREL)
                            && client.level.getBlockEntity(cargo.plot()) instanceof BarrelBlockEntity
                            && client.level.isEmptyBlock(CARGO);
                });
                context.runOnClient(client -> client.player.lookAt(
                        EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(CARGO)));
                awaitTarget(context, cargo.plot());
                context.takeScreenshot("late-join-assembled-barrel");
                checkTracking(context, dedicated, cargo);
                checkCompass(context, cargo.plot().east());
                checkPreview(context, cargo.plot().above());

                dedicated.runOnServer(server -> disassemble(server.overworld(), cargo));
                context.waitFor(client -> client.level != null
                        && SubLevelContainer.getContainer(client.level).getSubLevel(cargo.id()) == null
                        && Sable.HELPER.getContaining(client.level, cargo.plot()) == null
                        && client.level.getBlockState(CARGO).is(Blocks.BARREL)
                        && client.level.getBlockEntity(CARGO) instanceof BarrelBlockEntity);
                awaitTarget(context, CARGO);
                context.takeScreenshot("late-join-disassembled-barrel");
                checkCompass(context, CARGO.east());
                checkPreview(context, CARGO.above());
                System.out.println("AERONAUTICS_LATE_JOIN client tracked disassembly: " + cargo);
            }
            // Client disconnect unloads the synced server config in this shared JVM.
            dedicated.runOnServer(server -> SubLevelDynamicLights.tick(server.overworld()));
        }
    }

    private static void checkPreview(ClientGameTestContext context, BlockPos pos) {
        // The transparent renderer is transformed lazily on the first placement preview.
        var rendered = new AtomicBoolean();
        context.runOnClient(client -> GhostBlocks.getInstance()
                .showGhostState(pos, Blocks.STONE.defaultBlockState(), 10).at(pos).alpha(() -> {
                    rendered.set(true);
                    return 1f;
                }));
        context.waitTicks(12);
        if (!rendered.get()) throw new AssertionError("No placement preview rendered at " + pos);
    }

    private static void checkCompass(ClientGameTestContext context, BlockPos pos) {
        context.waitFor(client -> client.level.getBlockEntity(pos) instanceof NavTableBlockEntity table
                && table.getHeldItem().is(Items.COMPASS));
        watchingCompass = true;
        try {
            context.waitTicks(20);
            if (watchingCompass) throw new AssertionError("No navigation item drawn at " + pos);
        } finally {
            watchingCompass = false;
        }
    }

    private static void checkTracking(ClientGameTestContext context, TestDedicatedServerContext dedicated, CargoBody cargo) {
        final var keys = dedicated.computeOnServer(server -> watchTracking(server.overworld(), cargo));
        context.waitTicks(10);
        dedicated.runOnServer(server -> {
            if (keys.scans != 0) throw new AssertionError("Rescanned a stable plot " + keys.scans + " times");
            // Simulate one stale key without removing a real chunk from under the physics engine.
            if (!keys.add(Long.MIN_VALUE)) throw new AssertionError("Expected an unused tracking key");
        });
        context.waitTicks(10);
        dedicated.runOnServer(server -> {
            if (keys.scans != 1 || keys.contains(Long.MIN_VALUE)) {
                throw new AssertionError("Expected one reconciliation after plot shrink, got " + keys.scans);
            }
        });
    }

    private static TrackingKeys watchTracking(ServerLevel level, CargoBody cargo) {
        var container = (ServerSubLevelContainer) SubLevelContainer.getContainer(level);
        var plot = container.getSubLevel(cargo.id()).getPlot();
        try {
            var field = SubLevelTrackingSystem.class.getDeclaredField("syncedChunks");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            var synced = (Map<LevelPlot, LongOpenHashSet>) field.get(container.trackingSystem());
            var keys = new TrackingKeys();
            keys.addAll(synced.get(plot));
            synced.put(plot, keys);
            return keys;
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static final class TrackingKeys extends LongOpenHashSet {
        private int scans;

        @Override
        public boolean retainAll(LongCollection keys) {
            scans++;
            return super.retainAll(keys);
        }
    }

    private static void awaitTarget(final ClientGameTestContext context, final BlockPos expected) {
        context.waitFor(client -> client.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(expected));
    }

    private static CargoBody assemble(final ServerLevel level) {
        level.setBlockAndUpdate(CARGO.below(), Blocks.SLIME_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(CARGO, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(CARGO.below().east(), Blocks.SLIME_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(CARGO.east(), SimBlocks.NAVIGATION_TABLE.get().defaultBlockState());
        ((NavTableBlockEntity) level.getBlockEntity(CARGO.east())).setHeldItem(new ItemStack(Items.COMPASS));
        try {
            final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, CARGO, CARGO.below(), true, true);
            if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
                throw new AssertionError("Failed to assemble the barrel platform before login");
            }
            final BlockPos plot = CARGO.offset(assembly.offset());
            if (!level.isEmptyBlock(CARGO) || !level.getBlockState(plot).is(Blocks.BARREL)) {
                throw new AssertionError("Assembly did not move the barrel to " + plot);
            }
            PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
            return new CargoBody(body.getUniqueId(), plot);
        } catch (AssemblyException exception) {
            throw new AssertionError("Pre-login assembly failed", exception);
        }
    }

    private static void disassemble(final ServerLevel level, final CargoBody cargo) {
        final var body = Sable.HELPER.getContaining(level, cargo.plot());
        if (body == null || !cargo.id().equals(body.getUniqueId())) {
            throw new AssertionError("Server lost the pre-join body: " + cargo);
        }
        SimAssemblyHelper.disassembleSubLevel(level, body, cargo.plot(), CARGO, Rotation.NONE, false);
    }

    private static Properties serverProperties() {
        final Properties properties = new Properties();
        properties.setProperty("online-mode", "false");
        properties.setProperty("server-ip", "127.0.0.1");
        try (ServerSocket socket = new ServerSocket(0)) {
            properties.setProperty("server-port", Integer.toString(socket.getLocalPort()));
        } catch (IOException exception) {
            throw new AssertionError("Could not find a dedicated server port", exception);
        }
        return properties;
    }

    private record CargoBody(UUID id, BlockPos plot) {}
}
