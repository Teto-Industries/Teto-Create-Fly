#include "flywheel:internal/indirect/downsample.glsl"

layout(binding = 0) uniform sampler2D depth_tex;
layout(binding = 1, r32f) uniform restrict writeonly image2D mip_0;

float reduce_load_depth_tex(ivec2 pix) {
    // A power-of-two tile can overlap three source texels per axis. A single
    // gather at its center could miss a sliver of sky at either edge.
    ivec2 src = textureSize(depth_tex, 0);
    ivec2 dst = imageSize(mip_0);
    ivec2 first = pix * src / dst;
    ivec2 last = ((pix + 1) * src - 1) / dst;
    vec2 uv = vec2(first + 1) / vec2(src);
    float depth = reduce_4(textureGather(depth_tex, uv));
    if (last.x - first.x == 2) {
        depth = min(depth, reduce_4(textureGatherOffset(depth_tex, uv, ivec2(1, 0))));
    }
    if (last.y - first.y == 2) {
        depth = min(depth, reduce_4(textureGatherOffset(depth_tex, uv, ivec2(0, 1))));
    }
    if (all(equal(last - first, ivec2(2)))) {
        depth = min(depth, texelFetch(depth_tex, last, 0).r);
    }
    return depth;
}

void downsample_depth_tex(uint x, uint y, ivec2 workgroup_id) {
    ivec2 pix = workgroup_id * 32 + ivec2(x, y);
    imageStore(mip_0, pix, vec4(reduce_load_depth_tex(pix)));
    pix.x += 16;
    imageStore(mip_0, pix, vec4(reduce_load_depth_tex(pix)));
    pix.y += 16;
    imageStore(mip_0, pix, vec4(reduce_load_depth_tex(pix)));
    pix.x -= 16;
    imageStore(mip_0, pix, vec4(reduce_load_depth_tex(pix)));
}

void main() {
    uvec2 xy = get_xy();
    downsample_depth_tex(xy.x, xy.y, ivec2(gl_WorkGroupID.xy));
}
