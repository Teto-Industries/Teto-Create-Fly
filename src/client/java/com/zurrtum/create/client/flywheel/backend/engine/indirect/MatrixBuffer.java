package com.zurrtum.create.client.flywheel.backend.engine.indirect;

import com.zurrtum.create.client.flywheel.backend.engine.embed.EnvironmentStorage;
import org.lwjgl.opengl.GL46;

public class MatrixBuffer {
    private final ResizableStorageArray matrices = new ResizableStorageArray(EnvironmentStorage.MATRIX_SIZE_BYTES);

    public void flush(StagingBuffer stagingBuffer, EnvironmentStorage environmentStorage) {
        var arena = environmentStorage.arena;
        var capacity = arena.capacity();

        matrices.ensureCapacity(capacity);

        // The CPU arena may have more spare slots than the GPU allocation. Copy only
        // the indexed range, skipping the reserved, never-read slot zero.
        if (capacity > 1) {
            long offset = arena.byteOffsetOf(1);
            stagingBuffer.enqueueCopy(arena.indexToPointer(1), arena.byteOffsetOf(capacity) - offset, matrices.handle(), offset);
        }
    }

    public void bind() {
        if (matrices.capacity() == 0) {
            return;
        }

        GL46.glBindBufferRange(
            GL46.GL_SHADER_STORAGE_BUFFER,
            BufferBindings.MATRICES,
            matrices.handle(),
            0,
            matrices.byteCapacity()
        );
    }

    public void delete() {
        matrices.delete();
    }
}
