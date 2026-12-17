package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.AllSynchedDatas;
import com.zurrtum.create.client.content.equipment.toolbox.RadialToolboxMenu;
import com.zurrtum.create.client.content.equipment.toolbox.ToolboxHandlerClient;
import com.zurrtum.create.client.foundation.gui.AllGuiTextures;
import com.zurrtum.create.content.equipment.toolbox.ToolboxBlockEntity;
import com.zurrtum.create.content.equipment.toolbox.ToolboxHandler;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;

public final class ToolboxClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null && mc.player.onGround());
            var pos = context.computeOnClient(mc -> mc.player.blockPosition().east(2));
            world.getServer().runOnServer(server -> server.overworld().setBlockAndUpdate(pos,
                    AllBlocks.TOOLBOX.pick(DyeColor.BROWN).defaultBlockState()));
            context.waitFor(mc -> mc.level.getBlockEntity(pos) instanceof ToolboxBlockEntity);
            context.runOnClient(mc -> checkOverlay(mc, pos, true));
            var plot = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), new BoundingBox3i(pos, pos));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getPlot().getCenterBlock();
            });
            context.waitFor(mc -> mc.level.getBlockEntity(plot) instanceof ToolboxBlockEntity);
            context.runOnClient(mc -> {
                var pose = Sable.HELPER.getContaining(mc.level, plot).logicalPose();
                var position = new Vector3d(pose.position());
                var rotation = new Quaterniond(pose.orientation());
                try {
                    checkOverlay(mc, plot, true);
                    pose.orientation().rotateY(Math.PI / 2).rotateX(Math.PI / 4);
                    checkOverlay(mc, plot, true);
                    pose.position().add(2 * ToolboxHandler.getMaxRange(mc.player), 0, 0);
                    checkOverlay(mc, plot, false);
                } finally {
                    pose.position().set(position);
                    pose.orientation().set(rotation);
                }
                if (!ToolboxHandlerClient.onKeyInput(mc, new KeyEvent(InputConstants.KEY_LALT, 0, 0))) {
                    throw new AssertionError("Toolbelt did not handle equipped slot");
                }
            });
            context.waitFor(mc -> mc.gui.screen() instanceof RadialToolboxMenu);
            context.runOnClient(mc -> {
                try {
                    var state = RadialToolboxMenu.class.getDeclaredField("state");
                    state.setAccessible(true);
                    if (state.get(mc.gui.screen()) != RadialToolboxMenu.State.SELECT_ITEM_UNEQUIP) {
                        throw new AssertionError("Near plot toolbox opened detach-only menu");
                    }
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                } finally {
                    mc.gui.setScreen(null);
                    AllSynchedDatas.TOOLBOX.set(mc.player, new CompoundTag());
                }
            });
        }
    }

    private static void equip(Minecraft mc, BlockPos pos) {
        var slot = new CompoundTag();
        slot.store("Pos", BlockPos.CODEC, pos);
        slot.putInt("Slot", 0);
        var slots = new CompoundTag();
        slots.put(Integer.toString(mc.player.getInventory().getSelectedSlot()), slot);
        AllSynchedDatas.TOOLBOX.set(mc.player, slots);
    }

    private static void checkOverlay(Minecraft mc, BlockPos pos, boolean near) {
        equip(mc, pos);
        var box = (ToolboxBlockEntity) mc.level.getBlockEntity(pos);
        if (ToolboxHandler.withinRange(mc.player, box) != near) throw new AssertionError("Wrong toolbox range");
        var expected = near ? AllGuiTextures.TOOLBELT_SELECTED_ON : AllGuiTextures.TOOLBELT_SELECTED_OFF;
        var graphics = new GuiGraphicsExtractor(mc, new GuiRenderState(), 0, 0) {
            int icons;

            @Override
            public void blit(RenderPipeline pipeline, Identifier texture, int x, int y, float u, float v,
                             int width, int height, int textureWidth, int textureHeight) {
                if (u != expected.getStartX() || v != expected.getStartY()) {
                    throw new AssertionError("Expected " + expected + ", got UV " + u + ", " + v);
                }
                icons++;
                super.blit(pipeline, texture, x, y, u, v, width, height, textureWidth, textureHeight);
            }
        };
        ToolboxHandlerClient.renderOverlay(mc, graphics);
        if (graphics.icons != 1) throw new AssertionError("Missing equipped toolbox icon");
    }
}
