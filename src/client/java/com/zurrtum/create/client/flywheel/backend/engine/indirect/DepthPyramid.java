package com.zurrtum.create.client.flywheel.backend.engine.indirect;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import com.zurrtum.create.client.flywheel.backend.compile.IndirectPrograms;
import com.zurrtum.create.client.flywheel.backend.gl.GlTextureUnit;
import com.zurrtum.create.client.flywheel.lib.math.MoreMath;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL46;

public class DepthPyramid {
    private final IndirectPrograms programs;

    public int pyramidTextureId = -1;

    private int lastWidth = -1;
    private int lastHeight = -1;

    public DepthPyramid(IndirectPrograms programs) {
        this.programs = programs;
    }

    public void generate(RenderTarget target) {
        int width = mip0Size(target.width);
        int height = mip0Size(target.height);
        int mipLevels = getImageMipLevels(width, height);

        createPyramidMips(mipLevels, width, height);

        GpuTexture depthTexture = target.getDepthTexture();
        int depthBufferId = depthTexture != null ? ((GlTexture) depthTexture).glId() : 0;

        // Mip zero may still be in use by the previous frame's cull dispatch.
        GL46.glMemoryBarrier(GL46.GL_FRAMEBUFFER_BARRIER_BIT | GL46.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT);

        GlTextureUnit.T0.makeActive();
        GlStateManager._bindTexture(depthBufferId);

        var downsampleFirstProgram = programs.getDownsampleFirstProgram();
        downsampleFirstProgram.bind();

        GL46.glBindImageTexture(1, pyramidTextureId, 0, false, 0, GL32.GL_WRITE_ONLY, GL32.GL_R32F);
        GL46.glDispatchCompute(MoreMath.ceilingDiv(width << 1, 64), MoreMath.ceilingDiv(height << 1, 64), 1);

        var downsampleSecondProgram = programs.getDownsampleSecondProgram();
        downsampleSecondProgram.bind();
        downsampleSecondProgram.setUInt("mip_levels", mipLevels);

        for (int baseMipLevel = 0; baseMipLevel + 1 < mipLevels; baseMipLevel += 6) {
            GL46.glMemoryBarrier(GL46.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT);

            downsampleSecondProgram.setUInt("base_mip_level", baseMipLevel);

            for (int i = 0; i < Math.min(7, mipLevels - baseMipLevel); i++) {
                GL46.glBindImageTexture(
                    i,
                    pyramidTextureId,
                    baseMipLevel + i,
                    false,
                    0,
                    i == 0 ? GL32.GL_READ_ONLY : GL32.GL_WRITE_ONLY,
                    GL32.GL_R32F
                );
            }

            GL46.glDispatchCompute(
                MoreMath.ceilingDiv(width >> baseMipLevel, 64),
                MoreMath.ceilingDiv(height >> baseMipLevel, 64),
                1
            );
        }

        GL46.glMemoryBarrier(GL46.GL_TEXTURE_FETCH_BARRIER_BIT);
    }

    // GameRenderer bakes bobbing, damage tilt and portal effects into the captured projection.
    // projectSphere assumes clip.w = -z and a centered, axis-aligned reversed-Z perspective.
    public static boolean supportsProjection(Matrix4fc p) {
        final float epsilon = 1e-6f;
        return p.isFinite() && p.m00() > 0 && p.m11() > 0 && p.m22() >= 0 && p.m32() > 0
            && Math.abs(p.m23() + 1) <= epsilon && Math.abs(p.m33()) <= epsilon
            && Math.abs(p.m01()) <= epsilon && Math.abs(p.m02()) <= epsilon && Math.abs(p.m03()) <= epsilon
            && Math.abs(p.m10()) <= epsilon && Math.abs(p.m12()) <= epsilon && Math.abs(p.m13()) <= epsilon
            && Math.abs(p.m20()) <= epsilon && Math.abs(p.m21()) <= epsilon
            && Math.abs(p.m30()) <= epsilon && Math.abs(p.m31()) <= epsilon;
    }

    public CullBinding bindForCull() {
        GlTextureUnit.T0.makeActive();
        GlStateManager._bindTexture(pyramidTextureId);
        // A sampler left by the previous draw overrides the texture's mip filter even for texelFetch.
        int sampler = GL46.glGetInteger(GL46.GL_SAMPLER_BINDING);
        GL46.glBindSampler(0, 0);
        return new CullBinding(sampler);
    }

    public record CullBinding(int sampler) implements AutoCloseable {
        @Override
        public void close() {
            GL46.glBindSampler(0, sampler);
        }
    }

    public void delete() {
        if (pyramidTextureId != -1) {
            GL32.glDeleteTextures(pyramidTextureId);
            pyramidTextureId = -1;
        }
    }

    private void createPyramidMips(int mipLevels, int width, int height) {
        if (lastWidth == width && lastHeight == height) {
            return;
        }

        lastWidth = width;
        lastHeight = height;

        delete();

        pyramidTextureId = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
        GL46.glTextureStorage2D(pyramidTextureId, mipLevels, GL32.GL_R32F, width, height);

        GL46.glTextureParameteri(pyramidTextureId, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_NEAREST_MIPMAP_NEAREST);
        GL46.glTextureParameteri(pyramidTextureId, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_NEAREST);
        GL46.glTextureParameteri(pyramidTextureId, GL32.GL_TEXTURE_COMPARE_MODE, GL32.GL_NONE);
        GL46.glTextureParameteri(pyramidTextureId, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
        GL46.glTextureParameteri(pyramidTextureId, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
    }

    public static int mipSize(int mip0Size, int level) {
        return Math.max(1, mip0Size >> level);
    }

    public static int mip0Size(int screenSize) {
        return Integer.highestOneBit(screenSize);
    }

    public static int getImageMipLevels(int width, int height) {
        int result = 1;

        while (width > 1 && height > 1) {
            result++;
            width >>= 1;
            height >>= 1;
        }

        return result;
    }
}
