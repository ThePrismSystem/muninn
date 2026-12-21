#version 450
#extension GL_GOOGLE_include_directive : require
#extension GL_EXT_nonuniform_qualifier : require

// A material's shader for the depth prepass: the same arithmetic, feeding the alpha test and the
// colour the prepass masks off or blends away. Where the mask lets a compiler drop the colour, it
// keeps the arithmetic only where the alpha test can fail.
layout(constant_id = 2) const int DRAW_VEC4S = 160;
#include "translated_bindings.glsl"
#include "translated_alpha.glsl"

layout(location = 0) in vec3 worldNormal;
layout(location = 1) in vec2 texCoord;
layout(location = 2) in vec4 carried;

layout(location = 0) out vec4 albedo;
layout(location = 1) out vec4 normalOut;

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
    albedo = vec4(fract(r2.xyz), 1.0);
    normalOut = vec4(fract(r0.xyz), 1.0);
}
