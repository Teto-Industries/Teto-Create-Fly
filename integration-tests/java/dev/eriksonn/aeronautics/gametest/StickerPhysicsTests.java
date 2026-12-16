package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.chassis.StickerBlock;
import com.zurrtum.create.content.contraptions.chassis.StickerBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

public final class StickerPhysicsTests {
    @GameTest(maxTicks = 60, skyAccess = true)
    public void ceilingStickerHoldsAndReleasesFallingPlot(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos load = helper.absolutePos(new BlockPos(2, 4, 2));
        final BlockPos ceiling = load.above();
        final BlockPos power = ceiling.east();
        level.setBlockAndUpdate(load.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(load, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(ceiling, AllBlocks.STICKER.defaultBlockState().setValue(StickerBlock.FACING, Direction.DOWN));
        final StickerBlockEntity sticker = (StickerBlockEntity) level.getBlockEntity(ceiling);
        final ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(level, load, List.of(load), new BoundingBox3i(load, load));
        final double initialY = body.logicalPose().position().y();
        level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.runAfterDelay(5, () -> {
            level.removeBlock(power, false);
            level.removeBlock(load.below(), false);
        });
        helper.runAfterDelay(20, () -> {
            final double drop = initialY - body.logicalPose().position().y();
            if (!sticker.isBlockStateExtended() || Math.abs(drop) > 0.1
                    || !sticker.getUpdateTag(level.registryAccess()).getBooleanOr("SableHasConstraint", false)) {
                body.markRemoved();
                throw helper.assertionException("Ceiling sticker did not hold the unsupported plot: drop=" + drop);
            }
            // Stickers toggle on rising edges; losing power alone must not release the load.
            level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        helper.runAfterDelay(35, () -> {
            try {
                final double drop = initialY - body.logicalPose().position().y();
                if (sticker.isBlockStateExtended() || drop < 1.5
                        || sticker.getUpdateTag(level.registryAccess()).getBooleanOr("SableHasConstraint", false)) {
                    throw helper.assertionException("Retracted sticker did not release the plot: drop=" + drop);
                }
            } finally {
                body.markRemoved();
            }
            helper.succeed();
        });
    }
}
