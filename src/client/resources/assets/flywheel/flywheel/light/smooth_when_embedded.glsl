void flw_shaderLight() {
    #ifdef FLW_EMBEDDED
    FlwLightAo light;
    if (flw_light(_flw_lightingScene, _flw_lightingOrigin(), _flw_lightingPos, _flw_lightingNormal, light)) {
        light.light.y *= _flw_lightingSkyLightScale;
        flw_fragLight = max(flw_fragLight, light.light);

        if (flw_material.ambientOcclusion) {
            flw_fragColor.rgb *= light.ao;
        }
    }
    #endif
}
