package dev.eriksonn.aeronautics.gametest;

import dev.eriksonn.aeronautics.api.levitite_blend_crystallization.LevititeBlendHelper;
import dev.eriksonn.aeronautics.api.levitite_blend_crystallization.LevititeCrystallizerManager;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.eriksonn.aeronautics.index.AeroLevititeBlendPropagationContexts;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class LevititeQueueTests {
    @GameTest(maxTicks = 160)
    public void loadedDeckHoversUntilLevititeRemoved(GameTestHelper helper) {
        PhysicsTestChunk.run(helper, 432, fixture -> {
            var level = helper.getLevel();
            var deck = new BlockPos(432 * 16 + 7, 120, 24);
            fixture.clearOnCleanup(deck.west(), deck.east());
            level.setBlockAndUpdate(deck, Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(deck.west(), AeroBlocks.LEVITITE.getDefaultState());
            level.setBlockAndUpdate(deck.east(), AeroBlocks.LEVITITE.getDefaultState());
            var body = fixture.track(SubLevelAssemblyHelper.assembleBlocks(level, deck,
                    List.of(deck.west(), deck, deck.east()), new BoundingBox3i(deck.west(), deck.east())));
            var plot = body.getPlot().getCenterBlock();
            var center = Vec3.atCenterOf(plot);
            helper.runAfterDelay(60, () -> {
                var hover = body.logicalPose().transformPosition(center);
                if (hover.distanceTo(Vec3.atCenterOf(deck)) > 0.5) throw helper.assertionException("Hover drift: " + hover);
                level.removeBlock(plot.east(), false);
                level.removeBlock(plot.west(), false);
                helper.runAfterDelay(25, () -> {
                    var fall = body.logicalPose().transformPosition(center);
                    System.out.println("TETO_LEVITITE hover=" + hover.y + " fall=" + fall.y);
                    if (hover.y - fall.y < 2) throw helper.assertionException("Deck retained lift without Levitite");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest
    public void simultaneousCrystalsSurviveReload(GameTestHelper helper) {
        var world = helper.getLevel();
        var nether = world.getServer().getLevel(Level.NETHER);
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var other = new BlockPos(pos.getX(), 110, pos.getZ());
        var old = nether.getBlockState(other);
        var blend = LevititeBlendHelper.getFluid().defaultFluidState().createLegacyBlock();
        var standard = AeroLevititeBlendPropagationContexts.STANDARD_CONTEXT.get();
        var soul = AeroLevititeBlendPropagationContexts.SOUL_CONTEXT.get();
        try {
            world.setBlockAndUpdate(pos, blend);
            nether.setBlockAndUpdate(other, blend);
            LevititeCrystallizerManager.addTicker(world, pos, 0, false, false, standard);
            LevititeCrystallizerManager.addTicker(nether, other, 0, false, false, soul);
            LevititeCrystallizerManager.addTicker(world, pos, 0, false, false, soul);
            LevititeCrystallizerManager.tick(nether);
            LevititeCrystallizerManager.tick(world);
            var first = save(helper, world);
            var second = save(helper, nether);
            LevititeCrystallizerManager.addTicker(world, pos.east(), 5, false, false, soul);
            LevititeCrystallizerManager.clearLevel(world);
            LevititeCrystallizerManager.clearLevel(nether);
            LevititeCrystallizerManager.loadData(second, nether);
            LevititeCrystallizerManager.loadData(first, world);
            LevititeCrystallizerManager.tick(world);
            LevititeCrystallizerManager.tick(nether);
            if (!world.getBlockState(pos).is(AeroBlocks.LEVITITE.get())
                    || !nether.getBlockState(other).is(AeroBlocks.PEARLESCENT_LEVITITE.get())
                    || !LevititeCrystallizerManager.getTickedPositions(world).isEmpty()
                    || !LevititeCrystallizerManager.getTickedPositions(nether).isEmpty()) {
                throw helper.assertionException("Wrong crystal or stale ticker after dimension reload");
            }
        } finally {
            nether.setBlockAndUpdate(other, old);
        }
        helper.succeed();
    }

    private static CompoundTag save(GameTestHelper helper, ServerLevel level) {
        var entries = new ListTag();
        LevititeCrystallizerManager.saveData(entries, level);
        if (entries.size() != 1) throw helper.assertionException(level.dimension() + " saved " + entries);
        // Force the guaranteed-success attempt rather than relying on random retries.
        entries.getCompoundOrEmpty(0).putInt("attempts", 5);
        var tag = new CompoundTag();
        tag.put("Levitite Manager Data", entries);
        return tag;
    }
}
