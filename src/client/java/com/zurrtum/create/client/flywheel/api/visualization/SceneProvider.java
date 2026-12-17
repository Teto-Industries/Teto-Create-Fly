package com.zurrtum.create.client.flywheel.api.visualization;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4dc;

import java.util.List;
import java.util.UUID;

/** Optional client integration for levels with separately addressed moving geometry. */
public interface SceneProvider {
    /** Includes reserved addresses with no currently loaded scene. Safe at queue ingress. */
    boolean contains(Level level, BlockPos pos);

    /** Scoped full-renderer fallback, never a global backend switch. */
    boolean fallbackActive();

    List<Scene> capture(ClientLevel level, Vec3 eye, float partialTick);

    /**
     * Immutable extraction cut. Pose maps center-relative points to world coordinates.
     * Chunks use absolute addresses. Members are loaded identities eligible this frame,
     * independent of visibility. Generation changes even when a numeric slot is reused.
     */
    record Scene(int id, UUID generation, BlockPos center, ChunkPos centerChunk, float sky, boolean inRange,
                 Matrix4dc pose, ChunkPos min, ChunkPos max, List<Long> chunks, List<BlockEntity> members) {}
}
