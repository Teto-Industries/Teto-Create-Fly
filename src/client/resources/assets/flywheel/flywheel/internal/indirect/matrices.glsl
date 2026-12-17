struct Matrices {
    mat4 pose;
    vec4 normalA;
    vec4 normalB;
    vec4 normalC;
    float skyLightScale;
    uint lightingScene;
    uint outOfRange;
    uint padding;
    mat4 lightingSceneMatrix;
};
