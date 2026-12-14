package dev.teto.restart;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Test-only entrypoint packaged separately from both gameplay and GameTest mods. */
public final class RestartProbe implements ModInitializer {
    private static final BlockPos SOURCE = new BlockPos(7, 300, 7);
    private static final BlockPos GOAL = SOURCE.below(3);
    private static final BlockPos SWIVEL = SOURCE.east(5);
    private static final Path RECORD = Path.of("assembly.txt");
    private int ticks;
    private ServerSubLevel body;
    private BlockPos plot;

    @Override
    public void onInitialize() {
        String phase = System.getProperty("teto.restart");
        if (phase == null) return;
        if (phase.equals("churn")) {
            new AssemblyChurn().register();
            return;
        }
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel level = server.overworld();
            if (++ticks == 1) level.setChunkForced(0, 0, true);
            try {
                if (ticks == 20 && phase.equals("assemble")) assemble(level);
                if (ticks != 100) return;
                switch (phase) {
                    case "assemble" -> saveIdentity(level);
                    case "disassemble" -> disassemble(level);
                    case "verify" -> {
                        checkCargo(level, GOAL);
                        if (bearing(level).isAssembled() || !level.getBlockState(SWIVEL.above()).is(Blocks.OAK_PLANKS)) {
                            throw new AssertionError("Swivel did not stay disassembled");
                        }
                        if (!SubLevelContainer.getContainer(level).getAllSubLevels().isEmpty()) {
                            throw new AssertionError("Orphaned assembly after second restart");
                        }
                    }
                    default -> throw new IllegalArgumentException(phase);
                }
                if (!level.isEmptyBlock(SOURCE) || !level.isEmptyBlock(SOURCE.above())) {
                    throw new AssertionError("Source blocks returned during " + phase);
                }
                System.out.println("TETO_RESTART_OK " + phase);
                server.halt(false);
            } catch (Exception e) {
                throw new IllegalStateException("Restart phase: " + phase, e);
            }
        });
    }

    private void assemble(ServerLevel level) throws Exception {
        for (BlockPos pos : BlockPos.betweenClosed(GOAL.offset(-3, -1, -3), GOAL.offset(3, -1, 3))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(SOURCE, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(SOURCE.above(), AllBlocks.SHAFT.defaultBlockState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        ((BarrelBlockEntity) level.getBlockEntity(SOURCE)).setItem(7, new ItemStack(AllItems.ANDESITE_ALLOY, 17));
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(SOURCE, SOURCE.above())));
        var result = SimAssemblyHelper.assembleFromSingleBlock(level, SOURCE, SOURCE, true, true);
        if (result == null) throw new AssertionError("Assembly failed");
        body = (ServerSubLevel) result.subLevel();
        plot = SOURCE.offset(result.offset());

        level.setBlockAndUpdate(SWIVEL, SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(SWIVEL.above(), Blocks.OAK_PLANKS.defaultBlockState());
        bearing(level).assembleNextTick = true;
    }

    private void saveIdentity(ServerLevel level) throws Exception {
        checkCargo(level, plot);
        checkLanding();
        Files.writeString(RECORD, body.getUniqueId() + "\n" + plot.asLong() + "\n" + checkSwivel(level));
    }

    private void disassemble(ServerLevel level) throws Exception {
        var record = Files.readAllLines(RECORD);
        var container = SubLevelContainer.getContainer(level);
        body = (ServerSubLevel) container.getSubLevel(UUID.fromString(record.getFirst()));
        if (body == null || container.getAllSubLevels().size() != 2) {
            throw new AssertionError("Missing or duplicated sub-level " + record.getFirst());
        }
        if (!checkSwivel(level).equals(record.getLast())) {
            throw new AssertionError("Swivel plate or body identity changed");
        }
        bearing(level).disassemble();
        plot = BlockPos.of(Long.parseLong(record.get(1)));
        checkCargo(level, plot);
        checkLanding();
        SimAssemblyHelper.disassembleSubLevel(level, body, plot, GOAL, Rotation.NONE, false);
        checkCargo(level, GOAL);
        if (!level.isEmptyBlock(plot) || !level.isEmptyBlock(plot.above())) {
            throw new AssertionError("Disassembly left a duplicate in the plot");
        }
    }

    private static SwivelBearingBlockEntity bearing(ServerLevel level) {
        return (SwivelBearingBlockEntity) level.getBlockEntity(SWIVEL);
    }

    private static String checkSwivel(ServerLevel level) {
        var bearing = bearing(level);
        var pos = bearing.getPlatePos();
        if (!bearing.isAssembled() || pos == null || bearing.getSubLevelID() == null
                || !(level.getBlockEntity(pos) instanceof SwivelBearingPlateBlockEntity plate)
                || !plate.isCustomConnection(bearing, plate.getBlockState(), bearing.getBlockState())
                || !level.getBlockState(pos.above()).is(Blocks.OAK_PLANKS)) {
            throw new AssertionError("Incomplete swivel assembly at " + pos);
        }
        var attached = SubLevelContainer.getContainer(level).getSubLevel(bearing.getSubLevelID());
        var center = attached.logicalPose().transformPosition(Vec3.atCenterOf(pos));
        if (!BlockPos.containing(center).equals(SWIVEL)) {
            throw new AssertionError("Swivel dropped its plate: " + center);
        }
        return attached.getUniqueId() + ":" + pos.asLong();
    }

    private void checkLanding() {
        var center = body.logicalPose().transformPosition(Vec3.atCenterOf(plot));
        if (!BlockPos.containing(center).equals(GOAL)) {
            throw new AssertionError("Expected gravity and collision to settle barrel at " + GOAL + ", got " + center);
        }
    }

    private static void checkCargo(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                || !ItemStack.matches(barrel.getItem(7), new ItemStack(AllItems.ANDESITE_ALLOY, 17))
                || !level.getBlockState(pos.above()).is(AllBlocks.SHAFT)
                || level.getBlockState(pos.above()).getValue(BlockStateProperties.AXIS) != Direction.Axis.X
                || !SuperGlueEntity.isGlued(level, pos, Direction.UP, null)) {
            throw new AssertionError("Barrel, cargo, shaft or glue lost at " + pos);
        }
    }
}
