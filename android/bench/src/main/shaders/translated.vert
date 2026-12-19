#version 450
#extension GL_GOOGLE_include_directive : require

// A material's vertex shader in the shape a Switch shader translator writes: every constant read
// from buffers, full precision, and long runs of arithmetic on a few registers. CMake writes the
// block in translated_block.glsl where BLOCKS stands, as many times as the size needs.

// true: the projection's depth runs from 0 to 1; false: from -1 to 1, and the shader moves it.
layout(constant_id = 0) const bool DEPTH_ZERO_TO_ONE = true;
layout(constant_id = 2) const int DRAW_VEC4S = 160;
#include "translated_bindings.glsl"

layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 uv;

layout(location = 0) out vec3 worldNormal;
layout(location = 1) out vec2 texCoord;
layout(location = 2) out vec4 carried;

invariant gl_Position;

void main() {
    mat4 model = mat4(draw.d[0], draw.d[1], draw.d[2], draw.d[3]);
    vec4 r0 = vec4(position, 1.0);
    vec4 r1 = vec4(normal, 0.0);
    vec4 r2 = fract(vec4(uv, 0.5, 0.25));
    // The seed: each material's copy of this module carries its own value here.
    vec4 r3 = support.renderScale * 1.2345678;
BLOCKS
    worldNormal = mat3(model) * normal;
    texCoord = uv;
    carried = fract(r2 + r0 * 0.125);
    vec4 clip = frame.viewProjection * (model * vec4(position, 1.0));
    if (!DEPTH_ZERO_TO_ONE) {
        clip.z = (clip.z + clip.w) * 0.5;
    }
    gl_Position = clip;
}
