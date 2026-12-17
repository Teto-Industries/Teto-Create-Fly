package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.decoration.copycat.CopycatBlockEntity;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.kinetics.belt.BeltSlope;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.sublevel.render.PlotBlockEntities;
import dev.ryanhcode.sable.sublevel.render.PlotMeshCompiler;
import dev.ryanhcode.sable.sublevel.render.PlotSectionMesh;
import dev.ryanhcode.sable.sublevel.render.vanilla.VanillaChunkedSubLevelRenderData;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** JAVA_TOOL_OPTIONS='-Dteto.gpu=true -Dteto.gpuCycles=100' scripts/dev client */
public final class GpuAirshipRenderClientTest implements FabricClientGameTest {
    private static final boolean FACTORY = Boolean.getBoolean("teto.factory");
    private static final BlockPos SITE = new BlockPos(8, 96, 8);
    private static final BlockPos VIEW = SITE.offset(5, 14, 19);
    private static final BlockPos MIN = SITE.offset(-12, 0, -5);
    private static final BlockPos MAX = SITE.offset(12, FACTORY ? 7 : 6, 5);
    private static volatile Frames recording;
    private static Runnable probe;
    private static Runnable tickEdit;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!FACTORY && !Boolean.getBoolean("teto.gpu")) return;
        context.runOnClient(client -> {
            client.options.renderDistance().set(8);
            client.options.enableVsync().set(false);
            client.options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
            client.getWindow().setWindowed(1280, 720);
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> {
                if (tickEdit != null) tickEdit.run();
            });
            // Only time completed main passes, not extractions or Iris shadow passes.
            LevelRenderEvents.END_MAIN.register(ignored -> {
                Frames frames = recording;
                if (frames != null) frames.sample();
                if (probe != null) probe.run();
                PlotEntityPassTest.endFrame();
            });
        });
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            context.waitFor(client -> client.player != null && client.gui.screen() == null);
            Vec3 eyeBase = Vec3.atBottomCenterOf(VIEW);
            var blocks = server.computeOnServer(mc -> {
                mc.overworld().setBlockAndUpdate(VIEW.below(), Blocks.STONE.defaultBlockState());
                mc.getPlayerList().getPlayers().getFirst().teleportTo(eyeBase.x, eyeBase.y, eyeBase.z);
                return build(mc.overworld());
            });
            context.waitFor(client -> client.player.position().distanceToSqr(eyeBase) < 0.01);
            context.waitTicks(40);
            context.runOnClient(client -> {
                client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SITE.above(3)));
                System.out.println("TETO_GPU blocks=" + blocks.size() + " framebuffer=" + client.getWindow().getWidth()
                        + "x" + client.getWindow().getHeight() + " distance=" + client.options.getEffectiveRenderDistance()
                        + " limit=" + client.options.framerateLimit().get() + " vsync=" + client.options.enableVsync().get());
            });
            var ship = assemble(context, server, blocks);
            context.waitTicks(120);
            if (FACTORY) {
                context.runOnClient(client -> verifyFactory(client, ship.plot));
                flight(context, server, ship);
                context.runOnClient(client -> verifyFactory(client, ship.plot));
                System.out.println("TETO_GPU_OK factory");
                return;
            }
            screenshot(context, "deck");
            if (Boolean.getBoolean("teto.requireShaders") || FabricLoader.getInstance().isModLoaded("iris")) {
                context.runOnClient(client -> checkTerrainAliases());
            }
            var before = context.computeOnClient(client -> Submissions.current());
            var steady = context.computeOnClient(client -> MeshStats.current());
            flight(context, server, ship);
            context.runOnClient(client -> {
                before.checkFlight(client, ship);
                steady.checkMotion();
            });
            edit(context, server, ship);
            context.runOnClient(client -> steady.checkEdits());
            redraw(context, server, ship);
            denseUpdates(context, ship);
            coldCancellation(context, ship, false);
            coldCancellation(context, ship, true);
            long cancelled = interruptRebuild(context, ship) + interruptRebuild(context, ship);
            if (cancelled < 2) throw new AssertionError("Stale or closed build escaped cancellation");
            reload(context, ship);
            PlotEntityPassTest.check(context, ship.id, ship.plot);
            fog(context, server);
            disassemble(context, server, ship);
            int cycles = Integer.getInteger("teto.gpuCycles", 0);
            for (int i = 1; i <= cycles; i++) {
                disassemble(context, server, assemble(context, server, blocks));
                if (i % 20 == 0 || i == cycles) {
                    context.waitTicks(10);
                    System.gc();
                    var runtime = Runtime.getRuntime();
                    System.out.println("TETO_GPU cycles=" + i + " usedBytes=" + (runtime.totalMemory() - runtime.freeMemory()));
                }
            }
            System.out.println("TETO_GPU_OK");
        } finally {
            context.restoreDefaultGameOptions();
        }
    }

    private static List<BlockPos> build(ServerLevel level) {
        for (int x = -12; x <= 12; x++) {
            int width = Math.min(5, 15 - Math.abs(x));
            for (int z = -width; z <= width; z++) {
                for (int y = 0; y < 3; y++) {
                    var material = y == 2 ? Blocks.OAK_PLANKS : y == 1 && x % 4 == 0 ? Blocks.GLOWSTONE : Blocks.SPRUCE_PLANKS;
                    level.setBlockAndUpdate(SITE.offset(x, y, z), material.defaultBlockState());
                }
            }
        }
        for (int x = -10; x <= -1; x++) {
            for (int z = -4; z <= 0; z++) {
                level.setBlockAndUpdate(SITE.offset(x, 6, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
                if (x != -10 && x != -1 && z != -4 && z != 0) continue;
                for (int y = 3; y <= 5; y++) {
                    var wall = y == 3 || x % 3 == 0 ? Blocks.OAK_LOG : Blocks.STAINED_GLASS.cyan();
                    level.setBlockAndUpdate(SITE.offset(x, y, z), wall.defaultBlockState());
                }
            }
        }
        for (int x = 1; x <= 9; x++) {
            for (int z = -4; z <= 2; z++) {
                var pool = x == 1 || x == 9 || z == -4 || z == 2 ? Blocks.GLASS : Blocks.WATER;
                level.setBlockAndUpdate(SITE.offset(x, 3, z), pool.defaultBlockState());
            }
        }
        for (int x = -7; x <= 7; x++) {
            var cargo = x % 2 == 0 ? Blocks.CHEST : Blocks.BARREL;
            level.setBlockAndUpdate(SITE.offset(x, 3, 4), cargo.defaultBlockState());
        }
        for (int x : new int[]{-10, 10}) {
            var motor = SITE.offset(x, 3, 3);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(128);
            level.setBlockAndUpdate(motor.above(), AllBlocks.SHAFT.defaultBlockState()
                    .setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            level.setBlockAndUpdate(motor.above(2), AeroBlocks.ANDESITE_PROPELLER.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
        }
        if (FACTORY) buildFactory(level);
        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(MIN, MAX)) {
            if (!level.isEmptyBlock(pos)) blocks.add(pos.immutable());
        }
        if (blocks.size() < 1000) throw new AssertionError("Undersized airship: " + blocks.size());
        return blocks;
    }

    private static void buildFactory(ServerLevel level) {
        // Independent overhead line shafts: leave a gap between rows so cogs cannot cross-drive.
        for (int z = -4; z <= 4; z += 2) {
            for (int x : new int[]{-10, 10}) {
                for (int y = 3; y < 7; y++) {
                    var pos = SITE.offset(x, y, z);
                    if (level.isEmptyBlock(pos)) level.setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState());
                }
            }
            var start = SITE.offset(-10, 7, z);
            for (int i = 1; i <= 20; i++) {
                var state = switch (i) {
                    case 2, 6, 10, 14, 18 -> AllBlocks.COGWHEEL.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
                    case 4, 12 -> AllBlocks.GEARBOX.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
                    case 8, 16 -> AllBlocks.MECHANICAL_PRESS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
                    case 20 -> AllBlocks.ENCASED_FAN.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
                    default -> AllBlocks.SHAFT.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
                };
                level.setBlockAndUpdate(start.east(i), state);
            }
            drive(level, start, Direction.EAST, 64);
        }
        var start = SITE.offset(-7, 4, 4);
        var belt = AllBlocks.BELT.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)
                .setValue(BeltBlock.SLOPE, BeltSlope.HORIZONTAL);
        for (int i = 0; i < 15; i++) {
            var part = i == 0 ? BeltPart.START : i == 14 ? BeltPart.END : BeltPart.MIDDLE;
            level.setBlockAndUpdate(start.east(i), belt.setValue(BeltBlock.PART, part));
        }
        BeltBlock.initBelt(level, start);
        drive(level, start.north(), Direction.SOUTH, 16);
    }

    private static void drive(ServerLevel level, BlockPos pos, Direction facing, int speed) {
        level.setBlockAndUpdate(pos, AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, facing));
        ((CreativeMotorBlockEntity) level.getBlockEntity(pos)).generatedSpeed.setValue(speed);
    }

    private static void verifyFactory(Minecraft client, BlockPos plot) {
        int active = 0;
        for (var pos : BlockPos.betweenClosed(plot.offset(-10, 7, -4), plot.offset(10, 7, 4))) {
            if ((pos.getZ() - plot.getZ()) % 2 == 0 && pos.getX() != plot.getX() - 10) {
                requireSpeed(client, pos, 64);
                active++;
            }
        }
        for (int x = -7; x <= 7; x++) {
            requireSpeed(client, plot.offset(x, 4, 4), 16);
            active++;
        }
        for (int x : new int[]{-10, 10}) {
            requireSpeed(client, plot.offset(x, 5, 3), 128);
            active++;
        }
        System.out.println("TETO_GPU factory activeDriven=" + active);
    }

    private static void requireSpeed(Minecraft client, BlockPos pos, int rpm) {
        if (!(client.level.getBlockEntity(pos) instanceof KineticBlockEntity be) || Math.abs(be.getSpeed()) != rpm) {
            throw new AssertionError("Expected " + rpm + " RPM at " + pos + ": " + client.level.getBlockState(pos));
        }
    }

    private record Ship(UUID id, BlockPos plot, Vector3d origin) {}

    private static Ship assemble(ClientGameTestContext context, TestServerContext server, List<BlockPos> blocks) {
        var ship = server.computeOnServer(mc -> {
            var level = mc.overworld();
            var body = SubLevelAssemblyHelper.assembleBlocks(level, SITE, blocks, new BoundingBox3i(MIN, MAX));
            PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
            return new Ship(body.getUniqueId(), body.getPlot().getCenterBlock(), new Vector3d(body.logicalPose().position()));
        });
        context.waitFor(client -> SubLevelContainer.getContainer(client.level).getSubLevel(ship.id) instanceof ClientSubLevel body
                && body.getRenderData() != null && client.level.isEmptyBlock(SITE)
                && client.level.getBlockState(ship.plot.offset(5, 3, 0)).is(Blocks.WATER)
                && client.level.getBlockEntity(ship.plot.offset(10, 5, 3)) instanceof KineticBlockEntity rotor
                && rotor.getSpeed() != 0);
        context.waitFor(client -> PlotSectionMesh.liveBufferCount() > 0 && settled(client, ship));
        checkBuffers(context, true);
        return ship;
    }

    private static void disassemble(ClientGameTestContext context, TestServerContext server, Ship ship) {
        server.runOnServer(mc -> {
            var level = mc.overworld();
            var body = SubLevelContainer.getContainer(level).getSubLevel(ship.id);
            PhysicsStaffServerHandler.get(level).toggleLock(ship.id);
            SimAssemblyHelper.disassembleSubLevel(level, body, ship.plot, SITE, Rotation.NONE, false);
        });
        context.waitFor(client -> SubLevelContainer.getContainer(client.level).getSubLevel(ship.id) == null
                && client.level.getBlockState(SITE).is(Blocks.SPRUCE_PLANKS));
        context.waitFor(client -> PlotSectionMesh.liveBufferCount() == 0 && settled());
        checkBuffers(context, false);
    }

    private static void checkBuffers(ClientGameTestContext context, boolean assembled) {
        int live = context.computeOnClient(client -> PlotSectionMesh.liveBufferCount());
        if (assembled != (live > 0)) throw new AssertionError("Unexpected live plot buffers: " + live);
        System.out.println("TETO_GPU assembled=" + assembled + " liveBuffers=" + live);
    }

    private static VanillaChunkedSubLevelRenderData data(Minecraft client, Ship ship) {
        var owner = (ClientSubLevel) SubLevelContainer.getContainer(client.level).getSubLevel(ship.id);
        return (VanillaChunkedSubLevelRenderData) owner.getRenderData();
    }

    private static boolean settled(Minecraft client, Ship ship, BlockPos... positions) {
        if (!settled()) return false;
        var data = data(client, ship);
        var center = data.publication(SectionPos.asLong(ship.plot));
        if (center == null || !center.current()) return false;
        for (var pos : positions) {
            var mesh = data.publication(SectionPos.asLong(pos));
            if (mesh == null || !mesh.current()) return false;
        }
        return true;
    }

    private static boolean settled() {
        if (VanillaChunkedSubLevelRenderData.failures() != 0) throw new AssertionError("Plot build failed");
        return PlotMeshCompiler.backlog() == 0 && VanillaChunkedSubLevelRenderData.pending() == 0
                && PlotSectionMesh.deferredBytes() == 0;
    }

    private record MeshStats(long allocations, long updates, long rebuilds, long retained) {
        static MeshStats current() {
            return new MeshStats(PlotSectionMesh.indexAllocations(), PlotSectionMesh.indexUpdates(),
                    VanillaChunkedSubLevelRenderData.rebuildCount(), VanillaChunkedSubLevelRenderData.retainedDraws());
        }

        void checkMotion() {
            var end = current();
            System.out.println("TETO_GPU indexAlloc=" + (end.allocations - allocations) + " rebuilds=" + (end.rebuilds - rebuilds)
                    + " indexUpdates=" + (end.updates - updates) + " backlog=" + PlotMeshCompiler.backlog()
                    + " deferredBytes=" + PlotSectionMesh.deferredBytes() + " oldestFrames=" + VanillaChunkedSubLevelRenderData.oldestFrames());
            if (end.allocations != allocations || end.rebuilds != rebuilds) throw new AssertionError("Unstable flight meshes");
            if (!Minecraft.getInstance().gameRenderer.useImprovedTransparency() && updates == end.updates) {
                throw new AssertionError("No in-place translucent sorts during motion");
            }
        }

        void checkEdits() {
            var end = current();
            System.out.println("TETO_GPU retainedDraws=" + (end.retained - retained) + " editRebuilds=" + (end.rebuilds - rebuilds)
                    + " discarded=" + VanillaChunkedSubLevelRenderData.discardedCount());
            if (end.retained == retained || end.rebuilds == rebuilds) throw new AssertionError("No retained mesh during edit");
        }
    }

    private record Submissions(long main, long shadow, long duplicates) {
        static Submissions current() {
            return new Submissions(PlotBlockEntities.mainSubmissions(), PlotBlockEntities.shadowSubmissions(),
                    PlotBlockEntities.duplicateSubmissions());
        }

        void checkFlight(Minecraft client, Ship ship) {
            var end = current();
            System.out.println("TETO_GPU plotBE main=" + (end.main - main) + " shadow=" + (end.shadow - shadow)
                    + " duplicates=" + (end.duplicates - duplicates));
            if (end.duplicates != duplicates) throw new AssertionError("Duplicate plot BE in one pass");
            if (VisualizationManagerImpl.get(client.level) == null) {
                if (end.main <= main) throw new AssertionError("Missing main plot BE pass");
            } else {
                // Seven chests and both motor/shaft/propeller stacks are fully instanced.
                var stats = VisualizationManagerImpl.sceneStats(client.level, client.level.getBlockEntity(ship.plot.offset(10, 4, 3)));
                if (end.main != main || !stats.active() || !stats.skip() || stats.members() != 13) {
                    throw new AssertionError("Unexpected flight ownership: " + stats);
                }
            }
            // The flight has no emissive BEs; the controlled frame below adds one.
            if (Boolean.getBoolean("teto.beShadows") != (end.shadow > shadow)) {
                throw new AssertionError("Iris plot BE submissions do not match shadowBlockEntities");
            }
        }
    }

    private static void checkTerrainAliases() {
        try {
            var iris = Class.forName("net.irisshaders.iris.Iris");
            if (!(boolean) iris.getMethod("isPackInUseQuick").invoke(null)) throw new AssertionError("Inactive shader pack");
            var manager = iris.getMethod("getPipelineManager").invoke(null);
            var pack = manager.getClass().getMethod("getPipelineNullable").invoke(manager);
            var mappings = Class.forName("net.irisshaders.iris.pipeline.IrisPipelines");
            var version = FabricLoader.getInstance().getModContainer("iris").orElseThrow()
                    .getMetadata().getVersion().getFriendlyString();
            var pipeline = Class.forName("net.irisshaders.iris.pipeline.IrisRenderingPipeline");
            var type = com.mojang.renderpearl.api.pipeline.RenderPipeline.class;
            var lookups = new ArrayList<java.lang.reflect.Method>();
            lookups.add(mappings.getDeclaredMethod("getPipeline", pipeline, type));
            if (!version.startsWith("1.11.")) {
                var phase = Class.forName("net.irisshaders.iris.targets.WorldRenderTargets$Phase");
                lookups.add(mappings.getDeclaredMethod("getPipeline", pipeline, type, phase));
            }
            for (var lookup : lookups) {
                if (!lookup.getReturnType().getName().equals("net.irisshaders.iris.pipeline.programs.ShaderKey")) {
                    throw new AssertionError("Unexpected Iris descriptor: " + lookup);
                }
                var args = new Object[lookup.getParameterCount()];
                args[0] = pack;
                var phases = args.length == 2 ? new Object[]{null} : lookup.getParameterTypes()[2].getEnumConstants();
                if (phases.length == 0) throw new AssertionError("No Iris phases");
                for (var phase : phases) {
                    if (phase != null) args[2] = phase;
                    for (String layer : List.of("SOLID", "CUTOUT", "TRANSLUCENT")) {
                        var field = dev.ryanhcode.sable.sublevel.render.PlotPipeline.class.getDeclaredField(layer);
                        field.setAccessible(true);
                        var plot = (dev.ryanhcode.sable.sublevel.render.PlotPipeline) field.get(null);
                        args[1] = plot.terrain();
                        var terrain = lookup.invoke(null, args);
                        args[1] = plot;
                        if (terrain == null || terrain != lookup.invoke(null, args)) {
                            throw new AssertionError("Wrong Iris terrain program: " + phase + " " + layer);
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void flight(ClientGameTestContext context, TestServerContext server, Ship ship) {
        // Replay the same flight path independently of propulsion, drag and client FPS.
        server.runOnServer(mc -> PhysicsStaffServerHandler.get(mc.overworld()).toggleLock(ship.id));
        var frames = new Frames();
        recording = frames;
        try {
            for (int tick = 0; tick <= 240; tick++) {
                double phase = tick * Math.PI / 60;
                server.runOnServer(mc -> flyTo(mc.overworld(), ship, phase));
                context.waitTick();
            }
        } finally {
            recording = null;
        }
        // Hold the ship at a turn for the border-edit screenshots, outside the measured interval.
        server.runOnServer(mc -> {
            var level = mc.overworld();
            flyTo(level, ship, Math.PI / 2);
            PhysicsStaffServerHandler.get(level).toggleLock(ship.id);
        });
        frames.report();
        context.waitFor(client -> SubLevelContainer.getContainer(client.level).getSubLevel(ship.id) instanceof ClientSubLevel body
                && Math.abs(body.logicalPose().orientation().y()) > 0.15 && body.logicalPose().position().x() > ship.origin.x() + 1.5);
        context.waitTicks(20);
    }

    private static void flyTo(ServerLevel level, Ship ship, double phase) {
        var body = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(ship.id);
        var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
        var pose = body.logicalPose();
        pose.position().set(ship.origin).add(2 * Math.sin(phase), 1 - Math.cos(phase), 0);
        pose.orientation().rotationY(0.35 * Math.sin(phase));
        pipeline.resetVelocity(body);
        pipeline.teleport(body, pose.position(), pose.orientation());
        body.updateBoundingBox();
    }

    private static void redraw(ClientGameTestContext context, TestServerContext server, Ship ship) {
        var pos = ship.plot.offset(-4, 3, 5);
        var panel = AllBlocks.COPYCAT_PANEL.defaultBlockState();
        server.runOnServer(mc -> mc.overworld().setBlockAndUpdate(pos, panel));
        context.waitFor(client -> client.level.getBlockEntity(pos) instanceof CopycatBlockEntity);
        context.waitTicks(10);
        context.runOnClient(client -> {
            var plot = SubLevelContainer.getContainer(client.level).getSubLevel(ship.id).getPlot();
            var node = SectionPos.asLong(pos);
            int revision = plot.sable$getRenderRevision(node);
            client.levelExtractor.setBlockDirty(pos, panel, panel);
            if (revision == plot.sable$getRenderRevision(node)) throw new AssertionError("Same-state redraw missed");
            revision = plot.sable$getRenderRevision(node);
            client.level.setSectionDirtyWithNeighbors(SectionPos.x(node), SectionPos.y(node), SectionPos.z(node));
            if (revision == plot.sable$getRenderRevision(node)) throw new AssertionError("Light-only redraw missed");
            ((CopycatBlockEntity) client.level.getBlockEntity(pos)).setMaterial(Blocks.WOOL.red().defaultBlockState());
        });
        context.waitFor(client -> settled(client, ship, pos));
        var red = read(screenshot(context, "copycat-red"));
        // Client-only material change: no replacement snapshot can mask a missed dirty hook.
        context.runOnClient(client -> {
            ((CopycatBlockEntity) client.level.getBlockEntity(pos)).setMaterial(Blocks.WOOL.lime().defaultBlockState());
            if (client.level.getBlockState(pos) != panel) throw new AssertionError("Copycat wrapper changed");
        });
        context.waitFor(client -> settled(client, ship, pos));
        var lime = read(screenshot(context, "copycat-lime"));
        int changed = 0;
        for (int y = red.getHeight() / 3; y < red.getHeight() * 3 / 4; y++) {
            for (int x = red.getWidth() / 4; x < red.getWidth() * 3 / 4; x++) {
                int a = red.getRGB(x, y), b = lime.getRGB(x, y);
                if (red(a) > green(a) + 35 && green(b) > red(b) + 20) changed++;
            }
        }
        System.out.println("TETO_GPU copycatPixels=" + changed);
        if (changed < 40) throw new AssertionError("Copycat material not redrawn");
        server.runOnServer(mc -> mc.overworld().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        context.waitFor(client -> client.level.isEmptyBlock(pos));
        context.waitTicks(5);
    }

    private static void denseUpdates(ClientGameTestContext context, Ship ship) {
        var node = SectionPos.asLong(ship.plot);
        var start = SectionPos.of(node).origin().above(8);
        var marker = start.offset(7, 4, 7);
        var end = start.offset(15, 3, 15);
        context.waitFor(client -> settled(client, ship));
        int base = context.computeOnClient(client -> data(client, ship).publication(node).solidQuads());
        class Churn implements Runnable {
            int ticks, frames, publications;
            long serial, revision;
            long started;

            void tick() {
                var lamp = (++ticks & 1) == 0 ? Blocks.GLOWSTONE : Blocks.AIR;
                Minecraft.getInstance().level.setBlockAndUpdate(marker, lamp.defaultBlockState());
            }

            @Override public void run() {
                var client = Minecraft.getInstance();
                // Even on an uncapped test client no two advances share a revision.
                client.level.setSectionDirtyWithNeighbors(SectionPos.x(node), SectionPos.y(node), SectionPos.z(node));
                frames++;
                var mesh = data(client, ship).publication(node);
                if (mesh == null) {
                    if (serial != 0) throw new AssertionError("Lost warm dense plot mesh");
                    return;
                }
                if (mesh.serial() == serial) return;
                if (serial != 0 && (mesh.serial() < serial || mesh.revision() <= revision)) {
                    throw new AssertionError("Non-monotonic dense publication: " + mesh);
                }
                // The isolated slab contributes 768 faces. The marker covers one
                // and contributes five: a torn neighbor sample cannot pass.
                int faces = mesh.solidQuads() - base;
                if (faces != 768 && faces != 772) throw new AssertionError("Torn dense cut: " + faces);
                serial = mesh.serial();
                revision = mesh.revision();
                if (++publications == 1) System.out.println("TETO_GPU denseColdFrames=" + frames
                        + " coldMs=" + (System.nanoTime() - started) / 1e6);
            }
        }
        var churn = new Churn();
        context.runOnClient(client -> {
            client.options.framerateLimit().set(60);
            for (var pos : BlockPos.betweenClosed(start, end)) {
                if (!client.level.isEmptyBlock(pos)) throw new AssertionError("Occupied slab site " + pos);
                client.level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
            }
            var data = data(client, ship);
            data.rebuild();
            if (data.publication(node) != null) throw new AssertionError("Expected cold start");
            churn.started = System.nanoTime();
            tickEdit = churn::tick;
            probe = churn;
        });
        try {
            context.waitTicks(60);
        } finally {
            context.runOnClient(client -> {
                tickEdit = null;
                probe = null;
                client.options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
            });
        }
        context.runOnClient(client -> {
            System.out.println("TETO_GPU denseTicks=" + churn.ticks + " frames=" + churn.frames
                    + " publications=" + churn.publications);
            if (churn.ticks < 50 || churn.publications < 3) throw new AssertionError("Starved cold/warm builds");
            client.level.setBlockAndUpdate(marker, Blocks.GOLD_BLOCK.defaultBlockState());
            client.level.setBlockAndUpdate(marker.east(), Blocks.GOLD_BLOCK.defaultBlockState());
        });
        context.waitFor(client -> settled(client, ship));
        context.runOnClient(client -> {
            var mesh = data(client, ship).publication(node);
            if (mesh.serial() <= churn.serial || mesh.revision() <= churn.revision || mesh.solidQuads() != base + 774) {
                throw new AssertionError("Final dense edit missing: " + mesh);
            }
            for (var pos : BlockPos.betweenClosed(start, end.above())) {
                client.level.setBlockAndUpdate(pos.immutable(), Blocks.AIR.defaultBlockState());
            }
        });
        context.waitFor(client -> settled(client, ship));
        // Four exposed, biome-tinted surfaces. A read of the tint cache must not
        // force the entire slab back through tessellation on the sealing frame.
        var grass = BlockPos.betweenClosedStream(start, end.above(3))
                .filter(p -> (p.getY() & 1) == 0).map(BlockPos::immutable).toList();
        if (grass.size() != 1024) throw new AssertionError("Expected 1024 grass blocks");
        context.runOnClient(client -> grass.forEach(p -> client.level.setBlockAndUpdate(p, Blocks.GRASS_BLOCK.defaultBlockState())));
        context.waitFor(client -> settled(client, ship));
        context.runOnClient(client -> data(client, ship).rebuild());
        context.waitFor(client -> settled(client, ship));
        context.runOnClient(client -> {
            var mesh = data(client, ship).publication(node);
            System.out.println("TETO_GPU tinted=1024 replayedCells=" + mesh.replayedCells());
            if (mesh.replayedCells() > 256) throw new AssertionError("Unbounded tinted replay: " + mesh);
            grass.forEach(p -> client.level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
        });
        context.waitFor(client -> settled(client, ship));
    }

    private static void coldCancellation(ClientGameTestContext context, Ship ship, boolean anchor) {
        context.waitFor(client -> settled(client, ship));
        context.runOnClient(client -> {
            var body = (ClientSubLevel) SubLevelContainer.getContainer(client.level).getSubLevel(ship.id);
            var section = SectionPos.of(ship.plot);
            // A fresh cache after admission: no jobs, buffers or other demand to mask cancellation.
            var cold = new VanillaChunkedSubLevelRenderData(body);
            try {
                if (!settled()) throw new AssertionError("Expected idle compiler before cold request");
                if (anchor) {
                    if (cold.isSectionCompiled(section.x(), section.y(), section.z())) throw new AssertionError("Warm anchor");
                } else {
                    var plot = body.getPlot();
                    var holder = plot.getChunkHolder(plot.toLocal(new net.minecraft.world.level.ChunkPos(section.x(), section.z())));
                    var chunk = holder.getChunk();
                    cold.observe(section.asLong(), holder, chunk.getSections()[chunk.getSectionIndexFromSectionY(section.y())],
                            PlotSectionMesh.Layout.current(), Vec3.ZERO, false, 0);
                }
                if (VanillaChunkedSubLevelRenderData.pending() != 1) throw new AssertionError("Expected one cold request");
                cold.rebuild();
                if (settled()) throw new AssertionError("Forgot cancelled cold request, anchor=" + anchor);
            } finally {
                cold.close();
            }
        });
        context.waitFor(client -> settled(client, ship));
    }

    // Invalidate faster than capture can finish, then retire the data during a build.
    // END_MAIN observes individual render frames even when many fit in one game tick.
    private static long interruptRebuild(ClientGameTestContext context, Ship ship) {
        context.waitFor(client -> settled(client, ship));
        var before = context.computeOnClient(client -> VanillaChunkedSubLevelRenderData.discardedCount());
        context.runOnClient(client -> {
            var body = (ClientSubLevel) SubLevelContainer.getContainer(client.level).getSubLevel(ship.id);
            var old = body.getRenderData();
            var section = SectionPos.of(ship.plot);
            probe = new Runnable() {
                int frames;
                @Override public void run() {
                    if (!old.isSectionCompiled(section.x(), section.y(), section.z())) {
                        throw new AssertionError("Lost compatible plot mesh during invalidation");
                    }
                    if (++frames > 8 && PlotMeshCompiler.backlog() > 0) {
                        body.closeRenderData();
                        if (old.isSectionCompiled(section.x(), section.y(), section.z())) {
                            throw new AssertionError("Closed data still drawable");
                        }
                        if (settled() || VanillaChunkedSubLevelRenderData.pending() == 0) {
                            throw new AssertionError("Cancelled frame reported settled before replacement");
                        }
                        probe = null;
                        return;
                    }
                    if (frames > 30) throw new AssertionError("No plot rebuild admitted");
                    old.setDirty(section.x(), section.y(), section.z(), true);
                }
            };
        });
        context.waitFor(client -> probe == null && settled(client, ship) && PlotSectionMesh.liveBufferCount() > 0);
        var cancelled = context.computeOnClient(client -> VanillaChunkedSubLevelRenderData.discardedCount()) - before;
        if (cancelled < 1) throw new AssertionError("Closed build escaped cancellation");
        System.out.println("TETO_GPU interrupted=" + cancelled);
        return cancelled;
    }

    private static void reload(ClientGameTestContext context, Ship ship) {
        context.waitFor(client -> settled(client, ship));
        int expected = context.computeOnClient(client -> PlotSectionMesh.liveBufferCount());
        var node = SectionPos.asLong(ship.plot);
        var builds = context.computeOnClient(client -> data(client, ship).publication(node).serial());
        context.runOnClient(client -> {
            client.levelExtractor.allChanged();
            if (PlotSectionMesh.deferredBytes() == 0 || PlotSectionMesh.liveBufferCount() != expected) {
                throw new AssertionError("F3+A failed to defer retirement until fence completion");
            }
            // Quit with plots in flight: no frame boundary between teardown and the final wait.
            PlotSectionMesh.drain();
            if (PlotSectionMesh.deferredBytes() != 0) throw new AssertionError("Shutdown retained plot buffers");
        });
        context.waitFor(client -> settled(client, ship) && data(client, ship).publication(node).serial() > builds
                && PlotSectionMesh.liveBufferCount() == expected);
        System.out.println("TETO_GPU reloadBuffers=" + expected + " -> fenced -> " + expected);
        if (!FabricLoader.getInstance().isModLoaded("iris")) return;
        try {
            var iris = Class.forName("net.irisshaders.iris.Iris");
            var active = iris.getMethod("isPackInUseQuick");
            var toggle = iris.getMethod("toggleShaders", Minecraft.class, boolean.class);
            if (!(boolean) active.invoke(null)) throw new AssertionError("Lost active pack before reload");
            for (boolean enabled : new boolean[]{false, true}) {
                long previous = context.computeOnClient(client -> data(client, ship).publication(node).serial());
                context.runOnClient(client -> {
                    try {
                        toggle.invoke(null, client, enabled);
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                });
                context.waitFor(client -> settled(client, ship) && data(client, ship).publication(node).serial() > previous
                        && PlotSectionMesh.liveBufferCount() > 0);
                if ((boolean) active.invoke(null) != enabled || (enabled && context.computeOnClient(client -> PlotSectionMesh.liveBufferCount()) != expected)) {
                    throw new AssertionError("Shader transition failed: enabled=" + enabled);
                }
                if (enabled) context.runOnClient(client -> checkTerrainAliases());
                checkReloadedPool(read(screenshot(context, enabled ? "pack-on" : "pack-off")));
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void checkReloadedPool(BufferedImage image) {
        // A stale vertex stride can draw garbage even with the correct number of buffers.
        int h = image.getHeight(), center = image.getWidth() / 2, water = 0;
        for (int y = h * 43 / 100; y < h * 48 / 100; y++) {
            for (int x = center + h / 8; x < center + h / 4; x++) {
                int pixel = image.getRGB(x, y);
                if (blue(pixel) > red(pixel) + 10 && blue(pixel) > green(pixel) - 12 && blue(pixel) > 80) water++;
            }
        }
        System.out.println("TETO_GPU reloadedWaterPixels=" + water);
        if (water < h * h / 500) throw new AssertionError("Corrupt pool after shader switch");
    }

    private static void fog(ClientGameTestContext context, TestServerContext server) {
        // Move into the render-distance fog band without moving the plot or changing its geometry.
        context.runOnClient(client -> client.options.renderDistance().set(3));
        context.waitTicks(10);
        screenshot(context, "fog-near");
        var far = VIEW.offset(0, 0, 26);
        server.runOnServer(mc -> {
            mc.overworld().setBlockAndUpdate(far.below(), Blocks.STONE.defaultBlockState());
            mc.getPlayerList().getPlayers().getFirst().teleportTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
        });
        context.waitFor(client -> client.player.blockPosition().equals(far));
        context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SITE.above(3))));
        context.waitTicks(10);
        checkBuffers(context, true);
        screenshot(context, "fog-far");
        server.runOnServer(mc -> mc.getPlayerList().getPlayers().getFirst().teleportTo(VIEW.getX() + 0.5, VIEW.getY(), VIEW.getZ() + 0.5));
        context.waitFor(client -> client.player.blockPosition().equals(VIEW));
        context.runOnClient(client -> {
            client.options.renderDistance().set(8);
            client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SITE.above(3)));
        });
        context.waitTicks(10);
    }

    private static void edit(ClientGameTestContext context, TestServerContext server, Ship ship) {
        // Use neutral daylight for color assertions, not the benchmark's orange sunrise.
        server.runOnServer(mc -> {
            var level = mc.overworld();
            level.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 6000L);
        });
        context.waitFor(client -> client.level.getOverworldClockTime() >= 6000L);
        context.waitTicks(20);
        // Plot center X is 8. Removing the x=15 deck exposes the x=0 section's west face.
        var edge = ship.plot.offset(7, 2, 5);
        if ((edge.getX() & 15) != 15) throw new AssertionError("Expected section border at " + edge);
        context.waitFor(client -> settled(client, ship, edge, edge.east()));
        var neighbor = SectionPos.asLong(edge.east());
        int closed = context.computeOnClient(client -> data(client, ship).publication(neighbor).solidQuads());
        var before = read(screenshot(context, "before"));
        server.runOnServer(mc -> mc.overworld().setBlockAndUpdate(edge, Blocks.AIR.defaultBlockState()));
        context.waitFor(client -> client.level.isEmptyBlock(edge));
        context.waitFor(client -> settled(client, ship, edge, edge.east()));
        if (context.computeOnClient(client -> data(client, ship).publication(neighbor).solidQuads()) != closed + 1) {
            throw new AssertionError("Expected one exposed face in the neighboring section");
        }
        var open = read(screenshot(context, "open"));
        server.runOnServer(mc -> mc.overworld().setBlockAndUpdate(edge, Blocks.GOLD_BLOCK.defaultBlockState()));
        context.waitFor(client -> client.level.getBlockState(edge).is(Blocks.GOLD_BLOCK));
        context.waitFor(client -> settled(client, ship, edge, edge.east()));
        if (context.computeOnClient(client -> data(client, ship).publication(neighbor).solidQuads()) != closed) {
            throw new AssertionError("Neighbor face still present behind gold");
        }
        var gold = read(screenshot(context, "gold"));
        server.runOnServer(mc -> mc.overworld().setBlockAndUpdate(edge, Blocks.OAK_PLANKS.defaultBlockState()));
        context.waitFor(client -> client.level.getBlockState(edge).is(Blocks.OAK_PLANKS));

        // Drain only the interior, leaving the glass, deck and camera unchanged.
        List<BlockPos> pool = new ArrayList<>();
        for (var pos : BlockPos.betweenClosed(ship.plot.offset(2, 3, -3), ship.plot.offset(8, 3, 1))) {
            pool.add(pos.immutable());
        }
        server.runOnServer(mc -> pool.forEach(pos -> mc.overworld().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState())));
        context.waitFor(client -> pool.stream().allMatch(client.level::isEmptyBlock));
        context.waitFor(client -> settled(client, ship, pool.getFirst(), pool.getLast()));
        var drained = read(screenshot(context, "drained"));
        server.runOnServer(mc -> pool.forEach(pos -> mc.overworld().setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState())));
        context.waitFor(client -> pool.stream().allMatch(pos -> client.level.getBlockState(pos).is(Blocks.WATER)));
        checkPixels(before, open, gold, drained);
    }

    private static Path screenshot(ClientGameTestContext context, String name) {
        context.waitTicks(2);
        context.waitFor(client -> settled());
        var path = context.takeScreenshot("gpu-airship-" + name);
        System.out.println("TETO_GPU screenshot=" + path);
        return path;
    }

    private static BufferedImage read(Path path) {
        try {
            return ImageIO.read(path.toFile());
        } catch (IOException e) {
            throw new AssertionError("Could not read " + path, e);
        }
    }

    private static void checkPixels(BufferedImage before, BufferedImage open, BufferedImage gold, BufferedImage drained) {
        int h = before.getHeight(), center = before.getWidth() / 2;
        int deck = 0, water = 0;
        // Both edits are right of the crosshair. Projection scales with framebuffer height.
        for (int y = 3 * h / 8; y < 5 * h / 8; y++) {
            for (int x = center; x < Math.min(before.getWidth(), center + h / 2); x++) {
                int original = before.getRGB(x, y);
                int hole = open.getRGB(x, y);
                int replacement = gold.getRGB(x, y);
                int dry = drained.getRGB(x, y);
                // The same oak pixels must darken when removed and turn yellow when replaced.
                if (red(original) > blue(original) + 30 && red(original) > red(hole) + 30
                        && red(replacement) > 150 && green(replacement) > 100
                        && green(replacement) > blue(replacement) + 65 && green(replacement) > green(hole) + 40
                        && green(replacement) - blue(replacement) > green(original) - blue(original) + 20) {
                    deck++;
                }
                // Complementary renders shallow water cyan. Require a blue shift relative to the
                // dry deck at the same pixels, not just a blue sky or tinted glass.
                if (blue(original) > red(original) + 10 && blue(original) > green(original) - 12
                        && blue(original) > blue(dry) + 20
                        && red(dry) > blue(dry) + 30 && red(dry) > green(dry) && green(dry) > blue(dry)) {
                    water++;
                }
            }
        }
        System.out.println("TETO_GPU deckPixels=" + deck + " waterPixels=" + water);
        if (deck < h * h * 0.0006) throw new AssertionError("Missing oak → hole → gold transition: " + deck);
        if (water < h * h * 0.003) throw new AssertionError("Missing blue pool → oak transition: " + water);
    }

    private static int red(int rgb) { return rgb >> 16 & 255; }
    private static int green(int rgb) { return rgb >> 8 & 255; }
    private static int blue(int rgb) { return rgb & 255; }

    private static final class Frames {
        private final long[] nanos = new long[100000];
        private int count;
        private long previous;

        void sample() {
            long now = System.nanoTime();
            if (previous != 0) nanos[count++] = now - previous;
            previous = now;
        }

        void report() {
            if (count < 100) throw new AssertionError("Too few world frames: " + count);
            try {
                Files.write(Path.of("gpu-airship-frame-ns.txt"), Arrays.stream(nanos, 0, count).mapToObj(Long::toString).toList());
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            Arrays.sort(nanos, 0, count);
            double median = (nanos[(count - 1) / 2] + nanos[count / 2]) / 2e6;
            double p95 = nanos[(int) Math.ceil(count * 0.95) - 1] / 1e6;
            double p99 = nanos[(int) Math.ceil(count * 0.99) - 1] / 1e6;
            double worst = Arrays.stream(nanos, count - (int) Math.ceil(count * 0.01), count).average().orElseThrow() / 1e6;
            System.out.printf(Locale.ROOT, "TETO_GPU frames=%d medianMs=%.3f p95Ms=%.3f p99Ms=%.3f medianFps=%.2f p95Fps=%.2f onePercentLowFps=%.2f%n",
                    count, median, p95, p99, 1000 / median, 1e9 / nanos[count - (int) Math.ceil(count * 0.95)], 1000 / worst);
        }
    }
}
