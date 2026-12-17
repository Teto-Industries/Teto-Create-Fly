package com.zurrtum.create.client.flywheel.backend.engine;

import com.zurrtum.create.client.flywheel.api.instance.Instance;
import com.zurrtum.create.client.flywheel.api.visualization.VisualEmbedding;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.function.Supplier;

/** A synchronous visual factory can throw after allocating, before it returns anything deletable. */
public final class VisualAllocation {
    private static final ScopedValue<VisualAllocation> CURRENT = ScopedValue.newInstance();
    private final ArrayList<Instance> instances = new ArrayList<>();
    private final ArrayList<VisualEmbedding> embeddings = new ArrayList<>();

    private VisualAllocation() {}

    public static void track(Instance instance) {
        if (CURRENT.isBound()) CURRENT.get().instances.add(instance);
    }

    public static void track(VisualEmbedding embedding) {
        if (CURRENT.isBound()) CURRENT.get().embeddings.add(embedding);
    }

    public static <T> @Nullable T create(Supplier<@Nullable T> factory) {
        var allocation = new VisualAllocation();
        T result = null;
        try {
            result = ScopedValue.where(CURRENT, allocation).call(factory::get);
            return result;
        } finally {
            if (result == null) {
                allocation.instances.forEach(Instance::delete);
                allocation.embeddings.forEach(VisualEmbedding::delete);
            }
        }
    }
}
