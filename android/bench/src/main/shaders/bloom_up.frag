#version 450

layout(set = 0, binding = 0) uniform sampler2D source;

// xy: one texel of the source, the smaller level.
layout(push_constant) uniform Constants {
    vec4 texel;
} constants;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

// A 3x3 tent over the smaller level, blended onto the larger one.
void main() {
    vec2 t = constants.texel.xy;
    vec3 c = texture(source, uv).rgb * 4.0;
    c += (texture(source, uv + vec2(-t.x, 0.0)).rgb + texture(source, uv + vec2(t.x, 0.0)).rgb +
          texture(source, uv + vec2(0.0, -t.y)).rgb + texture(source, uv + vec2(0.0, t.y)).rgb) *
         2.0;
    c += texture(source, uv - t).rgb + texture(source, uv + t).rgb + texture(source, uv + vec2(t.x, -t.y)).rgb +
         texture(source, uv + vec2(-t.x, t.y)).rgb;
    color = vec4(c / 16.0, 1.0);
}
