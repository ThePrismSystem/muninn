// The frame's uniforms, laid out as FrameUniforms in renderer_state.h. A shader that includes
// this defines FRAME_BINDING first.
layout(set = 0, binding = FRAME_BINDING) uniform Frame {
    mat4 viewProjection;
    mat4 inverseViewProjection;
    mat4 lightViewProjection;
    vec4 light;      // xyz: the way the light shines; w: its strength
    vec4 eye;        // xyz: the camera; w: seconds into the pass
    vec4 projection; // xy: the projection's scale; z: a particle's size; w: the shadow's normal offset
    vec4 boundsMin;
    vec4 boundsMax;
} frame;
