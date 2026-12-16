package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.api.entity.FakePlayerHandler;
import com.zurrtum.create.content.contraptions.actors.harvester.HarvesterMovementBehaviour;
import com.zurrtum.create.content.contraptions.bearing.BearingContraption;
import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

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

    private static BlockPos protectedCrop;
    private static int denials;

    static {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (!pos.equals(protectedCrop) || !FakePlayerHandler.has(player)) return true;
            denials++;
            return false;
        });
    }

    @GameTest(maxTicks = 120)
    public void bearingBladeVisitsOneAuthorizedCellAtItsActivePoint(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 37, fixture -> {
            var level = helper.getLevel();
            var origin = new BlockPos(599, 70, 24);
            var base = origin.below();
            fixture.clearOnCleanup(base, origin.east());
            level.setBlockAndUpdate(base, Blocks.SPRUCE_PLANKS.defaultBlockState());
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, base,
                    List.of(base), new BoundingBox3i(base, base)));
            body.logicalPose().position().add(0.25, 0, 0);
            body.updateBoundingBox();
            var local = body.getPlot().getCenterBlock().above();
            var mature = Blocks.WHEAT.defaultBlockState().setValue(BlockStateProperties.AGE_7, 7);
            for (var pos : List.of(origin, origin.east())) {
                level.setBlockAndUpdate(pos.below(), Blocks.FARMLAND.defaultBlockState());
                level.setBlockAndUpdate(pos, mature);
            }
            var drops = new ArrayList<ItemStack>();
            var blade = new HarvesterMovementBehaviour() {
                @Override
                public void collectOrDropItem(MovementContext context, ItemStack stack) {
                    if (!stack.isEmpty()) drops.add(stack);
                }
            };
            var state = AllBlocks.MECHANICAL_HARVESTER.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
            var context = new MovementContext(level, new StructureBlockInfo(BlockPos.ZERO, state, null), new BearingContraption());
            // Center projects to +0.75; Create's active point projects to +1.20.
            context.position = Vec3.atCenterOf(local).add(blade.getActiveAreaOffset(context));
            protectedCrop = origin.east();
            denials = 0;
            try {
                blade.visitNewPosition(context, local);
                if (denials != 1 || !drops.isEmpty() || level.getBlockState(origin) != mature
                        || level.getBlockState(origin.east()) != mature) {
                    throw helper.assertionException("Protected crop changed, dropped items or missed permission check: " + denials);
                }
            } finally {
                protectedCrop = null;
            }

            // A non-crop in the blade's own grid now overlaps the world crop. Only the leaves should be cut.
            level.setBlockAndUpdate(local, Blocks.OAK_LEAVES.defaultBlockState());
            blade.visitNewPosition(context, local);
            if (!level.getBlockState(local).isAir() || drops.size() != 1 || !drops.getFirst().is(Items.OAK_LEAVES)
                    || level.getBlockState(origin) != mature || level.getBlockState(origin.east()) != mature) {
                throw helper.assertionException("Expected exactly one plot-local cut, got " + drops);
            }
            // The local edit re-centers the plot's pose around its changed mass.
            var shift = body.logicalPose().transformPosition(context.position);
            body.logicalPose().position().add(origin.getX() + 1.2 - shift.x, 0, 0);
            body.updateBoundingBox();
            blade.visitNewPosition(context, local);
            if (level.getBlockState(origin) != mature || level.getBlockState(origin.east()) != Blocks.WHEAT.defaultBlockState()
                    || drops.stream().noneMatch(stack -> stack.is(Items.WHEAT))) {
                throw helper.assertionException("Active point missed projected wheat: " + drops + ", states="
                        + level.getBlockState(origin) + "/" + level.getBlockState(origin.east()));
            }
            helper.succeed();
        });
    }

    private static void tickBlades(ServerSubLevel body) {
        body.updateBoundingBox();
        for (var actor : body.getPlot().getBlockEntityActors()) actor.sable$tick(body);
    }
}
