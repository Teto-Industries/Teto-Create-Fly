package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterBlockEntity;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterEntries.KeyboardEntry;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.network.packets.linked_typewriter.TypewriterSaveKeyToItemPacket;
import foundry.veil.api.network.handler.ServerPacketContext;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.world.level.chunk.LevelChunk;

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
    public void submergedCabinFloodsOnBreach(final GameTestHelper helper) {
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
            final var hatch = plot.above().east();
            for (boolean open : new boolean[]{false, true, false}) {
                level.setBlockAndUpdate(hatch, (open ? Blocks.AIR : Blocks.STONE).defaultBlockState());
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
            for (var entry : new KeyboardEntry[]{
                    KeyboardEntry.createFromCodec(new ItemStack(Items.EMERALD), ItemStack.EMPTY, 65),
                    KeyboardEntry.createFromCodec(ItemStack.EMPTY, new ItemStack(Items.GOLD_INGOT), 66),
                    KeyboardEntry.createFromCodec(new ItemStack(Items.CLOCK), new ItemStack(Items.DIAMOND), 65)}) {
                new TypewriterSaveKeyToItemPacket(InteractionHand.OFF_HAND, entry).handle(context);
            }
            var data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
            helper.assertTrue(data != null && data.copyTagWithoutId().getListOrEmpty("Keys").size() == 2,
                    Component.literal("Rebinding must replace, not append"));
            checkTypewriterPlacement(helper, helper.makeMockPlayer(GameType.SURVIVAL), stack.copy(), "item binding");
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
                && b.getFirstAsItemStack().isEmpty() && b.getSecondAsItemStack().is(Items.GOLD_INGOT),
                Component.literal(source + ": missing or mislocated bindings"));
        level.destroyBlock(pos, false);
    }
}
