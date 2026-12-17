package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.catnip.render.CachedBuffers;
import com.zurrtum.create.client.catnip.render.SuperByteBuffer;
import com.zurrtum.create.client.content.kinetics.belt.BeltRenderer.BeltRenderState;
import com.zurrtum.create.client.content.kinetics.deployer.DeployerRenderer.DeployerRenderState;
import com.zurrtum.create.client.content.kinetics.simpleRelays.BracketedKineticBlockEntityRenderer.BracketedKineticRenderState;
import com.zurrtum.create.client.flywheel.backend.engine.embed.EmbeddedEnvironment;
import com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl;
import dev.ryanhcode.sable.SableClientConfig;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.kinetics.belt.BeltSlope;
import com.zurrtum.create.content.kinetics.belt.transport.TransportedItemStack;
import com.zurrtum.create.content.kinetics.deployer.DeployerBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.gametest.VisualParityClientTest.Ship;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.eriksonn.aeronautics.index.AeroPartialModels;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.PlotBlockEntities;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import com.zurrtum.create.client.flywheel.lib.instance.ColoredLitInstance;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static dev.eriksonn.aeronautics.gametest.VisualParityClientTest.checkScenes;

/** Matching plot-local samples must remain independent as the ships move, relight and reuse slots. */
public final class MixedPlotTest implements PlotBlockEntities.Observer {
    private static final BlockPos HUB = new BlockPos(8, 144, 8);
    private static final BlockPos LEFT = HUB.west(9);
    private static final BlockPos RIGHT = HUB.east(9);
    private static final int BREAKER = -972;
    private static MixedPlotTest sampling;

    private record Machine(int x, int z, BlockState state, boolean skip) {
        BlockPos at(BlockPos center) { return center.offset(x, 0, z); }
    }

