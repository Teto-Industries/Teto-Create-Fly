package com.zurrtum.create.client.flywheel.backend.engine;

import com.zurrtum.create.client.flywheel.api.task.Plan;
import com.zurrtum.create.client.flywheel.api.visual.Effect;
import com.zurrtum.create.client.flywheel.api.visual.EffectVisual;
import com.zurrtum.create.client.flywheel.api.visualization.VisualizationContext;
import com.zurrtum.create.client.flywheel.api.visualization.VisualizationManager;
import com.zurrtum.create.client.flywheel.backend.BackendDebugFlags;
import com.zurrtum.create.client.flywheel.backend.engine.indirect.StagingBuffer;
import com.zurrtum.create.client.flywheel.backend.gl.buffer.GlBuffer;
import com.zurrtum.create.client.flywheel.lib.instance.InstanceTypes;
import com.zurrtum.create.client.flywheel.lib.instance.TransformedInstance;
import com.zurrtum.create.client.flywheel.lib.math.MoreMath;
import com.zurrtum.create.client.flywheel.lib.task.SimplePlan;
import com.zurrtum.create.client.flywheel.lib.visual.SimpleDynamicVisual;
import com.zurrtum.create.client.flywheel.lib.visual.component.HitboxComponent;
import com.zurrtum.create.client.flywheel.lib.visual.util.InstanceRecycler;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import org.lwjgl.system.MemoryUtil;

import java.util.BitSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A managed arena of light sections for uploading to the GPU.
 *
 * <p>Each section represents an 18x18x18 block volume of light data.
 * The "edges" are taken from the neighboring sections, so that each
 * shader invocation only needs to access a single section of data.
 * Even still, neighboring shader invocations may need to access other sections.
 *
 * <p>Sections are logically stored as a 9x9x9 array of longs,
 * where each long holds a 2x2x2 array of light data.
 * <br>Both the greater array and the longs are packed in x, z, y order.
 *
 * <p>Thus, each section occupies 5832 bytes.
 */
public class LightStorage implements Effect {
    public static final int BLOCKS_PER_SECTION = 18 * 18 * 18;
    public static final int LIGHT_SIZE_BYTES = BLOCKS_PER_SECTION;
    public static final int SOLID_SIZE_BYTES = MoreMath.ceilingDiv(BLOCKS_PER_SECTION, Integer.SIZE) * Integer.BYTES;
    public static final int SECTION_SIZE_BYTES = SOLID_SIZE_BYTES + LIGHT_SIZE_BYTES;
    private static final int DEFAULT_ARENA_CAPACITY_SECTIONS = 64;
    private static final Scene WORLD = new Scene(0, new UUID(0, 0), 0, 0, new ChunkPos(0, 0), new ChunkPos(0, 0));

    public record Scene(int id, UUID generation, int centerChunkX, int centerChunkZ, ChunkPos min, ChunkPos max) {
        boolean contains(int x, int z) {
            return x >= min.x() && x <= max.x() && z >= min.z() && z <= max.z();
        }

        long lutKey(long section) {
            return SectionPos.offset(section, -centerChunkX, 0, -centerChunkZ);
        }
    }

    private record TrackedSection(Scene scene, long lutKey, int index) {}

    private final LevelAccessor level;
    private final LightLut lut;
    public final CpuArena arena;
    private final Long2ObjectMap<TrackedSection> tracked = new Long2ObjectOpenHashMap<>();
    private Map<Long, Scene> scenes = Map.of();
    private Set<Scene> regions = Set.of();
    private final LightDataCollector collector;

    private final BitSet changed = new BitSet();
    private boolean needsLutRebuild;
    private boolean isDebugOn;

    private final LongSet updatedSections = new LongOpenHashSet();
    private LongSet requestedSections = LongSet.of();
    private boolean topologyDirty;

    public LightStorage(LevelAccessor level) {
        this.level = level;
        lut = new LightLut();
        arena = new CpuArena(SECTION_SIZE_BYTES, DEFAULT_ARENA_CAPACITY_SECTIONS);
        collector = LightDataCollector.of(level);
    }

    @Override
    public LevelAccessor level() {
        return level;
    }

    @Override
    public EffectVisual<?> visualize(VisualizationContext ctx, float partialTick) {
        return new DebugVisual(ctx, partialTick);
    }

    /**
     * Set the set of requested sections.
     * <p> When set, this will be processed in the next frame plan. It may not be set every frame.
     *
     * @param sections The set of sections requested by the impl.
     */
    public void sections(LongSet sections) {
        requestedSections = sections;
        topologyDirty = true;
    }

    // Called at the same plan boundary as sections(), keyed by absolute ChunkPos.pack(x, z).
    public void scenes(Map<Long, Scene> sections) {
        if (!scenes.equals(sections)) {
            scenes = Map.copyOf(sections);
            regions = Set.copyOf(sections.values());
            topologyDirty = true;
        }
    }

