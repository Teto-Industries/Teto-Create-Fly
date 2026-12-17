struct Matrices {
    mat4 pose;
    vec4 normalA;
    vec4 normalB;
    vec4 normalC;
    float skyLightScale;
    uint lightingScene;
    uvec2 padding;
    mat4 lightingSceneMatrix;
};
