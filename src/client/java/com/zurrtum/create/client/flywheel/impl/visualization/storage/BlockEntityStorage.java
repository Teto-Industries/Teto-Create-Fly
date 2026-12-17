package com.zurrtum.create.client.flywheel.impl.visualization.storage;

import com.zurrtum.create.client.flywheel.api.visual.BlockEntityVisual;
import com.zurrtum.create.client.flywheel.api.visual.LightUpdatedVisual;
import com.zurrtum.create.client.flywheel.api.visualization.BlockEntityVisualizer;
import com.zurrtum.create.client.flywheel.api.visualization.SceneProvider;
import com.zurrtum.create.client.flywheel.api.visualization.SceneProvider.Scene;
import com.zurrtum.create.client.flywheel.api.visualization.VisualEmbedding;
import com.zurrtum.create.client.flywheel.api.visualization.VisualizationContext;
import com.zurrtum.create.client.flywheel.backend.engine.VisualAllocation;
import com.zurrtum.create.client.flywheel.impl.FlwImpl;
import com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl.SceneStats;
import com.zurrtum.create.client.flywheel.lib.visualization.VisualizationHelper;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

public class BlockEntityStorage extends Storage<BlockEntity> {
    private final Long2ObjectMap<BlockEntityVisual<?>> posLookup = new Long2ObjectOpenHashMap<>();
    private final @Nullable SceneProvider provider;
    private final ConcurrentLinkedQueue<Transaction<BlockEntity>> pending = new ConcurrentLinkedQueue<>();
    private final Map<UUID, Group> groups = new HashMap<>();
    private final Map<BlockEntity, UUID> failed = new IdentityHashMap<>();
    private final Map<BlockEntity, Member> members = new IdentityHashMap<>();

    public BlockEntityStorage(@Nullable SceneProvider provider) {
        this.provider = provider;
    }

    private static final class Member {
        final Group group;
        final BlockEntityVisualizer<? super BlockEntity> factory;
        boolean skip;

        Member(Group group, BlockEntityVisualizer<? super BlockEntity> factory) {
            this.group = group;
            this.factory = factory;
        }
    }

    private static final class Group {
        final VisualEmbedding embedding;
        int count, scene;
        float sky;
        boolean relight;

        Group(VisualizationContext root, Scene snapshot) {
            embedding = root.createEmbedding(snapshot.center());
        }

        void prepare(Scene snapshot, Vec3i origin) {
            scene = snapshot.id();
            relight = sky != snapshot.sky();
            sky = snapshot.sky();
            var relative = new Matrix4d().translation(-origin.getX(), -origin.getY(), -origin.getZ()).mul(snapshot.pose());
            var pose = new Matrix4f().set(relative);
            embedding.transforms(pose, pose.normal(new Matrix3f()));
            var center = snapshot.center();
            embedding.setLighting(scene, sky, new Matrix4f().translation(
                center.getX() - (snapshot.centerChunk().x() << 4), center.getY(), center.getZ() - (snapshot.centerChunk().z() << 4)));
        }
    }

    @Nullable
    public BlockEntityVisual<?> visualAtPos(long pos) {
        return posLookup.get(pos);
    }

    private boolean reserved(BlockEntity be) {
        var level = be.getLevel();
        return provider != null && level != null && provider.contains(level, be.getBlockPos());
    }

    @Override
    public boolean defer(Transaction<BlockEntity> transaction) {
        if (!reserved(transaction.obj())) return false;
        pending.add(transaction);
        return true;
    }

