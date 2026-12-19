#version 450

layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 uv;

// Written for every draw, every frame, at a dynamic offset. The work's uniform bytes per draw
// start with this matrix; the rest stand in for the data a player writes per draw.
layout(set = 0, binding = 0) uniform Draw {
    mat4 model;
} draw;

layout(set = 0, binding = 1) uniform Frame {
    mat4 viewProjection;
    vec4 light;
    vec4 eye;
    vec4 time;
} frame;

layout(location = 0) out vec3 worldNormal;
layout(location = 1) out vec2 texCoord;

void main() {
    worldNormal = mat3(draw.model) * normal;
    texCoord = uv;
    gl_Position = frame.viewProjection * (draw.model * vec4(position, 1.0));
}
