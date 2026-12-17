package com.zurrtum.create.client.flywheel.backend.engine.embed;

import com.zurrtum.create.client.flywheel.api.visualization.SceneProvider.Scene;
import com.zurrtum.create.client.flywheel.backend.engine.CpuArena;
import com.zurrtum.create.client.flywheel.backend.engine.VisualAllocation;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;

import java.util.List;

public class EnvironmentStorage {
    private final IntOpenHashSet outOfRange = new IntOpenHashSet();

    public void setScenes(List<Scene> scenes) {
        outOfRange.clear();
        for (var scene : scenes) {
            if (!scene.inRange()) outOfRange.add(scene.id());
        }
    }

    boolean inRange(int scene) {
        return !outOfRange.contains(scene);
    }

    // std430 Matrices in internal/indirect/matrices.glsl, shared by draw and cull.
    public static final int MATRIX_SIZE_BYTES = 192;

    protected final Object lock = new Object();

    protected final ReferenceSet<EmbeddedEnvironment> environments = new ReferenceLinkedOpenHashSet<>();

    public final CpuArena arena = new CpuArena(MATRIX_SIZE_BYTES, 32);

    {
        // Index zero means no embedding; the cull shader skips this entry.
        arena.alloc();
    }

    public void track(EmbeddedEnvironment environment) {
        synchronized (lock) {
            if (environments.add(environment)) {
                environment.matrixIndex = arena.alloc();
                VisualAllocation.track(environment);
            }
        }
    }

    public int size() {
        return environments.size();
    }

    public void flush() {
        environments.removeIf(embeddedEnvironment -> {
            var deleted = embeddedEnvironment.isDeleted();
            if (deleted && embeddedEnvironment.matrixIndex > 0) {
                arena.free(embeddedEnvironment.matrixIndex);
            }
            return deleted;
        });
        for (EmbeddedEnvironment environment : environments) {
            environment.flush(arena.indexToPointer(environment.matrixIndex));
        }
    }

    public void delete() {
        environments.clear();
        arena.delete();
    }
}
