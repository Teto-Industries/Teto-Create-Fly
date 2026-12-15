package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.AssemblyException;
import com.zurrtum.create.content.contraptions.actors.seat.SeatEntity;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class ServerScalingTests {
    @GameTest
    public void plotChunkBypassesGenerationCache(GameTestHelper helper) throws AssemblyException {
        var level = helper.getLevel();
        var source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, Blocks.STONE.defaultBlockState());
        var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected plot");
        }
        var plot = source.offset(assembly.offset());
        var container = SubLevelContainer.getContainer(level);
        var pos = ChunkPos.containing(plot);
        var cache = level.getChunkSource();
        try {
            var actual = container.getChunk(pos);
            if (actual == null || cache.getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false) != actual
                    || level.getChunkAt(plot) != actual || cache.getChunkNow(pos.x(), pos.z()) != actual) {
                throw helper.assertionException("Plot chunk replaced by terrain");
            }
            var adjacent = plot.east(16);
            var next = ChunkPos.containing(adjacent);
            if (!level.getChunkAt(adjacent).isEmpty()) throw helper.assertionException("Expected empty neighbor");
            body.getPlot().ensureChunkAt(next);
            if (level.getChunkAt(adjacent) != container.getChunk(next)) {
                throw helper.assertionException("Empty plot chunk still cached after allocation");
            }
            var section = actual.getSection(actual.getSectionIndex(plot.getY()));
            level.setBlockAndUpdate(plot, Blocks.OAK_LEAVES.defaultBlockState());
            if (!section.isRandomlyTickingBlocks()) throw helper.assertionException("Missing leaf ticks");
            level.setBlockAndUpdate(plot, Blocks.STONE.defaultBlockState());
            if (section.isRandomlyTickingBlocks()) throw helper.assertionException("Stale leaf ticks");
        } finally {
            container.removeSubLevel(body, SubLevelRemovalReason.REMOVED);
        }
        if (cache.getChunkNow(pos.x(), pos.z()) != null || !level.getChunkAt(plot).isEmpty()) {
            throw helper.assertionException("Plot chunk still cached after removal");
        }
        var replacement = container.allocateNewSubLevel(body.logicalPose());
        try {
            if (!replacement.getPlot().contains(pos)) throw helper.assertionException("Expected address reuse");
            replacement.getPlot().ensureChunkAt(pos);
            if (level.getChunkAt(plot) != container.getChunk(pos)) {
                throw helper.assertionException("Wrong chunk after plot address reuse");
            }
        } finally {
            container.removeSubLevel(replacement, SubLevelRemovalReason.REMOVED);
        }
        helper.succeed();
    }

    @GameTest
    public void plotLeavesReceiveRandomTicks(GameTestHelper helper) throws AssemblyException {
        var level = helper.getLevel();
        var source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, Blocks.STONE.defaultBlockState());
        var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected plot");
        }
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        var first = source.offset(assembly.offset()).above().offset(-4, 0, -4);
        var last = first.offset(7, 0, 7);
        for (var pos : BlockPos.betweenClosed(first, last)) {
            level.setBlockAndUpdate(pos, Blocks.OAK_LEAVES.defaultBlockState());
        }
        // Only a random tick decays unsupported leaves. Expect ~36 hits in 12 ticks.
        var rules = level.getGameRules();
        int speed = rules.get(GameRules.RANDOM_TICK_SPEED);
        rules.set(GameRules.RANDOM_TICK_SPEED, 192, level.getServer());
        helper.runAfterDelay(12, () -> {
            rules.set(GameRules.RANDOM_TICK_SPEED, speed, level.getServer());
            try {
                if (body.isRemoved() || BlockPos.betweenClosedStream(first, last).noneMatch(level::isEmptyBlock)) {
                    throw helper.assertionException("No random leaf decay on plot");
                }
                var chunk = level.getChunkAt(first);
                int[] visits = {0};
                level.getChunkSource().chunkMap.forEachBlockTickingChunk(candidate -> {
                    if (candidate == chunk) visits[0]++;
                });
                if (visits[0] != 1) throw helper.assertionException("Plot chunk visits: " + visits[0]);
                helper.succeed();
            } finally {
                body.markRemoved();
            }
        });
    }

    @GameTest(maxTicks = 280)
    public void plotEntityTicksAfterStaging(GameTestHelper helper) throws AssemblyException {
        var level = helper.getLevel();
        var source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, Blocks.STONE.defaultBlockState());
        var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected plot");
        }
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        var pos = Vec3.atCenterOf(source.offset(assembly.offset()).above());
        var item = new ItemEntity(level, pos.x, pos.y, pos.z, new ItemStack(Items.DIAMOND));
        item.setNoGravity(true);
        item.setDeltaMovement(Vec3.ZERO);
        // Use the load path: addFreshEntity intentionally ejects ordinary drops.
        if (!level.addWithUUID(item)) throw helper.assertionException("Failed to add plot item");
        helper.runAfterDelay(260, () -> {
            try {
                if (item.isRemoved() || item.tickCount < 255 || Sable.HELPER.getContaining(item) != body) {
                    throw helper.assertionException("Plot item at " + item.position() + " ticks=" + item.tickCount);
                }
                helper.succeed();
            } finally {
                item.discard();
                body.markRemoved();
            }
        });
    }

    private static boolean optimizedTracking() throws ReflectiveOperationException {
        return FabricLoader.getInstance().isModLoaded("vmp") && Class.forName("com.ishland.vmp.common.config.Config")
                .getField("USE_OPTIMIZED_ENTITY_TRACKING").getBoolean(null);
    }

    private record PlotCart(ServerLevel level, ServerSubLevel body, ServerPlayer observer, Entity cart) {
        static PlotCart create(GameTestHelper helper) throws AssemblyException {
            var level = helper.getLevel();
            var source = helper.absolutePos(new BlockPos(2, 2, 2));
            level.setBlockAndUpdate(source, Blocks.STONE.defaultBlockState());
            var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
            var body = (ServerSubLevel) assembly.subLevel();
            PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
            var observer = helper.makeMockServerPlayerInLevel();
            observer.setNoGravity(true);
            observer.setPos(Vec3.atCenterOf(source.south(5)));
            var cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
            var rail = source.offset(assembly.offset()).above();
            level.setBlockAndUpdate(rail, Blocks.RAIL.defaultBlockState());
            cart.snapTo(Vec3.atBottomCenterOf(rail));
            cart.setNoGravity(true);
            cart.setPermanentlyInvulnerable(true);
            if (!level.addWithUUID(cart)) throw helper.assertionException("Failed to add plot cart");
            return new PlotCart(level, body, observer, cart);
        }

        boolean visible() {
            Set<Entity> tracked = new HashSet<>();
            level.getChunkSource().chunkMap.forEachEntityTrackedBy(observer, tracked::add);
            return tracked.contains(cart);
        }

        void remove() {
            level.getServer().getPlayerList().remove(observer);
            cart.discard();
            body.markRemoved();
        }
    }

    @GameTest(maxTicks = 230)
    public void vmpDropsObserverOnMigration(GameTestHelper helper) throws Exception {
        if (!optimizedTracking()) {
            helper.succeed();
            return;
        }
        var test = PlotCart.create(helper);
        helper.runAfterDelay(199, () -> {
            if (!test.visible()) {
                test.remove();
                throw helper.assertionException("Missing staged observer");
            }
            test.observer.setPos(test.observer.position().add(384, 0, 0));
        });
        helper.runAfterDelay(205, () -> {
            try {
                if (test.cart.isRemoved()) throw helper.assertionException("Lost plot cart");
                if (test.visible()) throw helper.assertionException("VMP kept out-of-range staged observer");
                helper.succeed();
            } finally {
                test.remove();
            }
        });
    }

    @GameTest(maxTicks = 250)
    public void vmpExpandsStationaryCartRange(GameTestHelper helper) throws Exception {
        if (!optimizedTracking()) {
            helper.succeed();
            return;
        }
        var test = PlotCart.create(helper);
        var players = test.level.getServer().getPlayerList();
        int distance = players.getViewDistance();
        players.setViewDistance(10);
        var options = test.observer.clientInformation();
        test.observer.updateOptions(new ClientInformation(options.language(), 10, options.chatVisibility(),
                options.chatColors(), options.modelCustomisation(), options.mainHand(), options.textFilteringEnabled(),
                options.allowsListing(), options.particleStatus()));
        // Ten cells away: beyond VMP's padded cart radius (8 + 1), within the cow's 160 blocks.
        helper.runAfterDelay(205, () -> {
            var center = test.body.logicalPose().transformPosition(test.cart.position());
            test.observer.setPos(center.add(160, 0, 0));
        });
        var cow = EntityTypes.COW.create(test.level, EntitySpawnReason.COMMAND);
        cow.setNoAi(true);
        cow.snapTo(test.cart.position());
        helper.runAfterDelay(210, () -> {
            if (test.visible() || !test.level.addWithUUID(cow) || !cow.startRiding(test.cart, true, false)) {
                cow.discard();
                test.remove();
                players.setViewDistance(distance);
                throw helper.assertionException("Expected hidden cart and successful boarding");
            }
        });
        helper.runAfterDelay(220, () -> {
            try {
                if (!test.body.getTrackingPlayers().contains(test.observer.getUUID())) {
                    throw helper.assertionException("Missing plot membership");
                }
                if (!test.visible()) throw helper.assertionException("VMP missed cart after boarding");
                helper.succeed();
            } finally {
                cow.discard();
                test.remove();
                players.setViewDistance(distance);
            }
        });
    }

    @GameTest
    public void vmpHooksFollowEffectiveConfig(GameTestHelper helper) throws Exception {
        boolean enabled = optimizedTracking();
        checkHook(helper, enabled, "net.minecraft.server.level.ChunkMap$TrackedEntity", "sable$requirePlotObserver");
        if (FabricLoader.getInstance().isModLoaded("vmp")) {
            checkHook(helper, enabled, "com.ishland.vmp.common.playerwatching.NearbyEntityTracking", "sable$worldPosition");
        }
        helper.succeed();
    }

    private static void checkHook(GameTestHelper helper, boolean enabled, String target, String hook) throws ClassNotFoundException {
        boolean applied = Arrays.stream(Class.forName(target).getDeclaredMethods())
                .anyMatch(method -> method.getName().contains(hook));
        if (enabled != applied) throw helper.assertionException("VMP optimized=" + enabled + " " + hook + "=" + applied);
    }

    // Dedicated probe: package this class and its nested entrypoints in place of
    // the pair probe. Use scripts/pair's two offline profiles and sync directory.
    private static Path sync(String name) {
        return Path.of(System.getProperty("teto.pair"), name);
    }

    public static final class Server implements DedicatedServerModInitializer {
        private static final BlockPos SITE = new BlockPos(8, 205, 8);
        private final List<Entity> residents = new ArrayList<>();
        private final List<Entity> carts = new ArrayList<>();
        private final Set<String> joined = new HashSet<>();
        private final long[] samples = new long[300];
        private long start;
        private int age, together;
        private ServerSubLevel ship;
        private BlockPos plot;
        private Vector3d origin;
        private boolean optimized;

        @Override
        public void onInitializeServer() {
            ServerTickEvents.START_SERVER_TICK.register(server -> start = System.nanoTime());
            ServerTickEvents.END_SERVER_TICK.register(server -> {
                try {
                    tick(server);
                } catch (Exception e) {
                    throw new IllegalStateException("Scaling probe at " + age, e);
                }
            });
        }

        private void tick(MinecraftServer server) throws Exception {
            var level = server.overworld();
            if (!Files.exists(sync("TERRAIN"))) {
                var config = Class.forName("com.ishland.vmp.common.config.Config");
                optimized = config.getField("USE_OPTIMIZED_ENTITY_TRACKING").getBoolean(null);
                boolean staged = config.getField("OPTIMIZED_ENTITY_TRACKING_USE_STAGING_AREA").getBoolean(null);
                System.out.println("TETO_SCALE optimized=" + optimized + " staging=" + staged);
                if (optimized != Boolean.getBoolean("teto.optimized") || !staged) throw new AssertionError("VMP config");
                if (optimized) level.getChunkSource().chunkMap.getClass().getDeclaredField("nearbyEntityTracking");
                for (int x = -1; x <= 25; x++) level.setChunkForced(x, 0, true);
                Files.createFile(sync("TERRAIN"));
                return;
            }
            var players = level.players();
            for (var player : players) {
                if (joined.add(player.getGameProfile().name())) {
                    var pos = SITE.offset(joined.size() * 2, 0, 15);
                    level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                    player.teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
                }
            }
            if (joined.size() != players.size()) throw new AssertionError("Disconnected");
            if (players.isEmpty()) return;
            if (++age == 30) build(level);
            if (age == 50) assemble(level);
            if (age < 50) return;
            // Metadata must arrive through ServerEntity.sendChanges in both VMP paths.
            if (age == 120 || age == 310) residents.getLast().setCustomName(Component.literal("age" + age));
            if (age == 330) Files.createFile(sync("BOTH"));
            if (players.size() == 2) together++;
            if (age == 150 || age == 325) check(level, true, "early" + age);
            if (together == 80) check(level, true, "late");
            if (together == 100) spawnCarts(level);
            if (together > 360 && together <= 660) samples[together - 361] = System.nanoTime() - start;
            if (together == 660) {
                for (var cart : carts) {
                    if (cart.isRemoved() || cart.tickCount < 550) throw new AssertionError("Inactive cart " + cart);
                }
                Arrays.sort(samples);
                System.out.printf("TETO_SCALE carts=%d players=%d ticks=%d mean=%.3f p50=%.3f p95=%.3f p99=%.3f max=%.3f%n",
                        carts.size(), players.size(), samples.length, Arrays.stream(samples).average().orElseThrow() / 1e6,
                        samples[149] / 1e6, samples[284] / 1e6, samples[296] / 1e6, samples[299] / 1e6);
                check(level, true, "sampled");
            }
            if (optimized && together == 770) check(level, false, "away");
            if (optimized && together == 900) check(level, true, "returned");
            // Change membership without changing the horizontal distance or spatial cell.
            if (optimized && together == 930) SableConfig.SUB_LEVEL_TRACKING_RANGE.set(2.0);
            if (optimized && together == 950) {
                for (var player : players) {
                    Set<Entity> tracked = new HashSet<>();
                    level.getChunkSource().chunkMap.forEachEntityTrackedBy(player, tracked::add);
                    if (ship.getTrackingPlayers().contains(player.getUUID()) || tracked.contains(residents.getFirst())) {
                        throw new AssertionError("Seat visible without plot membership");
                    }
                }
                SableConfig.SUB_LEVEL_TRACKING_RANGE.set(320.0);
            }
            if (optimized && together == 980) check(level, true, "readmitted");
            if (together == (optimized ? 990 : 690)) {
                for (var player : players) {
                    var name = player.getGameProfile().name();
                    for (String phase : List.of("late", "sampled", "away", "returned")) {
                        if (!optimized && (phase.equals("away") || phase.equals("returned"))) continue;
                        if (!Files.exists(sync(name + phase))) throw new AssertionError(name + " missed " + phase);
                    }
                }
                if (!Files.exists(sync("PairFirstearly150")) || !Files.exists(sync("PairFirstearly325"))) {
                    throw new AssertionError("First client missed staged or mature entities");
                }
                System.out.println("TETO_SCALE_OK age=" + age);
                Files.createFile(sync("done"));
                server.halt(false);
                return;
            }
            double x = together < 670 ? 21 * Math.sin(age * .055) : Math.clamp(5 * (100 - Math.abs(together - 770)), 0, 384);
            var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
            pipeline.resetVelocity(ship);
            pipeline.teleport(ship, new Vector3d(origin).add(x, 0, 0), new Quaterniond());
            ship.updateBoundingBox();
            if (age % 5 == 0) level.setBlockAndUpdate(plot.above().east(8),
                    (age % 10 == 0 ? Blocks.REDSTONE_BLOCK : Blocks.STONE).defaultBlockState());
        }

        private void build(ServerLevel level) {
            for (int x = -15; x <= 15; x++) {
                for (int z = -9; z <= 9; z++) level.setBlockAndUpdate(SITE.offset(x, 0, z), Blocks.OAK_PLANKS.defaultBlockState());
                if (x % 3 == 0) level.setBlockAndUpdate(SITE.offset(x, 1, -8), Blocks.GLOWSTONE.defaultBlockState());
            }
            var motor = SITE.offset(-10, 1, 0);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
            ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(64);
            level.setBlockAndUpdate(motor.above(), AllBlocks.SHAFT.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(SITE.offset(-15, 0, -9), SITE.offset(15, 2, 9))));
        }

        private void assemble(ServerLevel level) throws Exception {
            var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, SITE, SITE, true, true);
            ship = (ServerSubLevel) assembly.subLevel();
            origin = new Vector3d(ship.logicalPose().position()).add(0, 8, 0);
            plot = SITE.offset(assembly.offset());
            level.setBlockAndUpdate(plot.offset(0, 1, -8), Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
            var seat = plot.above();
            level.setBlockAndUpdate(seat, BuiltInRegistries.BLOCK.getValue(Identifier.parse("create:red_seat")).defaultBlockState());
            var vehicle = new SeatEntity(level);
            add(level, vehicle, seat);
            var cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
            add(level, cow, seat.above());
            if (!cow.startRiding(vehicle, true, false)) throw new AssertionError("Seat");
            add(level, EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND), seat.east(3));
            add(level, EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND), seat.west(3));
            add(level, new ItemEntity(level, 0, 0, 0, new ItemStack(Items.DIAMOND)), seat.south(3));
            Files.writeString(sync("ids"), residents.stream().map(e -> Integer.toString(e.getId())).collect(Collectors.joining(" ")));
        }

        private void add(ServerLevel level, Entity entity, BlockPos pos) {
            entity.snapTo(Vec3.atCenterOf(pos));
            entity.setDeltaMovement(Vec3.ZERO);
            entity.setNoGravity(true);
            entity.setPermanentlyInvulnerable(true);
            if (entity instanceof Mob mob) {
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            if (!level.addWithUUID(entity)) throw new AssertionError(entity);
            residents.add(entity);
        }

        private void spawnCarts(ServerLevel level) {
            for (int i = 0; i < 2000; i++) {
                var cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
                cart.snapTo(Vec3.atCenterOf(SITE.offset(2 * (i % 40) - 40, -30, 2 * (i / 40) - 36)));
                cart.setNoGravity(true);
                if (!level.addFreshEntity(cart)) throw new AssertionError(cart);
                carts.add(cart);
            }
        }

        private void check(ServerLevel level, boolean visible, String phase) throws IOException {
            var world = ship.logicalPose().transformPosition(Vec3.atCenterOf(plot));
            for (var player : level.players()) {
                Set<Entity> tracked = new HashSet<>();
                level.getChunkSource().chunkMap.forEachEntityTrackedBy(player, tracked::add);
                if (ship.getTrackingPlayers().contains(player.getUUID()) != visible || visible != (world.distanceTo(player.position()) < 48)) {
                    throw new AssertionError(phase + " ship at " + world + " observers=" + ship.getTrackingPlayers());
                }
                for (var entity : residents) {
                    if (!entity.isAlive() || entity.tickCount < age - 52 || tracked.contains(entity) != visible) {
                        throw new AssertionError(phase + " " + player + " " + entity + " ticks=" + entity.tickCount + " tracked=" + tracked.contains(entity));
                    }
                }
            }
            if (Sable.HELPER.getContaining(residents.getFirst()) != ship) throw new AssertionError("Seat left plot");
            System.out.println("TETO_SCALE " + phase + " age=" + age + " at=" + world + " residents=" + residents);
            Files.createFile(sync(phase));
        }
    }

    public static final class Client implements ClientModInitializer {
        private final List<String> phases = new ArrayList<>(List.of("early150", "early325", "late", "sampled", "away", "returned"));

        @Override
        public void onInitializeClient() {
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (Files.exists(sync("done"))) {
                    client.stop();
                    return;
                }
                if (client.level == null || client.player == null || phases.isEmpty()) return;
                String phase = phases.getFirst();
                String name = client.player.getGameProfile().name();
                if (name.equals("PairLate") && phase.startsWith("early")) {
                    phases.removeFirst();
                    return;
                }
                if (!Files.exists(sync(phase))) return;
                try {
                    for (String id : Files.readString(sync("ids")).split(" ")) {
                        var entity = client.level.getEntity(Integer.parseInt(id));
                        if ((entity == null) != phase.equals("away")) return;
                        if (entity instanceof ItemEntity && phase.startsWith("early")) {
                            String expected = phase.equals("early150") ? "age120" : "age310";
                            if (!entity.getName().getString().equals(expected)) return;
                        }
                    }
                    System.out.println("TETO_SCALE_SEEN " + name + " " + phase);
                    Files.createFile(sync(name + phase));
                    phases.removeFirst();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }
}
