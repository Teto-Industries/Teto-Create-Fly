package dev.teto.pair;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Script the trajectory, not the workload: the body stays unlocked and the plot ticks normally. */
final class PairAirship {
    private static final BlockPos SITE = new BlockPos(8, 268, -11);
    private static final BlockPos HOVER = SITE.above(24);
    private static final BlockPos GROUND = HOVER.offset(1, -5, 4);
    private static final int RPM = -128;
    private static final int[] DRIVES = {-9, -3, 3, 9};
    private int age, flightTicks;
    private ServerSubLevel body;
    private BlockPos plot;
    private Vector3d origin;
    private Vec3 target;

    // Keep construction, hover and 80 extra moving ticks outside the pair edit counters.
    boolean ready(ServerLevel level) throws Exception {
        if (++age == 1) build(level);
        if (age == 21) {
            var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, SITE, SITE, true, true);
            if (assembly == null || !(assembly.subLevel() instanceof ServerSubLevel ship)) {
                throw new AssertionError("Airship assembly failed");
            }
            body = ship;
            plot = SITE.offset(assembly.offset());
            level.setBlockAndUpdate(GROUND, Blocks.STONE.defaultBlockState());
            origin = new Vector3d(body.logicalPose().position()).add(0, 24, 0);
            // Flood only the sealed ballast tank on the plot, never the source terrain.
            for (int x = -8; x <= 8; x++) {
                level.setBlockAndUpdate(plot.offset(x, 1, 0), Blocks.OAK_SLAB.defaultBlockState()
                        .setValue(BlockStateProperties.WATERLOGGED, true));
            }
        }
        if (age < 21) return false;
        if (age < 41) {
            move(level, 0, 0, 0);
            return false;
        }
        if (age == 41) verifyHover(level);
        if (flightTicks == 80) return true;
        fly(level);
        return false;
    }

    private static void build(ServerLevel level) {
        // 25 x 9 x 13 minus a 23 x 7 x 11 cavity = 1,154 shell blocks.
        for (int x = -12; x <= 12; x++) {
            for (int y = 0; y <= 8; y++) {
                for (int z = -6; z <= 6; z++) {
                    if (Math.abs(x) == 12 || Math.abs(z) == 6 || y == 0 || y == 8) {
                        level.setBlockAndUpdate(SITE.offset(x, y, z), Blocks.OAK_PLANKS.defaultBlockState());
                    }
                }
            }
        }
        for (int x = -9; x <= 9; x++) {
            for (int z = -1; z <= 1; z++) {
                if (Math.abs(x) == 9 || z != 0) {
                    level.setBlockAndUpdate(SITE.offset(x, 1, z), Blocks.GLASS.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(SITE.offset(x, 2, 0), Blocks.GLASS.defaultBlockState());
            if (x % 2 != 0) {
                for (int z : new int[]{-4, 4}) {
                    level.setBlockAndUpdate(SITE.offset(x, -1, z), Blocks.LANTERN.defaultBlockState()
                            .setValue(BlockStateProperties.HANGING, true));
                }
            }
        }
        for (int x : DRIVES) {
            var motor = SITE.offset(x, 9, 0);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(RPM);
            level.setBlockAndUpdate(motor.above(), AllBlocks.SHAFT.defaultBlockState()
                    .setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            level.setBlockAndUpdate(motor.above(2), AeroBlocks.ANDESITE_PROPELLER.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
        }
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(
                SITE.offset(-12, -1, -6), SITE.offset(12, 11, 6))));
    }

    private void verifyHover(ServerLevel level) {
        int hull = 0, lamps = 0;
        for (var pos : BlockPos.betweenClosed(plot.offset(-12, -1, -6), plot.offset(12, 8, 6))) {
            var state = level.getBlockState(pos);
            if (state.is(Blocks.OAK_PLANKS)) hull++;
            if (state.is(Blocks.LANTERN)) lamps++;
        }
        if (hull != 1154 || lamps != 20 || !level.isEmptyBlock(plot.above(4))) {
            throw new AssertionError("Incomplete hull=" + hull + " lanterns=" + lamps);
        }
        for (int x = -8; x <= 8; x++) {
            if (!level.getBlockState(plot.offset(x, 1, 0)).getValue(BlockStateProperties.WATERLOGGED)) {
                throw new AssertionError("Dry ballast at " + x);
            }
        }
        var lamp = HOVER.offset(1, -1, 4);
        int light = level.getBrightness(LightLayer.BLOCK, GROUND.above());
        if (!level.isEmptyBlock(lamp) || light != 12) throw new AssertionError("Parent light below " + lamp + ": " + light);
        level.setBlockAndUpdate(plot.offset(1, 9, 4), Blocks.REDSTONE_WIRE.defaultBlockState());
        System.out.println("TETO_PAIR_AIRSHIP hover hull=" + hull + " lanterns=" + lamps + " parentLight=" + light);
    }

    net.minecraft.world.level.ChunkPos clockChunk() {
        return net.minecraft.world.level.ChunkPos.containing(plot.offset(0, 9, 4));
    }

    void fly(ServerLevel level) {
        var actual = body.logicalPose().transformPosition(Vec3.atCenterOf(plot));
        if (body.getTrackingPlayers().size() != 2 || !(actual.distanceTo(target) < 1)) {
            throw new AssertionError("Airship tick=" + flightTicks + " at=" + actual + " expected=" + target
                    + " tracking=" + body.getTrackingPlayers());
        }
        for (int x : DRIVES) {
            for (int y = 9; y <= 11; y++) {
                var pos = plot.offset(x, y, 0);
                if (!(level.getBlockEntity(pos) instanceof KineticBlockEntity drive) || drive.getSpeed() != RPM) {
                    throw new AssertionError("Expected " + RPM + " RPM at " + pos + " tick=" + flightTicks);
                }
            }
        }
        // Drive a square wave and check the neighbouring wire, not just the input block.
        if (flightTicks % 5 == 0) {
            var input = plot.offset(0, 9, 4);
            boolean on = flightTicks % 10 == 0;
            level.setBlockAndUpdate(input, (on ? Blocks.REDSTONE_BLOCK : Blocks.STONE).defaultBlockState());
            if (level.getBlockState(input.east()).getValue(BlockStateProperties.POWER) != (on ? 15 : 0)) {
                throw new AssertionError("Airship clock failed at " + flightTicks);
            }
        }
        double angle = 2 * Math.PI * (++flightTicks % 100) / 100;
        move(level, 10 * Math.sin(angle), 2 * Math.sin(2 * angle), 4 * (1 - Math.cos(angle)));
    }

    private void move(ServerLevel level, double x, double y, double z) {
        var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
        pipeline.resetVelocity(body);
        pipeline.teleport(body, new Vector3d(origin).add(x, y, z), new Quaterniond());
        body.updateBoundingBox();
        target = Vec3.atCenterOf(HOVER).add(x, y, z);
    }

    void remove(ServerLevel level) {
        var container = SubLevelContainer.getContainer(level);
        container.removeSubLevel(body, SubLevelRemovalReason.REMOVED);
        if (container.getSubLevel(body.getUniqueId()) != null || container.getAllSubLevels().size() != 1) {
            throw new AssertionError("Expected only the pair edit plot after airship removal");
        }
        System.out.println("TETO_PAIR_AIRSHIP removed flightTicks=" + flightTicks + " rpm=" + RPM);
        body = null;
    }
}
