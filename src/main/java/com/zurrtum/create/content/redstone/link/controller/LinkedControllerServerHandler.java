package com.zurrtum.create.content.redstone.link.controller;

import com.zurrtum.create.AllAdvancements;
import com.zurrtum.create.Create;
import com.zurrtum.create.catnip.data.Couple;
import com.zurrtum.create.catnip.data.WorldAttached;
import com.zurrtum.create.content.redstone.link.IRedstoneLinkable;
import com.zurrtum.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.zurrtum.create.content.redstone.link.ServerLinkBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.LevelAccessor;

import java.util.*;

public class LinkedControllerServerHandler {

    public static WorldAttached<Map<UUID, Collection<ManualFrequencyEntry>>> receivedInputs = new WorldAttached<>($ -> new HashMap<>());
    static final int TIMEOUT = 30;

    public static void tick(LevelAccessor world) {
        Map<UUID, Collection<ManualFrequencyEntry>> map = receivedInputs.get(world);
        for (Iterator<Map.Entry<UUID, Collection<ManualFrequencyEntry>>> iterator = map.entrySet()
            .iterator(); iterator.hasNext(); ) {

            Map.Entry<UUID, Collection<ManualFrequencyEntry>> entry = iterator.next();
            Collection<ManualFrequencyEntry> list = entry.getValue();

            for (Iterator<ManualFrequencyEntry> entryIterator = list.iterator(); entryIterator.hasNext(); ) {
                ManualFrequencyEntry manualFrequencyEntry = entryIterator.next();
                manualFrequencyEntry.remainingTicks--;
                if (!manualFrequencyEntry.isAlive()) {
                    Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(world, manualFrequencyEntry);
                    entryIterator.remove();
                }
            }

            if (list.isEmpty()) {
                iterator.remove();
            }
        }
    }

    public static void releaseAll(ServerPlayer player) {
        var level = player.level();
        var entries = receivedInputs.get(level).remove(player.getUUID());
        if (entries != null) {
            entries.forEach(entry -> Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, entry));
        }
    }

    public static void receivePressed(
        LevelAccessor world,
        BlockPos pos,
        UUID uniqueID,
        List<Couple<Frequency>> collect,
        boolean pressed
    ) {
        Map<UUID, Collection<ManualFrequencyEntry>> map = receivedInputs.get(world);
        if (!pressed) {
            var entries = map.get(uniqueID);
            if (entries == null) return;
            for (var iterator = entries.iterator(); iterator.hasNext(); ) {
                var entry = iterator.next();
                if (collect.contains(entry.getNetworkKey())) {
                    iterator.remove();
                    Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(world, entry);
                }
            }
            if (entries.isEmpty()) map.remove(uniqueID);
            return;
        }

        Collection<ManualFrequencyEntry> list = map.computeIfAbsent(uniqueID, $ -> new ArrayList<>());
        WithNext:
        for (Couple<Frequency> activated : collect) {
            for (ManualFrequencyEntry entry : list) {
                if (entry.getNetworkKey().equals(activated)) {
                    entry.updatePosition(pos);
                    continue WithNext;
                }
            }

            ManualFrequencyEntry entry = new ManualFrequencyEntry(pos, activated);
            Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(world, entry);
            list.add(entry);

            for (IRedstoneLinkable linkable : Create.REDSTONE_LINK_NETWORK_HANDLER.getNetworkOf(world, entry)) {
                if (linkable instanceof ServerLinkBehaviour lb && lb.isListening()) {
                    if (world.getPlayerByUUID(uniqueID) instanceof ServerPlayer player) {
                        AllAdvancements.LINKED_CONTROLLER.trigger(player);
                    }
                }
            }
        }
    }

    // Network membership is by identity, not by the shared frequency or mutable countdown.
    public static final class ManualFrequencyEntry implements IRedstoneLinkable {

        private final Couple<Frequency> frequency;
        // Cache the last observed range, not the last packet position. Several keepalives can
        // arrive between observations, and a receiver can move independently on a plot.
        private final Set<IRedstoneLinkable> reached = Collections.newSetFromMap(new WeakHashMap<>());
        private BlockPos pos;
        private int remainingTicks = TIMEOUT;

        public ManualFrequencyEntry(BlockPos pos, Couple<Frequency> frequency) {
            this.frequency = frequency;
            this.pos = pos;
        }

        public void observeReceiver(IRedstoneLinkable receiver, boolean reachable) {
            if (reachable) reached.add(receiver);
            else reached.remove(receiver);
        }

        public boolean previouslyReached(IRedstoneLinkable receiver) {
            return reached.contains(receiver);
        }

        public void updatePosition(BlockPos pos) {
            this.pos = pos;
            remainingTicks = TIMEOUT;
        }

        @Override
        public int getTransmittedStrength() {
            return isAlive() ? 15 : 0;
        }

        @Override
        public boolean isAlive() {
            return remainingTicks > 0;
        }

        @Override
        public BlockPos getLocation() {
            return pos;
        }

        @Override
        public void setReceivedStrength(int power) {
        }

        @Override
        public boolean isListening() {
            return false;
        }

        @Override
        public Couple<Frequency> getNetworkKey() {
            return frequency;
        }

    }

}
