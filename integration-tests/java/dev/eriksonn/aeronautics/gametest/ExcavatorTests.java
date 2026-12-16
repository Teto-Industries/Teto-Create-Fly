package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity;
import com.zurrtum.create.content.redstone.analogLever.AnalogLeverBlockEntity;
import com.zurrtum.create.foundation.blockEntity.behaviour.scrollValue.ServerScrollValueBehaviour;
import dev.ryanhcode.offroad.content.blocks.borehead_bearing.BoreheadBearingBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.analog_transmission.AnalogTransmissionBlockEntity;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public final class ExcavatorTests {
    private static final String SCENE = "/assets/offroad/ponder/borehead_bearing/excavating.nbt";
    private static final BlockPos ASSEMBLER = new BlockPos(4, 4, 10);

    @GameTest(maxTicks = 280)
    public void excavatorCutsAndReverses(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 24, fixture -> {
            var origin = new BlockPos(387, 70, 17);
            fixture.clearOnCleanup(origin, origin.offset(8, 8, 12));
            var rig = place(helper.getLevel(), origin);
            fixture.onCleanup(rig::close);
            helper.runAfterDelay(20, () -> {
                rig.checkHull();
                rig.checkDrive(0);
                double rest = rig.z();
                rig.start();
                helper.runAfterDelay(20, () -> drive(helper, rig, rest, 140));
            });
        });
    }

    private static void drive(GameTestHelper helper, Rig rig, double rest, int remaining) {
        rig.checkDrive(-32);
        double turn = rig.z();
        if (!rig.insideWall() && remaining > 0) {
            helper.runAfterDelay(5, () -> drive(helper, rig, rest, remaining - 5));
            return;
        }
        rig.checkCut();
        rig.checkHull();
        if (!(rest - turn > 0.9)) {
            throw helper.assertionException("Excavator failed to advance north: z=" + rest + " -> " + turn);
        }
        rig.reverse();
        helper.runAfterDelay(45, () -> {
            rig.checkDrive(32);
            rig.checkHull();
            rig.checkCut();
            if (!(rig.z() - turn > 1)) {
                throw helper.assertionException("Excavator failed to back out: z=" + turn + " -> " + rig.z());
            }
            helper.succeed();
        });
    }

    public static Rig place(ServerLevel level, BlockPos origin) {
        MachineTemplate.place(level, origin, SCENE, 268, 26);
        // Only the moving selection from BoreheadBearingScenes. The floor, tunnel and ore stay in world space.
        var min = origin.offset(3, 1, 8);
        var max = origin.offset(5, 4, 12);
        var parts = new ArrayList<BlockPos>();
        var hull = new HashMap<BlockPos, Block>();
        for (var pos : BlockPos.betweenClosed(min, max)) {
            var state = level.getBlockState(pos);
            if (state.isAir()) continue;
            parts.add(pos.immutable());
            var local = pos.immutable().subtract(origin);
            if (local.getZ() != 8 || local.getY() == 1) hull.put(local, state.getBlock());
        }
        if (parts.size() != 30 || hull.size() != 25) {
            throw new IllegalStateException("Expected 25 hull and 5 head blocks, got " + hull.size() + "/" + parts.size());
        }
        var body = SubLevelAssemblyHelper.assembleBlocks(level, origin.offset(ASSEMBLER), parts, new BoundingBox3i(min, max));
        var plot = body.getPlot().getCenterBlock().subtract(ASSEMBLER);
        // Ponder stores absolute belt controllers from the author's world. Re-link all three runs on the plot.
        BeltBlock.initBelt(level, plot.offset(3, 1, 12));
        BeltBlock.initBelt(level, plot.offset(5, 1, 8));
        BeltBlock.initBelt(level, plot.offset(4, 3, 11));
        // The scene animates the head separately; glue just the vault and four cutters for real bearing assembly.
        var glue = new SuperGlueEntity(level, SuperGlueEntity.span(plot.offset(3, 2, 8), plot.offset(5, 4, 8)));
        if (!level.addFreshEntity(glue)) {
            body.markRemoved();
            throw new IllegalStateException("Could not glue excavator head");
        }
        return new Rig(level, origin, body, plot, Map.copyOf(hull), glue);
    }

    public record Rig(ServerLevel level, BlockPos origin, ServerSubLevel body, BlockPos plot,
                      Map<BlockPos, Block> hull, SuperGlueEntity glue) implements AutoCloseable {
        public BoreheadBearingBlockEntity bearing() {
            return (BoreheadBearingBlockEntity) level.getBlockEntity(plot.offset(4, 3, 9));
        }

        private PortableEngineBlockEntity engine() {
            return (PortableEngineBlockEntity) level.getBlockEntity(plot.offset(4, 3, 12));
        }

        public double z() {
            // Removing the five head blocks changes the center of mass, so follow a fixed hull point instead.
            return body.logicalPose().transformPosition(Vec3.atCenterOf(plot.offset(ASSEMBLER))).z;
        }

        public void start() {
            if (!level.getBlockState(origin.offset(4, 3, 7)).is(Blocks.STONE)
                    || !level.getBlockState(origin.offset(3, 3, 7)).is(AllBlocks.ZINC_ORE)) {
                throw new IllegalStateException("Missing stone or zinc before ignition");
            }
            // The input drives the extra cog. Signal 11 would quadruple bearing RPM and overload one engine.
            var lever = (AnalogLeverBlockEntity) level.getBlockEntity(plot.offset(3, 2, 10));
            if (lever.getState() != 11) throw new IllegalStateException("Unexpected analog setting " + lever.getState());
            for (int i = 0; i < 8; i++) lever.changeState(true);
            engine().inventory.slot.setStack(new ItemStack(Items.COAL));
        }

        public void reverse() {
            engine().getBehaviour(ServerScrollValueBehaviour.TYPE).setValue(1);
        }

        public void checkDrive(int rpm) {
            for (int x : new int[]{3, 5}) {
                var belt = (BeltBlockEntity) level.getBlockEntity(plot.offset(x, 1, 10));
                if (belt.getSpeed() != rpm) {
                    throw new IllegalStateException("Tread x=" + x + " expected " + rpm + " RPM, got " + belt.getSpeed()
                            + ", engine=" + engine().getSpeed() + ", bearing=" + bearing().getSpeed());
                }
            }
            if (rpm == 0) return;
            var transmission = (AnalogTransmissionBlockEntity) level.getBlockEntity(plot.offset(4, 2, 9));
            var head = bearing();
            if (engine().getCurrentBurnTime() <= 0 || transmission.getRotationModifier() != 0.75f
                    || !(Math.abs(Math.abs(head.getSpeed()) * 0.75f - Math.abs(rpm)) < 0.01f)
                    || !head.isActive() || !(Math.abs(head.getRotationSpeed()) > 0)
                    || head.getContraptionEntity() == null || head.getContraptionEntity().getContraption().rockCuttingWheelAmount != 4) {
                throw new IllegalStateException("Expected four powered cutters: transmission=" + transmission.getSpeed()
                        + ", bearing=" + head.getSpeed() + ", rotation=" + head.getRotationSpeed() + ", assembly=" + head.lastException);
            }
        }

        public void checkHull() {
            hull.forEach((local, block) -> {
                var state = level.getBlockState(plot.offset(local));
                if (!state.is(block)) throw new IllegalStateException("Hull " + local + " changed from " + block + " to " + state);
            });
        }

        // The wall is one block deep. Stop when the head reaches the center of the original stone cell.
        boolean insideWall() {
            var head = Vec3.atCenterOf(plot.offset(4, 3, 8));
            return body.logicalPose().transformPosition(head).z <= origin.getZ() + 7.55;
        }

        public void checkCut() {
            if (!level.isEmptyBlock(origin.offset(4, 3, 7)) || !level.isEmptyBlock(origin.offset(3, 3, 7))) {
                throw new IllegalStateException("Borehead did not cut both stone and zinc in the tunnel face");
            }
            if (!level.getBlockState(origin.offset(7, 3, 11)).is(AllBlocks.ZINC_ORE)) {
                throw new IllegalStateException("Borehead mined zinc outside the cutter sweep");
            }
        }

        @Override
        public void close() {
            glue.discard();
            if (!body.isRemoved()) {
                if (level.getBlockEntity(plot.offset(4, 3, 9)) instanceof BoreheadBearingBlockEntity head
                        && head.getContraptionEntity() != null) head.getContraptionEntity().discard();
                body.markRemoved();
            }
        }
    }
}
