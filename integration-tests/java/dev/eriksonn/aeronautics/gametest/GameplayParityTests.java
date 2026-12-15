package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.offroad.Offroad;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.index.OffroadBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterBlockEntity;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterEntries.KeyboardEntry;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.network.packets.linked_typewriter.TypewriterSaveKeyToItemPacket;
import foundry.veil.api.network.handler.ServerPacketContext;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.List;

public final class GameplayParityTests {
    @GameTest
    public void thunderRollSkipsPlotChunks(GameTestHelper helper) {
        var level = helper.getLevel();
        var plots = SubLevelContainer.getContainer(level);
        var origin = plots.getOrigin();
        var plot = new ChunkPos(origin.x << plots.getLogPlotSize(), origin.y << plots.getLogPlotSize());
        var storage = new LevelChunk(level, plot);
        var terrain = (LevelChunk) level.getChunk(helper.absolutePos(net.minecraft.core.BlockPos.ZERO));
        float rain = level.getRainLevel(1);
        level.setRainLevel(1);
        float thunder = level.getThunderLevel(1);
        var random = level.getRandom();
        long resume = random.nextLong();
        try {
            level.setThunderLevel(1);
            // Detect the 1/100000 lightning roll directly rather than waiting for a strike.
            random.setSeed(42);
            int first = random.nextInt();
            random.setSeed(42);
            level.tickThunder(storage);
            if (random.nextInt() != first) throw helper.assertionException("Plot rolled for lightning");
            random.setSeed(42);
            level.tickThunder(terrain);
            if (random.nextInt() == first) throw helper.assertionException("Terrain skipped lightning");
        } finally {
            random.setSeed(resume);
            level.setThunderLevel(thunder);
            level.setRainLevel(rain);
        }
        helper.succeed();
    }

