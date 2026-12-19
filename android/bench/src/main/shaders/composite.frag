#version 450

layout(set = 0, binding = 0) uniform sampler2D albedo;
layout(set = 0, binding = 1) uniform sampler2D normals;

// xyz: the way the light shines. w: 1 when the swapchain isn't sRGB, so the shader encodes.
layout(push_constant) uniform Constants {
    vec4 light;
} constants;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    vec3 base = texture(albedo, uv).rgb;
    vec3 n = normalize(texture(normals, uv).xyz * 2.0 - 1.0);
    float lit = max(dot(n, -constants.light.xyz), 0.0);
    vec3 c = base * (0.25 + 0.75 * lit);
    if (constants.light.w > 0.5) {
        c = pow(c, vec3(1.0 / 2.2));
    }
    color = vec4(c, 1.0);
}