    private static Machine belt(int x, BeltPart part) {
        return new Machine(x, 2, AllBlocks.BELT.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)
                .setValue(BeltBlock.SLOPE, BeltSlope.HORIZONTAL).setValue(BeltBlock.PART, part), part != BeltPart.START);
    }

    private static final Machine SINGLE = new Machine(-2, 1, Blocks.CHEST.defaultBlockState(), true);
    private static final Machine WEST = new Machine(-4, 2, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT), true);
    private static final Machine EAST = new Machine(-3, 2, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT), true);
    private static final Machine CONTROLLER = belt(-1, BeltPart.START);
    private static final Machine CANNON = new Machine(3, 2, AeroBlocks.MOUNTED_POTATO_CANNON.getDefaultState()
            .setValue(BlockStateProperties.FACING, Direction.SOUTH), false);
    private static final Machine LEVER = new Machine(2, 2, SimBlocks.THROTTLE_LEVER.getDefaultState()
            .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR), false);
    private static final List<Machine> MACHINES = List.of(
            new Machine(-1, 0, AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST), true),
            new Machine(0, 0, AllBlocks.SHAFT.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X), true),
            new Machine(1, 0, AllBlocks.COGWHEEL.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X), true),
            new Machine(2, 0, AllBlocks.GEARBOX.defaultBlockState(), true),
            new Machine(-4, 0, AllBlocks.ENCASED_FAN.defaultBlockState(), true),
            new Machine(-3, 0, AllBlocks.MECHANICAL_PRESS.defaultBlockState(), true),
            new Machine(4, 0, AllBlocks.DEPLOYER.defaultBlockState(), false),
            new Machine(-3, -2, AeroBlocks.PROPELLER_BEARING.getDefaultState().setValue(BlockStateProperties.FACING, Direction.UP), true),
            new Machine(0, -2, AeroBlocks.ANDESITE_PROPELLER.getDefaultState().setValue(BlockStateProperties.FACING, Direction.UP), true),
            new Machine(3, -2, SimBlocks.STEERING_WHEEL.getDefaultState(), true),
            CANNON, LEVER, SINGLE, WEST, EAST,
            CONTROLLER, belt(0, BeltPart.MIDDLE), belt(1, BeltPart.END));

    static void run(ClientGameTestContext context, TestServerContext server) {
        var eye = Vec3.atBottomCenterOf(HUB.above(7).south(18));
        server.runOnServer(mc -> {
            mc.getPlayerList().getPlayers().getFirst().teleportTo(eye.x, eye.y, eye.z);
            roof(mc.overworld(), true);
        });
        context.waitFor(c -> c.player.position().distanceToSqr(eye) < 0.01);
        context.runOnClient(c -> c.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(HUB)));
        var left = server.computeOnServer(mc -> build(mc.overworld(), LEFT, false));
        var right = server.computeOnServer(mc -> build(mc.overworld(), RIGHT, true));
        context.waitFor(c -> ready(c.level, left) && ready(c.level, right)
                && body(c.level, left).getLatestSkyLightScale() < body(c.level, right).getLatestSkyLightScale()
                && c.level.getBrightness(LightLayer.BLOCK, right.plot()) > c.level.getBrightness(LightLayer.BLOCK, left.plot()));
        for (int step = 1; step <= 12; step++) {
            double phase = step * Math.PI / 24;
            server.runOnServer(mc -> {
                move(mc.overworld(), left, phase);
                move(mc.overworld(), right, -phase);
            });
            context.waitTick();
        }
        context.waitTicks(5);
        verify(context, left, right, false);
        context.runOnClient(c -> checkChests(c.level, left, true));
        server.runOnServer(mc -> {
            motor(mc.overworld(), left.plot()).generatedSpeed.setValue(-64);
            roof(mc.overworld(), false);
        });
        context.waitFor(c -> ((KineticBlockEntity) c.level.getBlockEntity(left.plot())).getSpeed() == -64
                && body(c.level, left).getLatestSkyLightScale() == 15);
        context.runOnClient(c -> c.level.destroyBlockProgress(BREAKER, left.plot(), 6));
        context.waitTicks(3);
        verify(context, left, right, true);
        context.runOnClient(c -> checkChests(c.level, left, false));
        context.runOnClient(c -> c.level.destroyBlockProgress(BREAKER, left.plot(), -1));
        context.waitTicks(3);
        verify(context, left, right, false);
        if (context.computeOnClient(c -> VisualizationManagerImpl.get(c.level) != null)) {
            checkDistance(context, left);
            // Move only the camera: a player teleport would let the server untrack both bodies.
            context.runOnClient(c -> {
                var camera = new ArmorStand(c.level, eye.x, eye.y + 384, eye.z);
                // The first extraction may interpolate from zero and rebase partway there.
                camera.snapTo(eye.add(0, 384, 0));
                c.setCameraEntity(camera);
            });
            try {
                context.waitFor(c -> VisualizationManagerImpl.getOrThrow(c.level).renderOrigin().getY() > eye.y + 256);
                checkScenes(context, 2, MACHINES.size() * 2);
            } finally {
                context.runOnClient(c -> c.setCameraEntity(c.player));
            }
            context.waitFor(c -> VisualizationManagerImpl.getOrThrow(c.level).renderOrigin().getY() < eye.y + 16);
            context.waitTicks(5);
            verify(context, left, right, false);
        }
        context.runOnClient(c -> c.levelExtractor.allChanged());
        context.waitTicks(20);
        verify(context, left, right, false);
        var stale = context.computeOnClient(c -> c.level.getBlockEntity(left.plot()));
        remove(context, server, left);
        checkScenes(context, 1, MACHINES.size());
        var replacement = server.computeOnServer(mc -> build(mc.overworld(), LEFT, true));
        if (!left.plot().equals(replacement.plot()) || left.id().equals(replacement.id())) {
            throw new AssertionError("Expected plot reuse by a new body");
        }
        context.waitFor(c -> ready(c.level, replacement));
        context.waitTicks(5);
        context.runOnClient(c -> {
            if (stale == c.level.getBlockEntity(replacement.plot()) || (VisualizationManagerImpl.get(c.level) != null
                    && VisualizationManagerImpl.sceneStats(c.level, stale).active())) throw new AssertionError("Stale shaft owns slot");
        });
        verify(context, replacement, right, false);
        remove(context, server, replacement);
        remove(context, server, right);
        checkScenes(context, 0, 0);
        System.out.println("VISUAL mixed plots OK");
    }

    private static void checkChests(ClientLevel level, Ship ship, boolean roof) {
        var manager = VisualizationManagerImpl.get(level);
        if (manager == null) return;
        int sky = body(level, ship).getLatestSkyLightScale();
        if ((sky < 15) != roof) throw new AssertionError("Unexpected chest sky " + sky);
        for (var chest : List.of(SINGLE, WEST, EAST)) {
            var pos = chest.at(ship.plot());
            if (level.getBlockState(pos).getValue(ChestBlock.TYPE) != chest.state.getValue(ChestBlock.TYPE)) {
                throw new AssertionError("Chest pairing lost: " + pos);
            }
            int block = level.getBrightness(LightLayer.BLOCK, (chest == SINGLE ? SINGLE : WEST).at(ship.plot()));
            if (block == 0 || level.getBrightness(LightLayer.SKY, pos) != 15) throw new AssertionError("Missing chest light input");
            var samples = new ArrayList<Integer>();
            manager.blockEntities().getStorage().visualAtPos(pos.asLong()).collectCrumblingInstances(i ->
                    samples.add(((ColoredLitInstance) i).light));
            if (samples.isEmpty() || samples.stream().anyMatch(light -> light != LightCoordsUtil.pack(block, sky))) {
                throw new AssertionError(chest + " expected block/sky " + block + "/" + sky + ", got " + samples);
            }
        }
    }

    private static void checkDistance(ClientGameTestContext context, Ship ship) {
        var previous = context.computeOnClient(c -> SableClientConfig.SUB_LEVEL_RENDER_DISTANCE.get());
        var distance = context.computeOnClient(c -> {
            var body = body(c.level, ship);
            var box = body.getPlot().getBoundingBox();
            var center = new Vec3((box.minX() + box.maxX() + 1) * .5, (box.minY() + box.maxY() + 1) * .5,
                    (box.minZ() + box.maxZ() + 1) * .5);
            return body.renderPose().transformPosition(center).distanceTo(c.gameRenderer.mainCamera().position());
        });
        var belt = context.computeOnClient(c -> VisualizationManagerImpl.getOrThrow(c.level).blockEntities()
                .getStorage().visualAtPos(CONTROLLER.at(ship.plot()).asLong()));
        try {
            for (boolean inside : new boolean[]{true, false, true}) {
                context.runOnClient(c -> SableClientConfig.SUB_LEVEL_RENDER_DISTANCE.set(distance + (inside ? .5 : -.5)));
                context.waitTicks(3);
                var probe = context.computeOnClient(c -> sampling = new MixedPlotTest(ship.plot(), true, false));
                context.waitFor(c -> sampling == null);
                context.runOnClient(c -> {
                    var manager = VisualizationManagerImpl.getOrThrow(c.level);
                    if (belt == null || belt != manager.blockEntities().getStorage().visualAtPos(CONTROLLER.at(ship.plot()).asLong())
                            || probe.belts != (inside ? 1 : 0)) throw new AssertionError("Belt ownership or cargo at cutoff: " + inside);
                    var engine = manager.getEngineImpl();
                    var scene = body(c.level, ship).getLightingSceneId();
                    var env = engine.drawManager().instancers().values().stream().map(i -> i.environment)
                            .filter(e -> e instanceof EmbeddedEnvironment embedded && embedded.sceneId() == scene)
                            .findFirst().orElseThrow();
                    if (env.inRange() != inside) throw new AssertionError("Wrong Flywheel draw eligibility: " + inside);
                });
            }
        } finally {
            context.runOnClient(c -> SableClientConfig.SUB_LEVEL_RENDER_DISTANCE.set(previous));
        }
    }

    private static void roof(ServerLevel level, boolean present) {
        var state = (present ? Blocks.STONE : Blocks.AIR).defaultBlockState();
        for (var pos : BlockPos.betweenClosed(LEFT.offset(-10, 12, -9), LEFT.offset(10, 12, 9))) {
            level.setBlockAndUpdate(pos, state);
        }
    }

    private static Ship build(ServerLevel level, BlockPos center, boolean lit) {
        var positions = new ArrayList<BlockPos>();
        var min = center.offset(-4, -1, -2);
        var max = center.offset(4, 0, 2);
        for (var pos : BlockPos.betweenClosed(min, max.below())) {
            level.setBlockAndUpdate(pos, ((lit && pos.equals(center.below()) || pos.equals(WEST.at(center).below())) ? Blocks.GLOWSTONE : Blocks.STONE).defaultBlockState());
            positions.add(pos.immutable());
        }
        for (var machine : MACHINES) {
            var pos = machine.at(center);
            level.setBlockAndUpdate(pos, machine.state);
            positions.add(pos);
        }
        BeltBlock.initBelt(level, CONTROLLER.at(center));
        motor(level, center).generatedSpeed.setValue(64);
        var body = SubLevelAssemblyHelper.assembleBlocks(level, center, positions, new BoundingBox3i(min, max));
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        var plot = body.getPlot().getCenterBlock();
        var deployer = (DeployerBlockEntity) level.getBlockEntity(plot.east(4));
        deployer.initHandler();
        deployer.getPlayer().cast().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD));
        deployer.sendData();
        BeltBlock.initBelt(level, CONTROLLER.at(plot));
        var cargo = new TransportedItemStack(new ItemStack(Items.DIAMOND));
        cargo.beltPosition = 1.5f;
        ((BeltBlockEntity) level.getBlockEntity(CONTROLLER.at(plot))).getInventory().addItem(cargo);
        return new Ship(body.getUniqueId(), plot, new Vector3d(body.logicalPose().position()));
    }

    private static CreativeMotorBlockEntity motor(ServerLevel level, BlockPos center) {
        return (CreativeMotorBlockEntity) level.getBlockEntity(center.west());
    }

    private static void move(ServerLevel level, Ship ship, double phase) {
        var staff = PhysicsStaffServerHandler.get(level);
        staff.toggleLock(ship.id());
        VisualParityClientTest.flyTo(level, ship, phase);
        staff.toggleLock(ship.id());
    }

    private static void remove(ClientGameTestContext context, TestServerContext server, Ship ship) {
        server.runOnServer(mc -> {
            PhysicsStaffServerHandler.get(mc.overworld()).toggleLock(ship.id());
            SubLevelContainer.getContainer(mc.overworld()).getSubLevel(ship.id()).markRemoved();
        });
        context.waitFor(c -> body(c.level, ship) == null);
        context.waitTicks(5);
    }

    private static ClientSubLevel body(ClientLevel level, Ship ship) {
        return (ClientSubLevel) SubLevelContainer.getContainer(level).getSubLevel(ship.id());
    }

    private static boolean ready(ClientLevel level, Ship ship) {
        return body(level, ship) != null && level.getBlockEntity(ship.plot()) instanceof KineticBlockEntity shaft
                && shaft.getSpeed() == 64 && level.getBlockEntity(ship.plot().east(4)) instanceof DeployerBlockEntity deployer
                && !deployer.heldItem.isEmpty() && level.getBlockEntity(CONTROLLER.at(ship.plot())) instanceof BeltBlockEntity belt
                && belt.isController() && belt.getInventory().getTransportedItems().size() == 1;
    }

    private static void verify(ClientGameTestContext context, Ship left, Ship right, boolean breaking) {
        checkScenes(context, 2, MACHINES.size() * 2 - (breaking ? 1 : 0));
        var probe = context.computeOnClient(c -> {
            boolean enabled = VisualizationManagerImpl.get(c.level) != null;
            if (enabled) {
                int a = checkOwnership(c.level, left, breaking);
                int b = checkOwnership(c.level, right, false);
                if (a == b) throw new AssertionError("Shared lighting scene: " + a);
            }
            return sampling = new MixedPlotTest(left.plot(), enabled, breaking);
        });
        context.waitFor(c -> sampling == null);
        context.runOnClient(c -> {
            int expected = !probe.enabled || breaking ? 1 : 0;
            if (probe.barrels != 1 || probe.bellows != 2 || probe.cogs != (probe.enabled ? 0 : 1)) {
                throw new AssertionError("Cannon barrel/bellows/cog submissions: " + probe.barrels + "/" + probe.bellows + "/" + probe.cogs);
            }
            if (probe.outlines != 1 || probe.leverParts != (probe.enabled ? 0 : 3)) {
                throw new AssertionError("Throttle outline/handle assembly submissions: " + probe.outlines + "/" + probe.leverParts);
            }
            if (probe.shafts != expected || probe.belts != 1 || probe.deployers != 1) {
                throw new AssertionError("Expected " + expected + " shaft BERs and one belt and deployer BER; got "
                        + probe.shafts + "/" + probe.belts + "/" + probe.deployers);
            }
        });
    }

    private static int checkOwnership(ClientLevel level, Ship ship, boolean breaking) {
        var body = body(level, ship);
        int scene = body.getLightingSceneId();
        float sky = body.getLatestSkyLightScale() / 15f;
        for (var machine : MACHINES) {
            var pos = machine.at(ship.plot());
            var be = level.getBlockEntity(pos);
            if (be == null || !be.getBlockState().is(machine.state.getBlock())) throw new AssertionError("Missing " + machine);
            var stats = VisualizationManagerImpl.sceneStats(level, be);
            boolean active = !breaking || !pos.equals(ship.plot());
            if (stats.active() != active || active && (stats.skip() != machine.skip || stats.scene() != scene
                    || scene <= 0 || Math.abs(stats.sky() - sky) > 1e-5)) {
                throw new AssertionError(machine + " expected scene=" + scene + " sky=" + sky + " active=" + active + ": " + stats);
            }
        }
        return scene;
    }

    private final BlockPos shaft;
    private final boolean enabled, breaking;
    private boolean started;
    private int shafts, belts, deployers;
    private boolean submittingLever;
    private int outlines, leverParts;

    public static HitResult hoverLever(HitResult original) {
        if (sampling == null || !sampling.submittingLever) return original;
        var pos = LEVER.at(sampling.shaft);
        return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
    }

    public static void leverPartSubmitted() {
        if (sampling != null && sampling.submittingLever) sampling.leverParts++;
    }

    public static void leverOutlineSubmitted() {
        if (sampling != null && sampling.submittingLever) sampling.outlines++;
    }

    private boolean submittingCannon;
    private int barrels, bellows, cogs;

    public static void cannonSubmitted(SuperByteBuffer part) {
        var probe = sampling;
        if (probe == null || !probe.submittingCannon) return;
        if (part.isEmpty()) throw new AssertionError("Empty cannon part");
        if (part == CachedBuffers.partial(AeroPartialModels.CANNON_BARREL, CANNON.state)) probe.barrels++;
        else if (part == CachedBuffers.partial(AeroPartialModels.CANNON_BELLOW, CANNON.state)) probe.bellows++;
        else if (part == CachedBuffers.partial(AeroPartialModels.CANNON_COG, CANNON.state)) probe.cogs++;
    }

    private MixedPlotTest(BlockPos shaft, boolean enabled, boolean breaking) {
        this.shaft = shaft;
        this.enabled = enabled;
        this.breaking = breaking;
    }

    static void endFrame() {
        if (sampling == null) return;
        if (!sampling.started) {
            sampling.started = true;
            PlotBlockEntities.observe(sampling);
        } else {
            PlotBlockEntities.observe(null);
            sampling = null;
        }
    }

    @Override
    public void extracted(boolean shadow, BlockEntity entity, BlockEntityRenderState state, boolean offScreen) {}

    @Override
    public void translating(boolean shadow, BlockEntityRenderState state, PoseStack.Pose parent) {}

    @Override
    public void submitting(boolean shadow, BlockEntityRenderState state, PoseStack.Pose pose) {
        submittingLever = !shadow && LEVER.at(shaft).equals(state.blockPos);
        submittingCannon = !shadow && CANNON.at(shaft).equals(state.blockPos);
        if (shadow) return;
        if (shaft.equals(state.blockPos)) {
            shafts++;
            if (!(state instanceof BracketedKineticRenderState kinetic) || kinetic.model == null || (breaking
                    ? state.breakProgress == null || state.breakProgress.progress() != 6 : state.breakProgress != null)) {
                throw new AssertionError("Expected full shaft BER, breaking=" + breaking);
            }
            if (breaking) ShaftDamageGeometry.check(kinetic, pose);
        }
        if (shaft.east(4).equals(state.blockPos)) {
            deployers++;
            if (!(state instanceof DeployerRenderState deployer) || deployer.item == null || (deployer.components == null) != enabled) {
                throw new AssertionError("Expected held item with " + (enabled ? "residual" : "full") + " deployer BER");
            }
        }
        if (CONTROLLER.at(shaft).equals(state.blockPos)) {
            belts++;
            if (!(state instanceof BeltRenderState belt) || belt.items == null || belt.items.length != 1
                    || (belt.belt == null) != enabled || (belt.pulley == null) != enabled) {
                throw new AssertionError("Expected belt cargo with " + (enabled ? "residual" : "full") + " BER");
            }
        }
    }
}
