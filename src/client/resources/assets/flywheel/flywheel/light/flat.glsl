void flw_shaderLight() {
    vec2 embeddedLight;
    ivec3 blockPos = ivec3(floor(_flw_lightingPos)) + _flw_lightingOrigin();
    if (flw_lightFetch(_flw_lightingScene, blockPos, embeddedLight)) {
        embeddedLight.y *= _flw_lightingSkyLightScale;
        flw_fragLight = max(flw_fragLight, embeddedLight);
    }
}
