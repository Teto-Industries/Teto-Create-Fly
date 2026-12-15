package dev.eriksonn.aeronautics.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.simulated_team.simulated.content.entities.launched_plunger.LaunchedPlungerEntityRenderer;
import dev.simulated_team.simulated.index.SimEntityTypes;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public final class PlungerClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(final ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.level != null);
            context.runOnClient(client -> {
                // The fixed model-space quarter turn must not interpolate with the tick.
                final Matrix4f expected = body(client, 180, 180, 1);
                if (!expected.equals(body(client, 180, 180, 0), 1e-5f)
                        || !expected.equals(body(client, 179, -179, 0.5f), 1e-5f)) {
                    throw new AssertionError("Flying plunger rotated away from its interpolated yaw");
                }

                final Vec3 start = client.gameRenderer.mainCamera().position();
                final Vec3 east = start.add(4, 0, 0);
                final var first = rope(client, start, east);
                rope(client, start, start.add(0, 4, 0));
                final var repeated = rope(client, start, east);
                if (!first.equals(repeated) || Math.abs(first.get(1).x) > 1e-5f) {
                    throw new AssertionError("First rope ring must face east regardless of the previous tether");
                }
                rope(client, start, start);
            });
        }
    }

    private static Matrix4f body(Minecraft client, float previous, float current, float pt) {
        final var entity = SimEntityTypes.PLUNGER.create(client.level);
        entity.setYRot(current);
        entity.yRotO = previous;
        final var renderer = (LaunchedPlungerEntityRenderer) client.getEntityRenderDispatcher().getRenderer(entity);
        final List<Matrix4f> poses = new ArrayList<>();
        renderer.render(entity, Mth.rotLerp(pt, previous, current), pt, new PoseStack(),
                collector((stack, geometry) -> poses.add(new Matrix4f(stack.last().pose()))), 0);
        // An unowned plunger has no rope, so the first submission is the body.
        return poses.getFirst();
    }

    private static List<Vector3f> rope(Minecraft client, Vec3 start, Vec3 end) {
        final List<Vector3f> vertices = new ArrayList<>();
        final var sink = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("addVertex")) {
                        final var point = new Vector3f((float) args[0], (float) args[1], (float) args[2]);
                        if (!point.isFinite()) throw new AssertionError("Non-finite tether vertex: " + point);
                        vertices.add(point);
                    }
                    return proxy;
                });
        LaunchedPlungerEntityRenderer.renderRope(List.of(start, start, end, end),
                collector((stack, geometry) -> geometry.render(stack.last(), sink)), client.level, new PoseStack());
        return vertices;
    }

    private static SubmitNodeCollector collector(BiConsumer<PoseStack, SubmitNodeCollector.CustomGeometryRenderer> submit) {
        return (SubmitNodeCollector) Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(),
                new Class<?>[]{SubmitNodeCollector.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("submitCustomGeometry")) throw new AssertionError(method);
                    submit.accept((PoseStack) args[0], (SubmitNodeCollector.CustomGeometryRenderer) args[2]);
                    return null;
                });
    }
}
