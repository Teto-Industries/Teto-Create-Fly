package dev.eriksonn.aeronautics.gametest;

import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.AllTrackMaterials;
import com.zurrtum.create.catnip.data.Couple;
import com.zurrtum.create.client.content.trains.track.TrackBlockOutline;
import com.zurrtum.create.content.trains.track.BezierConnection;
import com.zurrtum.create.content.trains.track.TrackBlock;
import com.zurrtum.create.content.trains.track.TrackBlockEntity;
import com.zurrtum.create.content.trains.track.TrackShape;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class PlotTrackClientGameTest implements FabricClientGameTest {
    private static final BlockPos STAND = new BlockPos(8, -56, 8);

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var feet = Vec3.atBottomCenterOf(STAND);
            var start = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(STAND.below(), Blocks.STONE.defaultBlockState());
                var player = server.getPlayerList().getPlayers().getFirst();
                player.teleportTo(feet.x, feet.y, feet.z);
                var anchor = STAND.south(4);
                level.setBlockAndUpdate(anchor, Blocks.STONE.defaultBlockState());
                var body = SubLevelAssemblyHelper.assembleBlocks(level, anchor, List.of(anchor), new BoundingBox3i(anchor, anchor));
                var pose = body.logicalPose();
                pose.orientation().rotationY(Math.PI / 2);
                SubLevelPhysicsSystem.get(level).getPipeline().teleport(body, pose.position(), pose.orientation());
                body.updateLastPose();
                body.updateBoundingBox();
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                var base = body.getPlot().getCenterBlock();
                placeAndSelect(level, player, base);
                return connect(level, base.above());
            });
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.001 && mc.player.onGround()
                    && TrackBlockOutline.TRACKS_WITH_TURNS.get(mc.level).containsKey(start));
            context.waitTicks(4);
            context.runOnClient(mc -> pickCurve(mc, start));
        }
    }

    private static void placeAndSelect(ServerLevel level, Player player, BlockPos base) {
        player.setYRot(0);
        player.setXRot(0);
        var stack = new ItemStack(AllItems.TRACK, 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hand = InteractionHand.MAIN_HAND;
        stack.useOn(new UseOnContext(player, hand, new BlockHitResult(Vec3.atBottomCenterOf(base.above()), Direction.UP, base, false)));
        var state = level.getBlockState(base.above());
        if (!state.is(AllBlocks.TRACK) || state.getValue(TrackBlock.SHAPE) != TrackShape.XO) {
            throw new AssertionError("South-facing player should place local X rail: " + state);
        }
        stack.useOn(new UseOnContext(player, hand, new BlockHitResult(Vec3.atCenterOf(base.above()), Direction.UP, base.above(), false)));
        var selection = stack.get(AllDataComponents.TRACK_CONNECTING_FROM);
        if (selection == null || selection.axis().x > -0.99) throw new AssertionError("Wrong track end: " + selection);
    }

    private static BlockPos connect(ServerLevel level, BlockPos center) {
        var a = center.east().north(4);
        var b = center.east(2).south(4);
        var state = AllBlocks.TRACK.defaultBlockState().setValue(TrackBlock.HAS_BE, true);
        level.setBlockAndUpdate(a, state);
        level.setBlockAndUpdate(b, state);
        var south = new Vec3(0, 0, 1);
        var up = new Vec3(0, 1, 0);
        var curve = new BezierConnection(Couple.create(a, b), Couple.create(
                AllBlocks.TRACK.getCurveStart(level, a, state, south),
                AllBlocks.TRACK.getCurveStart(level, b, state, south.scale(-1))),
                Couple.create(south, south.scale(-1)), Couple.create(up, up), true, false, AllTrackMaterials.ANDESITE);
        ((TrackBlockEntity) level.getBlockEntity(a)).addConnection(curve);
        ((TrackBlockEntity) level.getBlockEntity(b)).addConnection(curve.secondary());
        return a;
    }

    private static void pickCurve(Minecraft mc, BlockPos start) {
        var track = TrackBlockOutline.TRACKS_WITH_TURNS.get(mc.level).get(start);
        var curve = track.getConnections().values().iterator().next();
        var pose = Sable.HELPER.getContainingClient(track).renderPose();
        var eye = mc.player.getEyePosition();
        var aim = pose.transformPosition(curve.getPosition(0.5)).subtract(eye);
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
        mc.player.setXRot((float) Math.toDegrees(Math.atan2(-aim.y, aim.horizontalDistance())));
        mc.hitResult = null;
        TrackBlockOutline.pickCurves(mc);
        if (TrackBlockOutline.result == null || TrackBlockOutline.result.blockEntity() != track) {
            throw new AssertionError("Missed synced curve on rotated plot");
        }
        var nearer = pose.transformPositionInverse(eye.add(aim.scale(0.25)));
        mc.hitResult = new BlockHitResult(nearer, Direction.UP, BlockPos.containing(nearer), false);
        TrackBlockOutline.pickCurves(mc);
        if (TrackBlockOutline.result != null) throw new AssertionError("Selected rail behind nearer plot hit");
    }
}
