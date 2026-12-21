// What a translated shader reads in set 0: the support block, the game's constants, the draw's
// block (its model matrix, then its texture's index, then the rest of the player's per-draw data)
// and the frame's uniforms. A shader that includes this defines DRAW_VEC4S first.
layout(set = 0, binding = 0) uniform Support {
    vec4 renderScale;    // x: the render scale
    vec4 alphaReference; // x: what the alpha test compares against
} support;

layout(std430, set = 0, binding = 1) readonly buffer Constants {
    vec4 c[];
} constants;

layout(set = 0, binding = 2) uniform Draw {
    vec4 d[DRAW_VEC4S];
} draw;

#define FRAME_BINDING 3
#include "frame.glsl"
