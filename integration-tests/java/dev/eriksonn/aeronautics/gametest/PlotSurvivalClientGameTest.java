package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllEntityTypes;
import com.zurrtum.create.catnip.data.Couple;
import com.zurrtum.create.catnip.data.IntAttached;
import com.zurrtum.create.client.content.contraptions.ContraptionHandlerClient;
import com.zurrtum.create.client.content.contraptions.elevator.ElevatorControlsHandler;
import com.zurrtum.create.content.contraptions.ControlledContraptionEntity;
import com.zurrtum.create.content.contraptions.actors.contraptionControls.ContraptionControlsMovement.ElevatorFloorSelection;
import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import com.zurrtum.create.content.contraptions.elevator.ElevatorContraption;
import com.zurrtum.create.content.equipment.bell.AbstractBellBlockEntity;
import com.zurrtum.create.content.equipment.blueprint.BlueprintEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.callback.FragileBlockCallback;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.tuple.MutablePair;
import org.joml.Vector3d;

import java.lang.ref.WeakReference;
import java.util.List;

public final class PlotSurvivalClientGameTest implements FabricClientGameTest {
    private static final BlockPos STAND = new BlockPos(8, -56, 8);
    private static final BlockPos BASE = STAND.south(3);

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var feet = Vec3.atBottomCenterOf(STAND);
            var plot = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(STAND.below(), Blocks.STONE.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
                level.setBlockAndUpdate(BASE, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(BASE.east(), Blocks.STONE.defaultBlockState());
                var bell = BASE.east().above();
                level.setBlockAndUpdate(bell, AllBlocks.PECULIAR_BELL.defaultBlockState()
                        .setValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR).setValue(BellBlock.FACING, Direction.NORTH));
                var body = SubLevelAssemblyHelper.assembleBlocks(level, BASE, List.of(BASE, BASE.east(), bell),
                        new BoundingBox3i(BASE, bell));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            var bell = plot.east().above();
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.001 && mc.player.onGround()
                    && mc.level.getBlockEntity(bell) instanceof AbstractBellBlockEntity);
            world.getServer().runOnServer(server -> ring(server.overworld(), bell));
            context.waitFor(mc -> mc.level.getBlockEntity(bell) instanceof AbstractBellBlockEntity be
                    && be.isRinging && be.ringDirection == Direction.NORTH);
            context.runOnClient(mc -> scroll(mc, plot.above()));
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var blueprint = new BlueprintEntity(server.overworld(), plot.north(), Direction.NORTH, Direction.UP);
                if (!blueprint.canPlayerUse(player)) throw new AssertionError("Nearby plot blueprint rejected player");
                player.teleportTo(feet.x, feet.y, feet.z - 6);
                if (blueprint.canPlayerUse(player)) throw new AssertionError("Plot blueprint usable beyond eight blocks");
            });
        }
    }

    private static void ring(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        var callback = BlockWithSubLevelCollisionCallback.sable$getCallback(state);
        if (!(callback instanceof FragileBlockCallback impact) || !impact.shouldTriggerFor(state)) {
            throw new AssertionError("Missing Create bell impact callback");
        }
        impact.onHit(level, pos, state, new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ()));
        if (!(level.getBlockEntity(pos) instanceof AbstractBellBlockEntity bell)
                || !bell.isRinging || bell.ringDirection != Direction.NORTH) {
            throw new AssertionError("North impact did not ring plot bell from north");
        }
    }

    private static void scroll(Minecraft mc, BlockPos anchor) {
        var elevator = new ElevatorContraption();
        elevator.bounds = new AABB(BlockPos.ZERO);
        elevator.namesList = List.of(IntAttached.with(0, Couple.create("G", "Ground")),
                IntAttached.with(4, Couple.create("1", "Upper")));
        var controls = new StructureBlockInfo(BlockPos.ZERO, AllBlocks.CONTRAPTION_CONTROLS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), null);
        var actor = new MovementContext(mc.level, controls, elevator);
        elevator.getBlocks().put(BlockPos.ZERO, controls);
        elevator.getActors().add(new MutablePair<>(controls, actor));
        var entity = new ElevatorCar(mc, anchor, elevator);
        var loaded = ContraptionHandlerClient.loadedContraptions.get(mc.level);
        var previous = mc.hitResult;
        loaded.put(entity.getId(), new WeakReference<>(entity));
        try {
            mc.hitResult = null;
            mc.player.setXRot(-1.5f);
            mc.player.setYRot(0);
            if (!ElevatorControlsHandler.onScroll(mc, 1) || !(actor.temporaryData instanceof ElevatorFloorSelection floor)
                    || floor.currentIndex != 1 || floor.currentTargetY != 4) {
                throw new AssertionError("Scroll did not select upper floor on plot elevator");
            }
        } finally {
            loaded.remove(entity.getId());
            mc.hitResult = previous;
        }
    }

    private static final class ElevatorCar extends ControlledContraptionEntity {
        ElevatorCar(Minecraft mc, BlockPos anchor, ElevatorContraption elevator) {
            super(AllEntityTypes.CONTROLLED_CONTRAPTION, mc.level);
            setId(-103);
            elevator.entity = this;
            setContraption(elevator);
            setPos(anchor.getX(), anchor.getY(), anchor.getZ());
        }
    }
}
