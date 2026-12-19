#version 450
#extension GL_GOOGLE_include_directive : require
#extension GL_EXT_nonuniform_qualifier : require

// A material's shader for the depth prepass: the same arithmetic, feeding only the alpha test, so
// a compiler keeps it where the test can fail and drops it where the test always passes.
layout(constant_id = 2) const int DRAW_VEC4S = 160;
#include "translated_bindings.glsl"
#include "translated_alpha.glsl"

layout(location = 0) in vec3 worldNormal;
layout(location = 1) in vec2 texCoord;
layout(location = 2) in vec4 carried;

void main() {
    vec4 color = texture(sampler2D(textures[int(draw.d[4].x)], textureSampler), texCoord);
    vec4 r0 = color;
    vec4 r1 = vec4(worldNormal, 1.0);
    vec4 r2 = carried;
    vec4 r3 = support.renderScale * 1.2345678;
BLOCKS
    if (!alphaPasses(color.a - fract(r2.x) * 0.00001, support.alphaReference.x)) {
        discard;
    }
}
