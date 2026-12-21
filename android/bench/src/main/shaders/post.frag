#version 450

// One pass of a quarter-size post chain, as a player's frame has after its bloom: it reads the
// pass before and writes a little changed copy.
layout(set = 0, binding = 0) uniform sampler2D source;

// xy: one texel of the source.
layout(push_constant) uniform Constants {
    vec4 texel;
} constants;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    vec2 t = constants.texel.xy;
    vec3 c = texture(source, uv).rgb * 0.5 + texture(source, uv + vec2(t.x, 0.0)).rgb * 0.25 +
             texture(source, uv - vec2(0.0, t.y)).rgb * 0.25;
    color = vec4(c * 0.98 + 0.01, 1.0);
}
