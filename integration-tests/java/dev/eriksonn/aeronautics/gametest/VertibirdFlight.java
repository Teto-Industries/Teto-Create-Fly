package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.gyroscopic_propeller_bearing.GyroscopicPropellerBearingBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlock;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import dev.simulated_team.simulated.content.blocks.redstone.redstone_accumulator.RedstoneAccumulatorBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.entities.diagram.DiagramEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** A cold start of the community schematic. Only the server flight case releases the staff lock. */
final class VertibirdFlight implements AutoCloseable {
    private static final BlockPos ASSEMBLER = new BlockPos(10, 7, 9);
    private final ServerLevel level;
    private final BlockPos origin;
    private final List<ServerSubLevel> children = new ArrayList<>();
    private final List<Nacelle> nacelles = new ArrayList<>();
    private ServerSubLevel body;
    private BlockPos plot;
    private List<PortableEngineBlockEntity> engines;

    private record Nacelle(SwivelBearingBlockEntity swivel, ServerSubLevel child,
                           GyroscopicPropellerBearingBlockEntity bearing, Entity rotor) {}

    static void run(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 80, fixture -> {
            var origin = new BlockPos(1280, 80, 14);
            var from = origin.offset(6, -1, 6);
            var to = origin.offset(14, -1, 12);
            fixture.clearOnCleanup(from, to);
            for (var pos : BlockPos.betweenClosed(from, to)) {
                helper.getLevel().setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
            }
            var rig = place(helper.getLevel(), origin);
            fixture.onCleanup(rig::close);
            helper.runAfterDelay(15, () -> {
                rig.start();
                helper.runAfterDelay(12, rig::fuel);
                helper.runAfterDelay(60, () -> rig.takeOff(helper));
            });
        });
    }

    private void takeOff(GameTestHelper helper) {
        double start = altitude();
        PhysicsStaffServerHandler.get(level).removeLock(body);
        helper.runAfterDelay(15, () -> {
            double mid = altitude();
            helper.runAfterDelay(20, () -> {
                double end = altitude();
                if (!(mid > start && end > mid && end > start + 1 && body.latestLinearVelocity.y > 0)) {
                    throw helper.assertionException("VB-01 altitude " + start + " -> " + mid + " -> " + end
                            + ", velocity=" + body.latestLinearVelocity);
                }
                for (var engine : engines) {
                    engine.inventory.clearContent();
                    engine.setCurrentBurnTime(0);
                }
                disassemble();
                VertibirdTests.verifyGlue(level, origin);
                helper.runAfterDelay(5, () -> {
                    checkRemoved(body);
                    for (var child : children) checkRemoved(child);
                    for (var n : nacelles) {
                        var restored = (SwivelBearingBlockEntity) level.getBlockEntity(origin.offset(n.swivel().getBlockPos().subtract(plot)));
                        if (restored.isAssembled()) throw helper.assertionException("Swivel restarted after shutdown");
                    }
                    helper.succeed();
                });
            });
        });
    }

    private VertibirdFlight(ServerLevel level, BlockPos origin) {
        this.level = level;
        this.origin = origin;
    }

    static VertibirdFlight place(ServerLevel level, BlockPos origin) {
        var rig = new VertibirdFlight(level, origin);
        try {
            rig.assemble();
            return rig;
        } catch (IOException e) {
            rig.close();
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            rig.close();
            throw e;
        }
    }

    private void assemble() throws IOException {
        var template = VertibirdTests.upload(level);
        MachineTemplate.place(level, origin, template, true, 269, 140);
        VertibirdTests.verifyImport(level, origin, template);
        // The six saved regions cover only the nacelles and blades. Glue the fuselage,
        // ending at the two swivels and below the blade plane, not across the joints.
        var mount = origin.offset(ASSEMBLER);
        level.setBlockAndUpdate(mount, SimBlocks.PHYSICS_ASSEMBLER.getDefaultState()
                .setValue(PhysicsAssemblerBlock.FACE, AttachFace.FLOOR));
        // Use a temporary assembly jig. Leaving this extra bond on the plot would let
        // the mechanical tail bearings pick up the fuselage along with their elevators.
        var jig = SuperGlueEntity.span(origin.south(5), origin.offset(14, 7, 13));
        level.addFreshEntity(new SuperGlueEntity(level, jig));
        var assembler = (PhysicsAssemblerBlockEntity) level.getBlockEntity(mount);
        var container = SubLevelContainer.getContainer(level);
        var before = List.copyOf(container.getAllSubLevels());
        assembler.assembleOrDisassemble();
        body = container.getAllSubLevels().stream().filter(b -> !before.contains(b)).findFirst()
                .orElseThrow(() -> new IllegalStateException("VB-01 assembly failed", assembler.getLastAssemblyException()));
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        // The search chooses its own anchor, not necessarily the assembler.
        var center = body.getPlot().getCenterBlock();
        var anchor = BlockPos.containing(body.logicalPose().transformPosition(Vec3.atCenterOf(center)));
        plot = origin.offset(center.subtract(anchor));
        VertibirdTests.verifyGlue(level, plot);
        var movedJig = jig.move(plot.subtract(origin));
        level.getEntitiesOfClass(SuperGlueEntity.class, movedJig,
                glue -> glue.getBoundingBox().equals(movedJig)).getFirst().discard();
        engines = BlockPos.betweenClosedStream(plot, plot.offset(14, 7, 18)).map(level::getBlockEntity)
                .filter(PortableEngineBlockEntity.class::isInstance).map(PortableEngineBlockEntity.class::cast).toList();
        if (engines.size() != 8) throw new IllegalStateException("VB-01 engines=" + engines.size());
        // The upload includes creative infinite burn times. Drain them before fueling.
        for (var engine : engines) engine.setCurrentBurnTime(0);
    }

    BlockPos plot() {
        return plot;
    }

    List<BlockPos> hubs() {
        return nacelles.stream().map(n -> n.bearing().getBlockPos()).toList();
    }

    void start() {
        VertibirdTests.verifyGlue(level, plot);
        for (int side : new int[]{-1, 1}) {
            var swivel = (SwivelBearingBlockEntity) level.getBlockEntity(plot.offset(9, 4, 9 + side * 4));
            swivel.assemble();
            var plate = swivel.getPlatePos();
            if (plate == null || !(Sable.HELPER.getContaining(level, plate) instanceof ServerSubLevel child) || child == body) {
                throw new IllegalStateException("VB-01 swivel assembly failed at " + swivel.getBlockPos());
            }
            children.add(child);
            var hub = plate.offset(0, 3, 2 * side);
            var bounds = AABB.encapsulatingFullBlocks(hub.offset(-3, -5, -3), hub.offset(3, 1, 3));
            long blocks = BlockPos.betweenClosedStream(hub.offset(-3, -5, -3), hub.offset(3, 1, 3))
                    .filter(pos -> !level.isEmptyBlock(pos)).count();
            if (blocks != 26 || level.getEntitiesOfClass(HoneyGlueEntity.class, bounds).size() != 3
                    || !(level.getBlockEntity(hub) instanceof GyroscopicPropellerBearingBlockEntity bearing)) {
                throw new IllegalStateException("VB-01 incomplete nacelle at " + hub + ": " + blocks + " blocks incl. plate");
            }
            bearing.assemble();
            var rotor = bearing.getMovedContraption();
            if (rotor == null) throw new IllegalStateException("VB-01 rotor failed", bearing.getLastAssemblyException());
            nacelles.add(new Nacelle(swivel, child, bearing, rotor));
        }
        // Throttle via the onboard slime-ball transmitter. Signal 15 disconnects both analog transmissions.
        ((RedstoneAccumulatorBlockEntity) level.getBlockEntity(plot.offset(8, 6, 9))).setOutputSignal(7);
    }

    void fuel() {
        for (var engine : engines) engine.inventory.slot.setStack(new ItemStack(AllItems.BLAZE_CAKE));
    }

    private double altitude() {
        checkDrive();
        return body.logicalPose().transformPosition(Vec3.atCenterOf(plot.offset(9, 4, 9))).y;
    }

    void checkDrive() {
        var container = SubLevelContainer.getContainer(level);
        if (body.isRemoved() || container.getSubLevel(body.getUniqueId()) != body || !body.latestLinearVelocity.isFinite()
                || !(level.getBlockEntity(plot.offset(ASSEMBLER)) instanceof PhysicsAssemblerBlockEntity assembler)
                || !assembler.isPrimaryAssembler() || nacelles.size() != 2) {
            throw new IllegalStateException("Lost VB-01 fuselage at " + plot + ", velocity=" + body.latestLinearVelocity);
        }
        for (var engine : engines) {
            if (engine.isRemoved() || level.getBlockEntity(engine.getBlockPos()) != engine || engine.getCurrentBurnTime() <= 0
                    || !engine.isSuperHeated() || engine.getSpeed() == 0) {
                throw new IllegalStateException("VB-01 engine " + engine.getBlockPos() + " rpm=" + engine.getSpeed()
                        + ", burn=" + engine.getCurrentBurnTime());
            }
        }
        for (var n : nacelles) {
            var swivel = n.swivel();
            var rotor = n.bearing();
            if (swivel.isRemoved() || !swivel.isAssembled() || Sable.HELPER.getContaining(swivel) != body
                    || n.child().isRemoved() || container.getSubLevel(swivel.getSubLevelID()) != n.child()
                    || rotor.isRemoved() || level.getBlockEntity(rotor.getBlockPos()) != rotor
                    || rotor.getMovedContraption() != n.rotor() || !n.rotor().isAlive() || !rotor.isActive()
                    || rotor.totalSailPower != 12 || rotor.getSpeed() == 0 || !Float.isFinite(rotor.getSpeed())) {
                throw new IllegalStateException("VB-01 swivel=" + swivel.getSpeed() + ", hub=" + rotor.getBlockPos()
                        + ", rpm=" + rotor.getSpeed() + ", sails=" + rotor.totalSailPower + ", thrust=" + rotor.getThrust());
            }
        }
    }

    private void disassemble() {
        for (var n : nacelles) {
            n.bearing().disassemble();
            n.swivel().disassemble();
            if (n.rotor().isAlive() || n.swivel().isAssembled()) throw new IllegalStateException("VB-01 rotor retained");
        }
        SimAssemblyHelper.disassembleSubLevel(level, body, plot, origin, Rotation.NONE, false);
    }

    private void checkRemoved(ServerSubLevel part) {
        var container = SubLevelContainer.getContainer(level);
        if (!part.isRemoved() || container.getSubLevel(part.getUniqueId()) != null || container.getAllSubLevels().contains(part)) {
            throw new IllegalStateException("Orphan VB-01 body " + part.getUniqueId());
        }
    }

    @Override
    public void close() {
        for (var n : nacelles) if (n.rotor().isAlive()) n.rotor().discard();
        for (var child : children) if (!child.isRemoved()) child.markRemoved();
        if (body != null && !body.isRemoved()) {
            PhysicsStaffServerHandler.get(level).removeLock(body);
            body.markRemoved();
        }
        var max = origin.offset(14, 8, 18);
        var bounds = AABB.encapsulatingFullBlocks(origin, max);
        level.getEntitiesOfClass(HoneyGlueEntity.class, bounds).forEach(Entity::discard);
        level.getEntitiesOfClass(SuperGlueEntity.class, bounds).forEach(Entity::discard);
        level.getEntitiesOfClass(DiagramEntity.class, bounds).forEach(Entity::discard);
        for (var pos : BlockPos.betweenClosed(origin, max)) level.removeBlock(pos.immutable(), true);
    }
}
