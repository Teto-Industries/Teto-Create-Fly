package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.AllDataComponents;
import com.zurrtum.create.AllItems;
import com.zurrtum.create.client.Create;
import com.zurrtum.create.client.catnip.render.SuperByteBufferRenderState;
import com.zurrtum.create.client.content.schematics.client.SchematicAndQuillHandler;
import com.zurrtum.create.client.content.schematics.client.SchematicHandler;
import com.zurrtum.create.client.content.schematics.client.SchematicPromptScreen;
import com.zurrtum.create.client.content.schematics.client.tools.DeployTool;
import com.zurrtum.create.client.content.schematics.client.tools.ToolType;
import com.zurrtum.create.content.schematics.SchematicItem;
import com.zurrtum.create.foundation.utility.CreatePaths;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.util.SableNBTUtils;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PlotSchematicClientGameTest implements FabricClientGameTest {
    private static final BlockPos STAND = new BlockPos(8, -56, 8);
    private static final BlockPos MOVED = STAND.above().south(4);

    @Override
    public void runTest(ClientGameTestContext context) {
        try {
            Files.createDirectories(CreatePaths.SCHEMATICS_DIR);
            var file = Files.createTempFile(CreatePaths.SCHEMATICS_DIR, "plot-preview-", ".nbt");
            try {
                previewInFirstWorld(context, file);
                context.runOnClient(mc -> {
                    assertReleased();
                    if (Create.SCHEMATIC_AND_QUILL_HANDLER.firstPos != null) throw new AssertionError("Cross-world corner");
                });
                try (var next = context.worldBuilder().create()) {
                    context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
                    context.runOnClient(mc -> checkReopened(mc, file));
                }
                context.runOnClient(mc -> assertReleased());
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void previewInFirstWorld(ClientGameTestContext context, Path file) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var feet = Vec3.atBottomCenterOf(STAND);
            var plots = world.getServer().computeOnServer(server -> {
                var level = server.overworld();
                level.setBlockAndUpdate(STAND.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(STAND.below().east(), Blocks.GOLD_BLOCK.defaultBlockState());
                server.getPlayerList().getPlayers().getFirst().setGameMode(GameType.CREATIVE);
                server.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
                return List.of(plot(level, STAND.above().south(2)), plot(level, MOVED.east(4)));
            });
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < .001 && mc.player.onGround()
                    && mc.level.getBlockState(STAND.below()).is(Blocks.STONE)
                    && mc.player.isCreative() && mc.level.getBlockState(STAND.below().east()).is(Blocks.GOLD_BLOCK)
                    && plots.stream().allMatch(pos -> mc.level.getBlockState(pos).is(Blocks.STONE)));
            context.waitTicks(4);
            var selection = new SchematicAndQuillHandler();
            var first = plots.getFirst();
            context.runOnClient(mc -> {
                clickCorner(mc, selection, 0);
                if (!first.equals(selection.firstPos)) throw new AssertionError("First corner: " + selection.firstPos);
            });
            world.getServer().runOnServer(server -> movePlot(server.overworld(), first));
            context.waitFor(mc -> plotAt(mc, first).renderPose().transformPosition(Vec3.atCenterOf(first))
                    .distanceTo(Vec3.atCenterOf(MOVED)) < .01);
            context.waitTicks(4);
            context.runOnClient(mc -> {
                clickCorner(mc, selection, -45);
                var plot = plotAt(mc, first);
                var target = plotAt(mc, plots.getLast()).logicalPose().transformPosition(Vec3.atCenterOf(plots.getLast()));
                var expected = BlockPos.containing(plot.logicalPose().transformPositionInverse(target));
                if (!first.equals(selection.firstPos) || !expected.equals(selection.secondPos)) {
                    throw new AssertionError("Cross-plot corners: " + selection.firstPos + ", " + selection.secondPos
                            + "; expected " + first + ", " + expected);
                }
                mc.player.setYRot(0);
                if (selection.pickSelectionFace(mc.player) != Direction.EAST) {
                    throw new AssertionError("Resize ray missed rotated selection entry");
                }
                selection.discard(mc);
                if (selection.firstPos != null || selection.secondPos != null) throw new AssertionError("Stale corners");
            });
            checkPlacement(context);
            context.runOnClient(mc -> preview(mc, first, file));
            context.waitTicks(3);
            context.runOnClient(mc -> {
                var handler = Create.SCHEMATIC_HANDLER;
                if (!handler.isActive()) throw new AssertionError("Preview disappeared before cancel");
                mc.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                handler.tick(mc);
                assertReleased();
                if (!render(mc).draws.isEmpty()) throw new AssertionError("Ghost preview");
                checkPlotReplacement(mc, first);
                clickCorner(mc, Create.SCHEMATIC_AND_QUILL_HANDLER, 0, 90);
                if (Create.SCHEMATIC_AND_QUILL_HANDLER.firstPos == null) throw new AssertionError("Missing world corner");
                // Leave this preview active through a real disconnect.
                checkReopened(mc, file);
            });
        }
    }

    private static void checkPlotReplacement(Minecraft mc, BlockPos first) {
        var selection = Create.SCHEMATIC_AND_QUILL_HANDLER;
        clickCorner(mc, selection, 0);
        clickCorner(mc, selection, 0);
        if (!first.equals(selection.firstPos) || !first.equals(selection.secondPos)) {
            throw new AssertionError("Expected both corners on original plot");
        }
        mc.gui.setScreen(new SchematicPromptScreen());
        try {
            // Replay removal and tracking in one client task: no quill tick sees the empty slot.
            var container = SubLevelContainer.getContainer(mc.level);
            var old = plotAt(mc, first);
            var slot = old.getPlot().plotPos;
            var origin = container.getOrigin();
            container.removeSubLevel(old, SubLevelRemovalReason.REMOVED);
            var replacement = container.allocateSubLevel(UUID.randomUUID(), slot.x() - origin.x, slot.z() - origin.y, old.logicalPose());
            if (plotAt(mc, first) != replacement) throw new AssertionError("Plot slot not reused");
            var name = "reused-" + UUID.randomUUID();
            selection.saveSchematic(mc, name, false);
            if (selection.firstPos != null || selection.secondPos != null
                    || Files.exists(CreatePaths.SCHEMATICS_DIR.resolve(name + ".nbt"))) {
                throw new AssertionError("Quill rebound to replacement plot");
            }
        } finally {
            mc.gui.setScreen(null);
        }
    }

    private static void checkReopened(Minecraft mc, Path file) {
        var anchor = mc.player.blockPosition().south(3);
        equip(mc, file, anchor, Mirror.NONE);
        var delta = Vec3.atLowerCornerOf(anchor).subtract(mc.player.getEyePosition());
        var root = new Matrix4f().translation((float) delta.x, (float) delta.y, (float) delta.z);
        var nested = new Matrix4f(root).translate(1.25f, 2, -.5f).rotateX((float) (Math.PI / 3));
        render(mc).checkModels(root, nested);
    }

    private static void assertReleased() {
        var handler = Create.SCHEMATIC_HANDLER;
        if (handler.isActive() || handler.isDeployed() || handler.getActiveSchematicItem() != null
                || !handler.getCurrentSchematicName().equals("-")) throw new AssertionError("Stale schematic ownership");
        try {
            var field = SchematicHandler.class.getDeclaredField("renderers");
            field.setAccessible(true);
            for (var renderer : (Object[]) field.get(handler)) {
                if (renderer != null) throw new AssertionError("Retained preview: " + renderer);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void checkPlacement(ClientGameTestContext context) {
        var stale = STAND.above(4);
        var target = stale.west(4);
        try {
            var uploaded = Files.createDirectories(CreatePaths.UPLOADED_SCHEMATICS_DIR.resolve("preview"));
            var file = Files.createTempFile(CreatePaths.SCHEMATICS_DIR, "instant-", ".nbt");
            var serverFile = uploaded.resolve(file.getFileName());
            try {
                var template = context.computeOnClient(mc -> {
                    var pair = new StructureTemplate();
                    pair.fillFromWorld(mc.level, STAND.below(), new BlockPos(2, 1, 1), false, List.of(Blocks.AIR));
                    return pair.save(new CompoundTag());
                });
                try (var out = Files.newOutputStream(file)) {
                    NbtIo.writeCompressed(template, out);
                }
                Files.copy(file, serverFile);
                context.runOnClient(mc -> {
                    var handler = equip(mc, file, stale, Mirror.LEFT_RIGHT);
                    var transform = handler.getTransformation();
                    transform.moveTo(target);
                    transform.rotate90(true);
                    transform.flip(Direction.Axis.X);
                    handler.markDirty();
                    // Click in this same tick, before the held stack has received any sync.
                    handler.equip(ToolType.PRINT);
                    handler.onMouseInput(mc, InputConstants.MOUSE_BUTTON_RIGHT);
                    assertReleased();
                });
                context.waitFor(mc -> mc.level.getBlockState(target.east()).is(Blocks.STONE)
                        && mc.level.getBlockState(target.east().south()).is(Blocks.GOLD_BLOCK));
                context.runOnClient(mc -> {
                    if (!mc.level.isEmptyBlock(stale) || !mc.level.isEmptyBlock(stale.east())) {
                        throw new AssertionError("Instant print wrote the stale destination");
                    }
                });
                checkDoubleFlip(context, file, stale.north(3), Direction.Axis.X, Direction.Axis.Z);
                checkDoubleFlip(context, file, stale.north(6), Direction.Axis.Z, Direction.Axis.X);
            } finally {
                Files.deleteIfExists(serverFile);
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void checkDoubleFlip(ClientGameTestContext context, Path file, BlockPos target,
                                        Direction.Axis first, Direction.Axis second) {
        var stone = target.east().south();
        var gold = target.south();
        context.runOnClient(mc -> {
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            Create.SCHEMATIC_HANDLER.tick(mc);
            var handler = equip(mc, file, target, Mirror.NONE);
            handler.equip(ToolType.PRINT);
            var transform = handler.getTransformation();
            transform.flip(first);
            transform.flip(second);
            for (int tick = 0; tick < 40; tick++) transform.tick();
            var model = render(mc).draws.stream().filter(draw -> draw.geometry instanceof SuperByteBufferRenderState)
                    .findFirst().orElseThrow().pose;
            for (int x = 0; x < 2; x++) {
                var center = model.transformPosition(new Vector3f(x + .5f, .5f, .5f));
                var world = mc.player.getEyePosition().add(center.x, center.y, center.z);
                if (world.distanceTo(Vec3.atCenterOf(x == 0 ? stone : gold)) > .001
                        || transform.toLocalSpace(world).distanceTo(new Vec3(x + .5, .5, .5)) > .001) {
                    throw new AssertionError("Double flip " + first + "/" + second + " at " + world);
                }
            }
            handler.onMouseInput(mc, InputConstants.MOUSE_BUTTON_RIGHT);
        });
        context.waitFor(mc -> mc.level.getBlockState(stone).is(Blocks.STONE)
                && mc.level.getBlockState(gold).is(Blocks.GOLD_BLOCK));
    }

    private static SchematicHandler equip(Minecraft mc, Path file, BlockPos anchor, Mirror mirror) {
        var item = SchematicItem.create(mc.level, file.getFileName().toString(), "preview");
        item.set(AllDataComponents.SCHEMATIC_ANCHOR, anchor);
        item.set(AllDataComponents.SCHEMATIC_DEPLOYED, true);
        item.set(AllDataComponents.SCHEMATIC_MIRROR, mirror);
        mc.player.setItemInHand(InteractionHand.MAIN_HAND, item);
        var handler = Create.SCHEMATIC_HANDLER;
        handler.tick(mc);
        return handler;
    }

    private static BlockPos plot(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), new BoundingBox3i(pos, pos));
        PhysicsStaffServerHandler.get(level).toggleLock(body.getUniqueId());
        return body.getPlot().getCenterBlock();
    }

    private static void movePlot(ServerLevel level, BlockPos first) {
        var body = (ServerSubLevel) Sable.HELPER.getContaining(level, first);
        var staff = PhysicsStaffServerHandler.get(level);
        staff.toggleLock(body.getUniqueId());
        var pose = body.logicalPose();
        pose.position().add(0, 0, 2);
        pose.orientation().rotationY(Math.PI / 2);
        SubLevelPhysicsSystem.get(level).getPipeline().teleport(body, pose.position(), pose.orientation());
        body.updateLastPose();
        body.updateBoundingBox();
        staff.toggleLock(body.getUniqueId());
    }

    private static ClientSubLevel plotAt(Minecraft mc, BlockPos pos) {
        return (ClientSubLevel) Sable.HELPER.getContaining(mc.level, pos);
    }

    private static void clickCorner(Minecraft mc, SchematicAndQuillHandler selection, float yaw) {
        clickCorner(mc, selection, yaw, 0);
    }

    private static void clickCorner(Minecraft mc, SchematicAndQuillHandler selection, float yaw, float pitch) {
        var previous = mc.player.getMainHandItem();
        try {
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.SCHEMATIC_AND_QUILL.getDefaultInstance());
            mc.player.setXRot(pitch);
            mc.player.setYRot(yaw);
            selection.tick(mc);
            if (!selection.onMouseInput(mc, InputConstants.MOUSE_BUTTON_RIGHT)) throw new AssertionError("Quill inactive");
        } finally {
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, previous);
        }
    }

    private static void preview(Minecraft mc, BlockPos first, Path file) {
        try {
            var block = new StructureTemplate();
            block.fillFromWorld(mc.level, STAND.below(), new BlockPos(1, 1, 1), false, List.of(Blocks.AIR));
            var root = block.save(new CompoundTag());
            var child = root.copy();
            child.store("uuid", UUIDUtil.CODEC, UUID.randomUUID());
            child.put("position", SableNBTUtils.writeVector3d(new Vector3d(1.25, 2, -.5)));
            child.put("orientation", SableNBTUtils.writeQuaternion(new Quaterniond().rotationX(Math.PI / 3)));
            var children = new ListTag();
            children.add(child);
            root.put("sub_levels", children);
            try (var out = Files.newOutputStream(file)) {
                NbtIo.writeCompressed(root, out);
            }
            deploy(mc, first, SchematicItem.create(mc.level, file.getFileName().toString(), "preview"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void deploy(Minecraft mc, BlockPos first, ItemStack item) {
        var handler = Create.SCHEMATIC_HANDLER;
        mc.player.setItemInHand(InteractionHand.MAIN_HAND, item);
        handler.equip(ToolType.DEPLOY);
        // Force the chaser across frames; the very first plot outline must already be aligned.
        mc.player.setXRot(90);
        handler.tick(mc);
        mc.player.setXRot(0);
        handler.tick(mc);
        var pose = plotAt(mc, first).renderPose();
        var offset = pose.transformPosition(Vec3.atLowerCornerOf(first)).subtract(mc.player.getEyePosition());
        var expected = new Matrix4f().translation((float) offset.x, (float) offset.y, (float) offset.z)
                .rotate(new Quaternionf(pose.orientation()));
        var outline = render(mc).getOnlyOutline();
        checkPose("Deploy outline", outline, expected);
        if (!handler.onMouseInput(mc, InputConstants.MOUSE_BUTTON_RIGHT) || !handler.isDeployed()
                || !first.equals(item.get(AllDataComponents.SCHEMATIC_ANCHOR))) {
            throw new AssertionError("Deploy anchor: " + item.get(AllDataComponents.SCHEMATIC_ANCHOR));
        }
        var nested = new Matrix4f(expected).translate(1.25f, 2, -.5f).rotateX((float) (Math.PI / 3));
        var childMesh = render(mc).checkModels(expected, nested);
        if (render(mc).checkModels(expected, nested) != childMesh) {
            throw new AssertionError("Unchanged child mesh rebuilt between submissions");
        }
        new SelectionProbe().check(mc);
    }

    private static final class SelectionProbe extends DeployTool {
        void check(Minecraft mc) {
            init();
            updateSelection(mc);
            if (!schematicSelected || selectedFace != Direction.EAST) {
                throw new AssertionError("Deployed schematic ray: " + selectedFace);
            }
        }
    }

    private static void checkPose(String label, Matrix4f actual, Matrix4f expected) {
        if (!actual.equals(expected, .001f)) throw new AssertionError(label + ": " + actual + " expected " + expected);
    }

    private record Draw(Matrix4f pose, Object geometry) {}

    private record Frame(List<Draw> draws) {
        Matrix4f getOnlyOutline() {
            if (draws.size() != 1 || draws.getFirst().geometry instanceof SuperByteBufferRenderState) {
                throw new AssertionError("Expected only deploy outline: " + draws);
            }
            return draws.getFirst().pose;
        }

        Object checkModels(Matrix4f root, Matrix4f child) {
            var models = draws.stream().filter(draw -> draw.geometry instanceof SuperByteBufferRenderState).toList();
            if (models.size() != 2) throw new AssertionError("Expected root and child models: " + draws);
            var nested = models.getFirst().pose.equals(child, .001f) ? models.getFirst() : models.getLast();
            checkPose("Child preview", nested.pose, child);
            checkPose("Root preview", (nested == models.getFirst() ? models.getLast() : models.getFirst()).pose, root);
            return nested.geometry;
        }
    }

    private static Frame render(Minecraft mc) {
        var camera = new CameraRenderState();
        camera.pos = mc.player.getEyePosition();
        var draws = new ArrayList<Draw>();
        var collector = (SubmitNodeCollector) Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(),
                new Class<?>[]{SubmitNodeCollector.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("submitCustomGeometry")) throw new AssertionError(method);
                    draws.add(new Draw(new Matrix4f(((PoseStack) args[0]).last().pose()), args[2]));
                    return null;
                });
        Create.SCHEMATIC_HANDLER.render(mc, new PoseStack(), collector, camera);
        return new Frame(draws);
    }
}
