package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.redstone.contact.RedstoneContactBlock;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.List;

public final class ContactPhysicsTests {
    @GameTest(maxTicks = 110)
    public void redstoneContactsFollowMovingPlot(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 7, fixture -> checkPair(helper, fixture, new BlockPos(118, 70, 24), false));
    }

    @GameTest(maxTicks = 110)
    public void movingContactRestoresLegacyTerrainTicker(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 17, fixture -> checkPair(helper, fixture, new BlockPos(278, 70, 24), true));
    }

    private static void checkPair(GameTestHelper helper, PhysicsTestChunk fixture, BlockPos pad, boolean legacy) {
        final var level = helper.getLevel();
        final BlockPos source = pad.above();
        fixture.clearOnCleanup(pad, source.east(2));
        final var contact = AllBlocks.REDSTONE_CONTACT.defaultBlockState();
        level.setBlockAndUpdate(source, contact.setValue(RedstoneContactBlock.FACING, Direction.DOWN));
        final var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, source,
                List.of(source), new BoundingBox3i(source, source)));
        final BlockPos plot = body.getPlot().getCenterBlock();

        // The contacts never share a block grid, even during placement.
        level.setBlockAndUpdate(pad, contact.setValue(RedstoneContactBlock.FACING, Direction.UP));
        level.setBlockAndUpdate(pad.east(2), Blocks.STONE.defaultBlockState());
        final var chunk = level.getChunkAt(pad);
        if (legacy) {
            level.removeBlockEntity(pad);
            // Level.getBlockEntity would itself create and register the missing ticker.
            if (chunk.getBlockEntity(pad, LevelChunk.EntityCreationType.CHECK) != null) {
                throw helper.assertionException("Legacy contact still has a block entity");
            }
        }
        helper.runAfterDelay(8, () -> {
            if (chunk.getBlockEntity(pad, LevelChunk.EntityCreationType.CHECK) == null) {
                throw helper.assertionException("Terrain contact has no ticker after pairing");
            }
            checkPower(helper, pad, true);
            checkPower(helper, plot, true);
            final var pose = body.logicalPose();
            pose.position().add(2, 0, 0);
            SubLevelPhysicsSystem.get(level).getPipeline().teleport(body, pose.position(), pose.orientation());
            body.updateLastPose();
            body.updateBoundingBox();
            helper.runAfterDelay(5, () -> {
                checkPower(helper, pad, false);
                checkPower(helper, plot, false);
                helper.succeed();
            });
        });
    }

    private static void checkPower(final GameTestHelper helper, final BlockPos pos, final boolean expected) {
        final var state = helper.getLevel().getBlockState(pos);
        final int signal = helper.getLevel().getSignal(pos, Direction.NORTH);
        if (!state.is(AllBlocks.REDSTONE_CONTACT) || state.getValue(RedstoneContactBlock.POWERED) != expected
                || signal != (expected ? 15 : 0)) {
            throw helper.assertionException("Expected powered=" + expected + " at " + pos + ", got " + state
                    + " with signal " + signal);
        }
    }
}
