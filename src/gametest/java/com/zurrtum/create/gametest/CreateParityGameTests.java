package com.zurrtum.create.gametest;

import com.mojang.authlib.GameProfile;
import com.zurrtum.create.AllBlockTags;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.AllEntityTypes;
import com.zurrtum.create.AllItemTags;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.AllSynchedDatas;
import com.zurrtum.create.AllTrackMaterials;
import com.zurrtum.create.Create;
import com.zurrtum.create.api.behaviour.BlockEntityBehaviour;
import com.zurrtum.create.api.packager.InventoryIdentifier;
import com.zurrtum.create.catnip.data.Couple;
import com.zurrtum.create.catnip.math.BlockFace;
import com.zurrtum.create.content.contraptions.MountedStorageManager;
import com.zurrtum.create.content.contraptions.actors.harvester.HarvesterMovementBehaviour;
import com.zurrtum.create.content.contraptions.actors.plough.PloughMovementBehaviour;
import com.zurrtum.create.content.equipment.toolbox.ToolboxBlockEntity;
import com.zurrtum.create.content.equipment.toolbox.ToolboxMenu;
import com.zurrtum.create.content.fluids.DetachedPipeTest;
import com.zurrtum.create.content.fluids.FluidNetwork;
import com.zurrtum.create.content.fluids.OpenEndedPipe;
import com.zurrtum.create.content.fluids.drain.ItemDrainBlockEntity;
import com.zurrtum.create.content.fluids.spout.FillingBySpout;
import com.zurrtum.create.content.fluids.tank.FluidTankBlockEntity;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.kinetics.belt.transport.BeltInventory;
import com.zurrtum.create.content.kinetics.belt.transport.TransportedItemStack;
import com.zurrtum.create.content.kinetics.crank.HandCrankBlockEntity;
import com.zurrtum.create.content.kinetics.deployer.DeployerBlockEntity;
import com.zurrtum.create.content.kinetics.mechanicalArm.AllArmInteractionPointTypes;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.zurrtum.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.zurrtum.create.content.logistics.chute.ChuteBlockEntity;
import com.zurrtum.create.content.logistics.chute.SmartChuteBlockEntity;
import com.zurrtum.create.content.logistics.funnel.FunnelBlock;
import com.zurrtum.create.content.logistics.packagePort.postbox.PostboxBlock;
import com.zurrtum.create.content.processing.basin.BasinBlockEntity;
import com.zurrtum.create.content.redstone.link.controller.LecternControllerBlockEntity;
import com.zurrtum.create.content.redstone.thresholdSwitch.ThresholdSwitchBlockEntity;
import com.zurrtum.create.content.trains.GlobalRailwayManager;
import com.zurrtum.create.content.trains.entity.Carriage;
import com.zurrtum.create.content.trains.entity.CarriageBogey;
import com.zurrtum.create.content.trains.entity.CarriageContraptionEntity;
import com.zurrtum.create.content.trains.entity.Train;
import com.zurrtum.create.content.trains.graph.TrackEdge;
import com.zurrtum.create.content.trains.graph.TrackGraph;
import com.zurrtum.create.content.trains.graph.TrackGraphHelper;
import com.zurrtum.create.content.trains.graph.TrackGraphSync;
import com.zurrtum.create.content.trains.graph.TrackNodeLocation;
import com.zurrtum.create.content.trains.signal.EdgeGroupColor;
import com.zurrtum.create.content.trains.signal.SignalEdgeGroup;
import com.zurrtum.create.content.trains.track.BezierConnection;
import com.zurrtum.create.content.trains.track.TrackBlock;
import com.zurrtum.create.content.trains.track.TrackBlockEntity;
import com.zurrtum.create.foundation.InventoryVersion;
import com.zurrtum.create.foundation.blockEntity.behaviour.animatedContainer.AnimatedContainerBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.filtering.ServerFilteringBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.InvManipulationBehaviour;
import com.zurrtum.create.foundation.collision.CollisionList;
import com.zurrtum.create.foundation.collision.ContinuousOBBCollider;
import com.zurrtum.create.foundation.collision.Matrix3d;
import com.zurrtum.create.foundation.collision.OrientedBB;
import com.zurrtum.create.foundation.fluid.FluidHelper;
import com.zurrtum.create.foundation.item.ItemHelper.ExtractionCountMode;
import com.zurrtum.create.foundation.item.ItemHelper;
import com.zurrtum.create.foundation.recipe.ItemCopyingRecipe;
import com.zurrtum.create.infrastructure.component.BezierTrackPointLocation;
import com.zurrtum.create.infrastructure.config.AllConfigs;
import com.zurrtum.create.infrastructure.fluids.BucketFluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidInventory;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import com.zurrtum.create.infrastructure.packet.c2s.ConfigureThresholdSwitchPacket;
import com.zurrtum.create.infrastructure.packet.c2s.CurvedTrackDestroyPacket;
import com.zurrtum.create.infrastructure.packet.c2s.ToolboxEquipPacket;
import com.zurrtum.create.infrastructure.packet.c2s.TrainRelocationPacket;
import com.zurrtum.create.infrastructure.packet.s2c.ContraptionSeatMappingPacket;
import com.zurrtum.create.infrastructure.player.FakePlayerEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CreateParityGameTests {
    @GameTest
    public void toolboxReturnsBothPlayersItems(GameTestHelper helper) {
        checkSharedToolbox(helper, 10, 0, false);
    }

    @GameTest
    public void openToolboxCancelsBothRefills(GameTestHelper helper) {
        checkSharedToolbox(helper, 0, 64, true);
    }

    @GameTest
    public void openToolboxCancelsBothDeposits(GameTestHelper helper) {
        checkSharedToolbox(helper, 64, 0, true);
    }

    private static void checkSharedToolbox(GameTestHelper helper, int carried, int stored, boolean open) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.TOOLBOX.pick(DyeColor.BROWN).defaultBlockState());
        var box = (ToolboxBlockEntity) level.getBlockEntity(pos);
        box.inventory.filters.set(0, new ItemStack(Items.IRON_INGOT));
        if (stored > 0) box.inventory.setItem(0, new ItemStack(Items.IRON_INGOT, stored));
        var players = List.of(helper.makeMockServerPlayerInLevel(), helper.makeMockServerPlayerInLevel());
        try {
            for (var player : players) {
                player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                var inventory = player.getInventory();
                if (carried > 0) inventory.setItem(0, new ItemStack(Items.IRON_INGOT, carried));
                new ToolboxEquipPacket(pos, 0, 0).handle(player.connection);
                if (!AllSynchedDatas.TOOLBOX.get(player).contains("0")) {
                    throw helper.assertionException("Did not link shared toolbox");
                }
                if (open) player.containerMenu = new ToolboxMenu(1, inventory, box);
            }
            if (open) box.tick();
            else box.unequipTracked();
            for (var player : players) {
                if (AllSynchedDatas.TOOLBOX.get(player).contains("0")
                        || player.getInventory().getItem(0).getCount() != (open ? carried : 0)) {
                    throw helper.assertionException("Wrong link or hotbar after unlink");
                }
            }
            if (box.inventory.getItem(0).getCount() != (open ? stored : 2 * carried)) {
                throw helper.assertionException("Wrong shared toolbox balance");
            }
        } finally {
            for (var player : players) level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 80)
    public void meshedCogsReverseMotorSpeed(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var cog = AllBlocks.COGWHEEL.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        level.setBlockAndUpdate(pos, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        ((CreativeMotorBlockEntity) level.getBlockEntity(pos)).generatedSpeed.setValue(-256);
        level.setBlockAndUpdate(pos.above(), cog);
        level.setBlockAndUpdate(pos.above().east(), cog);
        var output = pos.above(2).east();
        level.setBlockAndUpdate(output, AllBlocks.SHAFT.defaultBlockState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        helper.runAfterDelay(20, () -> {
            var shaft = (KineticBlockEntity) level.getBlockEntity(output);
            if (shaft.getSpeed() != 256) {
                throw helper.assertionException("Expected +256 RPM after one gear mesh; got " + shaft.getSpeed());
            }
            level.removeBlock(pos, false);
        });
        helper.runAfterDelay(40, () -> {
            var shaft = (KineticBlockEntity) level.getBlockEntity(output);
            if (shaft.getSpeed() != 0 || shaft.hasSource()) {
                throw helper.assertionException("Disconnected shaft retained its source or speed");
            }
            level.setBlockAndUpdate(pos, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            ((CreativeMotorBlockEntity) level.getBlockEntity(pos)).generatedSpeed.setValue(64);
        });
        helper.runAfterDelay(60, () -> {
            var shaft = (KineticBlockEntity) level.getBlockEntity(output);
            if (shaft.getSpeed() != -64) {
                throw helper.assertionException("Reconnected shaft did not reverse to -64 RPM");
            }
            helper.succeed();
        });
    }

    @GameTest
    public void blockConfigurationRespectsPlayerReach(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.THRESHOLD_SWITCH.defaultBlockState());
        var threshold = (ThresholdSwitchBlockEntity) level.getBlockEntity(pos);
        var player = helper.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(pos.getX() + 26.5, pos.getY(), pos.getZ() + 0.5);
            var reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
            var packet = new ConfigureThresholdSwitchPacket(pos, 5, 10, false, false);
            int initial = threshold.onWhenAbove;
            reach.setBaseValue(4);
            packet.handle(player.connection);
            if (threshold.onWhenAbove != initial) {
                throw helper.assertionException("Out-of-range configuration changed the switch");
            }
            reach.setBaseValue(8);
            packet.handle(player.connection);
            if (threshold.onWhenAbove != 10) {
                throw helper.assertionException("Extended reach did not allow switch configuration");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest
    public void smartChuteClearsCargoAndFilter(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.SMART_CHUTE.defaultBlockState());
        var chute = (SmartChuteBlockEntity) level.getBlockEntity(pos);
        var filter = BlockEntityBehaviour.get(chute, ServerFilteringBehaviour.TYPE);
        filter.setFilter(new ItemStack(Items.IRON_INGOT));
        chute.setItem(new ItemStack(Items.IRON_INGOT, 7));
        chute.clearContent();
        if (!chute.getItem().isEmpty() || !filter.getFilter().isEmpty()) {
            throw helper.assertionException("Cleared smart chute retained cargo or filter");
        }
        helper.succeed();
    }

    @GameTest
    public void closingRemovedPostboxDoesNotChangeReplacement(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.POSTBOX.white().defaultBlockState());
        var tracker = BlockEntityBehaviour.get(level.getBlockEntity(pos), AnimatedContainerBehaviour.TYPE);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        tracker.startOpen(player);
        if (!level.getBlockState(pos).getValue(PostboxBlock.OPEN)) {
            throw helper.assertionException("Original postbox did not open");
        }
        level.removeBlock(pos, false);
        var replacement = AllBlocks.POSTBOX.red().defaultBlockState().setValue(PostboxBlock.OPEN, true);
        level.setBlockAndUpdate(pos, replacement);
        tracker.stopOpen(player);
        if (level.getBlockState(pos) != replacement) {
            throw helper.assertionException("Stale close event replaced or closed a different postbox");
        }
        helper.succeed();
    }

    @GameTest
    public void mountedStoragePreservesEnchantments(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = Blocks.BARREL.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var barrel = (BarrelBlockEntity) level.getBlockEntity(pos);
        var pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.enchant(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 3);
        barrel.setItem(7, pick.copy());

        var storage = new MountedStorageManager();
        storage.addBlock(level, state, pos, BlockPos.ZERO, barrel);
        storage.initialize();
        var problems = new ProblemReporter.Collector();
        var output = TagValueOutput.createWithContext(problems, registries);
        storage.write(output, false);
        var restored = new MountedStorageManager();
        restored.read(TagValueInput.create(problems, registries, output.buildResult()), false, null);
        var contents = restored.getAllItemStorages().get(BlockPos.ZERO);
        if (!problems.isEmpty() || contents == null || !ItemStack.matches(pick, contents.getItem(7))) {
            throw helper.assertionException("Mounted barrel lost its enchanted pick: " + problems.getReport());
        }
        helper.succeed();
    }

    @GameTest
    public void beltSavesPendingTransferOnce(GameTestHelper helper) {
        var belt = new BeltBlockEntity(BlockPos.ZERO, AllBlocks.BELT.defaultBlockState());
        var source = new BeltInventory(belt);
        var stack = new ItemStack(AllItems.ANDESITE_ALLOY, 17);
        source.addItem(new TransportedItemStack(stack.copy()));
        var problems = new ProblemReporter.Collector();
        var registries = helper.getLevel().registryAccess();
        for (int save = 0; save < 2; save++) {
            var output = TagValueOutput.createWithContext(problems, registries);
            source.write(output);
            var restored = new BeltInventory(belt);
            restored.read(TagValueInput.create(problems, registries, output.buildResult()));
            var items = restored.getTransportedItems();
            if (!problems.isEmpty() || items.size() != 1 || !ItemStack.matches(stack, items.getFirst().stack)) {
                throw helper.assertionException("Pending transfer changed on save " + save + ": " + problems.getReport());
            }
        }
        helper.succeed();
    }

    @GameTest
    public void spoutRecognizesPartialFluidSupply(GameTestHelper helper) {
        var base = new ItemStack(AllItems.BLAZE_CAKE_BASE);
        var lava = new FluidStack(Fluids.LAVA, 1);
        int required = FillingBySpout.getRequiredAmountForItem(helper.getLevel(), base, lava);
        if (required != 20250 || lava.getAmount() != 1 || base.getCount() != 1) {
            throw helper.assertionException("Spout must wait for a quarter bucket without consuming inputs");
        }
        lava.setAmount(required);
        var result = FillingBySpout.fillItem(helper.getLevel(), required, base, lava);
        if (!result.is(AllItems.BLAZE_CAKE) || !base.isEmpty() || !lava.isEmpty()) {
            throw helper.assertionException("Spout did not finish one blaze cake");
        }
        helper.succeed();
    }

    @GameTest
    public void doubleChestHasOneStockIdentity(GameTestHelper helper) {
        var left = BlockPos.ZERO;
        var right = left.east();
        var first = new InventoryIdentifier.Pair(left, right);
        var second = new InventoryIdentifier.Pair(right, left);
        if (!first.equals(second) || first.hashCode() != second.hashCode()) {
            throw helper.assertionException("Stock identity depends on which chest half the link faces");
        }
        helper.succeed();
    }

    @GameTest
    public void seatPacketSnapshotsPassengers(GameTestHelper helper) {
        var passenger = UUID.randomUUID();
        var seats = new HashMap<UUID, Integer>();
        seats.put(passenger, 2);
        var packet = new ContraptionSeatMappingPacket(1, seats);
        seats.clear();
        if (!packet.mapping().equals(Map.of(passenger, 2))) {
            throw helper.assertionException("Dismount changed a queued seat packet");
        }
        helper.succeed();
    }

    @GameTest
    public void relocationIgnoresRemovedTrain(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        try {
            var pos = helper.absolutePos(new BlockPos(1, 1, 1));
            new TrainRelocationPacket(UUID.randomUUID(), pos, Vec3.ZERO, -1, false, null).handle(player.connection);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest
    public void missingCurveLeavesTrackIntact(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var track = AllBlocks.TRACK.defaultBlockState().setValue(TrackBlock.HAS_BE, true);
        level.setBlockAndUpdate(pos, track);
        var player = helper.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atCenterOf(pos));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AllItems.WRENCH));
            new CurvedTrackDestroyPacket(pos, pos.east(), pos, true).handle(player.connection);
            if (level.getBlockState(pos) != track) {
                throw helper.assertionException("Stale curve removal changed track");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest
    public void armReadsCreateSchematicPoints(GameTestHelper helper) {
        var level = helper.getLevel();
        var anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(anchor.east(), AllBlocks.BASIN.defaultBlockState());
        var codec = ArmInteractionPoint.getCodec(level, anchor);
        var tag = new CompoundTag();
        tag.putString("Type", "create:basin");
        tag.putIntArray("Pos", new int[]{1, 0, 0});
        for (var mode : ArmInteractionPoint.Mode.values()) {
            tag.putString("Mode", mode.name());
            var point = codec.parse(NbtOps.INSTANCE, tag).getOrThrow();
            if (point.getMode() != mode || !point.getPos().equals(anchor.east())) {
                throw helper.assertionException("Wrong schematic arm target for " + mode);
            }
            var saved = (CompoundTag) codec.encodeStart(NbtOps.INSTANCE, point).getOrThrow();
            if (!saved.getStringOr("Mode", "").equals(mode.getSerializedName())
                    || codec.parse(NbtOps.INSTANCE, saved).getOrThrow().getMode() != mode) {
                throw helper.assertionException("Fly arm mode did not round trip");
            }
        }
        tag.putString("Mode", "Take");
        if (codec.parse(NbtOps.INSTANCE, tag).getOrThrow().getMode() != ArmInteractionPoint.Mode.TAKE
                || ArmInteractionPoint.deserialize(tag, level, anchor).getMode() != ArmInteractionPoint.Mode.TAKE) {
            throw helper.assertionException("Lost mixed-case arm mode");
        }
        var phase = ArmBlockEntity.Phase.CODEC.parse(NbtOps.INSTANCE, StringTag.valueOf("MOVE_TO_OUTPUT"));
        if (phase.getOrThrow() != ArmBlockEntity.Phase.MOVE_TO_OUTPUT) {
            throw helper.assertionException("Lost arm phase");
        }
        helper.succeed();
    }

    @GameTest
    public void armKeepsCargoOnUnknownPhase(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.MECHANICAL_ARM.defaultBlockState());
        var arm = (ArmBlockEntity) level.getBlockEntity(pos);
        var problems = new ProblemReporter.Collector();
        var output = TagValueOutput.createWithContext(problems, level.registryAccess());
        output.store("HeldItem", ItemStack.CODEC, new ItemStack(Items.DIAMOND));
        var tag = output.buildResult();
        tag.putString("Phase", "unknown");
        arm.loadWithComponents(TagValueInput.create(problems, level.registryAccess(), tag));
        if (!arm.heldItem.is(Items.DIAMOND) || arm.phase != ArmBlockEntity.Phase.SEARCH_OUTPUTS) {
            throw helper.assertionException("Malformed phase exposed held cargo to replacement");
        }
        tag.putString("Phase", "Move_To_Output");
        arm.loadWithComponents(TagValueInput.create(problems, level.registryAccess(), tag));
        if (arm.phase != ArmBlockEntity.Phase.MOVE_TO_OUTPUT) {
            throw helper.assertionException("Lost mixed-case arm phase");
        }
        helper.succeed();
    }

    @GameTest
    public void pressMakesPathsFromForestSoils(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, AllBlocks.MECHANICAL_PRESS.defaultBlockState());
        var press = (MechanicalPressBlockEntity) level.getBlockEntity(pos);
        for (var item : List.of(Items.GRASS_BLOCK, Items.DIRT, Items.MYCELIUM, Items.PODZOL)) {
            var outputs = new java.util.ArrayList<ItemStack>();
            if (!press.tryProcessOnBelt(new TransportedItemStack(new ItemStack(item)), outputs)
                    || outputs.size() != 1 || !ItemStack.matches(outputs.getFirst(), new ItemStack(Items.DIRT_PATH))) {
                throw helper.assertionException("Expected one dirt path from " + item + ", got " + outputs);
            }
        }
        helper.succeed();
    }

    @GameTest
    public void harvesterRespectsMushroomSubstrate(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        var harvester = new HarvesterMovementBehaviour();
        var mushroom = Blocks.RED_MUSHROOM.defaultBlockState();
        level.setBlockAndUpdate(pos.below(), Blocks.MYCELIUM.defaultBlockState());
        if (!harvester.isValidOther(level, pos, mushroom)) {
            throw helper.assertionException("Ordinary mushroom was not harvestable");
        }
        var richSoil = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("farmersdelight:rich_soil"));
        if (richSoil.isPresent()) {
            level.setBlockAndUpdate(pos.below(), richSoil.get().defaultBlockState());
            if (harvester.isValidOther(level, pos, mushroom)) {
                throw helper.assertionException("Harvester removed a mushroom colony starter on rich soil");
            }
        }
        helper.succeed();
    }

    @GameTest
    public void chuteFollowsSurvivingChestHalf(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        level.setBlockAndUpdate(pos, chest);
        level.setBlockAndUpdate(pos.east(), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        level.setBlockAndUpdate(pos.above(), AllBlocks.CHUTE.defaultBlockState());
        var chute = (ChuteBlockEntity) level.getBlockEntity(pos.above());
        chute.setItem(new ItemStack(Items.STONE), 0);
        chute.tick();
        var other = (ChestBlockEntity) level.getBlockEntity(pos.east());
        if (other.countItem(Items.STONE) != 1) {
            throw helper.assertionException("Chute did not reach the other chest half");
        }
        level.removeBlock(pos.east(), false);
        chute.setItem(new ItemStack(Items.DIAMOND), 0);
        chute.tick();
        var remaining = (ChestBlockEntity) level.getBlockEntity(pos);
        if (!chute.getItem().isEmpty() || remaining.countItem(Items.DIAMOND) != 1 || other.countItem(Items.DIAMOND) != 0) {
            throw helper.assertionException("Chute lost a diamond to a detached chest half");
        }
        helper.succeed();
    }

    @GameTest
    public void bothArmsSeeReplacementBarrel(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = Blocks.BARREL.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var first = ItemHelper.getInventoryCache(level, pos, Direction.UP, (be, side) -> true);
        var second = ItemHelper.getInventoryCache(level, pos, Direction.UP, (be, side) -> true);
        var original = level.getBlockEntity(pos);
        if (first.get() != original || second.get() != original) {
            throw helper.assertionException("Both arms must initially see the barrel");
        }
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos, state);
        var replacement = level.getBlockEntity(pos);
        if (replacement == original || first.get() != replacement || second.get() != replacement) {
            throw helper.assertionException("Arm retained the removed barrel");
        }
        helper.succeed();
    }

    @GameTest
    public void openPipeCannotDrainOneSourceTwice(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, AllBlocks.FLUID_PIPE.defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Blocks.WATER.defaultBlockState());
        var pipe = new OpenEndedPipe(new BlockFace(pos, Direction.DOWN));
        pipe.manageSource(level, level.getBlockEntity(pos));
        var inventory = pipe.provideHandler();
        int bucket = BucketFluidInventory.CAPACITY;
        var water = new FluidStack(Fluids.WATER, bucket);
        int first = inventory.extract(water, bucket);
        int second = inventory.extract(water, bucket);
        if (first != bucket || second != 0 || level.getFluidState(pos.below()).isSource()) {
            throw helper.assertionException("Single source gave " + first + " then " + second);
        }
        helper.succeed();
    }

    @GameTest
    public void extractionOnlyPipeConservesPartialFill(GameTestHelper helper) {
        DetachedPipeTest.checkPartialFill(helper);
        helper.succeed();
    }

    @GameTest
    public void networkOnlyDeliversWithdrawnFluid(GameTestHelper helper) {
        DetachedPipeTest.checkShortDraw(helper);
        helper.succeed();
    }

    @GameTest
    public void openPipeInspectionAndPartialDraw(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, AllBlocks.FLUID_PIPE.defaultBlockState());
        var pipe = new OpenEndedPipe(new BlockFace(pos, Direction.DOWN));
        pipe.manageSource(level, level.getBlockEntity(pos));
        var inventory = pipe.provideHandler();
        int bucket = BucketFluidInventory.CAPACITY;
        var water = new FluidStack(Fluids.WATER, bucket);
        var intake = pos.below();
        for (var state : List.of(Blocks.WATER.defaultBlockState(),
                Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3),
                Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true))) {
            level.setBlockAndUpdate(intake, state);
            for (int i = 0; i < 3; i++) {
                if (inventory.countAny().getAmount() != bucket || inventory.countAny(81).getAmount() != 81
                        || inventory.countAny(42, Direction.UP).getAmount() != 42 || inventory.count(water) != bucket
                        || inventory.count(stack -> true).getAmount() != bucket || inventory.getStack(1).isEmpty()
                        || pipe.provideFluid(stack -> true).isEmpty() || inventory.extractAny(0).getAmount() != 0
                        || inventory.extract(new FluidStack(Fluids.LAVA, bucket)) != 0
                        || !inventory.getStack(0).isEmpty() || level.getBlockState(intake) != state) {
                    throw helper.assertionException("Inspection consumed or misreported " + state);
                }
            }
            if (inventory.extractAny(81).getAmount() != 81 || level.getBlockState(intake) == state
                    || inventory.countAny().getAmount() != bucket - 81 || inventory.extract(water) != bucket - 81
                    || !inventory.countAny().isEmpty()) {
                throw helper.assertionException("Partial intake failed conservation for " + state);
            }
        }
        helper.succeed();
    }

    @GameTest
    public void openPipePreservesSupportedInfiniteWater(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        var intake = pos.below();
        level.setBlockAndUpdate(pos, AllBlocks.FLUID_PIPE.defaultBlockState());
        level.setBlockAndUpdate(intake.below(), Blocks.STONE.defaultBlockState());
        for (var cell : List.of(intake.west(), intake.east(), intake)) {
            level.setBlockAndUpdate(cell, Blocks.WATER.defaultBlockState());
        }
        var pipe = new OpenEndedPipe(new BlockFace(pos, Direction.DOWN));
        pipe.manageSource(level, level.getBlockEntity(pos));
        var inventory = pipe.provideHandler();
        int bucket = BucketFluidInventory.CAPACITY;
        for (int i = 0; i < 3; i++) {
            if (inventory.extractAny(bucket).getAmount() != bucket || !level.getFluidState(intake).isSource()
                    || !inventory.getStack(0).isEmpty()) {
                throw helper.assertionException("Supported infinite water failed on draw " + i);
            }
        }
        helper.succeed();
    }

    @GameTest
    public void bothPipesSeeReplacementTank(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = AllBlocks.FLUID_TANK.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var north = FluidHelper.getFluidInventoryCache(level, pos, Direction.NORTH);
        var south = FluidHelper.getFluidInventoryCache(level, pos, Direction.SOUTH);
        var original = north.get();
        if (original == null || south.get() != original) {
            throw helper.assertionException("Both pipes must initially see the tank");
        }
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos, state);
        var replacement = ((FluidTankBlockEntity) level.getBlockEntity(pos)).fluidCapability;
        if (replacement == null || replacement == original || north.get() != replacement || south.get() != replacement) {
            throw helper.assertionException("Pipe retained the removed tank");
        }
        helper.succeed();
    }

    @GameTest
    public void pipeFollowsBoilerConversion(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.FLUID_TANK.defaultBlockState());
        var tank = (FluidTankBlockEntity) level.getBlockEntity(pos);
        var pipe = FluidHelper.getFluidInventoryCache(level, pos, Direction.NORTH);
        var storage = pipe.get();
        var lava = FluidVariant.of(Fluids.LAVA);
        try (var tx = Transaction.openOuter()) {
            if (FluidStorage.SIDED.find(level, pos, Direction.NORTH).insert(lava, 1, tx) != 1) {
                throw helper.assertionException("Normal tank rejected lava");
            }
        }
        tank.boiler.attachedEngines = 1;
        tank.refreshCapability();
        if (storage == tank.fluidCapability || pipe.get() != tank.fluidCapability) {
            throw helper.assertionException("Pipe still feeds normal storage after boiler conversion");
        }
        try (var tx = Transaction.openOuter()) {
            if (FluidStorage.SIDED.find(level, pos, Direction.NORTH).insert(lava, 1, tx) != 0) {
                throw helper.assertionException("Fabric still inserts lava into the boiler");
            }
        }
        tank.boiler.attachedEngines = 0;
        tank.refreshCapability();
        if (pipe.get() != storage) {
            throw helper.assertionException("Pipe still feeds a detached boiler");
        }
        try (var tx = Transaction.openOuter()) {
            if (FluidStorage.SIDED.find(level, pos, Direction.NORTH).insert(lava, 1, tx) != 1) {
                throw helper.assertionException("Fabric still feeds a detached boiler");
            }
        }
        helper.succeed();
    }

    @GameTest
    public void clearingChunkInvalidatesInventoryVersions(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1)).east(10000);
        // Isolate bulk removal from the chunk containing the running GameTests.
        var chunk = new LevelChunk(level, ChunkPos.containing(pos));
        chunk.getBlockEntities().put(pos, new BarrelBlockEntity(pos, Blocks.BARREL.defaultBlockState()));
        chunk.getBlockEntities().put(pos.above(), FluidTankBlockEntity.tank(pos.above(), AllBlocks.FLUID_TANK.defaultBlockState()));
        var items = InventoryVersion.at(pos);
        var fluids = InventoryVersion.at(pos.above());
        chunk.clearAllBlockEntities();
        if (items.isValid() || fluids.isValid()) {
            throw helper.assertionException("Chunk unload left inventory consumers valid");
        }
        helper.succeed();
    }

    @GameTest
    public void cachesDoNotLoadRemoteChunks(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1)).west(10000);
        var pipe = FluidHelper.getFluidInventoryCache(level, pos, Direction.UP);
        var arm = ItemHelper.getInventoryCache(level, pos, Direction.UP, (be, side) -> true);
        if (level.isLoaded(pos) || pipe.get() != null || arm.get() != null || level.isLoaded(pos)) {
            throw helper.assertionException("Inventory lookup loaded a remote chunk");
        }
        helper.succeed();
    }

    @GameTest
    public void missingOutputPipeStopsTransfer(GameTestHelper helper) {
        DetachedPipeTest.check(helper);
        helper.succeed();
    }

    @GameTest
    public void fluidNetworkRechecksSourceAfterReplacement(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = AllBlocks.FLUID_TANK.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var pipe = FluidHelper.getFluidInventoryCache(level, pos, Direction.NORTH);
        var seen = new java.util.concurrent.atomic.AtomicReference<FluidInventory>();
        var network = new FluidNetwork(level, new BlockFace(pos.north(), Direction.SOUTH), () -> {
            seen.set(pipe.get());
            return seen.get();
        });
        for (int i = 0; i < 3; i++) network.tick();
        var original = seen.get();
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos, state);
        network.tick();
        if (original == null || seen.get() == original || seen.get() != pipe.get()) {
            throw helper.assertionException("Fluid network retained a detached source");
        }
        helper.succeed();
    }

    @GameTest
    public void armFindsBasinProductPastLeftoverInput(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = AllBlocks.BASIN.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        level.setBlockAndUpdate(pos.east(), AllBlocks.MECHANICAL_ARM.defaultBlockState());
        var arm = (ArmBlockEntity) level.getBlockEntity(pos.east());
        var inventory = ((BasinBlockEntity) level.getBlockEntity(pos)).itemCapability;
        inventory.setItem(0, new ItemStack(Items.QUARTZ, 5));
        inventory.setItem(9, new ItemStack(Items.GRANITE, 2));
        var point = AllArmInteractionPointTypes.BASIN.createPoint(level, pos, state);
        var result = point.extract(arm, (stack, count) -> stack.is(Items.GRANITE) ? count - 1 : count);
        if (!result.is(Items.GRANITE) || result.getCount() != 1 || inventory.getItem(9).getCount() != 1
                || inventory.getItem(0).getCount() != 5) {
            throw helper.assertionException("Filtered arm did not extract just one granite");
        }
        helper.succeed();
    }

    @GameTest
    public void brassFunnelUnderFurnaceTakesResult(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos.above(), Blocks.FURNACE.defaultBlockState());
        var furnace = (FurnaceBlockEntity) level.getBlockEntity(pos.above());
        furnace.setItem(1, new ItemStack(Items.COAL, 4));
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 3));
        level.setBlockAndUpdate(pos, AllBlocks.BRASS_FUNNEL.defaultBlockState()
                .setValue(FunnelBlock.FACING, Direction.DOWN).setValue(FunnelBlock.EXTRACTING, true));
        var funnel = BlockEntityBehaviour.get(level.getBlockEntity(pos), InvManipulationBehaviour.TYPE);
        funnel.findNewCapability();
        var output = funnel.extract(ExtractionCountMode.UPTO, 1);
        if (!output.is(Items.IRON_INGOT) || output.getCount() != 1 || furnace.getItem(2).getCount() != 2
                || furnace.getItem(1).getCount() != 4) {
            throw helper.assertionException("Funnel extracted " + output + " instead of the furnace result");
        }
        helper.succeed();
    }

    @GameTest
    public void drainAcceptsOneBucketOnRepeatedContact(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = AllBlocks.ITEM_DRAIN.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var bucket = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5,
                new ItemStack(Items.WATER_BUCKET));
        state.getBlock().stepOn(level, pos, state, bucket);
        state.getBlock().stepOn(level, pos, state, bucket);
        var held = ((ItemDrainBlockEntity) level.getBlockEntity(pos)).getHeldItemStack();
        if (bucket.isAlive() || !held.is(Items.WATER_BUCKET) || held.getCount() != 1) {
            throw helper.assertionException("Drain did not take exactly one water bucket");
        }
        helper.succeed();
    }

    @GameTest
    public void copiedSchedulesStackWithOriginal(GameTestHelper helper) {
        var original = new ItemStack(AllItems.SCHEDULE);
        var schedule = new CompoundTag();
        schedule.putBoolean("Cyclic", true);
        original.set(AllDataComponents.TRAIN_SCHEDULE, schedule);
        var input = CraftingInput.of(2, 1, List.of(original, new ItemStack(AllItems.SCHEDULE)));
        var copies = ItemCopyingRecipe.INSTANCE.assemble(input);
        if (copies.getCount() != 2 || !ItemStack.isSameItemSameComponents(original, copies)) {
            throw helper.assertionException("Schedule copies no longer stack with their original");
        }
        helper.succeed();
    }

    @GameTest
    public void emptyFilterPreservesRequestedCount(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.SMART_CHUTE.defaultBlockState());
        var filter = BlockEntityBehaviour.get(level.getBlockEntity(pos), ServerFilteringBehaviour.TYPE);
        filter.upTo = false;
        filter.count = 32;
        filter.setFilter(new ItemStack(Items.ENDER_PEARL));
        filter.setFilter(ItemStack.EMPTY);
        if (filter.count != 16 || !filter.getFilter().isEmpty()) {
            throw helper.assertionException("Clearing an exact pearl filter should keep the stack limit of 16");
        }
        helper.succeed();
    }

    @GameTest
    public void mixerRetractsBelowMinimumSpeed(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.BASIN.defaultBlockState());
        level.setBlockAndUpdate(pos.above(2), AllBlocks.MECHANICAL_MIXER.defaultBlockState());
        var mixer = (MechanicalMixerBlockEntity) level.getBlockEntity(pos.above(2));
        mixer.tick();
        mixer.setSpeed(1);
        mixer.running = true;
        mixer.runningTicks = 20;
        mixer.processingTicks = 5;
        mixer.tick();
        if (mixer.runningTicks <= 20 || mixer.processingTicks != 5) {
            throw helper.assertionException("Slow mixer kept processing instead of retracting");
        }
        helper.succeed();
    }

    @GameTest
    public void crankChasesDegreesPerTick(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.HAND_CRANK.defaultBlockState());
        var crank = (HandCrankBlockEntity) level.getBlockEntity(pos);
        crank.turn(false);
        crank.tick();
        if (Math.abs(crank.getSpeed()) != 32 || Math.abs(crank.independentAngle - crank.getSpeed() * 0.075f) > 0.001f) {
            throw helper.assertionException("Crank did not chase a quarter of the angular speed at 32 RPM");
        }
        helper.succeed();
    }

    @GameTest
    public void efficiencySpeedsUpDeployerMining(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, AllBlocks.DEPLOYER.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(pos.above(2), Blocks.OBSIDIAN.defaultBlockState());
        var deployer = (DeployerBlockEntity) level.getBlockEntity(pos);
        deployer.tick();
        deployer.mode = DeployerBlockEntity.Mode.PUNCH;
        deployer.setSpeed(32);
        var player = deployer.getPlayer();
        var pick = new ItemStack(Items.DIAMOND_PICKAXE);
        player.cast().setItemInHand(InteractionHand.MAIN_HAND, pick);
        deployer.state = DeployerBlockEntity.State.EXPANDING;
        deployer.tick();
        var plain = player.getBlockBreakingProgress();
        player.setBlockBreakingProgress(null);
        pick.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 5);
        deployer.state = DeployerBlockEntity.State.EXPANDING;
        deployer.timer = 0;
        deployer.tick();
        var enchanted = player.getBlockBreakingProgress();
        if (plain == null || enchanted == null || enchanted.getValue() <= plain.getValue()) {
            throw helper.assertionException("Deployer mining progress: " + plain + " vs " + enchanted);
        }
        helper.succeed();
    }

    @GameTest
    public void seatAndPloughTagsApply(GameTestHelper helper) {
        for (var color : DyeColor.values()) {
            var seat = AllBlocks.SEAT.pick(color);
            if (!seat.defaultBlockState().is(AllBlockTags.SEATS) || !new ItemStack(seat).is(AllItemTags.SEATS)) {
                throw helper.assertionException("Missing seat tag for " + color);
            }
        }
        var plough = new PloughMovementBehaviour();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        if (plough.canBreak(helper.getLevel(), pos, Blocks.NETHER_PORTAL.defaultBlockState())
                || !plough.canBreak(helper.getLevel(), pos, Blocks.SHORT_GRASS.defaultBlockState())) {
            throw helper.assertionException("Plough did not distinguish portals from grass");
        }
        helper.succeed();
    }

    @GameTest
    public void lecternChecksEyesInsteadOfFeet(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(4);
        player.setPos(Vec3.atCenterOf(pos).add(0, -2, 0));
        if (!LecternControllerBlockEntity.playerInRange(player, helper.getLevel(), pos)) {
            throw helper.assertionException("Lectern ignored nearby eyes");
        }
        player.setPos(Vec3.atCenterOf(pos).add(0, 1, 0));
        if (LecternControllerBlockEntity.playerInRange(player, helper.getLevel(), pos)) {
            throw helper.assertionException("Lectern accepted nearby feet");
        }
        helper.succeed();
    }

    @GameTest
    public void contraptionCollisionReusesOnlyNearbyBoxes(GameTestHelper helper) {
        var boxes = new CollisionList();
        var populate = new CollisionList.Populate(boxes);
        for (int x = 0; x < 32; x++) {
            populate.consume(x * 4, 0, 0, x * 4 + 1, 1, 1);
        }
        var candidates = new CollisionList();
        var entity = new OrientedBB(new Vec3(0.5, 1.75, 0.5), new Vec3(0.25, 0.5, 0.25), new Matrix3d().asIdentity());
        var motion = new Vec3(0, -0.5, 0);
        var hit = ContinuousOBBCollider.collideMany(boxes, candidates, entity, motion, 0, false);
        if (candidates.size != 1 || Math.abs(hit.temporalResponse - 0.5) > 0.001) {
            throw helper.assertionException("Missed falling collision: " + hit.temporalResponse);
        }
        entity.move(new Vec3(0, 0, 10));
        var miss = ContinuousOBBCollider.collideMany(boxes, candidates, entity, motion, 0, false);
        if (candidates.size != 0 || miss.temporalResponse != 1 || miss.surfaceCollision) {
            throw helper.assertionException("Next entity inherited a stale collision");
        }
        helper.succeed();
    }

    @GameTest
    public void railwayLoginPreservesSignalColors(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var railway = new GlobalRailwayManager();
        railway.levelLoaded(server);
        railway.cleanUp();
        for (int i = 0; i < 128; i++) {
            var group = new SignalEdgeGroup(UUID.randomUUID());
            group.color = i % 2 == 0 ? EdgeGroupColor.GREEN : EdgeGroupColor.RED;
            railway.signalEdgeGroups.put(group.id, group);
        }
        var received = new HashMap<UUID, EdgeGroupColor>();
        railway.sync = new TrackGraphSync() {
            @Override
            public void sendEdgeGroups(List<UUID> ids, List<EdgeGroupColor> colors, ServerPlayer player) {
                for (int i = 0; i < ids.size(); i++) received.put(ids.get(i), colors.get(i));
            }
        };
        var player = helper.makeMockServerPlayerInLevel();
        try {
            railway.playerLogin(server, player);
            if (received.size() != 128 || railway.signalEdgeGroups.values().stream()
                    .anyMatch(group -> received.get(group.id) != group.color)) {
                throw helper.assertionException("Railway login lost or mismatched edge group colors");
            }
        } finally {
            server.getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static BezierConnection placeCurve(GameTestHelper helper) {
        var level = helper.getLevel();
        var start = helper.absolutePos(new BlockPos(1, 1, 1));
        var end = start.east(3).south(3);
        var track = AllBlocks.TRACK.defaultBlockState().setValue(TrackBlock.HAS_BE, true);
        level.setBlockAndUpdate(start, track);
        level.setBlockAndUpdate(end, track);
        var first = (TrackBlockEntity) level.getBlockEntity(start);
        var last = (TrackBlockEntity) level.getBlockEntity(end);
        var up = new Vec3(0, 1, 0);
        var curve = new BezierConnection(Couple.create(start, end),
                Couple.create(Vec3.atCenterOf(start), Vec3.atCenterOf(end)),
                Couple.create(new Vec3(0, 0, 1), new Vec3(-1, 0, 0)), Couple.create(up, up),
                true, false, AllTrackMaterials.ANDESITE);
        first.addConnection(curve);
        last.addConnection(curve.secondary());
        return curve;
    }

    @GameTest
    public void relocationRequiresStoppedTrainAndWrench(GameTestHelper helper) {
        var level = helper.getLevel();
        var curve = placeCurve(helper);
        var start = curve.bePositions.getFirst();
        var end = curve.getKey();
        var graph = new TrackGraph();
        var state = level.getBlockState(start);
        var from = ((TrackBlock) state.getBlock()).getConnected(level, start, state, true, null).iterator().next();
        var to = new TrackNodeLocation(curve.starts.getSecond()).in(level);
        var up = new Vec3(0, 1, 0);
        graph.loadNode(from, TrackGraph.nextNodeId(), up);
        graph.loadNode(to, TrackGraph.nextNodeId(), up);
        var a = graph.locateNode(from);
        var b = graph.locateNode(to);
        graph.putConnection(a, b, new TrackEdge(a, b, curve, AllTrackMaterials.ANDESITE));
        graph.putConnection(b, a, new TrackEdge(b, a, curve.secondary(), AllTrackMaterials.ANDESITE));
        var bogey = new CarriageBogey(AllBlocks.SMALL_BOGEY, false, new CompoundTag());
        var player = new FakePlayerEntity(level, new GameProfile(UUID.randomUUID(), "train-tester"));
        var train = new Train(UUID.randomUUID(), player.getUUID(), null, List.of(new Carriage(bogey, null, 0)),
                List.of(), false, 0);
        var entity = new CarriageContraptionEntity(AllEntityTypes.CARRIAGE_CONTRAPTION, level);
        entity.trainId = train.id;
        entity.setPos(Vec3.atCenterOf(start));
        Create.RAILWAYS.trackNetworks.put(graph.id, graph);
        Create.RAILWAYS.trains.put(train.id, train);
        try {
            for (int segment : new int[]{-1, 0, curve.getSegmentCount() - 2, curve.getSegmentCount() - 1, Integer.MAX_VALUE}) {
                var location = TrackGraphHelper.getBezierGraphLocationAt(level, start, Direction.AxisDirection.NEGATIVE,
                        new BezierTrackPointLocation(end, segment));
                if ((location != null) != (segment == 0 || segment == curve.getSegmentCount() - 2)) {
                    throw helper.assertionException("Wrong curve selection for segment " + segment);
                }
            }
            level.addFreshEntity(entity);
            player.setPos(entity.position());
            player.setGameMode(GameType.SURVIVAL);
            var packet = new TrainRelocationPacket(train.id, start, new Vec3(0, 0, 1), entity.getId(), false,
                    new BezierTrackPointLocation(end, 0));
            packet.handle(player.connection);
            if (train.graph != null) throw helper.assertionException("Relocated without a wrench");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AllItems.WRENCH));
            player.setGameMode(GameType.SPECTATOR);
            packet.handle(player.connection);
            if (train.graph != null) throw helper.assertionException("Spectator relocated a train");
            player.setGameMode(GameType.SURVIVAL);
            train.speed = -0.5;
            packet.handle(player.connection);
            if (train.graph != null) throw helper.assertionException("Relocated a moving train");
            train.speed = 0;
            packet.handle(player.connection);
            if (train.graph != graph) throw helper.assertionException("Cannot relocate a stopped train with a wrench");
        } finally {
            Create.RAILWAYS.trains.remove(train.id);
            Create.RAILWAYS.trackNetworks.remove(graph.id);
            entity.discard();
        }
        helper.succeed();
    }

    @GameTest
    public void curvedTrackRespectsExtendedReach(GameTestHelper helper) {
        var level = helper.getLevel();
        var curve = placeCurve(helper);
        var start = curve.bePositions.getFirst();
        var end = curve.getKey();
        var first = (TrackBlockEntity) level.getBlockEntity(start);
        var last = (TrackBlockEntity) level.getBlockEntity(end);
        var player = new FakePlayerEntity(level, new GameProfile(UUID.randomUUID(), "curve-tester"));
        player.setGameMode(GameType.SURVIVAL);
        var distance = AllConfigs.server().trains.maxTrackPlacementLength.get() + 22.5;
        player.setPos(Vec3.atCenterOf(start).add(distance, 0, 0));
        var reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        var packet = new CurvedTrackDestroyPacket(start, end, start, true);
        reach.setBaseValue(8);
        packet.handle(player.connection);
        if (!first.getConnections().containsKey(end) || !last.getConnections().containsKey(start)) {
            throw helper.assertionException("Removed curve without holding a wrench");
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AllItems.WRENCH));
        reach.setBaseValue(4);
        packet.handle(player.connection);
        if (!first.getConnections().containsKey(end) || !last.getConnections().containsKey(start)) {
            throw helper.assertionException("Removed curve beyond wrench reach");
        }
        reach.setBaseValue(8);
        packet.handle(player.connection);
        if (first.getConnections().containsKey(end) || last.getConnections().containsKey(start)) {
            throw helper.assertionException("Extended reach left a dangling curve");
        }
        helper.succeed();
    }
}
