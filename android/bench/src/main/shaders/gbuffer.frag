#version 450

// Each material pipeline has its own index, so the driver compiles each one; STEPS stands in
// for the size of a player's shaders.
layout(constant_id = 0) const int PIPELINE = 0;
layout(constant_id = 1) const int STEPS = 16;

layout(set = 1, binding = 0) uniform sampler2D baseColor;

layout(location = 0) in vec3 worldNormal;
layout(location = 1) in vec2 texCoord;

layout(location = 0) out vec4 albedo;
layout(location = 1) out vec4 normalOut;

void main() {
    vec3 color = texture(baseColor, texCoord).rgb;
    vec3 v = color + vec3(float(PIPELINE) * 0.001);
    for (int i = 0; i < STEPS; ++i) {
        v = fract(v * 1.0001 + sin(v.yzx * 3.1 + float(i)) * 0.0005);
    }
    albedo = vec4(mix(color, v, 0.02), 1.0);
    normalOut = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}
