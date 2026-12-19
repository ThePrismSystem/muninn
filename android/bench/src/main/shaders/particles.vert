#version 450
#extension GL_GOOGLE_include_directive : require

#define FRAME_BINDING 0
#include "frame.glsl"

layout(location = 0) out vec2 corner;
layout(location = 1) out vec3 tint;

const vec2 CORNERS[6] = vec2[](vec2(-1.0, -1.0), vec2(1.0, -1.0), vec2(1.0, 1.0), vec2(-1.0, -1.0), vec2(1.0, 1.0),
                               vec2(-1.0, 1.0));

float hash(uint n) {
    n = (n << 13u) ^ n;
    n = n * (n * n * 15731u + 789221u) + 1376312589u;
    return float(n & 0x7fffffffu) / float(0x7fffffff);
}

// Each particle rises through the court, swaying, and starts again from the floor.
void main() {
    uint id = uint(gl_InstanceIndex);
    vec3 seed = vec3(hash(id * 3u), hash(id * 3u + 1u), hash(id * 3u + 2u));
    vec3 size = frame.boundsMax.xyz - frame.boundsMin.xyz;
    float t = frame.eye.w;
    float rise = fract(seed.y + t * (0.02 + 0.03 * seed.x));
    vec3 sway = vec3(sin(t * 0.7 + seed.z * 6.283), 0.0, cos(t * 0.5 + seed.x * 6.283)) * size * 0.01;
    vec3 center = frame.boundsMin.xyz + vec3(0.1 + 0.8 * seed.x, 0.05 + 0.6 * rise, 0.1 + 0.8 * seed.z) * size + sway;
    corner = CORNERS[gl_VertexIndex];
    vec4 clip = frame.viewProjection * vec4(center, 1.0);
    clip.xy += corner * frame.projection.z * frame.projection.xy;
    gl_Position = clip;
    tint = mix(vec3(1.0, 0.55, 0.2), vec3(1.0, 0.85, 0.5), seed.y) * (1.0 - rise);
}
