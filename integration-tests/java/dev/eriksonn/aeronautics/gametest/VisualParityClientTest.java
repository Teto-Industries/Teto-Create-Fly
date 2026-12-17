package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl;
import com.zurrtum.create.client.flywheel.lib.util.ShadersModHelper;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.kinetics.belt.BeltSlope;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.eriksonn.aeronautics.index.AeroSpriteShift;
import dev.ryanhcode.sable.SableClientConfig;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.end_sea.EndSeaPhysicsData;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Options;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.ImageIO;

/** Enable with -Dteto.gpu=true; add -Dteto.visualCycles=100 for repeated environment teardown. */
public final class VisualParityClientTest implements FabricClientGameTest {
    private static final BlockPos SITE = new BlockPos(8, 96, 8);
    private static final BlockPos VIEW = SITE.offset(5, 12, 16);
    private static final BlockPos MIN = SITE.offset(-12, 0, -5);
    private static final BlockPos MAX = SITE.offset(12, 6, 5);
    private static volatile Frames recording;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Boolean.getBoolean("teto.gpu")) return;
        context.runOnClient(client -> {
            client.options.renderDistance().set(8);
            client.options.enableVsync().set(false);
            client.options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
            client.getWindow().setWindowed(1280, 720);
            // Only time completed main passes, not extractions or Iris shadow passes.
            LevelRenderEvents.END_MAIN.register(ignored -> {
                MixedPlotTest.endFrame();
                Frames frames = recording;
                if (frames != null) frames.sample();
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
                System.out.println("VISUAL blocks=" + blocks.size() + " framebuffer=" + client.getWindow().getWidth()
                        + "x" + client.getWindow().getHeight() + " distance=" + client.options.getEffectiveRenderDistance()
                        + " limit=" + client.options.framerateLimit().get() + " vsync=" + client.options.enableVsync().get());
            });
            var ship = assemble(context, server, blocks);
            context.waitTicks(120);
            checkScenes(context, 1, 180);
            screenshot(context, "shafts");
            flight(context, server, ship);
            tilt(context, server, ship);
            disassemble(context, server, ship);
            checkScenes(context, 0, 0);
            for (int i = 0; i < Integer.getInteger("teto.visualCycles", 0); i++) {
                var cycle = assemble(context, server, blocks);
                checkScenes(context, 1, 180);
                disassemble(context, server, cycle);
                checkScenes(context, 0, 0);
            }
            levitite(context, server);
            movingBelt(context, server);
            MixedPlotTest.run(context, server);
            balloon(context, server);
            endSea(context, server);
            System.out.println("VISUAL_OK");
        } finally {
            context.restoreDefaultGameOptions();
        }
    }

    private static BufferedImage screenshot(ClientGameTestContext context, String name) {
        context.waitTicks(4);
        try {
            return ImageIO.read(context.takeScreenshot("visual-" + name).toFile());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    static void checkScenes(ClientGameTestContext context, int bodies, int members) {
        context.runOnClient(client -> {
            var manager = VisualizationManagerImpl.get(client.level);
            if (ShadersModHelper.isShaderPackInUse()) {
                if (manager != null) throw new AssertionError("Flywheel enabled under Iris shaders");
                return;
            }
            if (manager == null) throw new AssertionError("Expected Flywheel without shaders");
            var stats = VisualizationManagerImpl.sceneStats(client.level, null);
            if (stats.embeddings() != bodies || stats.members() != members
                    || (bodies == 0 ? stats.lightSections() != 0 : stats.lightSections() < bodies)) {
                throw new AssertionError("Expected " + bodies + " scenes and " + members + " visuals: " + stats);
            }
            // Check Flywheel's tracked environments too: an empty plot map alone
            // wouldn't catch a missing VisualEmbedding.delete().
            var engine = manager.getEngineImpl();
            int live = engine.environmentStorage().size();
            int instances = engine.drawManager().instancers().values().stream()
                    .filter(i -> i.environment instanceof com.zurrtum.create.client.flywheel.api.visualization.VisualEmbedding)
                    .mapToInt(i -> i.instanceCount()).sum();
            System.out.println("VISUAL " + stats + " environments=" + live + " instances=" + instances);
            if (live != bodies || (bodies == 0 ? instances != 0 : instances < members)) {
                throw new AssertionError("Unexpected live embeddings or instances: " + live + "/" + instances);
            }
        });
    }

    private static void tilt(ClientGameTestContext context, TestServerContext server, Ship ship) {
        server.runOnServer(mc -> {
            var level = mc.overworld();
            var body = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(ship.id);
            var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
            var pose = body.logicalPose();
            PhysicsStaffServerHandler.get(level).toggleLock(ship.id);
            pose.orientation().rotationZ(Math.PI);
            pipeline.resetVelocity(body);
            pipeline.teleport(body, pose.position(), pose.orientation());
            body.updateBoundingBox();
            PhysicsStaffServerHandler.get(level).toggleLock(ship.id);
        });
        context.waitFor(c -> Math.abs(SubLevelContainer.getContainer(c.level).getSubLevel(ship.id)
                .logicalPose().orientation().z()) > 0.99);
        context.waitTicks(15);
        var rolled = screenshot(context, "rolled");
        int center = rolled.getRGB(rolled.getWidth() / 2 - 40, rolled.getHeight() / 2);
        System.out.printf("VISUAL rolled=%08x%n", center);
        if ((center >> 16 & 255) <= (center & 255)) throw new AssertionError("Missing inverted spruce deck");
        // Iris applies pack lighting instead of the vanilla plot shader.
        if (context.computeOnClient(c -> VisualizationManagerImpl.get(c.level) == null)) return;
        context.runOnClient(c -> SableClientConfig.SUB_LEVEL_DYNAMIC_SHADING.set(false));
        try {
            var baked = screenshot(context, "rolled-baked");
            int brighter = 0;
            int h = rolled.getHeight();
            for (int x = rolled.getWidth() / 3; x < rolled.getWidth() * 2 / 3; x++) {
                for (int y = h * 42 / 100; y < h * 52 / 100; y++) {
                    int now = rolled.getRGB(x, y) >> 16 & 255;
                    int old = baked.getRGB(x, y) >> 16 & 255;
                    if (now > old + 15) brighter++;
                }
            }
            System.out.println("VISUAL relit=" + brighter);
            if (brighter < h * h / 100) throw new AssertionError("Bottom face stayed dark after roll");
        } finally {
            context.runOnClient(c -> SableClientConfig.SUB_LEVEL_DYNAMIC_SHADING.set(true));
        }
    }

    private static void levitite(ClientGameTestContext context, TestServerContext server) {
        BlockPos target = SITE.above(24);
        server.runOnServer(mc -> {
            var level = mc.overworld();
            level.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 6000L);
            var player = mc.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(target.getX() + 0.5, target.getY() - 1.12, target.getZ() + 7.5);
            for (int x : new int[]{-2, 2}) {
                level.setBlockAndUpdate(target.offset(x, 0, 0), (x < 0 ? AeroBlocks.LEVITITE : AeroBlocks.PEARLESCENT_LEVITITE).getDefaultState());
            }
        });
        context.waitFor(c -> c.player.getAbilities().flying && c.level.getBlockState(target.east(2)).is(AeroBlocks.PEARLESCENT_LEVITITE.get()));
        context.runOnClient(c -> {
            c.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target));
            for (var shift : List.of(AeroSpriteShift.LEVITITE, AeroSpriteShift.PEARLESCENT_LEVITITE)) {
                if (shift.getType().getTextureIndex(255) != 54 || shift.getOriginal() == shift.getTarget(54)) {
                    throw new AssertionError("Missing 8x8 Levitite interior");
                }
            }
        });
        context.waitTicks(20);
        var single = screenshot(context, "isolated");
        server.runOnServer(mc -> {
            for (int x = -3; x <= 3; x++) {
                if (x == 0) continue;
                for (int y = -1; y <= 1; y++) {
                    mc.overworld().setBlockAndUpdate(target.offset(x, y, 0),
                            (x < 0 ? AeroBlocks.LEVITITE : AeroBlocks.PEARLESCENT_LEVITITE).getDefaultState());
                }
            }
        });
        context.waitTicks(20);
        var panels = screenshot(context, "panels");
        for (int sign : new int[]{-1, 1}) {
            int changed = 0;
            int h = panels.getHeight();
            for (int x = h * 17 / 100; x < h * 26 / 100; x++) {
                for (int y = h * 46 / 100; y < h * 54 / 100; y++) {
                    int px = panels.getWidth() / 2 + sign * x;
                    if (Math.abs((single.getRGB(px, y) & 255) - (panels.getRGB(px, y) & 255)) > 8) changed++;
                }
            }
            System.out.println("VISUAL panel=" + sign + " changed=" + changed);
            if (changed < 30) throw new AssertionError("Unchanged Levitite center " + sign);
        }
    }

    private static void movingBelt(ClientGameTestContext context, TestServerContext server) {
        var center = SITE.above(24).north(16);
        var eyeBase = Vec3.atBottomCenterOf(center.above(5));
        var ship = server.computeOnServer(mc -> {
            var level = mc.overworld();
            mc.getPlayerList().getPlayers().getFirst().teleportTo(eyeBase.x, eyeBase.y, eyeBase.z);
            var start = center.west(2);
            var motor = start.north();
            var belt = AllBlocks.BELT.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)
                    .setValue(BeltBlock.SLOPE, BeltSlope.HORIZONTAL);
            var blocks = new ArrayList<BlockPos>();
            for (int i = 0; i < 5; i++) {
                var pos = start.east(i);
                level.setBlockAndUpdate(pos.below(), Blocks.CONCRETE.cyan().defaultBlockState());
                level.setBlockAndUpdate(pos, belt.setValue(BeltBlock.PART,
                        i == 0 ? BeltPart.START : i == 4 ? BeltPart.END : BeltPart.MIDDLE));
                blocks.add(pos.below());
                blocks.add(pos);
            }
            BeltBlock.initBelt(level, start);
            ((BeltBlockEntity) level.getBlockEntity(start)).applyColor(DyeColor.RED);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(16);
            blocks.add(motor);
            var body = SubLevelAssemblyHelper.assembleBlocks(level, center, blocks, new BoundingBox3i(motor.below(), center.east(2)));
            PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
            return new Ship(body.getUniqueId(), body.getPlot().getCenterBlock(), new Vector3d(body.logicalPose().position()));
        });
        context.waitFor(c -> {
            if (c.player.position().distanceToSqr(eyeBase) > 0.01 || !c.level.isEmptyBlock(center)) return false;
            for (int i = 0; i < 5; i++) {
                if (!(c.level.getBlockEntity(ship.plot.west(2).east(i)) instanceof BeltBlockEntity belt)
                        || belt.index != i || belt.isController() != (i == 0) || Math.abs(belt.getSpeed()) != 16) return false;
            }
            return true;
        });
        context.runOnClient(c -> {
            c.options.fov().set(70);
            c.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(center).add(0, 0, -0.01));
        });
        context.waitTicks(20);
        var first = screenshot(context, "belt");
        var second = screenshot(context, "belt-moving");
        // Looking down from 5.8 blocks above the tread, one block spans ~12% of the image height.
        // Sample each segment separately: the controller alone must never satisfy the test.
        int unit = first.getHeight() * 12 / 100;
        for (int i = 0; i < 5; i++) {
            int x0 = first.getWidth() / 2 + (i - 2) * unit;
            int y0 = first.getHeight() / 2;
            int red = 0;
            int moving = 0;
            for (int x = x0 - unit / 4; x < x0 + unit / 4; x++) {
                for (int y = y0 - unit / 2; y < y0 + unit / 2; y++) {
                    int pixel = first.getRGB(x, y);
                    int r = pixel >> 16 & 255;
                    if (r > Math.max(pixel >> 8 & 255, pixel & 255) + 20) {
                        red++;
                        if (Math.abs(r - (second.getRGB(x, y) >> 16 & 255)) > 12) moving++;
                    }
                }
            }
            System.out.printf("VISUAL belt=%d red=%d moving=%d%n", i, red, moving);
            if (red < unit * unit / 50 || moving < unit * unit / 200) {
                throw new AssertionError("Missing or stationary belt segment " + i);
            }
        }
        server.runOnServer(mc -> {
            PhysicsStaffServerHandler.get(mc.overworld()).toggleLock(ship.id);
            SubLevelContainer.getContainer(mc.overworld()).getSubLevel(ship.id).markRemoved();
        });
        context.waitFor(c -> SubLevelContainer.getContainer(c.level).getSubLevel(ship.id) == null);
        context.waitTicks(4);
        checkScenes(context, 0, 0);
    }

    private static void balloon(ClientGameTestContext context, TestServerContext server) {
        var burner = SITE.above(36);
        server.runOnServer(mc -> {
            var level = mc.overworld();
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    for (int y = 2; y <= 8; y++) {
                        if (y == 8 || Math.abs(x) == 3 || Math.abs(z) == 3) {
                            level.setBlockAndUpdate(burner.offset(x, y, z), AeroBlocks.WHITE_ENVELOPE_BLOCK.getDefaultState());
                        }
                    }
                }
            }
            level.setBlockAndUpdate(burner, AeroBlocks.HOT_AIR_BURNER.getDefaultState());
            mc.getPlayerList().getPlayers().getFirst().teleportTo(burner.getX() + 0.5, burner.getY() + 1, burner.getZ() + 2.5);
        });
        context.waitFor(c -> c.level.getBlockEntity(burner) instanceof HotAirBurnerBlockEntity);
        context.runOnClient(c -> c.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(burner.above(6))));
        var cold = screenshot(context, "cold");
        server.runOnServer(mc -> mc.overworld().setBlockAndUpdate(burner.below(), Blocks.REDSTONE_BLOCK.defaultBlockState()));
        context.waitFor(c -> c.level.getBlockEntity(burner) instanceof HotAirBurnerBlockEntity heater
                && heater.getBalloon() != null && heater.getBalloon().isValid() && heater.getClientPredictedVolume() > 0);
        context.waitTicks(45);
        // Embers live for 18 ticks and can be behind the camera. Sample
        // successive particle lifetimes rather than a single random instant.
        int embers = 0;
        for (int i = 0; i < 4; i++) {
            var hot = screenshot(context, "heated-" + i);
            for (int y = 0; y < hot.getHeight() * 3 / 4; y++) {
                for (int x = hot.getWidth() / 4; x < hot.getWidth() * 3 / 4; x++) {
                    int p = hot.getRGB(x, y);
                    int red = p >> 16 & 255;
                    if (red > 180 && red > (p & 255) + 60 && red > (cold.getRGB(x, y) >> 16 & 255) + 25) embers++;
                }
            }
            context.waitTicks(14);
        }
        System.out.println("VISUAL embers=" + embers);
        if (embers == 0) throw new AssertionError("No hot-air embers inside the envelope");
        context.runOnClient(c -> c.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(burner.above())));
        screenshot(context, "burner");
        server.runOnServer(mc -> mc.overworld().setBlockAndUpdate(burner, Blocks.AIR.defaultBlockState()));
        context.waitFor(c -> c.level.isEmptyBlock(burner));
    }

    private static void endSea(ClientGameTestContext context, TestServerContext server) {
        server.runOnServer(mc -> mc.getPlayerList().getPlayers().getFirst()
                .teleportTo(mc.getLevel(Level.END), 350, -34, 350, Set.of(), 0, 55, false));
        context.waitFor(c -> c.level != null && c.level.dimension() == Level.END && c.player != null
                && c.player.getY() < -33 && c.gui.screen() == null);
        context.runOnClient(c -> {
            var sea = EndSeaPhysicsData.of(c.level);
            if (sea == null || sea.startY() != -40) throw new AssertionError("Missing End Sea data");
        });
        context.waitTicks(30);
        checkSea(screenshot(context, "end-sea"), false);
        boolean improved = context.computeOnClient(c -> c.options.improvedTransparency().get());
        context.runOnClient(c -> c.options.improvedTransparency().set(false));
        try {
            server.runOnServer(mc -> mc.getPlayerList().getPlayers().getFirst()
                    .teleportTo(mc.getLevel(Level.END), 350, -49, 350, Set.of(), 0, -55, false));
            context.waitFor(c -> c.player.getY() < -48 && c.player.getXRot() < -50);
            checkSea(screenshot(context, "end-sea-below"), true);
        } finally {
            context.runOnClient(c -> c.options.improvedTransparency().set(improved));
        }
    }

    private static void checkSea(BufferedImage sea, boolean below) {
        int seaPixels = 0;
        for (int x = sea.getWidth() / 4; x < sea.getWidth() * 3 / 4; x++) {
            for (int y = sea.getHeight() / 4; y < sea.getHeight() * 3 / 4; y++) {
                int p = sea.getRGB(x, y);
                // The dark blue mist is in front from below, not the cyan surface.
                int blue = p & 255;
                int red = p >> 16 & 255;
                if (below ? blue > 80 && blue > red + 50 : blue > 40 && (p >> 8 & 255) > red + 10) seaPixels++;
            }
        }
        System.out.println("VISUAL seaPixels=" + seaPixels);
        if (seaPixels < sea.getWidth() * sea.getHeight() / 20) throw new AssertionError("Invisible End Sea");
    }

    private static int spinning(Level level, BlockPos center) {
        int count = 0;
        for (int z = -4; z <= 5; z++) {
            for (int x = -8; x <= 8; x++) {
                if (level.getBlockEntity(center.offset(x, 3, z)) instanceof KineticBlockEntity shaft
                        && Math.abs(shaft.getSpeed()) == 128) count++;
            }
        }
        return count;
    }

    private static List<BlockPos> build(ServerLevel level) {
        List<BlockPos> blocks = new ArrayList<>();
        for (int z = -5; z <= 5; z++) {
            for (int x = -12; x <= 12; x++) {
                var base = SITE.offset(x, 0, z);
                level.setBlockAndUpdate(base, Blocks.SPRUCE_PLANKS.defaultBlockState());
                level.setBlockAndUpdate(base.above(), (z == 0 && Math.abs(x) < 12 ? Blocks.WATER : Blocks.GLASS).defaultBlockState());
                level.setBlockAndUpdate(base.above(2), (x % 5 == 0 ? Blocks.GLOWSTONE : Blocks.OAK_PLANKS).defaultBlockState());
            }
            if (z == -5) continue;
            var motor = SITE.offset(-9, 3, z);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.EAST));
            ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(128);
            for (int x = -8; x <= 8; x++) {
                level.setBlockAndUpdate(SITE.offset(x, 3, z), AllBlocks.SHAFT.defaultBlockState()
                        .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(MIN, MAX)) {
            if (!level.isEmptyBlock(pos)) blocks.add(pos.immutable());
        }
        return blocks;
    }

    record Ship(UUID id, BlockPos plot, Vector3d origin) {}

    private static Ship assemble(ClientGameTestContext context, TestServerContext server, List<BlockPos> blocks) {
        var ship = server.computeOnServer(mc -> {
            var level = mc.overworld();
            var body = SubLevelAssemblyHelper.assembleBlocks(level, SITE, blocks, new BoundingBox3i(MIN, MAX));
            PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
            return new Ship(body.getUniqueId(), body.getPlot().getCenterBlock(), new Vector3d(body.logicalPose().position()));
        });
        context.waitFor(client -> SubLevelContainer.getContainer(client.level).getSubLevel(ship.id) instanceof ClientSubLevel body
                && body.getRenderData() != null && client.level.isEmptyBlock(SITE)
                && client.level.getBlockState(ship.plot.offset(5, 1, 0)).is(Blocks.WATER)
                && spinning(client.level, ship.plot) == 170);
        context.waitTicks(5);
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
        context.waitTicks(4);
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
        frames.report();
        server.runOnServer(mc -> {
            flyTo(mc.overworld(), ship, 0);
            PhysicsStaffServerHandler.get(mc.overworld()).toggleLock(ship.id);
        });
    }

    static void flyTo(ServerLevel level, Ship ship, double phase) {
        var body = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(ship.id);
        var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
        var pose = body.logicalPose();
        pose.position().set(ship.origin).add(2 * Math.sin(phase), 1 - Math.cos(phase), 0);
        pose.orientation().rotationY(0.35 * Math.sin(phase));
        pipeline.resetVelocity(body);
        pipeline.teleport(body, pose.position(), pose.orientation());
        body.updateBoundingBox();
    }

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
            Arrays.sort(nanos, 0, count);
            double median = (nanos[(count - 1) / 2] + nanos[count / 2]) / 2e6;
            double p95 = nanos[(int) Math.ceil(count * 0.95) - 1] / 1e6;
            double p99 = nanos[(int) Math.ceil(count * 0.99) - 1] / 1e6;
            double worst = Arrays.stream(nanos, count - (int) Math.ceil(count * 0.01), count).average().orElseThrow() / 1e6;
            System.out.printf(Locale.ROOT, "VISUAL frames=%d medianMs=%.3f p95Ms=%.3f p99Ms=%.3f medianFps=%.2f p95Fps=%.2f onePercentLowFps=%.2f%n",
                    count, median, p95, p99, 1000 / median, 1e9 / nanos[count - (int) Math.ceil(count * 0.95)], 1000 / worst);
        }
    }
}
