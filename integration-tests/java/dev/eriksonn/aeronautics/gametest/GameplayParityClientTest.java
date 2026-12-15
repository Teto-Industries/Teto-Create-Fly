package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.client.AllSpecialTextures;
import com.zurrtum.create.client.catnip.outliner.Outliner;
import com.zurrtum.create.client.content.kinetics.chainConveyor.ChainConveyorConnectionHandler;
import com.zurrtum.create.client.content.redstone.link.controller.LinkedControllerClientHandler;
import com.zurrtum.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import dev.ryanhcode.sable.util.BoundedBitVolume3i;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterBlockEntity;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterEntries;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterInteractionHandler.Mode;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterInteractionHandler;
import dev.simulated_team.simulated.content.navigation_targets.lodestone_compass_compatability.ClientLodestonePositions;
import dev.simulated_team.simulated.content.navigation_targets.lodestone_compass_compatability.LodestoneTrackingMap;
import dev.simulated_team.simulated.network.packets.lodestone_compass.UpdateClientLodestonePositionPacket;
import dev.simulated_team.simulated.events.SimulatedCommonClientEvents;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.index.SimDataComponents;
import dev.simulated_team.simulated.mixin.accessor.RedstoneLinkBlockEntityAccessor;
import dev.simulated_team.simulated.util.hold_interaction.BlockHoldInteraction;
import dev.simulated_team.simulated.util.hold_interaction.HoldInteractionManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.properties.numeric.CompassAngleState;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class GameplayParityClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.level != null && mc.player.connection.hasClientLoaded());
            context.waitTicks(10);
            context.runOnClient(GameplayParityClientTest::freeze);
            context.runOnClient(GameplayParityClientTest::hold);
            context.runOnClient(GameplayParityClientTest::compass);
            var stone = context.computeOnClient(mc -> mc.player.blockPosition().west(2).above(2));
            var tracker = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(stone, Blocks.LODESTONE.defaultBlockState());
                var id = LodestoneTrackingMap.getOrLoad(level).addOrGetLodestoneTrackingPoint(stone);
                var compass = Items.COMPASS.getDefaultInstance();
                compass.set(SimDataComponents.LODESTONE_COMPASS_SUBLEVEL_TRACKER, id);
                server.getPlayerList().getPlayers().getFirst().setItemInHand(InteractionHand.MAIN_HAND, compass);
                return id;
            });
            context.waitFor(mc -> stone.equals(ClientLodestonePositions.clientPositions.get(mc.level).CLIENT_LODESTONE_MAP.get(tracker)));
            world.getServer().runOnServer(server -> server.overworld().destroyBlock(stone, false));
            context.waitFor(mc -> !ClientLodestonePositions.clientPositions.get(mc.level).CLIENT_LODESTONE_MAP.containsKey(tracker));
            context.runOnClient(GameplayParityClientTest::water);
            var writerPos = context.computeOnClient(mc -> mc.player.blockPosition().east(2).above(2));
            world.getServer().runOnServer(server -> {
                var pilot = server.getPlayerList().getPlayers().getFirst();
                pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SimBlocks.LINKED_TYPEWRITER.get()));
                pilot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SimBlocks.LINKED_TYPEWRITER.get()));
                server.overworld().setBlockAndUpdate(writerPos, SimBlocks.LINKED_TYPEWRITER.get().defaultBlockState());
            });
            context.waitFor(mc -> mc.player.getMainHandItem().is(SimBlocks.LINKED_TYPEWRITER.asItem())
                    && mc.player.getOffhandItem().is(SimBlocks.LINKED_TYPEWRITER.asItem())
                    && mc.level.getBlockEntity(writerPos) instanceof LinkedTypewriterBlockEntity);
            context.runOnClient(GameplayParityClientTest::type);
            context.waitTicks(10);
            world.getServer().runOnServer(server -> {
                var pilot = server.getPlayerList().getPlayers().getFirst();
                var data = pilot.getOffhandItem().get(DataComponents.BLOCK_ENTITY_DATA);
                if (data == null || pilot.getMainHandItem().has(DataComponents.BLOCK_ENTITY_DATA)) {
                    throw new AssertionError("Binding must only update the clicked off-hand typewriter");
                }
                var tag = data.copyTagWithoutId();
                var keys = LinkedTypewriterEntries.readKeys(server.registryAccess(), tag.getListOrEmpty("Keys"), writerPos);
                var entry = keys.getEntry(InputConstants.KEY_A);
                if (entry == null || !entry.getFirstAsItemStack().is(Items.CLOCK)
                        || !entry.getSecondAsItemStack().is(Items.DIAMOND)) {
                    throw new AssertionError("Link frequencies did not reach the server inventory");
                }
                pilot.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AllItems.LINKED_CONTROLLER));
            });
            context.waitFor(mc -> mc.player.getMainHandItem().is(AllItems.LINKED_CONTROLLER));
            context.runOnClient(GameplayParityClientTest::copyController);
            context.waitTicks(10);
            world.getServer().runOnServer(server -> {
                var writer = (LinkedTypewriterBlockEntity) server.overworld().getBlockEntity(writerPos);
                if (writer.getTypewriterEntries().getSize() != 1) {
                    throw new AssertionError("Controller did not copy to the server typewriter");
                }
            });
            var deck = context.computeOnClient(GameplayParityClientTest::outlineDeck);
            try {
                context.runOnClient(mc -> checkOutlines(mc, deck));
                context.waitTicks(4);
            } finally {
                context.runOnClient(mc -> SubLevelContainer.getContainer(mc.level)
                        .removeSubLevel(deck, SubLevelRemovalReason.REMOVED));
            }
        }
    }

    private static void freeze(Minecraft mc) {
        var player = mc.player;
        var plots = SubLevelContainer.getContainer(mc.level);
        var deck = (ClientSubLevel) plots.allocateNewSubLevel(new Pose3d());
        var freeze = (PlayerFreezeExtension) player;
        var start = player.position();
        var target = start.add(0, 3, 0);
        var originalInput = player.input.keyPresses;
        var lastSent = player.getLastSentInput();
        var changed = new Input(!lastSent.forward(), false, false, false, false, false, false);
        try {
            var center = deck.getPlot().getCenterBlock();
            deck.logicalPose().position().set(target.x, target.y, target.z);
            deck.logicalPose().rotationPoint().set(center.getX(), center.getY(), center.getZ());
            deck.updateLastPose();
            freeze.sable$freezeTo(deck.getUniqueId(), new Vector3d(center.getX(), center.getY(), center.getZ()));
            player.setDeltaMovement(0, -0.5, 0);
            int ticks = player.tickCount;
            player.tick();
            if (player.tickCount != ticks || !player.position().equals(start)
                    || !deck.getUniqueId().equals(freeze.sable$getFrozenToSubLevel())) {
                throw new AssertionError("Player ticked before deck finalized");
            }
            player.input.keyPresses = changed;
            for (int i = 0; i < 165; ++i) player.sendChanges();
            if (!player.getLastSentInput().equals(lastSent) || freeze.sable$getFrozenToSubLevel() == null) {
                throw new AssertionError("Movement sync advanced while waiting for the deck");
            }
            player.setDeltaMovement(Vec3.ZERO);
            deck.setFinalized();
            player.tick();
            if (freeze.sable$getFrozenToSubLevel() != null || player.position().distanceTo(target) > 0.1) {
                throw new AssertionError("Player did not rejoin deck at " + target + ": " + player.position());
            }
            // The synthetic deck only exists on this client. Resume in world coordinates.
            ((EntityMovementExtension) player).sable$setTrackingSubLevel(null);
            player.setPos(start);
            player.input.keyPresses = changed;
            player.sendChanges();
            if (!player.getLastSentInput().equals(changed)) {
                throw new AssertionError("Movement sync did not resume on deck finalization");
            }
        } finally {
            player.input.keyPresses = originalInput;
            freeze.sable$freezeTo(null, null);
            ((EntityMovementExtension) player).sable$setTrackingSubLevel(null);
            player.setPos(start);
            player.setDeltaMovement(Vec3.ZERO);
            plots.removeSubLevel(deck, SubLevelRemovalReason.REMOVED);
        }
    }

    private static void hold(Minecraft mc) {
        var player = mc.player;
        var original = player.input.keyPresses;
        try {
            player.input.keyPresses = new Input(true, false, false, false, false, true, false);
            HoldInteractionManager.start(new BlockHoldInteraction() {
                @Override public int getCrouchBlockingTicks() { return 1; }
            });
            HoldInteractionManager.tick(mc.level, player);
            player.sendChanges();
            if (player.isShiftKeyDown() || player.getLastSentInput().shift()
                    || !player.getLastSentInput().forward() || !HoldInteractionManager.unblockedShift()) {
                throw new AssertionError("Cockpit Shift leaked to crouch or control input was lost");
            }
            HoldInteractionManager.stop();
            HoldInteractionManager.tick(mc.level, player);
            player.sendChanges();
            if (!player.isShiftKeyDown() || !player.getLastSentInput().shift()) {
                throw new AssertionError("Shift did not resume after release");
            }
            var pos = player.blockPosition().east().above();
            var before = mc.level.getBlockState(pos);
            var wheel = dev.simulated_team.simulated.index.SimClickInteractions.STEERING_WHEEL_MANAGER;
            try {
                mc.level.setBlockAndUpdate(pos, SimBlocks.STEERING_WHEEL.getDefaultState());
                wheel.startHold(mc.level, player, pos);
                mc.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                HoldInteractionManager.tick(mc.level, player);
                if (wheel.isActive() || wheel.getInteractionPos() != null || !player.isShiftKeyDown()) {
                    throw new AssertionError("Broken steering wheel retained Shift");
                }
                HoldInteractionManager.start(new BlockHoldInteraction() {
                    @Override public int getCrouchBlockingTicks() { return 6; }
                    @Override public void stop() { throw new AssertionError("Disconnect sent release"); }
                });
                HoldInteractionManager.tick(mc.level, player);
                HoldInteractionManager.reset();
                if (HoldInteractionManager.isActive() || !player.isShiftKeyDown()) {
                    throw new AssertionError("Disconnect retained cockpit input");
                }
            } finally {
                mc.level.setBlockAndUpdate(pos, before);
            }
        } finally {
            HoldInteractionManager.reset();
            player.input.keyPresses = original;
            HoldInteractionManager.tick(mc.level, player);
            player.sendChanges();
        }
    }

    private static void compass(Minecraft mc) {
        var id = UUID.randomUUID();
        var positions = ClientLodestonePositions.clientPositions.get(mc.level).CLIENT_LODESTONE_MAP;
        var angle = new CompassAngleState(false, CompassAngleState.CompassTarget.LODESTONE);
        var origin = mc.player.blockPosition();
        var tracked = Items.COMPASS.getDefaultInstance();
        tracked.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(
                Optional.of(GlobalPos.of(mc.level.dimension(), origin.north(40))), true));
        tracked.set(SimDataComponents.LODESTONE_COMPASS_SUBLEVEL_TRACKER, id);
        var codec = UpdateClientLodestonePositionPacket.STREAM_CODEC;
        var buffer = io.netty.buffer.Unpooled.buffer();
        try {
            for (var pos : List.of(origin.east(40), origin.west(40))) {
                codec.encode(buffer, new UpdateClientLodestonePositionPacket(
                        mc.level.dimension(), id, Optional.of(pos)));
                codec.decode(buffer).applyTo(mc.level);
                var control = Items.COMPASS.getDefaultInstance();
                control.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(
                        Optional.of(GlobalPos.of(mc.level.dimension(), pos)), true));
                float expected = angle.get(control, mc.level, mc.player, 0);
                float actual = angle.get(tracked, mc.level, mc.player, 0);
                if (expected != actual) {
                    throw new AssertionError("Moving lodestone at " + pos + ": expected " + expected + ", got " + actual);
                }
            }
            codec.encode(buffer, new UpdateClientLodestonePositionPacket(
                    net.minecraft.world.level.Level.NETHER, id, Optional.empty()));
            codec.decode(buffer).applyTo(mc.level);
            if (!origin.west(40).equals(positions.get(id))) {
                throw new AssertionError("Cross-dimension invalidation removed the live target");
            }
            codec.encode(buffer, new UpdateClientLodestonePositionPacket(
                    mc.level.dimension(), id, Optional.empty()));
            codec.decode(buffer).applyTo(mc.level);
            // Only a spinning needle uses the item seed as a rotation offset.
            var spinning = new CompassAngleState(true, CompassAngleState.CompassTarget.LODESTONE);
            if (positions.containsKey(id) || spinning.get(tracked, mc.level, mc.player, 0) == spinning.get(tracked, mc.level, mc.player, 1)) {
                throw new AssertionError("Compass stayed locked after lodestone removal");
            }
            var table = new dev.simulated_team.simulated.content.blocks.nav_table.NavTableBlockEntity(
                    dev.simulated_team.simulated.index.SimBlockEntityTypes.NAVIGATION_TABLE.get(), origin,
                    SimBlocks.NAVIGATION_TABLE.get().defaultBlockState());
            table.setLevel(mc.level);
            var target = new dev.simulated_team.simulated.content.navigation_targets.CompassNavigationTarget();
            if (target.getTarget(table, tracked) != null || target.getTarget(table, Items.COMPASS.getDefaultInstance()) == null) {
                throw new AssertionError("Only an untracked compass should target spawn");
            }
        } finally {
            buffer.release();
            positions.remove(id);
        }
    }

    private static void water(Minecraft mc) {
        var level = mc.level;
        var camera = mc.gameRenderer.mainCamera();
        var pos = camera.blockPosition().immutable();
        var original = level.getBlockState(pos);
        var above = level.getBlockState(pos.above());
        var regions = WaterOcclusionContainer.getContainer(level);
        if (regions == null) throw new AssertionError("No client water occlusion container");
        try {
            level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.WATER.defaultBlockState());
            var cabin = regions.addRegion(BoundedBitVolume3i.fromBlocks(Set.of(pos)));
            try {
                if (camera.getFluidInCamera() != FogType.NONE) throw new AssertionError("Underwater fog in cabin");
            } finally {
                regions.removeRegion(cabin);
            }
            if (camera.getFluidInCamera() != FogType.WATER) throw new AssertionError("No fog after flooding");
        } finally {
            level.setBlockAndUpdate(pos, original);
            level.setBlockAndUpdate(pos.above(), above);
        }
    }

    private static void type(Minecraft mc) {
        var player = mc.player;
        var level = mc.level;
        var hand = InteractionHand.OFF_HAND;
        var original = player.getItemInHand(hand);
        var pos = player.blockPosition().east(2).above(2);
        var state = level.getBlockState(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        try {
            level.setBlockAndUpdate(pos, AllBlocks.REDSTONE_LINK.defaultBlockState());
            var entity = (com.zurrtum.create.content.redstone.link.RedstoneLinkBlockEntity) level.getBlockEntity(pos);
            entity.addBehavioursDeferred(new java.util.ArrayList<>());
            var link = ((RedstoneLinkBlockEntityAccessor) entity).getLink();
            link.frequencyFirst = Frequency.of(new ItemStack(Items.CLOCK));
            link.frequencyLast = Frequency.of(new ItemStack(Items.DIAMOND));
            var stack = new ItemStack(SimBlocks.LINKED_TYPEWRITER.get());
            player.setItemInHand(hand, stack);
            stack.useOn(new UseOnContext(player, hand, hit));
            player.setItemInHand(hand, stack.copy());
            LinkedTypewriterInteractionHandler.tick();
            if (LinkedTypewriterInteractionHandler.getMode() != Mode.IDLE) {
                throw new AssertionError("Switching to an identical typewriter must cancel binding");
            }
            player.setItemInHand(hand, stack);
            stack.useOn(new UseOnContext(player, hand, hit));
            stack.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Changed"));
            LinkedTypewriterInteractionHandler.tick();
            if (LinkedTypewriterInteractionHandler.getMode() != Mode.IDLE) {
                throw new AssertionError("Changing the bound stack must cancel binding");
            }
            stack.useOn(new UseOnContext(player, hand, hit));
            LinkedTypewriterInteractionHandler.tick();
            SimulatedCommonClientEvents.onAfterKeyPress(InputConstants.KEY_A, 0, InputConstants.RELEASE, 0);
            if (LinkedTypewriterInteractionHandler.getMode() != Mode.BINDING_FROM_ITEM) {
                throw new AssertionError("Releasing a movement key consumed typewriter binding");
            }
            mc.options.keyLeft.setDown(true);
            SimulatedCommonClientEvents.onAfterKeyPress(InputConstants.KEY_A, 0, InputConstants.PRESS, 0);
            if (mc.options.keyLeft.isDown() || LinkedTypewriterInteractionHandler.getMode() != Mode.IDLE) {
                throw new AssertionError("Binding did not consume keypress and leave binding mode");
            }
        } finally {
            mc.options.keyLeft.setDown(false);
            player.setItemInHand(hand, original);
            level.setBlockAndUpdate(pos, state);
            LinkedTypewriterInteractionHandler.setMode(Mode.IDLE);
        }
    }

    private static void copyController(Minecraft mc) {
        var player = mc.player;
        var hand = InteractionHand.MAIN_HAND;
        var level = mc.level;
        var pos = player.blockPosition().east(2).above(2);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var original = player.getItemInHand(hand);
        var state = level.getBlockState(pos);
        try {
            level.setBlockAndUpdate(pos, AllBlocks.REDSTONE_LINK.defaultBlockState());
            var controller = new ItemStack(AllItems.LINKED_CONTROLLER);
            controller.set(AllDataComponents.LINKED_CONTROLLER_ITEMS, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND))));
            player.setItemInHand(hand, controller);
            if (SimulatedCommonClientEvents.onRightClickBlock(player, hand, pos, hit) != null) {
                throw new AssertionError("Controller use on a link was intercepted");
            }
            level.setBlockAndUpdate(pos, SimBlocks.LINKED_TYPEWRITER.get().defaultBlockState());
            if (mc.gameMode.useItemOn(player, hand, hit) != InteractionResult.SUCCESS
                    || LinkedControllerClientHandler.MODE != LinkedControllerClientHandler.Mode.IDLE) {
                throw new AssertionError("Main-hand copy activated the linked controller instead");
            }
        } finally {
            mc.options.keyLeft.setDown(false);
            player.setItemInHand(hand, original);
            level.setBlockAndUpdate(pos, state);
            LinkedTypewriterInteractionHandler.setMode(Mode.IDLE);
        }
    }

    private static ClientSubLevel outlineDeck(Minecraft mc) {
        var plots = SubLevelContainer.getContainer(mc.level);
        var subLevel = (ClientSubLevel) plots.allocateNewSubLevel(new Pose3d());
        var center = subLevel.getPlot().getCenterBlock();
        var pose = subLevel.logicalPose();
        pose.position().set(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 4);
        pose.rotationPoint().set(center.getX(), center.getY(), center.getZ());
        pose.orientation().rotateY(0.7);
        subLevel.updateLastPose();
        pose.position().add(1, 0, 0);
        subLevel.getInterpolator().setFirstPoses(pose, subLevel.lastPose());
        subLevel.getPlot().setBoundingBox(new dev.ryanhcode.sable.companion.math.BoundingBox3i(center, center.east(4)));
        subLevel.forceUpdateBounds();
        subLevel.updateRenderData();
        subLevel.setFinalized();
        return subLevel;
    }

    private static void checkOutlines(Minecraft mc, ClientSubLevel subLevel) {
        var block = subLevel.getPlot().getCenterBlock();
        var start = Vec3.atCenterOf(block);
        var end = start.add(4, 0, 0);
        var pose = subLevel.renderPose();
        var world = pose.transformPosition(start);
        var terrain = world.add(0, 0, 5);
        var outliner = Outliner.getInstance();
        // Use real slots so the next frames also exercise the active GPU backend.
        outliner.showAABB("teto.glue", new AABB(block)).withFaceTexture(AllSpecialTextures.GLUE);
        outliner.showCluster("teto.cluster", List.of(block));
        outliner.showLine("teto.chain", start, end);
        outliner.showLine("teto.cross", start, terrain);
        checkOutline(mc, "teto.glue", world, 2);
        checkOutline(mc, "teto.cluster", world, 1);
        checkOutline(mc, "teto.chain", pose.transformPosition(start.add(2, 0, 0)), 1);
        checkOutline(mc, "teto.cross", world.add(0, 0, 2.5), 1);
        checkChainPreview(mc, subLevel, world);
    }

    private static void checkChainPreview(Minecraft mc, ClientSubLevel deck, Vec3 world) {
        var block = deck.getPlot().getCenterBlock();
        var chunk = deck.getPlot().getCenterChunk();
        SubLevelContainer.getContainer(mc.level).newPopulatedChunk(chunk, new net.minecraft.world.level.chunk.LevelChunk(mc.level, chunk));
        var terrain = mc.player.blockPosition().west(3).above();
        var originalState = mc.level.getBlockState(terrain);
        var originalHit = mc.hitResult;
        var originalItem = mc.player.getMainHandItem();
        try {
            mc.level.setBlockAndUpdate(terrain, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
            mc.level.setBlockAndUpdate(block, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN));
            var to = Vec3.atCenterOf(terrain);
            ChainConveyorConnectionHandler.onItemUsedOnBlock(mc.level, mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(to, Direction.UP, terrain, false));
            mc.hitResult = new BlockHitResult(Vec3.atCenterOf(block), Direction.UP, block, false);
            ChainConveyorConnectionHandler.clientTick(mc);
            var middle = world.lerp(to, 0.5);
            var normal = world.subtract(to).cross(new Vec3(0, 1, 0)).normalize().scale(0.875);
            checkOutline(mc, "chain_connect_line", middle.add(normal), 1);
            checkOutline(mc, "chain_connect_line_1", middle.subtract(normal), 1);
        } finally {
            mc.level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
            mc.level.setBlockAndUpdate(terrain, originalState);
            ChainConveyorConnectionHandler.clientTick(mc);
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, originalItem);
            mc.hitResult = originalHit;
        }
    }

    private static void checkOutline(Minecraft mc, String slot, Vec3 center, int batches) {
        var camera = center.add(2.25, 3.5, 6.125);
        var centers = new ArrayList<Vec3>();
        var vertices = new ArrayList<Vec3>();
        var sink = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("addVertex")) {
                        vertices.add(new Vec3((float) args[0], (float) args[1], (float) args[2]));
                    }
                    return proxy;
                });
        var collector = (SubmitNodeCollector) Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(),
                new Class<?>[]{SubmitNodeCollector.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("submitCustomGeometry")) throw new AssertionError(method);
                    vertices.clear();
                    var geometry = (SubmitNodeCollector.CustomGeometryRenderer) args[2];
                    geometry.render(((PoseStack) args[0]).last(), sink);
                    if (vertices.isEmpty()) throw new AssertionError(slot + " submitted empty geometry");
                    centers.add(vertices.stream().reduce(Vec3.ZERO, Vec3::add).scale(1d / vertices.size()));
                    return null;
                });
        var outline = Outliner.getInstance().getOutlines().get(slot).getOutline();
        outline.submit(mc, new PoseStack(), collector, camera, 1);
        var expected = center.subtract(camera);
        if (centers.size() != batches || !centers.stream().allMatch(v -> v.distanceTo(expected) < 0.001)) {
            throw new AssertionError(slot + " expected camera-relative center " + expected + ", got " + centers);
        }
    }
}
