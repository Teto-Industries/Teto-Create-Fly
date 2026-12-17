package com.zurrtum.create.client.flywheel.backend.engine.embed;

import com.zurrtum.create.client.flywheel.api.instance.Instance;
import com.zurrtum.create.client.flywheel.api.instance.InstanceType;
import com.zurrtum.create.client.flywheel.api.instance.Instancer;
import com.zurrtum.create.client.flywheel.api.instance.InstancerProvider;
import com.zurrtum.create.client.flywheel.api.model.Model;
import com.zurrtum.create.client.flywheel.api.visualization.VisualEmbedding;
import com.zurrtum.create.client.flywheel.backend.compile.ContextShader;
import com.zurrtum.create.client.flywheel.backend.engine.EngineImpl;
import com.zurrtum.create.client.flywheel.backend.gl.shader.GlProgram;
import com.zurrtum.create.client.flywheel.lib.util.ExtraMemoryOps;
import net.minecraft.core.Vec3i;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

public class EmbeddedEnvironment implements VisualEmbedding, Environment {
    private final EngineImpl engine;
    private final Vec3i renderOrigin;
    @Nullable
    private final EmbeddedEnvironment parent;
    private final InstancerProvider instancerProvider;

    private final Matrix4f pose = new Matrix4f();
    private float radiusScale = 1;
    private final Matrix3f normal = new Matrix3f();
    private final Matrix4f poseComposed = new Matrix4f();
    private final Matrix3f normalComposed = new Matrix3f();

    private int scene = -1; // inherit
    private float sky;
    private final Matrix4f lighting = new Matrix4f();
    private int sceneComposed;
    private float skyComposed;
    private final Matrix4f lightingComposed = new Matrix4f();

    public int matrixIndex;

    private boolean inRange = true;
    private boolean deleted;

    public int sceneId() {
        return sceneComposed;
    }

    @Override
    public boolean inRange() {
        return inRange;
    }

    public EmbeddedEnvironment(EngineImpl engine, Vec3i renderOrigin, @Nullable EmbeddedEnvironment parent) {
        this.engine = engine;
        this.renderOrigin = renderOrigin;
        this.parent = parent;

        instancerProvider = new InstancerProvider() {
            @Override
            public <I extends Instance> Instancer<I> instancer(InstanceType<I> type, Model model, int bias) {
                // Kinda cursed usage of anonymous classes here, but it does the job.
                return engine.instancer(EmbeddedEnvironment.this, type, model, bias);
            }
        };
    }

    public EmbeddedEnvironment(EngineImpl engine, Vec3i renderOrigin) {
        this(engine, renderOrigin, null);
    }

    @Override
    public void transforms(Matrix4fc pose, Matrix3fc normal) {
        this.pose.set(pose);
        this.normal.set(normal);
        // Largest absolute row sum of A^T A bounds squared stretch even after a
        // child rotation mixes the scaled axes. Exact for orthogonal columns.
        var x = pose.getColumn(0, new Vector3f());
        var y = pose.getColumn(1, new Vector3f());
        var z = pose.getColumn(2, new Vector3f());
        float xy = Math.abs(x.dot(y)), xz = Math.abs(x.dot(z)), yz = Math.abs(y.dot(z));
        radiusScale = (float) Math.sqrt(Math.max(x.lengthSquared() + xy + xz,
            Math.max(y.lengthSquared() + xy + yz, z.lengthSquared() + xz + yz)));
    }

    @Override
    public void setLighting(int scene, float sky, Matrix4fc transform) {
        this.scene = scene;
        this.sky = sky;
        lighting.set(transform);
    }

    @Override
    public void projectSphere(Vector4f sphere) {
        float radius = sphere.w * radiusScale;
        sphere.w = 1;
        pose.transform(sphere);
        sphere.w = radius;
        if (parent != null) parent.projectSphere(sphere);
    }

    @Override
    public Vec3i engineOrigin() {
        return engine.renderOrigin();
    }

    @Override
    public float skyScale() {
        if (scene > 0) return sky;
        return scene == 0 || parent == null ? 1 : parent.skyScale();
    }

    @Override
    public InstancerProvider instancerProvider() {
        return instancerProvider;
    }

    @Override
    public Vec3i renderOrigin() {
        return renderOrigin;
    }

    @Override
    public VisualEmbedding createEmbedding(Vec3i renderOrigin) {
        var out = new EmbeddedEnvironment(engine, renderOrigin, this);
        engine.environmentStorage().track(out);
        return out;
    }

    @Override
    public ContextShader contextShader() {
        return ContextShader.EMBEDDED;
    }

    @Override
    public void setupDraw(GlProgram program) {
        program.setMat4(EmbeddingUniforms.MODEL_MATRIX, poseComposed);
        program.setMat3(EmbeddingUniforms.NORMAL_MATRIX, normalComposed);
        program.setUInt(EmbeddingUniforms.LIGHTING_SCENE, sceneComposed);
        program.setFloat(EmbeddingUniforms.SKY_LIGHT_SCALE, skyComposed);
        program.setMat4(EmbeddingUniforms.LIGHTING_MATRIX, lightingComposed);
    }

    @Override
    public int matrixIndex() {
        return matrixIndex;
    }

    public void flush(long ptr) {
        composeInto(this);
        if (sceneComposed == 0) {
            lightingComposed.set(poseComposed);
            skyComposed = 1;
        }

        ExtraMemoryOps.putMatrix4f(ptr, poseComposed);
        ExtraMemoryOps.putMatrix3fPadded(ptr + 64, normalComposed);
        MemoryUtil.memPutFloat(ptr + 112, skyComposed);
        MemoryUtil.memPutInt(ptr + 116, sceneComposed);
        inRange = engine.environmentStorage().inRange(sceneComposed);
        MemoryUtil.memPutInt(ptr + 120, inRange ? 0 : 1);
        ExtraMemoryOps.putMatrix4f(ptr + 128, lightingComposed);
    }

    // Recurse over local transforms, not the parent's last flush (which may be from another frame).
    private void composeInto(EmbeddedEnvironment target) {
        if (parent == null) {
            target.poseComposed.set(pose);
            target.normalComposed.set(normal);
            target.sceneComposed = 0;
        } else {
            parent.composeInto(target);
            target.poseComposed.mul(pose);
            target.normalComposed.mul(normal);
        }

        if (scene >= 0) {
            target.sceneComposed = scene;
            target.skyComposed = sky;
            target.lightingComposed.set(lighting);
        } else if (target.sceneComposed != 0) {
            target.lightingComposed.mul(pose);
        }
    }

    public boolean isDeleted() {
        return deleted;
    }

    /**
     * Called by visuals
     */
    @Override
    public void delete() {
        deleted = true;
    }
}
