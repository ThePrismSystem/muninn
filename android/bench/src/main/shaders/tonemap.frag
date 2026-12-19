#version 450

layout(set = 0, binding = 0) uniform sampler2D hdr;
layout(set = 0, binding = 1) uniform sampler2D bloom;

// x: 1 when the swapchain isn't sRGB, so the shader encodes; y: how much bloom to add.
layout(push_constant) uniform Constants {
    vec4 values;
} constants;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

// Narkowicz's fit of the ACES curve.
vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

void main() {
    vec3 c = aces(texture(hdr, uv).rgb + texture(bloom, uv).rgb * constants.values.y);
    if (constants.values.x > 0.5) {
        c = pow(c, vec3(1.0 / 2.2));
    }
    color = vec4(c, 1.0);
}
