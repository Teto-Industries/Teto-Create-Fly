package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.api.stress.BlockStressValues;
import com.zurrtum.create.content.contraptions.AssemblyException;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.kinetics.belt.BeltSlope;
import com.zurrtum.create.content.kinetics.belt.transport.TransportedItemStack;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.small.BasePropellerBlock;
import dev.eriksonn.aeronautics.content.blocks.propeller.small.BasePropellerBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.eriksonn.aeronautics.index.AeroTags;
import dev.eriksonn.aeronautics.service.AeroLevititeService;
import dev.ryanhcode.offroad.index.OffroadBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.blocks.altitude_sensor.AltitudeSensorBlockEntity;
import dev.simulated_team.simulated.content.blocks.nav_table.NavTableBlockEntity;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.network.packets.ConfigureAltitudeSensorPacket;
import dev.simulated_team.simulated.network.packets.SteeringWheelPacket;
import dev.simulated_team.simulated.network.packets.ThrottleLeverSignalPacket;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import foundry.veil.api.network.handler.ServerPacketContext;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class TetoGameTests {
    private static final BlockState SHAFT = AllBlocks.SHAFT.defaultBlockState()
            .setValue(BlockStateProperties.AXIS, Direction.Axis.X);

    @GameTest(maxTicks = 200)
    public void schematicSwivelsRoundTrip(GameTestHelper helper) {
        SchematicServerTests.roundTrip(helper);
    }

    @GameTest(maxTicks = 200)
    public void schematicFailuresRollBack(GameTestHelper helper) {
        SchematicServerTests.rejection(helper);
    }

    @GameTest
    public void ordinaryMirroredSchematic(GameTestHelper helper) {
        SchematicServerTests.ordinary(helper);
    }

    @GameTest
    public void glueCropStaysInItsSourceGrid(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 3, 2));
        level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
        var fixture = PhysicsTestChunk.listen(helper);
        var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, origin, java.util.List.of(origin),
                new BoundingBox3i(origin, origin)));
        var plot = body.getPlot().getCenterBlock();
        var worldBox = SuperGlueEntity.span(origin, origin.east(2));
        var localBox = SuperGlueEntity.span(plot, plot.south(2));
        for (var box : java.util.List.of(worldBox, localBox)) {
            var glue = new SuperGlueEntity(level, box);
            if (!level.addFreshEntity(glue)) throw helper.assertionException("Could not spawn glue");
            fixture.onCleanup(glue::discard);
        }
        for (var rotation : java.util.List.of(new org.joml.Quaterniond(), new org.joml.Quaterniond().rotationY(Math.PI / 2),
                new org.joml.Quaterniond().rotationX(Math.PI / 4))) {
            body.logicalPose().orientation().set(rotation);
            body.updateBoundingBox();
            for (var box : java.util.List.of(worldBox, localBox)) {
                var crop = box.inflate(0.125);
                if (level.getEntitiesOfClass(SuperGlueEntity.class, crop).size() != 2) {
                    throw helper.assertionException("Expected physically overlapping glue at " + crop);
                }
                var result = SuperGlueEntity.collectCropped(level, crop);
                if (result.size() != 1 || !box.equals(result.getFirst().getBoundingBox())) {
                    throw helper.assertionException("Cross-grid glue in crop at " + crop + ": " + result);
                }
            }
        }
        helper.succeed();
    }

    @GameTest
    public void eyeCheckDoesNotLoadChunk(final GameTestHelper helper) {
        final var level = helper.getLevel();
        // Structure generation saves zombies before their chunk is available.
        final var zombie = new Zombie(level);
        final var pos = helper.absolutePos(BlockPos.ZERO).east(4096);
        zombie.setPos(Vec3.atBottomCenterOf(pos));
        if (level.hasChunkAt(pos)) throw helper.assertionException("Expected an unloaded chunk");
        zombie.isEyeInFluid(FluidTags.WATER);
        if (level.hasChunkAt(pos)) throw helper.assertionException("Eye query loaded a chunk during world generation");
        helper.succeed();
    }

    @GameTest
    public void levititeEyesAtChunkEdge(final GameTestHelper helper) {
        final var level = helper.getLevel();
        var edge = level.getChunkAt(helper.absolutePos(BlockPos.ZERO));
        while (true) {
            final var next = level.getChunkSource().getChunkNow(edge.getPos().x() + 1, edge.getPos().z());
            if (next == null) break;
            edge = next;
        }
        final var eyes = edge.getPos().getBlockAt(15, level.getMaxY() - 3, 8);
        final var zombie = new Zombie(level) {
            boolean excluded;

            @Override
            public AABB getFluidInteractionBox() {
                return excluded ? null : super.getFluidInteractionBox();
            }

            void refreshFluids() {
                updateFluidInteraction();
            }
        };
        zombie.setPos(Vec3.atCenterOf(eyes).subtract(0, zombie.getEyeHeight(), 0));
        // Bypass placement and flow updates: the fixture itself must not load the neighbor.
        final var section = edge.getSection(edge.getSectionIndex(eyes.getY()));
        final var source = AeroLevititeService.INSTANCE.getFluid().defaultFluidState().createLegacyBlock();
        final var previous = section.setBlockState(15, eyes.getY() & 15, 8, source);
        try {
            if (level.hasChunkAt(eyes.east())) throw helper.assertionException("Expected unloaded neighbor");
            zombie.refreshFluids();
            if (zombie.isEyeInFluid(AeroTags.FluidTags.LEVITITE_BLEND)) {
                throw helper.assertionException("Expected vanilla fluid tracking to skip the chunk edge");
            }
            if (!zombie.isEyeInFluid(FluidTags.WATER)) throw helper.assertionException("Missed Levitite at chunk edge");
            zombie.excluded = true;
            zombie.refreshFluids();
            if (zombie.isEyeInFluid(FluidTags.WATER)) throw helper.assertionException("Ignored null passenger box");
            if (level.hasChunkAt(eyes.east())) throw helper.assertionException("Eye query loaded neighbor");
        } finally {
            section.setBlockState(15, eyes.getY() & 15, 8, previous);
        }
        helper.succeed();
    }

    @GameTest
    public void sealedCabinKeepsLevititeOut(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final var floor = helper.absolutePos(new BlockPos(2, 1, 2));
        final var min = floor.offset(-1, 0, -1);
        final var max = floor.offset(1, 3, 1);
        final var shell = new java.util.ArrayList<BlockPos>();
        for (var pos : BlockPos.betweenClosed(min, max)) {
            if (pos.equals(floor.above()) || pos.equals(floor.above(2))) continue;
            shell.add(pos.immutable());
            level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
        }
        final var body = SubLevelAssemblyHelper.assembleBlocks(level, floor, shell, new BoundingBox3i(min, max));
        try {
            body.updateBoundingBox();
            final var source = AeroLevititeService.INSTANCE.getFluid().defaultFluidState().createLegacyBlock();
            for (var pos : BlockPos.betweenClosed(min, max)) level.setBlock(pos.immutable(), source, 2);
            final var zombie = new Zombie(level) {
                void refreshFluids() {
                    updateFluidInteraction();
                }
            };
            final var plot = body.getPlot().getCenterBlock();
            for (boolean open : new boolean[]{false, true, false}) {
                level.setBlockAndUpdate(plot.above(3), Blocks.OAK_TRAPDOOR.defaultBlockState()
                        .setValue(BlockStateProperties.OPEN, open));
                zombie.setPos(body.logicalPose().transformPosition(Vec3.atBottomCenterOf(plot.above())));
                zombie.refreshFluids();
                if (zombie.isEyeInFluid(AeroTags.FluidTags.LEVITITE_BLEND) != open
                        || zombie.isEyeInFluid(FluidTags.WATER) != open) {
                    throw helper.assertionException("Wrong Levitite eye sample with cabin hatch open=" + open);
                }
            }
        } finally {
            body.markRemoved();
        }
        helper.succeed();
    }

    @GameTest
    public void cardboardStaysLight(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        for (var block : java.util.List.of(AllBlocks.CARDBOARD_BLOCK, AllBlocks.BOUND_CARDBOARD_BLOCK)) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            double mass = PhysicsBlockPropertyHelper.getMass(level, pos, level.getBlockState(pos));
            if (mass != 0.5) throw helper.assertionException(block + " mass=" + mass);
        }
        helper.succeed();
    }

    @GameTest
    public void navigationTableKeepsCompass(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SimBlocks.NAVIGATION_TABLE.get().defaultBlockState());
        final var table = (NavTableBlockEntity) level.getBlockEntity(pos);
        final var compass = new ItemStack(Items.COMPASS);
        compass.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Port"));
        table.setHeldItem(compass.copy());
        checkCompass(helper, pos, compass);
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, pos, pos, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Failed to assemble navigation table");
        }
        final var plot = pos.offset(assembly.offset());
        try {
            checkCompass(helper, plot, compass);
            SimAssemblyHelper.disassembleSubLevel(level, body, plot, pos, Rotation.NONE, false);
        } finally {
            body.markRemoved();
        }
        checkCompass(helper, pos, compass);
        helper.succeed();
    }

    private static void checkCompass(GameTestHelper helper, BlockPos pos, ItemStack expected) {
        final var table = (NavTableBlockEntity) helper.getLevel().getBlockEntity(pos);
        if (table.getNavTableItem() == null || !ItemStack.matches(expected, table.getHeldItem())) {
            throw helper.assertionException("Invalid navigation target at " + pos + ": " + table.getHeldItem());
        }
    }

    @GameTest
    public void propellerBearingReleasesRemovedRotor(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(pos, AeroBlocks.PROPELLER_BEARING.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        final var bearing = (PropellerBearingBlockEntity) level.getBlockEntity(pos);
        final var sail = AllBlocks.SAIL.white().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
        level.setBlockAndUpdate(pos.above(), sail);
        level.setBlockAndUpdate(pos.above().east(), sail);
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(pos.above(), pos.above().east())));
        bearing.assemble();
        final var rotor = bearing.getMovedContraption();
        if (rotor == null) throw helper.assertionException("Rotor missing: " + bearing.getLastAssemblyException());
        rotor.discard();
        helper.runAfterDelay(3, () -> {
            if (bearing.isRunning()) throw helper.assertionException("Bearing still running after rotor removal");
            helper.succeed();
        });
    }

    @GameTest
    public void pausedRemovalReleasesPlot(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final var physics = SubLevelPhysicsSystem.get(level);
        final var container = SubLevelContainer.getContainer(level);
        final var source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, SHAFT);
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Expected a moving shaft");
        }
        final var chunk = net.minecraft.world.level.ChunkPos.containing(source.offset(assembly.offset()));
        helper.runAfterDelay(5, () -> {
            final boolean paused = physics.getPaused();
            try {
                if (container.getSubLevel(body.getUniqueId()) != body || container.getChunkHolder(chunk) == null) {
                    throw helper.assertionException("Shaft or plot disappeared before removal");
                }
                physics.setPaused(true);
                body.markRemoved();
                container.processSubLevelRemovals();
                if (container.getSubLevel(body.getUniqueId()) != null || container.getChunkHolder(chunk) != null
                        || container.getAllSubLevels().contains(body)) {
                    throw helper.assertionException("Paused physics retained the shaft or its plot");
                }
            } finally {
                physics.setPaused(paused);
                body.markRemoved();
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public void beltCargoSurvivesAssemblyAndReturn(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final var start = helper.absolutePos(new BlockPos(1, 2, 2));
        final var belt = AllBlocks.BELT.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)
                .setValue(BeltBlock.SLOPE, BeltSlope.HORIZONTAL);
        level.setBlockAndUpdate(start, belt.setValue(BeltBlock.PART, BeltPart.START));
        level.setBlockAndUpdate(start.east(), belt.setValue(BeltBlock.PART, BeltPart.MIDDLE));
        level.setBlockAndUpdate(start.east(2), belt.setValue(BeltBlock.PART, BeltPart.END));
        BeltBlock.initBelt(level, start);
        final var controller = (BeltBlockEntity) level.getBlockEntity(start);
        final var cargo = new TransportedItemStack(new ItemStack(AllItems.ANDESITE_ALLOY, 17));
        cargo.beltPosition = 1.5f;
        controller.getInventory().addItem(cargo);
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(start, start.east(2))));
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, start, start, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Failed to assemble loaded belt");
        }
        final var plot = start.offset(assembly.offset());
        helper.runAfterDelay(5, () -> {
            try {
                checkBelt(helper, plot);
                SimAssemblyHelper.disassembleSubLevel(level, body, plot, start, Rotation.NONE, false);
            } finally {
                body.markRemoved();
            }
            helper.runAfterDelay(5, () -> {
                checkBelt(helper, start);
                helper.succeed();
            });
        });
    }

    private static void checkBelt(GameTestHelper helper, BlockPos start) {
        var level = helper.getLevel();
        for (int i = 0; i < 3; i++) {
            if (!(level.getBlockEntity(start.east(i)) instanceof BeltBlockEntity segment)
                    || !start.equals(segment.getController()) || segment.index != i || segment.beltLength != 3) {
                throw helper.assertionException("Incorrect belt link at " + start.east(i));
            }
        }
        var items = ((BeltBlockEntity) level.getBlockEntity(start)).getInventory().getTransportedItems();
        if (items.size() != 1 || !ItemStack.matches(items.getFirst().stack, new ItemStack(AllItems.ANDESITE_ALLOY, 17))) {
            throw helper.assertionException("Belt cargo lost or duplicated at " + start);
        }
    }

    @GameTest
    public void addonsRegisterKineticStress(final GameTestHelper helper) {
        final double propeller = BlockStressValues.getImpact(AeroBlocks.ANDESITE_PROPELLER.get());
        final double swivel = BlockStressValues.getImpact(SimBlocks.SWIVEL_BEARING.get());
        final double wheel = BlockStressValues.getImpact(OffroadBlocks.WHEEL_MOUNT.get());
        if (propeller != 4 || swivel != 4 || wheel != 16) {
            throw helper.assertionException("Unexpected stress: propeller=" + propeller
                    + ", swivel=" + swivel + ", wheel=" + wheel);
        }
        helper.succeed();
    }

    @GameTest
    public void honeyGlueSkipsExplosionProcessing(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final var bounds = new AABB(helper.absolutePos(new BlockPos(2, 1, 2)));
        final var glue = new HoneyGlueEntity(level, bounds);
        final var explosion = new ServerExplosion(level, null, null, null, bounds.getCenter(),
                4, false, Explosion.BlockInteraction.KEEP);
        if (!glue.ignoreExplosion(explosion)) {
            throw helper.assertionException("Honey glue was included in explosion processing");
        }
        helper.succeed();
    }

    private static ServerPacketContext context(ServerPlayer player) {
        return new ServerPacketContext() {
            public ServerPlayer player() { return player; }
            public Packet<?> createPacket(CustomPacketPayload payload) { throw new AssertionError(payload); }
            public void sendPacket(Packet<?> packet, PacketSendListener callback) { throw new AssertionError(packet); }
            public void disconnect(Component reason) { throw new AssertionError(reason); }
        };
    }

    @GameTest
    public void steeringReleasesWhenPilotLeaves(final GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        var pilot = helper.makeMockServerPlayerInLevel();
        var other = helper.makeMockServerPlayerInLevel();
        try {
            pilot.setPos(Vec3.atCenterOf(pos.south()));
            other.setPos(pilot.position());
            level.setBlockAndUpdate(pos, SimBlocks.STEERING_WHEEL.getDefaultState());
            var wheel = (SteeringWheelBlockEntity) level.getBlockEntity(pos);
            new SteeringWheelPacket(false, 45, pos).handle(context(pilot));
            new SteeringWheelPacket(true, -45, pos).handle(context(other));
            boolean stolen = !wheel.held || wheel.targetAngleToUpdate != 45;
            new SteeringWheelPacket(false, 45, pos).handle(context(pilot));
            pilot.setPos(Vec3.atCenterOf(pos.south(32)));
            new SteeringWheelPacket(true, -90, pos).handle(context(pilot));
            if (stolen || wheel.held || wheel.targetAngleToUpdate != 45) {
                throw helper.assertionException("Wrong steering release: stolen=" + stolen + ", held=" + wheel.held
                        + ", angle=" + wheel.targetAngleToUpdate);
            }
            new SteeringWheelPacket(false, 999, pos).handle(context(other));
            if (!wheel.held || wheel.targetAngleToUpdate != wheel.angleInput.getValue()) {
                throw helper.assertionException("Second pilot could not grab wheel at the configured limit");
            }
            other.setPos(pilot.position());
            wheel.tick();
            if (wheel.held) throw helper.assertionException("Lost pilot still holds the wheel");
        } finally {
            level.getServer().getPlayerList().remove(pilot);
            level.getServer().getPlayerList().remove(other);
        }
        helper.succeed();
    }

    @GameTest
    public void vehicleControlsRespectPilotReachAndLimits(final GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        var player = helper.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atCenterOf(pos.south()));
            var context = context(player);
            level.setBlockAndUpdate(pos, SimBlocks.STEERING_WHEEL.getDefaultState());
            var wheel = (SteeringWheelBlockEntity) level.getBlockEntity(pos);
            new SteeringWheelPacket(false, 45, pos).handle(context);
            if (wheel.targetAngleToUpdate != 45 || !wheel.held) throw helper.assertionException("Wheel not held");
            player.setPos(Vec3.atCenterOf(pos.south(32)));
            new SteeringWheelPacket(false, -45, pos).handle(context);
            boolean remote = wheel.targetAngleToUpdate != 45;
            player.setPos(Vec3.atCenterOf(pos.south()));
            new SteeringWheelPacket(false, Float.NaN, pos).handle(context);
            boolean invalid = !Float.isFinite(wheel.targetAngleToUpdate);
            level.setBlockAndUpdate(pos, SimBlocks.THROTTLE_LEVER.getDefaultState());
            var throttle = (ThrottleLeverBlockEntity) level.getBlockEntity(pos);
            new ThrottleLeverSignalPacket(pos, 12).handle(context);
            if (throttle.getState() != 12) throw helper.assertionException("Throttle did not accept valid input");
            new ThrottleLeverSignalPacket(pos, 16).handle(context);
            if (remote || invalid || throttle.getState() != 12) {
                throw helper.assertionException("Invalid control accepted: remote=" + remote + ", nonfinite=" + invalid
                        + ", throttle=" + throttle.getState());
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest
    public void staleAltitudeSettingsIgnoreReplacement(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        final var player = helper.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atCenterOf(pos.above()));
            final var context = context(player);
            level.setBlockAndUpdate(pos, SimBlocks.ALTITUDE_SENSOR.getDefaultState());
            final var settings = new ConfigureAltitudeSensorPacket(pos, 0.75f, 0.25f);
            settings.handle(context);
            final var sensor = (AltitudeSensorBlockEntity) level.getBlockEntity(pos);
            if (sensor.highSignal != 0.75f || sensor.lowSignal != 0.25f) {
                throw helper.assertionException("Sensor did not accept its settings");
            }
            level.setBlockAndUpdate(pos, AllBlocks.CREATIVE_MOTOR.defaultBlockState());
            settings.handle(context);
            helper.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(maxTicks = 130, skyAccess = true)
    public void reversedPropellerLiftsDroppedItems(final GameTestHelper helper) {
        checkAirflow(helper, true);
    }

    @GameTest(maxTicks = 130, skyAccess = true)
    public void forwardPropellerDoesNotLiftDroppedItems(final GameTestHelper helper) {
        checkAirflow(helper, false);
    }

    private static void checkAirflow(final GameTestHelper helper, final boolean reversed) {
        final var level = helper.getLevel();
        final BlockPos motor = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(-256);
        level.setBlockAndUpdate(motor.above(), AeroBlocks.ANDESITE_PROPELLER.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP).setValue(BasePropellerBlock.REVERSED, reversed));
        helper.runAfterDelay(80, () -> {
            final var item = new ItemEntity(level, motor.getX() + 0.92, motor.getY() + 3, motor.getZ() + 0.5,
                    new ItemStack(Items.GOLD_INGOT));
            item.setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(item);
            helper.runAfterDelay(20, () -> {
                final double rise = item.getY() - (motor.getY() + 3);
                final boolean intact = item.isAlive() && item.getItem().is(Items.GOLD_INGOT);
                item.discard();
                System.out.println("TETO_AIRFLOW reversed=" + reversed + " deltaY=" + rise);
                if (!intact || !(reversed ? rise > 5 : rise < -1)) {
                    throw helper.assertionException("Unexpected airflow after 20 ticks: reversed=" + reversed + ", rise=" + rise);
                }
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 80, skyAccess = true)
    public void motorDrivenPropellerLiftsAssembly(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final BlockPos source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(source, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(source.above(), AeroBlocks.ANDESITE_PROPELLER.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(source, source.above())));
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
            throw helper.assertionException("Failed to assemble the motor and propeller");
        }
        final BlockPos motorPos = source.offset(assembly.offset());
        final var motor = (CreativeMotorBlockEntity) level.getBlockEntity(motorPos);
        final var propeller = (BasePropellerBlockEntity) level.getBlockEntity(motorPos.above());
        motor.generatedSpeed.setValue(-256);
        helper.runAfterDelay(30, () -> {
            try {
                final Vec3 center = body.logicalPose().transformPosition(Vec3.atCenterOf(motorPos));
                final double rise = center.y - (source.getY() + 0.5);
                if (body.isRemoved() || propeller.getScaledThrust() <= 0 || !(rise > 1)) {
                    throw helper.assertionException("Propeller failed to lift motor: rise=" + rise
                            + ", rpm=" + propeller.getSpeed() + ", thrust=" + propeller.getScaledThrust()
                            + ", mass=" + body.getMassTracker().getMass());
                }
                helper.succeed();
            } finally {
                body.markRemoved();
            }
        });
    }

    @GameTest
    public void dockingPlateRequiresFacingPoweredConnector(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        final var connector = SimBlocks.DOCKING_CONNECTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.WEST)
                .setValue(BlockStateProperties.POWERED, true);
        final var plate = SimBlocks.PAIRED_DOCKING_CONNECTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.EAST);
        level.setBlockAndUpdate(pos.east(), connector);
        if (!plate.canSurvive(level, pos)) {
            throw helper.assertionException("Powered docking connector did not support its paired plate");
        }
        level.setBlockAndUpdate(pos.east(), connector.setValue(BlockStateProperties.POWERED, false));
        if (plate.canSurvive(level, pos)) {
            throw helper.assertionException("Unpowered connector still supports a paired plate");
        }
        helper.succeed();
    }

    @GameTest
    public void positiveMassRequiresACenter(final GameTestHelper helper) {
        final var incomplete = new MassTracker() {
            @Override
            public double getMass() {
                return 1;
            }
        };
        if (incomplete.getCenterOfMass() != null || !incomplete.isInvalid()) {
            throw helper.assertionException("Positive mass without a center must not enter the physics solver");
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 20, skyAccess = true)
    public void swivelRestoresTerrainPlate(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final BlockPos source = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(source, SHAFT);
        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel subLevel)) {
            throw helper.assertionException("Could not create a moving swivel base");
        }
        try {
            final BlockPos base = source.offset(assembly.offset()).above();
            final BlockPos platePos = source.above(2);
            final var state = SimBlocks.SWIVEL_BEARING.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP).setValue(SwivelBearingBlock.ASSEMBLED, true);
            final var link = SimBlocks.SWIVEL_BEARING_LINK_BLOCK.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP);
            level.setBlockAndUpdate(base, state);
            level.setBlockAndUpdate(platePos, link);
            final var bearing = (SwivelBearingBlockEntity) level.getBlockEntity(base);
            final var plate = (SwivelBearingPlateBlockEntity) level.getBlockEntity(platePos);
            // A terrain plate saves coordinates but has no sub-level UUID.
            bearing.setPlatePos(platePos);
            bearing.tick();
            if (!plate.isCustomConnection(bearing, link, state)) {
                throw helper.assertionException("Stationary plate did not reconnect to its moving parent");
            }
        } finally {
            subLevel.markRemoved();
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 20, skyAccess = true)
    public void gluedBarrelAndShaftSurviveRelocation(final GameTestHelper helper) throws AssemblyException {
        final var level = helper.getLevel();
        final BlockPos source = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(source, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(source.above(), SHAFT);
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(source, source.above())));
        final ItemStack cargo = new ItemStack(AllItems.ANDESITE_ALLOY, 17);
        ((BarrelBlockEntity) level.getBlockEntity(source)).setItem(7, cargo.copy());

        final var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, source, source, true, true);
        if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel subLevel)) {
            throw helper.assertionException("Simulated did not assemble a server sub-level");
        }
        try {
            final BlockPos plot = source.offset(assembly.offset());
            assertCleared(helper, source);
            assertCargo(helper, plot, cargo);

            final var physics = SubLevelPhysicsSystem.get(level);
            if (physics == null) {
                throw helper.assertionException("Missing Sable physics system");
            }
            final var pose = subLevel.logicalPose();
            pose.position().add(2, 0, 0);
            physics.getPipeline().teleport(subLevel, pose.position(), pose.orientation());
            subLevel.updateLastPose();
            subLevel.updateBoundingBox();

            final BlockPos goal = BlockPos.containing(pose.transformPosition(Vec3.atCenterOf(plot)));
            if (!goal.equals(source.east(2))) {
                throw helper.assertionException("Unexpected relocated barrel position: " + goal);
            }
            SimAssemblyHelper.disassembleSubLevel(level, subLevel, plot, goal, Rotation.NONE, false);
            assertCleared(helper, plot);
            assertCargo(helper, goal, cargo);
        } finally {
            subLevel.markRemoved();
        }
        helper.succeed();
    }

    private static void assertCleared(final GameTestHelper helper, final BlockPos pos) {
        final var level = helper.getLevel();
        if (!level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above()) || level.getBlockEntity(pos) != null) {
            throw helper.assertionException("Assembly left blocks or inventory behind at " + pos);
        }
    }

    private static void assertCargo(final GameTestHelper helper, final BlockPos pos, final ItemStack cargo) {
        final var level = helper.getLevel();
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                || !ItemStack.matches(barrel.getItem(7), cargo)) {
            throw helper.assertionException("Barrel or slot 7 cargo changed at " + pos);
        }
        if (level.getBlockState(pos.above()) != SHAFT
                || !(level.getBlockEntity(pos.above()) instanceof KineticBlockEntity)) {
            throw helper.assertionException("Expected an X-axis kinetic shaft above " + pos);
        }
        if (!SuperGlueEntity.isGlued(level, pos, Direction.UP, null)) {
            throw helper.assertionException("Lost super glue above " + pos);
        }
    }
}
