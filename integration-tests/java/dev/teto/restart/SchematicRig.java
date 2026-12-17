package dev.teto.restart;

import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.simulated_team.simulated.content.blocks.spring.SpringBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Two terrain swivels. Each carries a glued load and one end of the same horizontal spring. */
public record SchematicRig(BlockPos origin) {
    private static final int SPAN = 5;
    private static final List<Direction> ENDS = List.of(Direction.EAST, Direction.WEST);

    private record Root(BlockPos anchor, Rotation rotation) {
        BlockPos base(Direction end) {
            return end == Direction.EAST ? anchor : anchor.relative(rotation.rotate(Direction.EAST), SPAN);
        }
    }

    private List<Root> roots() {
        return List.of(new Root(origin, Rotation.NONE), new Root(origin.south(5), Rotation.NONE),
                new Root(origin.east(10), Rotation.CLOCKWISE_90),
                new Root(origin.offset(5, 0, 10), Rotation.CLOCKWISE_180),
                new Root(origin.offset(10, 0, 12), Rotation.COUNTERCLOCKWISE_90));
    }

    public void assemble(ServerLevel level) {
        var source = roots().getFirst();
        for (var end : ENDS) {
            var base = source.base(end);
            level.setBlockAndUpdate(base, SimBlocks.SWIVEL_BEARING.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            level.setBlockAndUpdate(base.above(), Blocks.BARREL.defaultBlockState());
            ((BarrelBlockEntity) level.getBlockEntity(base.above())).setItem(7, cargo(end));
            var bearing = bearing(level, base);
            bearing.assemble();
            if (bearing.getPlatePos() == null) throw new AssertionError("Failed to assemble swivel at " + base);
            var load = bearing.getPlatePos().above();
            level.setBlockAndUpdate(load.above(), Blocks.STONE.defaultBlockState());
            if (!level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(load, load.above())))) {
                throw new AssertionError("Cannot glue load at " + load);
            }
            level.setBlockAndUpdate(load.above().relative(end), SimBlocks.SPRING.getDefaultState()
                    .setValue(BlockStateProperties.FACING, end));
        }
        for (var end : ENDS) {
            var spring = spring(level, bearing(level, source.base(end)).getPlatePos(), end);
            var other = bearing(level, source.base(end.getOpposite()));
            spring.setController(end == Direction.EAST);
            spring.setDesiredLength(SPAN - 1);
            spring.setPartnerPos(spring(level, other.getPlatePos(), end.getOpposite()).getBlockPos(), other.getSubLevelID());
        }
    }

    public SchematicFile export(ServerLevel level) {
        // Select only the pivots, not the cargo. A clipped child cannot pass the load checks.
        return SchematicFile.save(level, origin.east(SPAN), origin);
    }

    public void printCopies(ServerLevel level, SchematicFile file) {
        var container = SubLevelContainer.getContainer(level);
        int before = container.getAllSubLevels().size();
        var saved = file.childIds();
        if (saved.size() != 2) throw new AssertionError("Expected two saved plots, found " + saved);
        var roots = roots();
        for (var root : roots.subList(1, roots.size())) {
            file.print(level, root.anchor, root.rotation, Mirror.NONE);
        }
        var ids = new HashSet<>(check(level));
        ids.addAll(saved);
        if (ids.size() != 2 * (roots.size() + 1) || container.getAllSubLevels().size() != before + 2 * (roots.size() - 1)) {
            throw new AssertionError("Orphan or reused source/template/copy UUID: " + ids);
        }
    }

    public List<UUID> check(ServerLevel level) {
        var ids = new ArrayList<UUID>();
        for (var root : roots()) {
            for (var end : ENDS) {
                var base = root.base(end);
                var bearing = bearing(level, base);
                var pos = bearing.getPlatePos();
                var child = SubLevelContainer.getContainer(level).getSubLevel(bearing.getSubLevelID());
                if (!bearing.isAssembled() || pos == null || child == null || child.isRemoved()
                        || child != Sable.HELPER.getContaining(level, pos)
                        || !(level.getBlockEntity(pos) instanceof SwivelBearingPlateBlockEntity plate)
                        || !plate.isCustomConnection(bearing, plate.getBlockState(), bearing.getBlockState())) {
                    throw new AssertionError("Broken bearing/plate pair at " + base + " -> " + pos);
                }
                ids.add(child.getUniqueId());
                checkLoad(level, pos, end);
                var other = bearing(level, root.base(end.getOpposite()));
                var spring = spring(level, pos, end);
                if (spring.getPairedSpring() != spring(level, other.getPlatePos(), end.getOpposite())
                        || !other.getSubLevelID().equals(spring.getPartnerSubLevelID())
                        || spring.isController() != (end == Direction.EAST)) {
                    throw new AssertionError("Spring points outside its copy at " + pos);
                }
                // Two non-collinear offsets distinguish yaw from a mere translation of the pivot.
                var pose = child.logicalPose();
                var pivot = pose.transformPosition(Vec3.atCenterOf(pos));
                var tip = pose.transformPosition(Vec3.atCenterOf(spring.getBlockPos()));
                var expected = base.above(2).relative(root.rotation.rotate(end));
                if (pivot.distanceTo(Vec3.atCenterOf(base)) > 0.1 || tip.distanceTo(Vec3.atCenterOf(expected)) > 0.1) {
                    throw new AssertionError("Wrong pose at " + base + ": pivot=" + pivot + ", spring=" + tip);
                }
            }
        }
        return ids;
    }

    public void disassemble(ServerLevel level) {
        for (var root : roots()) {
            for (var end : ENDS) bearing(level, root.base(end)).disassemble();
        }
        verify(level);
    }

    public void verify(ServerLevel level) {
        for (var root : roots()) {
            for (var end : ENDS) {
                var base = root.base(end);
                var bearing = bearing(level, base);
                if (bearing.isAssembled() || bearing.getPlatePos() != null || bearing.getSubLevelID() != null) {
                    throw new AssertionError("Residual swivel link at " + base);
                }
                checkLoad(level, base, end);
                // Swivels disassemble in their unrotated local grid (Rotation.NONE).
                var spring = spring(level, base, end);
                if (spring.getPartnerSubLevelID() != null
                        || spring.getPairedSpring() != spring(level, root.base(end.getOpposite()), end.getOpposite())) {
                    throw new AssertionError("Detached spring still targets a plot at " + base);
                }
            }
        }
    }

    private static SwivelBearingBlockEntity bearing(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof SwivelBearingBlockEntity bearing) return bearing;
        throw new AssertionError("Missing swivel at " + pos);
    }

    private static SpringBlockEntity spring(ServerLevel level, BlockPos pivot, Direction end) {
        var pos = pivot.above(2).relative(end);
        if (level.getBlockEntity(pos) instanceof SpringBlockEntity spring) return spring;
        throw new AssertionError("Missing spring at " + pos);
    }

    private static ItemStack cargo(Direction end) {
        return new ItemStack(AllItems.ANDESITE_ALLOY, end == Direction.EAST ? 11 : 23);
    }

    private static void checkLoad(ServerLevel level, BlockPos pivot, Direction end) {
        var pos = pivot.above();
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                || !ItemStack.matches(barrel.getItem(7), cargo(end))
                || !level.getBlockState(pos.above()).is(Blocks.STONE)
                || !SuperGlueEntity.isGlued(level, pos, Direction.UP, null)) {
            throw new AssertionError("Missing cargo, cap or glue at " + pos);
        }
    }
}