    private Scene sceneFor(long section) {
        int x = SectionPos.x(section), z = SectionPos.z(section);
        var loaded = scenes.get(ChunkPos.pack(x, z));
        if (loaded != null) return loaded;
        // A visual can request padded sections across an unloaded chunk edge. Never
        // insert a distant scene address into the dense world layer of the LUT.
        for (var region : regions) if (region.contains(x, z)) return region;
        return WORLD;
    }

    public int nonWorldSectionCount() {
        int count = 0;
        for (var entry : tracked.values()) {
            if (entry.scene.id != 0) {
                count++;
            }
        }
        return count;
    }

    public void onLightUpdate(long section) {
        updatedSections.add(section);
    }

    public <C> Plan<C> createFramePlan() {
        return SimplePlan.of(() -> {
            if (BackendDebugFlags.LIGHT_STORAGE_VIEW != isDebugOn) {
                var visualizationManager = VisualizationManager.get(level);

                // Really should be non-null, but just in case.
                if (visualizationManager != null) {
                    if (BackendDebugFlags.LIGHT_STORAGE_VIEW) {
                        visualizationManager.effects().queueAdd(this);
                    } else {
                        visualizationManager.effects().queueRemove(this);
                    }
                }
                isDebugOn = BackendDebugFlags.LIGHT_STORAGE_VIEW;
            }

            if (updatedSections.isEmpty() && !topologyDirty) {
                return;
            }

            LongSet sectionsToCollect = new LongOpenHashSet();
            if (topologyDirty) {
                reconcileSections(sectionsToCollect);
                topologyDirty = false;
            }

            // updatedSections contains all sections that received light updates,
            // but we only care about its intersection with our tracked sections.
            for (long updatedSection : updatedSections) {
                // Since sections contain the border light of their neighbors, we need to collect the neighbors as well.
                for (int x = -1; x <= 1; x++) {
                    for (int y = -1; y <= 1; y++) {
                        for (int z = -1; z <= 1; z++) {
                            long section = SectionPos.offset(updatedSection, x, y, z);
                            if (tracked.containsKey(section)) {
                                sectionsToCollect.add(section);
                            }
                        }
                    }
                }
            }

            // Now actually do the collection.
            sectionsToCollect.forEach(this::collectSection);

            updatedSections.clear();
        });
    }

    private void reconcileSections(LongSet sectionsToCollect) {
        // Retire all old keys before inserting any replacements: two scenes may swap IDs.
        var it = tracked.long2ObjectEntrySet().iterator();
        boolean removed = false;
        while (it.hasNext()) {
            var entry = it.next();
            long section = entry.getLongKey();
            var old = entry.getValue();
            if (requestedSections.contains(section) && old.scene.equals(sceneFor(section))) {
                continue;
            }
            lut.remove(old.scene.id, old.lutKey);
            changed.clear(old.index);
            arena.free(old.index);
            it.remove();
            removed = true;
        }
        if (removed) {
            lut.prune();
            needsLutRebuild = true;
        }
        sectionsToCollect.addAll(requestedSections);
        sectionsToCollect.removeAll(tracked.keySet());
    }

    public int capacity() {
        return arena.capacity();
    }

    public void collectSection(long section) {
        int index = indexForSection(section);

        changed.set(index);

        long ptr = arena.indexToPointer(index);

        // Zero it out first. This is basically free and makes it easier to handle missing sections later.
        MemoryUtil.memSet(ptr, 0, SECTION_SIZE_BYTES);

        collector.collectSection(ptr, section);
    }

    private int indexForSection(long section) {
        var existing = tracked.get(section);
        if (existing != null) {
            return existing.index;
        }
        var scene = sceneFor(section);
        var entry = new TrackedSection(scene, scene.lutKey(section), arena.alloc());
        tracked.put(section, entry);
        lut.add(scene.id, entry.lutKey, entry.index);
        needsLutRebuild = true;
        return entry.index;
    }

    public void delete() {
        tracked.clear();
        scenes = Map.of();
        regions = Set.of();
        requestedSections = LongSet.of();
        updatedSections.clear();
        changed.clear();
        lut.indices.prune(scene -> true);
        arena.delete();
    }

    public boolean checkNeedsLutRebuildAndClear() {
        var out = needsLutRebuild;
        needsLutRebuild = false;
        return out;
    }

    public void uploadChangedSections(StagingBuffer staging, int dstVbo) {
        for (int i = changed.nextSetBit(0); i >= 0; i = changed.nextSetBit(i + 1)) {
            staging.enqueueCopy(arena.indexToPointer(i), SECTION_SIZE_BYTES, dstVbo, i * SECTION_SIZE_BYTES);
        }
        changed.clear();
    }

