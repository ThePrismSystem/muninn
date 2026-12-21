#version 450

layout(set = 0, binding = 0) uniform sampler2D source;

// xy: one texel of the source; z: the bright-pass threshold, 0 after the first pass.
layout(push_constant) uniform Constants {
    vec4 texel;
} constants;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    vec2 t = constants.texel.xy;
    vec3 c = texture(source, uv + vec2(-t.x, -t.y)).rgb + texture(source, uv + vec2(t.x, -t.y)).rgb +
             texture(source, uv + vec2(-t.x, t.y)).rgb + texture(source, uv + vec2(t.x, t.y)).rgb;
    c *= 0.25;
    if (constants.texel.z > 0.0) {
        float bright = max(c.r, max(c.g, c.b));
        c *= max(bright - constants.texel.z, 0.0) / max(bright, 0.0001);
    }
    color = vec4(c, 1.0);
}
