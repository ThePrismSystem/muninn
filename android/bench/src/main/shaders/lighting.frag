#version 450
#extension GL_GOOGLE_include_directive : require

layout(set = 0, binding = 0) uniform sampler2D albedo;
layout(set = 0, binding = 1) uniform sampler2D normals;
layout(set = 0, binding = 2) uniform sampler2D depth;
layout(set = 0, binding = 3) uniform sampler2DShadow shadowMap;
#define FRAME_BINDING 4
#include "frame.glsl"

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

const vec3 SKY = vec3(0.35, 0.5, 0.75);
const vec3 SUN = vec3(1.0, 0.92, 0.8);

// Four taps a half texel apart, each compared against the shadow map's depth.
float sunlight(vec3 world, vec3 n) {
    vec4 lightClip = frame.lightViewProjection * vec4(world + n * frame.projection.w, 1.0);
    vec3 p = lightClip.xyz / lightClip.w;
    vec2 at = p.xy * 0.5 + 0.5;
    vec2 texel = 0.5 / vec2(textureSize(shadowMap, 0));
    float lit = texture(shadowMap, vec3(at + vec2(-texel.x, -texel.y), p.z));
    lit += texture(shadowMap, vec3(at + vec2(texel.x, -texel.y), p.z));
    lit += texture(shadowMap, vec3(at + vec2(-texel.x, texel.y), p.z));
    lit += texture(shadowMap, vec3(at + vec2(texel.x, texel.y), p.z));
    return lit * 0.25;
}

void main() {
    float d = texture(depth, uv).r;
    if (d >= 1.0) {
        color = vec4(SKY * 1.5, 1.0);
        return;
    }
    vec4 world = frame.inverseViewProjection * vec4(uv * 2.0 - 1.0, d, 1.0);
    world /= world.w;
    vec3 base = texture(albedo, uv).rgb;
    vec3 n = normalize(texture(normals, uv).xyz * 2.0 - 1.0);
    vec3 toLight = -frame.light.xyz;
    float diffuse = max(dot(n, toLight), 0.0);
    float lit = diffuse > 0.0 ? sunlight(world.xyz, n) : 0.0;
    vec3 toEye = normalize(frame.eye.xyz - world.xyz);
    float specular = pow(max(dot(n, normalize(toLight + toEye)), 0.0), 32.0) * 0.25;
    vec3 ambient = mix(SKY * 0.3, SKY * 0.6, n.y * 0.5 + 0.5);
    vec3 sun = SUN * frame.light.w * lit;
    color = vec4(base * (ambient + sun * diffuse) + sun * specular, 1.0);
}
