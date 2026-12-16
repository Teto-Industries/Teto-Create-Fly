package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;

public final class MobileHarvestTests {
    @GameTest(maxTicks = 120)
    public void hullHarvestersReplantMatureWheatAndSpareGuardRow(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 31, fixture -> {
            var level = helper.getLevel();
            var origin = new BlockPos(499, 70, 23);
            var end = origin.east(8).south(2);
            var field = new AABB(origin).minmax(new AABB(end)).inflate(2);
            fixture.clearOnCleanup(origin.west().below(), end);
            fixture.onCleanup(() -> level.getEntitiesOfClass(ItemEntity.class, field).forEach(ItemEntity::discard));

            var module = new ArrayList<BlockPos>();
            var blade = AllBlocks.MECHANICAL_HARVESTER.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
            for (int lane = 0; lane < 3; lane++) {
                var pos = origin.south(lane);
                level.setBlockAndUpdate(pos.west(), Blocks.SPRUCE_PLANKS.defaultBlockState());
                level.setBlockAndUpdate(pos, blade);
                module.add(pos.west());
                module.add(pos);
            }
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, origin.west(), module,
                    new BoundingBox3i(origin.west(), origin.south(2))));
            var wheat = Blocks.WHEAT.defaultBlockState();
            var mature = wheat.setValue(BlockStateProperties.AGE_7, 7);
            var guard = wheat.setValue(BlockStateProperties.AGE_7, 4);
            for (var pos : BlockPos.betweenClosed(origin, end)) {
                level.setBlockAndUpdate(pos.below().immutable(), Blocks.FARMLAND.defaultBlockState());
                level.setBlockAndUpdate(pos.immutable(), pos.getX() == end.getX() ? guard : mature);
            }

            // Script the plot pose synchronously so random crop ticks cannot affect the guard or replants.
            tickBlades(body);
            if (level.getBlockState(origin) != wheat) throw helper.assertionException("First blade missed ripe wheat");
            level.setBlockAndUpdate(origin, mature);
            tickBlades(body);
            if (level.getBlockState(origin) != mature) throw helper.assertionException("Stationary blade harvested twice");
            level.setBlockAndUpdate(origin, wheat);
            for (int direction : new int[]{1, -1}) {
                for (int step = 0; step < 8; step++) {
                    body.logicalPose().position().add(direction, 0, 0);
                    tickBlades(body);
                }
            }
            for (var pos : BlockPos.betweenClosed(origin, end)) {
                var expected = pos.getX() == end.getX() ? guard : wheat;
                if (level.getBlockState(pos) != expected) {
                    throw helper.assertionException("Expected " + expected + " at " + pos + ", got " + level.getBlockState(pos));
                }
            }
            int drops = level.getEntitiesOfClass(ItemEntity.class, field).stream().distinct().map(ItemEntity::getItem)
                    .filter(stack -> stack.is(Items.WHEAT)).mapToInt(stack -> stack.getCount()).sum();
            if (drops != 24) throw helper.assertionException("Expected 24 loose wheat over the field, got " + drops);
            helper.succeed();
        });
    }

    private static void tickBlades(ServerSubLevel body) {
        body.updateBoundingBox();
        for (var actor : body.getPlot().getBlockEntityActors()) actor.sable$tick(body);
    }
}
