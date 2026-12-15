package dev.teto.pair;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.small.BasePropellerBlock;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Ten independent twins, continuously re-launched while the observers edit the main plot. */
final class PairFleet {
    static final int SIZE = 10;
    static final int PERIOD = 60;
    private record Plane(BlockPos source, BlockPos plot, ServerSubLevel body) {}
    private final List<Plane> planes = new ArrayList<>();
    final PairFlights peaks = new PairFlights();
    private int flights;

    void tick(ServerLevel level, int tick) throws Exception {
        for (var plane : planes) peaks.sample(plane.body, 0);
        switch (tick % PERIOD) {
            case 0 -> {
                checkGround(level);
                for (int i = 0; i < SIZE; i++) prepare(level, site(i));
            }
            case 15 -> {
                for (int i = 0; i < SIZE; i++) {
                    var pos = site(i);
                    var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, pos, pos, true, true);
                    if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel body)) {
                        throw new AssertionError("Missing aircraft at " + pos);
                    }
                    planes.add(new Plane(pos, pos.offset(assembly.offset()), body));
                }
            }
            case 35, 38, 41, 44 -> {
                int age = tick % PERIOD - 15;
                for (var plane : planes) {
                    reverse(level, plane.plot.west().above(), age == 20);
                    reverse(level, plane.plot.east().above(), age == 26);
                }
            }
            case 45 -> {
                for (var plane : planes) {
                    var center = plane.body.logicalPose().transformPosition(Vec3.atCenterOf(plane.plot));
                    if (!(center.y > plane.source.getY() + 1.5) || plane.body.getTrackingPlayers().size() != 2) {
                        throw new AssertionError("Flight failed: " + plane.source + " -> " + center
                                + " tracking=" + plane.body.getTrackingPlayers().size());
                    }
                }
            }
            case 55, 59 -> {
                // Compare an abrupt removal with the same trajectory held through the interpolation delay.
                boolean hold = Boolean.getBoolean("teto.holdPeak");
                if (tick % PERIOD == 55 && hold) {
                    var staff = PhysicsStaffServerHandler.get(level);
                    for (var plane : planes) staff.toggleLock(plane.body.getUniqueId());
                    return;
                }
                for (var plane : planes) {
                    SimAssemblyHelper.disassembleSubLevel(level, plane.body, plane.plot, plane.source, Rotation.NONE, false);
                    if (!level.getBlockState(plane.source).is(SimBlocks.WHITE_SYMMETRIC_SAIL.get())
                            || !level.isEmptyBlock(plane.plot)) throw new AssertionError("Missing or duplicate wing");
                    flights++;
                }
                planes.clear();
            }
        }
    }

    private static void reverse(ServerLevel level, BlockPos pos, boolean reverse) {
        level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(BasePropellerBlock.REVERSED, reverse));
    }

    void checkGround(ServerLevel level) {
        if (!planes.isEmpty() || SubLevelContainer.getContainer(level).getAllSubLevels().size() != 1) {
            throw new AssertionError("Aircraft remain after flight " + flights);
        }
    }

    private static BlockPos site(int i) {
        return new BlockPos(-12 + (i % 5) * 10, 160, 2 + i / 5 * 12);
    }

    private void prepare(ServerLevel level, BlockPos center) {
        // Reuse the restored blocks and glue instead of adding duplicate glue each cycle.
        if (flights != 0) return;
        for (int x = -3; x <= 3; x++) {
            var pos = center.offset(x, 0, 0);
            if (Math.abs(x) == 1) {
                level.setBlockAndUpdate(pos, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.UP));
                ((CreativeMotorBlockEntity) level.getBlockEntity(pos)).generatedSpeed.setValue(-256);
                level.setBlockAndUpdate(pos.above(), AeroBlocks.ANDESITE_PROPELLER.getDefaultState()
                        .setValue(BlockStateProperties.FACING, Direction.UP));
            } else {
                level.setBlockAndUpdate(pos, SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState()
                        .setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            }
        }
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(center.west(3), center.east(3).above())));
    }
}
