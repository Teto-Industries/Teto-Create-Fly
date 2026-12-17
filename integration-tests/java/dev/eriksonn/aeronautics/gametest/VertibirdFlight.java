package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.gyroscopic_propeller_bearing.GyroscopicPropellerBearingBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlock;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import dev.simulated_team.simulated.content.blocks.redstone.linked_typewriter.LinkedTypewriterBlockEntity;
import dev.simulated_team.simulated.content.blocks.redstone.redstone_accumulator.RedstoneAccumulatorBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.entities.diagram.DiagramEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** A cold start of the community schematic. Only server flight tests release the staff lock. */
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

    static void mission(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 160, fixture -> {
            var level = helper.getLevel();
            // Refresh the fixture's 300-tick ticket so it covers the landing deadline.
            helper.runAfterDelay(240, () -> level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, new ChunkPos(160, 1), 2));
            var origin = new BlockPos(2560, 80, 14);
            var from = origin.offset(-9, -1, -7);
            var to = origin.offset(23, -1, 25);
            fixture.clearOnCleanup(from, to);
            for (var pos : BlockPos.betweenClosed(from, to)) {
                level.setBlockAndUpdate(pos.immutable(), Blocks.STONE.defaultBlockState());
            }
            var rig = new VertibirdFlight(level, origin);
            fixture.onCleanup(rig::close);
            var inventory = new HashMap<BlockPos, Block>();
            rig.launch(helper::runAfterDelay, inventory, () -> rig.unpack(helper::runAfterDelay, inventory, helper::succeed));
        });
    }

    void launch(BiConsumer<Integer, Runnable> after, Map<BlockPos, Block> inventory, Runnable landed) {
        try {
            assemble(inventory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        after.accept(15, () -> {
            start();
            after.accept(12, this::fuel);
            after.accept(60, () -> fly(after, landed));
        });
    }

    // Drive the same server-side key events as a pilot; not a client key mapping or seat test.
    private void fly(BiConsumer<Integer, Runnable> schedule, Runnable landed) {
        var keys = (LinkedTypewriterBlockEntity) level.getBlockEntity(plot.offset(13, 2, 9));
        if (keys.getTypewriterEntries().getSize() != 10) throw new IllegalStateException("VB-01 bindings lost on assembly");
        checkCargo(plot);
        double start = altitude();
        PhysicsStaffServerHandler.get(level).removeLock(body);
        schedule.accept(15, () -> {
            var before = nose();
            keys.pressKey('W');
            keys.pressKey('A');
            schedule.accept(20, () -> {
                double climb = altitude() - start;
                var after = nose();
                int pitch = level.getSignal(plot.offset(3, 5, 8), Direction.SOUTH);
                int yaw = level.getSignal(plot.offset(3, 4, 10), Direction.NORTH);
                System.out.println("TETO_VB01 climb=" + climb + " W/A=" + pitch + "/" + yaw
                        + " nose=" + before + " -> " + after + " velocity=" + body.latestLinearVelocity);
                if (!(climb > 1 && pitch == 15 && yaw == 15 && Math.abs(after.y - before.y) > 1e-5
                        && Math.abs(after.z - before.z) > 1e-5)) {
                    throw new IllegalStateException("VB-01 climb, pitch or yaw missing; see TETO_VB01");
                }
                keys.releaseKey('W');
                keys.releaseKey('A');
                keys.pressKey('Q'); // increase transmission reduction; no forced pose or velocity
                descend(schedule, landed, keys, start, climb, 0, 0);
            });
        });
    }

    private Vec3 nose() {
        var center = Vec3.atCenterOf(plot.offset(9, 4, 9));
        var pose = body.logicalPose();
        return pose.transformPosition(center.add(1, 0, 0)).subtract(pose.transformPosition(center));
    }

    private void descend(BiConsumer<Integer, Runnable> schedule, Runnable landed, LinkedTypewriterBlockEntity keys,
                         double start, double peak, int elapsed, int settled) {
        schedule.accept(5, () -> {
            int signal = level.getSignal(plot.offset(8, 6, 9), Direction.EAST);
            if (signal >= 12 && keys.getTypewriterEntries().getEntry('Q').isAlive()) keys.releaseKey('Q');
            double height = body.logicalPose().transformPosition(Vec3.atCenterOf(plot.offset(9, 4, 9))).y - start;
            double speed = body.latestLinearVelocity.length();
            if (elapsed % 20 == 0) System.out.println("TETO_VB01 descent t=" + (elapsed + 5)
                    + " throttle=" + signal + " height=" + height + " speed=" + speed + " nose=" + nose());
            if (elapsed >= 380 || !Double.isFinite(speed) || !Double.isFinite(height)) {
                throw new IllegalStateException("VB-01 did not settle on pad");
            }
            int stable = Math.abs(height) < 0.4 && speed < 0.4 && Math.abs(nose().y) < 0.1 ? settled + 1 : 0;
            if (stable < 3) {
                descend(schedule, landed, keys, start, Math.max(height, peak), elapsed + 5, stable);
                return;
            }
            if (signal < 12 || peak - height < 1 || level.getSignal(plot.offset(3, 4, 10), Direction.NORTH) != 0) {
                throw new IllegalStateException("VB-01 throttle, descent or yaw release failed");
            }
            System.out.println("TETO_VB01 landed peak=" + peak + " height=" + height + " speed=" + speed);
            checkCargo(plot);
            landed.run();
        });
    }

    void unpack(BiConsumer<Integer, Runnable> schedule, Map<BlockPos, Block> inventory, Runnable done) {
        stopEngines();
        // Return all three movable tail surfaces to the fuselage before unpacking.
        for (var tail : List.of(plot.offset(2, 2, 9), plot.offset(1, 4, 8), plot.offset(1, 4, 10))) {
            ((MechanicalBearingBlockEntity) level.getBlockEntity(tail)).disassemble();
        }
        disassemble();
        schedule.accept(5, () -> {
            checkRemoved(body);
            for (var child : children) checkRemoved(child);
            VertibirdTests.verifyGlue(level, origin);
            checkCargo(origin);
            for (var pos : BlockPos.betweenClosed(origin, origin.offset(14, 8, 18))) {
                var expected = inventory.getOrDefault(pos, Blocks.AIR);
                if (level.getBlockState(pos).getBlock() != expected) {
                    throw new IllegalStateException("VB-01 at " + pos.subtract(origin) + " expected " + expected
                            + " got " + level.getBlockState(pos));
                }
            }
            System.out.println("TETO_VB01 restored blocks=" + inventory.size() + " cargo=8+10 glue=6 bodiesRemoved=3");
            done.run();
        });
    }

    private void checkCargo(BlockPos base) {
        for (int z : new int[]{8, 10}) {
            var chest = (Container) level.getBlockEntity(base.offset(9, 2, z));
            for (int i = 0; i < chest.getContainerSize(); i++) {
                var stack = chest.getItem(i);
                if (i == z ? !stack.is(Items.EMERALD) || stack.getCount() != z : !stack.isEmpty()) {
                    throw new IllegalStateException("VB-01 cargo z=" + z + " slot=" + i + " got " + stack);
                }
            }
        }
    }

    private void stopEngines() {
        for (var engine : engines) {
            engine.inventory.clearContent();
            engine.setCurrentBurnTime(0);
        }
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
                stopEngines();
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

    VertibirdFlight(ServerLevel level, BlockPos origin) {
        this.level = level;
        this.origin = origin;
    }

    static VertibirdFlight place(ServerLevel level, BlockPos origin) {
        var rig = new VertibirdFlight(level, origin);
        try {
            rig.assemble(null);
            return rig;
        } catch (IOException e) {
            rig.close();
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            rig.close();
            throw e;
        }
    }

    private void assemble(Map<BlockPos, Block> inventory) throws IOException {
        var template = VertibirdTests.upload(level);
        MachineTemplate.place(level, origin, template, true, 269, 140);
        VertibirdTests.verifyImport(level, origin, template);
        // The six saved regions cover only the nacelles and blades. Glue the fuselage,
        // ending at the two swivels and below the blade plane, not across the joints.
        var mount = origin.offset(ASSEMBLER);
        level.setBlockAndUpdate(mount, SimBlocks.PHYSICS_ASSEMBLER.getDefaultState()
                .setValue(PhysicsAssemblerBlock.FACE, AttachFace.FLOOR));
        if (inventory != null) {
            for (var pos : BlockPos.betweenClosed(origin, origin.offset(14, 8, 18))) {
                if (!level.isEmptyBlock(pos)) inventory.put(pos.immutable(), level.getBlockState(pos).getBlock());
            }
            for (int z : new int[]{8, 10}) {
                var chest = (Container) level.getBlockEntity(origin.offset(9, 2, z));
                chest.setItem(z, new ItemStack(Items.EMERALD, z));
            }
        }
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
        findEngines();
        // The upload includes creative infinite burn times. Drain them before fueling.
        for (var engine : engines) engine.setCurrentBurnTime(0);
    }

    private void findEngines() {
        engines = BlockPos.betweenClosedStream(plot, plot.offset(14, 7, 18)).map(level::getBlockEntity)
                .filter(PortableEngineBlockEntity.class::isInstance).map(PortableEngineBlockEntity.class::cast).toList();
        if (engines.size() != 8) throw new IllegalStateException("VB-01 engines=" + engines.size());
    }

    List<String> identity() {
        var ids = new ArrayList<String>();
        ids.add(body.getUniqueId().toString());
        ids.add(Long.toString(plot.subtract(body.getPlot().getCenterBlock()).asLong()));
        for (var n : nacelles) {
            ids.add(n.child().getUniqueId().toString());
            ids.add(n.rotor().getUUID().toString());
        }
        return ids;
    }

    void recover(List<String> ids) {
        var container = SubLevelContainer.getContainer(level);
        body = (ServerSubLevel) container.getSubLevel(UUID.fromString(ids.getFirst()));
        if (body == null || container.getAllSubLevels().size() != 3) {
            throw new IllegalStateException("VB-01 expected hull and both nacelles: " + container.getAllSubLevels());
        }
        plot = body.getPlot().getCenterBlock().offset(BlockPos.of(Long.parseLong(ids.get(1))));
        findEngines();
        for (int side : new int[]{-1, 1}) {
            var swivel = (SwivelBearingBlockEntity) level.getBlockEntity(plot.offset(9, 4, 9 + side * 4));
            var plate = swivel.getPlatePos();
            if (plate == null || !(Sable.HELPER.getContaining(level, plate) instanceof ServerSubLevel child)) {
                throw new IllegalStateException("VB-01 lost swivel on side " + side);
            }
            var drive = plate.offset(0, -1, side);
            if (level.getBestNeighborSignal(drive) != 12
                    || !level.getBlockState(drive.offset(1, 3, 0)).is(AllBlocks.ANDESITE_ENCASED_LARGE_COGWHEEL)) {
                throw new IllegalStateException("VB-01 lost throttle or large drive gear on side " + side);
            }
            var bearing = (GyroscopicPropellerBearingBlockEntity) level.getBlockEntity(plate.offset(0, 3, 2 * side));
            var rotor = bearing.getMovedContraption();
            if (rotor == null || !rotor.isAlive()) throw new IllegalStateException("VB-01 lost rotor on side " + side);
            children.add(child);
            nacelles.add(new Nacelle(swivel, child, bearing, rotor));
        }
        if (!ids.equals(identity())) throw new IllegalStateException("VB-01 identity changed: " + ids + " -> " + identity());
        checkCargo(plot);
        var keys = (LinkedTypewriterBlockEntity) level.getBlockEntity(plot.offset(13, 2, 9));
        if (keys.getTypewriterEntries().getSize() != 10 || level.getSignal(plot.offset(8, 6, 9), Direction.EAST) < 12) {
            throw new IllegalStateException("VB-01 controls lost on reload");
        }
        System.out.println("TETO_VB01 recovered hull, swivels, rotors, controls and cargo: " + ids);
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
