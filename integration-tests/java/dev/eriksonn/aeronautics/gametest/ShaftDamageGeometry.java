package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zurrtum.create.client.content.kinetics.simpleRelays.BracketedKineticBlockEntityRenderer.BracketedKineticRenderState;
import com.zurrtum.create.client.flywheel.lib.model.baked.AbstractMeshBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.model.ModelBakery;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Execute the full shaft renderer's deferred geometry while its extracted mesh is still borrowed. */
final class ShaftDamageGeometry extends SubmitNodeStorage {
    private final Mesh shaft = new Mesh();
    private final Mesh cracks = new Mesh();

    @Override
    public void submitCustomGeometry(PoseStack stack, RenderType type, CustomGeometryRenderer geometry) {
        geometry.render(stack.last().copy(), type == ModelBakery.DESTROY_TYPES.get(6) ? cracks : shaft);
    }

    static void check(BracketedKineticRenderState state, PoseStack.Pose plot) {
        var live = capture(state, plot);
        // Replay the same mesh at another angle and nonuniform body scale without changing the live pose or state.
        var scaled = new PoseStack();
        scaled.last().set(plot);
        scaled.scale(1.25f, .75f, 1.5f);
        var next = new BracketedKineticRenderState();
        next.blockEntityType = state.blockEntityType;
        next.blockPos = state.blockPos;
        next.breakProgress = state.breakProgress;
        next.model = state.model;
        next.axis = state.axis;
        next.angle = state.angle + 37;
        var replay = capture(next, scaled.last());
        var transform = new Matrix4f(scaled.last().pose()).translate(.5f, .5f, .5f)
                .rotateX((float) Math.toRadians(37)).translate(-.5f, -.5f, -.5f).mul(new Matrix4f(plot.pose()).invert());
        if (live.positions.size() != replay.positions.size()) throw new AssertionError("Shaft damage mesh changed");
        for (int i = 0; i < live.positions.size(); i++) {
            var expected = transform.transformPosition(live.positions.get(i));
            if (!expected.equals(replay.positions.get(i), 1e-4f) || !live.uvs.get(i).equals(replay.uvs.get(i), 1e-4f)) {
                throw new AssertionError("Damage failed to follow scaled shaft at vertex " + i);
            }
        }
    }

    private static Mesh capture(BracketedKineticRenderState state, PoseStack.Pose pose) {
        var stack = new PoseStack();
        stack.last().set(pose);
        var output = new ShaftDamageGeometry();
        Minecraft.getInstance().getBlockEntityRenderDispatcher()
                .submit(state, stack, output, new CameraRenderState());
        if (output.shaft.positions.isEmpty() || !output.shaft.positions.equals(output.cracks.positions)
                || output.cracks.uvs.size() != output.shaft.positions.size()) {
            throw new AssertionError("Expected one stage-6 decal per shaft vertex, got "
                    + output.cracks.positions.size() + "/" + output.shaft.positions.size());
        }
        return output.cracks;
    }

    private static final class Mesh extends AbstractMeshBuffer {
        final List<Vector3f> positions = new ArrayList<>();
        final List<Vector2f> uvs = new ArrayList<>();

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            positions.add(new Vector3f(x, y, z));
            return this;
        }
        @Override public VertexConsumer setUv(float u, float v) {
            uvs.add(new Vector2f(u, v));
            return this;
        }
        @Override public VertexConsumer setColor(int color) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
