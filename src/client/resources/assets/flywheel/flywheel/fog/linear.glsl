#include "flywheel:fog/distance.glsl"

vec4 linearFog(vec4 color, float sphericalVertexDistance, float cylindricalVertexDistance, float environmentalStart, float environmantalEnd, float renderDistanceStart, float renderDistanceEnd, vec4 fogColor) {
    float fogValue = totalFogValue(sphericalVertexDistance, cylindricalVertexDistance, environmentalStart, environmantalEnd, renderDistanceStart, renderDistanceEnd);
    #ifdef OIT_ACCUMULATE
    return vec4(mix(color.rgb, fogColor.rgb * color.a, fogValue * fogColor.a), color.a);
    #else
    return vec4(mix(color.rgb, fogColor.rgb, fogValue * fogColor.a), color.a);
    #endif
}

vec4 flw_fogFilter(vec4 color) {
    return linearFog(color, flw_sphericalDistance, flw_cylindricalDistance, flw_fogEnvironmentalStart, flw_fogEnvironmentalEnd, flw_fogRenderDistanceStart, flw_fogRenderDistanceEnd, flw_fogColor);
}
