package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.offroad.Offroad;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.index.OffroadBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;

import java.util.List;

public final class SuspensionGameTests {
    @GameTest(maxTicks = 20, skyAccess = true)
    public void smallTireDrivesOnlyWhenSupported(final GameTestHelper helper) {
        final BlockPos mount = new BlockPos(2, 3, 2);
        final BlockPos floor = mount.east().below(2);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(mount, OffroadBlocks.WHEEL_MOUNT.getDefaultState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        final BlockPos worldMount = helper.absolutePos(mount);
        final ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(helper.getLevel(), worldMount,
                List.of(worldMount), new BoundingBox3i(worldMount, worldMount));
        try {
            if (!(helper.getLevel().getBlockEntity(body.getPlot().getCenterBlock()) instanceof WheelMountBlockEntity wheel)) {
                throw helper.assertionException("Wheel mount missing from assembled plot");
            }
            wheel.getInventory().setItem(0, BuiltInRegistries.ITEM.getOptional(Offroad.path("small_tire"))
                    .orElseThrow().getDefaultInstance());
            wheel.setSpeed(64);

            // Sample before gravity can close the gap: 1.50 - 0.75 radius - 0.65 travel = 0.10 air.
            final double suspended = driveStep(helper, body, wheel);
            helper.setBlock(floor.above(), Blocks.STONE_SLAB);
            final double supported = driveStep(helper, body, wheel);
            helper.assertTrue(supported > 1e-6, Component.literal("No forward drive on slab: " + supported));
            helper.assertTrue(Math.abs(suspended) < 1e-8,
                    Component.literal("Wheel drove across a 0.10-block air gap: " + suspended));
        } finally {
            body.markRemoved();
        }
        helper.succeed();
    }

    private static double driveStep(final GameTestHelper helper, final ServerSubLevel body,
                                    final WheelMountBlockEntity wheel) {
        final RigidBodyHandle handle = RigidBodyHandle.of(body);
        wheel.sable$physicsTick(body, handle, 0.01);
        // Sample the drive impulse before Rapier integrates it with gravity and chassis motion.
        try {
            var force = WheelMountBlockEntity.class.getDeclaredField("queuedForce");
            force.setAccessible(true);
            return ((Vector3d) force.get(wheel)).z();
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        } finally {
            WheelMountBlockEntity.applyAllBatchedForces(helper.getLevel(), 0.01);
        }
    }
}
