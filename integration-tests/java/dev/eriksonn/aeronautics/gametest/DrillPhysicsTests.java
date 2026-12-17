package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.OrientedContraptionEntity;
import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import com.zurrtum.create.content.contraptions.mounted.MountedContraption;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.drill.DrillBlockEntity;
import com.zurrtum.create.content.kinetics.drill.DrillMovementBehaviour;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.zurrtum.create.content.kinetics.saw.SawBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.BiConsumer;

public final class DrillPhysicsTests {
    @GameTest(maxTicks = 280)
    public void trackedBoreheadReturnsMinedZinc(GameTestHelper helper) {
        final int chunk = 423;
        PhysicsTestChunk.run(helper, chunk, fixture -> {
            var origin = new BlockPos(chunk * 16 + 3, 70, 17);
            fixture.clearOnCleanup(origin, origin.offset(8, 8, 12));
            var rig = ExcavatorTests.place(helper.getLevel(), origin);
            fixture.onCleanup(rig::close);
            helper.runAfterDelay(20, () -> {
                rig.checkDrive(0);
                int ore = remainingZinc(rig);
                double start = rig.z();
                rig.start();
                helper.runAfterDelay(20, () -> mineZinc(helper, rig, ore, start, 140));
            });
        });
    }

    private static void mineZinc(GameTestHelper helper, ExcavatorTests.Rig rig, int ore, double start, int remaining) {
        rig.checkDrive(-32);
        if (!rig.insideWall() && remaining > 0) {
            helper.runAfterDelay(5, () -> mineZinc(helper, rig, ore, start, remaining - 5));
            return;
        }
        double turn = rig.z();
        if (!rig.insideWall() || !(start - turn > 0.9)) {
            throw helper.assertionException("Tracked borehead failed to enter the wall: z=" + start + " -> " + turn);
        }
        checkZincCargo(helper, rig, ore);
        rig.reverse();
        helper.runAfterDelay(45, () -> {
            rig.checkDrive(32);
            rig.checkHull();
            if (!(rig.z() - turn > 1)) throw helper.assertionException("Loaded excavator failed to back out: z=" + rig.z());
            checkZincCargo(helper, rig, ore);
            helper.succeed();
        });
    }

    private static int remainingZinc(ExcavatorTests.Rig rig) {
        int ore = 0;
        for (var pos : BlockPos.betweenClosed(rig.origin(), rig.origin().offset(8, 8, 12))) {
            if (rig.level().getBlockState(pos).is(AllBlocks.ZINC_ORE)) ore++;
        }
        return ore;
    }

    private static void checkZincCargo(GameTestHelper helper, ExcavatorTests.Rig rig, int initialOre) {
        rig.checkCut();
        // Count the actual sweep, including any additional ore cut as the head backs out.
        int mined = initialOre - remainingZinc(rig);
        var vault = rig.bearing().getContraptionEntity().getContraption().getStorage().getAllItems();
        int cargo = 0;
        for (int slot = 0; slot < vault.getContainerSize(); slot++) {
            var stack = vault.getItem(slot);
            if (stack.is(AllItems.RAW_ZINC)) cargo += stack.getCount();
        }
        if (mined < 1 || cargo != mined) {
            throw helper.assertionException("Borehead removed " + mined + " zinc ore but carried " + cargo + " raw zinc");
        }
    }