    @Override
    public boolean willAccept(BlockEntity be) {
        if (be.isRemoved() || be.getLevel() == null) return false;
        if (reserved(be)) return true; // resolve only at the extraction boundary
        var pos = be.getBlockPos();
        return VisualizationHelper.canVisualize(be) && !be.getLevel().isEmptyBlock(pos)
            && be.getLevel().getChunkForCollisions(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    /** The loaded snapshot, not queue order, decides existence. A remove/add pair still
     * invalidates a surviving identity (e.g. a model change). No visibility filtering here. */
    public Map<BlockEntity, Boolean> prepare(VisualizationContext root, List<Scene> scenes, float tick) {
        var dirty = new IdentityHashMap<BlockEntity, Action>();
        Transaction<BlockEntity> tx;
        while ((tx = pending.poll()) != null) {
            if (tx.action() == Action.REMOVE) dirty.put(tx.obj(), Action.REMOVE);
            else if (tx.action() == Action.UPDATE) dirty.putIfAbsent(tx.obj(), Action.UPDATE);
        }
        var desired = new IdentityHashMap<BlockEntity, Scene>();
        for (var scene : scenes) {
            for (var be : scene.members()) {
                if (!be.isRemoved() && !be.getBlockState().isAir()) desired.put(be, scene);
            }
        }
        for (var be : new ArrayList<>(members.keySet())) {
            var scene = desired.get(be);
            var group = members.get(be).group;
            if (scene == null || group != groups.get(scene.generation()) || !group.embedding.renderOrigin().equals(scene.center())
                || dirty.get(be) == Action.REMOVE) remove(be);
        }
        failed.entrySet().removeIf(entry -> entry.getKey().isRemoved()
            || scenes.stream().noneMatch(scene -> scene.generation().equals(entry.getValue())));
        var ownership = new IdentityHashMap<BlockEntity, Boolean>();
        for (var scene : scenes) {
            var group = groups.get(scene.generation());
            if (group != null) group.prepare(scene, root.renderOrigin());
            for (var be : scene.members()) {
                if (desired.get(be) != scene || scene.generation().equals(failed.get(be))) continue;
                try {
                    var member = members.get(be);
                    if (member == null) {
                        var factory = VisualizationHelper.getVisualizer(be);
                        if (factory == null) continue;
                        if (group == null) {
                            group = new Group(root, scene);
                            groups.put(scene.generation(), group);
                            group.prepare(scene, root.renderOrigin());
                        }
                        var embedding = group.embedding;
                        var visual = VisualAllocation.create(() -> {
                            var created = factory.createVisual(embedding, be, tick);
                            if (created != null) {
                                visuals.put(be, created);
                                setup(created, tick);
                            }
                            return created;
                        });
                        if (visual == null) continue;
                        posLookup.put(be.getBlockPos().asLong(), visual);
                        group.count++;
                        member = new Member(group, factory);
                        members.put(be, member);
                    } else if (dirty.containsKey(be) || group.relight) {
                        boolean relight = group.relight;
                        VisualAllocation.create(() -> {
                            if (dirty.containsKey(be)) update(be, tick);
                            if (relight && visuals.get(be) instanceof LightUpdatedVisual lit) lit.updateLight(tick);
                            return Boolean.TRUE;
                        });
                    }
                    member.skip = member.factory.skipVanillaRender(be);
                    ownership.put(be, member.skip);
                } catch (RuntimeException failure) {
                    failed.put(be, scene.generation());
                    try {
                        remove(be);
                    } catch (RuntimeException cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                    FlwImpl.LOGGER.warn("Falling back to full renderer for {} in scene {}", be.getBlockPos(), scene.generation(), failure);
                }
            }
        }
        groups.values().removeIf(group -> {
            if (group.count != 0) return false;
            group.embedding.delete();
            return true;
        });
        return ownership;
    }

    public SceneStats stats(@Nullable BlockEntity be, int sections) {
        var member = members.get(be);
        return new SceneStats(groups.size(), members.size(), sections, member == null ? 0 : member.group.scene,
            member == null ? 1 : member.group.sky, member != null, member != null && member.skip);
    }

    @Override
    @Nullable
    protected BlockEntityVisual<?> createRaw(VisualizationContext context, BlockEntity obj, float partialTick) {
        if (reserved(obj)) return null;
        var visualizer = VisualizationHelper.getVisualizer(obj);
        if (visualizer == null) return null;
        var visual = visualizer.createVisual(context, obj, partialTick);
        if (visual != null) posLookup.put(obj.getBlockPos().asLong(), visual);
        return visual;
    }

    @Override
    public void remove(BlockEntity obj) {
        var member = members.remove(obj);
        if (member != null) member.group.count--;
        long pos = obj.getBlockPos().asLong();
        if (posLookup.get(pos) == visuals.get(obj)) posLookup.remove(pos);
        super.remove(obj);
    }

    private void releaseScenes() {
        groups.values().forEach(group -> group.embedding.delete());
        groups.clear();
        members.clear();
    }

    @Override
    public void recreateAll(VisualizationContext context, float tick) {
        for (var be : new ArrayList<>(members.keySet())) remove(be);
        releaseScenes();
        posLookup.clear();
        super.recreateAll(context, tick);
    }

    @Override
    public void invalidate() {
        failed.clear();
        pending.clear();
        posLookup.clear();
        super.invalidate();
        releaseScenes();
    }
}
