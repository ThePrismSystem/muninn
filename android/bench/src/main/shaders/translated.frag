#version 450
#extension GL_GOOGLE_include_directive : require
#extension GL_EXT_nonuniform_qualifier : require

// A material's fragment shader in a translator's shape; see translated.vert.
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
    if (!alphaPasses(color.a, support.alphaReference.x)) {
        discard;
    }
    // Enough of the arithmetic reaches the colour that no compiler can drop it.
    albedo = vec4(color.rgb + fract(r2.xyz) * 0.00001, 1.0);
    normalOut = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}
