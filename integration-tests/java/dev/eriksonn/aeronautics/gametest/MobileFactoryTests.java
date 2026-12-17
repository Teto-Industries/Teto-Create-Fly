package dev.eriksonn.aeronautics.gametest;

import com.mojang.authlib.GameProfile;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllDisplaySources;
import com.zurrtum.create.Create;
import com.zurrtum.create.catnip.data.Couple;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.kinetics.belt.BeltSlope;
import com.zurrtum.create.content.kinetics.deployer.DeployerBlock;
import com.zurrtum.create.content.kinetics.deployer.DeployerBlockEntity;
import com.zurrtum.create.content.kinetics.flywheel.FlywheelBlockEntity;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.zurrtum.create.content.kinetics.millstone.MillstoneBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.zurrtum.create.content.logistics.box.PackageEntity;
import com.zurrtum.create.content.logistics.box.PackageItem;
import com.zurrtum.create.content.processing.basin.BasinBlockEntity;
import com.zurrtum.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import com.zurrtum.create.content.redstone.link.IRedstoneLinkable;
import com.zurrtum.create.content.redstone.link.controller.LinkedControllerServerHandler;
import com.zurrtum.create.content.redstone.link.RedstoneLinkBlock;
import com.zurrtum.create.content.redstone.link.RedstoneLinkBlockEntity;
import com.zurrtum.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.zurrtum.create.content.redstone.nixieTube.NixieTubeBlockEntity;
import com.zurrtum.create.infrastructure.config.AllConfigs;
import com.zurrtum.create.infrastructure.packet.c2s.ArmPlacementPacket;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelReactionWheel;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.mixin.compatibility.create.super_glue.LevelAccessor;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.util.SubLevelInclusiveLevelEntityGetter;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class MobileFactoryTests {
    @GameTest(maxTicks = 120)
    public void basinOperatorProbeLeavesTerrainUnloaded(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 135, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 135);
            level.setBlockAndUpdate(rig.plot(), AllBlocks.BASIN.defaultBlockState());
            var basin = (BasinBlockEntity) level.getBlockEntity(rig.plot());
            var pose = rig.body().logicalPose();
            pose.position().add(16384, 0, 0);
            try {
                var terrain = BlockPos.containing(pose.transformPosition(Vec3.atCenterOf(rig.plot().above(2))));
                if (level.isLoaded(terrain)) throw helper.assertionException("Expected unloaded terrain");
                basin.onEmptied();
                if (level.isLoaded(terrain)) throw helper.assertionException("Basin loaded terrain at " + terrain);
            } finally {
                pose.position().sub(16384, 0, 0);
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void flywheelImpulsesFollowRpmChangesNotBlockUpdates(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 205, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 205);
            var state = AllBlocks.FLYWHEEL.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            level.setBlockAndUpdate(rig.plot(), state);
            var wheel = (FlywheelBlockEntity) level.getBlockEntity(rig.plot());
            var manager = rig.body().getReactionWheelManager();
            var impulse = new Vector3d();
            var handle = new RigidBodyHandle(rig.body(), SubLevelPhysicsSystem.get(level)) {
                @Override
                public void applyLinearAndAngularImpulse(Vector3dc linear, Vector3dc angular, boolean wakeUp) {
                    impulse.set(angular);
                }
            };
            float rpm = 0;
            for (int drive : new int[]{128, 0, -256, -256}) {
                wheel.setSpeed(drive);
                wheel.tick();
                float previous = rpm;
                rpm += (drive - rpm) / 32f;
                checkSpin(helper, wheel, rpm);
                impulse.zero();
                manager.physicsTick(handle);
                if (impulse.x * (rpm - previous) >= 0 || Math.abs(impulse.y) + Math.abs(impulse.z) > 1e-8) {
                    throw helper.assertionException("Wrong impulse at " + previous + " -> " + rpm + ": " + impulse);
                }
                rig.body().getPlot().onBlockChange(rig.plot(), state);
                manager.physicsTick(handle);
                if (impulse.lengthSquared() > 1e-12) throw helper.assertionException("Repeated wheel impulse " + impulse);
            }
            var saved = wheel.saveWithFullMetadata(level.registryAccess());
            var restored = new FlywheelBlockEntity(rig.plot(), state);
            restored.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            checkSpin(helper, restored, rpm);
            saved.remove("SmoothedSpeed");
            restored.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            checkSpin(helper, restored, 0);
            level.removeBlock(rig.plot(), false);
            if (manager.needsTicking()) throw helper.assertionException("Removed wheel retained momentum");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void assemblyDoesNotReplayStoredSpin(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 220, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 220);
            var state = AllBlocks.FLYWHEEL.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            var impulse = new Vector3d();
            var handle = new RigidBodyHandle(rig.body(), SubLevelPhysicsSystem.get(level)) {
                @Override
                public void applyLinearAndAngularImpulse(Vector3dc linear, Vector3dc angular, boolean wakeUp) {
                    impulse.set(angular);
                }
            };
            for (int delta : new int[]{0, -2}) {
                level.setBlockAndUpdate(rig.destination(), state);
                var source = (FlywheelBlockEntity) level.getBlockEntity(rig.destination());
                source.setSpeed(128);
                source.tick();
                var move = new SubLevelAssemblyHelper.AssemblyTransform(rig.destination(), rig.plot(), 0, Rotation.NONE, level);
                SubLevelAssemblyHelper.moveBlocks(level, move, List.of(rig.destination()));
                var wheel = (FlywheelBlockEntity) level.getBlockEntity(rig.plot());
                checkSpin(helper, wheel, 4);
                wheel.setSpeed(4 + 32 * delta);
                wheel.tick();
                checkSpin(helper, wheel, 4 + delta);
                impulse.zero();
                rig.body().getReactionWheelManager().physicsTick(handle);
                var inertia = PhysicsBlockPropertyHelper.getInertia(level, rig.plot(), state);
                double expected = -delta * Math.TAU / 60 * PhysicsBlockPropertyHelper.getMass(level, rig.plot(), state)
                        * (inertia == null ? 1.0 / 6 : inertia.x);
                if (impulse.distance(expected, 0, 0) > 1e-8) {
                    throw helper.assertionException("First impulse for " + delta + " RPM change: " + impulse + " expected " + expected);
                }
                level.removeBlock(rig.plot(), false);
            }
            helper.succeed();
        });
    }

    private static void checkSpin(GameTestHelper helper, FlywheelBlockEntity wheel, float rpm) {
        var velocity = new Vector3d();
        ((BlockEntitySubLevelReactionWheel) wheel).sable$getAngularVelocity(velocity);
        if (velocity.distance(-rpm * Math.TAU / 60, 0, 0) > 1e-8) {
            throw helper.assertionException("Wrong wheel velocity at " + rpm + " RPM: " + velocity);
        }
    }

    @GameTest(maxTicks = 120)
    public void rotatedFunnelOnlyAcceptsFrontItemsAndPackages(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 210, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 210);
            for (var barrel : List.of(rig.destination(), rig.plot())) {
                level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
                level.setBlockAndUpdate(barrel.east(), AllBlocks.ANDESITE_FUNNEL.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.EAST));
            }
            helper.runAfterDelay(5, () -> {
                checkFunnel(helper, rig.destination().east(), null, false);
                var pose = rig.body().logicalPose();
                for (int rotation = 0; rotation < 3; rotation++) {
                    pose.orientation().rotationY(rotation == 0 ? 0 : Math.PI / 2).rotateX(rotation == 2 ? 0.6 : 0);
                    checkFunnel(helper, rig.plot().east(), rig.body(), true);
                    checkFunnel(helper, rig.plot().east(), rig.body(), false);
                }
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 120)
    public void livePackageStaysInWorldSectionsUntilInsertion(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 225, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 225);
            var pos = rig.plot().east();
            level.setBlockAndUpdate(rig.plot(), Blocks.BARREL.defaultBlockState());
            level.setBlockAndUpdate(pos, AllBlocks.ANDESITE_FUNNEL.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.EAST));
            helper.runAfterDelay(5, () -> {
                var inventory = (Container) level.getBlockEntity(rig.plot());
                var stack = PackageItem.containing(List.of(new ItemStack(Items.GOLD_INGOT)));
                // The first step crosses the local block boundary at the mouth.
                var local = Vec3.atCenterOf(pos).add(0.55, -0.25, 0);
                var box = PackageEntity.fromItemStack(level, rig.body().logicalPose().transformPosition(local), stack);
                if (!level.addFreshEntity(box)) throw helper.assertionException("Package spawn failed");
                fixture.onCleanup(box::discard);
                var getter = (SubLevelInclusiveLevelEntityGetter<Entity>) ((LevelAccessor) level).sable$getEntities();
                for (int step = 1; step <= 10; step++) {
                    SubLevelHelper.pushEntityLocal(rig.body(), box);
                    try {
                        level.getBlockState(pos).entityInside(level, pos, box, InsideBlockEffectApplier.NOOP, true);
                    } finally {
                        SubLevelHelper.popEntityLocal(rig.body(), box);
                    }
                    if (step == 10) break;
                    var found = new ArrayList<Entity>();
                    getter.getIgnoringSubLevels(box.getBoundingBox(), found::add);
                    if (!found.contains(box) || !box.chunkPosition().equals(ChunkPos.containing(BlockPos.containing(box.position())))
                            || box.insertionDelay != 30 - step * 3 || !inventory.isEmpty()) {
                        throw helper.assertionException("Misplaced package at step " + step + ": " + box.position());
                    }
                }
                if (box.isAlive() || !only(inventory, stack.getItem(), 1)) {
                    throw helper.assertionException("Expected exactly one inserted package");
                }
                helper.succeed();
            });
        });
    }

    private static void checkFunnel(GameTestHelper helper, BlockPos pos, ServerSubLevel body, boolean scoped) {
        var level = helper.getLevel();
        var inventory = (Container) level.getBlockEntity(pos.west());
        var state = level.getBlockState(pos);
        for (boolean parcel : new boolean[]{false, true}) {
            var stack = parcel ? PackageItem.containing(List.of(new ItemStack(Items.GOLD_INGOT)))
                    : new ItemStack(Items.IRON_INGOT);
            for (boolean front : new boolean[]{false, true}) {
                var local = Vec3.atCenterOf(pos).add(front ? 0.1 : -0.4, -0.25, 0);
                var world = body == null ? local : body.logicalPose().transformPosition(local);
                var entity = parcel ? PackageEntity.fromItemStack(level, world, stack.copy())
                        : new ItemEntity(level, world.x, world.y, world.z, stack.copy());
                if (entity instanceof PackageEntity box) box.insertionDelay = 3;
                if (scoped) SubLevelHelper.pushEntityLocal(body, entity);
                try {
                    state.entityInside(level, pos, entity, InsideBlockEffectApplier.NOOP, true);
                } finally {
                    if (scoped) SubLevelHelper.popEntityLocal(body, entity);
                }
                var expected = front && parcel ? local.lerp(Vec3.atCenterOf(pos).add(-0.125, -0.5, 0), 0.2) : local;
                if (body != null) expected = body.logicalPose().transformPosition(expected);
                if (entity.isAlive() == front || entity.position().distanceTo(expected) > 1e-5
                        || !(front ? only(inventory, stack.getItem(), 1) : inventory.isEmpty())) {
                    throw helper.assertionException("Funnel at " + pos + ", scoped=" + scoped + ", front=" + front
                            + ", stack=" + stack + ", actual=" + inventory.getItem(0)
                            + ", expected position=" + expected + ", actual=" + entity.position());
                }
                inventory.clearContent();
            }
        }
    }

    @GameTest(maxTicks = 120)
    public void redstoneLinkRangeUsesRotatedCenters(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 215, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 215);
            var key = Couple.create(Frequency.of(new ItemStack(Items.ECHO_SHARD)), Frequency.of(new ItemStack(Items.FERN)));
            class Link implements IRedstoneLinkable {
                final BlockPos pos;
                final int power;
                int received;

                Link(BlockPos pos, int power) { this.pos = pos; this.power = power; }
                public int getTransmittedStrength() { return power; }
                public void setReceivedStrength(int value) { received = value; }
                public boolean isListening() { return power == 0; }
                public boolean isAlive() { return true; }
                public Couple<Frequency> getNetworkKey() { return key; }
                public BlockPos getLocation() { return pos; }
            }
            var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
            var transmitter = new Link(rig.destination(), 13);
            var receiver = new Link(rig.plot(), 0);
            var probe = new Link(rig.plot(), 0);
            for (var link : List.of(transmitter, receiver, probe)) {
                network.addToNetwork(level, link);
                fixture.onCleanup(() -> network.removeFromNetwork(level, link));
            }
            var pose = rig.body().logicalPose();
            var start = new Vector3d(pose.position());
            int range = AllConfigs.server().logistics.linkRange.get();
            for (double yaw : new double[]{0, Math.PI / 2, -Math.PI / 2}) {
                pose.orientation().rotationY(yaw);
                for (double offset : new double[]{-0.125, 0, 0.125}) {
                    var target = Vec3.atCenterOf(transmitter.pos).add(0, 0, range + offset);
                    var shift = target.subtract(pose.transformPosition(Vec3.atCenterOf(receiver.pos)));
                    pose.position().add(shift.x, shift.y, shift.z);
                    // Exercise both the power-gathering and listener-notification range checks.
                    for (var actor : List.of(probe, transmitter)) {
                        receiver.received = 0;
                        network.updateNetworkOf(level, actor);
                        if (receiver.received != (offset < 0 ? 13 : 0)) {
                            throw helper.assertionException("Link yaw=" + yaw + ", offset=" + offset
                                    + ", actor=" + actor.pos + ", power=" + receiver.received);
                        }
                    }
                }
            }
            pose.position().set(start);
            pose.orientation().identity();
            // Scaling must not alter Create's native range between two links on this plot.
            network.removeFromNetwork(level, transmitter);
            pose.scale().set(2);
            var local = new Link(rig.plot().above(range * 3 / 4), 11);
            try {
                network.addToNetwork(level, local);
                if (receiver.received != 11) throw helper.assertionException("Same-grid receiver missed transmitter");
                receiver.received = 0;
                network.updateNetworkOf(level, probe);
                if (receiver.received != 11) throw helper.assertionException("Same-grid probe missed transmitter");
            } finally {
                network.removeFromNetwork(level, local);
                pose.scale().set(1);
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void movingReceiverLosesAndRegainsConstantSignal(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 230, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 230);
            var link = AllBlocks.REDSTONE_LINK.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
            level.setBlockAndUpdate(rig.destination().below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(rig.destination(), link);
            level.setBlockAndUpdate(rig.plot(), link.setValue(RedstoneLinkBlock.RECEIVER, true));
            int travel = AllConfigs.server().logistics.linkRange.get() + 5;
            helper.runAfterDelay(5, () -> {
                checkPower(helper, rig, 15);
                // Rise out of range without leaving the ticketed chunk.
                rig.translate(0, travel);
            });
            helper.runAfterDelay(10, () -> {
                checkPower(helper, rig, 0);
                rig.translate(0, -travel);
            });
            helper.runAfterDelay(15, () -> {
                checkPower(helper, rig, 15);
                helper.succeed();
            });
        });
    }

    private static ServerPlayer joinControllerPlayer(ServerLevel level, String name) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        // ServerPlayer is invulnerable until its connection acknowledges the loaded world.
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        return player;
    }

    private static final class ControllerReceiver implements IRedstoneLinkable {
        final BlockPos pos;
        final Couple<Frequency> key;
        int power;
        int updates;

        ControllerReceiver(BlockPos pos, Item channel) {
            this.pos = pos;
            key = Couple.create(Frequency.of(new ItemStack(channel)), Frequency.EMPTY);
        }

        public int getTransmittedStrength() { return 0; }
        public void setReceivedStrength(int value) { power = value; updates++; }
        public boolean isListening() { return true; }
        public boolean isAlive() { return true; }
        public Couple<Frequency> getNetworkKey() { return key; }
        public BlockPos getLocation() { return pos; }
    }

    @GameTest
    public void simultaneousControllersRemainIndependent(GameTestHelper helper) {
        var level = helper.getLevel();
        var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
        var near = helper.absolutePos(new BlockPos(1, 1, 1));
        var far = near.above(AllConfigs.server().logistics.linkRange.get() + 5);
        var receiver = new ControllerReceiver(near, Items.BELL);
        var keys = List.of(receiver.key);
        var first = joinControllerPlayer(level, "ctrl_far");
        var second = joinControllerPlayer(level, "ctrl_near");
        try {
            network.addToNetwork(level, receiver);
            first.setPos(Vec3.atCenterOf(far));
            second.setPos(Vec3.atCenterOf(near));
            LinkedControllerServerHandler.receivePressed(level, first.blockPosition(), first.getUUID(), keys, true);
            LinkedControllerServerHandler.receivePressed(level, second.blockPosition(), second.getUUID(), keys, true);
            var members = network.getNetworkOf(level, receiver);
            if (members.size() != 3) throw helper.assertionException("Expected three members, got " + members.size());
            if (receiver.power != 15) throw helper.assertionException("Nearby controller did not power receiver");
            var nearby = LinkedControllerServerHandler.receivedInputs.get(level).get(second.getUUID()).iterator().next();
            LinkedControllerServerHandler.receivePressed(level, near, second.getUUID(), keys, false);
            if (receiver.power != 0 || members.size() != 2 || members.contains(nearby)) {
                throw helper.assertionException("Release did not leave exactly the distant transmitter");
            }
        } finally {
            LinkedControllerServerHandler.receivePressed(level, far, first.getUUID(), keys, false);
            LinkedControllerServerHandler.receivePressed(level, near, second.getUUID(), keys, false);
            network.removeFromNetwork(level, receiver);
            level.getServer().getPlayerList().remove(first);
            level.getServer().getPlayerList().remove(second);
        }
        helper.succeed();
    }

    @GameTest
    public void controllerReleaseOnlyTouchesOldAndCurrentRange(GameTestHelper helper) {
        var level = helper.getLevel();
        var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
        var origin = helper.absolutePos(new BlockPos(1, 1, 1));
        int distance = AllConfigs.server().logistics.linkRange.get() + 5;
        var old = new ControllerReceiver(origin, Items.PAPER);
        var current = new ControllerReceiver(origin.east(distance), Items.PAPER);
        var remote = new ControllerReceiver(origin.west(distance), Items.PAPER);
        var player = UUID.randomUUID();
        var keys = List.of(old.key);
        var receivers = List.of(old, current, remote);
        try {
            receivers.forEach(receiver -> network.addToNetwork(level, receiver));
            LinkedControllerServerHandler.receivePressed(level, old.pos, player, keys, true);
            if (old.power != 15) throw helper.assertionException("First receiver not powered");
            receivers.forEach(receiver -> receiver.updates = 0);
            LinkedControllerServerHandler.receivePressed(level, current.pos, player, keys, true);
            LinkedControllerServerHandler.receivePressed(level, current.pos, player, keys, false);
            if (old.power != 0 || current.power != 0 || current.updates != 1 || remote.updates != 0) {
                throw helper.assertionException("Wrong departure updates: " + old.updates + ", "
                        + current.updates + ", " + remote.updates);
            }
        } finally {
            LinkedControllerServerHandler.receivePressed(level, current.pos, player, keys, false);
            receivers.forEach(receiver -> network.removeFromNetwork(level, receiver));
        }
        helper.succeed();
    }

    @GameTest
    public void controllerExpiresOnDisconnect(GameTestHelper helper) {
        checkControllerDeparture(helper, Items.FEATHER, ServerPlayer::disconnect);
    }

    @GameTest
    public void controllerExpiresOnDeath(GameTestHelper helper) {
        checkControllerDeparture(helper, Items.BONE, player -> {
            player.kill(helper.getLevel());
            if (player.isAlive()) throw helper.assertionException("Controller player did not die");
        });
    }

    @GameTest
    public void controllerExpiresOnDimensionChange(GameTestHelper helper) {
        checkControllerDeparture(helper, Items.GHAST_TEAR, player -> {
            var nether = helper.getLevel().getServer().getLevel(Level.NETHER);
            if (nether == null || !player.teleportTo(nether, 0, 100, 0, Set.of(), 0, 0, false)
                    || player.level() != nether) {
                throw helper.assertionException("Player did not change dimensions");
            }
        });
    }

    private static void checkControllerDeparture(GameTestHelper helper, Item channel, Consumer<ServerPlayer> depart) {
        var level = helper.getLevel();
        var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
        var player = joinControllerPlayer(level, "ctrl_lifecycle");
        var id = player.getUUID();
        var receiver = new ControllerReceiver(player.blockPosition(), channel);
        var keys = List.of(receiver.key);
        try {
            network.addToNetwork(level, receiver);
            LinkedControllerServerHandler.receivePressed(level, receiver.pos, id, keys, true);
            if (receiver.power != 15) throw helper.assertionException("Player did not power receiver");
            depart.accept(player);
            if (receiver.power != 0 || network.getNetworkOf(level, receiver).size() != 1
                    || LinkedControllerServerHandler.receivedInputs.get(level).containsKey(id)) {
                throw helper.assertionException("Old-level input survived departure");
            }
        } finally {
            LinkedControllerServerHandler.receivePressed(level, receiver.pos, id, keys, false);
            network.removeFromNetwork(level, receiver);
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 120)
    public void heldControllerLeavesAndReentersStationaryPlotRange(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 235, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 235);
            level.setBlockAndUpdate(rig.plot(), AllBlocks.REDSTONE_LINK.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP).setValue(RedstoneLinkBlock.RECEIVER, true));
            var receiver = (RedstoneLinkBlockEntity) level.getBlockEntity(rig.plot());
            var player = UUID.randomUUID();
            var keys = List.of(Couple.create(Frequency.EMPTY, Frequency.EMPTY));
            var near = rig.destination();
            var far = near.above(AllConfigs.server().logistics.linkRange.get() + 5);
            fixture.onCleanup(() -> LinkedControllerServerHandler.receivePressed(level, near, player, keys, false));
            helper.runAfterDelay(3, () -> LinkedControllerServerHandler.receivePressed(level, near, player, keys, true));
            helper.runAfterDelay(7, () -> {
                if (receiver.getReceivedSignal() != 15) throw helper.assertionException("Controller did not connect");
                LinkedControllerServerHandler.receivePressed(level, far, player, keys, true);
            });
            helper.runAfterDelay(11, () -> {
                if (receiver.getReceivedSignal() != 0) throw helper.assertionException("Held input survived separation");
                LinkedControllerServerHandler.receivePressed(level, near, player, keys, true);
            });
            helper.runAfterDelay(15, () -> {
                if (receiver.getReceivedSignal() != 15) throw helper.assertionException("Held input did not reconnect");
                // Both packets run before another physics tick can observe the move.
                LinkedControllerServerHandler.receivePressed(level, far, player, keys, true);
                LinkedControllerServerHandler.receivePressed(level, far, player, keys, false);
                if (receiver.getReceivedSignal() != 0) throw helper.assertionException("Batched release left plot powered");
                helper.succeed();
            });
        });
    }

    private static void checkPower(GameTestHelper helper, Rig rig, int expected) {
        var level = helper.getLevel();
        var tx = (RedstoneLinkBlockEntity) level.getBlockEntity(rig.destination());
        var rx = (RedstoneLinkBlockEntity) level.getBlockEntity(rig.plot());
        if (tx.getSignal() != 15 || rx.getReceivedSignal() != expected
                || rx.getBlockState().getValue(RedstoneLinkBlock.POWERED) != (expected > 0)) {
            var physical = rig.body().logicalPose().transformPosition(Vec3.atCenterOf(rig.plot()));
            throw helper.assertionException("Expected 15 -> " + expected + ", got " + tx.getSignal() + " -> "
                    + rx.getReceivedSignal() + " at distance " + physical.distanceTo(Vec3.atCenterOf(rig.destination()))
                    + ", removed=" + rig.body().isRemoved());
        }
    }

    @GameTest(maxTicks = 200)
    public void funnelFeedsNineIngotsToPackingPress(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 90, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 90);
            var basin = rig.plot();
            // Tie the press to the deck behind the basin, clear of the ram and funnel mouth.
            var post = basin.below().north();
            for (int i = 0; i <= 3; i++) {
                level.setBlockAndUpdate(post.above(i), Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
            level.setBlockAndUpdate(basin, AllBlocks.BASIN.defaultBlockState());
            // Face away from the world origin in plot space. Comparing the world item to the
            // unprojected mouth would incorrectly put it behind the funnel.
            var facing = basin.getX() > 0 ? Direction.EAST : Direction.WEST;
            level.setBlockAndUpdate(basin.relative(facing), AllBlocks.ANDESITE_FUNNEL.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, facing));
            level.setBlockAndUpdate(basin.above(2), AllBlocks.MECHANICAL_PRESS.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
            drive(level, basin.above(2).west(), 128);
            var iron = drop(level, fixture, rig.destination().relative(facing), Items.IRON_INGOT, 9);
            helper.runAfterDelay(3, rig::move);
            helper.runAfterDelay(110, () -> {
                var press = (MechanicalPressBlockEntity) level.getBlockEntity(basin.above(2));
                var inventory = ((BasinBlockEntity) level.getBlockEntity(basin)).itemCapability;
                if (iron.isAlive() || press.getSpeed() == 0 || !only(inventory, Items.IRON_BLOCK, 1)) {
                    throw helper.assertionException("Expected exactly one packed block; iron=" + iron.position()
                            + ", alive=" + iron.isAlive() + ", rpm=" + press.getSpeed() + ", input="
                            + inventory.getItem(0) + ", output=" + inventory.getItem(9));
                }
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 120)
    public void deckCatchesFallingItemsInBasinBeltAndMillstone(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 95, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 95);
            // Build out from the center plank so both catchers stay on the belt's plot.
            var deck = rig.plot().below();
            for (int i = 1; i <= 2; i++) {
                level.setBlockAndUpdate(deck.west(i), Blocks.SPRUCE_PLANKS.defaultBlockState());
                level.setBlockAndUpdate(deck.east(i), Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
            var start = rig.plot().north();
            var belt = AllBlocks.BELT.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                    .setValue(BeltBlock.SLOPE, BeltSlope.HORIZONTAL);
            level.setBlockAndUpdate(start, belt.setValue(BeltBlock.PART, BeltPart.START));
            level.setBlockAndUpdate(start.south(), belt.setValue(BeltBlock.PART, BeltPart.MIDDLE));
            level.setBlockAndUpdate(start.south(2), belt.setValue(BeltBlock.PART, BeltPart.END));
            BeltBlock.initBelt(level, start);
            drive(level, start.west(), 8);
            level.setBlockAndUpdate(rig.plot().west(2), AllBlocks.BASIN.defaultBlockState());
            level.setBlockAndUpdate(rig.plot().east(2), AllBlocks.MILLSTONE.defaultBlockState());
            var copper = drop(level, fixture, rig.destination().west(2), Items.COPPER_INGOT, 3);
            var gold = drop(level, fixture, rig.destination(), Items.GOLD_INGOT, 5);
            var wheat = drop(level, fixture, rig.destination().east(2), Items.WHEAT, 7);
            helper.runAfterDelay(3, rig::move);
            helper.runAfterDelay(35, () -> {
                var basin = ((BasinBlockEntity) level.getBlockEntity(rig.plot().west(2))).itemCapability;
                var mill = ((MillstoneBlockEntity) level.getBlockEntity(rig.plot().east(2))).capability;
                var controller = (BeltBlockEntity) level.getBlockEntity(start);
                var cargo = controller.getInventory().getTransportedItems();
                if (copper.isAlive() || gold.isAlive() || wheat.isAlive() || !only(basin, Items.COPPER_INGOT, 3)
                        || !only(mill, Items.WHEAT, 7) || controller.getSpeed() == 0 || cargo.size() != 1
                        || !cargo.getFirst().stack.is(Items.GOLD_INGOT) || cargo.getFirst().stack.getCount() != 5) {
                    throw helper.assertionException("Falling cargo: basin=" + basin.getItem(0) + ", mill=" + mill.getItem(0)
                            + ", belt=" + cargo + " at " + controller.getSpeed() + " RPM; loose="
                            + copper.isAlive() + "/" + gold.isAlive() + "/" + wheat.isAlive());
                }
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 120)
    public void armWaitsForOnboardChunkWithoutLoadingForeignDepot(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 120, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 120);
            var arm = rig.plot().east(5);
            var local = arm.east(3); // First block of the adjacent plot chunk.
            var foreign = new BlockPos(1234567, 90, 1234567);
            var depot = AllBlocks.DEPOT.defaultBlockState();
            for (int i = 1; i <= 5; i++) {
                level.setBlockAndUpdate(rig.plot().east(i).below(), Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
            level.setBlockAndUpdate(arm, AllBlocks.MECHANICAL_ARM.defaultBlockState());
            var machine = (ArmBlockEntity) level.getBlockEntity(arm);
            var points = List.of(ArmInteractionPoint.create(level, foreign, depot), ArmInteractionPoint.create(level, local, depot));
            machine.interactionPointTag = new ArmPlacementPacket(points, arm).tag();
            helper.runAfterDelay(5, () -> {
                if (level.isLoaded(local) || level.isLoaded(foreign)) {
                    throw helper.assertionException("Arm loaded a missing chunk while resolving saved points");
                }
                rig.body().getPlot().ensureChunkFor(local);
                for (int i = 1; i <= 3; i++) {
                    level.setBlockAndUpdate(arm.east(i).below(), Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
                level.setBlockAndUpdate(local, depot);
            });
            helper.runAfterDelay(15, () -> {
                if (level.isLoaded(foreign) || machine.outputs.size() != 1 || !machine.outputs.getFirst().getPos().equals(local)) {
                    throw helper.assertionException("Expected deferred onboard depot only, without loading terrain");
                }
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 120)
    public void armKeepsOnboardDepotAndRejectsNearbyWorldDepot(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 100, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 100);
            var arm = rig.plot();
            var local = arm.east();
            var foreign = rig.destination().west();
            var depot = AllBlocks.DEPOT.defaultBlockState();
            level.setBlockAndUpdate(local, depot);
            level.setBlockAndUpdate(foreign, depot);
            level.setBlockAndUpdate(arm, AllBlocks.MECHANICAL_ARM.defaultBlockState());
            var points = List.of(ArmInteractionPoint.create(level, foreign, depot), ArmInteractionPoint.create(level, local, depot));
            var packet = new ArmPlacementPacket(points, arm);
            if (packet.tag().size() != 2) throw helper.assertionException("Expected two encoded depot candidates");
            ((ArmBlockEntity) level.getBlockEntity(arm)).interactionPointTag = packet.tag();
            rig.move();
            helper.runAfterDelay(20, () -> {
                var machine = (ArmBlockEntity) level.getBlockEntity(arm);
                if (!machine.inputs.isEmpty() || machine.outputs.size() != 1
                        || !machine.outputs.getFirst().getPos().equals(local) || !machine.outputs.getFirst().isValid()
                        || !level.getBlockState(foreign).is(AllBlocks.DEPOT)) {
                    throw helper.assertionException("Expected only onboard depot " + local + "; outputs="
                            + machine.outputs.stream().map(ArmInteractionPoint::getPos).toList());
                }
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 120)
    public void movingDeployerStartsFreshOnSecondBlock(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 130, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 130);
            var hand = rig.plot().east();
            var second = rig.destination().east().below(2);
            var first = second.west(3);
            level.setBlockAndUpdate(first, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(second, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(hand, AllBlocks.DEPLOYER.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.DOWN)
                    .setValue(DeployerBlock.AXIS_ALONG_FIRST_COORDINATE, true));
            drive(level, hand.west(), 64);
            var deployer = (DeployerBlockEntity) level.getBlockEntity(hand);
            deployer.initHandler();
            deployer.mode = DeployerBlockEntity.Mode.PUNCH;
            deployer.invHandler.setItem(0, new ItemStack(Items.WOODEN_PICKAXE));
            // At 64 RPM each full stroke takes 23 ticks. Move between the first two hits.
            helper.runAfterDelay(20, () -> {
                var before = deployer.getPlayer().getBlockBreakingProgress();
                if (before == null || !before.getKey().equals(first) || before.getValue() <= 0) {
                    throw helper.assertionException("Expected partial break at " + first + ", got " + before);
                }
                rig.move();
                helper.runAfterDelay(23, () -> {
                    var after = deployer.getPlayer().getBlockBreakingProgress();
                    if (after == null || !after.getKey().equals(second) || !after.getValue().equals(before.getValue())
                            || !level.getBlockState(first).is(Blocks.STONE) || !level.getBlockState(second).is(Blocks.STONE)) {
                        throw helper.assertionException("Expected a fresh hit at " + second + ": " + before + " -> " + after);
                    }
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(maxTicks = 150)
    public void deployerPlacesOnceAtTranslatedWorldCell(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 105, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 105);
            var hand = rig.plot().east();
            var target = rig.destination().east().below(2);
            level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(hand, AllBlocks.DEPLOYER.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.DOWN)
                    .setValue(DeployerBlock.AXIS_ALONG_FIRST_COORDINATE, true));
            drive(level, hand.west(), 64);
            var deployer = (DeployerBlockEntity) level.getBlockEntity(hand);
            deployer.initHandler();
            deployer.invHandler.setItem(0, new ItemStack(Items.BRICKS));
            helper.runAfterDelay(1, rig::move);
            helper.runAfterDelay(70, () -> {
                var live = (DeployerBlockEntity) level.getBlockEntity(hand);
                if (!level.getBlockState(target).is(Blocks.BRICKS) || !level.isEmptyBlock(target.west(3))
                        || !level.isEmptyBlock(hand.below(2)) || !live.invHandler.getItem(0).isEmpty()) {
                    throw helper.assertionException("Deployer at " + hand + " expected world bricks at " + target
                            + ", got " + level.getBlockState(target) + ", plot=" + level.getBlockState(hand.below(2))
                            + ", held=" + live.invHandler.getItem(0) + ", rpm=" + live.getSpeed());
                }
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 120)
    public void assembledDisplayLinkUpdatesWorldNixie(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 110, fixture -> {
            var level = helper.getLevel();
            var origin = origin(110);
            var tube = origin.south(4);
            fixture.clearOnCleanup(origin.below(), tube);
            level.setBlockAndUpdate(tube.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(tube, AllBlocks.NIXIE_TUBE.pick(DyeColor.ORANGE).defaultBlockState());
            level.setBlockAndUpdate(origin, Blocks.TARGET.defaultBlockState());
            level.setBlockAndUpdate(origin.south(), AllBlocks.DISPLAY_LINK.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            var link = (DisplayLinkBlockEntity) level.getBlockEntity(origin.south());
            link.target(tube);
            link.activeSource = AllDisplaySources.REDSTONE_POWER;
            checkDisplay(helper, origin, tube, 11);
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin, origin.south()),
                    new BoundingBox3i(origin, origin.south())));
            var rig = new Rig(helper, body, body.getPlot().getCenterBlock(), origin.east(3));
            rig.lock(fixture);
            helper.runAfterDelay(3, rig::move);
            helper.runAfterDelay(10, () -> {
                checkDisplay(helper, rig.plot(), tube, 14);
                helper.succeed();
            });
        });
    }

    @GameTest(maxTicks = 120)
    public void outOfRangeDisplayLinkDoesNotWriteToWorldOrigin(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 125, fixture -> {
            var level = helper.getLevel();
            var rig = platform(helper, fixture, 125);
            var source = rig.plot();
            level.setBlockAndUpdate(source, Blocks.TARGET.defaultBlockState());
            level.setBlockAndUpdate(source.south(), AllBlocks.DISPLAY_LINK.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.SOUTH));
            var link = (DisplayLinkBlockEntity) level.getBlockEntity(source.south());
            var target = BlockPos.ZERO.south(4);
            link.target(target);
            link.activeSource = AllDisplaySources.REDSTONE_POWER;
            rig.move();

            var tube = AllBlocks.NIXIE_TUBE.pick(DyeColor.ORANGE).defaultBlockState();
            for (var pos : List.of(BlockPos.ZERO, target)) {
                var floor = level.getBlockState(pos.below());
                var previous = level.getBlockState(pos);
                fixture.onCleanup(() -> {
                    level.setBlockAndUpdate(pos, previous);
                    level.setBlockAndUpdate(pos.below(), floor);
                });
                level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos, tube);
            }
            level.setBlockAndUpdate(source, Blocks.TARGET.defaultBlockState().setValue(BlockStateProperties.POWER, 13));
            link.updateGatheredData();
            for (var pos : List.of(BlockPos.ZERO, target)) {
                var text = ((NixieTubeBlockEntity) level.getBlockEntity(pos)).getFullText().getString();
                if (!text.equals("0")) throw helper.assertionException("Out-of-range write to " + pos + ": " + text);
            }
            if (!link.getTargetPosition().equals(target)) {
                throw helper.assertionException("Out-of-range link redirected to " + link.getTargetPosition());
            }
            helper.succeed();
        });
    }

    private static void checkDisplay(GameTestHelper helper, BlockPos source, BlockPos tube, int power) {
        var level = helper.getLevel();
        level.setBlockAndUpdate(source, Blocks.TARGET.defaultBlockState().setValue(BlockStateProperties.POWER, power));
        var link = (DisplayLinkBlockEntity) level.getBlockEntity(source.south());
        link.tickSource();
        var text = ((NixieTubeBlockEntity) level.getBlockEntity(tube)).getFullText().getString();
        if (!link.getTargetPosition().equals(tube) || !text.equals(Integer.toString(power))) {
            throw helper.assertionException("Expected " + power + " at " + tube + ", got '" + text
                    + "' with target " + link.getTargetPosition());
        }
    }

    private static boolean only(Container inventory, Item item, int count) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            if (!stack.is(item)) return false;
            count -= stack.getCount();
        }
        return count == 0;
    }

    private static ItemEntity drop(ServerLevel level, PhysicsTestChunk fixture, BlockPos destination, Item item, int count) {
        var pos = Vec3.atCenterOf(destination.above(3));
        var drop = new ItemEntity(level, pos.x, pos.y, pos.z, new ItemStack(item, count));
        drop.setDeltaMovement(Vec3.ZERO);
        fixture.onCleanup(drop::discard);
        level.addFreshEntity(drop);
        return drop;
    }

    private static void drive(ServerLevel level, BlockPos motor, int rpm) {
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(rpm);
    }

    private static BlockPos origin(int chunk) {
        return new BlockPos(chunk * 16 + 6, 90, 23);
    }

    private static Rig platform(GameTestHelper helper, PhysicsTestChunk fixture, int chunk) {
        var level = helper.getLevel();
        var base = origin(chunk).below();
        fixture.clearOnCleanup(base.offset(-2, -2, -1), base.offset(5, 3, 2));
        level.setBlockAndUpdate(base, Blocks.SPRUCE_PLANKS.defaultBlockState());
        var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, base, List.of(base), new BoundingBox3i(base, base)));
        var rig = new Rig(helper, body, body.getPlot().getCenterBlock().above(), origin(chunk).east(3));
        rig.lock(fixture);
        return rig;
    }

    private record Rig(GameTestHelper helper, ServerSubLevel body, BlockPos plot, BlockPos destination) {
        void lock(PhysicsTestChunk fixture) {
            var staff = PhysicsStaffServerHandler.get(helper.getLevel());
            staff.toggleLock(body.getUniqueId());
            fixture.onCleanup(() -> staff.removeLock(body));
        }

        // Script one translation during operation; pin the destination so gravity cannot change the landing cell.
        void translate(int dx, int dy) {
            var level = helper.getLevel();
            var staff = PhysicsStaffServerHandler.get(level);
            staff.removeLock(body);
            var pose = body.logicalPose();
            pose.position().add(dx, dy, 0);
            SubLevelPhysicsSystem.get(level).getPipeline().teleport(body, pose.position(), pose.orientation());
            body.updateLastPose();
            body.updateBoundingBox();
            staff.toggleLock(body.getUniqueId());
        }

        void move() {
            translate(3, 0);
            var actual = BlockPos.containing(body.logicalPose().transformPosition(Vec3.atCenterOf(plot)));
            if (body.isRemoved() || !actual.equals(destination)) {
                throw helper.assertionException("Factory expected at " + destination + ", got " + actual);
            }
        }
    }
}
