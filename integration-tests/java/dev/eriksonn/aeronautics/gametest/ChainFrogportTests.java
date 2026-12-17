package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity;
import com.zurrtum.create.content.kinetics.chainConveyor.ChainConveyorPackage;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.logistics.box.PackageEntity;
import com.zurrtum.create.content.logistics.box.PackageItem;
import com.zurrtum.create.content.logistics.packagePort.PackagePortTarget.ChainConveyorFrogportTarget;
import com.zurrtum.create.content.logistics.packagePort.frogport.FrogportBlockEntity;
import com.zurrtum.create.infrastructure.config.AllConfigs;
import com.zurrtum.create.infrastructure.packet.c2s.PackagePortPlacementPacket;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

public final class ChainFrogportTests {
    @GameTest(maxTicks = 80)
    public void assemblySplitsLoadedChainOnce(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 187, fixture -> {
            var level = helper.getLevel();
            var start = new BlockPos(187 * 16 + 4, 90, 24);
            var end = start.east(6);
            var span = new AABB(start).expandTowards(6, 0, 0).inflate(2);
            fixture.onCleanup(() -> level.getEntitiesOfClass(PackageEntity.class, span).forEach(PackageEntity::discard));
            fixture.onCleanup(() -> level.getEntitiesOfClass(ItemEntity.class, span).forEach(ItemEntity::discard));
            fixture.clearOnCleanup(start, end);
            level.setBlockAndUpdate(start, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
            level.setBlockAndUpdate(end, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
            var fixed = (ChainConveyorBlockEntity) level.getBlockEntity(start);
            var moving = (ChainConveyorBlockEntity) level.getBlockEntity(end);
            fixed.prepareStats();
            moving.prepareStats();
            fixed.addConnectionTo(end);
            moving.addConnectionTo(start);
            fixed.tick();
            moving.tick();
            var offset = end.subtract(start);
            var stack = PackageItem.containing(List.of(new ItemStack(Items.DIAMOND)));
            var parcel = new ChainConveyorPackage(2, stack);
            if (!fixed.addTravellingPackage(parcel, offset) || parcel.worldPosition == null || fixed.checkInvalid) {
                throw helper.assertionException("Chain was not carrying a positioned parcel before assembly");
            }
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, end, List.of(end), new BoundingBox3i(end, end)));
            var moved = (ChainConveyorBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
            if (!fixed.checkInvalid || !moved.checkInvalid) throw helper.assertionException("Split did not flag both ends");
            fixed.tick();
            moved.tick();
            fixed.removeInvalidConnections();
            var drops = level.getEntitiesOfClass(PackageEntity.class, span);
            int chains = level.getEntitiesOfClass(ItemEntity.class, span).stream().map(ItemEntity::getItem)
                    .filter(item -> item.is(Items.IRON_CHAIN)).mapToInt(ItemStack::getCount).sum();
            if (!fixed.connections.isEmpty() || !moved.connections.isEmpty() || !fixed.connectionStats.isEmpty()
                    || !moved.connectionStats.isEmpty() || !fixed.getTravellingPackages().isEmpty()
                    || chains != 2 || drops.size() != 1 || !ItemStack.matches(stack, drops.getFirst().box)) {
                throw helper.assertionException("Expected detached link, 1 parcel and 2 chains; got " + drops.size() + " parcels and " + chains + " chains");
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 80)
    public void reversingChainSwapsBothParcels(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 189, fixture -> {
            var level = helper.getLevel();
            var start = new BlockPos(189 * 16 + 4, 90, 24);
            var end = start.east(6);
            fixture.clearOnCleanup(start, end);
            level.setBlockAndUpdate(start, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
            level.setBlockAndUpdate(end, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
            var a = (ChainConveyorBlockEntity) level.getBlockEntity(start);
            var b = (ChainConveyorBlockEntity) level.getBlockEntity(end);
            a.prepareStats();
            b.prepareStats();
            a.addConnectionTo(end);
            b.addConnectionTo(start);
            for (int i = 0; i < 9; i++) {
                a.tick();
                b.tick();
            }
            var east = end.subtract(start);
            var west = start.subtract(end);
            var first = new ChainConveyorPackage(2, PackageItem.containing(List.of(new ItemStack(Items.DIAMOND))));
            var second = new ChainConveyorPackage(2, PackageItem.containing(List.of(new ItemStack(Items.EMERALD))));
            a.setSpeed(64);
            b.setSpeed(64);
            a.addTravellingPackage(first, east);
            b.addTravellingPackage(second, west);
            a.tick();
            b.tick();
            // Tick 11 refreshes chain geometry in lazyTick before parcels move.
            a.setSpeed(-64);
            b.setSpeed(-64);
            a.tick();
            b.tick();
            if (!List.of(second).equals(a.getTravellingPackages().get(east))
                    || !List.of(first).equals(b.getTravellingPackages().get(west))) {
                throw helper.assertionException("Expected both parcels to swap on lazy tick 11");
            }
            a.setSpeed(64);
            b.setSpeed(64);
            a.tick();
            b.tick();
            if (!List.of(first).equals(a.getTravellingPackages().get(east))
                    || !List.of(second).equals(b.getTravellingPackages().get(west))) {
                throw helper.assertionException("Expected both parcels to swap back on tick 12");
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 80)
    public void movingPortLeavesAndReentersRange(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 188, fixture -> {
            var level = helper.getLevel();
            var hub = new BlockPos(188 * 16 + 6, 93, 24);
            var site = hub.east(2).below();
            fixture.clearOnCleanup(hub.below(), site.above());
            level.setBlockAndUpdate(hub.below(), AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            level.setBlockAndUpdate(hub, AllBlocks.CHAIN_CONVEYOR.defaultBlockState());
            ((CreativeMotorBlockEntity) level.getBlockEntity(hub.below())).generatedSpeed.setValue(128);
            helper.runAfterDelay(10, () -> {
                var conveyor = (ChainConveyorBlockEntity) level.getBlockEntity(hub);
                level.setBlockAndUpdate(site, AllBlocks.PACKAGE_FROGPORT.defaultBlockState());
                var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, site, List.of(site), new BoundingBox3i(site, site)));
                var pos = body.getPlot().getCenterBlock();
                var port = (FrogportBlockEntity) level.getBlockEntity(pos);
                var target = new ChainConveyorFrogportTarget(hub.subtract(pos), 0, Optional.empty(), false);
                var packet = new PackagePortPlacementPacket(target, pos);
                var player = helper.makeMockServerPlayerInLevel();
                fixture.onCleanup(() -> level.getServer().getPlayerList().remove(player));
                player.setPos(Vec3.atBottomCenterOf(site.south()));
                player.setShiftKeyDown(true);
                packet.handle(player.connection);
                var stack = PackageItem.containing(List.of(new ItemStack(Items.EMERALD)));
                double yaw = 180 + Math.toDegrees(Math.atan2(-2, 0.875));
                if (port.target != target || Math.abs(port.getYaw() - yaw) > 0.1
                        || !target.export(level, pos, stack, true) || !target.export(level, pos, stack, false)
                        || conveyor.getLoopingPackages().getFirst().worldPosition == null) {
                    throw helper.assertionException("Nearby plot port failed to link or dispatch to powered world chain");
                }
                target.register(port, level, pos);
                double travel = AllConfigs.server().logistics.packagePortRange.get() + 3;
                body.logicalPose().position().add(travel, 0, 0);
                body.updateBoundingBox();
                var other = new ChainConveyorFrogportTarget(hub.subtract(pos), 90, Optional.empty(), false);
                new PackagePortPlacementPacket(other, pos).handle(player.connection);
                if (port.target != target || target.export(level, pos, stack, true) || target.export(level, pos, stack, false)) {
                    throw helper.assertionException("Distant plot port retargeted or exported a parcel");
                }
                // Advance a full revolution on each side of the range boundary without moving the hull again.
                int ticks = (int) Math.ceil(360 * Math.PI * 1.5 / Math.abs(conveyor.getSpeed())) + 1;
                for (int i = 0; i < ticks; i++) conveyor.tick();
                if (port.isAnimationInProgress() || conveyor.getLoopingPackages().size() != 1) {
                    throw helper.assertionException("Distant port stole the travelling parcel");
                }
                body.logicalPose().position().sub(travel, 0, 0);
                body.updateBoundingBox();
                for (int i = 0; i < ticks; i++) conveyor.tick();
                if (!port.isAnimationInProgress() || !conveyor.getLoopingPackages().isEmpty()) {
                    throw helper.assertionException("Returning port did not catch the parcel");
                }
                helper.succeed();
            });
        });
    }
}
