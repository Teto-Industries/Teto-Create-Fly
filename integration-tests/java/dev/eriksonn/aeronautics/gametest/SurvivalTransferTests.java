package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.content.fluids.tank.FluidTankBlockEntity;
import com.zurrtum.create.content.processing.burner.BlazeBurnerBlock;
import com.zurrtum.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.zurrtum.create.content.redstone.link.controller.LecternControllerBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class SurvivalTransferTests {
    @GameTest
    public void movingBurnerUnderStationaryTank(GameTestHelper helper) {
        checkBoiler(helper, false);
    }

    @GameTest
    public void movingTankOverStationaryBurner(GameTestHelper helper) {
        checkBoiler(helper, true);
    }

    private static void checkBoiler(GameTestHelper helper, boolean movingTank) {
        var level = helper.getLevel();
        var burner = helper.absolutePos(new BlockPos(2, 2, 2));
        var hot = AllBlocks.BLAZE_BURNER.defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.SEETHING);
        level.setBlockAndUpdate(burner, hot);
        level.setBlockAndUpdate(burner.above(), AllBlocks.FLUID_TANK.defaultBlockState());
        var tank = (FluidTankBlockEntity) level.getBlockEntity(burner.above());
        tank.boiler.updateTemperature(tank);
        if (tank.boiler.activeHeat != 2) throw helper.assertionException("World heater not registered");

        var body = assemble(level, movingTank ? burner.above() : burner);
        try {
            var plot = body.getPlot().getCenterBlock();
            if (movingTank) tank = (FluidTankBlockEntity) level.getBlockEntity(plot);
            var local = tank.getBlockPos().below();
            var pose = body.logicalPose();
            var sample = Vec3.atCenterOf(movingTank ? local : plot);
            var target = Vec3.atCenterOf(burner);
            tank.boiler.attachedEngines = 1;
            for (int i = 0; i < 3; i++) {
                if (i == 1) pose.orientation().rotateY(Math.PI / 2);
                if (i == 2) pose.orientation().rotateX(Math.PI / 4);
                var delta = target.subtract(pose.transformPosition(sample));
                pose.position().add(delta.x, delta.y, delta.z);
                body.updateBoundingBox();
                checkHeat(helper, tank, 2, false);
                // A local passive heater is a match, not a miss; two active heaters must not sum.
                level.setBlockAndUpdate(local, hot.setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.SMOULDERING));
                checkHeat(helper, tank, 0, true);
                level.setBlockAndUpdate(local, hot);
                checkHeat(helper, tank, 2, false);
                level.removeBlock(local, false);
                pose.position().add(3, 0, 0);
                body.updateBoundingBox();
                checkHeat(helper, tank, 0, false);
            }
            if (movingTank) {
                var heater = assemble(level, burner);
                try {
                    heater.updateBoundingBox();
                    var heatSource = heater.logicalPose().transformPosition(Vec3.atCenterOf(heater.getPlot().getCenterBlock()));
                    var align = heatSource.subtract(pose.transformPosition(sample));
                    pose.position().add(align.x, align.y, align.z);
                    body.updateBoundingBox();
                    checkHeat(helper, tank, 2, false);
                } finally {
                    heater.markRemoved();
                }
            }
        } finally {
            body.markRemoved();
        }
        helper.succeed();
    }

    private static void checkHeat(GameTestHelper helper, FluidTankBlockEntity tank, int heat, boolean passive) {
        var boiler = tank.boiler;
        // Force motion-only detection, without any neighbor notification from the fixture.
        boiler.needsHeatLevelUpdate = false;
        for (int tick = 0; tick < 22; tick++) boiler.tick(tank);
        if (boiler.activeHeat != heat || boiler.passiveHeat != passive) {
            throw helper.assertionException("Expected heat " + heat + "/" + passive + " at " + tank.getBlockPos()
                    + ", got " + boiler.activeHeat + "/" + boiler.passiveHeat);
        }
    }

    @GameTest
    public void lecternStopsUserAndDropsOnlyOnBreak(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, AllBlocks.LECTERN_CONTROLLER.defaultBlockState());
        var source = (LecternControllerBlockEntity) level.getBlockEntity(pos);
        var stack = AllItems.LINKED_CONTROLLER.getDefaultInstance();
        stack.set(AllDataComponents.LINKED_CONTROLLER_ITEMS,
                ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD))));
        source.setController(stack);
        var player = helper.makeMockServerPlayerInLevel();
        int before = drops(level, stack);
        try {
            player.setPos(Vec3.atBottomCenterOf(pos).add(1, 0, 0));
            source.tryStartUsing(player);
            if (!source.isUsedBy(player)) throw helper.assertionException("Could not start using lectern");
            var body = assemble(level, pos);
            try {
                var plot = body.getPlot().getCenterBlock();
                var moved = (LecternControllerBlockEntity) level.getBlockEntity(plot);
                if (source.hasUser() || LecternControllerBlockEntity.playerIsUsingLectern(player)
                        || drops(level, stack) != before || !ItemStack.matches(moved.getController(), stack)) {
                    throw helper.assertionException("Assembly kept a user, lost bindings or duplicated controller");
                }
                moved.tick(); // Revalidate the copied user against the stopped player.
                moved.tick();
                moved.tryStartUsing(player);
                if (!moved.isUsedBy(player)) throw helper.assertionException("Could not use assembled lectern");
                SimAssemblyHelper.disassembleSubLevel(level, body, plot, pos, Rotation.NONE, false);
                if (moved.hasUser() || LecternControllerBlockEntity.playerIsUsingLectern(player)
                        || drops(level, stack) != before) {
                    throw helper.assertionException("Disassembly kept a user or duplicated controller");
                }
            } finally {
                if (!body.isRemoved()) body.markRemoved();
            }
            level.destroyBlock(pos, false);
            if (drops(level, stack) != before + 1) throw helper.assertionException("Expected one bound controller on break");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static int drops(ServerLevel level, ItemStack expected) {
        int count = 0;
        for (var entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity item && ItemStack.matches(item.getItem(), expected)) count++;
        }
        return count;
    }

    private static ServerSubLevel assemble(ServerLevel level, BlockPos pos) {
        return SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), new BoundingBox3i(pos, pos));
    }
}