    @GameTest
    public void submergedCabinFloodsOnBreach(final GameTestHelper helper) throws ReflectiveOperationException {
        final var level = helper.getLevel();
        final var floor = helper.absolutePos(new BlockPos(2, 1, 2));
        var shell = new java.util.ArrayList<BlockPos>();
        for (var pos : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 3, 1))) {
            if (!pos.equals(floor.above()) && !pos.equals(floor.above(2))) {
                shell.add(pos.immutable());
                level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
            }
        }
        var body = SubLevelAssemblyHelper.assembleBlocks(level, floor, shell,
                new BoundingBox3i(floor.offset(-1, 0, -1), floor.offset(1, 3, 1)));
        try {
            var plot = body.getPlot().getCenterBlock();
            body.updateBoundingBox();
            for (var pos : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 3, 1))) {
                level.setBlock(pos.immutable(), Blocks.WATER.defaultBlockState(), 2);
            }
            final var passenger = new ArmorStand(level, floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
            final var hatch = plot.above(3);
            final var lamp = plot.above().east();
            final var regions = WaterOcclusionContainer.getContainer(level);
            level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(), 2);
            // Replacing a wall shifts the center of mass. Sample the same plot cell throughout.
            final var sample = net.minecraft.world.phys.Vec3.atCenterOf(plot.above());
            if (!regions.isOccluded(body.logicalPose().transformPosition(sample))) throw helper.assertionException("Lamp leaked");
            var field = WaterOcclusionContainer.class.getDeclaredField("cabins");
            field.setAccessible(true);
            var cache = (java.util.Map<?, ?>) field.get(regions);
            var original = cache.get(body);
            level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(BlockStateProperties.LIT, true), 2);
            if (original == null || cache.get(body) != original || !regions.isOccluded(body.logicalPose().transformPosition(sample))) {
                throw helper.assertionException("Lamp toggle invalidated the cabin");
            }
            for (var block : List.of(Blocks.OAK_FENCE, Blocks.STONE_SLAB, Blocks.COPPER_GRATE.asList().getFirst())) {
                level.setBlock(lamp, block.defaultBlockState(), 2);
                if (regions.isOccluded(body.logicalPose().transformPosition(sample))) {
                    throw helper.assertionException("Permeable wall sealed the cabin: " + block);
                }
            }
            level.setBlock(lamp, Blocks.STONE.defaultBlockState(), 2);
            for (boolean open : new boolean[]{false, true, false}) {
                level.setBlockAndUpdate(hatch, Blocks.OAK_TRAPDOOR.defaultBlockState()
                        .setValue(BlockStateProperties.OPEN, open));
                passenger.setPos(body.logicalPose().transformPosition(sample));
                // Vanilla remembers the previous eye sample for isUnderWater().
                passenger.baseTick();
                passenger.baseTick();
                if (passenger.isInWater() != open || passenger.isUnderWater() != open) {
                    throw helper.assertionException("Cabin hatch open=" + open + ", wet=" + passenger.isInWater()
                            + ", submerged=" + passenger.isUnderWater());
                }
            }
        } finally {
            body.markRemoved();
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 20, skyAccess = true)
    public void smallTireFollowsAxleAndTread(final GameTestHelper helper) {
        final BlockPos mount = new BlockPos(1, 3, 2);
        helper.setBlock(mount, OffroadBlocks.WHEEL_MOUNT.getDefaultState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        final BlockPos source = helper.absolutePos(mount);
        final ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(helper.getLevel(), source,
                List.of(source), new BoundingBox3i(source, source));
        try {
            final var wheel = (WheelMountBlockEntity) helper.getLevel().getBlockEntity(body.getPlot().getCenterBlock());
            wheel.getInventory().setItem(0, BuiltInRegistries.ITEM.getOptional(Offroad.path("small_tire"))
                    .orElseThrow().getDefaultInstance());
            wheel.setSpeed(64);
            // Shift the visible axle just over a lateral edge, leaving the mount's neighbor behind it.
            final var pose = body.logicalPose();
            pose.position().add(0.25, 0, 0.375);
            SubLevelPhysicsSystem.get(helper.getLevel()).getPipeline().teleport(body, pose.position(), pose.orientation());
            body.updateLastPose();
            body.updateBoundingBox();
            final BlockPos tread = mount.east(2).below();
            helper.setBlock(tread.west(), Blocks.STONE);
            helper.setBlock(tread.below(), Blocks.STONE);
            checkWheelDistance(helper, body, wheel, 1.5, "Suspension rode on an inboard ledge");
            helper.setBlock(tread, Blocks.STONE_SLAB);
            helper.setBlock(tread.north(), Blocks.STONE_SLAB);
            helper.setBlock(tread.south(), Blocks.STONE_SLAB);
            checkWheelDistance(helper, body, wheel, 1.0, "Incorrect flat-road suspension");
            // The north face is 0.875 away, outside a small tire's 0.75 radius.
            helper.setBlock(tread.north(), Blocks.STONE);
            checkWheelDistance(helper, body, wheel, 1.0, "Wheel climbed a distant obstacle");
            // Each shoulder is 0.6 from center; its vertical reach is sqrt(.75² - .6²) = .45.
            helper.setBlock(tread.south(), Blocks.STONE);
            checkWheelDistance(helper, body, wheel, 0.8, "Wheel hovered over a bump");
        } finally {
            body.markRemoved();
        }
        helper.succeed();
    }

    private static void checkWheelDistance(final GameTestHelper helper, final ServerSubLevel body,
                                           final WheelMountBlockEntity wheel, final double expected, final String reason) {
        wheel.sable$physicsTick(body, RigidBodyHandle.of(body), 0.01);
        WheelMountBlockEntity.applyAllBatchedForces(helper.getLevel(), 0.01);
        final double actual = wheel.getLerpedExtension(1);
        helper.assertTrue(Math.abs(actual - expected) < 1e-5,
                Component.literal(reason + ": expected " + expected + ", got " + actual));
    }

    @GameTest
    public void typewriterDropAndClonePreserveBindings(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        var block = SimBlocks.LINKED_TYPEWRITER.get();
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var writer = (LinkedTypewriterBlockEntity) level.getBlockEntity(pos);
        writer.getTypewriterEntries().setKey(65, KeyboardEntry.createFromCodec(new ItemStack(Items.CLOCK), new ItemStack(Items.DIAMOND), 65));
        writer.getTypewriterEntries().setKey(66, KeyboardEntry.createFromCodec(ItemStack.EMPTY, new ItemStack(Items.GOLD_INGOT), 66));
        var named = new ItemStack(block);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Bridge"));
        writer.applyComponentsFromItemStack(named);
        var clone = block.getCloneItemStack(level, pos, state, false);
        var drops = Block.getDrops(state, level, pos, writer);
        level.destroyBlock(pos, false);
        helper.assertTrue(drops.size() == 1, Component.literal("Expected one typewriter drop"));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        checkTypewriterPlacement(helper, player, clone, "pick block");
        checkTypewriterPlacement(helper, player, drops.getFirst(), "break");
        helper.succeed();
    }

    @GameTest
    public void typewriterItemBindingSurvivesPlacement(GameTestHelper helper) {
        var pilot = helper.makeMockServerPlayerInLevel();
        try {
            var context = new ServerPacketContext() {
                @Override public ServerPlayer player() { return pilot; }
                @Override public Packet<?> createPacket(CustomPacketPayload payload) { throw new AssertionError(payload); }
                @Override public void sendPacket(Packet<?> packet, PacketSendListener callback) { throw new AssertionError(packet); }
                @Override public void disconnect(Component reason) { throw new AssertionError(reason); }
            };
            var stack = new ItemStack(SimBlocks.LINKED_TYPEWRITER.get());
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Bridge"));
            pilot.setItemInHand(InteractionHand.OFF_HAND, stack);
            var clock = new ItemStack(Items.CLOCK, 32);
            clock.set(DataComponents.CUSTOM_NAME, Component.literal("Do not store"));
            for (var entry : new KeyboardEntry[]{
                    KeyboardEntry.createFromCodec(new ItemStack(Items.EMERALD), ItemStack.EMPTY, 65),
                    KeyboardEntry.createFromCodec(ItemStack.EMPTY, new ItemStack(Items.GOLD_INGOT), 66),
                    KeyboardEntry.createFromCodec(clock, new ItemStack(Items.DIAMOND), 65)}) {
                new TypewriterSaveKeyToItemPacket(InteractionHand.OFF_HAND, entry).handle(context);
            }
            var data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
            helper.assertTrue(data != null && data.copyTagWithoutId().getListOrEmpty("Keys").size() == 2,
                    Component.literal("Rebinding must replace, not append"));
            checkTypewriterPlacement(helper, helper.makeMockPlayer(GameType.SURVIVAL), stack.copy(), "item binding");

            for (int key : new int[]{-1, 0, 3, 41, 232, 256, 349, Integer.MAX_VALUE}) {
                new TypewriterSaveKeyToItemPacket(InteractionHand.OFF_HAND,
                        KeyboardEntry.createFromCodec(clock, ItemStack.EMPTY, key)).handle(context);
                helper.assertTrue(stack.get(DataComponents.BLOCK_ENTITY_DATA) == data,
                        Component.literal("Invalid key accepted: " + key));
            }
            var packet = new TypewriterSaveKeyToItemPacket(InteractionHand.OFF_HAND,
                    KeyboardEntry.createFromCodec(clock, ItemStack.EMPTY, 67));
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), pilot.registryAccess());
            try {
                TypewriterSaveKeyToItemPacket.CODEC.encode(buf, packet);
                buf.setInt(0, 2);
                TypewriterSaveKeyToItemPacket.CODEC.decode(buf);
                throw new AssertionError("Invalid hand decoded");
            } catch (io.netty.handler.codec.DecoderException expected) {
                // Reject the hand before reading the rest of the payload.
            } finally {
                buf.release();
            }
            for (int count : new int[]{1, 129}) {
                var tag = data.copyTagWithoutId();
                var keys = new net.minecraft.nbt.ListTag();
                for (int i = 0; i < count; i++) {
                    keys.add(count == 1 ? net.minecraft.nbt.IntTag.valueOf(42) : tag.getListOrEmpty("Keys").getFirst());
                }
                tag.put("Keys", keys);
                var invalid = net.minecraft.world.item.component.TypedEntityData
                        .<net.minecraft.world.level.block.entity.BlockEntityType<?>>of(data.type(), tag);
                for (var target : new ItemStack[]{new ItemStack(Items.CHEST), stack}) {
                    target.set(DataComponents.BLOCK_ENTITY_DATA, invalid);
                    pilot.setItemInHand(InteractionHand.OFF_HAND, target);
                    packet.handle(context);
                    helper.assertTrue(target.get(DataComponents.BLOCK_ENTITY_DATA) == invalid,
                            Component.literal("Malformed or excessive bindings rewritten"));
                }
            }
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(pilot);
        }
        helper.succeed();
    }

    private static void checkTypewriterPlacement(GameTestHelper helper, Player player, ItemStack stack, String source) {
        var relative = new BlockPos(1, 1, 1);
        var pos = helper.absolutePos(relative);
        var level = helper.getLevel();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.placeAt(player, stack, relative.below(), Direction.UP);
        var writer = (LinkedTypewriterBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(writer != null && Component.literal("Bridge").equals(writer.components().get(DataComponents.CUSTOM_NAME)),
                Component.literal(source + ": missing typewriter or custom name"));
        var keys = writer.getTypewriterEntries();
        var a = keys.getEntry(65);
        var b = keys.getEntry(66);
        helper.assertTrue(keys.getSize() == 2 && a != null && b != null && pos.equals(a.getLocation()) && pos.equals(b.getLocation())
                && a.getFirstAsItemStack().is(Items.CLOCK) && a.getSecondAsItemStack().is(Items.DIAMOND)
                && a.getFirstAsItemStack().getCount() == 1 && !a.getFirstAsItemStack().has(DataComponents.CUSTOM_NAME)
                && b.getFirstAsItemStack().isEmpty() && b.getSecondAsItemStack().is(Items.GOLD_INGOT),
                Component.literal(source + ": missing or mislocated bindings"));
        level.destroyBlock(pos, false);
    }
}
