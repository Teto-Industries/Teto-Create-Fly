package com.zurrtum.create.client.flywheel.backend.gl;

import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.zurrtum.create.client.flywheel.backend.gl.buffer.GlBufferType;
import org.lwjgl.opengl.GL46;

/**
 * Tracks bound buffers/vbos because GlStateManager doesn't do that for us.
 */
public class GlStateTracker {
    private static final int[] BUFFERS = new int[GlBufferType.values().length];
    private static int vao;
    private static int program;

    public static int getBuffer(GlBufferType type) {
        return BUFFERS[type.ordinal()];
    }

    public static int getVertexArray() {
        return vao;
    }

    public static int getProgram() {
        return program;
    }

    public static void _setBuffer(GlBufferType type, int id) {
        BUFFERS[type.ordinal()] = id;
    }

    public static void _setVertexArray(int id) {
        vao = id;
    }

    public static void _setProgram(int id) {
        program = id;
    }

    public static State getRestoreState() {
        return new State(BUFFERS.clone(), vao, program, GlStateManager.activeTexture + GlConst.GL_TEXTURE0);
    }

    // Voxy leaves a draw-count buffer bound. On radeonsi this can suppress even fixed-count
    // indirect draws. Isolate the whole pass, not individual meshes or culling groups.
    public static DrawCountBinding suspendDrawCount() {
        var caps = GlCompat.CAPABILITIES;
        if (!caps.OpenGL46 && !caps.GL_ARB_indirect_parameters) {
            return null;
        }
        int buffer = GL46.glGetInteger(GL46.GL_PARAMETER_BUFFER_BINDING);
        if (buffer == 0) {
            return null;
        }
        GL46.glBindBuffer(GL46.GL_PARAMETER_BUFFER, 0);
        return new DrawCountBinding(buffer);
    }

    public record DrawCountBinding(int buffer) implements AutoCloseable {
        @Override
        public void close() {
            GL46.glBindBuffer(GL46.GL_PARAMETER_BUFFER, buffer);
        }
    }

    public static void bindVao(int vao) {
        if (vao != GlStateTracker.vao) {
            GlStateManager._glBindVertexArray(vao);
        }
    }

    public static void bindBuffer(GlBufferType type, int buffer) {
        if (BUFFERS[type.ordinal()] != buffer || type == GlBufferType.ELEMENT_ARRAY_BUFFER) {
            GlStateManager._glBindBuffer(type.glEnum, buffer);
        }
    }

    public record State(int[] buffers, int vao, int program, int activeTexture) implements AutoCloseable {
        public void restore() {
            if (vao != GlStateTracker.vao) {
                GlStateManager._glBindVertexArray(vao);
            }

            GlBufferType[] values = GlBufferType.values();

            for (int i = 0; i < values.length; i++) {
                if (buffers[i] != BUFFERS[i] && values[i] != GlBufferType.ELEMENT_ARRAY_BUFFER) {
                    GlStateManager._glBindBuffer(values[i].glEnum, buffers[i]);
                }
            }

            if (program != GlStateTracker.program) {
                GlStateManager._glUseProgram(program);
            }

            GlStateManager._activeTexture(activeTexture);
        }

        @Override
        public void close() {
            restore();
        }
    }
}
