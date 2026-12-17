#include "flywheel:internal/material.glsl"
#include "flywheel:internal/api_impl.glsl"
#include "flywheel:internal/uniforms/uniforms.glsl"

in vec4 flw_vertexPos;
in vec4 flw_vertexColor;
in vec2 flw_vertexTexCoord;
flat in ivec2 flw_vertexOverlay;
in vec2 flw_vertexLight;
in vec3 flw_vertexNormal;

#ifdef FLW_EMBEDDED
in vec3 _flw_lightingPos;
in vec3 _flw_lightingNormal;
flat in uint _flw_lightingScene;
flat in float _flw_lightingSkyLightScale;
#else
#define _flw_lightingPos flw_vertexPos.xyz
#define _flw_lightingNormal flw_vertexNormal
#define _flw_lightingScene 0u
#define _flw_lightingSkyLightScale 1.
#endif

ivec3 _flw_lightingOrigin() {
    return _flw_lightingScene == 0u ? flw_renderOrigin : ivec3(0);
}

in float flw_sphericalDistance;
in float flw_cylindricalDistance;

vec4 flw_sampleColor;

FlwMaterial flw_material;

bool flw_fragDiffuse;
vec4 flw_fragColor;
ivec2 flw_fragOverlay;
vec2 flw_fragLight;

uniform sampler2D flw_diffuseTex;
uniform sampler2D flw_overlayTex;
uniform sampler2D flw_lightTex;
