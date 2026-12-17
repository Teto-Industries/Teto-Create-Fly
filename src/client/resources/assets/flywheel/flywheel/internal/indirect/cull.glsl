#include "flywheel:internal/indirect/buffer_bindings.glsl"
#include "flywheel:internal/indirect/model_descriptor.glsl"
#include "flywheel:internal/uniforms/uniforms.glsl"
#include "flywheel:util/matrix.glsl"
#include "flywheel:internal/indirect/matrices.glsl"

layout(local_size_x = 32) in;

layout(std430, binding = _FLW_DRAW_INSTANCE_INDEX_BUFFER_BINDING) restrict writeonly buffer TargetBuffer {
    uint _flw_instanceIndices[];
};

// High 6 bits for the number of instances in the page.
const uint _FLW_PAGE_COUNT_OFFSET = 26u;
// Bottom 26 bits for the model index.
const uint _FLW_MODEL_INDEX_MASK = 0x3FFFFFF;

layout(std430, binding = _FLW_PAGE_FRAME_DESCRIPTOR_BUFFER_BINDING) restrict readonly buffer PageFrameDescriptorBuffer {
    uint _flw_pageFrameDescriptors[];
};

layout(std430, binding = _FLW_MODEL_BUFFER_BINDING) restrict buffer ModelBuffer {
    ModelDescriptor _flw_models[];
};

layout(std430, binding = _FLW_MATRIX_BUFFER_BINDING) restrict readonly buffer MatrixBuffer {
    Matrices _flw_matrices[];
};

layout(binding = 0) uniform sampler2D _flw_depthPyramid;
uniform bool _flw_useDepthPyramid;

// Disgustingly vectorized sphere frustum intersection taking advantage of ahead of time packing.
// Only uses 6 fmas and some boolean ops.
// See also:
// flywheel:uniform/flywheel.glsl
// dev.engine_room.flywheel.lib.math.MatrixMath.writePackedFrustumPlanes
// org.joml.FrustumIntersection.testSphere
bool _flw_testSphere(vec3 center, float radius) {
    bvec4 xyInside = greaterThanEqual(fma(flw_frustumPlanes.xyX, center.xxxx, fma(flw_frustumPlanes.xyY, center.yyyy, fma(flw_frustumPlanes.xyZ, center.zzzz, flw_frustumPlanes.xyW))), -radius.xxxx);
    bvec2 zInside = greaterThanEqual(fma(flw_frustumPlanes.zX, center.xx, fma(flw_frustumPlanes.zY, center.yy, fma(flw_frustumPlanes.zZ, center.zz, flw_frustumPlanes.zW))), -radius.xx);

    return all(xyInside) && all(zInside);
}

bool projectSphere(vec3 c, float r, float znear, float P00, float P11, out vec4 aabb) {
    // Closest point on the sphere is between the camera and the near plane, don't even attempt to cull.
    if (c.z + r > -znear) {
        return false;
    }

    // The camera looks along -Z. Project both tangent points per axis
    // in the same bottom-left texture coordinates as the depth attachment.
    float d = -c.z;
    float denom = d * d - r * r;
    vec2 extent = r * sqrt(c.xy * c.xy + denom);
    vec2 scale = vec2(P00, P11) * (0.5 / denom);
    vec2 uv = (0.5 - 0.5 * flw_projection[2].xy) + c.xy * d * scale;
    vec2 halfSize = extent * abs(scale);
    aabb = clamp(vec4(uv - halfSize, uv + halfSize), 0.0, 1.0);

    return true;
}

bool _flw_isVisible(uint instanceIndex, uint modelIndex) {
    uint matrixIndex = _flw_models[modelIndex].matrixIndex;
    if (matrixIndex != 0u && _flw_matrices[matrixIndex].outOfRange != 0u) return false;
    BoundingSphere sphere = _flw_models[modelIndex].boundingSphere;

    vec3 center;
    float radius;
    _flw_unpackBoundingSphere(sphere, center, radius);

    FlwInstance instance = _flw_unpackInstance(instanceIndex);

    flw_transformBoundingSphere(instance, center, radius);

    // Index zero is unembedded. Only the world pose participates in frustum and depth tests.
    if (matrixIndex != 0u) {
        transformBoundingSphere(_flw_matrices[matrixIndex].pose, center, radius);
    }

    bool isVisible = _flw_testSphere(center, radius);

    if (isVisible && _flw_useDepthPyramid) {
        transformBoundingSphere(flw_view, center, radius);

        vec4 aabb;
        if (projectSphere(center, radius, _flw_cullData.znear, _flw_cullData.P00, _flw_cullData.P11, aabb))
        {
            float width = (aabb.z - aabb.x) * _flw_cullData.pyramidWidth;
            float height = (aabb.w - aabb.y) * _flw_cullData.pyramidHeight;

            int level = int(ceil(log2(max(1.0, max(width, height)))));
            // Four corners cannot cover a larger footprint on the last rectangular mip.
            if (level > _flw_cullData.pyramidLevels) {
                return true;
            }

            ivec2 levelSize = textureSize(_flw_depthPyramid, level);

            ivec4 levelSizePair = ivec4(levelSize, levelSize);

            ivec4 bounds = ivec4(aabb * vec4(levelSizePair));

            // Clamp to the texture bounds.
            // Since we're not going through a sampler out of bounds texel fetches will return 0.
            bounds = clamp(bounds, ivec4(0), levelSizePair - ivec4(1));

            float depth01 = texelFetch(_flw_depthPyramid, bounds.xw, level).r;
            float depth11 = texelFetch(_flw_depthPyramid, bounds.zw, level).r;
            float depth10 = texelFetch(_flw_depthPyramid, bounds.zy, level).r;
            float depth00 = texelFetch(_flw_depthPyramid, bounds.xy, level).r;

            float farthest = min(min(depth00, depth01), min(depth10, depth11));
            vec4 clip = flw_projection * vec4(center.xy, center.z + radius, 1.0);
            float nearest = clip.z / clip.w;
            if (_flw_cullData.zZeroToOne == 0u) {
                nearest = nearest * 0.5 + 0.5;
            }
            isVisible = nearest >= farthest;
        }
    }

    return isVisible;
}

void main() {
    uint pageIndex = gl_WorkGroupID.x << 1u;

    if (pageIndex >= _flw_pageFrameDescriptors.length()) {
        return;
    }

    uint modelIndex = _flw_pageFrameDescriptors[pageIndex];

    uint pageValidity = _flw_pageFrameDescriptors[pageIndex + 1];

    if (((1u << gl_LocalInvocationID.x) & pageValidity) == 0) {
        return;
    }

    uint instanceIndex = gl_GlobalInvocationID.x;

    if (_flw_isVisible(instanceIndex, modelIndex)) {
        uint localIndex = atomicAdd(_flw_models[modelIndex].instanceCount, 1);
        uint targetIndex = _flw_models[modelIndex].baseInstance + localIndex;
        _flw_instanceIndices[targetIndex] = instanceIndex;
    }
}
