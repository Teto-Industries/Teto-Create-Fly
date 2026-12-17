package dev.teto.restart;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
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
    private static final BlockPos MOVING = new BlockPos(2, 300, 2);
    private static final BlockPos ANCHORED = new BlockPos(2, 300, 13);
    private static final SchematicRig SCHEMATIC = new SchematicRig(new BlockPos(2, 270, 2));
    private static final Path SCHEMATIC_IDS = Path.of("schematic-ids.txt");
    private static final Path RECORD = Path.of("assembly.txt");
    private int ticks;
    private int readyTicks;
    private ServerSubLevel body;
    private BlockPos plot;
    private BlockPos movingBase;
    private BlockPos anchoredBase;
    private HangingBelt belt;

    @Override
    public void onInitialize() {
        String phase = System.getProperty("teto.restart");
        if (phase == null) return;
        if (phase.equals("fly") || phase.equals("recover")) {
            dev.eriksonn.aeronautics.gametest.VertibirdRestart.register(phase);
            return;
        }
        if (phase.equals("heat") || phase.equals("cool")) {
            new BalloonFlight().register(phase);
            return;
        }
        if (phase.equals("churn")) {
            new AssemblyChurn().register();
            return;
        }
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel level = server.overworld();
            if (++ticks == 1) {
                if (phase.equals("disassemble")) SableConfig.SUB_LEVEL_DYNAMIC_LIGHTS.set(false);
                level.setChunkForced(0, 0, true);
            }
            // A forced chunk can still lack a queryable entity section on the first launch.
            if (readyTicks == 0 && !level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(SOURCE))) {
                if (ticks >= 400) throw new AssertionError("Source chunk never started ticking entities");
                return;
            }
            try {
                if (++readyTicks == 20 && phase.equals("assemble")) assemble(level);
                if (readyTicks == 40 && phase.equals("assemble")) {
                    try (var file = SCHEMATIC.export(level)) {
                        SCHEMATIC.printCopies(level, file);
                    }
                }
                if (readyTicks != 100) return;
                // The lamp stays on the swivel across restart. Only its projection disappears.
                int light = level.getBrightness(LightLayer.BLOCK, SWIVEL.above(2));
                System.out.println("TETO_RESTART_LIGHT " + phase + " " + light);
                if (light != (phase.equals("disassemble") ? 0 : 14)) {
                    throw new AssertionError("Unexpected swivel light after " + phase + ": " + light);
                }
                switch (phase) {
                    case "assemble" -> saveIdentity(level);
                    case "disassemble" -> disassemble(level);
                    case "verify" -> {
                        checkCargo(level, GOAL);
                        HangingBelt.verify(level);
                        SCHEMATIC.verify(level);
                        for (var base : new BlockPos[]{SWIVEL, MOVING}) {
                            if (bearing(level, base).isAssembled() || !level.getBlockState(base.above()).is(swivelBlock(base))) {
                                throw new AssertionError("Swivel did not stay disassembled at " + base);
                            }
                        }
                        if (bearing(level, ANCHORED).isAssembled() || bearing(level, ANCHORED).getPlatePos() != null) {
                            throw new AssertionError("Terrain plate returned after disassembly");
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
        boolean added = level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(SOURCE, SOURCE.above())));
        if (!added || !SuperGlueEntity.isGlued(level, SOURCE, Direction.UP, null)) {
            throw new AssertionError("Source glue unavailable before assembly: added=" + added);
        }
        var result = SimAssemblyHelper.assembleFromSingleBlock(level, SOURCE, SOURCE, true, true);
        if (result == null) throw new AssertionError("Assembly failed");
        body = (ServerSubLevel) result.subLevel();
        plot = SOURCE.offset(result.offset());

        level.setBlockAndUpdate(SWIVEL, SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(SWIVEL.above(), swivelBlock(SWIVEL).defaultBlockState());
        bearing(level, SWIVEL).assembleNextTick = true;

        level.setBlockAndUpdate(MOVING.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(MOVING, SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        var parent = SimAssemblyHelper.assembleFromSingleBlock(level, MOVING, MOVING, true, true);
        if (parent == null) throw new AssertionError("Moving parent assembly failed");
        movingBase = MOVING.offset(parent.offset());
        level.setBlockAndUpdate(movingBase.above(), swivelBlock(MOVING).defaultBlockState());
        bearing(level, movingBase).assembleNextTick = true;

        belt = HangingBelt.assemble(level);
        SCHEMATIC.assemble(level);

        // The inverse of SWIVEL: only the base is a body. The stationary plate has no UUID.
        var state = SimBlocks.SWIVEL_BEARING.getDefaultState().setValue(BlockStateProperties.FACING, Direction.UP);
        level.setBlockAndUpdate(ANCHORED, state);
        var hanging = SimAssemblyHelper.assembleFromSingleBlock(level, ANCHORED, ANCHORED, true, true);
        if (hanging == null) throw new AssertionError("Hanging parent assembly failed");
        anchoredBase = ANCHORED.offset(hanging.offset());
        level.setBlockAndUpdate(anchoredBase, state.setValue(SwivelBearingBlock.ASSEMBLED, true));
        // Plate and base share the pivot block in different coordinate spaces, as in checkSwivel.
        level.setBlockAndUpdate(ANCHORED, SimBlocks.SWIVEL_BEARING_LINK_BLOCK.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        bearing(level, anchoredBase).setPlatePos(ANCHORED);
    }

    private void saveIdentity(ServerLevel level) throws Exception {
        checkCargo(level, plot);
        checkLanding();
        var parent = Sable.HELPER.getContaining(level, movingBase);
        Files.write(SCHEMATIC_IDS, SCHEMATIC.check(level).stream().map(UUID::toString).toList());
        Files.writeString(RECORD, String.join("\n", body.getUniqueId().toString(), Long.toString(plot.asLong()),
                checkSwivel(level, SWIVEL, SWIVEL), parent.getUniqueId().toString(), Long.toString(movingBase.asLong()),
                checkSwivel(level, movingBase, MOVING), Long.toString(anchoredBase.asLong()),
                Long.toString(belt.plot().asLong()), belt.check(level), checkAnchor(level)));
    }

    private void disassemble(ServerLevel level) throws Exception {
        var record = Files.readAllLines(RECORD);
        var container = SubLevelContainer.getContainer(level);
        body = (ServerSubLevel) container.getSubLevel(UUID.fromString(record.getFirst()));
        var ids = Files.readAllLines(SCHEMATIC_IDS).stream().map(UUID::fromString).toList();
        if (!SCHEMATIC.check(level).equals(ids)) throw new AssertionError("Schematic link identities changed");
        if (body == null || container.getAllSubLevels().size() != 6 + ids.size()) {
            throw new AssertionError("Missing or duplicated sub-level " + record.getFirst());
        }
        movingBase = BlockPos.of(Long.parseLong(record.get(4)));
        anchoredBase = BlockPos.of(Long.parseLong(record.get(6)));
        var parent = Sable.HELPER.getContaining(level, movingBase);
        if (parent == null || !parent.getUniqueId().toString().equals(record.get(3))
                || !checkSwivel(level, SWIVEL, SWIVEL).equals(record.get(2))
                || !checkSwivel(level, movingBase, MOVING).equals(record.get(5))
                || !checkAnchor(level).equals(record.getLast())) {
            throw new AssertionError("Swivel plate or body identity changed");
        }
        belt = new HangingBelt(BlockPos.of(Long.parseLong(record.get(7))));
        if (!belt.check(level).equals(record.get(8))) {
            throw new AssertionError("Sticker target UUID or saved anchors changed across restart");
        }
        SCHEMATIC.disassemble(level);
        belt.disassemble(level);
        bearing(level, anchoredBase).disassemble();
        if (!level.isEmptyBlock(ANCHORED)) throw new AssertionError("Terrain plate did not detach");
        var hanging = Sable.HELPER.getContaining(level, anchoredBase);
        SimAssemblyHelper.disassembleSubLevel(level, hanging, anchoredBase, ANCHORED, Rotation.NONE, false);
        bearing(level, SWIVEL).disassemble();
        bearing(level, movingBase).disassemble();
        SimAssemblyHelper.disassembleSubLevel(level, parent, movingBase, MOVING, Rotation.NONE, false);
        plot = BlockPos.of(Long.parseLong(record.get(1)));
        checkCargo(level, plot);
        checkLanding();
        SimAssemblyHelper.disassembleSubLevel(level, body, plot, GOAL, Rotation.NONE, false);
        checkCargo(level, GOAL);
        if (!level.isEmptyBlock(plot) || !level.isEmptyBlock(plot.above())) {
            throw new AssertionError("Disassembly left a duplicate in the plot");
        }
    }

    private static SwivelBearingBlockEntity bearing(ServerLevel level, BlockPos base) {
        return (SwivelBearingBlockEntity) level.getBlockEntity(base);
    }

    private String checkAnchor(ServerLevel level) {
        var parent = Sable.HELPER.getContaining(level, anchoredBase);
        var bearing = bearing(level, anchoredBase);
        var pos = ANCHORED;
        if (parent == null || !bearing.isAssembled() || !pos.equals(bearing.getPlatePos())
                || bearing.getSubLevelID() != null || Sable.HELPER.getContaining(level, pos) != null
                || !(level.getBlockEntity(pos) instanceof SwivelBearingPlateBlockEntity plate)
                || !plate.isCustomConnection(bearing, plate.getBlockState(), bearing.getBlockState())) {
            throw new AssertionError("Terrain swivel lost its parent or plate");
        }
        var center = parent.logicalPose().transformPosition(Vec3.atCenterOf(anchoredBase));
        if (!BlockPos.containing(center).equals(ANCHORED)) {
            throw new AssertionError("Swivel fell away from its terrain plate: " + center);
        }
        return parent.getUniqueId().toString();
    }

    private static net.minecraft.world.level.block.Block swivelBlock(BlockPos pivot) {
        return pivot.equals(SWIVEL) ? Blocks.GLOWSTONE : Blocks.OAK_PLANKS;
    }

    private static String checkSwivel(ServerLevel level, BlockPos base, BlockPos expected) {
        var bearing = bearing(level, base);
        var pos = bearing.getPlatePos();
        if (!bearing.isAssembled() || pos == null || bearing.getSubLevelID() == null
                || !(level.getBlockEntity(pos) instanceof SwivelBearingPlateBlockEntity plate)
                || !plate.isCustomConnection(bearing, plate.getBlockState(), bearing.getBlockState())
                || !level.getBlockState(pos.above()).is(swivelBlock(expected))) {
            throw new AssertionError("Incomplete swivel assembly at " + pos);
        }
        var attached = SubLevelContainer.getContainer(level).getSubLevel(bearing.getSubLevelID());
        var center = attached.logicalPose().transformPosition(Vec3.atCenterOf(pos));
        if (!BlockPos.containing(center).equals(expected)) {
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
