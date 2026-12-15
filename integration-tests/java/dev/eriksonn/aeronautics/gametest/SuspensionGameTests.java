package dev.eriksonn.aeronautics.gametest;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.ryanhcode.offroad.Offroad;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.content.components.TireLike;
import dev.ryanhcode.offroad.index.OffroadBlocks;
import dev.ryanhcode.offroad.index.OffroadDataComponents;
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
import java.util.function.BiConsumer;

public final class SuspensionGameTests {
    @GameTest(maxTicks = 20, skyAccess = true)
    public void smallTireDrivesOnlyWhenSupported(final GameTestHelper helper) {
        withDrivenWheel(helper, (body, wheel) -> {
            // Sample before gravity can close the gap: 1.50 - 0.75 radius - 0.65 travel = 0.10 air.
            final double suspended = driveStep(helper, body, wheel).z();
            helper.setBlock(FLOOR.above(), Blocks.STONE_SLAB);
            final double supported = driveStep(helper, body, wheel).z();
            helper.assertTrue(supported > 1e-6, Component.literal("No forward drive on slab: " + supported));
            helper.assertTrue(Math.abs(suspended) < 1e-8,
                    Component.literal("Wheel drove across a 0.10-block air gap: " + suspended));
        });
    }

    @GameTest(maxTicks = 20, skyAccess = true)
    public void pitchedTireCannotDriveOnLandingImpulse(final GameTestHelper helper) {
        helper.setBlock(FLOOR.north(), Blocks.STONE);
        helper.setBlock(FLOOR.south(), Blocks.STONE);
        withDrivenWheel(helper, (body, wheel) -> {
            // All three rays see the road. The center is 1.43 / cos(0.19) > 1.40
            // above it, but the spring's one-block pitch lever already carries load.
            body.logicalPose().position().add(0, -0.07, 0);
            body.logicalPose().orientation().rotateX(0.19);
            final Vector3d impulse = driveStep(helper, body, wheel);
            helper.assertTrue(impulse.y() > 1e-6, Component.literal("Missing landing impulse: " + impulse));
            helper.assertTrue(Math.abs(impulse.z()) < 1e-8,
                    Component.literal("Pitched tire drove through air: " + impulse));
        });
    }

    @GameTest(maxTicks = 20, skyAccess = true)
    public void customTireReachesBeyondFiveBlocksButNotThroughAir(final GameTestHelper helper) {
        withDrivenWheel(helper, (body, wheel) -> {
            wheel.getHeldItem().set(OffroadDataComponents.TIRE, new TireLike(5.0f));
            body.logicalPose().position().add(0, 5, 0);
            final Vector3d miss = driveStep(helper, body, wheel);
            helper.assertTrue(miss.lengthSquared() < 1e-12, Component.literal("Phantom tire support: " + miss));
            body.logicalPose().position().add(0, -1, 0);
            final Vector3d hit = driveStep(helper, body, wheel);
            helper.assertTrue(hit.z() > 1e-6, Component.literal("No drive on road 5.5 blocks below: " + hit));
        });
    }

    @GameTest
    public void invalidTireRadiiAreRejected(final GameTestHelper helper) {
        final JsonObject data = new JsonObject();
        for (float radius : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY}) {
            data.addProperty("radius", radius);
            if (TireLike.CODEC.parse(JsonOps.INSTANCE, data).isSuccess()) {
                throw helper.assertionException("Accepted invalid tire radius: " + radius);
            }
        }
        helper.succeed();
    }

    private static final BlockPos MOUNT = new BlockPos(2, 3, 2);
    private static final BlockPos FLOOR = MOUNT.east().below(2);

    private static void withDrivenWheel(final GameTestHelper helper,
                                        final BiConsumer<ServerSubLevel, WheelMountBlockEntity> test) {
        helper.setBlock(FLOOR, Blocks.STONE);
        helper.setBlock(MOUNT, OffroadBlocks.WHEEL_MOUNT.getDefaultState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        final BlockPos worldMount = helper.absolutePos(MOUNT);
        final ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(helper.getLevel(), worldMount,
                List.of(worldMount), new BoundingBox3i(worldMount, worldMount));
        try {
            if (!(helper.getLevel().getBlockEntity(body.getPlot().getCenterBlock()) instanceof WheelMountBlockEntity wheel)) {
                throw helper.assertionException("Wheel mount missing from assembled plot");
            }
            wheel.getInventory().setItem(0, BuiltInRegistries.ITEM.getOptional(Offroad.path("small_tire"))
                    .orElseThrow().getDefaultInstance());
            wheel.setSpeed(64);
            test.accept(body, wheel);
        } finally {
            body.markRemoved();
        }
        helper.succeed();
    }

    private static Vector3d driveStep(final GameTestHelper helper, final ServerSubLevel body,
                                    final WheelMountBlockEntity wheel) {
        final RigidBodyHandle handle = RigidBodyHandle.of(body);
        wheel.sable$physicsTick(body, handle, 0.01);
        // Sample the drive impulse before Rapier integrates it with gravity and chassis motion.
        try {
            var force = WheelMountBlockEntity.class.getDeclaredField("queuedForce");
            force.setAccessible(true);
            return body.logicalPose().orientation().transform(new Vector3d((Vector3d) force.get(wheel)));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        } finally {
            WheelMountBlockEntity.applyAllBatchedForces(helper.getLevel(), 0.01);
        }
    }
}
