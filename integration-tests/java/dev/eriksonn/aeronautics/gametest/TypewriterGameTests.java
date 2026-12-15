package dev.eriksonn.aeronautics.gametest;

import com.mojang.authlib.GameProfile;
import com.zurrtum.create.Create;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterBlockEntity;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterEntries;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterEntries.KeyboardEntry;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.network.packets.linked_typewriter.TypewriterKeySavePacket;
import foundry.veil.api.network.handler.ServerPacketContext;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;

public final class TypewriterGameTests {
    private static final int KEY = 65;

    @GameTest(maxTicks = 20)
    public void lastKeyEventWinsBetweenNetworkUpdates(GameTestHelper helper) {
        withPoweredKey(helper, (writer, receiver) -> {
            writer.releaseKey(KEY);
            writer.pressKey(KEY);
            writer.tick();
            receiver.check(helper, 15, "release then re-press");
            writer.releaseKey(KEY);
            writer.tick();
            receiver.check(helper, 0, "release");
            writer.pressKey(KEY);
            writer.releaseKey(KEY);
            writer.tick();
            receiver.check(helper, 0, "press then release");
        });
    }

    @GameTest(maxTicks = 20)
    public void clearUnregistersPoweredKey(GameTestHelper helper) {
        withPoweredKey(helper, (writer, receiver) -> {
            writer.getTypewriterEntries().clearAll();
            writer.tick();
            receiver.check(helper, 0, "clear");
            helper.assertTrue(writer.getTypewriterEntries().getSize() == 0, Component.literal("Clear retained bindings"));
        });
    }

    @GameTest(maxTicks = 20)
    public void clipboardPasteUnregistersPoweredKey(GameTestHelper helper) {
        withPoweredKey(helper, (writer, receiver) -> {
            var player = helper.makeMockPlayer(GameType.CREATIVE);
            var registries = helper.getLevel().registryAccess();
            var clipboard = new CompoundTag();
            writer.writeToClipboard(registries, clipboard, Direction.UP);
            writer.readFromClipboard(registries, clipboard, player, Direction.UP, true);
            writer.tick();
            receiver.check(helper, 15, "paste preview");
            writer.readFromClipboard(registries, clipboard, player, Direction.UP, false);
            writer.tick();
            receiver.check(helper, 0, "paste");
            writer.pressKey(KEY);
            writer.tick();
            receiver.check(helper, 15, "press pasted binding");
        });
    }

    @GameTest(maxTicks = 20)
    public void controllerMergesOnlyBoundControlsAndEditorStillReplaces(GameTestHelper helper) {
        withPoweredKey(helper, (writer, receiver) -> {
            var entries = writer.getTypewriterEntries();
            var pos = writer.getBlockPos();
            var context = packetContext(helper, pos);
            var unrelated = KeyboardEntry.createFromCodec(new ItemStack(Items.GOLD_INGOT), ItemStack.EMPTY, 66);
            entries.setKey(66, unrelated);
            var blank = KeyboardEntry.createFromCodec(ItemStack.EMPTY, ItemStack.EMPTY, KEY);
            var unused = KeyboardEntry.createFromCodec(ItemStack.EMPTY, ItemStack.EMPTY, 67);
            var bound = KeyboardEntry.createFromCodec(ItemStack.EMPTY, new ItemStack(Items.DIAMOND), 68);
            new TypewriterKeySavePacket(Map.of(KEY, blank, 67, unused, 68, bound), pos, false).handle(context);
            writer.tick();
            receiver.check(helper, 15, "blank controller slot over powered key");
            helper.assertTrue(entries.getEntry(66) == unrelated && entries.getEntry(67) == null
                    && entries.getEntry(68) == bound && pos.equals(bound.getLocation()),
                    Component.literal("Controller must preserve unrelated keys and import only populated slots"));

            var replacement = KeyboardEntry.createFromCodec(new ItemStack(Items.EMERALD), ItemStack.EMPTY, KEY);
            new TypewriterKeySavePacket(Map.of(KEY, replacement), pos, false).handle(context);
            writer.tick();
            receiver.check(helper, 0, "controller replacement");
            helper.assertTrue(entries.getEntry(KEY) == replacement, Component.literal("Controller did not replace key"));
            new TypewriterKeySavePacket(new LinkedTypewriterEntries(), pos, false).handle(context);
            helper.assertTrue(entries.getSize() == 0, Component.literal("Editor deletion was merged instead of saved"));
        });
    }

    private static void withPoweredKey(GameTestHelper helper,
            java.util.function.BiConsumer<LinkedTypewriterBlockEntity, Receiver> test) {
        var relative = new BlockPos(2, 1, 2);
        helper.setBlock(relative, SimBlocks.LINKED_TYPEWRITER.get().defaultBlockState());
        var pos = helper.absolutePos(relative);
        var level = helper.getLevel();
        var writer = (LinkedTypewriterBlockEntity) level.getBlockEntity(pos);
        var key = KeyboardEntry.createFromCodec(new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.CLOCK), KEY);
        key.setLocation(pos);
        writer.getTypewriterEntries().setKey(KEY, key);
        var receiver = new Receiver(key);
        var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
        network.addToNetwork(level, receiver);
        try {
            writer.pressKey(KEY);
            writer.tick();
            receiver.check(helper, 15, "initial press");
            test.accept(writer, receiver);
        } finally {
            writer.getTypewriterEntries().deactivateAll();
            writer.getTypewriterEntries().updateNetworks(level);
            network.removeFromNetwork(level, key);
            network.removeFromNetwork(level, receiver);
        }
        helper.succeed();
    }

    private static final class Receiver extends KeyboardEntry {
        private final KeyboardEntry original;
        private int signal;

        Receiver(KeyboardEntry key) {
            super(key.getFirst(), key.getSecond(), -1, key.getLocation().above());
            original = key;
        }

        @Override public boolean isAlive() { return true; }
        @Override public boolean isListening() { return true; }
        @Override public int getTransmittedStrength() { return 0; }
        @Override public void setReceivedStrength(int strength) { signal = strength; }

        void check(GameTestHelper helper, int expected, String action) {
            if (expected == 0) {
                var links = Create.REDSTONE_LINK_NETWORK_HANDLER.networksIn(helper.getLevel()).get(getNetworkKey());
                helper.assertTrue(links == null || !links.contains(original), Component.literal(action + ": stale transmitter"));
            }
            helper.assertTrue(signal == expected, Component.literal(action + ": expected " + expected + ", got " + signal));
        }
    }

    private static ServerPacketContext packetContext(GameTestHelper helper, BlockPos pos) {
        var profile = new GameProfile(UUID.randomUUID(), "typewriter_test");
        var player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
                CommonListenerCookie.createInitial(profile, false).clientInformation());
        player.setPos(Vec3.atCenterOf(pos));
        return new ServerPacketContext() {
            @Override public ServerPlayer player() { return player; }
            @Override public Packet<?> createPacket(CustomPacketPayload payload) { throw new AssertionError(payload); }
            @Override public void sendPacket(Packet<?> packet, PacketSendListener callback) { throw new AssertionError(packet); }
            @Override public void disconnect(Component reason) { throw new AssertionError(reason); }
        };
    }
}
