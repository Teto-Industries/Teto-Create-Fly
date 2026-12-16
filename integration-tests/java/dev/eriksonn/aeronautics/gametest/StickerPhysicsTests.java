package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.chassis.StickerBlock;
import com.zurrtum.create.content.contraptions.chassis.StickerBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.mixinterface.compatibility.create.StickerBlockEntityExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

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
            if (!sticker.isBlockStateExtended() || !Double.isFinite(drop) || Math.abs(drop) > 0.1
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
                if (sticker.isBlockStateExtended() || !Double.isFinite(drop) || drop < 1.5
                        || sticker.getUpdateTag(level.registryAccess()).getBooleanOr("SableHasConstraint", false)) {
                    throw helper.assertionException("Retracted sticker did not release the plot: drop=" + drop);
                }
            } finally {
                body.markRemoved();
            }
            helper.succeed();
        });
    }

    @GameTest(skyAccess = true)
    public void stickerRejectsReusedPlotOnReload(GameTestHelper helper) {
        var level = helper.getLevel();
        var container = SubLevelContainer.getContainer(level);
        var load = helper.absolutePos(new BlockPos(2, 4, 2));
        var first = assembleStone(level, load);
        var slot = first.getPlot().getCenterBlock();
        var body = first;
        try {
            var sticker = attach(helper, load);
            var saved = sticker.saveWithFullMetadata(level.registryAccess());
            level.removeBlock(load.above(), false);
            container.removeSubLevel(first, SubLevelRemovalReason.REMOVED);
            // Same address, support, and world pose: only the UUID distinguishes the replacement.
            body = assembleStone(level, load);
            if (!slot.equals(body.getPlot().getCenterBlock()) || first.getUniqueId().equals(body.getUniqueId())) {
                throw helper.assertionException("Expected a new body in the original slot");
            }
            var restored = placeSticker(level, load);
            restored.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            for (int tick = 0; tick < 2; tick++) {
                restored.tick();
                if (((StickerBlockEntityExtension) restored).sable$getConstraint() != null) {
                    throw helper.assertionException("Reloaded sticker captured a replacement body");
                }
            }
        } finally {
            level.removeBlock(load.above(), false);
            if (container.getSubLevel(body.getUniqueId()) == body) {
                container.removeSubLevel(body, SubLevelRemovalReason.REMOVED);
            }
        }
        helper.succeed();
    }

    @GameTest(skyAccess = true)
    public void stickerRejectsDistantAnchorsOnReload(GameTestHelper helper) {
        var level = helper.getLevel();
        var load = helper.absolutePos(new BlockPos(2, 4, 2));
        var body = assembleStone(level, load);
        var container = SubLevelContainer.getContainer(level);
        try {
            var sticker = attach(helper, load);
            var saved = sticker.saveWithFullMetadata(level.registryAccess());
            level.removeBlock(load.above(), false);
            var pose = body.logicalPose();
            pose.position().add(4, 0, 0);
            container.physicsSystem().getPipeline().teleport(body, pose.position(), pose.orientation());
            body.updateBoundingBox();
            var restored = placeSticker(level, load);
            restored.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            restored.tick();
            if (((StickerBlockEntityExtension) restored).sable$getConstraint() != null) {
                throw helper.assertionException("Sticker pulled a distant plot back to its saved anchor");
            }
        } finally {
            level.removeBlock(load.above(), false);
            container.removeSubLevel(body, SubLevelRemovalReason.REMOVED);
        }
        helper.succeed();
    }

    @GameTest(skyAccess = true)
    public void wrenchTurnReleasesExtendedSticker(GameTestHelper helper) {
        var level = helper.getLevel();
        var load = helper.absolutePos(new BlockPos(2, 4, 2));
        var body = assembleStone(level, load);
        try {
            var sticker = attach(helper, load);
            var handle = ((StickerBlockEntityExtension) sticker).sable$getConstraint();
            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AllItems.WRENCH));
            var hit = new BlockHitResult(Vec3.atCenterOf(load.above()), Direction.EAST, load.above(), false);
            AllItems.WRENCH.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            if (!sticker.isBlockStateExtended() || sticker.getBlockState().getValue(StickerBlock.FACING) == Direction.DOWN
                    || handle.isValid() || ((StickerBlockEntityExtension) sticker).sable$getConstraint() != null) {
                throw helper.assertionException("Wrench did not release the old constraint on rotation");
            }
        } finally {
            level.removeBlock(load.above(), false);
            SubLevelContainer.getContainer(level).removeSubLevel(body, SubLevelRemovalReason.REMOVED);
        }
        helper.succeed();
    }

    private static ServerSubLevel assembleStone(ServerLevel level, BlockPos load) {
        level.setBlockAndUpdate(load, Blocks.STONE.defaultBlockState());
        return SubLevelAssemblyHelper.assembleBlocks(level, load, List.of(load), new BoundingBox3i(load, load));
    }

    private static StickerBlockEntity placeSticker(ServerLevel level, BlockPos load) {
        level.setBlockAndUpdate(load.above(), AllBlocks.STICKER.defaultBlockState()
                .setValue(StickerBlock.FACING, Direction.DOWN).setValue(StickerBlock.EXTENDED, true));
        return (StickerBlockEntity) level.getBlockEntity(load.above());
    }

    private static StickerBlockEntity attach(GameTestHelper helper, BlockPos load) {
        var sticker = placeSticker(helper.getLevel(), load);
        sticker.tick();
        var handle = ((StickerBlockEntityExtension) sticker).sable$getConstraint();
        if (handle == null || !handle.isValid()) {
            throw helper.assertionException("Sticker did not acquire the initial plot");
        }
        return sticker;
    }
}