    public void upload(GlBuffer buffer) {
        if (changed.isEmpty()) {
            return;
        }

        buffer.upload(arena.indexToPointer(0), arena.capacity() * SECTION_SIZE_BYTES);
        changed.clear();
    }

    public IntArrayList createLut() {
        return lut.flatten();
    }

    public class DebugVisual implements EffectVisual<LightStorage>, SimpleDynamicVisual {

        private final InstanceRecycler<TransformedInstance> boxes;
        private final Vec3i renderOrigin;

        public DebugVisual(VisualizationContext ctx, float partialTick) {
            renderOrigin = ctx.renderOrigin();
            boxes = new InstanceRecycler<>(() -> ctx.instancerProvider()
                .instancer(InstanceTypes.TRANSFORMED, HitboxComponent.BOX_MODEL).createInstance());
        }

        @Override
        public void beginFrame(Context ctx) {
            boxes.resetCount();

            setupSectionBoxes();
            setupLutRangeBoxes();

            boxes.discardExtra();
        }

        private void setupSectionBoxes() {
            tracked.keySet().forEach(l -> {
                var x = SectionPos.x(l) * 16 - renderOrigin.getX();
                var y = SectionPos.y(l) * 16 - renderOrigin.getY();
                var z = SectionPos.z(l) * 16 - renderOrigin.getZ();

                var instance = boxes.get();

                // Slightly smaller than a full 16x16x16 section to make it obvious which sections
                // are actually represented when many are tiled next to each other.
                instance.setIdentityTransform().translate(x + 1, y + 1, z + 1).scale(14).color(255, 255, 0)
                    .light(LightCoordsUtil.FULL_BRIGHT).setChanged();
            });
        }

        private void setupLutRangeBoxes() {
            var seen = new HashSet<Scene>();
            for (var entry : tracked.values()) {
                if (seen.add(entry.scene)) {
                    setupLutRangeBoxes(entry.scene);
                }
            }
        }

        private void setupLutRangeBoxes(Scene scene) {
            // Display ranges at the absolute section addresses, alongside setupSectionBoxes().
            var first = lut.indices.get(scene.id);
            if (first == null) {
                return;
            }
            int originX = renderOrigin.getX() - scene.centerChunkX * 16;
            int originZ = renderOrigin.getZ() - scene.centerChunkZ * 16;
            var base1 = first.base();
            var size1 = first.size();

            float debug1 = base1 * 16 - renderOrigin.getY();

            float min2 = Float.POSITIVE_INFINITY;
            float max2 = Float.NEGATIVE_INFINITY;

            float min3 = Float.POSITIVE_INFINITY;
            float max3 = Float.NEGATIVE_INFINITY;

            for (int y = 0; y < size1; y++) {
                var second = first.getRaw(y);

                if (second == null) {
                    continue;
                }

                var base2 = second.base();
                var size2 = second.size();

                float y2 = (base1 + y) * 16 - renderOrigin.getY() + 7.5f;

                min2 = Math.min(min2, base2);
                max2 = Math.max(max2, base2 + size2);

                float minLocal3 = Float.POSITIVE_INFINITY;
                float maxLocal3 = Float.NEGATIVE_INFINITY;

                float debug2 = base2 * 16 - originX;

                for (int x = 0; x < size2; x++) {
                    var third = second.getRaw(x);

                    if (third == null) {
                        continue;
                    }

                    var base3 = third.base();
                    var size3 = third.size();

                    float x2 = (base2 + x) * 16 - originX + 7.5f;

                    min3 = Math.min(min3, base3);
                    max3 = Math.max(max3, base3 + size3);

                    minLocal3 = Math.min(minLocal3, base3);
                    maxLocal3 = Math.max(maxLocal3, base3 + size3);

                    float debug3 = base3 * 16 - originZ;

                    boxes.get().setIdentityTransform().translate(x2, y2, debug3).scale(1, 1, size3 * 16)
                        .color(0, 0, 255).light(LightCoordsUtil.FULL_BRIGHT).setChanged();
                }

                boxes.get().setIdentityTransform().translate(debug2, y2, minLocal3 * 16 - originZ)
                    .scale(size2 * 16, 1, (maxLocal3 - minLocal3) * 16).color(255, 0, 0)
                    .light(LightCoordsUtil.FULL_BRIGHT).setChanged();
            }

            boxes.get().setIdentityTransform()
                .translate(min2 * 16 - originX, debug1, min3 * 16 - originZ)
                .scale((max2 - min2) * 16, size1 * 16, (max3 - min3) * 16).color(0, 255, 0)
                .light(LightCoordsUtil.FULL_BRIGHT).setChanged();
        }

        @Override
        public void update(float partialTick) {

        }

        @Override
        public void delete() {
            boxes.delete();
        }
    }
}
