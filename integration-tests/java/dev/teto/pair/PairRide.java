package dev.teto.pair;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.actors.seat.SeatBlock;
import com.zurrtum.create.content.contraptions.actors.seat.SeatEntity;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;

/** A floor throttle between two gearshifts controls both vertical propellers. */
final class PairRide {
    private static final BlockPos SITE = new BlockPos(8, 160, 8);
    private int age;
    private ServerSubLevel body;
    private BlockPos lever;
    private boolean flying;
    private double peak;

    boolean finished(ServerLevel level) throws Exception {
        if (++age == 1) build(level);
        if (age == 20) {
            var assembly = SimAssemblyHelper.assembleFromSingleBlock(level, SITE, SITE, true, true);
            body = (ServerSubLevel) assembly.subLevel();
            lever = SITE.offset(assembly.offset()).above();
            PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
            new Pair(body.getUniqueId(), lever).publish();
        }
        if (age == 30) {
            for (var player : level.players()) {
                var seat = seat(lever, player);
                player.teleportTo(8.5, 161, seat.getZ() - lever.getZ() + 8.5);
                SeatBlock.sitDown(level, seat, player);
            }
            Files.createFile(Pair.SYNC.resolve("boarded"));
        }
        if (age < 32) return false;
        int power = ((ThrottleLeverBlockEntity) level.getBlockEntity(lever)).getState();
        var left = speed(level, lever.west().above());
        var right = speed(level, lever.east().above());
        double y = body.logicalPose().transformPosition(Vec3.atCenterOf(lever)).y;
        if (age % 10 == 0) System.out.println("TETO_PAIR_RIDE age=" + age + " y=" + y + " power=" + power
                + " rpm=" + left + "/" + right + " riders=" + level.players().stream().map(Player::position).toList());
        if (age > 220 || !(y > 140 && y < 260)) throw new AssertionError("No controlled flight: " + y);
        for (var player : level.players()) {
            if (!aboard(body, lever, player)) throw new AssertionError("Lost rider " + player.position());
        }
        if (!flying && power == 15 && left == -256 && right == -256) {
            PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
            flying = true;
        }
        peak = Math.max(peak, y);
        if (!flying || peak < 165 || y > peak - 1 || power != 0 || left != 256 || right != 256) return false;
        if (!Files.exists(Pair.SYNC.resolve("PairFirst-flight")) || !Files.exists(Pair.SYNC.resolve("PairLate-flight"))) return false;
        System.out.println("TETO_PAIR_RIDE_OK peak=" + peak + " y=" + y + " rpm=" + left + "/" + right);
        return true;
    }

    private static float speed(ServerLevel level, BlockPos pos) {
        return ((KineticBlockEntity) level.getBlockEntity(pos)).getSpeed();
    }

    private static BlockPos seat(BlockPos lever, Player player) {
        return player.getGameProfile().name().equals("PairFirst") ? lever.south() : lever.north();
    }

    static boolean aboard(SubLevel body, BlockPos lever, Player player) {
        var seat = seat(lever, player);
        return player.getVehicle() instanceof SeatEntity vehicle && vehicle.blockPosition().equals(seat)
                && player.position().distanceTo(body.logicalPose().transformPosition(Vec3.atBottomCenterOf(seat))) < 1;
    }

    private static void build(ServerLevel level) {
        var seat = BuiltInRegistries.BLOCK.getValue(Identifier.parse("create:red_seat"));
        level.setBlockAndUpdate(SITE, Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(SITE.above(), SimBlocks.THROTTLE_LEVER.getDefaultState()
                .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
        for (int sign : new int[]{-1, 1}) {
            var motor = SITE.offset(sign, 0, 0);
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(256);
            level.setBlockAndUpdate(motor.above(), AllBlocks.GEARSHIFT.defaultBlockState()
                    .setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            level.setBlockAndUpdate(motor.above(2), AeroBlocks.ANDESITE_PROPELLER.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            var support = SITE.offset(0, 0, sign);
            level.setBlockAndUpdate(support, Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(support.above(), seat.defaultBlockState());
        }
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(SITE.west().north(), SITE.east().south().above(2))));
    }
}
