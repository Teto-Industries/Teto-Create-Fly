package dev.eriksonn.aeronautics.gametest;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.SimulatedClient;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffAction;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffItem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.index.SimItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public final class PhysicsStaffClientGameTest implements FabricClientGameTest {
    private static final BlockPos TARGET = new BlockPos(8, 24, 8);
    private static final BlockPos VIEW = TARGET.south(5).below();

    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var feet = Vec3.atBottomCenterOf(VIEW);
            world.getServer().runOnServer(server -> {
                server.overworld().setBlockAndUpdate(VIEW.below(), Blocks.STONE.defaultBlockState());
                var player = server.getPlayerList().getPlayers().getFirst();
                player.teleportTo(feet.x, feet.y + 1, feet.z);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SimItems.PHYSICS_STAFF.get()));
            });
            context.waitFor(mc -> mc.player.onGround() && mc.player.position().distanceToSqr(feet) < 0.01
                    && PhysicsStaffItem.isHolding(mc.player) && !mc.gui.hud.isHidden());
            var id = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(TARGET, Blocks.OBSIDIAN.defaultBlockState());
                var body = SubLevelAssemblyHelper.assembleBlocks(level, TARGET, List.of(TARGET),
                        new BoundingBox3i(TARGET, TARGET));
                PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
                return body.getUniqueId();
            });
            context.waitFor(mc -> SubLevelContainer.getContainer(mc.level).getSubLevel(id) != null);
            // Keep the crosshair and selection outline off the icon. An extra view rotation
            // would draw the lock beside the block instead of over its center.
            context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(TARGET.east())));
            context.waitTicks(25);
            checkLock(context.takeScreenshot("staff-lock"));

            context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(TARGET)));
            context.waitTicks(5);
            var staff = SimulatedClient.PHYSICS_STAFF_CLIENT_HANDLER;
            context.runOnClient(mc -> staff.onItemUsed(PhysicsStaffAction.START_DRAG));
            context.waitTicks(12);
            context.runOnClient(mc -> {
                var drag = staff.getDragSession();
                if (drag == null || !id.equals(drag.dragSubLevel().getUniqueId())) {
                    throw new AssertionError("Staff did not grab the locked sub-level");
                }
            });
            context.takeScreenshot("staff-drag");
            context.runOnClient(mc -> staff.onItemPunched());
            context.waitTicks(10);
            world.getServer().runOnServer(server -> {
                var level = server.overworld();
                var body = SubLevelContainer.getContainer(level).getSubLevel(id);
                if (!PhysicsStaffServerHandler.get(level).isLocked(body)) {
                    throw new AssertionError("Staff did not re-lock the dragged sub-level");
                }
            });
        }
    }

    private static void checkLock(Path path) {
        try {
            var image = ImageIO.read(path.toFile());
            // At five blocks and the default 70 degree FOV, a block spans about h/7.
            // The dark hole in the 16x16 lock's shackle is one texel right and two up.
            double texel = image.getHeight() / (7.0 * 16);
            int x = image.getWidth() / 2 - (int) Math.round(15 * texel);
            int y = image.getHeight() / 2 - (int) Math.round(2 * texel);
            int step = (int) Math.round(2 * texel);
            int hole = brightness(image, x, y);
            int shackle = Math.min(Math.min(brightness(image, x - step, y), brightness(image, x + step, y)),
                    Math.min(brightness(image, x, y - step), brightness(image, x, y + step)));
            System.out.println("TETO_GPU lockMinBrightness=" + shackle + " hole=" + hole);
            if (shackle < hole + 50) {
                throw new AssertionError("Missing lock shackle over obsidian in " + path);
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static int brightness(BufferedImage image, int x, int y) {
        int rgb = image.getRGB(x, y);
        return ((rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255)) / 3;
    }
}