    @GameTest(maxTicks = 180)
    public void mountedCuttersBreakTerrain(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 5, fixture -> mountedCuttersBreakTerrain(helper, fixture));
    }

    private static void mountedCuttersBreakTerrain(GameTestHelper helper, PhysicsTestChunk fixture) {
        final var level = helper.getLevel();
        final var motor = new BlockPos(86, 70, 24);
        final var drill = motor.east();
        final var saw = drill.south();
        fixture.clearOnCleanup(motor, drill.east(2).south());
        final var drive = AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        level.setBlockAndUpdate(motor, drive);
        level.setBlockAndUpdate(motor.south(), drive);
        level.setBlockAndUpdate(drill, AllBlocks.MECHANICAL_DRILL.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        level.setBlockAndUpdate(saw, AllBlocks.MECHANICAL_SAW.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        final var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, motor, List.of(motor, motor.south(), drill, saw),
                new BoundingBox3i(motor, saw)));
        final var staff = PhysicsStaffServerHandler.get(level);
        staff.toggleLock(body.getUniqueId());
        fixture.onCleanup(() -> staff.toggleLock(body.getUniqueId()));
        final var plotMotor = body.getPlot().getCenterBlock();
        ((CreativeMotorBlockEntity) level.getBlockEntity(plotMotor)).generatedSpeed.setValue(256);
        ((CreativeMotorBlockEntity) level.getBlockEntity(plotMotor.south())).generatedSpeed.setValue(256);

        level.setBlockAndUpdate(plotMotor.east(2), Blocks.STONE.defaultBlockState());
        // Only add the wall after assembly: neither cutter can start mining in the world before relocation.
        level.setBlockAndUpdate(drill.east(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(drill.east(2), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(saw.east(), Blocks.OAK_LOG.defaultBlockState());
        helper.runAfterDelay(80, () -> {
            final var drillEntity = (DrillBlockEntity) level.getBlockEntity(plotMotor.east());
            final var sawEntity = (SawBlockEntity) level.getBlockEntity(plotMotor.east().south());
            if (body.isRemoved() || drillEntity == null || sawEntity == null
                    || Math.abs(drillEntity.getSpeed()) != 256 || Math.abs(sawEntity.getSpeed()) != 256) {
                throw helper.assertionException("The assembled drill and saw must still be driven at 256 RPM");
            }
            if (!level.isEmptyBlock(drill.east()) || !level.isEmptyBlock(saw.east())
                    || !level.getBlockState(drill.east(2)).is(Blocks.STONE)
                    || !level.getBlockState(plotMotor.east(2)).is(Blocks.STONE)) {
                throw helper.assertionException("Expected only the contacted wall layer to break: drill="
                        + level.getBlockState(drill.east()) + ", saw=" + level.getBlockState(saw.east())
                        + ", backstop=" + level.getBlockState(drill.east(2))
                        + ", structure=" + level.getBlockState(plotMotor.east(2)));
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void drillLosesDepartingPlotDuringGravelWait(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 8, fixture -> {
            var level = helper.getLevel();
            var stone = new BlockPos(134, 70, 24);
            fixture.clearOnCleanup(stone, stone.above());
            level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(stone.above(), Blocks.GRAVEL.defaultBlockState());
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, stone, List.of(stone, stone.above()),
                    new BoundingBox3i(stone, stone.above())));
            var target = body.getPlot().getCenterBlock();
            var cart = new MountedContraption();
            cart.anchor = stone.west();
            cart.bounds = new AABB(BlockPos.ZERO);
            var entity = OrientedContraptionEntity.create(level, cart, Direction.SOUTH);
            entity.setPos(Vec3.atBottomCenterOf(cart.anchor));
            var drill = new DrillMovementBehaviour();
            var state = AllBlocks.MECHANICAL_DRILL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
            var context = new MovementContext(level, new StructureBlockInfo(BlockPos.ZERO, state, null), cart);
            context.motion = context.relativeMotion = new Vec3(1, 0, 0);
            context.position = Vec3.atCenterOf(cart.anchor).add(drill.getActiveAreaOffset(context));
            drill.startMoving(context);
            drill.visitNewPosition(context, stone);
            for (int i = 0; i < 20 && !context.data.contains("WaitingTicks"); i++) drill.tick(context);
            if (!context.stall || !context.data.contains("LastPos") || !level.isEmptyBlock(target.above())) {
                throw helper.assertionException("Drill never entered gravel wait: " + context.data);
            }
            drill.tick(context);
            body.logicalPose().position().add(5, 0, 0);
            body.updateBoundingBox();
            for (int i = 0; i < 30; i++) drill.tick(context);
            if (context.stall || context.data.contains("LastPos") || context.data.contains("WaitingTicks")
                    || context.data.contains("ProjectedPos") || context.data.contains("BreakingPos")
                    || context.data.contains("Progress") || !level.getBlockState(target).is(Blocks.STONE)) {
                throw helper.assertionException("Drill retained a departed gravel target: " + context.data);
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void movingDrillStartsFreshOnNextStone(GameTestHelper helper) {
        withCutter(helper, 9, false, (body, origin) -> {
            var level = helper.getLevel();
            var drill = (DrillBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
            level.setBlockAndUpdate(origin.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(origin.east().south(), Blocks.STONE.defaultBlockState());
            drill.setSpeed(256);
            for (int i = 0; i < 9; i++) drill.tick();
            if (drill.getUpdateTag(level.registryAccess()).getIntOr("Progress", 0) != 9) {
                throw helper.assertionException("Expected nine stages on the first stone: " + drill.getUpdateTag(level.registryAccess()));
            }
            body.logicalPose().position().add(0, 0, 1);
            drill.tick();
            if (drill.getUpdateTag(level.registryAccess()).getIntOr("Progress", 0) != 1
                    || !level.getBlockState(origin.east().south()).is(Blocks.STONE)) {
                throw helper.assertionException("Second stone inherited mining progress");
            }
        });
    }

    @GameTest(maxTicks = 120)
    public void tiltedDrillMissesBroadPhaseCorner(GameTestHelper helper) {
        withCutter(helper, 10, false, (body, origin) -> {
            var level = helper.getLevel();
            var drill = (DrillBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
            body.logicalPose().orientation().rotationY(Math.PI / 4);
            // Cube center at (.5,.5,.5): AABB extends .5303 on both axes,
            // but the diagonal corner at (1,1) lies outside the diamond.
            var advance = 0.625 / Math.sqrt(2);
            centerOn(body, Vec3.atCenterOf(origin).add(-advance, 0, advance));
            var corner = origin.east().north();
            level.setBlockAndUpdate(corner, Blocks.STONE.defaultBlockState());
            drill.setSpeed(256);
            for (int i = 0; i < 12; i++) drill.tick();
            if (!level.getBlockState(corner).is(Blocks.STONE)) throw helper.assertionException("Cut outside rotated cube");
        });
    }

    @GameTest(maxTicks = 120)
    public void drillDoesNotLoadDistantTerrain(GameTestHelper helper) {
        withCutter(helper, 14, false, (body, origin) -> {
            var level = helper.getLevel();
            var drill = (DrillBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
            var remote = new BlockPos(120008, 70, 120008);
            centerOn(body, Vec3.atCenterOf(remote));
            if (level.hasChunkAt(remote)) throw helper.assertionException("Expected unloaded terrain before mining");
            drill.setSpeed(256);
            drill.tick();
            if (level.hasChunkAt(remote)) throw helper.assertionException("Cutter loaded an absent terrain chunk");
        });
    }

    @GameTest(maxTicks = 120)
    public void rotatedSawEjectsIntoTerrainFrame(GameTestHelper helper) {
        withCutter(helper, 11, true, (body, origin) -> {
            var level = helper.getLevel();
            var saw = (SawBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
            body.logicalPose().orientation().rotationY(Math.PI / 2);
            centerOn(body, Vec3.atCenterOf(origin));
            var trunk = origin.north();
            level.setBlockAndUpdate(trunk, Blocks.OAK_LOG.defaultBlockState());
            saw.setSpeed(256);
            saw.tick();
            saw.dropItemFromCutTree(trunk.above(), new ItemStack(Items.OAK_LOG));
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(trunk.above()));
            if (drops.size() != 1) throw helper.assertionException("Missing tree drop");
            var velocity = drops.getFirst().getDeltaMovement();
            drops.getFirst().discard();
            if (!(velocity.distanceToSqr(new Vec3(0, 0, -0.05)) < 1e-8)) {
                throw helper.assertionException("Saw did not eject north: " + velocity);
            }
        });
    }

    @GameTest(maxTicks = 120)
    public void plotProgressOnlyReachesNearbyPlayers(GameTestHelper helper) {
        withCutter(helper, 12, false, (body, origin) -> {
            var level = helper.getLevel();
            var target = body.getPlot().getCenterBlock().east();
            level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
            var near = helper.makeMockServerPlayerInLevel();
            var far = helper.makeMockServerPlayerInLevel();
            var nearConnection = near.connection;
            var farConnection = far.connection;
            try {
                near.setPos(Vec3.atCenterOf(origin).add(0, 0, 5));
                far.setPos(Vec3.atCenterOf(origin).add(0, 0, 48));
                var nearby = new ProgressListener(near);
                var distant = new ProgressListener(far);
                level.destroyBlockProgress(-91, target, 4);
                if (!target.equals(nearby.received) || distant.received != null) {
                    throw helper.assertionException("Wrong plot progress recipients: " + nearby.received + ", " + distant.received);
                }
            } finally {
                near.connection = nearConnection;
                far.connection = farConnection;
                level.getServer().getPlayerList().remove(near);
                level.getServer().getPlayerList().remove(far);
            }
        });
    }

    private static final class ProgressListener extends ServerGamePacketListenerImpl {
        private BlockPos received;

        ProgressListener(ServerPlayer player) {
            super(player.level().getServer(), new Connection(PacketFlow.SERVERBOUND), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override
        public void send(Packet<?> packet) {
            if (packet instanceof ClientboundBlockDestructionPacket progress) received = progress.getPos();
        }
    }

    private static void centerOn(ServerSubLevel body, Vec3 center) {
        var plot = Vec3.atCenterOf(body.getPlot().getCenterBlock());
        var offset = center.subtract(body.logicalPose().transformPosition(plot));
        body.logicalPose().position().add(offset.x, offset.y, offset.z);
        body.updateBoundingBox();
    }

    @GameTest(maxTicks = 120)
    public void rolledDrillChecksUprightVictim(GameTestHelper helper) {
        withCutter(helper, 13, false, (body, origin) -> {
            var level = helper.getLevel();
            var plot = body.getPlot().getCenterBlock();
            var drill = (DrillBlockEntity) level.getBlockEntity(plot);
            drill.setSpeed(256);
            body.logicalPose().orientation().rotationZ(Math.PI / 2);
            var center = Vec3.atCenterOf(origin);
            centerOn(body, center);
            var victim = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
            var health = victim.getHealth();
            // Local up points west. A local upright box hits from the east and
            // misses directly below, the opposite of the physical cow.
            for (var feet : List.of(center.add(1.05, 0, 0), center.add(0, -1.05, 0))) {
                victim.setPos(feet);
                SubLevelHelper.pushEntityLocal(body, victim);
                try {
                    AllBlocks.MECHANICAL_DRILL.entityInside(drill.getBlockState(), level, plot, victim, null, true);
                } finally {
                    SubLevelHelper.popEntityLocal(body, victim);
                }
                if ((victim.getHealth() < health) != (feet.y < center.y)) {
                    throw helper.assertionException("Wrong rolled cutter damage at " + feet);
                }
            }
        });
    }

    private static void withCutter(GameTestHelper helper, int chunk, boolean saw,
                                   BiConsumer<ServerSubLevel, BlockPos> check) {
        PhysicsTestChunk.run(helper, chunk, fixture -> {
            var level = helper.getLevel();
            var origin = new BlockPos(16 * chunk + 6, 70, 24);
            fixture.clearOnCleanup(origin.north(), origin.east().south().above());
            var cutter = saw ? AllBlocks.MECHANICAL_SAW : AllBlocks.MECHANICAL_DRILL;
            level.setBlockAndUpdate(origin, cutter.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin), new BoundingBox3i(origin, origin)));
            // Let Create validate the empty kinetic network before supplying test RPM.
            ((KineticBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock())).tick();
            check.accept(body, origin);
            helper.succeed();
        });
    }
}
